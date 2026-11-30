package com.bitsson.gensokyou.ritual;

import com.bitsson.gensokyou.registry.ModBlocks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * 仪式结构定义（schema v5：JSON 按 `{level, adds}` 逐级增量存储，加载期累积为全量切片）。
 * 每层增量仅存对称规范四分之一的方块偏移，加载期四重展开并入累积快照：
 * off-axis (x,z) → (±x,y,±z)；axis (0,d) → (0,±d) 与 (±d,0)。
 * 内存中 LevelSlice.blocks 仍为全量切片；锚点核心即原点；
 * 展开条目按 (y,z,x) 排序，该顺序即祭品台 slot 寻址的规范序。
 */
public record RitualPattern(ResourceLocation id, char anchorKey,
                            Map<Character, Predicate> palette,
                            List<LevelSlice> levels,
                            List<Offering> requirements,
                            boolean toggleable,
                            List<Integer> tiers) implements RitualRules {

    /** 全品阶 0-5（图案未显式声明 tiers 时的缺省，保持向后兼容）。 */
    public static final List<Integer> ALL_TIERS = List.of(0, 1, 2, 3, 4, 5);

    /** 该仪式是否含受品阶影响的格位（标签谓词）——决定构建器是否显示品阶选择。 */
    public boolean hasTieredSlots() {
        return palette.values().stream().anyMatch(p -> p.kind() == Kind.TAG);
    }

    public enum Kind { EXACT, TAG, AIR, IGNORE }

    public record Predicate(Kind kind, @Nullable Block block, @Nullable TagKey<Block> tag) {

        public static final Predicate IGNORE = new Predicate(Kind.IGNORE, null, null);
        public static final Predicate AIR = new Predicate(Kind.AIR, null, null);

        public boolean test(BlockState state) {
            return switch (kind) {
                case IGNORE -> true;
                // 隙间视同空气：它无形、无碰撞、无掉落，概念上就是「空间的一个洞」。
                // 图案里的空气格往往正是传送门的插座（结界破坏仪式的中柱通道），
                // 门放下后若不再满足谓词，仪式会当场变成不成型。
                case AIR -> state.isAir() || state.is(ModBlocks.SUKIMA.get());
                case EXACT -> block != null && (state.is(block)
                        || block == Blocks.CAULDRON && state.getBlock() instanceof AbstractCauldronBlock);
                case TAG -> tag != null && state.is(tag);
            };
        }

        public boolean tracked() {
            return kind != Kind.IGNORE;
        }
    }

    /** 单个必需方块：相对锚点的完整偏移（已展开）。orientation 为 {@link Orientation} 常量 id，null = 无朝向要求。 */
    public record BlockEntry(char key, int x, int y, int z, @Nullable Integer orientation) {
    }

    /** 一个层级（等级）：blocks 为展开并排序后的全量偏移表。 */
    public record LevelSlice(int level, List<BlockEntry> blocks) {

        public int maxY() {
            return blocks.stream().mapToInt(BlockEntry::y).max().orElse(0);
        }

        /**
         * 最低格位的 Y 偏移（≤0；空切片为 0）。
         *
         * <p>取绝对值即「把核心放在离地这么多格、最高阶最深的一层正好落在地面、全程零开挖」
         * 的建议离地高度。向上长多高（{@link #maxY()}）不构成摆放约束，故不参与。
         */
        public int minY() {
            return blocks.stream().mapToInt(BlockEntry::y).min().orElse(0);
        }

        /**
         * XZ 占地的 Chebyshev 半径（正方形半宽），即 {@code max(|x|, |z|)}。
         *
         * <p>格位占用是轴对齐的，故正方形预留 {@code (2r+1)^2} 才是真实需要保留的面积。
         * 全部仪式图案的 XZ 包围盒长宽比均 ≥ 0.87，用半径不会低估或误导。
         */
        public int maxChebRadius() {
            return blocks.stream()
                    .mapToInt(b -> Math.max(Math.abs(b.x()), Math.abs(b.z())))
                    .max().orElse(0);
        }
    }

}

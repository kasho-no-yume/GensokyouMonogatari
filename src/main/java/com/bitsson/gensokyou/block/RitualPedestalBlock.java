package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.ritual.doll.DollFlights;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 祭品台：单一注册方块，`tier`（0-5）BlockState 属性驱动变体模型。
 * 放置恒 tier=0 灰；仪式成型后由核心重扫写入当前仪式等级，与核心同色。
 * 属性变化不改方块身份——BE 与台面物品无损（见 onRemove 的 is 判定）。
 */
public class RitualPedestalBlock extends Block implements EntityBlock {

    /** 仪式等级驱动的品阶视觉属性（与 RitualCoreBlock.TIER 同源同值）。 */
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 0, 5);
    private static final VoxelShape SHAPE = Shapes.or(box(3, 0, 3, 13, 2, 13),
            box(4, 2, 4, 12, 3, 12), box(6, 3, 6, 10, 8, 10), box(5, 8, 5, 11, 10, 11),
            box(4, 10, 4, 12, 12, 12), box(2, 12, 2, 14, 16, 14), box(1, 13, 2, 15, 16, 14),
            box(2, 13, 1, 14, 16, 15));

    public RitualPedestalBlock(Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any().setValue(TIER, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TIER);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RitualPedestalBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                              BlockPos pos, Player player, InteractionHand hand,
                                              BlockHitResult hitResult) {
        if (!level.isClientSide) {
            // 注意：必须传真身引用，split/shrink 才能作用到玩家手上
            handleInteraction(level, pos, player, stack);
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (!level.isClientSide) {
            handleInteraction(level, pos, player, ItemStack.EMPTY);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * 统一交互语义（与手部状态/路由无关）：
     * 空手或潜行 → 取出；持物且台面为空 → 放入；其余情况回显。
     */
    /** Shared by the real pedestal and the monument's tray proxy click targets. */
    public static void handleInteraction(Level level, BlockPos pos, Player player, ItemStack stack) {
        if (!(level.getBlockEntity(pos) instanceof RitualPedestalBlockEntity pedestal)) {
            return;
        }
        if (com.bitsson.gensokyou.block.ModelRitualAssembly.isPart(level.getBlockState(pos))
                && com.bitsson.gensokyou.block.ModelRitualAssembly.core(level, pos) == null) return;
        if (level.isClientSide || pedestal.locked()) {
            return;
        }
        boolean wantTake = stack.isEmpty() || player.isShiftKeyDown();
        if (wantTake) {
            takeFor(player, level, pedestal);
            return;
        }
        if (!pedestal.getHeld().isEmpty()) {
            takeFor(player, level, pedestal);
            return;
        }
        boolean copy = player.hasInfiniteMaterials();
        ItemStack single = copy && pedestal.dollSlot() ? com.bitsson.gensokyou.item.DollItem.creativeDeploymentCopy(stack)
                : stack.copyWithCount(1);
        if (!pedestal.accepts(single)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(stack.getItem() instanceof com.bitsson.gensokyou.item.DollItem
                    ? "gui.gensokyou.ritual.doll.duplicate" : "gui.gensokyou.ritual.doll.pedestal_requires_doll"), true);
            return;
        }
        pedestal.setHeld(single);
        if (!copy) stack.shrink(1);
    }

    private static void takeFor(Player player, Level level, RitualPedestalBlockEntity pedestal) {
        ItemStack held = pedestal.takeHeld();
        if (!held.isEmpty() && !player.getInventory().add(held)) {
            level.addFreshEntity(new ItemEntity(level,
                    player.getX(), player.getY() + 0.5D, player.getZ(), held));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos,
                            BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())
                && level.getBlockEntity(pos) instanceof RitualPedestalBlockEntity pedestal) {
            if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                DollFlights.release(serverLevel, pos);
                ItemStack held = pedestal.takeHeldForRemoval();
                if (!held.isEmpty()) {
                    level.addFreshEntity(new ItemEntity(level,
                            pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, held));
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}

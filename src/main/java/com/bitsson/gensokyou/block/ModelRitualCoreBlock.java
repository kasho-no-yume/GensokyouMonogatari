package com.bitsson.gensokyou.block;

import com.bitsson.gensokyou.block.entity.RitualCoreBlockEntity;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.network.ModNetworking;
import com.bitsson.gensokyou.registry.ModBlockEntities;
import com.bitsson.gensokyou.ritual.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/** Running model anchor: BE, menus, battery, behavior and redstone lifecycle. */
public final class ModelRitualCoreBlock extends RitualCoreBlock implements EntityBlock {
    public ModelRitualCoreBlock(Properties properties) {
        // Dynamic shapes have no cached solidity; keep fluids from replacing the model's render owner.
        super(properties.forceSolidOn());
        registerDefaultState(defaultBlockState().setValue(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING, net.minecraft.core.Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(com.bitsson.gensokyou.ritual.model.ModelRitualOrientation.FACING);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RitualCoreBlockEntity(pos, state);
    }
    @Override public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, net.minecraft.world.entity.Entity entity) { return false; }
    @Override public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        var layout = com.bitsson.gensokyou.ritual.model.ModelRitualLayout.at(state);
        return layout == null ? ItemStack.EMPTY : layout.coreStack();
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return ModelRitualAssembly.shape(level, pos); }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return ModelRitualAssembly.collisionShape(level, pos); }
    @Override protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) { return Shapes.empty(); }
    @Override protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) { return 0; }
    @Override protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }
    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) { return List.of(); }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return type == ModBlockEntities.RITUAL_CORE.get()
                ? (BlockEntityTicker<T>) (BlockEntityTicker<RitualCoreBlockEntity>)
                RitualCoreBlockEntity::serverTick
                : null;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos,
                            BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())
                && level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core) {
            if (level instanceof ServerLevel server && state.is(com.bitsson.gensokyou.registry.ModBlocks.DOLL_ORCHESTRATION.get()))
                com.bitsson.gensokyou.ritual.doll.DollJobLedger.revoke(server, pos);
            if (level instanceof ServerLevel server
                    && !com.bitsson.gensokyou.ritual.behavior.WujinzangStorage.onStructureLost(core, server)) {
                throw new IllegalStateException("Core removal refused: inventory preservation is incomplete at " + pos);
            }
            if (level instanceof ServerLevel serverLevel && core.activeMatch() != null) {
                com.bitsson.gensokyou.ritual.RitualBehaviors
                        .get(core.activeMatch().patternId())
                        .ifPresent(behavior -> behavior.onCoreRemoved(
                                serverLevel, pos, core.activeMatch(), core));
            }
            ItemStack battery = core.batteryStack();
            if (!battery.isEmpty()) {
                core.setBatteryStack(ItemStack.EMPTY);
                level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level,
                        pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, battery));
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /**
     * 红石上升沿：邻居信号 0→>0 跳变时回调当前行为。
     *
     * <p>三条优先级：
     * <ol>
     *   <li>行为自行覆写了 {@code onRedstonePulse} → 只调它（覆写优先）；</li>
     *   <li>否则 {@code redstoneTriggersUiAction()} 为真 → 代管触发其首个可用操作
     *       （"能手动点按钮的仪式也能用红石控制"的通用口径）；</li>
     *   <li>否则不响应。</li>
     * </ol>
     * 常亮保持与下降沿不触发；标志持久化，防卸载重载后常亮信号误触一次。
     */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos,
                                   Block neighborBlock, BlockPos neighborPos,
                                   boolean movedByPiston) {
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel)
                || !(level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core)) {
            return;
        }
        boolean powered = level.hasNeighborSignal(pos);
        if (com.bitsson.gensokyou.ritual.migration.RitualMigration.writing(level) || core.migrationBlocked()) return;
        if (powered == core.wasPowered()) {
            return;
        }
        core.setWasPowered(powered);
        if (powered && core.activeMatch() != null) {
            RitualMatch match = core.activeMatch();
            RitualBehaviors.get(match.patternId())
                    .ifPresent(behavior -> dispatchRedstoneRise(serverLevel, pos, match, core, behavior));
        }
    }

    /**
     * 红石上升沿的分派（包级可见以便单测锁定优先级）。
     *
     * @param player 恒为 {@code null}：红石触发时玩家不在场
     */
    public static void dispatchRedstoneRise(ServerLevel level, BlockPos corePos, RitualMatch match,
                                        RitualCoreBlockEntity core, RitualBehavior behavior) {
        if (declaresOwnRedstoneHandler(behavior)) {
            behavior.onRedstonePulse(level, corePos, match, core);
            return;
        }
        if (!behavior.redstoneTriggersUiAction()) {
            return;
        }
        for (RitualBehavior.UiAction action : behavior.uiActions(level, corePos, match, core, null)) {
            if (action.enabled()) {
                behavior.onUiAction(level, corePos, match, core, null, action.id());
                return;
            }
        }
    }

    /**
     * 行为是否自行覆写了 {@code onRedstonePulse}。
     *
     * <p>用反射判定"声明类"而非"当前值"：源初造化既覆写了该方法又想保留默认触发时，
     * 只有前者能区分二者。缓存结果避免每次红石变化都反射。
     */
    public static boolean declaresOwnRedstoneHandler(RitualBehavior behavior) {
        return OWN_REDSTONE_HANDLERS.computeIfAbsent(behavior.getClass(), type -> {
            try {
                return type.getMethod("onRedstonePulse", ServerLevel.class, BlockPos.class,
                                RitualMatch.class, com.bitsson.gensokyou.ritual.SpiritPowerAccess.class)
                        .getDeclaringClass() != RitualBehavior.class;
            } catch (NoSuchMethodException exception) {
                return false;
            }
        });
    }

    private static final Map<Class<?>, Boolean> OWN_REDSTONE_HANDLERS = new ConcurrentHashMap<>();

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer serverPlayer)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!player.isShiftKeyDown()) return open(serverPlayer, pos)
                ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        return switch (dispatchUse(serverPlayer, pos, stack)) {
            case SUCCESS -> ItemInteractionResult.SUCCESS;
            case FAIL -> ItemInteractionResult.FAIL;
            default -> ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
        return player.isShiftKeyDown() ? dispatchUse(serverPlayer, pos, ItemStack.EMPTY)
                : open(serverPlayer, pos) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    private boolean open(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        var match = ModelRitualAssembly.match(level, pos);
        if (match == null || !(level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core)
                || core.migrationBlocked()) return false;
        boolean terminal = RitualBehaviors.get(match.patternId())
                .map(behavior -> com.bitsson.gensokyou.Gensokyou.id("wujinzang_terminal").equals(behavior.screenMenuId()))
                .orElse(false);
        if (terminal) {
            player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                    (id, inventory, p) -> new com.bitsson.gensokyou.menu.WujinzangTerminalMenu(id, inventory, pos),
                    Component.translatable("container.gensokyou.wujinzang_terminal")), pos);
        } else {
            player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                    (id, inventory, p) -> new RitualCoreMenu(id, inventory, pos),
                    Component.translatable("container.gensokyou.ritual_core")), pos);
        }
        ModNetworking.sendRitualInfo(player, level, pos, core, "");
        return true;
    }

    private InteractionResult dispatchUse(ServerPlayer player, BlockPos pos, ItemStack stack) {
        var level = player.serverLevel();
        var match = ModelRitualAssembly.match(level, pos);
        if (match == null || !(level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core)
                || core.migrationBlocked()) return InteractionResult.PASS;
        return RitualBehaviors.get(match.patternId()).map(behavior -> stack.isEmpty()
                ? behavior.onUseEmptyHand(level, pos, match, core, player)
                : behavior.onUseItem(level, pos, match, core, player, stack)).orElse(InteractionResult.PASS);
    }
}

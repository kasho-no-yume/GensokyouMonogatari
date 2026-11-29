package com.bitsson.gensokyou.ritual.doll;

import com.bitsson.gensokyou.block.entity.RitualPedestalBlockEntity;
import com.bitsson.gensokyou.item.DollItem;
import com.bitsson.gensokyou.item.DollInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.util.UUID;

final class DollBridge {
    private DollBridge() {}
    static UUID identity(RitualPedestalBlockEntity pedestal) {
        if (!(pedestal.getHeld().getItem() instanceof DollItem)) return null;
        boolean fresh = !pedestal.getHeld().has(com.bitsson.gensokyou.registry.ModDataComponents.DOLL_IDENTITY.get());
        UUID id = DollItem.uuid(pedestal.getHeld());
        if (fresh) pedestal.markHeldChanged();
        return id;
    }
    static long seed(RitualPedestalBlockEntity pedestal) { return DollItem.appearanceSeed(pedestal.getHeld()); }

    static List<DollWorkshopState.Step> compile(String source, int budget) {
        var steps = DollProgram.compile(DollSource.parse(source), budget).instructions().stream().map(i -> switch (i) {
            case DollProgram.Transfer t -> new DollWorkshopState.Step(t.direction()==DollProgram.TransferDirection.TAKE?"take":"put",0,"",t.dx(),t.dy(),t.dz(),t.count(),i);
            case DollProgram.MenuTransfer t -> new DollWorkshopState.Step(t.direction()==DollProgram.TransferDirection.TAKE?"menu_take":"menu_put",0,"",t.dx(),t.dy(),t.dz(),t.count(),i);
            case DollProgram.Craft c -> new DollWorkshopState.Step("craft",0,"",0,0,0,c.count(),i);
            case DollProgram.Swap s -> new DollWorkshopState.Step("swap",0,"",0,0,0,1,i);
            case DollProgram.Wait w -> new DollWorkshopState.Step("wait",w.ticks(),"",0,0,0,1,i);
            case DollProgram.Notify n -> new DollWorkshopState.Step("notify",0,n.text(),0,0,0,1,i);
        }).toList();
        for (var step : steps) {
            if (Math.abs((long)step.dx()) > 64 || Math.abs((long)step.dy()) > 64 || Math.abs((long)step.dz()) > 64)
                throw new IllegalArgumentException("目标超出工区：每轴限核心周围 64 格");
        }
        return steps;
    }

    static String execute(ServerLevel level, BlockPos core, RitualPedestalBlockEntity stand,
                          DollWorkshopState.Step step, ServerPlayer owner) {
        ItemStack doll = stand.getHeld();
        if (!(doll.getItem() instanceof DollItem)) return "工位人形已移走";
        if (step.instruction() instanceof DollProgram.Swap swap) {
            DollItem.swapSlots(doll, swap.slot()-1, swap.hand()==DollProgram.Hand.RIGHT?DollInventory.MAIN_HAND_SLOT:DollInventory.OFF_HAND_SLOT);
            stand.markHeldChanged();
            return "";
        }
        DollInventory inventory = DollItem.inventory(doll);
        SimpleContainer bag = new SimpleContainer(DollInventory.BACKPACK_SIZE);
        for (int i=0; i<bag.getContainerSize(); i++) bag.setItem(i, inventory.get(i));
        BlockPos target = core.offset(step.dx(),step.dy(),step.dz());
        String result;
        if (step.instruction() instanceof DollProgram.Transfer || step.instruction() instanceof DollProgram.MenuTransfer) {
            if (!level.hasChunkAt(target) || owner.serverLevel()!=level || owner.isSpectator() || !owner.mayBuild()
                    || !level.mayInteract(owner,target)) return "目标未加载或无权操作";
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(target),
                    net.minecraft.core.Direction.UP,target,false);
            var event = net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                    new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
                            owner,net.minecraft.world.InteractionHand.MAIN_HAND,target,hit));
            if (event.isCanceled() || event.getUseBlock()==net.neoforged.neoforge.common.util.TriState.FALSE)
                return "此处不允许人形操作容器";
        }
        if (step.instruction() instanceof DollProgram.Craft craft) {
            result = DollCrafting.craft(level,bag,ResourceLocation.parse(craft.id()),craft.count());
        } else if (step.instruction() instanceof DollProgram.MenuTransfer mt) {
            result = DollFurnaceMenu.transfer(level,owner,target,bag,mt.slot(),mt.direction()==DollProgram.TransferDirection.PUT,ResourceLocation.parse(mt.id()),mt.count());
        } else if (step.instruction() instanceof DollProgram.Transfer t) {
            var box = DollStorage.open(level,target,owner);
            if (box==null) return "目标不是可访问的已加载箱子或木桶："+target.toShortString();
            DollItemFilter filter;
            if (t.filter().isEmpty()) {
                if (!BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(t.id()))) return "未知物品："+t.id();
                filter = DollItemFilter.byItemId(ResourceLocation.parse(t.id()));
            } else {
                try {
                    filter = DollItemFilter.decode(net.minecraft.nbt.TagParser.parseTag(t.filter()),level.registryAccess()).orElse(null);
                } catch (com.mojang.brigadier.exceptions.CommandSyntaxException malformed) { filter = null; }
                if (filter == null) return "物品筛选条件无效；物品未移动";
            }
            final var condition = filter;
            java.util.function.Predicate<ItemStack> matches = s -> !(s.getItem() instanceof DollItem) && condition.test(s);
            boolean take = t.direction()==DollProgram.TransferDirection.TAKE;
            var from = take?box:bag; var to = take?bag:box;
            int available = 0;
            for (int i=0; i<from.getContainerSize(); i++) if (matches.test(from.getItem(i))) available += from.getItem(i).getCount();
            if (available<t.count()) return "需要 "+t.count()+" 个符合条件的物品，实际只有 "+available+" 个；物品未移动";
            result = DollTransfer.move(from,from.getContainerSize(),to,to.getContainerSize(),matches,t.count())?"":"目标空间不足；物品未移动";
        } else return "无法执行该动作";
        if (!result.isEmpty()) return result;
        for (int i=0;i<bag.getContainerSize();i++) inventory=inventory.with(i,bag.getItem(i));
        inventory.save(doll);
        stand.markHeldChanged();
        return "";
    }
}

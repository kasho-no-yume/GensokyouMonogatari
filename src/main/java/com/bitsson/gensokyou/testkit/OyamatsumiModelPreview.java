package com.bitsson.gensokyou.testkit;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.behavior.ToolSacrificeBehavior;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Opt-in disposable client acceptance; never touches an existing player world. */
@EventBusSubscriber(modid = Gensokyou.MODID, value = Dist.CLIENT)
public final class OyamatsumiModelPreview {
    private static final boolean ENABLED = Boolean.getBoolean("gensokyou.oyamatsumiModelPreview");
    private static boolean launched, modelsVerified;
    private static int tier, stage, age;
    private static CompletableFuture<Void> action;
    private static ModelRitualLayout layout(int tier) { return ModelRitualLayout.byId("gensokyou:oyamatsumi_shrine" + (tier == 0 ? "" : "_t" + tier)); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || tier > 2) return;
        var mc = Minecraft.getInstance();
        if (!launched && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) && mc.getOverlay() == null) {
            launched = true; mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(8); mc.options.simulationDistance().set(8);
            mc.options.fov().set(70); mc.options.guiScale().set(3);
            var rules = new GameRules(); rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null); rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);
            mc.createWorldOpenFlows().createFreshLevel("oyamatsumi-" + UUID.randomUUID(),
                    new LevelSettings("Oyamatsumi model acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1701,false,false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
        if (!modelsVerified) {
            modelsVerified = true;
            Set<List<String>> variants = new HashSet<>();
            for (int t = 0; t <= 2; t++) {
                var model = mc.getItemRenderer().getModel(layout(t).coreStack(), mc.level, null, 0);
                var geometry = model.getQuads(null,null,net.minecraft.util.RandomSource.create(0)).stream()
                        .map(q -> q.getSprite().contents().name() + ":" + Arrays.toString(q.getVertices())).toList();
                if (geometry.size() < 500 || !variants.add(geometry)) throw new IllegalStateException("Missing/distorted shared core inventory variant T" + t);
                Gensokyou.LOGGER.info("[OYAMATSUMI-CLIENT] T{} shared item/model/name PASS: {}", t, layout(t).coreStack().getHoverName().getString());
            }
        }
        if (action != null) {
            if (!action.isDone()) return;
            try { action.join(); }
            catch (RuntimeException failure) { Gensokyou.LOGGER.error("[OYAMATSUMI-CLIENT] FAIL tier={} stage={}",tier,stage,failure); tier=3; mc.stop(); return; }
            action=null; age=0;
        }
        if (++age < 60 && stage != 0) return;
        int t=tier; var at=new BlockPos(t*48,100,0); var uuid=mc.player.getUUID();
        if (stage == 0) {
            action=CompletableFuture.runAsync(() -> {
                var player=server.getPlayerList().getPlayer(uuid); var world=player.serverLevel(); var layout=layout(t);
                player.closeContainer(); player.setGameMode(GameType.CREATIVE); player.getAbilities().flying=true; player.onUpdateAbilities(); player.setNoGravity(true);
                world.setDayTime(1000); world.setWeatherParameters(0,6000,false,false);
                for (BlockPos pos:layout.targets(at).keySet()) world.getChunk(pos.getX()>>4,pos.getZ()>>4);
                world.setBlockAndUpdate(at.below(),Blocks.SMOOTH_STONE.defaultBlockState());
                var tab=ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(),true,world.registryAccess()));
                var stack=tab.getDisplayItems().stream().filter(s -> com.bitsson.gensokyou.item.ModelRitualCoreItem.layout(s)==layout).findFirst().orElseThrow().copy();
                player.setItemInHand(InteractionHand.MAIN_HAND,stack);
                player.gameMode.useItemOn(player,world,stack,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atBottomCenterOf(at),Direction.UP,at.below(),false));
                player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                if (!(world.getBlockEntity(at) instanceof PackedRitualBlockEntity)) throw new IllegalStateException("Preview not placed");
                overview(player,at,layout);
            },server); stage=1;
        } else if (stage == 1) {
            capture(mc,"preview"); mc.options.hideGui=true;
            action=CompletableFuture.runAsync(() -> {
                var player=server.getPlayerList().getPlayer(uuid); var world=player.serverLevel();
                player.teleportTo(world,at.getX()+.5,at.getY()+1,at.getZ()+3,180,10);
                player.gameMode.useItemOn(player,world,ItemStack.EMPTY,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false));
                if (!(world.getBlockEntity(at) instanceof RitualCoreBlockEntity)) throw new IllegalStateException("Preview not expanded");
                overview(player,at,layout(t));
            },server); stage=2;
        } else if (stage == 2) {
            capture(mc,"empty-idle");
            action=CompletableFuture.runAsync(() -> {
                var player=server.getPlayerList().getPlayer(uuid); var world=player.serverLevel(); var core=(RitualCoreBlockEntity)world.getBlockEntity(at);
                Item[] items={Items.IRON_PICKAXE,Items.DIAMOND_PICKAXE,Items.DRAGON_HEAD,ModItems.GUIDE_BOOK.get(),ModItems.FAIRY_NECTAR.get(),Items.WITHER_SKELETON_SKULL};
                for (int i=0;i<core.pedestalPositions().size();i++) ((RitualPedestalBlockEntity)world.getBlockEntity(core.pedestalPositions().get(i))).setHeld(new ItemStack(items[i%items.length]));
            },server); stage=3;
        } else if (stage == 3) {
            capture(mc,"full-idle"); mc.options.hideGui=false;
            action=CompletableFuture.runAsync(() -> {
                var player=server.getPlayerList().getPlayer(uuid); var world=player.serverLevel(); var core=(RitualCoreBlockEntity)world.getBlockEntity(at);
                for (var pos:core.pedestalPositions()) ((RitualPedestalBlockEntity)world.getBlockEntity(pos)).setHeld(ItemStack.EMPTY);
                ((RitualPedestalBlockEntity)world.getBlockEntity(core.pedestalPositions().getFirst())).setHeld(new ItemStack(Items.IRON_PICKAXE));
                core.receive(ToolSacrificeBehavior.spiritCost(t)+77);
                player.teleportTo(world,at.getX()+.5,at.getY()+1,at.getZ()+3,180,10);
                player.gameMode.useItemOn(player,world,ItemStack.EMPTY,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false));
                if (!(player.containerMenu instanceof RitualCoreMenu) || !player.containerMenu.clickMenuButton(player,RitualCoreMenu.BUTTON_START)) throw new IllegalStateException("Original GUI start failed");
            },server); stage=4;
        } else if (stage == 4) {
            if (!(mc.screen instanceof com.bitsson.gensokyou.client.screen.RitualCoreScreen)) { Gensokyou.LOGGER.error("[OYAMATSUMI-CLIENT] Original screen absent T{}",tier); tier=3; mc.stop(); return; }
            capture(mc,"business-gui");
            action=CompletableFuture.runAsync(() -> {
                var player=server.getPlayerList().getPlayer(uuid); var world=player.serverLevel(); var core=(RitualCoreBlockEntity)world.getBlockEntity(at);
                if (core.getStored()!=77 || !((RitualPedestalBlockEntity)world.getBlockEntity(core.pedestalPositions().getFirst())).getHeld().isEmpty()) throw new IllegalStateException("Actual sacrifice/debit failed");
                Gensokyou.LOGGER.info("[OYAMATSUMI-CLIENT] T{} original GUI/tool/debit PASS",t);
                player.containerMenu.clickMenuButton(player,RitualCoreMenu.BUTTON_STOP);
                if (!player.containerMenu.clickMenuButton(player,RitualMigration.BUTTON_MIGRATE)) throw new IllegalStateException("GUI migration failed");
            },server); stage=5;
        } else if (stage == 5) {
            action=CompletableFuture.runAsync(() -> {
                var player=server.getPlayerList().getPlayer(uuid); var world=player.serverLevel();
                if (!world.getBlockState(at).isAir()) throw new IllegalStateException("Migration did not remove model");
                var record=MigrationLedger.get(world).records().stream().filter(r -> r.stage()==MigrationLedger.Stage.SEALED && r.data().getLong("Source")==at.asLong()).reduce((a,b)->b).orElseThrow();
                player.setItemInHand(InteractionHand.MAIN_HAND,RitualMigration.voucher(record.token()));
                player.gameMode.useItemOn(player,world,player.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atBottomCenterOf(at),Direction.UP,at.below(),false));
                player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                player.gameMode.useItemOn(player,world,ItemStack.EMPTY,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false));
                if (record.stage()!=MigrationLedger.Stage.COMPLETED || ((RitualCoreBlockEntity)world.getBlockEntity(at)).getStored()!=77) throw new IllegalStateException("Voucher replay/cache failed");
                Gensokyou.LOGGER.info("[OYAMATSUMI-CLIENT] T{} original GUI migration/replay PASS",t);
                overview(player,at,layout(t));
            },server); mc.options.hideGui=true; stage=6;
        } else {
            capture(mc,"restored");
            if (++tier > 2) { Gensokyou.LOGGER.info("[OYAMATSUMI-CLIENT] Three-tier acceptance PASS"); mc.stop(); }
            else { stage=0; age=0; }
        }
    }
    private static void overview(net.minecraft.server.level.ServerPlayer player,BlockPos at,ModelRitualLayout layout) {
        double height=layout.bounds().maxY, distance=Math.max(8,Math.max(height*1.8,layout.bounds().getXsize()*1.4));
        player.teleportTo(player.serverLevel(),at.getX()+distance*.58,at.getY()+height*.7+1,at.getZ()+distance,150,12);
    }
    private static void capture(Minecraft mc,String name) { Screenshot.grab(mc.gameDirectory,"oyamatsumi-t"+tier+"-"+name+".png",mc.getMainRenderTarget(),result -> {}); }
    private OyamatsumiModelPreview() {}
}

package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.ModelRitualAssembly;
import com.bitsson.gensokyou.block.entity.*;
import com.bitsson.gensokyou.config.GensokyouServerConfig;
import com.bitsson.gensokyou.item.ModelRitualCoreItem;
import com.bitsson.gensokyou.menu.RitualCoreMenu;
import com.bitsson.gensokyou.registry.*;
import com.bitsson.gensokyou.ritual.*;
import com.bitsson.gensokyou.ritual.behavior.*;
import com.bitsson.gensokyou.ritual.migration.*;
import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import com.bitsson.gensokyou.spirit.SpiritCoreItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;

import java.util.*;
import java.util.stream.Collectors;

/** Actual world acceptance of the four delivered families and every authored tier. */
@GameTestHolder("gensokyou_models")
@PrefixGameTestTemplate(false)
public final class ResourceSacrificeModelGameTests {
    enum Family {
        KUKUNOCHI("kukunochi_grove", Items.DIAMOND_AXE, Items.IRON_AXE),
        KAYANOHIME("kayanohime_arbor", Items.DIAMOND_HOE, Items.IRON_HOE),
        WATATSUMI("watatsumi_sanctuary", Items.FISHING_ROD, Items.FISHING_ROD),
        HANIYASU("haniyasu_kiln", Items.DIAMOND_SHOVEL, Items.IRON_SHOVEL);
        final String id; final Item diamond, iron;
        Family(String id, Item diamond, Item iron) { this.id=id; this.diamond=diamond; this.iron=iron; }
        ModelRitualLayout layout(int tier) { return ModelRitualLayout.byId("gensokyou:" + id + (tier == 0 ? "" : "_t" + tier)); }
    }
    private static final String TEMPLATE = "gensokyou_models:test/model_ritual";
    private static final int FLAGS = 2 | 16 | 32;

    @GameTestGenerator public static Collection<TestFunction> tiers() {
        List<TestFunction> tests = new ArrayList<>();
        for (var family : Family.values()) for (int tier = 0; tier <= 2; tier++) {
            int t=tier; String name="gensokyou_models:" + family.id + "_t" + tier;
            tests.add(new TestFunction("modelRitual", name+"_business", TEMPLATE, 400, 0, true, h -> business(h,family,t)));
            tests.add(new TestFunction("modelRitual", name+"_migration", TEMPLATE, 400, 0, true, h -> migration(h,family,t)));
            tests.add(new TestFunction("modelRitual", name+"_protection", TEMPLATE, 400, 0, true, h -> protection(h,family,t)));
        }
        tests.add(new TestFunction("modelRitual", "gensokyou_models:resource_models_recipes_creative", TEMPLATE, 400,0,true,ResourceSacrificeModelGameTests::recipes));
        for (int tier=1;tier<=2;tier++) {
            int t=tier;
            tests.add(new TestFunction("modelRitual", "gensokyou_models:haniyasu_t"+t+"_mixed_rims",TEMPLATE,400,0,true,h -> mixedRims(h,t)));
        }
        return tests;
    }
    private static void tick(RitualCoreBlockEntity core,int count) {
        for (int i=0;i<count;i++) RitualCoreBlockEntity.serverTick(core.getLevel(),core.getBlockPos(),core.getBlockState(),core);
    }
    private static FakePlayer actor(ServerLevel world,BlockPos at) {
        var p=new FakePlayer(world,new GameProfile(UUID.randomUUID(),"resource-model"));
        p.getAbilities().mayBuild=true; p.setPos(at.getX()+.5,at.getY()+1,at.getZ()+2); return p;
    }
    private static PackedRitualBlockEntity fresh(GameTestHelper h,Family family,int tier,BlockPos at,FakePlayer player) {
        var world=h.getLevel(); var layout=family.layout(tier);
        ModelRitualFrameworkGameTests.loadNeighborFixtures(world,at);
        for (var pos:layout.targets(at).keySet()) world.getChunk(pos.getX()>>4,pos.getZ()>>4);
        world.setBlock(at.below(),Blocks.STONE.defaultBlockState(),FLAGS);
        player.setItemInHand(InteractionHand.MAIN_HAND,layout.coreStack());
        player.gameMode.useItemOn(player,world,player.getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(at),Direction.UP,at.below(),false));
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity,"shared core first places a dormant preview");
        var packed=(PackedRitualBlockEntity)world.getBlockEntity(at);
        h.assertTrue(player.getMainHandItem().isEmpty() && packed.token()==null,"fresh survival core consumed once, no fabricated migration voucher");
        h.assertValueEqual(ModelRitualCoreItem.layout(packed.packageStack()),layout,"exact family/tier retained in preview");
        return packed;
    }
    private static RitualCoreBlockEntity build(GameTestHelper h,Family family,int tier,BlockPos at,FakePlayer player) {
        RitualMigration.useFresh(player,at,fresh(h,family,tier,at,player));
        h.assertTrue(h.getLevel().getBlockEntity(at) instanceof RitualCoreBlockEntity,"confirmation expands the real model");
        var core=(RitualCoreBlockEntity)h.getLevel().getBlockEntity(at); tick(core,20);
        h.assertTrue(core.activeMatch()!=null && core.activeMatch().isModel(),"forms an independent model match");
        h.assertValueEqual(ModelRitualLayout.forMatch(core.activeMatch()),family.layout(tier),"business, layout, tier and version agree");
        h.assertValueEqual(core.getCapacity(),RitualCoreBlockEntity.sacrificeCapacity(tier),"original spirit capacity");
        h.assertValueEqual(core.pedestalPositions(),family.layout(tier).pedestalPositions(at),"authored logical order retained");
        return core;
    }
    private static RitualPedestalBlockEntity pedestal(ServerLevel w,BlockPos p) { return (RitualPedestalBlockEntity)w.getBlockEntity(p); }
    private static List<ItemEntity> drops(ServerLevel w,BlockPos p) { return w.getEntitiesOfClass(ItemEntity.class,new AABB(p).inflate(8)); }
    private static ItemStack named(String name) { var stack=new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_NAME,Component.literal(name)); return stack; }

    static void business(GameTestHelper h,Family family,int tier) {
        var world=h.getLevel(); var at=h.absolutePos(new BlockPos(16,3,16)); var player=actor(world,at);
        var core=build(h,family,tier,at,player); var layout=family.layout(tier);
        int count=family==Family.WATATSUMI?4:4*(tier+1); h.assertValueEqual(core.pedestalPositions().size(),count,"family-specific offering count");
        var body=layout.cells().values().stream().filter(c -> c.slot()<0 && c.offeringHits().isEmpty() && !c.offset().equals(BlockPos.ZERO)).findFirst().orElseThrow();
        var handler=Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK,at.offset(body.offset()),Direction.UP));
        h.assertValueEqual(handler.getSlots(),count,"one shared logical offering handler");
        for (int i=0;i<count;i++) {
            int slot=i; var cell=layout.cells().values().stream().filter(c -> c.slot()==slot && c.offeringHits().isEmpty()).findFirst().orElseThrow();
            var hit=at.offset(cell.offset()); var stack=named("distinct-"+i); player.setItemInHand(InteractionHand.MAIN_HAND,stack.copy());
            player.gameMode.useItemOn(player,world,player.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(hit),Direction.UP,hit,false));
            h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(handler.getStackInSlot(i),stack),"rim resolves exact authored inventory");
            h.assertTrue(ItemStack.isSameItemSameComponents(handler.extractItem(i,1,false),stack) && handler.extractItem(i,1,false).isEmpty(),"each distinct offering returned once");
        }
        var menu=new RitualCoreMenu(1,player.getInventory(),at); player.containerMenu=menu;
        player.setPos(at.getX()+layout.bounds().maxX+1,at.getY()+1,at.getZ()+.5);
        h.assertTrue(menu.stillValid(player) && menu.coreSocketShown(),"original menu and spirit socket usable at outer edge");
        h.assertTrue(menu.getSlot(0).mayPlace(new ItemStack(ModItems.SPIRIT_CORES.getFirst().get())),"original battery slot accepts spirit cores");
        int last=count-1;
        pedestal(world,core.pedestalPositions().get(last)).setHeld(new ItemStack(family.diamond));
        h.assertTrue(menu.clickMenuButton(player,RitualCoreMenu.BUTTON_START),"original GUI start"); tick(core,1);
        h.assertTrue(drops(world,at).isEmpty() && !pedestal(world,core.pedestalPositions().get(last)).getHeld().isEmpty(),"insufficient power is atomic");
        for (int round=0;round<2;round++) {
            Item[] tokens=round==0?new Item[]{Items.WITHER_SKELETON_SKULL,Items.WITHER_SKELETON_SKULL,Items.WITHER_SKELETON_SKULL}
                    :new Item[]{Items.DRAGON_HEAD,ModItems.GUIDE_BOOK.get(),ModItems.FAIRY_NECTAR.get()};
            for(int i=0;i<3;i++) pedestal(world,core.pedestalPositions().get(i)).setHeld(new ItemStack(tokens[i]));
            var tool=new ItemStack(round==0?family.diamond:family.iron); pedestal(world,core.pedestalPositions().get(last)).setHeld(tool);
            long cost=ToolSacrificeBehavior.spiritCost(tier); core.receive(cost+(round==0?77:0)); long before=core.getStored();
            core.setActionCooldown(0);
            long seed=20261201L+tier+round*100; FishingExpected expected=null;
            double bonusChance = GensokyouServerConfig.WATATSUMI_BONUS_CHANCE.get();
            if (family == Family.WATATSUMI) {
                GensokyouServerConfig.WATATSUMI_BONUS_CHANCE.set(round == 1 && tier == 2 ? 1.0 : 0.0);
                try {
                    expected = fishingExpected(world, at, tool, tier, seed, round == 1);
                } finally {
                    GensokyouServerConfig.WATATSUMI_BONUS_CHANCE.set(bonusChance);
                }
            }
            List<ItemStack> regular;
            List<List<RitualLootTable.Weighted>> tokenPools;
            if (expected != null) {
                regular = expected.outputs();
                var special = WatatsumiSpecialLootLoader.table();
                tokenPools = round == 1 ? List.of(special.gensokyouLow(), special.gensokyouHigh()) : List.of();
            } else {
                var table = RitualLootLoader.byPattern(layout.pattern()).orElseThrow();
                String material = round == 0 ? "diamond" : "iron";
                world.random.setSeed(seed); world.random.nextInt(1);
                var rolled = RitualLootTable.rollMany(ToolSacrificeBehavior.poolFor(table, material,
                        round == 0, round == 1, round == 1, round == 1),
                        ToolSacrificeBehavior.producedCount(tier), world.random);
                regular = rolled.entrySet().stream().map(e -> new ItemStack(e.getKey(), e.getValue())).toList();
                var materialTable = table.table(material).orElseThrow();
                tokenPools = round == 0 ? List.of(materialTable.nether())
                        : List.of(materialTable.end(), table.gensokyouLow(), table.gensokyouHigh());
            }
            world.random.setSeed(seed);
            if (family == Family.WATATSUMI) {
                GensokyouServerConfig.WATATSUMI_BONUS_CHANCE.set(round == 1 && tier == 2 ? 1.0 : 0.0);
            }
            try {
                tick(core, 1);
            } finally {
                if (family == Family.WATATSUMI) GensokyouServerConfig.WATATSUMI_BONUS_CHANCE.set(bonusChance);
            }
            h.assertValueEqual(core.getStored(),before-cost,"exact original spirit debit");
            h.assertTrue(pedestal(world,core.pedestalPositions().get(last)).getHeld().isEmpty(),"last logical slot tool consumed once");
            for(int i=0;i<3;i++) h.assertTrue(pedestal(world,core.pedestalPositions().get(i)).getHeld().is(tokens[i]),"unlock tokens never consumed");
            if(expected!=null) {
                h.assertValueEqual(core.actionCooldown(),WatatsumiBehavior.cooldownTicks(expected.bonus()),"original fishing cooldown");
            } else {
                var table=RitualLootLoader.byPattern(layout.pattern()).orElseThrow();
                var pool=ToolSacrificeBehavior.poolFor(table,round==0?"diamond":"iron",round==0,round==1,round==1,round==1).stream().map(RitualLootTable.Weighted::item).collect(Collectors.toSet());
                h.assertTrue(drops(world,at).stream().allMatch(e -> pool.contains(e.getItem().getItem())),"outputs stay inside the original material/token pool");
                h.assertValueEqual(core.actionCooldown(), GensokyouServerConfig.SACRIFICE_COOLDOWN_TICKS.get(), "original tool cooldown");
            }
            assertTokenOutput(h, drops(world, at).stream().map(ItemEntity::getItem).toList(), regular, tokenPools, tier);
            // A second tool cannot settle during the newly installed cooldown.
            pedestal(world, core.pedestalPositions().get(last)).setHeld(new ItemStack(family.iron));
            int outputBeforeCooldown = drops(world, at).stream().mapToInt(e -> e.getItem().getCount()).sum();
            long spiritBeforeCooldown = core.getStored();
            tick(core, 1);
            h.assertValueEqual(drops(world, at).stream().mapToInt(e -> e.getItem().getCount()).sum(), outputBeforeCooldown, "cooldown produces no extra output");
            h.assertValueEqual(core.getStored(), spiritBeforeCooldown, "cooldown makes no additional debit");
            h.assertTrue(!pedestal(world, core.pedestalPositions().get(last)).getHeld().isEmpty(), "cooldown retains the next tool");
            var replica=new RitualCoreBlockEntity(at,core.getBlockState()); replica.loadWithComponents(core.getUpdateTag(world.registryAccess()),world.registryAccess());
            h.assertValueEqual(replica.renderState().kind(),RitualRenderState.KIND_SACRIFICE,"settlement FX reaches client update tag");
            drops(world,at).forEach(ItemEntity::discard);
            h.assertTrue(menu.clickMenuButton(player,RitualCoreMenu.BUTTON_STOP),"stop works");
            pedestal(world,core.pedestalPositions().get(last)).setHeld(new ItemStack(family.iron)); core.setActionCooldown(0); tick(core,1);
            h.assertTrue(drops(world,at).isEmpty() && !pedestal(world,core.pedestalPositions().get(last)).getHeld().isEmpty(),"stopped ritual cannot settle");
            if(round==0) h.assertTrue(menu.clickMenuButton(player,RitualCoreMenu.BUTTON_START),"restart works");
        }
        Gensokyou.LOGGER.info("[RESOURCE-MODEL] {} T{} slots={} cost={} business PASS",family.id,tier,count,ToolSacrificeBehavior.spiritCost(tier)); h.succeed();
    }
    private record FishingExpected(List<ItemStack> outputs,boolean bonus) {}
    private static FishingExpected fishingExpected(ServerLevel world,BlockPos at,ItemStack rod,int tier,long seed,boolean unlocked) {
        world.random.setSeed(seed); world.random.nextInt(1); // original behavior selects one of the available rods
        List<ItemStack> result=new ArrayList<>(WatatsumiBehavior.rollFishing(world,at,rod,WatatsumiBehavior.fishingCount(tier),WatatsumiBehavior.treasureUnlocked(tier)));
        if(WatatsumiBehavior.specialUnlocked(tier)) result.addAll(WatatsumiBehavior.rollSpecial(world,WatatsumiBehavior.specialCount(tier),unlocked,unlocked));
        boolean bonus=tier>=2 && world.random.nextDouble()<GensokyouServerConfig.WATATSUMI_BONUS_CHANCE.get();
        if(bonus) result.addAll(WatatsumiBehavior.rollBuriedTreasure(world,at)); return new FishingExpected(result,bonus);
    }
    private static Map<String,Integer> stacks(ServerLevel world,List<ItemStack> stacks) {
        Map<String,Integer> result=new TreeMap<>(); for(var stack:stacks) if(!stack.isEmpty()) result.merge(stack.copyWithCount(1).save(world.registryAccess()).toString(),stack.getCount(),Integer::sum); return result;
    }

    /** Checks real outputs independently of the production supplement implementation. */
    static void assertTokenOutput(GameTestHelper h, List<ItemStack> actual, List<ItemStack> regular,
                                  List<List<RitualLootTable.Weighted>> tokenPools, int tier) {
        var actualStacks = stacks(h.getLevel(), actual);
        stacks(h.getLevel(), regular).forEach((identity, count) ->
                h.assertTrue(actualStacks.getOrDefault(identity, 0) >= count, "regular item counts and components survive supplementation"));
        int extra = 0;
        int minimum = new int[]{1, 2, 4}[tier];
        for (var pool : tokenPools) {
            var members = pool.stream().filter(w -> w.weight() > 0).map(RitualLootTable.Weighted::item).collect(Collectors.toSet());
            if (members.isEmpty()) continue;
            int before = regular.stream().filter(s -> members.contains(s.getItem())).mapToInt(ItemStack::getCount).sum();
            int after = actual.stream().filter(s -> members.contains(s.getItem())).mapToInt(ItemStack::getCount).sum();
            h.assertValueEqual(after, Math.max(minimum, before), "each unlocked token pool receives exactly its deficit");
            extra += Math.max(0, minimum - before);
        }
        h.assertValueEqual(actual.stream().mapToInt(ItemStack::getCount).sum(),
                regular.stream().mapToInt(ItemStack::getCount).sum() + extra, "final output is regular output plus token deficits");
        h.assertTrue(actual.stream().allMatch(s -> s.getCount() <= s.getMaxStackSize()), "all actual drops use legal stack sizes");
    }

    static void migration(GameTestHelper h,Family family,int tier) {
        var world=h.getLevel(); var at=h.absolutePos(new BlockPos(16,3,16)); var player=actor(world,at); var core=build(h,family,tier,at,player); var layout=family.layout(tier);
        core.receive(321); core.setActionCooldown(123);
        var battery=new ItemStack(ModItems.SPIRIT_CORES.getFirst().get()); SpiritCoreItem.receive(battery,4321); core.setBatteryStack(battery);
        List<ItemStack> offerings=new ArrayList<>();
        for(int i=0;i<layout.slots().size();i++) {var stack=named("migration-"+i); offerings.add(stack); pedestal(world,core.pedestalPositions().get(i)).setHeld(stack.copy());}
        var positions=layout.cells().keySet().stream().map(at::offset).toList();
        RitualMigration.persistWorld(world,MigrationContents.snapshot(world,positions)); ModelRitualGameTests.reloadBEs(world,positions);
        core=(RitualCoreBlockEntity)world.getBlockEntity(at); h.assertValueEqual(core.actionCooldown(),123,"cooldown persists through NBT reload"); tick(core,20);
        var stale=Objects.requireNonNull(world.getCapability(Capabilities.ItemHandler.BLOCK,at,Direction.UP));
        for(int i=0;i<offerings.size();i++) h.assertTrue(ItemStack.isSameItemSameComponents(stale.getStackInSlot(i),offerings.get(i)),"all slots survive reload");
        var menu=new RitualCoreMenu(1,player.getInventory(),at); player.containerMenu=menu;
        h.assertTrue(menu.clickMenuButton(player,RitualMigration.BUTTON_MIGRATE),"original GUI seals model");
        h.assertTrue(world.getBlockState(at).isAir() && stale.getSlots()==0,"old assembly and cached handler invalidated");
        for(var stack:offerings) h.assertValueEqual(drops(world,at).stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s,stack)).mapToInt(ItemStack::getCount).sum(),1,"each offering returned exactly once");
        h.assertValueEqual(drops(world,at).stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s,battery)).mapToInt(ItemStack::getCount).sum(),1,"charged battery returned once");
        var token=drops(world,at).stream().map(ItemEntity::getItem).filter(s -> s.has(ModDataComponents.RITUAL_MIGRATION.get())).map(s -> s.get(ModDataComponents.RITUAL_MIGRATION.get())).findFirst().orElseThrow();
        var record=MigrationLedger.get(world).record(token.id()); h.assertValueEqual(record.data().getCompound("Structure"),layout.structure(),"exact layout fingerprint travels with voucher");
        world.setBlock(at,ModBlocks.PACKED_RITUAL.get().defaultBlockState(),FLAGS); ((PackedRitualBlockEntity)world.getBlockEntity(at)).setToken(token); RitualMigration.use(player,at,token);
        h.assertValueEqual(record.stage(),MigrationLedger.Stage.COMPLETED,"restore commits");
        var restored=(RitualCoreBlockEntity)world.getBlockEntity(at); tick(restored,20);
        h.assertValueEqual(restored.getStored(),321L,"cache conserved");
        h.assertTrue(restored.batteryStack().isEmpty() && restored.pedestalPositions().stream().allMatch(p -> pedestal(world,p).getHeld().isEmpty()),"physical returns never duplicated");
        RitualMigration.use(player,at,token); h.assertValueEqual(restored.getStored(),321L,"spent voucher inert");
        Gensokyou.LOGGER.info("[RESOURCE-MODEL] {} T{} reload/migration PASS",family.id,tier); h.succeed();
    }
    private static void protection(GameTestHelper h,Family family,int tier) {
        var world=h.getLevel(); var at=h.absolutePos(new BlockPos(16,3,16)); var player=actor(world,at); var layout=family.layout(tier); var packed=fresh(h,family,tier,at,player);
        var obstacle=layout.targets(at).entrySet().stream().filter(e -> e.getValue().isAir()).findFirst().orElseThrow().getKey();
        world.setBlock(obstacle,Blocks.CHEST.defaultBlockState(),FLAGS); RitualMigration.useFresh(player,at,packed);
        h.assertTrue(world.getBlockEntity(at)==packed && world.getBlockState(obstacle).is(Blocks.CHEST),"protected containers not overwritten");
        world.setBlock(obstacle,Blocks.STONE.defaultBlockState(),FLAGS); RitualMigration.useFresh(player,at,packed);
        h.assertTrue(world.getBlockEntity(at)==packed,"ordinary obstruction requires explicit confirmation"); RitualMigration.useFresh(player,at,packed);
        var core=(RitualCoreBlockEntity)world.getBlockEntity(at); tick(core,20); core.receive(987);
        var token=RitualMigration.pack(player,core,s -> {}); var record=MigrationLedger.get(world).record(token.id());
        world.setBlock(at,ModBlocks.PACKED_RITUAL.get().defaultBlockState(),FLAGS); ((PackedRitualBlockEntity)world.getBlockEntity(at)).setToken(token);
        try {RitualMigration.expand(player,at,record,RitualMigration.expansionPlan(world,at,record),List.of(),s -> {if(s.equals("target_written")) throw new IllegalStateException("resource-model rollback");}); h.fail("injected failure did not throw");}
        catch(IllegalStateException expected) {h.assertValueEqual(expected.getMessage(),"resource-model rollback","correct injected stage");}
        h.assertTrue(world.getBlockEntity(at) instanceof PackedRitualBlockEntity && record.stage()==MigrationLedger.Stage.SEALED,"rollback retains package and sealed voucher");
        RitualMigration.use(player,at,token); h.assertValueEqual(((RitualCoreBlockEntity)world.getBlockEntity(at)).getStored(),987L,"retry restores exactly once"); h.succeed();
    }
    private static void mixedRims(GameTestHelper h,int tier) {
        var world=h.getLevel(); var at=h.absolutePos(new BlockPos(16,3,16)); var player=actor(world,at); var core=build(h,Family.HANIYASU,tier,at,player); var layout=Family.HANIYASU.layout(tier); int hits=0;
        for(var cell:layout.cells().values()) for(var region:cell.offeringHits().entrySet()) {
            var box=region.getValue().getFirst(); var center=box.getCenter(); var pos=at.offset(cell.offset());
            var point=center.add(pos.getX(),pos.getY(),pos.getZ()); int logical=layout.logicalSlot(region.getKey()); var expected=core.pedestalPositions().get(logical);
            h.assertValueEqual(ModelRitualAssembly.pedestalAt(world,pos,point),expected,"sub-cell hit identifies exact tiered offering");
            var stack=named("mixed-"+hits++); player.setItemInHand(InteractionHand.MAIN_HAND,stack.copy());
            var hit=new BlockHitResult(point,Direction.UP,pos,false);
            player.gameMode.useItemOn(player,world,player.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
            h.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(pedestal(world,expected).getHeld(),stack),"held-item click never crosses upper/lower tray inventories");
            player.gameMode.useItemOn(player,world,ItemStack.EMPTY,InteractionHand.MAIN_HAND,hit);
            h.assertTrue(pedestal(world,expected).getHeld().isEmpty() && core.pedestalPositions().stream().allMatch(p -> pedestal(world,p).getHeld().isEmpty()),"empty-hand take leaves no crossed or duplicate inventory");
        }
        h.assertTrue(hits>0,"actual shared-cell layout tested"); Gensokyou.LOGGER.info("[RESOURCE-MODEL] haniyasu T{} mixed-rim clicks={} PASS",tier,hits); h.succeed();
    }
    private static void recipes(GameTestHelper h) {
        var world=h.getLevel(); var tab=ModCreativeTabs.RITUAL_CORES_TAB.get(); tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(),true,world.registryAccess()));
        var display=new ArrayList<>(tab.getDisplayItems()); h.assertValueEqual(display.size(),ModelRitualLayout.all().size(),"every registered layout displayed once");
        for(var family:Family.values()) {int previous=-1; for(int tier=0;tier<=2;tier++) {
            var layout=family.layout(tier); int index=java.util.stream.IntStream.range(0,display.size()).filter(i -> ModelRitualCoreItem.layout(display.get(i))==layout).findFirst().orElseThrow();
            h.assertTrue(previous<0 || index==previous+1,"family grouped in ascending tiers"); previous=index;
            var output=display.get(index); h.assertTrue(output.is(ModItems.MODEL_RITUAL_CORE.get()) && !output.has(ModDataComponents.RITUAL_MIGRATION.get()),"fresh shared component core");
            h.assertValueEqual(ModelRitualCoreItem.layout(ItemStack.parse(world.registryAccess(),output.save(world.registryAccess())).orElseThrow()),layout,"layout component serializes");
            var recipe=RitualWorkbenchRecipeTestSupport.recipe(h,world,layout);
            var input=RitualWorkbenchRecipeTestSupport.filled(recipe);
            input.getStackInSlot(recipe.cells().getFirst().slot()).set(DataComponents.CUSTOM_NAME,Component.literal("must not copy"));
            h.assertTrue(recipe.matches(input,world),"ordered workbench recipe matches");
            var result=recipe.assemble(input,world.registryAccess());
            h.assertTrue(ModelRitualCoreItem.layout(result)==layout && !result.has(DataComponents.CUSTOM_NAME) && !result.has(ModDataComponents.RITUAL_MIGRATION.get()),"crafting always produces new empty core");
            if(tier>0) {
                int prior=RitualWorkbenchRecipeTestSupport.coreSlot(input);
                h.assertTrue(prior>=0,"higher-tier recipe contains the preceding core");
                for(var wrong:List.of(layout.coreStack(),ModelRitualLayout.kagutsuchi(tier-1).coreStack(),new ItemStack(ModItems.MODEL_RITUAL_CORE.get()),RitualMigration.voucher(new MigrationToken(UUID.randomUUID(),layout.pattern(),tier-1)))) {
                    input.setStackInSlot(prior,wrong); h.assertFalse(recipe.matches(input,world),"wrong tier, family, bare shared item or migration voucher rejected");
                }
                input.setStackInSlot(prior,family.layout(tier-1).coreStack()); h.assertTrue(recipe.matches(input,world),"exact preceding identity accepted");
            }
        }} h.succeed();
    }
    private ResourceSacrificeModelGameTests() {}
}

package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.ritual.model.ModelRitualLayout;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

/** Own namespace/world: clearing old reference templates must never perturb another test batch. */
@GameTestHolder("gensokyou_model_only")
@PrefixGameTestTemplate(false)
public final class ModelRitualIndependentGameTests {
    private static final String TEMPLATE = "gensokyou_model_only:test/model_ritual";
    @GameTestGenerator public static Collection<TestFunction> modelOnly() {
        List<TestFunction> tests = new ArrayList<>();
        if (Boolean.getBoolean("gensokyou.sairEnergyModelTestsOnly")) {
            tests.addAll(SairEnergyModelGameTests.tests());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.wujinzangModelTestsOnly")) {
            tests.addAll(WujinzangModelGameTests.tests());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.hyakkiModelTestsOnly")) {
            tests.addAll(HyakkiYagyoModelGameTests.tests());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.barrierBreakModelTestsOnly")) {
            tests.addAll(BarrierBreakModelGameTests.tests());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.seiiModelTestsOnly")) {
            tests.addAll(SeiiModelGameTests.tiers());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.shikenModelTestsOnly")) {
            tests.addAll(ShikenModelGameTests.tiers());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.sunakoModelTestsOnly")) {
            tests.addAll(SunakoModelGameTests.tiers());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.kanayamahikoModelTestsOnly")) {
            tests.addAll(KanayamahikoModelGameTests.tiers());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.shujouModelTestsOnly")) {
            tests.addAll(ShujouModelGameTests.tiers());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.houjounoModelTestsOnly")) {
            tests.addAll(HoujounoModelGameTests.tiers());
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.dayCycleModelTestsOnly")) {
            addDayCycle(tests);
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.zaohuaModelTestsOnly")) {
            addZaohua(tests);
            return tests;
        }
        if (Boolean.getBoolean("gensokyou.reiyokuModelTestsOnly")) {
            tests.addAll(ReiyokuModelGameTests.tiers());
            return tests;
        }
        for (int tier = 1; tier <= 5; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:chinkon_t" + t, TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ModelRitualGameTests.behavior(h, t))));
        }
        for (int tier = 0; tier <= 3; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:flame_t" + t, TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> KagutsuchiModelGameTests.fuel(h, t))));
        }
        for (int tier = 0; tier <= 2; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:oyamatsumi_t" + t, TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> OyamatsumiModelGameTests.business(h, t))));
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:oyamatsumi_t" + t + "_migration", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> OyamatsumiModelGameTests.migration(h, t))));
        }
        tests.addAll(ReiyokuModelGameTests.tiers());
        tests.addAll(HoujounoModelGameTests.tiers());
        tests.addAll(ShujouModelGameTests.tiers());
        tests.addAll(KanayamahikoModelGameTests.tiers());
        tests.addAll(SunakoModelGameTests.tiers());
        tests.addAll(ShikenModelGameTests.tiers());
        tests.addAll(SeiiModelGameTests.tiers());
        tests.addAll(BarrierBreakModelGameTests.tests());
        tests.addAll(HyakkiYagyoModelGameTests.tests());
        tests.addAll(WujinzangModelGameTests.tests());
        tests.addAll(SairEnergyModelGameTests.tests());
        for (var family : ResourceSacrificeModelGameTests.Family.values()) for (int tier=0;tier<=2;tier++) {
            int t=tier;
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:"+family.id+"_t"+t+"_business", TEMPLATE,400,0,true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ResourceSacrificeModelGameTests.business(h,family,t))));
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:"+family.id+"_t"+t+"_migration", TEMPLATE,400,0,true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ResourceSacrificeModelGameTests.migration(h,family,t))));
        }
        var resonanceLayouts = ModelRitualLayout.all().stream()
                .filter(layout -> layout.pattern().toString().equals("gensokyou:resonance_relay"))
                .sorted(Comparator.comparingInt(ModelRitualLayout::level))
                .toList();
        if (resonanceLayouts.size() != 4) {
            throw new IllegalStateException("Expected resonance relay layouts T2-T5, found " + resonanceLayouts.size());
        }
        for (var layout : resonanceLayouts) {
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:" + layout.id().getPath(), TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ModelRitualFrameworkGameTests.sharedContract(h, layout))));
        }
        for (int tier = 0; tier <= 2; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:tsukumogami_t" + t + "_business", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> TsukumogamiModelGameTests.business(h, t))));
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:tsukumogami_t" + t + "_migration", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> TsukumogamiModelGameTests.migration(h, t))));
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:tsukumogami_t" + t + "_protection", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> TsukumogamiModelGameTests.protection(h, t))));
        }
        addDayCycle(tests);
        addZaohua(tests);
        tests.add(new TestFunction("modelOnly", "gensokyou_model_only:migration", TEMPLATE, 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ModelRitualFrameworkGameTests.sharedContract(h, ModelRitualLayout.kagutsuchi(0)))));
        return tests;
    }
    private static void addDayCycle(List<TestFunction> tests) {
        for (var family : DayCycleModelGameTests.FAMILIES) for (int tier = 0; tier <= 1; tier++) {
            int t = tier;
            String name = "gensokyou_model_only:" + family + "_t" + tier;
            tests.add(new TestFunction("dayCycleModelOnly", name + "_business", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> DayCycleModelGameTests.business(h, family, t))));
            tests.add(new TestFunction("dayCycleModelOnly", name + "_migration", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> DayCycleModelGameTests.migration(h, family, t))));
            tests.add(new TestFunction("dayCycleModelOnly", name + "_protection", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> DayCycleModelGameTests.protection(h, family, t))));
        }
    }
    private static void addZaohua(List<TestFunction> tests) {
        for (int tier = 0; tier <= 5; tier++) {
            int t = tier;
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:zaohua_t" + t + "_business", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ZaohuaModelGameTests.business(h, t))));
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:zaohua_t" + t + "_migration", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ZaohuaModelGameTests.migration(h, t))));
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:zaohua_t" + t + "_flight_migration", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ZaohuaModelGameTests.flightMigration(h, t))));
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:zaohua_t" + t + "_abort", TEMPLATE, 400, 0, true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ZaohuaModelGameTests.abort(h, t))));
        }
    }
}

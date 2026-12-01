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
        if (Boolean.getBoolean("gensokyou.zaohuaModelTestsOnly")) {
            addZaohua(tests);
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
        for (var family : ResourceSacrificeModelGameTests.Family.values()) for (int tier=0;tier<=2;tier++) {
            int t=tier;
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:"+family.id+"_t"+t+"_business", TEMPLATE,400,0,true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ResourceSacrificeModelGameTests.business(h,family,t))));
            tests.add(new TestFunction("modelOnly", "gensokyou_model_only:"+family.id+"_t"+t+"_migration", TEMPLATE,400,0,true,
                    h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ResourceSacrificeModelGameTests.migration(h,family,t))));
        }
        addZaohua(tests);
        tests.add(new TestFunction("modelOnly", "gensokyou_model_only:migration", TEMPLATE, 400, 0, true,
                h -> ModelRitualFrameworkGameTests.withoutLegacy(() -> ModelRitualFrameworkGameTests.sharedContract(h, ModelRitualLayout.kagutsuchi(0)))));
        return tests;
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

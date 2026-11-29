# Forest ecology implementation and verification

**Final fresh-world result:** `20261128-013033-runGensokyoWorldgenProbe.log` confirms `GENSOKYO_FOREST_ECOLOGY_PROBE PASS` for 424242: 3 transects per kind, glade/hollow/thicket canopy counts 0/44/128, 27 water columns, 6 gauge marks, 1 survey post. Magic Forest proportions pass (97.4% surface, 100% underground), as does its star silver count (8). The global probe then fails on Chireiden silver (5). Together with the fresh 987654321 pass below, the two forest-specific ecology probes pass; the dimension-wide probes do not.

Scope: tasks 1.2/1.3 only. This work does not build houses, landmark architecture, or the tree dungeon and does not update `tasks.md`.

## Generation

- `MagicForestMicrozones` selects one seeded elliptical patch per 160-block cell. Patch centers have a small seed-dependent offset; their boundaries end before the cell edges, leaving ordinary woodland between them. A smooth transition blends each core into its surroundings without another biome ID.
- Glades suppress both tree layers in their broad interiors, thin ground plants, expose grass/humus, and place fallen Starcrown stems with small root plates where the ground supports them.
- Mushroom hollows lower natural ground by up to three blocks before tree placement, including the low forest flats around sea level. Small sealed humus pools, waterside mushrooms and a horizontal wet stem supply the local wetland silhouette and shortcut. Pools try nearby supported positions when a living trunk blocks their first anchor; obstructed sites are skipped rather than replacing trunks or structures.
- Thickets add high Starcrown crowns while reducing low magic-tree crowns and diffuse ground cover. A minority of old stems receive clustered ferns, ear brackets and hanging bead vines, retaining the space between trunks.
- Research traces occur in a seeded quarter of eligible glade/hollow patches, subject to safe terrain: broken offset survey posts in glades and paired marked water gauges at hollow pools. They use existing ordinary blocks, have no loot containers, and remain harvestable outside protected landmark sites.

`MagicForestEcologyFeature` calls the existing `LandmarkClearanceFilter` for changed ground columns and the entire footprint of each local natural feature. Trunk accents also check their actual positions. It therefore picks up the separately owned forest-site clearance changes without duplicating site geometry or changing that filter. Shared magic-grove vegetation remains unchanged in other biomes.

The old forest ore and plant entries remain present and keep their relative order. `tools/gensokyo_ecology_data.py:magic_forest_microzones` reproduces all 12 affected/generated JSON resources; a semantic round-trip check passes without regenerating unrelated ecology.

The floor pass is the first entry in vegetation step 9, after the existing ore pass. An earlier-step graph root can change vanilla `FeatureSorter` traversal and ore seed indices even in other biomes. The regression test confirms unchanged ore ordering for the current ecology additions; excavation also refuses mineral blocks.

## Automated checks

The wrapper task below runs the deterministic dual-seed and resource-wiring tests:

```powershell
.\tools\gradle_task.ps1 test --tests com.bitsson.gensokyou.worldgen.MagicForestMicrozonesTest
```

Result: **6 tests, 0 failures/errors** (`20261128-005005-test.log`), including the regression for a hollow floor beneath sea level/pond water and a comparison of vanilla `FeatureSorter` ore indices against the pre-ecology feature graph. During concurrent agent tests, results were isolated to `build/test-results/forest-ecology` using a temporary init script; no shared build configuration was edited for this.

The existing actual-world probe now calls `MagicForestEcologyProbe.verify`. It samples three patches of each type, including eligible survey-post and water-gauge patches, compares their generated high-canopy cover, checks hollow lowering, wet details and both research props, and writes `gensokyo-layout-exports/forest-transects-<seed>.csv` in the disposable world. The normal probe still enforces the established Starcrown, mineral, material, fairy, terrain-transition, route and block-proportion minimums.

Run it with fresh disposable `level-name` values and `level-seed=424242` / `987654321` in `build/gensokyo-worldgen-probe/server.properties`:

```powershell
.\tools\gradle_task.ps1 runGensokyoWorldgenProbe -TimeoutSec 600 -Filter 'GENSOKYO_[A-Z_]+ (PASS|FAIL)|BUILD SUCCESS|BUILD FAILED'
```

Use `max-tick-time=-1` for this headless probe: synchronous chunk transects can exceed the normal 60-second watchdog interval. This setting belongs only in the disposable probe directory.

Acceptance requires both `GENSOKYO_FOREST_ECOLOGY_PROBE PASS` and `GENSOKYO_WORLDGEN_PROBE PASS` in the log. The existing probe catches assertions and shuts the server down, so `BUILD SUCCESSFUL` alone does not establish a passing worldgen check.

Generated transects are machine checks of terrain and canopy; an in-game walking/visual review remains separate.

## Native continuation, 2026-11-28

- Reproduced the `987654321` defect in a new `forest-ecology-diagnostic-987654321-20261128a` world (`20261128-011640-runGensokyoWorldgenProbe.log`). The ecology assertion reported `water=0`, `gaugeMarks=0`; the Gradle task nevertheless ended successfully, as expected for the probe's caught assertion.
- Temporary placement diagnostics identified `bluecurl_fern` and `magic_mushroom` as rejected pool obstructions. These native `SpiritPlantBlock` decorations are noncolliding but do not set vanilla's replaceable flag. The same flag-only ground scanner can mistake such undergrowth for the soil surface beneath tree columns.
- Ecology now explicitly recognizes native undergrowth (`SpiritPlantBlock`, `GlowLichenBlock`, `HangingRootsBlock`) while scanning ground and checking replaceable detail positions. This does not permit replacing trunks, structures or minerals and does not change any acceptance threshold.
- The `FeatureSorter` regression now uses `GensokyoBiomeSource`'s actual biome iteration order rather than alphabetical resource filenames. The six-test run after that correction passed (`20261128-011934-test.log`); the existing ore indices are identical with and without the three ecology feature entries in runtime order.
- Fresh seed `987654321`, world `forest-ecology-plants-987654321-20261128b`, now reports **`GENSOKYO_FOREST_ECOLOGY_PROBE PASS`**: three samples of each kind, canopy `{GLADE=0, MUSHROOM_HOLLOW=56, THICKET=132}`, `hollowColumns=44`, `fallenLogs=54`, `water=27`, `research=36`, `gaugeMarks=12`, `surveyPosts=2` (`20261128-012205-test.log`). Diagnostics showed a living Starcrown trunk rejecting a pool candidate and the existing nearby-position fallback succeeding without removing the trunk.
- Reading that saved world's region NBT after shutdown confirmed the three sampled pools retain `9 + 9 + 9` water blocks and the two research pools retain `6 + 6` stone-button gauge marks. These details were not merely present during the pre-save assertion.
- That run also passed all eight block-proportion checks and silver counts `MORIYA=15`, `MAGIC_FOREST=7`, `CHIREIDEN=12`, then reported **`GENSOKYO_WORLDGEN_PROBE FAIL`** at the pre-existing `Human Village` fairy-spawn assertion. `human_village.json` is byte-for-byte unchanged from `HEAD` and deliberately declares `"monster": []`; the probe requires ordinary fairies in every region. No biome-spawn or probe threshold was changed here. The same combined invocation included an initially invalid JUnit fixture, so it is not cited as a green build.
- The corrected focused suite is green: **7 tests, 0 failures/errors/skips** (`20261128-012834-test.log`; isolated XML at `build/test-results/forest-ecology/TEST-com.bitsson.gensokyou.worldgen.MagicForestMicrozonesTest.xml`). It adds undergrowth-type/ground-scanner coverage, retains the below-water ground regression, and checks all existing ore seed indices in runtime biome order. The native run above supplies the real nonreplaceable fern/mushroom placement regression with mod registration fully active.
- **Chireiden mineral isolation:** a separate fresh seed-`424242` world, `forest-ecology-mineral-control-424242-20261128c`, loaded a disposable `file/ecology-control` datapack containing the exact `HEAD` forest biome and the six pre-ecology placed-feature definitions (`starcrown_grove`, `magic_grove`, `bluecurl_fern`, `bead_vine`, `ear_bracket`, `magic_mushroom`). Thus all three new ecology features and every edited vegetation filter were absent from generation. A temporary native count before ecology verification still returned **`CHIREIDEN_STAR_SILVER=5`** in the unchanged acceptance cuboid `x=-1600..-1585`, `z=2048..2063`, `y=-32..24` (`20261128-012827-runGensokyoWorldgenProbe.log`). Independent post-shutdown region-NBT counting also returned 5; saved `level.dat` confirms seed `424242` and enabled `file/ecology-control`. This reproduces the existing `5 < 7` failure without forest ecology. The control intentionally ended in a diagnostic assertion and is not an acceptance PASS. Its temporary Java hook and all placement logging were removed afterward; no production skip mode remains.

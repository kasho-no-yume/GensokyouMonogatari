# Forest landmark placement contract

`ForestSites.origin(ServerLevel, String)` returns the saved world position of a site's **local floor origin `(0,0,0)`**. Supported IDs are `alice`, `marisa`, and `tree`. It is a lookup only: it does not create a plan, search terrain, load chunks, or generate the tree when a telescope is used. Empty means no verified site is available in that level. A returned site can still be unvisited: siting and resource validation happen during the dimension's load event.

## Inverse Rain development world

Run `.\tools\gradle_task.ps1 runClient '-PinverseRain'` and create a **fresh** world with commands enabled in the isolated `build/inverse-rain-client` game directory. `/gs_debug tp gensokyo magic_forest tree` finishes the entrance chunk, checks collision and lands at local feet `(-12,1,41)` facing north. Give the other chunks a few seconds to assemble. The default run plans v1. The development switch is consulted only at first planning; reopening an existing world follows its saved revision in either direction.

`processResources` takes the exported [drawing](../design/magic-forest/inverse-rain/README.md) as input. The v2 bundle is `data/gensokyou/forest_landmarks/inverse_rain_v2/{layout,anchors}.json`, `data/gensokyou/structure/forest/inverse_rain/b_*.nbt` and `assets/gensokyou/landmark/forest/inverse_rain_v2.local.bin`. The combined NBT and gallery stay offline. The three-site base manifest supplies the houses; the v2 fragment substitutes only the tree before candidate selection. Both versions keep the external ID `tree`.

The v1 save format (including absent version fields) maps to `v1`, `forest/tree`, and the legacy controller offsets. Format 2 stores each site's layout key, the original piece list and a revision of the v2 anchors and pieces. A level uses a single validated snapshot through all placement ticks. A missing or incompatible bundle at world open withholds the target and placement; restore the saved bundle and reopen the world to resume. Existing receipts and protection survive. The client uses the synchronized version-specific color key, falling back to gray for missing or mismatched resources.

`ForestSites.placement` exposes the validated placement. `ForestSites.inverseRainAnchors` returns local coordinates for v2, with inclusive volume maxima converted to exclusive AABB faces. `ForestSites.treeQuestAnchors` returns **world** coordinates for either version, empty for an unavailable tree. The five v2 aliases are the middle water mark, bridge approach, trial start, flower heart and chart alcove. `ForestTelescope.observe` returns the absolute focus and silhouette together; the v2 focus comes from `fx.bearing`.

**Mechanism blocks** follow the [landmark rule](landmark-building-guide.md#机关方块准则): give every role its own unmineable block and recognizable face. Never reuse generic `landmark_*` blocks as controls, indicators, puzzle clues or moving parts. V1 uses `forest_*` instruments; v2 uses `inverse_rain_*` for all seven control anchors, the return seal, readouts and growing steps. Validate the exact block at each control on both sides.

### Inverse Rain expedition state

`ForestSites.expedition(level)` is present only for the verified v2 tree. Its `InverseRainProgress` lives in the dimension's `gensokyou_inverse_rain_v2_<packed floor origin>` SavedData, separately from the placement receipts and [v1 ledger](tree-dungeon-runtime.md). The stored origin and layout must match. Water reaching `(1,0,2)` locks blue. Both calibrations plus both verified guard defeats (or Peaceful) latch gold. The two latches determine confluence in either order. Guard reservations survive absence; only the matching UUID can clear a slot. Crossing, archive and flower claims are independent per visitor. A later visitor can cross after bloom.

Call `InverseRainExpedition.turn`, `calibrate` and `claimRecord` on the server thread with the acting player and **world** block position. They check the registered player, dimension, reach, anchor, placement receipt and loaded block. The return value indicates a committed change. `claimRecord` also delivers the chart. The physical controls use the same transitions.

At tick end, placement and chunk watch changes refresh the audience from populated, loaded chunks. A viewer tracking any part of the tree receives one complete `gensokyou:inverse_rain_v2` snapshot on entry and then only changed views. The shared milestones, phase epoch and effect seed travel with **only that viewer's** flags. A last unwatch retires the view; restarting or returning to an empty tree starts a fresh effect epoch. The client checks the v2 descriptor's floor origin and dimension, clears on world exit and uses the current snapshot when meshing late chunks. A transition invalidates the affected loaded sections; the structure template is placed just once.

### Root sluices

Walk down the west stairs to the three copper wheels, A through C from south to north. Face west: the brass float is on the left and the fixed blue watermark on the right. **Use** releases one unit to the next basin (C feeds A). **Sneak + Use** at any wheel resets all three until solved. Both empty and occupied main hands work. The crosshair hint follows the player's key bindings. An empty source or full destination flashes the affected gauge and keeps the water unchanged.

The server derives the wheel row from `anchors.json`, verifies all nine slots and the marks against the template on load, and includes five signed local coordinates in each view. The nine slots switch between `inverse_rain_float` and `inverse_rain_track` after successful placement, on chunk re-entry or when the water changes. Pending and unloaded columns catch up independently. The client samples the brass swatch from each column's original GLC3 float position. Matching all three marks permanently lights the blue route, mushroom gills and west signals. The short return trail runs locally on the transition; late arrivals see the persistent lighting.

### Bough survey station

Use the copper rings on the bridge frame and telescope in either order. On combat difficulties defeat the two guards as well. Peaceful requires the two echoes alone. Once gold lights up, follow the moving gold arrows along the north bough, or **Sneak + Use** either instrument to return directly to `feet.trial_entry`. The server checks the landing chunk, ground and headroom before moving the player. An obstructed landing leaves the player at the instrument.

* `InverseRainEncounter` starts when a survival or adventure player reaches `volumes.station` and the station's blocks and entity sections are ready. The near and far posts overlap for two blocks around the midpoint of the sights. Each fires at visible targets in its zone: a single shot within six blocks and a three-shot fan farther out. Shots expire at the zone edge or when the encounter stops. The `InverseRainStation` entity tag distinguishes these two saved `TreeGuardEntity` slots from v1. Check the bound origin, slot and UUID before crediting a death. Only reconcile missing guards after the area has loaded. A discarded guard frees its reservation; a defeat permanently clears its slot.
* The snapshot includes three local control positions and a separate, transient sweep epoch. `-1` means idle. Emptying the station, unloading it, Peaceful or gold stops the clock. `InverseRainSweep` alternates a low pass over the sagging bridge and a high pass south of the roof. Each has 60 ticks of warning, 40 live and 40 clear. Client and server clip the bar at the first solid collision. The server sweeps both body and bar over the same tick; a warned player can be hit once per pass. `InverseRainStationRenderer` uses depth-tested geometry even at minimal particle settings.
* Use the highlighted archive shelf for a personal locked map. `InverseRainSurvey` draws the south-facing cutaway from the verified piece cells at one block per pixel, with west on the left, east on the right and the crown above. Blue, gold and pink diamonds mark the waterworks, instruments and flower. A full inventory places the chart at its owner's feet with extended lifetime.

### Rainwell crossing

At confluence, rain rises from the spring and two shelves grow inward from the upper walk. At the first rest turn south onto the turquoise steps. After the second rest climb north, then turn west onto the amber steps under the flower. The original spiral and the central five-block-wide shaft stay open. `InverseRainSteps` defines the extra treads, lights and tint by local cell. Preflight verifies empty, protected cells against the frozen drawing. `InverseRainCrossing` fills them only after the chunk has a receipt and its entities are present. Restored chunks catch up independently.

Enter at `feet.trial_entry` or ascend inside `volumes.flight` through local Y 28–32. Clear the low and high bands in sequence, then step onto the garden's west rim via `feet.trial_exit` or fly east to `feet.return`. **Use** the illuminated floor tile below `return` to reach the pond before confluence or restart at the well afterwards. Arriving from outside shows the missing branches and the way back.

* Each attempt starts with 60 ticks of amber warning, followed by 80 live ticks and 40 clear ticks. The shaft openings alternate west, east, west. On foot wait before the amber stripes or move through during a gap. A hit deals two points of magic damage and returns the player to the last safe landing with a full warning. A blocked rest falls back to the previous one. The clock, gates and attack sheets share `InverseRainWell` geometry between server and client. The client draws depth-tested markings at minimal particles.
* A loaded v2 instance tracks two consecutive whole-body boxes and the vanilla connection's teleport sequence. Leaving the well, a missing tick, a teleport, a displacement over ten blocks in one tick or a disconnect retires the trace. `completeTrial` persists a successful crossing for that UUID. Channel version 9 carries the viewer's trial epoch (`-1` idle) and gate count in the 60-byte view; the empty view is 9 bytes. Movement and countdown ticks are local to each side.

## Author resources

The server reads `data/gensokyou/forest_landmarks/layout.json` through its data-pack resource manager:

```json
{
  "sites": [
    {
      "id": "alice",
      "bounds": [-28, -3, -18, 28, 20, 18],
      "pieces": [
        {"template": "gensokyou:forest/alice_00", "x": -25, "y": -1, "z": -14}
      ]
    }
  ]
}
```

The abbreviated example shows one piece of one site; the actual manifest must contain all three sites. Bounds are inclusive. Each piece offset is its NBT template's minimum-coordinate pivot relative to the shared floor origin. Pieces are not rotated or mirrored. Explicit air in templates excavates below-floor interiors; `structure_void` retains prepared terrain. Entities are ignored. Templates live in the singular `data/gensokyou/structure/forest/` directory.

The client loads one GLC3 resource per received site:

```text
assets/gensokyou/landmark/forest/alice.local.bin
assets/gensokyou/landmark/forest/marisa.local.bin
assets/gensokyou/landmark/forest/tree.local.bin
```

GLC3 coordinate `(0,0,0)` corresponds to **`origin + bounds.min`**, not the floor origin. Its dimensions must be `max - min + 1` on each axis. Theme `-1` retains the authored RGB and permits multiple colors for the same block ID. Existing GLC3 expected-block checks prevent tinting an unrelated replacement block. The server sends only three small instance descriptors; color voxels remain shared client resources. Resource reloads rebuild the color snapshot.

## Siting and chunk ownership

The two houses remain in separate forest neighborhoods, with Marisa near the established regional landmark. The tree searches a larger same-forest area. Candidates are deterministically ranked from seed, terrain relief, slope, coast clearance, full-footprint biome clearance, and separation from the houses. Actual generator height checks run on ranked candidates before an origin is published. A rejected height approximation tries the next candidate.

The plan, complete piece manifest, and populated-chunk receipts are saved in `gensokyou_forest_sites`. An existing plan is not moved by later code or manifest changes. On first planning, any stored or already loaded chunk in a site's footprint or grading apron disqualifies that site; existing terrain is not backfilled. Test a placement change in a fresh world directory.

Normal exploration queues loaded chunks after generation locks are released and processes at most one per tick. A chunk still promoting to FULL yields to the next queued chunk. Sending a v2 tree chunk to a player rechecks its receipt, covering the gap between a temporary loading ticket and player tracking. A template is clipped to both its site and the current chunk. No neighboring chunks are requested. A five-block apron blends the floor into natural ground. Failed or incomplete resources do not clear terrain or gain placement receipts.

`ForestSites.reservesColumn(level, x, z, margin)` exposes immutable footprint reservation to natural features. `LandmarkClearanceFilter` uses a five-block margin around the verified site, without a second circular reservation at the old map anchor. The wider biome-clearance test used in candidate selection does not remove trees. V2 reserves the projected branches and foundations, grades only columns reaching local Y ≤ 6 (including carved air) and their smooth five-block apron. Empty corners and the ground beneath high overhangs retain natural relief.

## Protection

`ForestSites.isProtected(level, pos)` covers inclusive site bounds, including air, foundations, and real ritual/function blocks. For v2, columns outside the drawing and natural ground below high overhangs are open to gathering. Fire spread and burnout use the destination mask. Only the 616 authored water sources are static while banks across chunk borders assemble. Survival breaking, entity block placement (including multiple-block placements), explosion block removal, piston sources/destinations, tool transformations, fluid-created blocks, and farmland trampling are blocked in that region. The ritual builder's direct writes use the same guard before consuming materials. Creative editing remains available. Protection does not cancel ordinary block use, doors, ritual recognition, telescope interaction, dungeon controls, or reward access. Positions outside the site do not inherit protection just because their blocks match a ritual or landmark material.

The forest siting code does not spawn or relocate NPCs. There were no Alice/Marisa forest residence coordinates in the existing named-NPC spawn code when this integration was added; runtime residence logic should use the saved origins rather than introduce a second set of world coordinates.

## Alice's raised ritual court

The complete tier-three `doll_orchestration_circle` is expanded at local core `(12,2,0)`, two blocks above the house's floor origin. Its authored `-2..7` vertical extent therefore occupies site-local `0..9`: the foundation stays at or above the graded terrain rather than being covered by it. The official ritual definition is unchanged. The west approach stops before the pattern footprint and uses landmark brick stairs; it must not overwrite any foundation blocks.

`design/magic-forest/check.py` reconstructs the shipped NBT, compares all 1,383 ritual block identities with the expanded official pattern, checks 16 pedestals, and verifies a supported walking route to the raised core. `MagicForestStructureProbe` checks the new core position with the runtime `RitualMatcher` in an isolated fresh world. Existing saved site definitions and populated chunks are not migrated automatically.

## Focused regression

```powershell
.\tools\gradle_task.ps1 test --tests '*worldgen.forest.*' --tests '*ForestTelescope*'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=legacy'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=resume'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=fresh'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=reload'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=fresh' '-PforestProbeSeed=271828'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=lens'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=gates'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=station'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=stationReload'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=stationPeace'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=well'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=wellReload'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=wellRevisit'
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=wellFlight'
```

The two probe pairs use disposable saves under `build/inverse-rain-checks`. `legacy` visits one v1 chunk and records trial progress. `resume` reopens it with v2 requested. `fresh` builds v2 and `reload` reopens it with the default v1 planner. `lens` uses the shop eyepiece in a separate world and captures `screenshots/inverse-rain-lens.png`. Check for `FOREST_VERSION_PROBE PASS` for each phase and `INVERSE_RAIN_CHECKS PASS` for v2 traversal. Native integration probes must allow post-load placement ticks before inspecting generated blocks.

`gates` runs the survival client through nine interactions, including blocked transfers, held blocks, reset, solution and locked retries. The screenshots are `screenshots/inverse-rain-wheel.png` and `screenshots/inverse-rain-blue.png` under `build/inverse-rain-checks`.

`station` exercises sweep timing, cover, survival clicks, a mid-combat trip to the shop until all tree chunks unload, guard identity and health recovery, a double claim and both blocked and clear returns. `stationReload` reopens the latest `forest-station-*` save with v2 planning disabled. `stationPeace` switches to Peaceful after the first calibration, restores Normal after the second and claims with a full inventory. Look for `FOREST_VERSION_PROBE PASS` in each log.

Run the three `well` saves in order. `well` uses the crown outlet before and after confluence, compares the supported paths via both rests, checks the added blocks and tints, then tests a short teleport, inertia, a live hit and a zero-spirit landing. It saves mid-attempt at the first rest. `wellReload` checks the fresh clock state and recovery of an absent step beside a preserved edit, then drives a tier-zero survival walker along the collision-checked route. `wellRevisit` checks the persisted crossing. `wellFlight` creates a separate world for high-speed flight through the live openings with inertia off. Look for `INVERSE_RAIN_WELL` and `FOREST_VERSION_PROBE PASS`; the driver controls the local player's movement and uses normal movement packets during each crossing.

For the multiplayer check, launch the host in one terminal, then the visitor in another when `INVERSE_RAIN_PARTY ready` appears. Both clients exit automatically. Run `revisit` after both have finished:

```powershell
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=split'
.\tools\gradle_task.ps1 runInverseRainGuest
.\tools\gradle_task.ps1 runClient '-PinverseRainProbe=revisit'
```

This uses a disposable `forest-split-*` save, a second client in `build/inverse-rain-guest` and a loopback listener at `127.0.0.1:25583`. The host drives the two server players at the gate and scope in one server task. The host flies through both gates while the guest checks that only the archive claim appears in their view. `build/inverse-rain-party.txt` carries the rendezvous and the visitor's receipt. Look for `INVERSE_RAIN_GUEST PASS`, `INVERSE_RAIN_PARTY remoteChunks=0` and `FOREST_VERSION_PROBE PASS split` / `revisit` in the three logs.

# Forest landmark placement contract

`ForestSites.origin(ServerLevel, String)` returns the saved world position of a site's **local floor origin `(0,0,0)`**. Supported IDs are `alice`, `marisa`, and `tree`. It is a lookup only: it does not create a plan, search terrain, load chunks, or generate the tree when a telescope is used. Empty means no verified site is available in that level. A returned site can still be unvisited: siting and resource validation happen during the dimension's load event.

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

Normal exploration queues loaded chunks after generation locks are released and processes at most one per tick. A template is clipped to both its site and the current chunk. No neighboring chunks are requested. A five-block apron blends the floor into natural ground. Failed or incomplete resources do not clear terrain or gain placement receipts.

`ForestSites.reservesColumn(level, x, z, margin)` exposes immutable footprint reservation to natural features. `LandmarkClearanceFilter` uses a five-block margin around the verified site, without a second circular reservation at the old map anchor. The wider biome-clearance test used in candidate selection does not remove trees.

## Protection

`ForestSites.isProtected(level, pos)` covers inclusive site bounds, including air, foundations, and real ritual/function blocks. Survival breaking, entity block placement (including multiple-block placements), explosion block removal, piston sources/destinations, tool transformations, fluid-created blocks, and farmland trampling are blocked in that region. The ritual builder's direct writes use the same guard before consuming materials. Creative editing remains available. Protection does not cancel ordinary block use, doors, ritual recognition, telescope interaction, dungeon controls, or reward access. Positions outside the site do not inherit protection just because their blocks match a ritual or landmark material.

The forest siting code does not spawn or relocate NPCs. There were no Alice/Marisa forest residence coordinates in the existing named-NPC spawn code when this integration was added; runtime residence logic should use the saved origins rather than introduce a second set of world coordinates.

## Alice's raised ritual court

The complete tier-three `doll_orchestration_circle` is expanded at local core `(12,2,0)`, two blocks above the house's floor origin. Its authored `-2..7` vertical extent therefore occupies site-local `0..9`: the foundation stays at or above the graded terrain rather than being covered by it. The official ritual definition is unchanged. The west approach stops before the pattern footprint and uses landmark brick stairs; it must not overwrite any foundation blocks.

`design/magic-forest/check.py` reconstructs the shipped NBT, compares all 1,383 ritual block identities with the expanded official pattern, checks 16 pedestals, and verifies a supported walking route to the raised core. `MagicForestStructureProbe` checks the new core position with the runtime `RitualMatcher` in an isolated fresh world. Existing saved site definitions and populated chunks are not migrated automatically.

## Focused regression

```powershell
.\tools\gradle_task.ps1 test --tests 'com.bitsson.gensokyou.worldgen.forest.ForestSitesTest'
```

Native integration probes must allow post-load placement ticks before inspecting generated blocks. Calling the origin lookup alone deliberately does not place the entire structure synchronously.

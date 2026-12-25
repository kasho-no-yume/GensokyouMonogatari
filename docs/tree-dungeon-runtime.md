# Broken crown runtime integration

This page describes **v1**. For a saved world, use `ForestSites.treeQuestAnchors(level)` to resolve the five quest hooks by version. The [Inverse Rain development world](forest-landmark-worldgen.md#inverse-rain-development-world) uses its own placement and interaction coordinates.

Runtime for `magic-forest-landmarks` tasks 3.3 and 4.1–4.3 lives in
`worldgen/forest/dungeon/`. The generator owns every structural block; the runtime
never builds walls, clears space, requests a site, or force-loads a chunk.

## Template contract

All coordinates are offsets from the tree's floor-center origin, without rotation.

| Block | Local position | Initial state |
| --- | --- | --- |
| `gensokyou:forest_main_reward` | `(12,40,0)` | `open=false` |
| `gensokyou:forest_water_dial` | `(22,57,1)`, `(23,57,1)`, `(24,57,1)` | `mark=1` |
| `gensokyou:forest_side_reward` | `(25,57,1)` | `open=false` |

No encounter markers, beam anchors, items, recipes, or root clue blocks are required.
The main cache is also the trial/encounter controller. Each cache derives the same
origin by subtracting its known local offset, including for manually previewed trees.
`ForestSites.origin(level, "tree")` can be used by callers to obtain these attachment
positions; the runtime itself does not initialize or depend on a site lookup.

The main block owns `gensokyou:forest_tree_cache` block-entity data. Both block
registrations and the `gensokyou:forest_tree_guard` entity registration use their own
deferred registers, installed by one constructor call in `Gensokyou`.

## Trial

The sealed core occupies block cells `x=-12..14`, `y=40..47`, `z=-4..4`.
West entry arms an attempt at feet `x<=-9`. The existing observation and retreat
niches occupy `x=-11..-9` / `x=-1..1`, `y=40..45`, `z=5`; they count as occupied
room space, preserving both the running phase and an unfinished attempt.

Two beam planes are centered at local `x=-5` and `x=4`. Their exact 0.16-block
thick bars come from `TreeBeamTrial.BEAMS`, used unchanged for client drawing and
server swept-body collision. The first opening is on negative Z and low; the
second is on positive Z and high. A standing-height safe route has feet waypoints:

`(-10,41,-1.7) → (-3,41,-1.7) → (1.5,44.2,2.2) → (9.5,44.2,2.2)`.

There are 60 warning ticks, 100 live ticks, then 40 resting ticks. The instrument
endpoints light first for 20 ticks; amber outlines then preview the exact eventual
beam boxes for the remaining warning. Live bars are filled red/orange.
Only live bars damage, at most once per player per 10 ticks. The whole player
hitbox is swept, rather than testing a point or only the two movement endpoints.
Moving more than four blocks in a single server tick invalidates an attempt.
Cross both planes west to east and reach `x>=9` to earn permanent trial completion.
The cache's lit top indicates that someone has claimed it; eligibility is personal.

When everyone leaves, the room stops. Every room/chunk reload starts with a full
warning, and unfinished attempts reset. A late tracking client receives only the
active flag and authoritative server epoch. Steady operation emits no particle
packets or per-tick phase broadcasts. No monsters activate in the teaching corridor.

## Watermarks and rewards

The visible root clue counts are **2 low, 3 middle, 1 high**. The dials show raised
pale notches on top and both north/south faces, cycling `1 → 2 → 3 → 1` for either
held-item or empty-hand interaction. Their increasing-height backboard establishes
left-to-right low/middle/high. Wrong settings can be changed immediately. `2,3,1`
latches the shared puzzle open and lights the record cache. Dials then stay fixed.
The locked record cache explains where to find and how to order the waterlines.
Missing dial/cache chunks are never loaded by an interaction or puzzle scan.

Each player may claim the main cache once per tree after the personal trial, shared puzzle and four pairs of defenders (combat waived on Peaceful), receiving
8 memory fragments and 12 yen. The optional record cache gives each player one
written survey book after the shared puzzle is solved. It requires neither the
trial nor a quest. Inspecting the main cache identifies any outstanding seal.
The ledger is committed before inventory insertion, and overflow drops normally.

`TreeDungeonData` persists dimension-local progress in `gensokyou_tree_dungeons`:
trial completion, personal claims, shared puzzle solution, guard UUIDs and defeated
slots. Repeated clicks and chunk reloads cannot create another reward claim.
`TreeDungeonLayout.anchors(origin)` publishes stable optional task keys:
`root_watermarks`, `broken_bridge`, `trial_entry`, `trial_reward`, `observation_record`.
The bridge hook is the physical west lip at `(-5,27,-1)` above its `y=26` deck.

## Encounters

| Zone | Feet perches | Activation volume (min inclusive / max exclusive) |
| --- | --- | --- |
| Root | `(-9,4,7)`, `(8,7,-9)` | `(-32,0,-32)..(33,18,38)` |
| Heart | `(-12,28,9)`, `(10,33,-8)` | `(-30,18,-30)..(31,40,31)` |
| Branch | `(23,57,-1)`, `(34,59,1)` | `(16,48,-9)..(43,68,11)` |
| Crown | `(-15,80,-10)`, `(16,80,9)` | `(-26,76,-26)..(27,98,27)` |

The maximum is two per zone and eight per tree, with no replacement wave. A slot
spawns only for a living survival/adventure player in its zone and a loaded,
unobstructed perch. UUID reservations prevent duplicates even when a defender's
chunk unloads. Defeats remain cleared. An entity missing for an unknown reason
does not trigger speculative respawning. Peaceful mode does not activate new slots.

Defenders reuse the lesser fairy model and normal sphere projectiles. They hold
their supplied perch and never acquire targets outside their zone or through solid
cover. The root pair opens with three-shot fans. Successive pairs add two shots per fan;
the final pair crosses horizontal and vertical spreads over the crown. Health is
24/32/40/48 by zone; base attack damage is 6/7/8/9. Projectile damage reads that same
attribute. `TreeDungeonNumbers` holds these initial playtest values. No player's
flight, penetration, range, or damage is disabled. Physical rib thickness and
weapon sightline acceptance remain the generator/playtest owner's responsibility.

## Checks and remaining acceptance

`TreeBeamTrialTest` exercises phase boundaries, both live openings with a full-height
body, the retreat niches, fast movement, warning/rest safety, exterior/roof bypasses,
failed-attempt recovery, and per-player separation. `TreeDungeonProgressTest`
exercises immediate puzzle retries, independent reward prerequisites, personal
claim idempotency, save/reload, guard reservations/defeats, and stable coordinates.

Interactive client verification still needs the supplied physical tree: flight
from all entrances, delayed two-client beam appearance, live weapon penetration /
hovering / flank sightlines, and confirmation that the shell seals the reward side.
Unit tests prove a route exists in runtime geometry; they do not certify that the
physical blueprint or renderer has been manually flown and inspected.

> 2026-12-06 协调：本变更保留现有 30 条工作台配方与 62 个待独立设计阶级。旧多方块与旧凭证退役由 `retire-legacy-multiblock-rituals` 实施；通用核心为装饰/合成材料。历史“旧已放结构/旧世界保持可运行”的表述由退役决定取代，模型和工作台自身的布局、库存及配方契约继续有效。

## 1. Recipe and content audit

执行范围（2026-12-06 用户确认）：现有 30 条正式核心配方迁移；其余 62 个生存阶级的配方后续独立设计，与原结构用材解耦。下面“每个阶级”包含逐阶登记待设计状态，生产配方与发现入口的完整性按本次 30 条验收。

- [x] 1.1 Enumerate every currently survival-acquirable ritual/tier, its existing recipe, progression gate, input alternatives, intermediate core and canonical output identity; record model-migration status and a per-tier conversion table.
- [x] 1.2 Confirm the name “灵仪工坊” and review the base block recipe against progression; keep the device craftable before its first supported ritual.
- [x] 1.3 Coordinate recipe ownership with the active model-ritual migration change so each tier has one agreed owner and no existing uncommitted content or evidence is overwritten.

## 2. Persistent workbench block and menu

- [x] 2.1 Register the workbench block/item, normal 3×3 base recipe, block entity, menu and client screen entry points.
- [x] 2.2 Implement one server-authoritative inventory with 81 input slots and one persistent result slot; save/load all stacks and mark state dirty on changes.
- [x] 2.3 Implement ordinary slot interaction, quick-move, menu validity, synchronization, and safe container drops when the block is broken.
- [x] 2.4 Add isolated tests for close/reopen, chunk save/reload, break drops, result persistence, and exact item-count conservation.

## 3. 9×9 recipe data and discovery

- [x] 3.1 Add the 9×9 recipe type/serializer and validate stable identity, valid ingredients, per-cell counts, output stack/layout identity, unique recipe IDs and supported progression gates.
- [x] 3.2 Expose the server recipe list and selected recipe state to the client without accepting client-authored recipe outputs or ingredient definitions.
- [x] 3.3 Integrate the actual 9×9 layout, per-cell counts, alternatives, output and unlock information into JEI and the ritual guidebook.
- [x] 3.4 Add data tests that compare every displayed recipe to the recipe used by server-side fill and craft validation.

## 4. Three-column UI and recipe previews

- [x] 4.1 Implement the scrollable left ritual/tier list by reusing the ritual builder's icon, name, highlight and progression-filter conventions.
- [x] 4.2 Render the central 9×9 container with ghost ingredient/count overlays, the real stacks, the player's 3-row inventory and hotbar.
- [x] 4.3 Implement the independently scrollable right material-button list, backpack counts, current output preview, result slot and craft control.
- [x] 4.4 Ensure changing ritual/tier selection updates only preview/list state and does not move, clear or fill any container slot.
- [x] 4.5 Verify screen layout, slot hitboxes and visible controls under supported window sizes and GUI scales; compare against `ui-prototype.svg` and capture an in-game screenshot.

## 5. Atomic one-click filling and conflict returns

- [x] 5.1 Group recipe ingredients into deterministic material rows; count matching items already in their target slots and calculate the remaining backpack requirement.
- [x] 5.2 Enable a fill action only when the player's backpack can satisfy the full remaining quantity; render held/required counts and remove the row only when its target cells are complete.
- [x] 5.3 Implement server-side revalidation and an atomic fill action: preserve matching target stacks, return conflicting target stacks to inventory, drop overflow beside the workbench, and fill all matching cells in recipe order.
- [x] 5.4 Ensure only target cells for the clicked ingredient can change; other cells and all inputs on recipe switching remain untouched.
- [x] 5.5 Test sufficient/insufficient materials, tag alternatives, partial target stacks, occupied targets, full backpack overflow, stale client requests, and no duplication/loss.

## 6. Server-validated crafting and output handling

- [x] 6.1 Enable crafting only when the selected recipe, progress gate, 81-slot input and empty result slot are valid; revalidate all conditions on the server action.
- [x] 6.2 Consume only recipe-required counts, preserve non-target/excess stacks, and store the full correct fresh-core stack in the result slot.
- [x] 6.3 Keep the result persistent across menu closure and reject crafting without input changes when validation fails or the result slot is occupied.
- [x] 6.4 Add tests for every invalid state, successful repeated craft after taking output, excess materials, output blocking, and crafted stack component/layout identity.

## 7. Migrate survival ritual acquisition and verify

- [x] 7.1 Convert the 30 existing formal core recipes to explicit ordered 9×9 recipes, preserving their current progression/ingredient/output contract; record 62 further survival tiers as pending independent recipe design per the user's 2026-12-06 scope update.
- [x] 7.2 Remove or replace ordinary workbench recipes that directly output those same ritual cores; follow the separately completed legacy-retirement contract for old structures and credentials while preserving valid model/workbench inventories and layout identities.
- [x] 7.3 Audit completeness: each of the 30 migrated production tiers has exactly one workbench recipe and matching JEI/guidebook entry; all 62 design-pending tiers have explicit status, and no migrated core remains directly craftable through a normal workbench recipe.
- [x] 7.4 Run focused unit/GameTests for recipes, inventory conservation and state persistence, then run relevant ritual regression tests and an isolated client UI pass (native interaction automation plus screenshot inspection).

## 8. Workbench model (2026-12-06 user addition)

- [x] 8.1 Deliver an editable approximately 3×3 workbench model, atlas, idle animation, reproducible generator, preview and concise integration handoff.
- [x] 8.2 Integrate the model/item, four horizontal facings, validated multipart placement, shared menu interactions and exact-once structure/container removal.
- [x] 8.3 Verify placement obstruction, all facings, proxy interaction, teardown/drop conservation and in-game model appearance alongside the client UI acceptance.

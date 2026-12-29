## 1. 模型与核心

- [x] 1.1 导出两阶门框、锚点、通道与物品资源，登记规则、角色、创造栏及待定成本。
- [x] 1.2 接入启停、站名、双来源总限速、价格与独立站点存档，衔接卸载及迁移。

## 2. 旅行与空间

- [x] 2.1 实现进门会话、筛选、远程复核、安全落脚和单边结算。
- [x] 2.2 接入永昼维度、原点归门、按玩家存储的入境与免费回程。
- [x] 2.3 接入选站列表、实时余额、改名、眼形门、天空与地面表现，补齐指导书及翻译。

## 3. 验证

- [x] 3.1 验证阶级矩阵、费率边界、站点与回程、供能、世界加载和资源契约，记录结果。

验证记录（2026-12-29）：
- 实机预览 `SukimaFerryPreview` 通过 30 阶段并输出 `[FERRY] PASS`；覆盖三、四阶模型与开关、改名、全服目的地列表、同维计费、四阶跨维、余额不足置灰与实时刷新、供能共享上限与仅扣出发站、隙间维度与免费归门、个人来处及拆站后返回。
- 相关自动化测试（`FerryTest`、`ModelRitualCompatibilityTest`、`RitualWorkbenchRecipeResourceTest`、`TickRateLedgerTest`、`Sukima*Test`、`PatchouliBookPageTypeTest`、`RitualRenderState*Test`）239 项通过。
- `ConfigSurfaceTest` 另有 2 项仓库既有失败（主干缺失的 `BAMBOO_NODE_SIZE_CHUNKS`/`VILLAGE_*` 允许清单项、`VillageLifeProbe`/`VillageLifeRun` 客户端类型引用），已确认与本变更无关；渡口 7 个配置键已登记允许清单并在 design.md 说明。

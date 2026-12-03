# 忘川灯坛 模型接入状态

更新时间/对应提交：2026-12-03（纯美术与源模型交付，未改动 Java 代码与配方）
目标范围：`gensokyou:bousen_circle`、`bousen_circle` model family、阶级 `T1 / T2 / T3`（累计烛台供位 `16 / 32 / 64`）；复用已有业务
开发模式：已有业务接入（当前仅完成模型设计交付，尚未进入代码导出与运行登记）

## 下一步（续接先读）

- 当前任务：核对 `BousenLanterns` / `BousenBehavior` 真实蜡烛取位逻辑（如何从模型 layout/slot 映射至世界格 `(bx, H, bz)` 的真实蜡烛方块），并实现 `export_runtime.py` 导出器与运行内容登记。
- 文件/符号：`src/main/java/com/bitsson/gensokyou/ritual/model/BuiltinModelRituals.java` 及 `BousenLanterns` / `BousenBehavior`（开发侧定点核对）。
- 完成判据：导出器 `--check` 通过、三阶真实蜡烛格与两端槽序一致、`idle`/`active` 客户端状态动画正确切换、相关 JUnit/GameTest 与客户端验收通过。
- 阻塞/未知：现有业务蜡烛取位依赖旧 pattern；模型分支的真实蜡烛格绑定、核心菜单点击区域、`active` 运行态客户端动画触发条件待开发核对。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/bousen-lantern-altar/generate_bousen_models.py`
  - 源模型：`design/bousen-lantern-altar/bousen_circle_tier_{1,2,3}.bbmodel`、`bousen_circle_all_tiers_lineup.bbmodel`
  - 共享图集：`design/bousen-lantern-altar/bousen_circle_atlas.png`（256×256，16 块 64×64 像素材质）
  - 预览与定位图：`preview_tier_{1,2,3}.png`、`preview_all_tiers_lineup.png`、`slot_map.png`、`stats.json`
- 导出器与核验：尚未编写运行导出器（待开发侧按共享导出管线接入）；源 `.bbmodel` 内全部 mesh 已通过 `design/_mesh_winding.py` 的 `outward_mesh` 规范化并校验幂等性。
- 行为/业务 spec：已有业务 `gensokyou:bousen_circle`（按熄灭蜡烛数衰减，半数熄灭停产）；代码细节待开发核对。
- 规则：允许阶级 `T1 / T2 / T3`；启停与运行态判定待开发核对。
- 特殊接口：
  - **真实蜡烛宿主（硬约束）**：每座烛台中心对齐整数格 `(bx, bz)`，顶面严格平整位于整数高度 `y = H * 16u`（T1：`H∈{1,2}`；T2：`H∈{1,2,3}`；T3：`H∈{1,2,3,4}`）。其正上方一格 `(bx, H, bz)` 为真实蜡烛方块格，且所有烛台正上方 100% 露天无任何静态/动画构件遮挡（已由生成器几何断言验证）。
  - **分区交付契约**：
    - 静态主体：`static_base`、`front_walkway`、`core_pedestal`、`candle_pedestal_*`、`t1_vigil_gate` / `t2_vigil_pavilion` / `t3_grand_shrine_gate`、`pole_*`、`tower_*`。
    - 动画装饰（纯视觉，不占世界格、不遮挡烛台）：`shide_*`（纸穗）、`hanging_lantern_*`（吊灯）、`soul_wheel_*`（引魂灯轮）、`river_boat_*`（河渠纸灯舟）。
    - 行走碰撞建议：底层台基、正面石阶/微拱渡桥（简化踏步）、东西向 `z=0` 及后方 `x=0` 登坛阶梯、各座烛台实体柱身（高度 `H` 格）；外侧细灯架/牌坊上部与纯视觉浮轮不默认堵死外围动线。
    - 实际点击区域：中心 `(0, 0, 0)` 核心入口（`+Z` 正面直达）、全部 `16/32/64` 座烛台供位及上方真实蜡烛格（逐根可点亮/熄灭）。
- 配方开发：不在本次模型设计范围内（未生成 `recipes.json`）。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | 待开发登记 | 16 / `slot_0..slot_15` 按 `(H, bz, bx)` 升序 | `idle` (6.0s), `active` (4.0s) | `design/bousen-lantern-altar/bousen_circle_tier_1.bbmodel` + `stats.json` |
| T2 | 待开发登记 | 32 / `slot_0..slot_31` 按 `(H, bz, bx)` 升序 | `idle` (6.0s), `active` (4.0s) | `design/bousen-lantern-altar/bousen_circle_tier_2.bbmodel` + `stats.json` |
| T3 | 待开发登记 | 64 / `slot_0..slot_63` 按 `(H, bz, bx)` 升序 | `idle` (6.0s), `active` (4.0s) | `design/bousen-lantern-altar/bousen_circle_tier_3.bbmodel` + `stats.json` |

## 接入待办（按实际范围勾选）

- [ ] 若为全新仪式：不适用（复用 `gensokyou:bousen_circle` 既有业务）。
- [ ] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确（含真实蜡烛宿主格校验）。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、背包外观及创造栏；配方/升级仅在另行确认玩法成本并纳入本次任务时实现。
- [ ] 非 idle 客户端绑定（`active` 运行态动画驱动）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖 T1–T3 与真实蜡烛明灭衰减业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/逐根点亮熄灭/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/bousen-lantern-altar/`：已完成 T1–T3 源模型、共享图集、双动画（`idle` + `active`）、编号定位图、五视图与 1:1 合影渲染；所有烛台整数高度、平整顶面与上方零遮挡均已程序化校验。
- `docs/model-ritual-design-briefs.md`：已将 `bousen_circle` 移入“已有模型源：不要重复设计”列表。
- 已有用户工作：未触碰其他仪式、Java 源码与配方。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/bousen-lantern-altar/generate_bousen_models.py` | 通过（exit 0；台数 16/32/64、整数高度平顶、上方零遮挡、双动画、绕序幂等全过） | T1, T2, T3 | `design/bousen-lantern-altar/stats.json`、`preview_tier_{1,2,3}.png`、`preview_all_tiers_lineup.png`、`slot_map.png` |
| 运行导出 / JUnit / GameTest / 客户端实机 | 未测（尚未进入代码接入阶段） | - | - |

## 剩余风险与交付边界

- 已实现：忘川灯坛 T1–T3 美术设计、可编辑 `.bbmodel` 源、256×256 共享图集、`idle`/`active` 双循环动画、预览图、槽位定位图与统计数据。
- 自动测试通过：仅源模型几何/净空/绕序生成器自检；Java 测试未跑。
- 实机验证：未测（已人工目检全部软件渲染预览图与槽位定位图）。
- 未测/失败/后续待办：运行导出器、真实蜡烛宿主与 `BousenLanterns` 两端顺序适配、`active` 动画客户端绑定、游戏内实机渲染与交互验收。

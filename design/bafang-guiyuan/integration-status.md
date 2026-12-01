# 八方归元之仪 模型接入状态

更新时间/对应提交：2026-12-01（设计交付初稿，未接入代码）
目标范围：`gensokyou:bafang_guiyuan_circle`，model family `bafang_guiyuan`，T2 / T3 / T4 / T5（累计供位 4 / 8 / 16 / 24）；复用已有业务
开发模式：已有业务接入（纯美术/结构模型设计已交付，待开发侧完成导出、登记、`active` 运行态动画绑定与实机验收）

## 下一步（续接先读）

- 当前任务：为 `bafang_guiyuan` 编写/配置导出器（导出 T2–T5 运行网格、四类体积与 `idle`/`active` 双 clip，剔除 `preview_item_*`），并核对 `bafang_guiyuan_circle` 既有业务的 `slotOrder`、核心配方与运行态动画切换条件。
- 文件/符号：源脚本 `design/bafang-guiyuan/build_bafang_guiyuan.py`；开发侧入口见 `model-ritual-integration`（`BuiltinModelRituals`、规则与客户端动画绑定）。
- 完成判据：导出器 `--check` 通过；T2–T5 四阶模型、4/8/16/24 供位插拔、核心 GUI 与 `idle`/`active` 运行态动画切换在 JUnit/GameTest 与客户端实机验收通过。
- 阻塞/未知：
  1. `slotOrder` 是否对现有托管电池组遍历顺序敏感（设计侧按顺时针/由内向外编号 `slot_0..slot_{N-1}`，待开发核定）。
  2. `active` 动画的客户端触发条件（例如：存在有效灵力核心且处于工作/充放电/开启态，待开发按现有业务态定义接线）。
  3. T2–T5 核心合成配方与进度门槛（`design/bafang-guiyuan/recipes.json` 仅为占位草稿，未锁进度与材料，待开发核定）。
  4. 现有导出器（参考 `design/_sacrifice_model_export.py`）当前断言仅 1 个 `idle` clip；本仪式含 `idle` + `active` 双 clip，需开发侧确认多 clip 导出支持。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/bafang-guiyuan/build_bafang_guiyuan.py`
  - 可编辑源：`design/bafang-guiyuan/bafang_guiyuan_tier_{2,3,4,5}.bbmodel`、`bafang_guiyuan_all_tiers_lineup.bbmodel`
  - 共享图集：`design/bafang-guiyuan/bafang_guiyuan_atlas.png`（256×256，深板岩/灵石英/古铜金/紫晶母线）
  - 预览与定位图：`preview_tier_{2,3,4,5}.png`、`preview_all_tiers_lineup.png`、`preview_active_anim.png`、`slot_map.png`、`stats.json`
  - 网格绕序：全阶共 421 个 mesh 元素均经 `design/_mesh_winding.py` `outward_mesh` 规范化并校验 0 反向面。
- 导出器与核验：待开发新增/适配（需支持双 clip `idle` + `active` 与 `--check`）。
- 行为/业务 spec：仓库已有 `gensokyou:bafang_guiyuan_circle` 业务（托管电池组：灵力实存于各供位上的灵力核心，逐台插拔与观察，仅识别 ≤ 仪式阶级的核心；非单一大水晶储能，不直接给玩家注灵）；具体 Java 路径待开发续接核对。
- 规则：待开发核定（`toggleable`、仅接受 ≤ 仪式阶级的灵力核心、允许阶级 `T2..T5`）。
- 特殊接口：托管电池组 / `SpiritBank` / 灵力核心逐台插拔；核心菜单入口位于 `(0,0,0)` 四向通道正中。
- 配方源：`design/bafang-guiyuan/recipes.json`（占位草稿；进度、升级输入、≤9 格待开发核定）。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T2 | `bafang_guiyuan_t2` / 待定 | 4 / `[slot_0..slot_3]`（四隅 SE/NE/NW/SW） | `idle` (6.0s), `active` (2.0s) | `design/bafang-guiyuan/bafang_guiyuan_tier_2.bbmodel` |
| T3 | `bafang_guiyuan_t3` / 待定 | 8 / `[slot_0..slot_7]`（八方环 B0..B7） | `idle` (6.0s), `active` (2.0s) | `design/bafang-guiyuan/bafang_guiyuan_tier_3.bbmodel` |
| T4 | `bafang_guiyuan_t4` / 待定 | 16 / `[slot_0..slot_15]`（内环 I0..I7 + 外廊 O0..O7） | `idle` (6.0s), `active` (2.0s) | `design/bafang-guiyuan/bafang_guiyuan_tier_4.bbmodel` |
| T5 | `bafang_guiyuan_t5` / 待定 | 24 / `[slot_0..slot_23]`（内环 A0..A7 + 中台 B0..B7 + 外廊 C0..C7） | `idle` (6.0s), `active` (2.0s) | `design/bafang-guiyuan/bafang_guiyuan_tier_5.bbmodel` |

## 体积、净空与交互分层说明（设计交付）

- **静态主体 (`static_structure`)**：八角分层台基、环形母线沟槽、四向斜坡通道（`+Z/-Z/+X/-X`）、中心核心座框、4/8/16/24 座开放式灵力核心座、外围母线柱与顶部悬空导灵拱。
- **动画装饰 (`anim_*`)**：悬空导灵环（`anim_core_ring_inner/mid/outer`、`anim_crown_halo`）、相位中继棱晶（`anim_hub_prisms`）、柱身感应环（`anim_pylon_rings`）。全部位于人物头顶以上高空，属纯视觉件，**不生成实体占位或阻挡碰撞**。
- **双态动画 (`idle` vs `active`)**：
  - `idle`（6.0s 无缝循环）：待机慢速缓转与微幅呼吸（±1~2 units），不假冒运行吞吐。
  - `active`（2.0s 无缝循环）：运行态汇流——导灵环 3× 加速错向旋转并上浮展开、中继棱晶双倍速反向公转伴缩放脉动、外柱感应环同步升位共振。
- **尺寸、最大动画包络与必要净空（方块）**：
  - T2：静态 `9.75 × 9.75 × 4.41` / 最大动画包络 `10.35 × 10.35 × 5.31` / 必要净空 `11 × 11 × 6`
  - T3：静态 `12.88 × 12.88 × 6.17` / 最大动画包络 `13.48 × 13.48 × 7.07` / 必要净空 `14 × 14 × 8`
  - T4：静态 `16.62 × 16.62 × 8.72` / 最大动画包络 `17.22 × 17.22 × 9.62` / 必要净空 `18 × 18 × 10`
  - T5：静态 `20.50 × 20.50 × 11.19` / 最大动画包络 `21.10 × 21.10 × 12.09` / 必要净空 `22 × 22 × 13`
- **行走碰撞与动线**：四向主轴（`+Z/-Z/+X/-X`）设置宽坡道连接地面、外廊、中台与内台（做简化斜坡/台阶碰撞）；外围柱体为静态实体占位；高空悬拱与旋转环不占行走格。
- **实际点击区域**：核心 `(0,0,0)` 四向直达无遮挡；每个 `slot_i` 核心座顶部完全开放、高度齐腰（距对应站立台面 12 units = 0.75 格），保证可逐台点击插拔与目视检查台上灵力核心；`slot_i` 内 `preview_item_*` 仅用于预览，导出时须剔除。

## 接入待办（按实际范围勾选）

- [ ] 若为全新仪式：不适用（复用既有 `bafang_guiyuan_circle` 业务）。
- [ ] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确（含 `idle` + `active` 双 clip 导出）。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、全阶配方/升级、背包外观及创造栏。
- [ ] 非 idle 客户端绑定（`active` 运行态动画切换）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖 T2–T5 与真实灵力核心托管业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/核心菜单业务/收回再放/`active` 切换，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/bafang-guiyuan/*`：完成 T2–T5 四阶结构模型、共享 256×256 图集、`idle` + `active` 双态循环动画、供位编号图、1:1 同屏对比与动画关键帧对比预览；下一步交由开发侧按 `model-ritual-integration` 执行导出器适配与代码接线。
- 已有用户工作：无冲突改动。
- 输入变化检查：基于 2026-12-01 `docs/model-ritual-design-briefs.md` 硬约束完成。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/bafang-guiyuan/build_bafang_guiyuan.py` | 通过（exit 0；421 个 mesh 外法线校验 0 反向面） | T2/T3/T4/T5 | `design/bafang-guiyuan/preview_tier_{2,3,4,5}.png`、`preview_all_tiers_lineup.png`、`preview_active_anim.png`、`slot_map.png` |
| 导出器 / JUnit / GameTest / 客户端实机 | 未测（待开发接入阶段执行） | T2–T5 | 待补充 |

## 剩余风险与交付边界

- 已实现：T2–T5 可编辑 `.bbmodel` 源模型、共享图集、`idle`/`active` 双态循环动画、供位定位图、统计元数据与接入交接状态文档。
- 自动测试通过：仅生成脚本与 mesh 外法线几何校验；无 Java/GameTest 运行。
- 实机验证：未执行（仅完成离线软件渲染五视图、同屏缩放与 `idle`/`active` 关键帧对比图目视检查）。
- 未测/失败/后续待办：多 clip（`idle` + `active`）运行导出器适配、`slotOrder` 业务核对、运行态动画客户端状态绑定、配方核定、JUnit/GameTest 与逐阶客户端实机验收。

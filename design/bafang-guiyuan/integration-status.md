# 八方归元之仪 模型接入状态

更新时间/对应提交：2026-12-02（模型代码接入与离线验收）
目标范围：`gensokyou:bafang_guiyuan_circle`，model family `bafang_guiyuan`，T2 / T3 / T4 / T5（供位 4 / 8 / 16 / 24）；复用已有业务
开发模式：已有业务接入（导出、登记、共享核心物品与 `active` 动画绑定已完成；配方与客户端实机验收未完成）

## 下一步（续接先读）

- 当前状态：T2–T5 的运行资产、layout、四角色注册、共享核心物品变体及 `active` 动画选择已接入；原 `BafangGuiyuanBehavior` / `SpiritBank` 业务保持不变。
- 导出入口：`design/bafang-guiyuan/export_runtime.py`；`--check` 对运行网格、layout、体积、碰撞/点击代理、净空、bounds、双 clip 和角色 blockstate 做逐字节复现核验。
- 顺序核定：供位通过 `RitualPedestals.positions(match)` 读取 layout 的 `slotOrder`。托管分配的平局余量会受遍历次序影响，因此按设计源保持 `slot_0..slot_{N-1}` authored 顺序，不按坐标重排。
- 动画核定：复用现有渲染态 `KIND_BAFANG + enabled` 选择 `active`，停用或其它业务 kind 选择 `idle`；没有新增同步字段。
- 尚未完成：材料成本/升级门槛未确认，故未生成配方；GameTest 事务验收及客户端实机截图未执行。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/bafang-guiyuan/build_bafang_guiyuan.py`
  - 可编辑源：`design/bafang-guiyuan/bafang_guiyuan_tier_{2,3,4,5}.bbmodel`、`bafang_guiyuan_all_tiers_lineup.bbmodel`
  - 共享图集：`design/bafang-guiyuan/bafang_guiyuan_atlas.png`（256×256，深板岩/灵石英/古铜金/紫晶母线）
  - 预览与定位图：`preview_tier_{2,3,4,5}.png`、`preview_all_tiers_lineup.png`、`preview_active_anim.png`、`slot_map.png`、`stats.json`
  - 网格绕序：全阶共 421 个 mesh 元素均经 `design/_mesh_winding.py` `outward_mesh` 规范化并校验 0 反向面。
- 导出器与核验：`design/bafang-guiyuan/export_runtime.py` 已实现，layout version 为 1；运行资源保留 `idle`/`active` 双 clip 并剔除 `preview_item_*`。
- 行为/业务 spec：已有 `gensokyou:bafang_guiyuan_circle` 托管电池组行为（灵力实存于真实祭品台核心，仅识别不高于仪式阶级的核心）；本次复用现有 `BafangGuiyuanBehavior`，未改扣费/储能业务。
- 规则：已接入 `toggleable=true`、无额外供物要求、允许阶级 `T2..T5`；行为继续按既有核心阶级门槛识别托管核心。
- 特殊接口：托管电池组 / `SpiritBank` / 灵力核心逐台插拔；核心菜单入口位于 `(0,0,0)` 四向通道正中。
- 配方源：`design/bafang-guiyuan/recipes.json`（占位草稿；进度、升级输入、≤9 格待开发核定）。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T2 | `bafang_guiyuan_t2` / 1 | 4 / `[slot_0..slot_3]`（四隅 SE/NE/NW/SW） | `idle` (6.0s), `active` (2.0s) | `design/bafang-guiyuan/bafang_guiyuan_tier_2.bbmodel` |
| T3 | `bafang_guiyuan_t3` / 1 | 8 / `[slot_0..slot_7]`（八方环 B0..B7） | `idle` (6.0s), `active` (2.0s) | `design/bafang-guiyuan/bafang_guiyuan_tier_3.bbmodel` |
| T4 | `bafang_guiyuan_t4` / 1 | 16 / `[slot_0..slot_15]`（内环 I0..I7 + 外廊 O0..O7） | `idle` (6.0s), `active` (2.0s) | `design/bafang-guiyuan/bafang_guiyuan_tier_4.bbmodel` |
| T5 | `bafang_guiyuan_t5` / 1 | 24 / `[slot_0..slot_23]`（内环 A0..A7 + 中台 B0..B7 + 外廊 C0..C7） | `idle` (6.0s), `active` (2.0s) | `design/bafang-guiyuan/bafang_guiyuan_tier_5.bbmodel` |

## 体积、净空与交互分层说明（设计交付）

- **静态主体 (`static_structure`)**：八角分层台基、环形母线沟槽、四向斜坡通道（`+Z/-Z/+X/-X`）、中心核心座框及小型紫晶接收棱晶（只标示传输落点，不代表储能）、4/8/16/24 座开放式灵力核心座、外围母线柱与顶部悬空导灵拱。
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

- [x] 若为全新仪式：不适用（复用既有 `bafang_guiyuan_circle` 业务）。
- [x] 源→运行资产可复现；T2–T5 槽序/locator/体积/净空/bounds 与双 clip 已由导出器核验。
- [x] definition + 独立 RitualRules；四角色和原 BE 有效方块集合已登记。
- [x] 共享核心 layout 组件、背包模型变体及创造栏接入；全阶配方/升级暂缓，成本未确认。
- [x] `active` 动画绑定及中英文核心/方块名称。
- [x] Bafang 专项 JUnit（layout/slot/clip/rules）与既有托管行为 JUnit 通过。
- [ ] JEI/指导书在客户端的发现与呈现尚未实机核验。
- [ ] 无旧模板时业务/迁移、重载、冲突、回滚、陈旧 handler 等 GameTest 未执行。
- [ ] 逐阶客户端外观/空满台/核心菜单/收回再放/`active` 切换尚无实机截图。
- [ ] 外部兼容/性能尚未测试。

## 本次改动与续接定位

- `design/bafang-guiyuan/build_bafang_guiyuan.py`：中心核心座补入小型接收棱晶与铜制夹环；棱晶顶端贴近灵力焦点球下缘，保留中心操作空间，不伪装成储能核心。已重建 T2–T5 源模型与预览，统计面数为 1172/1860/3204/4412。
- `design/bafang-guiyuan/export_runtime.py`：可复现导出 T2–T5 网格、双 clip、槽 locator、点击/碰撞代理、净空与动画包络；供位仍为 4/8/16/24。
- `RitualCoreRenderer`：八方归元提交灵力焦点球前显式冲刷模型图集批次，避免模型批次延迟到球体效果之后绘制；焦点球原有深度遮挡规则不变。
- 球体视觉调整：焦点核半径 `1.0→0.78`、密度 `0.72→0.88`；外围灵气场缩小 10%、填充 `0.08→0.18`。两层雾纹分别接入时间滚动与慢速旋转，并保留缓慢呼吸；为焦点核着色器补接 `Time` uniform。
- Java 接入：`BuiltinModelRituals`、`ModBlocks`、`ModBlockEntities` 与客户端动画绑定新增八方归元；继续复用现有业务 BE/真实祭品台和共享 `model_ritual_core`，未新增逐阶 item 或猜测配方。
- 中英文名称及共享物品选择器已接入；保留工作区原有万象共鸣改动，未覆盖其内容。
- 输入变化检查：T2–T5 `.bbmodel` 与预览由生成器重建；布局身份、槽序和业务逻辑未改，图集材质复用现有定义。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/bafang-guiyuan/build_bafang_guiyuan.py` | 通过；四阶源模型重建，网格外法线检查无反向面；静态接收端不增加碰撞或点击代理 | T2/T3/T4/T5 | `preview_tier_{2,3,4,5}.png`、`preview_all_tiers_lineup.png`、`preview_active_anim.png`、`slot_map.png` |
| `python design/bafang-guiyuan/export_runtime.py --check` | 通过；逐字节复现四阶运行资源，含模型网格、slotOrder、双 clip、hit/collision/clearance 和 bounds | T2–T5 | `src/main/resources/data/gensokyou/model_rituals/bafang_guiyuan_t{2,3,4,5}.json` |
| `python tools/model_ritual_items.py --check` | 通过：38 个共享核心物品模型变体、30 个既有配方；本次只新增 Bafang 模型变体，未加配方 | T2–T5 | `assets/gensokyou/models/item/model_ritual_core.json` |
| `python tools/lang_audit.py` | 通过；中英文齐全，无 Java literal/data-derived 缺失 | T2–T5 | `assets/gensokyou/lang/{zh_cn,en_us}.json` |
| `python tools/check_model_ritual_baseline.py --check` | 通过；182 个冻结兼容资源不变，扩展资源单独由导出器核验 | 基线 | `src/test/resources/model_ritual_baseline/assets.json` |
| `.\tools\gradle_task.ps1 compileJava` | 通过；包含焦点球与模型批次顺序调整 | Bafang 渲染器 | `build/agent-logs/20261202-154623-compileJava.log` |
| `.\tools\gradle_task.ps1 test --tests '*BafangGuiyuan*'` | 通过；编译并运行 Bafang 模型接入与既有托管行为 JUnit | T2–T5 | `build/agent-logs/20261202-162012-test.log` |

## 剩余风险与交付边界

- 已实现：源模型、中心传输接收端、运行时 T2–T5 layouts、四角色/BE 登记、共享核心库存模型变体、中文/英文名称、idle/active 客户端动画选择、焦点球优先于模型图集批次提交，以及更浓缩小并带旋转雾纹/呼吸的球体效果。既有托管存储和 SpiritBank 业务未改。
- 自动验证通过：导出可复现检查、核心物品生成器检查、语言审计、冻结基线校验、Java 编译，以及 Bafang 专项 JUnit。
- 尚未验证：GameTest 的真实结构展开/冲突/迁移/重载与陈旧 handler；客户端实机逐阶外观、供物、球体视觉与遮挡效果和动画切换。
- 待玩法确认：核心合成材料与升级进度；当前没有新增 Bafang 配方，不能据此声称生存合成流程已完成。

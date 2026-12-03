# 忘川灯坛 模型接入状态

更新时间/对应提交：2026-12-03（T1–T3 重设计模型重新导入；沿用已有业务与配方）
目标范围：`gensokyou:bousen_circle`、`bousen_circle` model family、阶级 `T1 / T2 / T3`（累计烛台供位 `16 / 32 / 64`）；复用已有业务
开发模式：已有模型重新导入；工程已有三阶导出器、运行登记、真实蜡烛交互与运行态动画绑定

## 下一步（续接先读）

- 当前任务：本次三阶新版主体与背包网格重新导入已完成；导出、兼容性、JUnit、三阶真实世界测试与客户端网格烘焙已验证。
- 文件/符号：`export_runtime.py::pedestal_layout_faces`、`BousenModelTest`、`BousenModelGameTests`、`ModelRitualAnimations::bousenClip`。
- 完成判据：导出 `--check`、已发布 v1 布局保持一致、真实蜡烛放置与产灵、客户端新外形/动画及迁移回放通过。
- 兼容性：重设计只改变渲染网格；导出器显式保留 v1 烛台点击/碰撞轮廓。三阶完整 layout JSON 与导入前/HEAD 一致（比较忽略工作副本 CRLF/LF），结构指纹、代理位置和槽序保持不变。
- 后续实机证据：完整逐阶截图/全部蜡烛位操作/产灵动画/迁移回放尚未取得。本次临时客户端验证未通过，不能标记完整客户端验收；详见验证表。后续应先解决验收启动配置中的编译输出目录问题，避免重复使用该临时 init script。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/bousen-lantern-altar/generate_bousen_models.py`
  - 源模型：`design/bousen-lantern-altar/bousen_circle_tier_{1,2,3}.bbmodel`、`bousen_circle_all_tiers_lineup.bbmodel`
  - 共享图集：`design/bousen-lantern-altar/bousen_circle_atlas.png`（256×256，16 块 64×64 像素材质）
  - 预览与定位图：`preview_tier_{1,2,3}.png`、`preview_all_tiers_lineup.png`、`slot_map.png`、`stats.json`
- 导出器与核验：`design/bousen-lantern-altar/export_runtime.py`；已按新版源重新导出并通过 `--check`。源 mesh 与实际骨骼/背包 OBJ 的有向顶点、UV、非原地规范化及幂等性已核对。
- 行为/业务 spec：复用 `gensokyou:bousen_circle`；`BousenLanterns` 的模型分支按 layout 供位顺序读取支撑格正上方的真实蜡烛，空位计入熄灭分母；点亮数严格大于半数才产灵。
- 规则：允许阶级 `T1 / T2 / T3`，可启停；客户端 `active` 条件为已启动且点亮数严格大于半数，其余为 `idle`。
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
| T1 | `gensokyou:bousen_circle` / v1 | 16 / `slot_0..slot_15` 按 `(H, bz, bx)` 升序 | `idle` (6.0s), `active` (4.0s) | 新版源模型 + 运行 layout；1772 面、89 代理 |
| T2 | `gensokyou:bousen_circle_t2` / v1 | 32 / `slot_0..slot_31` 按 `(H, bz, bx)` 升序 | `idle` (6.0s), `active` (4.0s) | 新版源模型 + 运行 layout；3124 面、189 代理 |
| T3 | `gensokyou:bousen_circle_t3` / v1 | 64 / `slot_0..slot_63` 按 `(H, bz, bx)` 升序 | `idle` (6.0s), `active` (4.0s) | 新版源模型 + 运行 layout；6220 面、381 代理 |

## 接入待办（按实际范围勾选）

- [ ] 若为全新仪式：不适用（复用 `gensokyou:bousen_circle` 既有业务）。
- [x] 源→运行资产可复现；槽序/locator/四类体积与包围盒保持 v1，真实蜡烛宿主格不被代理占用。
- [x] 现有 definition + 独立 RitualRules、四角色/BE 登记已核对，相关 JUnit 通过。
- [x] 共享核心 layout 组件与背包模型选择器已核对；本次不开发配方。
- [x] 现有 `active` 客户端绑定及其门槛已核对，相关 JUnit 通过；本次未修改 JEI/指导书/翻译。
- [x] 目标相关 JUnit 与 T1–T3 共 3 个真实世界必测用例通过，覆盖真实蜡烛放置、位序重扫与半数阈值规则。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/逐根点亮熄灭/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `src/main/resources/assets/gensokyou/models/block/bousen_circle{,_t2,_t3}/{body,inventory}.obj`：已同步新版阶梯台脚与八棱柱身，运行内容实质变化共 6 个网格文件。
- `export_runtime.py::pedestal_layout_faces`：渲染采用新版源，碰撞/点击采样继续使用 v1 烛台轮廓，避免美术更新改变存档/迁移结构身份。
- `tools/test_mesh_winding.py`：在原有回归框架补入忘川 T1–T3；本次定点运行忘川相关实际导出核验与通用绕序用例。
- `BousenModelGameTests::TEMPLATE`：改用本测试自身的 `gensokyou_bousen` 模板命名空间并复制共享空模板；原入口会被 NeoForge 按模板 namespace 过滤为零用例。新增测试模板从正式 jar 排除，归档边界检查同步登记。
- 证据：`build/bousen-reimport-evidence/{import-diff,layout-compatibility,junit-summary,gametest-summary}.json`；客户端临时验证代码与 init script 也仅放在该忽略目录，不进入生产源码。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| 历史设计生成器自检（本次未重绘源模型/预览） | 原交接记录为通过；本次对新版源另跑下述几何、导出及绕序检查 | T1, T2, T3 | `design/bousen-lantern-altar/stats.json`、源交付预览 |
| `python design/bousen-lantern-altar/export_runtime.py --check` | 通过；三阶完整 layout JSON 与原 v1 一致，主体/背包为新版网格 | T1, T2, T3 | `build/bousen-reimport-evidence/import-diff.json`、`layout-compatibility.json` |
| 定点运行 `tools.test_mesh_winding.WindingTest`（MODELS 仅忘川） | 10 项通过，0 失败；含源 mesh 与实际骨骼/背包 OBJ、UV 核对 | T1, T2, T3 | 本次工具输出 |
| 新版源 `validate_tier_geometry`；源/运行图集哈希比较 | 通过；112 座烛台整数高度、上方净空与图集一致 | T1, T2, T3 | 本次工具输出 |
| `python tools/model_ritual_items.py --check`；`python tools/check_model_ritual_baseline.py --check` | 通过；共享核心选择器有效，168 个冻结文件一致，14 个可选历史预览缺失 | 全局基线 | 本次工具输出 |
| wrapper `test --tests '*BousenModelTest' --tests '*ModelRitualCompatibilityTest'` | exit 0；4 + 135 项通过，0 失败/跳过 | T1, T2, T3 + 兼容性 | `build/agent-logs/20261203-231714-test.log`、`build/bousen-reimport-evidence/junit-summary.json` |
| 修正模板后的 wrapper `runGameTestServer verifyNoTestContent -PbousenModelTestsOnly -PgameTestDirectory=build/bousen-reimport-gametest` | 3 个 required 全过（0 失败/跳过，2.598s）；jar 归档边界通过。服务端随后停在保存世界，wrapper 于 1800s 超时并保留后台构建；异步 shell 报 exit 1，不将整条 Gradle 命令记为成功 | T1, T2, T3 | `build/agent-logs/20261203-232832-runGameTestServer_verifyNoTestContent.log`、`build/bousen-reimport-evidence/gametest-summary.json` |
| 原世界测试入口 | 无有效验收：`No test functions were given`；已修正模板 namespace，并由上一行真实执行的 3 个用例取代 | - | `build/agent-logs/20261203-232234-runGameTestServer.log` |
| 隔离客户端资源烘焙 | 通过：新版三阶 1772 / 3124 / 6220 个带正确图集的 authored quads 已在真实客户端烘焙 | T1, T2, T3 | `build/agent-logs/20261203-232511-runClient.log` |
| 完整客户端截图/交互验收 | 未通过、未取得截图。首次临时验证脚本未加载；改用独立运行入口后，临时 classes 输出缺失导致 Mixin 类无法加载。属于临时验收配置失败，不标为游戏交互通过 | 未验收 | `build/agent-logs/20261203-233357-runBousenReimportClient.log` |

## 剩余风险与交付边界

- 已实现：三阶重设计模型的世界/背包网格重新导入，保留 v1 结构身份与真实蜡烛供位。
- 自动测试通过：导出复现、源几何净空、实际 OBJ 绕序/UV、共享物品选择器、冻结基线、139 项相关 JUnit、三阶共 3 个 GameTest required 与 jar 归档边界。
- 实机验证：三阶资源已通过真实客户端烘焙；完整客户端截图/逐台交互验收未通过，不能用源预览图或烘焙日志代替。
- 本次不修改其他仪式、业务规则或配方；外部兼容/性能未测。首次编译曾被并行开发的 `ShujouModelGameTests` 缺失方法阻塞，原工作后续修正后已正常通过，本次未修改该文件。

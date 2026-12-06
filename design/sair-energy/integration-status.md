# 赛尔能源模型接入状态

更新时间：2026-12-06；本次工作未提交。
范围：已有业务 `gensokyou:sair_energy_circle`，model family `gensokyou:sair_energy`，T0。

## 下一步

- 本次制作与接入已完成；后续外观调整从 `build_sair_energy.py` 和 `tools/textures/sair_energy.py` 继续。
- 调整后先运行源生成器、`export_runtime.py`，再分别 `--check`；核心/迁移外观由 `tools/model_ritual_items.py` 维护。
- 当前无阻塞。

## 已核实输入

- 业务：`SairEnergyBehavior`，成型被动生效，每 20 tick 补满缓存并向槽核回流，恒定路由输出。
- 规则：T0，零供位，`slotOrder=[]`，空祭品，`toggleable=false`。
- 核心：共享 `model_ritual_core` + `gensokyou:model_ritual_layout=gensokyou:sair_energy`。
- 获取：创造栏提供；保持创造调试用途，无生存配方。
- 特殊接口：原灵力核心槽、缓存及路由供灵；复用现有菜单和迁移事务。
- 源：`build_sair_energy.py`、`sair_energy_tier_0.bbmodel`、`sair_energy_atlas.png`。
- 图集：`tools/textures/sair_energy.py` 的 16×16 ASCII 材质，经 `gen_tex` 合成 256×256 模型图集。
- 导出：`export_runtime.py`，支持只读 `--check`；共享 `_sacrifice_model_export.Exporter`。

| 阶级 | layout / version | 供位 / slotOrder | 动画 |
|---|---|---|---|
| T0 | `gensokyou:sair_energy` / 1 | 0 / `[]` | `idle`，6 秒 |

## 设计与交互

- 16 模型单位/格，Y 向上，正面 +Z；锚点位于底座中心。
- 深灰八角基岩底座、四根约束柱、青色悬浮晶体、正面无限标识及黄黑警示条。
- 晶体沿 Y 轴 ±1.5 单位循环浮动；台体静止，任意可达主体打开原核心菜单。
- 静态主体负责点击和行走碰撞；悬浮晶体为纯视觉动画，晶体上部仅留净空。
- 静态尺寸 2.375×2.1875×2.375 格（X/Y/Z）；218 面，27 构件；`body` / `energy_core` 两个运行网格。
- 净空 3×3×3；15 个点击/碰撞格、12 个仅净空格。渲染 bounds 为 `[-0.9375,-0.25,-0.9375,1.9375,2.53125,1.9375]`。
- 无供盘，无玩家方块宿主；零供位无需独立台体选中框资源。

## 接入与证据

- [x] 源模型、图集、运行布局、骨骼 OBJ、GUI 缩略图可复现。
- [x] definition、四角色方块、原 BE 有效集合与创造栏身份；服务端创造栏精确一份 T0。
- [x] 无旧模板的目标业务、缓存/槽核、BE 保存重载、冲突与迁移回滚验证。
- [x] 客户端预览、idle、原菜单、GUI 收回再放与背包图标；正/背面、菜单、创造栏与再展开截图已打开核对。

已有用户工作：保留 `AGENTS.md` 改动与 `openspec/changes/add-ritual-crafting-workbench/`。

## 验证证据

| 命令/检查 | 结果 | 证据 |
|---|---|---|
| `python design/sair-energy/build_sair_energy.py --check` | PASS | T0 / 零供位 / 6 秒 idle |
| `python design/sair-energy/export_runtime.py --check` | PASS | 218 面，绕序翻转 0、封盖修复 0；15 代理 + 12 净空 |
| `python tools/model_ritual_items.py --check` | PASS | 93 外观、30 既有配方；赛尔仅增加外观 |
| `python tools/model_ritual_thumbnails.py --only sair_energy --check` | PASS | 64×64 RGBA，GUI 两面；非 GUI 保留 OBJ |
| `python tools/model_ritual_thumbnails.py --check` | PASS，93 layouts | 241454 OBJ faces → 186 GUI quads |
| `python -m unittest tools.test_model_ritual_thumbnails` | 6 tests，零失败 | 包含全部已登记布局/外观双射 |
| `python tools/check_model_ritual_baseline.py --check` | PASS | 157 个冻结文件保持完整 |
| `python tools/lang_audit.py` | PASS | 中英名称、语言键核对 |
| `tools/gradle_task.ps1 test --tests '*SairEnergyModelTest' --tests '*ModelRitualCompatibilityTest' --tests '*ModelRitualRegistryTest'` | 221 tests，零失败/错误/跳过 | `build/agent-logs/20261206-104018-test.log`；`build/test-results/test/` |
| `tools/gradle_task.ps1 runGameTestServer -PsairEnergyModelTestsOnly -PgameTestDirectory=build/sair-energy-model-gametest-run` | 4/4 required PASS，零失败 | `build/agent-logs/20261206-104140-runGameTestServer.log`；独立业务、GUI 迁移、冲突/回滚、共享代理契约 |
| `tools/gradle_task.ps1 runClient -PsairEnergyModelPreview` | `SAIR_CLIENT PASS layouts=1` | `build/agent-logs/20261206-104311-runClient.log`；`evidence/client-report.json` |

兼容名单补齐仓库原已有的 `doll_orchestration_t3/t4/t5`；冻结期望与布局指纹保持原值。

客户端证据：`evidence/client-idle-a.png`、`client-rear.png`、`client-gui.png`、`client-creative-cores.png`、`client-restored.png`。
实机值：缓存容量 10,000,000,000；未启用状态下已向真实槽核充入 2,000；GUI 迁移凭证进入 `COMPLETED`。
两个 idle 采样的晶体 Y 位移为 -0.2 / +1.2 模型单位，迁移后 idle 继续推进。

## 使用

在创造模式的“仪式核心”标签页领取“赛尔能源核心（创造）”，放到地面，再右键预览核心展开。
保留 3×3×3 净空；右键静态主体进入原菜单，可放灵力核心充能或使用“迁移”收回。
源模型可直接在 Blockbench 打开：`sair_energy_tier_0.bbmodel`；五视图为 `preview.png`。

本次验证覆盖 T0 自身业务与共享接入；第三方灵力管线及性能专项未测。

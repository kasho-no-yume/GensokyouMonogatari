# 丰穰神的献礼 模型接入状态

更新时间/对应提交：2026-12-03（模型接入完成；追加 T2 金环底面修复，未提交）
目标范围：`gensokyou:houjouno_teihou_circle`、model family `houjouno_teihou`、T0/T1/T2；复用仓库已有业务
开发模式：已有业务接入；不改变母种、耗灵、周期或产出公式，不新增生存配方

## 下一步（续接先读）

- 当前任务：T2 金环底面修复已完成；导出、11 项网格回归、资源哈希、客户端正下方/正上方截图与打包均通过。后续若要增加生存配方，先独立确认成本与升级链。
- 续接入口：本目录 `export_runtime.py`；`BuiltinModelRituals`；`HoujounoModelTest`、`HoujounoModelGameTests`、`HoujounoModelPreview`。
- 完成证据：导出可复现；相关 JUnit 298/298、无旧模板 GameTest 10/10 required、真实客户端 T0/T1/T2 均通过，截图已打开核检。
- 基线检查已通过：按用户要求，历史设计预览/槽位图/排列对比模型为可选资产；14 项缺失跳过，现存 168 个冻结文件哈希均未变。未重建旧资产、未刷新基线。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/houjouno-teihou/design-spec.md`、`houjouno_tier_{0,1,2}.bbmodel`、`houjouno_atlas.png`（256×256）、`slot_map.png`、`stats.json`（构建脚本 `build_houjouno.py` 已复现并完成五视图/1:1 排列肉眼核检）
- 导出器：`export_runtime.py` 复用 `design/_sacrifice_model_export.py`；`--check` 逐字节只读校验，源 `.bbmodel`、PNG 与建模脚本未修改。
- 行为：`HoujounoTeihouBehavior`；逐台解析同一 harvest provider，母种不消耗；有效台整批足额扣费，停机仍允许槽核补灵。实际产物沿 `RitualOutputs` 从核心附近落出，不是每盘独立库存。
- 规则：独立 `RitualRules.Settings`，允许阶级 `[0,1,2]`、`toggleable=true`、无一次性/周期祭品要求；普通单件供位 4/8/12，槽核在原核心菜单。
- 槽序：业务遍历全部有效供位，无内外圈限制或先后折叠语义；确定采用设计编号 `[0..N-1]`，由共用映射贯通业务、点击、自动化与迁移，不按世界坐标重排。
- 特殊接口：无真实世界方块宿主；`preview_item_*` 全部剔除，每个 `slot_<id>` 保留 mesh-free locator 和 idle 轨道。
- 动画/体积：仅 `idle`，纸垂/铃/稻穗与金环为视觉件；催产沿用原 `KIND_SACRIFICE` 光柱，无需新增工作 clip。render bounds 覆盖 48 格光柱，但不将其变成净空/代理。
- 碰撞/点击：平台填实，坡道覆盖相应台基高度而非叠加；高空装饰不堵路。相邻 T1 供盘的保守采样边缘按最近 locator 分区，保留完整碰撞，避免点击串槽。
- 配方开发：不在本次范围；共享核心背包选择器新增三阶，无新增/修改配方。创造栏自动枚举；JEI 现有 layout 组件子类型解释器无需新增分支。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | `gensokyou:houjouno_teihou` / 1 | 4 / `[0,1,2,3]` | `idle` (6.0s) | `houjouno_tier_0.bbmodel` → 同名 layout；49 代理 / 74 净空格 |
| T1 | `gensokyou:houjouno_teihou_t1` / 1 | 8 / `[0..7]` | `idle` (6.0s) | `houjouno_tier_1.bbmodel` → 同名 layout；124 代理 / 341 净空格 |
| T2 | `gensokyou:houjouno_teihou_t2` / 1 | 12 / `[0..11]` | `idle` (8.0s) | `houjouno_tier_2.bbmodel` → 同名 layout；212 代理 / 998 净空格 |

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；槽序/locator/四类体积与包围盒契约通过。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、三阶背包外观及创造栏分组/升序；无新分阶 item ID。
- [x] 复用现有催产光柱；新增中英文核心/方块名称及指导书模型操作页；JEI 子类型复用已有组件解释器（代码核对）。
- [x] 目标相关 JUnit/GameTest 通过，覆盖全部三阶和真实业务。
- [x] 无旧模板时业务/迁移可用；磁盘保存重载、容器保护、二次确认、失败回滚、陈旧 handler 与物品/灵力对账。
- [x] 逐阶真实客户端外观/空满台/正面坡道步行/核心菜单业务/迁移再放，截图已打开检查。
- [ ] 生存配方/升级成本、Jade/第三方管线、非原版作物和性能专项：未纳入或未测，见末节。

## 本次改动与续接定位

- `export_runtime.py` → `data/gensokyou/model_rituals/houjouno_teihou*.json`、三阶 OBJ/骨骼/背包模型、共享图集副本与四角色空壳资源；不重绘模型和贴图。
- `BuiltinModelRituals`、`ModBlocks`、`ModBlockEntities` 完成最小内容登记；业务、共用装配/迁移/供物采样和 capability 实现未修改。
- `tools/model_ritual_items.py` 只扩展 model-only 变体；`tools/gen_ritual_book_entries.py --only houjouno_teihou_circle` 只重生目标条目。
- `HoujounoModelTest`、`HoujounoModelGameTests`、`HoujounoModelPreview` 与 focused Gradle 开关提供复测入口；测试代码未进入发布 jar。
- 已有用户工作：开工时存在灵浴及公共 build/lang/模型选择器/测试修改；仅在共享文件追加目标内容，保留已有修改。源模型、原配方目录和冻结期望均未改。
- T2 金环仰视修复：源 `t2_halo_ring` 的四层轮廓只生成外壁/顶面/内壁，底部有 24 条开口边，原绕序正确。共享导出器新增纯渲染 `render_mesh` 扩展点，目标导出器按顶环 UV 补齐 12 个朝下四边形；孔洞保留，骨骼与背包同时生效，原布局采样路径不变。
- 本次差异证据：`build/houjouno-halo-fix/asset-diff.json` 核对 3162 个文件，运行资源仅目标两个 OBJ 变化；`face-diff.json` 确认两个 OBJ 均只新增 12 面、无移除或替换原有有向面/UV。三阶 layout、源 `.bbmodel`、图集和其他运行资源字节不变。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/houjouno-teihou/build_houjouno.py` | 通过 / 0（离线建模与五视图/1:1 渲染，已逐张打开检查） | T0/T1/T2 | `design/houjouno-teihou/preview_tier_{0,1,2}.png`, `preview_all_tiers_lineup.png`, `slot_map.png` |
| `python design/houjouno-teihou/export_runtime.py --check` | 金环修复后通过 / 0；4/8/12 槽、606/1298/2332 面、clip/locator/采样分区断言 | T0/T1/T2 | 导出器逐阶摘要 |
| `python -m unittest tools.test_mesh_winding -v` | 金环修复后通过 / 0，11 tests；含实际骨骼及背包 OBJ 有向面/UV，顶/底环面积、面朝向与中孔半径；旧资源下底面 0/12 的回归已复现 | T0/T1/T2 + 共用网格 | `tools/test_mesh_winding.py`；`build/houjouno-halo-fix/{asset,face}-diff.json` |
| `python tools/model_ritual_items.py --check`、`python tools/lang_audit.py` | 均通过 / 0；59 模型变体，仍为原 30 配方 | T0/T1/T2 | 共享选择器与语言审计输出 |
| `.\tools\gradle_task.ps1 test --tests '*ritual.model.*' --tests '*Houjouno*'` | 通过 / 0，14 suites / 298 tests，0 failure/error/skipped；目标 layout 3、原业务单测 9 | T0/T1/T2 + 共用模型回归 | `build/agent-logs/20261203-203935-test.log`、`build/test-results/test/` |
| `.\tools\gradle_task.ps1 runGameTestServer -PhoujounoModelTestsOnly -PgameTestDirectory=build/houjouno-model-gametest-focused` | 通过 / 0，10 required 全通过，0 跳过；实际清空旧模板集合 | T0/T1/T2 | `build/agent-logs/20261203-203329-runGameTestServer.log` |
| `.\tools\gradle_task.ps1 runClient jar verifyNoTestContent -PhoujounoModelPreview` | 金环修复后通过 / 0；`HOUJOUNO_CLIENT PASS layouts=3`；真实 GUI 单轮产物 4/32/192 件、母种不耗、正面步行、迁移/77 缓存回放 | T0/T1/T2 | `build/agent-logs/20261203-235525-runClient.log`、`build/houjouno-model-preview/houjouno-client-pass.txt` |
| 客户端截图核检 | 接入时已打开全阶前/后视、GUI、光柱及联系表；本次追加正下方/正上方两张并实际打开检查，金环上下表面完整、中孔保留 | T0/T1/T2；本次专项 T2 | `build/houjouno-model-preview/screenshots/houjouno-t2-halo-{below,above}.png`；同目录全阶截图共 29 张 |
| `jar verifyNoTestContent`（同次 wrapper 调用） | 金环修复后通过 / 0；测试资产未混入 jar；包内两个修复 OBJ 与源资源逐字节相同 | 全部 | `build/agent-logs/20261203-235525-runClient.log`、`build/libs/gensokyou-1.0.0.jar`、`build/houjouno-halo-fix/jar-check.json` |
| `python tools/check_model_ritual_baseline.py --check` | 通过 / 0：168 个现存冻结文件未变，14 个可选历史设计预览/排列资产缺失跳过；在场预览仍检查哈希 | 历史资产，不是目标新增内容 | 未刷新基线；目标源文件与原配方 `git diff --exit-code HEAD -- ...` 为 0 |
| `python -m unittest tools.test_model_ritual_baseline -v` | 通过 / 0，4 tests；可选预览缺失通过、在场变更失败、正式源/运行资源缺失仍失败 | 基线验收策略 | `tools/test_model_ritual_baseline.py` |

## 剩余风险与交付边界

- 已实现：三阶从交付源到运行资产、独立内容登记、共享核心、创造栏、原母种催产/供灵业务、交互/自动化与迁移、指导书/翻译；无生存配方。
- 自动测试与客户端已通过的范围见上表。首次 GameTest 的客户端渲染态/磁盘重载夹具，以及首次客户端产物对账漏计玩家自然拾取，均已修正后重跑通过；没有为通过测试修改生产业务。
- 未测：Jade 与第三方自动化模组、额外作物模组、低特效设置、远距/视锥边界专项、相邻实例与跨区块性能、T2 东西坡道实际步行、指导书/JEI 每个 UI 操作。不得由已测的原版能力或截图代签这些范围。
- 可选预览：旧资产的 14 项缺失已按用户要求设为非阻塞，基线检查通过；正式源模型、图集、运行资源与生成脚本仍须满足冻结基线。

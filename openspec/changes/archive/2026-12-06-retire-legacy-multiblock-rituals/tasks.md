## 1. 接手与消费盘点

- [x] 1.1 复查当前工作树 `git status` 和目标文件 diff；记录本次不覆盖的既有改动，尤其仪式工作台、模型仪式、配方与已改过的 Patchouli 工作台页。
- [x] 1.2 固定保留身份清单：`ritual_core` 方块/物品与 `tier=0..5` 视觉资源、仪式石及装饰变体、祭品台、两根杖 item ID/模型/贴图、全部模型核心/布局/行为、模型迁移与工作台配方。
- [x] 1.3 全仓搜索旧数据/API/功能引用（`RitualPatternLoader`、`RitualPattern`、`RitualMatcher`、`RitualBuilderPlacement`、`rituals/*.json`、`RitualCapture`、builder/editor item/menu/component/payload），逐条标注“迁到 ModelRitualLayout/Definition/Rules”或“随旧功能删除”；不得只按文件名批量删除。
- [x] 1.4 盘点所有从 pattern 读取模型运行所需几何或内容状态的代码，至少核查 `RitualPedestals`、`RitualFxLayout`、`RitualCoreRenderer`、`BousenLanterns`、模型业务 `RitualPatternLoader.byId` 查询、`BoundSupplySyncServer`、`RitualMigration` 半径/范围、`MigrationStructure`、调试命令与 `ModelRitualPerformance`。

## 2. 模型仪式脱离旧 pattern

- [x] 2.1 模型祭品台、台位排序、定位/动画与自动化全部改由 `ModelRitualLayout` 的 authored slot ID、slotOrder 和位置转换 API 提供；保持既有各仪式真实槽位映射与物品语义。
- [x] 2.2 将模型粒子/特效几何、表面采样、范围/包络及迁移预检改由模型布局 bounds/cells/clearance 提供；模型内容存在性和业务规则查询改走模型 definition/`RitualRules`，不再用旧 pattern 是否加载作为启用条件。
- [x] 2.3 从模型网络同步、客户端缓存和运行索引中移除旧 pattern 全量/原始 JSON 通道；模型登录、重载、行为与 JEI 运行不依赖旧 pattern 快照。
- [x] 2.4 以旧 pattern 集合为空为前提运行所有已登记模型的核心测试和实际业务测试；重点覆盖无尽藏、人偶编排、忘川灯坛、灵浴、八方归元、结界破坏、迁移与渲染几何。

## 3. 通用核心与手杖退役

- [x] 3.1 将 `gensokyou:ritual_core` 拆为无 BE/无 ticker/无仪式交互的装饰方块，保留同一 block/item ID、原物品合成用途、基础碰撞/外观及 `tier=0..5` blockstate/模型/调色板资源；确认模型核心仍使用真实 BE、renderer、模型 animation 和公共业务宿主。
- [x] 3.2 删除旧通用核心的 pattern 重扫、成型/失效处理、旧结构提示、红石派发、旧匹配 GUI 与 builder/wand 让位分支；保留模型核心点击主体、供位、菜单、自动化与业务交互。
- [x] 3.3 将 `ritual_builder`、`ritual_wand` 改为无行为普通物品，保留 registry ID/本地化名称/模型/贴图；从所有创造标签隐藏并移除 `ritual_builder` 配方。
- [x] 3.4 删除 builder/editor 专属 Data Components、binding/selection state、菜单与 screen、交互事件、预览/HUD/冲突 renderer、network payload/handler、注册和客户端注册；逐项确认没有模型仪式调用依赖被连带删除。
- [x] 3.5 删除仅给旧构建器使用的 guide progression builder trigger/状态检查及其 advancement 条件；不在本任务改动 Patchouli 书本 entry/lang 正文。

## 4. Legacy 迁移、数据和工具清理

- [x] 4.1 `RitualMatch`/匹配入口只接收模型表示；删除旧 matcher、legacy resolver 分支和旧结构扫描路径，不让缺失表示隐式回退到 legacy。
- [x] 4.2 `MigrationStructure`、`RitualMigration` 与 packed-item 展开只接受精确模型布局身份/version；保留模型预览、障碍确认、事务、回滚、缓存/物品守恒和无尽藏世界账本；旧表示拒绝且不转换。
- [x] 4.3 删除 `src/main/resources/data/gensokyou/rituals/*.json` 全部 legacy pattern 文件及其旧 tag/生成物中仅为 pattern matching/building 服务的部分；保留业务 `ritual_recipes`、loot/special、模型布局和新工作台 recipe 数据。
- [x] 4.4 删除仅服务旧 pattern/editor/builder 的 Java/Python 工具、资源、命令、fixture、GameTest 与文档；重点盘点 `RitualPatternLoader`、`RitualMatcher`、`RitualBuilderPlacement`、`RitualCapture`、`ritual/editor/`、`RitualBuilder*`/`RitualWand*`、`tools/validate_ritual_pattern.py`、`tools/gen_ritual_multiblock.py` 及旧 pattern 生成器/验证器。保留模型导出、模型基线、布局测试和仍被模型流程使用的通用书本预览能力。
- [x] 4.5 清理只被退役功能使用的网络注册、creative menu 注册、lang GUI/错误键、资源监听和 recipe/JEI pattern 子类型登记；保留两根杖物品名、通用核心显示名/配方以及模型核心所有资源。

## 5. OpenSpec 与进行中变更对齐

- [x] 5.1 按本 change 的 delta 更新并验证旧 pattern/builder/editor/迁移/UI/JEI 的 capability requirements；为模型运行仍依赖的测试与合同保留模型专属要求。
- [x] 5.2 协调 `migrate-rituals-to-model-structures`：将“双轨长期保留/旧凭证兼容”相关待办标为由本 change 取代，保留已完成模型交付证据和仍有效的模型测试状态，不覆盖未完成性能/客户端证据。
- [x] 5.3 协调 `refactor-model-ritual-framework`：记录旧 compatibility fixture/legacy matcher 验收不再适用，保留模型布局、注册、槽序、动画、事务及性能要求；不把旧 fixture 当成模型运行依赖。
- [x] 5.4 协调 `add-ritual-crafting-workbench` 的旧结构/材料成本/保全描述：保留现有 30 条工作台配方、待设计配方状态、工作台 UI/模型交付及本地未提交页面改动；只修正与“不兼容旧世界、核心仅合成材料”相冲突的范围说明。
- [x] 5.5 严格校验本 change 与被协调的 active changes；历史 proposal/已完成交付证据保留为历史记录，不伪装为当前行为。

## 6. 回归验证

- [x] 6.1 经 `tools/gradle_task.ps1` 运行目标单测和 `compileJava`；不得裸跑 Gradle wrapper。
- [x] 6.2 在隔离 GameTest 目录运行模型仪式、模型迁移、玩家安全、灵力/自动化和仪式工作台回归；确认旧 pattern 集为空时模型业务完整通过。
- [x] 6.3 加入并运行装饰核心与 inert 杖测试：通用核心无 BE/tick/GUI/match；两杖保留注册/贴图、本地化正常、创造栏隐藏且 builder 无配方；仪式石/祭品台/核心配方仍可加载。
- [x] 6.4 验证有效模型核心仍可渲染原布局、颜色、动画、供位、菜单、JEI 配方、核心能力和迁移；不以装饰核心外观测试替代模型实际业务测试。
- [x] 6.5 运行模型导出器 `--check`、模型基线检查、语言审计及资源引用审计；搜索生产源码/运行资源确认没有残留旧 matcher、pattern loader、builder/editor handlers 或 `patchouli:multiblock` 生成代码依赖。
- [x] 6.6 输出旧世界不兼容的发布说明：只说明旧多方块不会再识别/迁移，建议升级前备份；不增加静默数据修复或声称旧结构可用。

## 7. 指导书修订位置清单（本 change 只记录，不修改书本内容）

- [x] 7.1 保持所有 Patchouli entry JSON、模板和 `zh_cn`/`en_us` 书本正文不改；在最终交接保留下列逐项清单，供后续单独指导书变更按模型核心→放置预览→确认展开→仪式操作/供位→工作台配方的实际流程修订。
  - `entries/rituals_basics.json`：移除“以仪式石照图案搭阵/构建器预览”页与 builder spotlight；改为模型核心来源、放置预览、右击展开、核心/供位交互、模型迁移的入门步骤。同步核对 `zh_cn` 的 `gensokyou.book.entry.rituals_basics.p1`、`.p2`、`.p3`、`.builder` 及 `en_us` 的 `.p1`、`.p2`。
  - `entries/ritual_builder.json`：旧工具说明已无效；删除条目或明确改为不再推荐/不存在的历史物品说明，清除合成/绑定/投影/自动搭建措辞。对应 `gensokyou.book.entry.ritual_builder`、`.p1`、`.p2` 和所有指向 `gensokyou:ritual_builder` 的书内链接需一起处理；保留物品 registry/lang 键不等于保留书本入口。
  - 以下 27 个仪式 JSON 各自删除所有 `patchouli:multiblock` 页面，并将旧“结构/搭建材料/石阵投影”说明改成该模型的预览、展开、供位和实际操作说明；保留已登记工作台 recipe 页及现有配方差异，不用 legacy pattern 重新生成覆盖：`ritual_bafang_guiyuan_circle.json`、`ritual_barrier_break_circle.json`、`ritual_bousen_circle.json`、`ritual_chinkon_hanshou_circle.json`、`ritual_doll_orchestration_circle.json`、`ritual_haniyasu_circle.json`、`ritual_houjouno_teihou_circle.json`、`ritual_hyakki_yagyo_circle.json`、`ritual_kagutsuchi_flame_circle.json`、`ritual_kami_no_megumi_circle.json`、`ritual_kanayamahiko_circle.json`、`ritual_kaya_no_hime_circle.json`、`ritual_kukunochi_circle.json`、`ritual_nichirin_circle.json`、`ritual_oyamatsumi_circle.json`、`ritual_reiyoku_circle.json`、`ritual_resonance_relay.json`、`ritual_seii_circle.json`、`ritual_shiken_circle.json`、`ritual_shujou_yoroku_circle.json`、`ritual_sunako_circle.json`、`ritual_tsukikage_circle.json`、`ritual_tsukumogami_no_tsuka.json`、`ritual_watatsumi_circle.json`、`ritual_wujinzang_circle.json`、`ritual_yumewatari_circle.json`、`ritual_zaohua_circle.json`。
  - 优先核查 `zh_cn` 中各 `gensokyou.book.entry.ritual.<id>.model` / `.model_usage` / `gensokyou.book.ritual.model_core.operation`：删去“旧多方块仍可使用”“下方详情页记录原结构”、模型核心生存配方状态过时描述，说明当前实际获取方式和对应模型操作。新核心配方状态以 `data/gensokyou_workbench/`、JEI 与当前工作台变更为准。
  - 《成神之路》`entries/path_step_01.json`–`path_step_04.json` 与对应 `gensokyou.book.entry.path.step_01`–`.step_04` / `.p1`：第 1 步不再制作/使用构建杖；第 2 步将通用核心写成可制作材料/装饰方块，而非多方块中枢；第 3 步删除“灵力自石阵取出”的旧机制；第 4 步删去构建器、图纸、仪式石搭建步骤，改为首个可用模型仪式的获取、放置、展开和启动。同步调整第 1、2 步 icon/turn-in advancement，以及第 4 步“结构成型”服务端判定，使其检查有效模型仪式布局；审查 12 步的顺序、前后门槛与可点击内链。
  - 书本分类 `categories/rituals.json` 与 `gensokyou.book.category.rituals.desc`：去掉“以仪式核心与仪式石搭建法阵”定义，改为模型仪式目录。全书搜索 `ritual_builder`、`石阵`、`按图案搭建`、`multiblock`、`旧式多方块仍可使用`，审查 term、material、ritual core、pedestal、packed ritual、材料和进度条目中的旧流程描述；普通配方物品/材料介绍只按实际用途修正。
  - 生成与预览工具后续需由模型布局及工作台 recipe 驱动，不能重跑旧 `gen_ritual_multiblock.py` 或基于已删除的 `data/gensokyou/rituals/` 覆盖上述条目；验证 Patchouli JSON、内链目标、recipe 页、advancement 门槛及页面排版。

## 8. 完成交付

- [x] 8.1 汇总删除/迁移文件清单、测试命令与结果、保留项验收、旧世界不兼容说明及上述书本交接清单；明确书本正文未在本 change 改动。

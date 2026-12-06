## Context

模型仪式已由 `ModelRitualDefinition`、`ModelRitualLayout` 和模型核心方块承载；现有公共核心宿主仍包含旧 `RitualPattern` 匹配、旧核心交互、旧构建/编辑杖入口及 legacy 迁移分支。部分模型业务、渲染和测试仍从旧 pattern JSON 派生台位、位置或“仪式存在”状态，因此删除 JSON 前必须把这些消费者迁到模型布局或业务定义。

用户确认本次不兼容旧世界；仪式石、台阶/楼梯/墙、祭品台、通用 `ritual_core` 及其合成材料用途保留；构建器与编辑杖保留物品 ID 和外观、变为无功能并从创造栏隐藏，构建器配方删除。通用核心只做装饰方块与合成材料。模型仪式核心、模型行为、模型迁移、模型颜色/动画/渲染继续工作。

当前工作树包含大量已有改动（尤其仪式工作台、模型仪式和指导书配方页），实施必须按当前文件状态做最小范围编辑，不得用 HEAD 版本覆盖。

## Goals / Non-Goals

**Goals:**
- 运行时不存在旧多方块仪式的加载、匹配、放置、升级、GUI 路由、编辑、材料预览或迁移恢复能力。
- 所有模型仪式及其业务、GUI、自动化、布局、渲染/动画和状态迁移不再依赖 `rituals/*.json`。
- 旧通用核心不创建运行 BE、不 tick、不匹配仪式、不打开仪式界面；保留 `ritual_core` registry ID、方块/物品呈现、tier 色彩模型和制作配方。
- 两根杖保留 registry ID、物品名称和图标，但作为普通 inert item；构建器的配方、创造栏项及两根杖功能注册全部移除。
- 删除已退役 pattern 数据和专属生成/校验/预览资源；保留仍供模型仪式使用的共用模型资源、仪式材料、模型迁移系统和其测试。
- 将未修改的 Patchouli 内容列成精确后续清单，不在本变更中编辑书本 JSON 或书内文案。

**Non-Goals:**
- 不扫描、修复、转换或清理玩家存档中的旧方块；不实现 legacy 世界、结构或凭证兼容。
- 不移除仪式石族、祭品台、通用仪式核心物品/配方，亦不重新设计新仪式的配方成本。
- 不删除模型仪式的 BE、行为、生命周期、菜单、红石、JEI 配方、迁移账本、颜色调色板或模型动画。
- 不改写本次被工作台变更修改过的书本配方页面；书本修订作为明确的后续交接。

## Decisions

1. **按注册身份拆开装饰核心与运行核心。** 保持 `gensokyou:ritual_core` 方块/物品 ID 和 `tier=0..5` 的视觉 blockstate，由无 BE、无交互的装饰方块承接；模型 anchor 继续使用带真实核心 BE 的模型方块和既有公共运行宿主。这样移除旧行为时不会拆掉模型系统继承的宿主。保留通用核心六个 tier 模型和配色资源，模型 renderer/命名动画仍由模型核心路径使用。替代方案：让通用核心继续持有 BE 但把交互禁用；不采用，因为仍会留下 tick、存盘和迁移副作用。

2. **先替换模型消费者，再移除 pattern 源。** 以布局为结构几何事实源：台位从 `ModelRitualLayout` 槽位映射读取；灯、池面、特效区域、结构范围/迁移半径和模型内容存在性从对应 layout 或 definition 取得；配方规则、行为身份与特殊业务从 `RitualRules` / `ModelRitualRegistry` 取得。搜索全部生产 Java、资源、测试和工具的 `RitualPatternLoader`、`RitualMatcher`、`RitualBuilderPlacement` 与 pattern JSON 引用，逐个分类后迁移或删除。不得为模型另造第二份几何/台位表。

3. **运行模式只留模型表示。** `RitualMatch`、matcher/assembly 分派、迁移捕获/恢复及凭证解析拒绝 legacy 表示；`MigrationStructure` 只从模型布局构建结构并解析布局身份。保留模型预览、二次确认、障碍处理、物品守恒、世界级无尽藏库存凭证与回滚事务。未知旧凭证无需恢复，不将缺失表示解释为旧结构。

4. **杖物品身份留存，功能实现退役。** `ritual_builder` 与 `ritual_wand` registry ID 改用普通无行为 item 注册，保留原本地化名称和模型/贴图，移除选择/绑定/编辑组件、菜单、payload、事件、renderer、创造栏展示和构建器配方。任何核心方块交互不再检查两根杖。旧 item stack 上遗留的旧 data components 不作兼容承诺。

5. **结构数据及工具按用途删除，不按文件名盲删。** 删除旧 `data/gensokyou/rituals/*.json` 与只服务旧阵的生成器、validator、dev editor、结构快照/回归和教程设计资料。保留模型布局 JSON、模型导出工具、工作台 recipe JSON、仪式业务 recipe/loot/special 数据和仍服务这些内容的测试/工具。若通用脚本仍提供模型业务所需功能，先拆掉旧 pattern 输入路径，不整份删除。

   配置面同步删除仅用于旧杖采集/工作区的 `WAND_MAX_DIMENSION`、`EDITOR_MAX_DIMENSION` 与旧供料同步节拍；模型迁移继续使用的线框停留设置命名为 `MIGRATION_OUTLINE_SECONDS`，保留 15 秒默认值和 1–60 秒范围，并同步配置白名单测试。

6. **指导书内容留待后续作者修改。** 本次不修改 `assets/.../patchouli_books/.../entries/*.json`、模板或语言正文，以免混入文案/页面重写；`tasks.md` 写出所有残留多方块页、通用入门/物品条目及成神之路具体键。旧书页在后续文案变更前可能仍展示静态旧图，因此此 change 的书本页面验收只记录待修，不宣称已完成玩家向清理。

7. **新 change 覆盖仍进行中的旧双轨假设。** `migrate-rituals-to-model-structures` 的双轨/旧凭证保留任务、`refactor-model-ritual-framework` 的 legacy fixture/兼容验收，以及工作台 change 的“保留旧已放结构”文字与旧仪式配方成本来源，需在实施时按用户新决定更新状态或明确注明被本 change 取代；不直接覆盖这些 active changes 中已有的用户改动。

## Risks / Trade-offs

- [模型业务仍读旧 pattern 坐标] → 删除数据前对模型、行为、渲染、FX、进度、调试命令与迁移做全仓引用盘点，逐条改为布局/业务契约来源，并跑模型 layout 枚举与实际业务测试。
- [共用宿主拆分误伤模型核心] → 固定 registry IDs 和模型核心 BE 类型/能力路径；测试装饰核心无 BE、模型核心仍可打开菜单、供能、操作供位和模型迁移。
- [旧存档加载失败或旧凭证不可用] → 这是明确的 breaking change；发布说明写明备份/新建世界建议，不加静默转换或错误兼容分支。
- [静态指导书仍展示旧多方块] → 本 change 只记录这些文件，不签书本清理完成；后续书本变更逐项替换页面并验收，不把文案残留误报为实现回归。
- [用户工作树文件存在既有未提交变更] → 实施先复查 `git status` 与目标文件 diff；仅做窄范围编辑，不 checkout、reset 或重生成覆盖既有页面。

## Migration Plan

1. 从当前工作树建立消费清单及保留清单，确认所有正式模型定义、模型布局、行为、工作台配方、注册 ID 与待修书页。
2. 将模型运行期 pattern 消费迁至 layout/definition/rules；先跑相关测试，确保源 pattern 数据即使暂时为空模型仍可运行。
3. 拆出 `ritual_core` 装饰注册与模型核心运行宿主；移除旧交互/扫描分支。退役两根杖功能、UI/网络/数据组件/创造栏入口与 builder recipe。
4. 删除 pattern 数据及仅服务旧系统的代码、资产、测试和生成工具；同步更新受影响 OpenSpec requirement 与开发文档，不改 Patchouli 条目内容。
5. 使用项目 Gradle wrapper 跑单测、模型仪式/模型迁移/工作台 GameTest、语言审计和资源校验；对 active OpenSpec changes 做严格校验并将旧兼容任务标记为被替代或不再适用。
6. 后续单独修订 Patchouli：移除所有静态 multiblock 页与旧搭建文案，换成模型核心获取、放置预览、确认展开、真实供位/交互及工作台 recipe 说明；更新《成神之路》推进条件。

无需世界数据迁移。若发布前需要回退，只回退本 change 自己的窄范围改动；旧存档兼容不作为回退机制。

## Open Questions

- 旧 `packed_ritual` stack 中缺少模型布局身份的 legacy 凭证按用户“不兼容旧世界”直接拒绝/不提供展开入口；测试应锁定明确失败语义，而非删除可能仍用于模型的共享 item/block ID。
- 通用核心继续保留 `tier` blockstate 与六种模型作为美术变体，但常规玩法不再改变其 tier；是否需要新的纯展示交互来切换颜色不在本 change 范围内，当前按无功能静态方块处理。

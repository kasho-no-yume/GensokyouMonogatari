# 模型仪式框架接入

从零新增或业务尚未实现时用 [`model-ritual-code-dev`](../.opencode/skills/model-ritual-code-dev/SKILL.md)；已有模型且业务已实现时用 [`model-ritual-integration`](../.opencode/skills/model-ritual-integration/SKILL.md)。两者按任务共用详细参考。本页用于核对共享框架边界，不是每次开发的前置全文。

## 模型布局与独立业务定义

模型仪式由 `ModelRitualDefinition`、`ModelRitualLayout` 和模型核心承载。`patternId` 是稳定业务 ID，业务规则由 `RitualRulesResolver` 读取已登记 definition。供位、槽序、范围、清空区域、预览与迁移几何均取同一模型布局。

`gensokyou:ritual_core` 是保留六档颜色的装饰方块与合成材料；真实 BE、菜单、红石和业务生命周期属于 `ModelRitualCoreBlock`。两根旧手杖保留物品身份和图标，作为隐藏的普通物品。

`RitualMatch` 只接受 model 表示和有效版本。迁移要求精确 layout ID/version/fingerprint；旧多方块及缺少模型身份的凭证停止识别。升级前备份存档，详见 [退役说明](legacy-ritual-retirement.md)。

核心、代理、真实祭品台与封装方块使用水平 `facing`；`north` 为原发布方向。放置时模型正面朝向玩家，`ModelRitualLayout.facing(...)` 缓存四向几何视图，共享原资源 ID、版本、指纹、动画与槽序。世界寻址从方块状态或 `RitualMatch.facing` 取得同一视图；主体网格和供物动画以核心中心整体转向。迁移同时旋转相对格位、方块朝向和封存藏晶，缺少朝向的历史记录按北向读取。

## 新增正式模型的最小改码面

1. 准备并校验设计源、导出器和运行布局：`data/<namespace>/model_rituals/<layout>.json`、网格、图集及核心物品外观。运行布局自持身份、anchor/blockFamily、bounds、slots/slotOrder 和命名动画，不能套用镇魂缺省。
2. 在正常内容登记中声明 anchor/body/tray/pedestal 四角色，分别使用 `ModelRitualCoreBlock`、`ModelRitualPartBlock`、`ModelRitualPartBlock`、`ModelRitualPedestalBlock`。保留 `dynamicShape`、无额外掉落和既有保护属性。
3. 在原核心、代理、真实祭品台 BE 的有效方块登记集合中声明对应角色；不复制 BE 库存，不给装饰代理增加 ticker。能力继续按原 BE 类型挂载。
4. 所有新空核心共用 `gensokyou:model_ritual_core`（`ModelRitualCoreItem`），以 `gensokyou:model_ritual_layout` 数据组件指向每阶 layout；用 `layout.coreStack()` 创建完整物品栈，不能只 `new ItemStack(layout.coreItem())`，否则丢失身份。不要覆盖共享 packed block 的 block→item 映射。旧的分仪式/阶级物品 ID 只作存档兼容，放置及升级后进入共享物品路径。
5. 在 `BuiltinModelRituals` 内容入口加入 `ModelRitualDefinition`：业务 ID、四角色 ID、稳定顺序的 `LayoutRef(resource,item,slotCount)`、诊断来源和独立 `RitualRules.Settings`。后者显式声明启停、业务祭品和允许阶级，不能从旧阵几何推导。
6. 如需非 idle 表现，在客户端 `ModelRitualAnimations` 加 definition→clip 绑定。只在此解释既有业务渲染态；共用 renderer/layout 不认识具体 kind/mask。
7. 将全部阶级的 `coreStack()` 加入独立「仪式核心」创造栏，按仪式分组、阶级升序；维护真实配方、JEI/书本和语言入口。`tools/model_ritual_items.py` 生成带组件的配方及背包模型选择器；升级原料同时校验仪式和阶级，JEI 按 layout 组件区分子类型。创造栏不得夹带世界凭证、库存或缓存。

允许改动的是上述内容登记、资源、必要业务特有绑定及其测试；不应为第三种普通模型修改 assembly、模型分派、通用 handler、供物采样或迁移算法。不要新增另一份运行白名单。

## 启动与错误

`ModelRitualRegistry` 可独立构造。`register` 只保存 ID/规则，不解析 DeferredHolder 或客户端类型；`freeze` 加载资源、校验并一次性发布不可变索引。正式 `ModelRituals` 只有一个冻结权威；`FMLCommonSetupEvent.enqueueWork` 再核对真实 block/item 注册和 anchor 的 tier 属性。

重复 definition/layout/match key、冲突角色、缺资源和布局身份不符均失败，不覆盖或取首个。错误包含身份与 `source`。冻结后写入被拒绝，失败冻结不发布部分可用索引。

当前 match key 为 `(业务 ID, level, version)`，同 key 不支持多皮肤。未知 ID/版本/指纹失败关闭，不能自动选同阶其他模型或强制加载 owner 区块。`level=0` 有效，不得用通用 T1 回退覆盖它。

## 槽位与动画契约

- authored slot ID 唯一且非负，可不连续。`slotOrder` 必须与全部 ID 双射；零槽和六槽均合法。anchor 不得兼作台位。
- 每槽有唯一真实 pedestal cell；全部盘沿/显示区代理引用同一个 ID，每个 clip 有对应 `slot_<id>` locator，无 mesh 也必须保留。
- 两个供盘的不同边沿同落一格时，可选 `cells[].offeringHits: [{slot, boxes}]` 显式划分格内点击区域（boxes 同样使用 0–64 单位）。不同槽区域不得相交，必须引用已声明槽；锚点禁止此字段。仅在交互时判断区域，不新增 ticker、BE 或同步。混合代理的 `slot=-1`，自动化仍走核心全槽接口；真实祭品台的 `slot` 保留其自有库存，点击可按区域分流，空白处回到原核心菜单。旧布局无此字段时保持原单槽命中、指纹和接口。
- `logicalSlotAt`、`logicalSlot`、`pedestalPositions` 是业务索引/ID/世界位置的转换入口。不要在 BE、自动化或迁移侧按坐标再排序。
- `ModelRitualAnimation` 统一 clip 和 `(ticks/20)%period`；主体和真实供物共用。预览固定 idle；仅保留已发布的 missing-burning→idle 回退，任意未知 clip 不静默回退。
- 旧顶层 bones/period 解码成 idle，`animations` 解码成命名 clip；原始 JSON 仍走原指纹输入，不以新对象重新序列化。
- idle 在客户端推进，原 `RitualRenderState` 只同步必要变化。动画不能参与服务端扣费或结算。
- 炎祭的柔软火焰为客户端模型表面附着层，由原 `enabled/burning` 状态驱动并带淡入淡出；沿用骨骼轨道控制炉心、火羽和纸垂。纯位置/旋转/缩放轨道不包含半透明材质或火焰发射器。表面落点只在资源重载后首次使用时缓存，不更改 layout 指纹、占位、碰撞或迁移数据。

- 祭品台选中框每 authored 槽只画一个贴合底座、立柱、托盘的完整长方体，跨格不切分。`assets/gensokyou/model_ritual_selection/<layout>.json` 从实际台体单独导出；`ModelRitualSelectionRenderer` 统一绘制并替换格内轮廓。命中/碰撞与外框分离，不混入供物动画扫掠、不改 layout 指纹；导出及验收见 [完整选中框契约](../.opencode/skills/model-ritual-integration/references/export-and-slots.md#祭品台完整选中框)。

## 可移除的兼容边界

- `ChinkonLayoutCompatibility`：已发布镇魂模型的缺省字段、缺 ID ownership 和旧 tier=0 解释；不属于新模型接入前提。
- `ChinkonPrototypeCompatibility`：早期 T1 样板的受限归属恢复、旧 tray 兼容及预检升级。歧义/缺区块/障碍不写入，不扩大搜索范围。
- 历史旧阵匹配和凭证 fixture 只保留为交付记录；当前测试断言旧表示被拒绝。模型布局、动画、槽序和事务基线继续执行。

不要在普通 `onFormed` 中展开模型或转换旧阵。放置、预览、两次确认及原 GUI 迁移继续走公共事务。

展开时检查与模型占用格重叠的玩家（包含建造者及附近玩家，不含旁观者），在事务成功提交后传送到模型最高碰撞面的安全落脚点，并保留朝向、清除惯性和坠落距离。落脚点须有完整站立净空、位于已加载区块及世界边界内且不含液体；顶部无安全空间时回滚并保留可重试的封装。预览、障碍确认和失败回滚均不传送玩家。

## 验收

所有 Gradle 命令经 `tools/gradle_task.ps1` / `.sh`，隔离 `gameTestDirectory`，不覆盖玩家存档。

全部已接入模型的阶级、layout、供位数、获取状态与交付入口见[逐阶覆盖台账](model-ritual-coverage.md)。运行 `python tools/audit_model_ritual_coverage.py --check` 核对布局、逐阶获取清单、正式配方、书页及物品外观枚举；新内容审核完成后用 `--write` 刷新台账。三项基础变更的归档、实际自动回归和实机授权范围见[收尾记录](ritual-model-changes-closeout.md)。

玩家防卡可单独运行 `runGameTestServer -PmodelRitualPlayerSafetyTestsOnly -PgameTestDirectory=build/<独立目录>`，覆盖 T1–T5 祭品台占位、障碍确认、附近玩家/旁观者、顶部净空不足、提交失败回滚及凭证重试；也包含在 `-PmodelRitualTestsOnly` 和 `-PritualRegressionAll` 中。

1. `test`：自动枚举正式布局、原 fingerprint/几何/结构快照、坏输入、登记冲突、非四槽和命名 clip。新增正式内容显式评审基线，不自动刷新旧期望。
2. `runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/<独立目录>`：真实业务、组件槽序、模拟/陈旧 handler、归属、预览、确认和迁移，以及独立测试 registry 的第三定义零/六槽世界寻址。另以 `-PmodelRitualNoLegacy` 在专用 `gensokyou_model_only` 命名空间/独立世界执行旧模板集合为空的业务与迁移验收，避免临时清空参考表或批次残留干扰其他测试。
3. `-PritualRegressionAll`：验证所有已登记模型、玩家防卡、实际业务及模型迁移持久化故障边界；包含装饰核心和无功能手杖退役断言。
4. 两套导出器 `--check`、`python tools/check_model_ritual_baseline.py --check`、`python tools/lang_audit.py`，不得借重构重绘/重导资产。
5. 隔离客户端逐阶实际执行业务、供物/空台、idle/burning、投影、顶部菜单距离、离开后失效、迁移回放；保存并打开截图。
6. 固定机器、GPU、分辨率、镜头、视距、限帧、特效、实例与供物，比较实际提交数、代理/BE 数、P95 帧时、服务端 P95/P99 MSPT，单列加载/展开/重新追踪尖峰和同步频度。没有噪声/后测证据不能签性能通过。
7. Jade/第三方管线只有实际安装并测试才签收；自身 handler 不能替代外部兼容证据。

缓存、实物、电池电量、会话和特殊库存分账守恒。每阶段保存命令、退出码、required/失败/跳过、报告和截图路径，只签已验证的阶，不以 GUI 能打开、编译通过或旧报告代签。

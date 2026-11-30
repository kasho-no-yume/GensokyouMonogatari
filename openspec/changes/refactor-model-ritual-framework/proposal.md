## Why

镇魂与迦具土已经共享模型布局、核心宿主、部件交互和渲染，但共享实现仍以镇魂命名，并在布局表、方块识别与动画选择处保留具体仪式分支；接入第三种模型仍要修改多个公共入口。本 change 在继续铺开模型迁移前整理这些边界，降低新增模型的改码面，同时保持既有玩法、资产、存档与迁移语义不变。

## What Changes

- 建立启动期注册、冻结后只读的模型仪式定义注册表，统一关联业务 pattern、模型方块角色、各阶版本化布局与全新核心物品；公共入口按注册查询，不再枚举镇魂/迦具土。
- 分离不可变布局数据、布局解析/校验、运行注册与实例装配访问；把共用的核心方块、部件、祭品台及模型渲染实现改为模型中立的命名与职责。
- 将早期镇魂 T1 样板的缺省数据解释、归属恢复与升级隔离为显式兼容适配器，保留其精确适用范围，不扩张成通用猜测回退。
- 去除布局解析对四个祭品台的写死要求；以稳定 authored slot ID 和逻辑 slotOrder 的双射保证业务、交互、自动化、供物渲染与迁移共用同一槽序。现有九个布局仍各保持四台和原顺序。
- 以模型中立的动画选择与采样入口承接现有 idle/burning，隔离迦具土燃烧状态解释；不改变同步载荷、动画资产、时间基准或业务结算。
- 建立所有已注册布局可复用的契约测试与兼容快照，保留镇魂/迦具土实际业务 GameTest；以仅测试用的第三种定义和非四槽布局证明扩展性，不发布新仪式。
- 提供详细设计、迁移顺序、测试矩阵、兼容约束和新会话交接说明。创建本提案不执行上述实现，不宣称运行回归已通过。

## Capabilities

### New Capabilities

- `model-ritual-framework`: 模型仪式的统一定义登记、布局与槽位校验、中立运行入口、受限旧格式适配、动画选择以及无玩法变化的扩展性和兼容验证契约。

### Modified Capabilities

无。现有 `ritual-migration`、`ritual-lifecycle`、`ritual-core-automation` 等玩家可见要求保持不变；本 change 新增其模型实现的内部框架约束。尚未归档的 `migrate-rituals-to-model-structures` 所拥有的 `model-ritual-structures` / `model-ritual-authoring` 要求继续适用，不在此复制、改名或替代。

## Impact

- 需求来源：`openspec/project.md` §3.4 仪式系统及 §5.2 替换零成本原则；既有生命周期、自动化、迁移契约，以及 `migrate-rituals-to-model-structures` 的模型双轨与作者交付契约。本次是实现结构整理，不改变需求总纲中的玩法。
- 运行代码主要涉及 `ritual/model/`、`block/ChinkonMonument*.java`、`client/renderer/ChinkonMonumentRenderer.java`，以及 matcher、菜单、预览、能力登记、核心/祭品台 BE、迁移模块中的模型接入点。只修改这些模块必要的接入调用，不拆整个 `RitualCoreBlockEntity`。
- 现有基线：镇魂 T1–T5、迦具土 T0–T3，共九个模型布局；两类仪式旧阵继续可用。接手时须重新发现实际已登记集合，不能把九个永远写死。
- 与进行中的 `migrate-rituals-to-model-structures` 协同：该 change 继续拥有逐阶内容交付、配方、美术和性能签收；本 change 拥有共享代码整理。当前相关工作树存在大量未提交修改，不能只以 HEAD 为迁移基线，不能覆盖或回滚他人工作。
- 不新增第三方依赖、配置键、生存配方、模型内容、网络协议或自动世界升级。不改变已注册 ID、既有资源路径、布局版本/指纹、默认 legacy 解释、缓存/退物规则、创造栏顺序和保护/确认事务。
- 明确排除：全系统宿主拆分、`SpiritPowerAccess` 全面分接口、补灵集中调度、扣费来源统一、全系统 FX payload 重写、模型自动旋转、多皮肤选择、全部仪式模型化。详见 `design.md` 与 `handoff.md`。

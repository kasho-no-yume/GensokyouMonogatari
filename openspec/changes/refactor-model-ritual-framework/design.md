> 2026-12-06 范围更新：`retire-legacy-multiblock-rituals` 已接管旧多方块/旧凭证退役。旧阵长期双轨、旧凭证兼容及旧 matcher fixture 验收不再作为当前要求；模型布局、注册、槽序、动画、迁移事务、库存、性能与尚未完成的客户端证据继续有效。下文已完成交付记录保留为历史证据。

## Context

### 当前实现与本次判断依据

本 change 基于 2026-11-30 的实际工作树，而非仅基于 Git HEAD。创建提案时，镇魂/迦具土共享代码、资源和前序 change 中已有多处未提交变动；后续会话必须先重新核对状态。

当前是正确但尚未整理完成的三层结构：

1. `RitualCoreBlockEntity` 是共同宿主，`RitualBehavior` / `RitualBehaviors` 按 pattern 提供业务策略；模型版没有另一套业务逻辑。
2. `RitualMatcher` 在模型核心入口转交 `ChinkonMonumentAssembly.match()`，仍生成相同业务身份的 `RitualMatch`，以 representation / layoutVersion 区分表示。
3. `ModelRitualLayout`、`ChinkonMonument*`、`ModelRitualItemHandler` 和 `ChinkonMonumentRenderer` 已跨仪式复用。`ModBlocks.KAGUTSUCHI_HEARTH` 也使用 `ChinkonMonumentBlock`。

需要整理的实际耦合：

| 位置 | 已观察到的问题 | 本次处理 |
|---|---|---|
| `ritual/model/ModelRitualLayout.java` | 解析、注册、查找、几何和持久化混合；静态 CHINKON / KAGUTSUCHI 表；`at()` 枚举核心 | 分开职责，以统一注册提供查找 |
| 同上 | 槽数写死为四；缺省图集、方块族、bounds 隐含镇魂 | 通用槽位校验；老缺省集中在版本化兼容解码 |
| `block/ChinkonMonumentAssembly.java` | 共用寻址混有方块白名单及 T1 样板恢复/升级 | 中立 assembly + 独立兼容适配器 |
| `client/renderer/ChinkonMonumentRenderer.java` | 通用绘制代码使用镇魂名；直接解释迦具土 kind/mask | 中立渲染/动画入口 + 具体内容的状态绑定 |
| `ModelRitualLayout.forMatch()` | 按 pattern/level/version 扫描并取首个，match 不含 layout ID | 建唯一索引；拒绝歧义，不增加第二套身份规则 |
| matcher、menu、preview、BE、capability、migration | 多处调用具体命名实现 | 只替换模型接入点，不重构这些模块的其他职责 |

已有验证资产包括 `ModelRitualGameTests`、`KagutsuchiModelGameTests`、`MigrationGameTests` 等；不能称为“没有测试”。但仍需补自动遍历注册定义的共用契约与坏输入用例，不能把过去的 75 测记录视为本次修改的测试结果。

### 与进行中的内容迁移 change 的关系

`migrate-rituals-to-model-structures` 负责模型双轨的内容交付、各阶签收、美术、配方、作者契约和性能工作；本 change 负责已经形成的共享运行层整理。两者可以在前者未归档时衔接，但不允许互相覆盖状态或重复拥有同名新增 capability。

本次仅新增 `model-ritual-framework` capability。前序 change 的 `model-ritual-structures` / `model-ritual-authoring` 与 `ritual-migration` delta 仍是约束。前序 change 若先归档，接手者改为引用主规格中的对应内容；不能因路径变化当作契约消失。

## Goals / Non-Goals

**实施中确认的优先边界（2026-11-30）：**旧多方块系统是参考/临时兼容对象，而不是新框架的基础层。本文中的“保留旧阵”仅约束本次不破坏尚存实例，不要求永久共存。模型代码不得从旧结构定义取得身份、台数、启停声明或迁移布局；删去旧内容后，新模型仍须工作。

**Goals:**

- 第三种普通模型接入时，只增加内容登记、资源、入口与业务特有绑定，不修改共用寻址、匹配、交互、迁移、供物采样或绘制算法。
- 模型有单一权威定义；几何、供盘、能力、投影和迁移不再分别维护名单或槽序。
- 现有镇魂五阶和迦具土四阶的资源、ID、版本、指纹、玩法、旧档、旧凭证及样板兼容保持一致。
- 以测试证明零槽/非四槽布局、非连续 authored slot ID、登记冲突、缺失布局和第三种定义的行为；不以增加空壳类作为完成标准。
- 形成以后会话能直接实施、能分阶段回退、能核对证据的任务与验收材料。

**Non-Goals:**

- 不拆整个 `RitualCoreBlockEntity`，不全面重做 `SpiritPowerAccess` 或各仪式业务状态。
- 不让 `refillsCacheFromSocket()` 开始驱动调度，不改变补灵门控、直接抽取、路由、扣费顺序或吞吐。
- 不改变 `RitualRenderState` 的 kind / 字段 / NBT 载荷，不重写全系统 FX，也不顺便解决 64 通道上限。
- 不新增正式模型仪式、阶级、配方、配置、皮肤系统、动画美术或自动旋转；不改九个现有布局的槽数和槽序。
- 不批量迁移世界、不退役旧阵、不重新发布布局版本，不改前序 change 尚未验收的事项状态。
- 不重写两套源资产导出器，不修改模型外观、稀疏占位或碰撞预算；只检查导出一致性。

## Decisions

### D1. 在已有框架上组合，而不是再加巨型基类

保留 `RitualBehavior` 作为业务策略、现有 BE 作为宿主。模型框架只负责表示、归属、几何和表现接入；不得出现 `ModelChinkonBehavior`、第二份核心库存或模型专属业务结算。

以下为建议的职责边界，具体包内类名可按现有约定调整，但不得合并回具体仪式工具类：

| 建议组件 | 职责 | 不负责 |
|---|---|---|
| `ModelRitualDefinition` | definition ID、pattern ID、方块角色族、布局资源引用、全新核心物品引用 | 可变实例状态、客户端类 |
| `ModelRitualRegistry` | 启动期登记/冻结、唯一索引、按 anchor state / layout identity / match 查找 | 读世界扫结构、创建库存 |
| `ModelRitualLayouts` 或 codec/loader | 读取原始资源、兼容解码、语法与语义校验 | 隐式登记某个具体仪式 |
| `ModelRitualLayout` | 不可变布局、槽映射、包络、形状/动画数据与原格式身份 | 内建仪式列表、全局状态 |
| `ModelRitualAssembly` | 部件归属、真实宿主、形状、匹配、绑定与 reach | 普通交互时展开模型 |
| `ModelRitualCoreBlock` / `PartBlock` / `PedestalBlock` | 共用方块行为，继承既有核心/祭品台能力 | 仪式专属消耗/产物 |
| `ModelRitualRenderer` 与动画采样入口 | 绘制已选择的 clip、采样骨骼与供物位姿 | 服务端推进、直接枚举业务 kind |
| `ChinkonPrototypeCompatibility` 等适配器 | 精确支持已存在的镇魂旧格式 | 为未知布局猜主人/猜阶级 |

不要求为了凑齐表格而建立大量薄封装；可合并高内聚的小组件。验收看依赖方向、扩展改码面及测试，不以类数量计分。

**备选未选：**复制每种模型的 BE/渲染器会继续分叉；把所有差异塞进通用父类会重新形成条件链。

### D2. 统一启动期定义登记，冻结后只读

新增一个明确的内建内容登记点，集中声明镇魂与迦具土的 definition / pattern / block family / layout refs / item refs。未来新增内容只扩此处或同类内容模块，不修改框架算法。

注册表至少建立以下只读索引：

- layout ID → 精确布局；
- `(patternId, level, layoutVersion)` → 唯一布局；
- anchor block → definition，再根据真实 tier 属性选择布局；
- 各部件方块 → 角色（anchor / body / tray / true pedestal）及所属定义；
- definition → 稳定顺序的布局列表，供登记校验、模型烘焙与测试枚举。

`level=0` 是迦具土合法层级，不得用 truthy / `Math.max(1, tier)` 等通用回退抹掉。镇魂旧 tier=0 → T1 的规则只能在兼容适配器中生效。

重复 definition/layout ID、冲突的 anchor/角色绑定、同一 match key 对应多个布局，均在启动/冻结时给出包含 ID、来源和冲突项的错误。禁止最后写入覆盖或 `findFirst()` 消歧。冻结后不接受增删；不引入运行期数据包热替换。

考虑 NeoForge 延迟注册顺序：定义可以保存 `Supplier` / `DeferredHolder` 或等价惰性引用，登记阶段不得过早 `.get()` 引发静态初始化环；按项目正确生命周期解析、校验并发布索引。BE 允许的方块集合、能力挂载仍遵守注册 API 时机，不通过运行期反射修改注册表。新增内容的声明性方块/BE/物品登记属于允许改码面。

common 定义和 registry 不能引用 `net.minecraft.client`。客户端动画绑定/渲染登记位于 client 侧，并单独验证 dedicated server 可加载。

**备选未选：**继续添加每仪式 map 与白名单无法解决第三种接入问题；全量可热重载的插件系统超出当前需求。

### D3. 解码与指纹分开：不为整理代码改动已发布数据

现有布局 JSON 字节、字段缺省、版本和指纹一律冻结。当前指纹以原始 JSON 的既有规范化路径生成，不能换成“新 record 再序列化”的输出，也不能为了字段齐全重写旧 JSON。

针对旧镇魂布局缺省 atlas / anchor / blockFamily / bounds 的解释，集中到兼容解码 profile；仅精确匹配已知资源身份/旧格式，保留原 bounds 数值和 fingerprint 输入。新定义要求明确提供必要内容或明确选择受支持的格式，不隐式套用镇魂缺省。

新解析器对有限数值、正循环周期、坐标/box 范围、重复 cells、无效角色、槽映射和动画引用进行校验。若发现现有资源不满足计划中的新规则，先分类为有效旧格式或真实缺陷；不得靠重写资源、提高 layoutVersion、删除凭证或放宽成全局猜测回退绕过。

**备选未选：**改格式并自动升级虽然看似整洁，但会把纯框架整理变为世界兼容项目。

### D4. 先明确身份唯一性，不引入多皮肤

当前 `RitualMatch` 只包含 pattern / level / representation / layoutVersion，不包含 layout ID。本 change 不扩这个 record，也不修改网络或凭证格式；因此对每个 model match key 强制唯一。

有 layout ID 的 ownership tag / migration structure 必须精确解析 ID、level、version，并保留完整结构指纹验证。无 ID 的旧 ownership 只按已存在规则解释为镇魂。未知 ID、版本不符或缺失资源均失败关闭：不回退到“同阶任意布局”，不换成旧阵，不自动换模型。

多皮肤或同一 match key 的多个正式布局属于后续独立设计，需要完整身份迁移，不在本次顺带支持。

### D5. 槽位以 authored ID 为身份，以 slotOrder 为业务顺序

从布局解析中移除 `slots.size() == 4` 的限制。允许结构表示具有零槽或任意已验证槽数；业务究竟允许多少槽，必须与该仪式/阶级的原契约一致，不能因为框架支持八槽就给镇魂加四台。

统一约束：

1. `slots[].id` 唯一、非负，不要求从零连续。
2. `slotOrder` 与全部槽 ID 严格双射：数量相同、无重复、无遗漏、无未知 ID。
3. 槽位真实 pedestal cell 唯一且存在；各 tray / hit proxy 的 slot ID 指向已声明真实槽。
4. 逻辑下标、authored ID、真实 BE 世界坐标、渲染 locator 的转换由同一个布局 API 提供；不再在 BE、renderer、handler 或 migration 内重新按坐标排序。
5. 零槽布局的空列表与 handler 行为有明确测试；超过四槽和非连续 ID 用仅测试 fixture 验证，不依赖四个固定测试物品。
6. 业务台数在内容定义的 layout ref 中显式声明并在冻结时与模型布局校验，不读取旧 pattern 的 palette/levels 推导。旧阵台数/规范序仅在兼容回归测试中对照，不是模型启动前提。

所有现有九个布局保留原 authored ID 和 slotOrder；特别保留镇魂既有交接顺序和迦具土 N/W/E/S 次序。

**备选未选：**根据 `cells` 遍历或世界坐标猜槽序会在换模型、旋转或新增代理时悄悄换库存含义。

### D6. 中立 assembly 与受限旧格式适配

共用逻辑通过注册表获取角色与布局，返回包含精确布局及 anchor/offset 的 link。普通部位与盘区共享同一真实核心；真实盘区只暴露本台，普通主体仍转发核心的原 handler。特殊行为没有的 capability 不能因换模型而新增。

旧镇魂 T1 无版本样板的归属搜索和新增空格预检迁入独立适配器，保留原来的唯一性、区块已加载、原 BE/库存保留与障碍保护条件。未知/歧义实例不修复、不跨实例认领。兼容适配器可保留具体方块判断，但通用 assembly、matcher 和 renderer 不得再认识具体仪式。

框架所有查询均不强制加载区块；失配、迁移中、原 BE 已移除、owner 变化后，已缓存 handler 不再写入旧库存。不得为每个代理增加 tick 或每次 capability 调用全结构匹配。

现有 `ChinkonMonument*` Java 类可暂留薄兼容包装以缩小一次修改面，但不能继续容纳新通用逻辑。注册 ID、BlockEntity type ID 与资产路径不随类重命名改变；内部 `ChinkonGeometry` 若只为原型兼容使用则不机械改名。

### D7. 模型展开仍由既有事务执行，不重用 onFormed

新制核心仍放置 shared `PackedRitualBlockEntity` 的空包预览；确认、冲突保护、服务端复验、账本写入、部署与失败恢复仍走既有 `RitualMigration` 事务。

`onFormed` 是匹配后生命周期通知，可能发生于重载和重成型，不能作为自动把旧阵换成模型的世界修改入口。只把现有模型读取/target/ownership API 换成中立调用，不重排事务步骤或接受/删除旧凭证。

普通移除模型部件的保护、GUI 迁移唯一正常收回路径、普通缓存随包、物理物品原地返还、会话按原规则取消等均不变。

### D8. 动画选择策略化，但保持 wire 与资产格式

把现有动画内部表示为命名 clip（至少 idle / burning）与同一套采样 API。旧顶层 bones/period 解码为 idle，旧 animations.burning 解码为 burning；缺失 burning 时保留目前回退到 idle 的语义。该适配不参与原指纹重算。

客户端内容绑定将现有 `RitualRenderState` 映射到 clip；迦具土对 kind/mask/enabled 的解释放在其绑定处，而非共用 renderer、layout 或供物 renderer 中。默认绑定只选 idle。客户端与 common 定义的关联使用稳定 ID，不让 common 持有 client 类型。

模型网格与真实供物的 locator 必须使用同一 clip、时间和采样顺序；无 mesh 的 slot locator 也参与。保留现有 ticks/20、循环边界、线性插值、变换顺序、光照/RenderType、烘焙资源定位与包络。预览仍按原有空闲展示规则，不读取未存在的运行实体或虚构运行状态。

不新增逐帧同步、动画完成回调扣费或服务端演出状态机；本次不解决全局 FX kind 复用，仅解除模型层对具体 kind 的认识。

### D9. 以“第三种定义无需改算法”验证抽象，而非发布第三个仪式

测试构造一个不是镇魂/迦具土的 definition、独立方块角色/物品引用、非四槽布局和可选择 clip。它只存在于单测或隔离 GameTest 的测试设施中，不能出现在正式创造栏、合成、书本或普通世界。

测试必须实际经过同一 registry / layout / match 寻址、槽映射和动画选择代码，不能绕过生产入口手工构造预期结果。生产不新增内容，`RitualBehaviors` 不为此登记空壳。

### D10. 兼容与证据先于批量替换

按 `compatibility.md` 冻结当前工作树的内容摘要和旧格式 fixture；按 `verification.md` 分层验收。对现有布局、资源和迁移结构做前后对比，对行为 GameTest 做真实重跑，对客户端动画与供物做实际截图检查。

不把“存在 spec”“编译成功”“旧报告通过”当作本次通过。已知基线失败单独记录，不能通过删测试或改变断言迎合新实现。若工具/机器不能完成某层验证，保留未完成项与原因，不能签收。

### D11. 模型独立运行，旧结构是可移除适配器

- `patternId` 保留为原业务身份以保持行为/配方/存档 ID，不等于要求对应旧结构 JSON 存在。
- `RitualRules` 只承载业务身份、启停、祭品要求和允许阶级，不包含旧 palette、cells、增量展开或匹配算法。模型内容自持这些规则；旧 `RitualPattern` 仅实现同一业务契约，不能反向成为模型的权威数据。
- 公共核心、GUI 信息和祭品结算按表示解析规则。模型匹配从版本化 layout 取得世界角色/槽位；模型打包和展开直接捕获/解析 layout structure，不先强求一个旧 `RitualPattern`。
- 当前旧 matcher/凭证解析和旧 T1 样板适配继续局限在各自分支。以后删除旧分支不应要求重做模型注册、装配、动画、库存或事务。
- 新增旧模板集合为空的验收：两类现有模型逐阶真实业务、菜单启停以及模型迁移回放仍通过。旧阵对照继续作为测试参考，而不是生产启动校验。

## Risks / Trade-offs

- [初始化环或 dedicated server 加载 client 类] → 延迟注册引用与冻结分阶段；common/client 分离；真实 server bootstrap 验证。
- [校验变严导致旧布局无法读] → 先冻结所有现有布局与旧 fixture，受限兼容解码，不改原资源/指纹。
- [rename 导致 registry ID、NBT 或资产路径变化] → 将 Java 符号与持久化身份区分；逐项快照比较；必要时薄包装过渡。
- [槽映射看似正常但物品串台] → 各台放不同带组件物品，经真实盘区、主体 handler、重载与迁移逐槽对账。
- [模型动画切换后供物不跟随] → 共用同一动画选择/采样上下文，测试无网格 locator 并检查运行截图。
- [注册表成为新的全知对象] → 只存不可变定义和索引，不接管 tick、库存、业务会话和事务。
- [以重构名义优化占位或做经济统一] → 这些会改变指纹/玩法，必须独立提案；本次发现问题只记录，不静默修。
- [与进行中的内容迁移交叉修改] → 开始/每阶段后检查实际工作树与内容登记；保留其他作者变更；新出现布局自动进入枚举验证。
- [静态查找更快但启动更复杂] → 接受小量显式 bootstrap 换取运行期直接索引；不引入热替换或开放插件生命周期。

## Migration Plan

1. **P0 基线**：读当前 diff、相关契约与前序交付；建立资产/身份摘要、旧格式 fixture、调用点清单与待补覆盖矩阵；重跑现有相关回归并记录环境。
2. **P1 先补保护**：增加纯解析/登记/槽映射及兼容测试骨架，保留实际业务测试；生产路径不变。
3. **P2 定义与索引**：实现 loader/definition/registry；现有 API 可短期委托它，以九个布局完全等价为检查点。
4. **P3 中立运行接入**：隔离 T1 兼容，迁移通用 blocks/assembly 和 matcher/menu/capability/preview/migration 等调用；分批编译与回归。
5. **P4 动画与供物**：迁移中立 clip 选择/采样，保持旧 wire、资源和包络；验证九个布局和真实业务动画。
6. **P5 扩展证明与收尾**：完成仅测试的第三种定义、零槽/多槽、登记冲突与坏输入；移除死的专用 map/转发层，或注明仍需保留的兼容包装理由。
7. **P6 验收**：全套单测、模型/迁移 GameTest、dedicated server、两个客户端试点、资源逐字节检查和同环境性能回归；完善新框架接入文档、交付证据和任务状态。

回退按阶段撤销本 change 自己产生的代码修改；不使用 reset/checkout 清理其他作者改动。由于持久化格式与世界不应升级，回退不得要求批量回写存档。若某阶段必须改存档/指纹才能继续，停止并重新界定 scope，不能宣称仍是纯整理。

## Open Questions

- **不是阻塞性的产品选择：**建议类名、文件拆分、测试辅助器命名由实现者按实际代码约定确定；不得偏离职责边界。
- **接手时需重新发现：**是否已有第三种正式模型、前序 change 是否归档、额外客户端路径是否新增。将新增内容纳入基线，不回退当前工作树到本提案日期。
- **需要停下确认的变化：**支持同 match key 多皮肤、改布局版本/指纹、缩减占位、调整槽数/次序、改变供能或扩大旧原型修复范围。以上均不在本 change 授权内。
- **测试条件不足：**Jade/外部管线若不可用，沿用前序 change 的未验收标记；本次 API/本地 handler 验证不能被描述为所有外部模组兼容。

# tool-sacrifice-ritual Specification

## Purpose
TBD - created by archiving change add-tool-sacrifice-rituals. Update Purpose after archive.
## Requirements
### Requirement: 四个献祭仪式的行为注册
四个 pattern `gensokyou:oyamatsumi_circle` / `kukunochi_circle` / `haniyasu_circle` / `kaya_no_hime_circle` SHALL 各绑定一个 `RitualBehavior` 实现；四者 SHALL 共享同一抽象基类（域差异经抽象方法下放）。行为族 SHALL 可通过覆写声明受灵速率与缓存容量，并 SHALL 采用启停型（依赖 pattern 的 `toggleable`）。

#### Scenario: 注册后可被识别
- **WHEN** 服务器加载并匹配到上述任一 pattern 的成型结构
- **THEN** `RitualBehaviors.get(patternId)` 返回对应行为实例，仪式具备持续运行能力

#### Scenario: 启停按钮可见
- **WHEN** 四仪式 pattern 的 `toggleable` 为 true
- **THEN** 核心 UI 出现启停按钮，启动后行为 `serverTick` 被调用

### Requirement: 持续运行与结算节奏
行为 SHALL 在启动（enabled）后**持续**监控祭品台：满足「存在合规工具 + 灵力足够 + 冷却已过」三项时执行一次结算，否则 SHALL 保持待机（不自动停机、不报错）。每次结算后 SHALL 强制等待一个固定冷却期方可再次结算。结算 MUST NOT 依赖玩家逐次点击。

#### Scenario: 启动后自动连续结算
- **WHEN** 仪式已启动、台上有合规工具、灵力充足且冷却已过
- **THEN** 行为自动执行一次结算；冷却结束后若条件仍满足则再次自动结算

#### Scenario: 缺工具待机
- **WHEN** 已启动但台上没有任何合规工具
- **THEN** 行为不做任何消耗与产出，保持 enabled，等待工具被放入

#### Scenario: 冷却限制频率
- **WHEN** 一次结算刚完成
- **THEN** 在冷却期（默认 1200 tick = 60 秒）内不发生第二次结算

### Requirement: 工具识别与消耗
行为 SHALL 按物品标签（镐/斧/铲/锄四类之一）判定合规工具，SHALL 经 `TieredItem#getTier()` 归一工具材质（wood/stone/gold/iron/diamond/netherite）；无法判定材质者 SHALL 归入最低档。行为 MUST NOT 因附魔而改变任何产出或消耗语义。每个结算 SHALL 从全部持有合规工具的祭品台中**随机选取一个**并消耗恰好 1 件。

#### Scenario: 按材质选表
- **WHEN** 祭品台上是一把钻石镐
- **THEN** 本次结算使用 diamond 材质的权重表

#### Scenario: 附魔等同不附魔
- **WHEN** 台上是一把带任意附魔的钻石镐
- **THEN** 其产出表与消耗与不带附魔的钻石镐完全一致

#### Scenario: 随机消耗一把
- **WHEN** 台上同时存在多把合规工具
- **THEN** 本次结算仅随机消耗其中一把（恰好 1 件），其余原地留守供后续结算

### Requirement: 总权重表模型
除大山祇神之座采用的独立保底产出通道外，权重 SHALL 为**相对总权重**而非写死概率。某材质的实际抽取池 SHALL 由「commons 桶 + 该材质 special + 条件池」构成：commons 桶权重 = `max(0, commonsTotal − Σspecial)`（`commonsTotal` 默认 100），桶内按 commons 相对权重分配；条件池（nether / end / gensokyou）为额外加权。每次抽取 MUST 按各条目权重归一化选取 1 件。有材质 Σspecial 达到 `commonsTotal` 时其 commons 桶 SHALL 为空（对应「不出基础块」）。

#### Scenario: 基础块占比
- **WHEN** 木镐 special 为 `coal` 权重 0.5、commonsTotal 为 100
- **THEN** coal 的实际概率约为 0.5%（0.5 / 100），其余分配给 commons 桶

#### Scenario: 桶被清空
- **WHEN** 某材质 special 权重之和达到 100（如下界合金镐）
- **THEN** 该材质不产出任何 commons 桶物品

#### Scenario: 条件池额外加权
- **WHEN** 地狱条件满足
- **THEN** nether 列表条目加入抽取池，与既有条目一起按总权重抽取

#### Scenario: 幻想乡池额外加权
- **WHEN** 摆放了对应信物且其他条件满足
- **THEN** gensokyou 列表条目与既有条目一起按总权重抽取

### Requirement: 数据驱动的权重表加载
权重表 SHALL 存放于 `data/gensokyou/ritual_loot/*.json`（一仪式一文件）并经服务端数据重载监听器加载。加载器 SHALL 校验物品 id 存在性与权重非负性，非法文件 MUST 被拒载并报因、MUST NOT 影响其他文件。文件内容 SHALL 支持顶层 `commons` 与按工具材质的 `special` / `nether` / `end` 列表，并 SHALL 支持顶层 `gensokyou_low` / `gensokyou_high` 幻想乡信物带列表（不按工具材质），并 SHALL 支持每材质可选覆盖 commons。可选 `output_channels` SHALL 定义多个互相独立的权重池，每池可有自己的基础 commons、工具材质表及条件池；声明该字段时允许省略传统顶层 commons 池。

#### Scenario: 热重载生效
- **WHEN** 修改某 ritual_loot JSON 后执行重载
- **THEN** 该仪式后续结算使用新的权重表，无需重启

#### Scenario: 非法文件拒载
- **WHEN** 某权重表引用了不存在的物品 id
- **THEN** 该文件被拒载并记录原因，其余仪式的权重表照常可用

#### Scenario: gensokyou 信物带可声明
- **WHEN** 某 ritual_loot 文件在顶层声明 `gensokyou_low` / `gensokyou_high` 列表
- **THEN** 加载成功，条目在对应信物条件满足时参与抽取

#### Scenario: 多个独立产出通道
- **WHEN** 大山祇掉落文件声明 `output_channels` 并为石料、矿物分别定义池
- **THEN** 加载器分别解析各池的材质及条件条目，行为可在每个通道中独立按配额抽取

### Requirement: 逐件独立加权掷骰与产出聚合

久久能智、埴山姬、草野姬每次结算 SHALL 先掷 `BASE_COUNT × 4^level` 次（默认 20×4^L）完成常规抽取，**每次独立**从抽取池选取 1 件。随后 SHALL 按“信物池逐池最低产量”补足已解锁的有效信物池。最终投递总件数 SHALL 为常规抽取件数加实际补足件数。产出 SHALL 按物品种类聚合后拆为不超过最大堆叠数的若干叠，以控制生成实体数量。大山祇的常规产量与结算 SHALL 见“大山祇独立保底产出通道”。

#### Scenario: 产出总数与阶级

- **WHEN** 久久能智、埴山姬或草野姬分别在 0、1、2 阶完成一次结算
- **THEN** 常规抽取件数分别为 20、80、320，最终件数为该常规件数加本次信物池实际补足件数

#### Scenario: 同类聚合

- **WHEN** 一次结算的常规抽取和补足合计产生 20 件同种物品
- **THEN** 按最大堆叠数聚合为尽量少的物品叠，而非 20 个独立实体

### Requirement: 大山祇独立保底产出通道

大山祇神之座 SHALL 将每次结算的常规抽取分为互不稀释的“石料”与“矿物”两个产出通道。石料 0 阶基数 SHALL 为 30，服务端配置 `oyamatsumiStoneCountMult` SHALL 为每阶倍率，默认 ×4；矿物 0 阶基数 SHALL 为 10，服务端配置 `oyamatsumiMineralCountMult` SHALL 为每阶倍率，默认 ×2。每个通道在本次结算 MUST 独立抽取其应产数量，通道内按相对权重逐件加权；一个通道的材质特殊项、下界／末地池或幻想乡信物池 MUST NOT 减少另一通道的常规抽取件数。

石料通道 SHALL 按矿层类建材池抽取；矿物通道 SHALL 按工具材质选择矿物池。各条件池条目 SHALL 在所属通道内参与常规加权抽取。两个通道的常规抽取完成后，行为 SHALL 跨通道合并同类信物池的有效条目，并按合并后的当前产物执行“信物池逐池最低产量”。每个信物池 SHALL 仅取得一份对应阶级的下限，补足件数 SHALL 追加在两个常规通道配额之外。各通道与补足输出 SHALL 在最终投递前合并同物品数量，并沿用既有堆叠拆分与空投规则。

| 结构阶 | 常规石料抽取 | 常规矿物抽取 | 常规合计 |
|---|---:|---:|---:|
| 0 | 30 | 10 | 40 |
| 1 | 120 | 20 | 140 |
| 2 | 480 | 40 | 520 |

#### Scenario: 0 阶两类保底不互相稀释

- **WHEN** 0 阶大山祇使用任意有效镐结算
- **THEN** 常规部分恰好抽取 30 件石料与 10 件矿物，随后追加本次信物池实际补足产物

#### Scenario: 按不同倍率随阶增长

- **WHEN** 大山祇升至 1 阶或 2 阶
- **THEN** 常规部分在 1 阶分别抽取 120 石料 + 20 矿物，在 2 阶分别抽取 480 石料 + 40 矿物，最终总量再加本次信物池实际补足件数

#### Scenario: 材质提升矿物品质但不改变配额

- **WHEN** 同阶大山祇分别献祭木镐、铁镐或下界合金镐
- **THEN** 矿物通道的常规抽取件数相同，矿物池与条件补抽池的可用产物按对应工具材质表确定

#### Scenario: 条件解锁不稀释矿物保底

- **WHEN** 祭品台上满足下界、末地或幻想乡信物解锁条件
- **THEN** 对应条目在各自所属通道参与常规加权抽取，两个通道的常规件数照常结算，信物池不足的部分在其后追加

#### Scenario: 同一信物池跨通道只计算一份下限

- **WHEN** 一阶下界池同时在石料与矿物通道拥有有效条目，合并常规产物已有 1 件下界池物品
- **THEN** 整次仪式从合并后的下界池补抽恰好 1 件，使该信物池合计达到 2 件

#### Scenario: 输出文档显示分池概率

- **WHEN** 玩家在 JEI 或指导书查阅大山祇某一镐材质
- **THEN** JEI 分别显示石料池、矿物池的原有池内权重概率；指导书保留按池列出的产物，以及阶级页的常规石料、矿物配额与常规合计

### Requirement: 产物空投落点
产出 SHALL 以物品实体形式空投在**核心上方第 1 格、水平半径 3（`RITUAL_OUTPUT_DROP_RADIUS`）的圆盘区域**内：水平落点在该圆盘内均匀随机，高度固定为核心 Y + 1（与被动配方产物同口径）。当随机落点所在列在核心上 1 格处被实心方块占用时，SHALL 在圆盘内重掷（至多 8 次）；仍失败时 SHALL 回退核心正上方。落点 MUST 始终位于该"核心上 1 格、半径 3"区域内，MUST NOT 依赖结构上方空间的遮挡高度抬升。产物 MUST NOT 设置拾取前无敌或防护（可被环境销毁）。

#### Scenario: 固定核心上一格
- **WHEN** 一次结算产出
- **THEN** 产物在核心上 1 格高度、半径 3 圆盘内生成，不因上方空间高度而抬升

#### Scenario: 落点被结构方块占用
- **WHEN** 随机落点列在核心上 1 格处是实心结构方块
- **THEN** 重掷到圆盘内未被占用的落点；若圆盘内全部被占则回退核心正上方

#### Scenario: 可被环境销毁
- **WHEN** 产物落地后进入岩浆/爆炸等
- **THEN** 产物照常被销毁，无拾取前无敌或防护

### Requirement: 条件头颅不消耗
当全部祭品台上存在的凋灵骷髅头数量达到门槛（默认 3）时 SHALL 解锁地狱池；当存在龙首数量达到门槛（默认 1）时 SHALL 解锁末地池。这些头颅 MUST NOT 被结算消耗。

#### Scenario: 三头解锁地狱
- **WHEN** 台上存在 ≥3 个凋灵骷髅头
- **THEN** 本次及后续结算的抽取池包含该仪式的地狱池条目，且这些骷髅头不被消耗

#### Scenario: 龙首解锁末地
- **WHEN** 台上存在 ≥1 个龙首
- **THEN** 抽取池包含该仪式的末地池条目，且龙首不被消耗

#### Scenario: 低阶台位限制
- **WHEN** 0 阶仪式台上已摆 3 个凋灵骷髅头与 1 把工具（共占满 4 台）
- **THEN** 无法再摆龙首；龙首需升阶获得更多祭品台后方可摆入

### Requirement: 灵力扣费与待机
每次结算 SHALL 消耗 `BASE_SP_COST × 4^level`（默认 4000×4^L）灵力，来源 SHALL 走仪式既有三段式（槽内灵力核心 → 核心缓存 → 周围储灵兜底）且 MUST 为全有全无。灵力不足时行为 SHALL 保持待机（MUST NOT 消耗工具、MUST NOT 自动停机）。启动动作本身 SHALL NOT 扣费。

#### Scenario: 灵力不足不消耗工具
- **WHEN** 三项条件中仅灵力不足
- **THEN** 工具不被消耗、无产出，行为保持 enabled 等待灵力恢复

#### Scenario: 扣费随阶级放大
- **WHEN** 2 阶仪式完成一次结算
- **THEN** 扣除 64000 灵力（4000×4^2）

### Requirement: 受灵端点与缓存容量
行为 SHALL 声明大于 0 的受灵速率（可被万象共鸣路由选为受灵汇），SHALL NOT 声明供灵速率，并 SHALL 使核心缓存容量按 patternId 与阶级分派（`基值 × 4^level`）。内部扣费 MUST 走普通通道，不得经路由账本接口。

#### Scenario: 可被路由选为受灵汇
- **WHEN** 万象共鸣在范围内寻找接收端
- **THEN** 该仪式因受灵速率 > 0 而进入候选

#### Scenario: 容量随阶
- **WHEN** 仪式升到 2 阶
- **THEN** 核心缓存容量为基值 ×16

### Requirement: 产出光柱特效
行为 SHALL **仅在结算产出那一刻**触发一次巨大光柱特效，运行/充能期间 MUST NOT 触发。光柱 SHALL 经客户端渲染（BER）实现，服务端 MUST NOT 逐 tick 广播粒子包。光柱 SHALL 在短暂持续后消失，产物伴随其出现并落下。

#### Scenario: 仅产出瞬间触发
- **WHEN** 仪式处于已启动但等待条件（缺工具/缺灵力/冷却中）
- **THEN** 不播放光柱

#### Scenario: 产出播放光柱
- **WHEN** 一次结算成功产出
- **THEN** 核心处升起巨大光柱并随后消失，产物从上方落下

### Requirement: GUI 状态行

核心 UI SHALL 显示该仪式当前状态（如待机／缺工具／缺灵力／冷却中／结算中），SHALL 显示冷却时间（配置的冷却时长；冷却进行中 SHALL 显示剩余秒数），MUST NOT 溢出信息区宽度（短标签，明细入 tooltip）。下界和末地条件行的产出类别名称 SHALL 在中文分别为“下界特产”和“末地特产”，英文分别为“Nether specialties”和“End specialties”。现有解锁状态、信物数量及翻译占位符 SHALL 保留。

#### Scenario: 状态可见

- **WHEN** 打开已启动献祭仪式的核心 UI
- **THEN** 信息区显示当前状态行（如“待机：缺少工具”）

#### Scenario: 冷却时间可见

- **WHEN** 查看核心 UI 信息区
- **THEN** 显示冷却时长（如“冷却 60s”）；若正处冷却中，状态行显示剩余秒数（如“冷却中 37s”）

#### Scenario: 条件产出名称统一

- **WHEN** 分别在中英文界面查看下界、末地条件的已解锁或未解锁行
- **THEN** 两种状态均采用对应特产名称，并显示现有信物数量

### Requirement: 幻想乡信物条件池

工具献祭仪式 SHALL 支持幻想乡信物带（第四个条件池），由祭品台上摆放的**信物**解锁：摆放 **指导书** 解锁低阶带（`gensokyou_low`，T1 材）、摆放 **花精之滴**（`gensokyou:fairy_nectar`）解锁中阶带（`gensokyou_high`，T2 材）；两枚信物同时在场时两带同时解锁。每枚信物 SHALL 至少各 1 件即可解锁对应带，且 **MUST NOT 被结算消耗**。信物条件 SHALL 与头颅条件（nether / end）相互独立，任一满足即解锁其对应池。信物判定 MUST 仅在服务端进行，MUST NOT 依赖客户端状态。海产线（绵津见钓鱼仪式）SHALL 以其特产池的 `gensokyou_low` / `gensokyou_high` 条目承载同类信物带。

`gensokyou:sukima_fragment` 不再承担中阶带钥匙职责，仍是八云蓝的主题信物与 `fox_servant` 等主题卡配方原料。

#### Scenario: 指导书解锁低阶带

- **WHEN** 祭品台上摆有 ≥1 本指导书且其余条件满足
- **THEN** 本次结算抽取池包含该仪式 `gensokyou_low` 条目，指导书不被消耗

#### Scenario: 花精之滴解锁中阶带

- **WHEN** 祭品台上摆有 ≥1 个花精之滴
- **THEN** 抽取池包含该仪式 `gensokyou_high` 条目，花精之滴不被消耗

#### Scenario: 无信物不解锁

- **WHEN** 祭品台上既无指导书也无花精之滴
- **THEN** 信物带全部条目不参与抽取，结算结果与原行为完全一致

#### Scenario: 与头颅条件互不干扰

- **WHEN** 台上仅有信物而无骷髅头 / 龙首
- **THEN** nether / end 池不解锁，但信物带照常解锁

### Requirement: 茅野姬仪式产出物下沉（种子替代植物本体）

茅野姬神花亭（`gensokyou:kaya_no_hime_circle`）的 `gensokyou_low` 带 SHALL 产出 `gensokyou:spirit_herb_seeds` / `gensokyou:gentian_seeds` / `gensokyou:higanbana_seeds`，`gensokyou_high` 带 SHALL 产出 `gensokyou:magic_mushroom_spores`。植物本体 SHALL NOT 再由该仪式直接产出。信物带的解锁规则与「信物不消耗」规则 SHALL 保持不变。

本条为**存档不兼容的数据变更**：既有存档中已持有的 `spirit_herb` / `gentian` / `higanbana` / `magic_mushroom` 物品 SHALL 仍可正常作为 mod 药水试剂与合成原料。

#### Scenario: 低阶带产出种子

- **WHEN** 茅野姬神花亭摆放指导书并在 `gensokyou_low` 带结算
- **THEN** 抽取池含三种种子条目，不含对应植物本体条目

#### Scenario: 高阶带产出孢子

- **WHEN** 茅野姬神花亭摆放花精之滴并在 `gensokyou_high` 带结算
- **THEN** 抽取池含 `gensokyou:magic_mushroom_spores`，不含 `gensokyou:magic_mushroom`

#### Scenario: 旧存档植物仍可作试剂

- **WHEN** 玩家持有本变更前获得的 `gensokyou:higanbana` 并在炼药台使用
- **THEN** 它照常作为 mod 试剂参与 mod 药水炼制

#### Scenario: 信物仍不消耗

- **WHEN** 改造后仪式结算
- **THEN** 指导书与花精之滴仍留在祭品台上，不被结算消耗

#### Scenario: 其余三个仪式不受影响

- **WHEN** 大山祇神之座、久久能智神庭、埴山姬神之壤结算
- **THEN** 三者的 `gensokyou_low` / `gensokyou_high` 带条目与本变更前一致

### Requirement: 信物池逐池最低产量

大山祇、久久能智、埴山姬、草野姬 SHALL 在每次成功结算完成常规抽取后，为每个已解锁且有正权重条目的信物池分别补足最低产量。0／1／2 阶下限 SHALL 分别为 1／2／4 件，并 SHALL 以整个池的物品总件数计数。信物池 SHALL 仅包含由凋灵骷髅头、龙首、指导书、花精之滴分别解锁的 `nether`、`end`、`gensokyou_low`、`gensokyou_high`；解锁门槛 SHALL 沿用既有服务端判定。

行为 SHALL 先保留本次所有常规产物，再按 `nether`、`end`、`gensokyou_low`、`gensokyou_high` 顺序检查各池。当前产物中属于该池的物品总件数为已有数量；缺口 SHALL 为 `max(0, 本阶下限 - 已有数量)`，并 SHALL 从对应池的正权重条目按相对权重逐件补抽恰好缺口数量。同一池中的重复物品 SHALL 只计一次其已有产量，补抽时该物品的正权重 SHALL 求和。同一物品属于多个有效池时，其已有件数 SHALL 分别计入这些池；后续池 SHALL 读取已包含本次先前补足的结果。

空池、全零权重池及未解锁池 SHALL 跳过补抽。达到门槛后额外增加同种信物的数量 SHALL 不增加该池下限。保底 SHALL 随一次成功结算共同提交，并 SHALL 复用既有信物不消耗、工具消耗、灵力扣费、冷却、聚合拆栈和投递规则。

#### Scenario: 各阶信物池下限

- **WHEN** 同一有效信物池分别在 0、1、2 阶解锁并完成一次成功结算，常规抽取均未产出该池物品
- **THEN** 各次结算分别从对应池补抽 1、2、4 件

#### Scenario: 已有产物计入下限

- **WHEN** 一阶某信物池常规抽取已产出 1 件
- **THEN** 该池恰好补抽 1 件，使该池合计达到 2 件

#### Scenario: 达到下限后保留原结果

- **WHEN** 一阶某信物池常规抽取已产出 3 件
- **THEN** 该池补抽次数为 0，原有 3 件及其他正常产物全部保留

#### Scenario: 多个信物池分别满足下限

- **WHEN** 一阶同时解锁幻想乡低阶带和中阶带，常规产物中低阶带有 1 件、中阶带有 0 件
- **THEN** 分别补足低阶带 1 件和中阶带 2 件，两池分别达到 2 件

#### Scenario: 无有效条目时跳过

- **WHEN** 头颅条件已满足，但本次工具材质对应的某条件池为空或全为零权重
- **THEN** 该池补抽次数为 0，其他有效池照常按各自缺口补足

#### Scenario: 重复条目与跨池重合按物品计数

- **WHEN** 一阶常规产物已有某物品 2 件，该物品重复声明于同一有效池，且同时属于另一个已解锁池
- **THEN** 两池各自将该物品计为已有 2 件，均满足各自的 2 件下限

#### Scenario: 额外摆放信物只影响既有解锁判定

- **WHEN** 零阶对应信物数量超过既有门槛，且该池常规产量为 0
- **THEN** 该池本次仍恰好补抽 1 件

#### Scenario: 成功提交是补足前提

- **WHEN** 仪式因工具缺失、灵力不足或冷却未结束而未完成结算
- **THEN** 本次补足产量为 0，台面工具与信物遵守既有待机规则

### Requirement: 信物池保底的展示边界

五个物资生产仪式的保底 SHALL 作为内部服务端结算规则。GUI、tooltip、JEI、指导书及其他玩家可见内容 MUST NOT 新增对该保底规则、阈值或补足结果的说明。GUI 的产出类别名称 SHALL 按“GUI 状态行”要求采用特产名称。

#### Scenario: 玩家界面沿用现有信息

- **WHEN** 玩家打开五个仪式的 GUI 或查阅 JEI、指导书及相关 tooltip
- **THEN** 所显示信息沿用既有内容和本次指定的特产名称，新增保底说明的数量为 0

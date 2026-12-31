## MODIFIED Requirements

### Requirement: 预览 MUST 消费客户端渲染投影，MUST NOT 重算语义

静态导出器与交互试玩投影桥 SHALL 逐 tick 读取与客户端渲染同一份投影（`ProgramRenderView.Snapshot` 的字段全集：成员的位置、朝向、样式、`visible`、`damaging`、`alpha`、`sizeMultiplier`、`brightness`、`collisionProfile`、`age`、`beamLength`、`lifetime`，以及 `warnings`、`guides`、`billboards`），并将相关字段编码为对应模式的数据。

前端 MUST NOT 依据卡名、程序 id、图案名或操作名推断任何视觉或运动；MUST NOT 自行实现 `Path`/`Pattern`/可见性/隐藏态求值；MUST NOT 维护第二份判定半径或可见性口径。交互模式的权威碰撞与目标决策 SHALL 在正式 Java runtime 及同源适配中完成，前端只呈现返回事实。

预览中每个“在哪、多亮、多粗、是否预警态” SHALL 可追溯到对应投影字段。静态模式使用导出投影/其插值，交互模式使用当前 session 经过真实 wire/replica 的投影，模式和数据版本 SHALL 可见。

#### Scenario: 样式的唯一来源

- **WHEN** 某成员在投影里的样式为 `star_prism`
- **THEN** 前端 MUST 按该样式字段绘制，MUST NOT 通过卡名或图案名判断“这里该画星星”

#### Scenario: 前端不得二次求值

- **WHEN** 前端显示某一 tick 的成员位置
- **THEN** 位置 MUST 来自该模式的投影数据或合法显示插值，不得由前端重新计算运动、路径或可见性

#### Scenario: 隐藏态不是前端的判断

- **WHEN** 成员在投影里处于半透明、无碰撞的隐藏相位
- **THEN** 前端 MUST 使用投影的 alpha/brightness 与样式档案，碰撞依据后端伤害门，不自行推算相位

#### Scenario: 动态采样后的画面

- **WHEN** 交互玩家移动影响后续正式发射
- **THEN** 前端 SHALL 绘制该动态 session 返回的投影，不叠用静止木桩未来轨迹

### Requirement: 预览场景 SHALL 注入合成的木桩玩家

静态基准导出器 MUST 通过 `DecisionProvider.Player` 注入一个静止合成玩家作为瞄准基准。MUST NOT 以“没有玩家”的方式导出——缺玩家时 `targets()` 采不到目标，`aimed` 组不发射，该结果属于导出配置错误。

静态基准的木桩位姿 SHALL 可见，标出 aimed 收束点；BOSS 和木桩 SHALL 保持静止以维持原有基准可复现。静止导致 aimed 收束过密的偏差 SHALL 在静态模式与文档中明确标识，不作为动态难度证据。

交互模式 SHALL 使用独立的动态合成世界和实际玩家身体，不受静态木桩位姿约束；它不得改写或重新定义现有静态基准场景。

#### Scenario: 缺玩家会让 aimed 组不发射

- **WHEN** 静态导出器未注入玩家
- **THEN** 依赖目标捕获的组不产生成员，该结果 MUST 判为配置错误，不作为正常基准入库

#### Scenario: 木桩可见

- **WHEN** 静态模式播放一张带 aimed 组的卡
- **THEN** 屏幕 SHALL 有明确木桩标记，其位置等于静态瞄准基准

#### Scenario: 交互玩家离开初始点

- **WHEN** 交互模式收到合法移动输入
- **THEN** 玩家身体 SHALL 参与动态世界采样，静态基准文件和木桩配置保持原状

### Requirement: 预览站 SHALL 离线可用且时间轴可定位

站点资源 SHALL 使用 HTML、原生 ESM 和仓库内 vendored 依赖，无需 npm 安装、打包或外部网络资源。静态基准模式 SHALL 继续只依赖本地静态服务、在无交互后端时完整可看；交互模式 SHALL 显式连接本机开发服务，断开时暂停并说明当前状态，不静默回退为伪交互。

静态模式 SHALL 保留自由相机、至少四个预设机位（玩家眼位、正俯视、侧视、BOSS 后方）、按 tick 拖动的时间轴、变速与循环，时间单位保持 20 tick/秒。当前存活、峰值与逐 tick 曲线 SHALL 由导出成员区间得到；静态相机穿弹无命中/受伤/擦弹。

交互模式 SHALL 区分第一人称玩家控制和只读自由相机，显示权威 tick、玩家运动、接触反馈与运行/校准状态。交互实时推进和回放拖动 SHALL 明确区分：查看历史只读，改变过去输入需要完整检查点 fork。诊断相机不产生自己的碰撞。

两模式 SHALL 画出全部投影存活成员，绘制容量不足时显式扩容或报错，不静默丢弃；显示计数不得把未画出的成员冒充为已画出。交互失配 SHALL 按试玩有效性规则记录。

#### Scenario: 断网可用

- **WHEN** 在无外网环境启动静态服务
- **THEN** 现有静态卡 SHALL 正常播放，不发起外部网络请求；本机交互服务存在时也可离线试玩

#### Scenario: 拖到任意 tick

- **WHEN** 静态时间轴拖到第 N tick
- **THEN** 显示 SHALL 等于该 tick 导出投影，包含对应预警和隐藏态

#### Scenario: 不冒充躲避训练器

- **WHEN** 用户在静态模式移动相机穿过弹幕
- **THEN** 站点 MUST NOT 给相机提供命中、受伤或擦弹判定，并标明当前为静态基准

#### Scenario: 容量不足不得静默丢弃

- **WHEN** 某 tick 存活成员超过初始绘制缓冲容量
- **THEN** 站点 MUST 扩容并画出全部成员或明确报告失败，不得丢弃超出部分后继续显示正常状态

#### Scenario: 存活弹幕数可读

- **WHEN** 静态播放到任意 tick
- **THEN** 存活数 SHALL 等于导出数据中该 tick 存活区间计数，时间轴显示峰值及其位置

#### Scenario: 交互回看受击前状态

- **WHEN** 用户在交互记录时间轴查看过去 tick
- **THEN** 页面 SHALL 进入只读回放，原会话不因拖动回滚；继续修改路线通过显式 fork 完成

#### Scenario: 交互服务中断

- **WHEN** 正在试玩的页面失去交互后端
- **THEN** 页面 SHALL 停止接受会误导为已执行的动作并显示暂停/断连，静态模式仍可被显式选择

### Requirement: 导出设施 MUST NOT 进入生产产物

导出器、交互试玩服务/控制器/fixture、预览站和试玩记录 SHALL 只存在于开发设施中，不进入 mod 产物，也不由游戏内代码路径主动引用。打包守卫 SHALL 检查新增设施与已有导出隔离边界。

试玩 SHALL 复用正式程序、wire/replica 和碰撞口径。生产侧只允许为同源复用而进行有输入输出回归证明的纯逻辑提取，保持正式玩法、碰撞行为、网络协议、存档与平衡数值；需要改变这些行为的缺陷另行跟踪，不混成设施接入的隐式改动。

#### Scenario: 产物隔离

- **WHEN** 检查打包产物
- **THEN** 产物中 MUST NOT 包含导出器、试玩服务/控制器/fixture、预览站或试玩记录

#### Scenario: 只加设施不改玩法

- **WHEN** 审查交互试玩代码差异
- **THEN** 正式玩法、碰撞结果、网络协议、存档与数值 SHALL 保持现状；生产公共逻辑提取有明确范围与等价回归

## ADDED Requirements

### Requirement: 两种预览模式和玩家身体边界可识别

站点 SHALL 明确展示“静态基准”“交互试玩”“记录回放”和“诊断视角”状态，以及卡版本、权威 tick、观察/控制角色与校准状态。原有 `?card=owner:index` 链接 SHALL 默认打开静态基准；交互入口通过显式模式与会话操作进入。

交互玩家眼位 SHALL 跟随真实身体和运动档案；自由相机移动 SHALL 不改变身体或正式目标事实。切换卡/模式/会话 SHALL 先处理控制释放与旧会话暂停/结束，不让旧请求作用到新卡。交互记录 SHALL 使用独立 schema/目录，既有静态导出确定性与登记覆盖要求继续适用。

#### Scenario: 旧链接继续播放

- **WHEN** 用户打开已有的 `index.html?card=rumia:1`
- **THEN** 站点 SHALL 按原有静态基准方式加载，无需启动交互 Java 服务

#### Scenario: 切卡时仍有持键

- **WHEN** 交互玩家按住移动键后切换卡或模式
- **THEN** 旧控制 SHALL 被释放/失效，旧动作不会推进新卡，页面明确显示新模式状态

#### Scenario: 同一卡进行试玩和静态回归

- **WHEN** 交互试玩结束后运行原有静态导出检查
- **THEN** 交互记录不改变 `preview/data/`，未修改正式内容的卡维持原有基准字节

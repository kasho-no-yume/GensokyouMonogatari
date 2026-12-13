# 七色人形操演阵运行验收

2026-12-13，Minecraft 1.21.1、NeoForge 21.1.248、JDK 21。下列 Gradle 任务均经 `tools/gradle_task.ps1` 运行，日志文件名相对 `build/agent-logs/`。游戏世界、完整截图、原始报告保存在本地 `build/`。

## 玩法与存档

- T3、T4、T5 分别使用 16、32、64 个真实工位。人形身份贯穿物品、坐台、出勤、返航与终端。创造部署复制外观，为每个新工位分配独立身份和空库存。
- 成型后从核心「编排任务」进入。连接开始、同维度移动节点和结束，创建任务后显式启动。每轮每个移动节点预留 1 灵力，节点开始时投入。暂停保留人形、位置与预留，停止退回余下预留。后台返航免费，途中可接新单。
- `gensokyou_doll_jobs.dat` 按维度保存。`DollJobLedger` 每维度每 tick 轮转最多 16 座工房，按服务器 tick 拦截重复调用。`DollWorkshop` 分别判断迁移需要结算的工作和当前可推进的工作。暂停、缺灵、等人形和已归台待对账的记录可休眠，继续、补灵、部署和重新成型会唤醒所需工作。跨文件交接先保存账本，再持久化封存的台位，确认托管转移后开放目标。代次冲突保全库存并冻结访问。
- 纯移动脚点为 `(x+0.5, y, z+0.5)`。初始速度 6.4 格/秒，64 格以上按分段开方函数估时，远行两端各保留 4 格演出。末段等待目标区块的实体 ticking future 和实体数据同时就绪。返航到尚未加载的工房时记录 `HOME_PENDING`。

## 专服与迁移

`runDollTerminalGameTest` 在 `20261213-180401-runDollTerminalGameTest.log` 通过全部 25 项 required。测试在分开的批次中重建维度账本、竞争同一目标、运行真实模型和迁移事务。覆盖三阶槽序和过滤、创造复制、穿墙且免伤、唯一投影重建、流程顺序、暂停继续、轮班和途中接单、冷目标、重复凭证、连续升阶、跨维度保留绝对目标。两个 owner 各有两个重叠需求，暂停一个、全部暂停和撤销后，无尽藏及 `/forceload` 仍分别持有自己的资格。

前一次回归 `20261213-174943-runDollTerminalGameTest.log` 的 `flight_pause_return_reassign` 在预计时间仍为 `RUNNING`，停服存档中已完成。复用的专服世界累计 186 个工房记录，其中 7 个缺灵、3 个暂停、3 个归台待对账。旧调度把这些工房持续排入 16 个轮转名额。改为按可推进状态入队后，保留原世界和时序断言复跑通过。同一测试在一个 tick 内连续调用两次账本，验证 ETA 恰好减少 1。

交接测试把六组台位和账本 NBT 配对重载，覆盖预留、已封存、已转移、归台中、已提交尚未解封、正常在台，逐件核对双手与九格背包的数量和命名组件。错误代次封存保持锁定。迁移故障点 `source_removed` 回滚到原帧，`pack_drops_spawned` 将结果不确定的事务冻结，保留 `DollBefore` 和一份掉落。该用例的 `uncertain_pack_commit` 是主动注入的错误。

专服重启使用两个 JVM。以新世界名运行 `runDollRuntimeProbe '-PdollProbe=save' '-PdollProbeWorld=handoff4'`，进程退出后对同一世界运行 `runDollRuntimeProbe '-PdollProbe=resume' '-PdollProbeWorld=handoff4'`。复测时两次使用同一个新名字。专服目录为 `build/doll-runtime-probe`，本次使用本机开发服已有的 EULA 配置、回环地址、世界种子 1701、视距和模拟距离各 3。

| 检查点 | 实测 |
|---|---|
| 正常停服前 | 第 725 tick 工房区块已卸载，派工者已离线。第一条行程 591/604 tick，持有 `[528,512]` 的真实目标票，已计加载 131 tick。第二条 723/784 tick。两条行程各扣 1 灵力，余额从 19 变为 17。 |
| 新进程启动 | 整份工房 NBT 与停服检查点相等。先移除缺少代次的旧平台票，再按持久行程重新申请。第 50 tick 票等级已为 31，实体数据仍待加载。第 200 tick 观察到实体数据可用且实体 ticking future 完成。 |
| 两只归台 | 第 1080 tick 观察到两个任务完成、两个 `HOME_PENDING`、自有票和队列均清空。测试端随后加载工房，第 1469 tick 验证各取回一份完整的 11 格原栈，重复提取为空，余额 17。 |

日志 `20261213-180534-runDollRuntimeProbe.log`、`20261213-180751-runDollRuntimeProbe.log`，报告 `build/doll-runtime-probe/{save,resume}.txt`。恢复加载阶段使用 20 TPS，两项任务都完成后以 80 TPS 加速返航。先前以 400 tick 超时值全程加速运行曾耗尽重试，触发超时后保留两个付费行程。计时单位为实际运行 tick。

## 客户端

`runClient '-PdollTerminalAcceptance=visual'` 使用中文 1920×1080、GUI 缩放 2，日志 `20261213-170214-runClient.log`。已打开检查 `build/doll-terminal-acceptance-visual/screenshots/` 中 48 张截图及其拼图。创造菜单对同一目录样本连续取两次，随后同样本部署三次。重载资源后身份稳定。T3 至 T5 四朝向各有空台与逐层满台截图，客户端逐槽核对身份。`takeoff` 可见原工位丝光和上身提线，`checked-in` 可见原人形归台，`far` 和 `far-arrival` 在客户端工房区块已卸载时校验提线锚点及外观。提线按视距裁剪，最长 96 格，最多 16 段。

`runClient '-PdollTerminalAcceptance=runtime'` 和 `runDollTerminalReload` 通过新进程实存档接续，见 `build/doll-terminal-acceptance-state/doll-terminal-{runtime-expected,report}.json` 和 `20261213-161203-runDollTerminalReload.log`。核对 execution ID、实耗、余额、ETA、台位封存与库存组件。

两个真实 TCP 客户端分别使用 `runClient '-PdollTerminalAcceptance=dual-host'` 与 `runDollTerminalGuest`。日志 `20261213-180401-runClient.log`、`20261213-180416-runDollTerminalGuest.log`，结果 `build/doll-terminal-dual/{host.pass,guest.pass,guest.synced}`。同核竞争启动只生成一个 execution，来宾暂停、主机停止，两端看到相同 ID。来宾保留原界面和当前任务选择。异核隔离、查看者离线、权限和距离失效均通过。复测已打开主机 `host-synchronized` 和来宾 `guest-external-deployment-cache` 截图，两端均显示 5776 灵力、4 号工位的人形、两项未启动任务和一项已停止任务，已修正原先停止后仍显示未启动的徽标。

`runClient '-PdollTerminalAcceptance=controls'` 通过创建、重开、查看执行图和编辑副本，核对刷新时画布相机、输入焦点、搜索、筛选、选择与滚动位置。已打开检查 `build/doll-terminal-acceptance-controls/screenshots/` 下的 `silver-remote` 和 `paused` 截图，选中人形的 UUID、随身物品和搜索词在全部暂停前后一致。`hands` 另验创造目录、背包、手持和资源重载。日志为 `20261213-171307-runClient.log` 和 `20261213-171406-runClient.log`。

## 九组同时抵达压测

`runDollRuntimeProbe '-PdollProbe=stress' '-PdollProbeWorld=matrix3'` 通过，共 20202 个服务器 tick。原始数据在 `build/doll-arrival-probe/stress.txt` 和 `20261213-174123-runDollRuntimeProbe.log`。复测用全新世界名。专服为 i7-12650H、16 个逻辑处理器、普通地形、种子 1701、视距和模拟距离均为 3。部分时段有本机其他构建并行，毫秒数用于说明这次运行的负载。

每阶建一座真实工房，每只人形对应一个独立目标区块。对齐 384 格的 780 tick 行程，统一供灵出发。先验证磁盘无目标再首次生成，回程后验证目标已卸载且磁盘为 `full` 再飞同一批，最后用外部票预热并确认实体 ticking。抵达前 40 tick 切回 20 TPS，至全部完成记录 `ServerTickEvent.Pre` 到 `Post` 的耗时。纯飞行与回程以 140 TPS 加速，回程还逐台确认解锁。

下表的首末抵达从统一供灵起算，含离台交接。排队列统计至少有一个请求等额度的 tick 数，加载列取单个目标从获批到就绪的最长等待。区块数为测量窗口内工房周围 64 区块半径中去重的 `ChunkEvent.Load` 数量，覆盖整条飞行路径。距离取加载区块到最近目标的切比雪夫距离最大值。网络列按一名嵌入式连接查看者实际收到的 `DollWorkshopStatePayload` 编码统计，单位为字节，采用压缩前负载长度。

| 人形 | 目标 | 首末抵达 tick | 排队 / 加载 tick | 持有 / 排队峰值 | 区块数 / 距离 | 样本 tick | p95 / 最大 ms | 消息数 / 总字节 / 最大包 |
|---:|---|---:|---:|---:|---:|---:|---:|---:|
| 16 | 首次生成 | 1504–2337 | 844 / 828 | 8 / 15 | 400 / 2 | 1597 | 5.59 / 1067.31 | 80 / 653557 / 8369 |
| 16 | 磁盘旧区块 | 786–816 | 28 / 10 | 8 / 15 | 400 / 2 | 76 | 48.30 / 52.18 | 3 / 24726 / 8373 |
| 16 | 已就绪 | 781–781 | 0 / 0 | 0 / 0 | 0 / 0 | 41 | 3.22 / 3.51 | 2 / 16586 / 8325 |
| 32 | 首次生成 | 1238–2922 | 1449 / 713 | 8 / 31 | 706 / 2 | 2182 | 50.49 / 682.34 | 109 / 1720945 / 16545 |
| 32 | 磁盘旧区块 | 784–844 | 60 / 7 | 8 / 31 | 706 / 2 | 104 | 31.49 / 52.84 | 6 / 95906 / 16482 |
| 32 | 已就绪 | 781–781 | 0 / 0 | 0 / 0 | 0 / 0 | 41 | 4.89 / 6.41 | 2 / 32674 / 16401 |
| 64 | 首次生成 | 1139–2850 | 2005 / 358 | 8 / 63 | 806 / 2 | 2110 | 6.62 / 648.29 | 106 / 3333105 / 32785 |
| 64 | 磁盘旧区块 | 784–890 | 107 / 5 | 8 / 63 | 806 / 2 | 150 | 33.05 / 44.99 | 7 / 221384 / 32838 |
| 64 | 已就绪 | 781–781 | 0 / 0 | 0 / 0 | 0 / 0 | 41 | 36.07 / 36.67 | 2 / 64790 / 32523 |

全部 336 次抵达各实耗 1 灵力，九组结束时工房余额、持有需求与排队数均为 0。已就绪组额外申请 0 个区块，六组冷目标每 tick 新增峰值均为 1，显式票位于各自的目标集合内。引擎实际加载覆盖目标周围最远 2 个区块，相交部分只计一次。16 人形首次生成时另有 56 个范围外加载事件，其他八组为 0。初测 `20261213-171307-runDollRuntimeProbe.log` 收集了全维度加载事件，首组距离 1361 包含远离工房的区块，复测单列范围外事件。

全服默认同时持有 **8 个不同目标**，每 tick **新增 1 个**。首次生成的 p95 最高 50.49 ms，最慢单 tick 为 1067.31 ms，保留当前并发上限。初测的 400 tick 小于本轮实测单次最长等待 828 tick，故采用 **1200 运行 tick**，约留 45% 余量。九组复测重试均为 0。保留 **2 次**自动重试，分别等待 40 和 80 tick。JUnit 另模拟连续三次超时，核对释放、退避及手动重试沿用已付费用。工房队列按先入先出轮转，后续工房可在额度已满时共享已获批的目标。

## 构建与资源

`20261213-180257-compileJava_processResources_verifyNoTestContent_test.log` 记录 `compileJava,processResources,verifyNoTestContent,test '--tests' '*Doll*' '--tests' '*PatchouliBookPageTypeTest' '--tests' '*RitualWorkbenchRecipeResourceTest'`。15 个套件共 58 项通过，其中人形 49 项，指导书 4 项，工坊资源 5 项，跳过、错误、失败均为 0。`gensokyou-1.1.0.jar` 通过测试产物隔离检查。

`python tools/lang_audit.py` 通过，英文 2035 键、中文 2256 键。逐一核对两种语言各 24 个运行状态、位置和托管动态键，三阶指导书正文、配方与进度门槛一致。`RitualTierComponent` 按布局和业务参数展示工位数、缓存和受灵上限。`python tools/gen_ritual_book_entries.py --only doll_orchestration_circle` 保留已有模型条目。`python design/doll-orchestration/export_runtime.py --check`、`python tools/model_ritual_selection.py --check --only doll_orchestration_t3 doll_orchestration_t4 doll_orchestration_t5`、`python tools/model_ritual_items.py --check` 通过，覆盖 112 个完整单盒、93 个外观变体和 71 条正式配方。

## 交付边界

`openspec validate enable-doll-runtime-and-remote-movement --strict` 通过。本次交付同维度移动、逐任务控制、离线运行、库存与灵力对账、目标区块加载及迁移接续。楼梯步行动线、JEI 和指导书逐页截图留给模型与书页专项验收。正式工作动作、跨维度移动和人形生存配方按后续玩法设计推进。如需回退到旧版本，先在能读取作业账本的版本停止任务并完成归台结算。

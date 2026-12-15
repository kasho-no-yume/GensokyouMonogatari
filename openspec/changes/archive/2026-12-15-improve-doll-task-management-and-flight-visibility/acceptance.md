# 七色人形任务与远行验收

2026-12-15 在 `92baf555` 上复测，使用 Minecraft 1.21.1、NeoForge 21.1.248 和 JDK 21。测试机为 Core i5-14600K、16 GB 内存、GeForce RTX 4060。Gradle 任务均通过 `tools/gradle_task.ps1` 运行。日志文件名相对 `build/agent-logs/`，各客户端场景的完整截图位于 `build/doll-terminal-acceptance-<场景>/screenshots/`。关键截图和报告随变更保存在 [evidence](evidence/)。

## 终端布局与输入

`runClient '-PdollTerminalAcceptance=layout'` 通过。已按[布局报告](evidence/layout-report.json)核对本轮 50 张截图的尺寸。日志为 `20261215-085526-runClient.log`。下表均为 1920×1080、GUI 缩放 2 的实机截图。

| 验收图 | 实机截图 | 检查结果 |
| --- | --- | --- |
| [任务列表](ui/tasks.png) | [两步路线](evidence/list-0.png) | 相同坐标按流程显示两步，行尾可分别编辑、删除，启动和查看入口固定在右栏底部。 |
| [编辑原任务](ui/edit.png) | [独立修改第 2 步](evidence/edit-0.png) | 第 1 步保留原值，右栏汇总与保存按钮位置稳定。 |
| [新建任务](ui/create.png) | [新建与自动保存](evidence/v2-create.png) | 切页保存未接通的草稿，回到操形页可以继续编辑。 |
| [删除确认](ui/delete.png) | [确认删除「东山巡线」](evidence/delete-0.png) | Esc 可取消，重复点击只删除一项，删除末行后选中上一行，清空列表后取消选择。 |

截图编号 0～4 依次为 1920×1080（缩放 2、自动）、1280×720（缩放 2）、1280×800（自动）、2560×1080（缩放 2）。五组都验证了悬浮画布独占输入、端口提示、[三轴长负坐标](evidence/axes-2.png)、Tab 切轴、错误输入保留及异维度目标的取消和应用。

对比 1920×1080 的两组实机图，编辑页、悬浮预览、删除框的全帧 RGB 逐像素相同率依次为 99.92%、99.99%、99.97%。1280×800 上下各留 40 px，2560×1080 左右各留 320 px。

## 任务版本与多人同步

`runClient '-PdollTerminalAcceptance=controls'` 在中文 1920×1080、GUI 缩放 2 的真实工房中通过。见 `20261215-085250-runClient.log` 和[操作报告](evidence/controls-report.json)。

- 先放行更新快照，再交付保存回执。单有快照时保留原编辑，回执到达才回列表并选中同一行。旧详情、重复回执、低版本快照和其他工房的刷新均未覆盖新选择。
- 更新后原行显示未启动。[新版预览](evidence/updated-preview.png)显示 `1234, 96, -240`，[上次执行](evidence/previous-run.png)保留 `1280, 96, -240` 及实耗 1 灵力。删除框按回车默认取消。
- 另存、重开、草稿、输入焦点、缩放平移、筛选与滚动、外部替换人形、暂停和 11 格库存均通过同一轮操作核对。

`runClient '-PdollTerminalAcceptance=dual-host'` 与 `runDollTerminalGuest` 启动两个真实 TCP 客户端。[主机](evidence/host.pass)与[来宾](evidence/guest.pass)均通过，日志为 `20261215-085821-runClient.log` 和 `20261215-085838-runDollTerminalGuest.log`。两端竞争启动只产生一次执行，来宾暂停后主机停止。[并发编辑冲突](evidence/edit-conflict.png)与对方删除时保留本地输入，改名后自动放宽提交者的筛选。删除确认期间启动又停止后旧确认失效。外部部署变化、独立工房、权限与距离失效均通过。

## 账本与重启

`test --tests '*Doll*' --rerun runDollTerminalGameTest` 通过 15 个套件的 58 项单测（失败、错误、跳过均为 0）和全部 26 项必测 GameTest，见[测试汇总](evidence/tests.json)及 `20261215-085035-test.log`。覆盖满库替换、同名删除与请求重放、模拟段、暂停与换维度后重新观察、额度等待、退避与超时、重试费用、停单与返航接单、迁移回滚、实体丢失重建、撤销和托管交接。

专服在新世界 `closeout1215` 中依次运行 `runDollRuntimeProbe '-PdollProbe=save' '-PdollProbeWorld=closeout1215'` 和 `runDollRuntimeProbe '-PdollProbe=resume' '-PdollProbeWorld=closeout1215'`。复测时两次使用同一新世界名。日志为 `20261215-085224-runDollRuntimeProbe.log`、`20261215-085359-runDollRuntimeProbe.log`。

- [停服前](evidence/save.txt)第 641 tick，核心已卸载，工房持有 `[528, 512]` 的一张目标票，余额 17。
- [重启后](evidence/resume.txt)第二个 JVM 读回相同账本，重新申请并释放目标票，两项任务离线完成。第 1030 tick 两只人形均已归台待对账。第 1132 tick 工位加载完成，两份 11 格库存逐项一致，各可取回一次，余额保持 17。

客户端先运行 `runClient '-PdollTerminalAcceptance=runtime'`，再用 `runDollTerminalReload --no-configuration-cache` 在新进程打开同一世界。日志为 `20261215-085511-runClient.log` 和 `20261215-085821-runDollTerminalReload.log`。[保存时](evidence/runtime-report.json)记录的[检查点](evidence/runtime-expected.json)剩余 4753 tick。[重开后的任务页](evidence/disk-reload.png)显示任务继续飞往 `10001, 64, -30`。[重载报告](evidence/reload-report.json)确认倒计时继续减少，两项定义及草稿保留，执行和人形身份、封存和随身物品一致，实耗仍为 1，余额仍为 123483。

## 飞行、提线与归台

`runClient '-PdollTerminalAcceptance=flight'` 在 1920×1080、视距 16 区块、模拟距离 4 区块、上限 60 FPS 下通过。见 `20261215-090216-runClient.log` 和[跟飞、提线及压测报告](evidence/flight-report.json)。

- 目标向东 1040 格、向上 30 格。逐帧统计本体绘制，覆盖[起飞](evidence/flight-departure.png)第 13 tick、跨区块、核心卸载与重载、抵达折返和归台。共 8444 帧，缺失 0、重复 0，其中[距离至少 180 格](evidence/flight-outside-tracking.png)的有 4498 帧，[返程](evidence/flight-return.png)有 4232 帧。此前坐姿晚到一帧，调整为先同步工位，客户端播放到归台位置后同帧交接。
- 去返各取第 41 至 1299 行程 tick 的匀速段，按渲染时间差计算沿航向的 X 轴位移。7489 个样本中停顿 0，反向跳动 0，速度 p05、中位数和 p95 均为 0.744021 格/tick。单测另行覆盖相邻两包同帧到达、工房轮转、暂停与跨 ±180° 转向。
- 另将目标设在 10000 格外，先留在工位旁，再移动到沿线与人形旁。检查人形出画 238 帧、[仅工位端](evidence/flight-thread-home.png) 328 帧、[仅提线中段](evidence/flight-thread-middle.png) 134 帧、[重新看见人形](evidence/flight-thread-reentry.png) 72 帧、撤销后 60 帧，绘制与清理异常共 0 帧。

### 集中可见负载

独立场景各采样 121 个服务端 tick，统计相邻客户端帧耗时。字节数为未压缩飞行载荷，覆盖采样首尾之间的 120 个发送间隔，原版实体追踪与网络封装另计。各场景显示新增的沿途区块票均为 0。

| 可见人形 | 服务端 tick p95（ms） | 客户端帧 p95（ms） | 实体峰值 | 同帧本体峰值 | 载荷（字节） |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 0（无人观察） | 5.80 | 19.01 | 0 | 0 | 0 |
| 1 | 4.89 | 18.88 | 1 | 1 | 8553 |
| 16 | 9.57 | 18.47 | 16 | 16 | 91848 |
| 32 | 4.24 | 18.83 | 32 | 32 | 180696 |
| 64 | 8.21 | 19.36 | 64 | 64 | 358392 |

### 双人接力

[主机记录](evidence/host.flight)与[来宾记录](evidence/guest.flight)的投影 ID 均为 `2073fed7-0419-3013-80cf-087bd1717f2e`。两端离开观察范围后都清理了缓存，可见区间内缺失帧和重复帧均为 0。双人同看时服务端 tick p95 为 9.69 ms，120 个发送间隔共 17104 字节，实体峰值 1，沿途额外票 0。

| 客户端 | 观察区间截图 | 帧间隔样本数 | 帧时间 p95（ms） |
| --- | --- | ---: | ---: |
| 主机 | [起点跟飞](evidence/relay-host-1.png) | 547 | 18.63 |
| 来宾 | [首次跟飞](evidence/relay-guest-1.png)、[离开后重入](evidence/relay-guest-2.png) | 1188 | 18.42 |

## 文案与规格

`python tools/lang_audit.py` 通过，英文 2153 键，中文 2374 键。`openspec validate improve-doll-task-management-and-flight-visibility --strict` 通过。飞行通道 `doll_flights` 升至协议 7，联机时服务端与客户端同步更新。

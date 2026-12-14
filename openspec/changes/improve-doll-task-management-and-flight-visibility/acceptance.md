# 七色人形任务与远行验收

以下 Gradle 任务均通过 `tools/gradle_task.ps1` 运行。原始构建日志保存在 `build/agent-logs/`，客户端截图位于各验收目录的 `screenshots/` 下。

## 任务版本与多人同步

`runClient '-PdollTerminalAcceptance=controls'` 在中文 1920×1080、GUI 缩放 2 的真实工房中通过。见 `20261214-212659-runClient.log` 和 `build/doll-terminal-acceptance-controls/doll-terminal-report.json`。

- 先放行更新快照，再交付保存回执。单有快照时保留原编辑，回执到达才回列表并选中同一行。旧详情、重复回执、低版本快照和其他工房的刷新均未覆盖新选择。
- `doll-terminal-controls-v2-{list,edit,delete}.png` 记录列表、原任务编辑和默认取消的删除确认。`updated-with-record`、`updated-preview` 显示新路线 `1234, 96, -240`，`previous-run` 记录旧路线 `1280, 96, -240` 及实耗 1 灵力。
- 另存、重开、草稿、输入焦点、缩放平移、筛选与滚动、外部替换人形、暂停和 11 格库存均通过同一轮操作核对。

`runClient '-PdollTerminalAcceptance=dual-host'` 与 `runDollTerminalGuest` 启动两个真实 TCP 客户端。日志为 `20261214-234559-runClient.log` 和 `20261214-234631-runDollTerminalGuest.log`。两端竞争启动只产生一次执行，来宾暂停后主机停止。并发编辑与对方删除时保留本地输入，改名后自动放宽提交者的筛选。删除确认期间启动又停止后旧确认失效。外部部署变化、独立工房、权限与距离失效均通过。

## 账本与重启

`test --tests '*Doll*' runDollTerminalGameTest` 通过 58 项单测和 26 项 GameTest，见 `20261214-233012-test.log`。覆盖模拟段、暂停与换维度后重新观察、额度等待、退避与超时、重试费用、停单与返航接单、迁移回滚、实体丢失重建、撤销和托管交接。共享票测试结束时回收暂停中的两只人形，避免后续穿墙场景重新发现它们。

专服在新世界 `threads1` 中依次运行 `runDollRuntimeProbe '-PdollProbe=save' '-PdollProbeWorld=threads1'` 和 `runDollRuntimeProbe '-PdollProbe=resume' '-PdollProbeWorld=threads1'`。复测时两次使用同一新世界名。日志为 `20261214-221729-runDollRuntimeProbe.log`、`20261214-221912-runDollRuntimeProbe.log`。核心已卸载，保存时持有 1 个目标票。第二个 JVM 读回相同账本，重新申请并释放目标票，两项任务离线完成。第 980 tick 两只人形均在等候归台，工位加载后两份 11 格库存逐项一致，各可取回一次，余额保持 17。

客户端 `runClient '-PdollTerminalAcceptance=runtime'` 接 `runDollTerminalReload --no-configuration-cache`，日志为 `20261214-235009-runClient.log` 和 `20261214-235252-runDollTerminalReload.log`。重开后两项定义、草稿和执行身份保留，剩余时间从保存时的 4752 tick 继续减少。实耗 1、余额 123483，人形身份、封存和随身物品保持一致。见 `build/doll-terminal-acceptance-state/doll-terminal-{runtime-expected,report}.json`。

## 飞行、提线与归台

`runClient '-PdollTerminalAcceptance=flight'` 在 1920×1080、视距 16 区块、模拟距离 4 区块、上限 60 FPS 下通过。见 `20261214-233250-runClient.log` 和 `build/doll-terminal-acceptance-flight/doll-terminal-report.json`。

- 目标向东 1040 格、向上 30 格。逐帧统计实际本体绘制，覆盖起飞第 13 tick、跨区块、核心卸载与重载、抵达折返和归台。共 8230 帧，缺失 0、重复 0，其中距离至少 180 格的有 4382 帧，返程有 4127 帧。首次复测发现坐姿晚到一帧，改为先同步工位，客户端播放到归台位置后同帧交接。
- 去返各取第 41 至 1299 行程 tick 的匀速段，按渲染时间差计算沿航向的 X 轴位移。7300 个样本中停顿 0，反向跳动 0，速度 p05、中位数和 p95 均为 0.744021 格/tick。单测另行覆盖相邻两包同帧到达、工房轮转、暂停与跨 ±180° 转向。
- 另将目标设在 10000 格外，先留在工位旁，再移动到沿线与人形旁。检查人形出画 234 帧、仅工位端 317 帧、仅提线中段 131 帧、重新看见人形 70 帧、撤销后 59 帧，绘制与清理异常共 0 帧。实机截图为 `flight-thread-home.png`、`flight-thread-middle.png`、`flight-thread-reentry.png`，跟飞截图为 `flight-departure.png`、`flight-outside-tracking.png`、`flight-return.png`。

### 集中可见负载

独立场景各采样 121 个服务端 tick，统计相邻客户端帧耗时。字节数为未压缩飞行载荷，覆盖采样首尾之间的 120 个发送间隔，原版实体追踪与网络封装另计。各场景显示新增的沿途区块票均为 0。

| 可见人形 | 服务端 tick p95（ms） | 客户端帧 p95（ms） | 实体峰值 | 同帧本体峰值 | 载荷（字节） |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 0（无人观察） | 4.74 | 17.76 | 0 | 0 | 0 |
| 1 | 9.14 | 18.31 | 1 | 1 | 8553 |
| 16 | 5.08 | 18.85 | 16 | 16 | 91848 |
| 32 | 10.25 | 18.95 | 32 | 32 | 180696 |
| 64 | 5.67 | 19.04 | 64 | 64 | 358392 |

双人接力的投影 ID 均为 `4cff2154-ea2b-365f-abff-66fb28176e3f`。主机观察 1 段，来宾离开后重新观察共 2 段，两端均已清理离开范围的缓存，缺失和重复均为 0。两端分别统计 532 和 1158 个帧间隔，帧时间 p95 为 18.27 和 18.08 ms。双人同看时服务端 tick p95 为 10.32 ms，120 个发送间隔共 17104 字节，实体峰值 1，沿途额外票 0。原始记录为 `build/doll-terminal-dual/{host,guest}.flight`，两端截图为 `build/doll-terminal-acceptance-dual-{host,guest}/screenshots/flight-relay-*.png`。

## 文案与规格

`python tools/lang_audit.py` 与 `openspec validate improve-doll-task-management-and-flight-visibility --strict` 均通过。飞行通道 `doll_flights` 升至协议 7，联机时服务端与客户端同步更新。

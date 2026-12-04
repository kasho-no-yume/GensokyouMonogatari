# 模型仪式性能验收（2026-12-04）

## 环境与统计口径

Windows 11、JDK 21.0.12、Minecraft 1.21.1 / NeoForge 21.1.248、NVIDIA GeForce RTX 4060；1920×1080，视距/模拟距离 12，FOV 95，关闭 VSync，260 FPS sentinel 解限帧，客户端堆上限 2 GiB。所有运行经 `tools/gradle_task.ps1`，使用 `build/model-ritual-perf/` 下新建的隔离世界。

每阶段先预热 12 秒、再采样 12 秒。帧时是相邻 `AFTER_LEVEL` 事件的墙钟间隔，包含整帧及调度影响；MSPT 来自集成服务端 Pre/Post tick。没有 GPU timestamp query，因此不提供 GPU 耗时分项。`submitted` 是模型渲染入口的实际提交次数；`meshDraws` 仅计缓存 `VertexBuffer.drawWithShader` 调用，两者均不代表整帧所有 GPU draw calls。`meshBytes` 依据顶点/索引数量计入缓存预算，不是驱动实测显存占用。

镇魂阶段放置 1/10/50/100 座 T5，混合阶段包含镇魂 T5、迦具土 T3、灵浴 T3、忘川 T3，各一座，核心均在 Y=140，混合镜头分别为 yaw 180°/90°。它们位于无地形遮挡的超平坦世界上方，属于同高度模型压力场景，不能替代玩家建筑内部的遮挡实测。主 A/B 两组所有供位均放入真实物品，特效 HIGH，布局、模型面数和业务状态一致。

## 可复现命令

```powershell
# 主对照：同一探针，只有静态缓存开关不同。
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/gradle_task.ps1 runClient --project-prop modelRitualPerf
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/gradle_task.ps1 runClient --project-prop modelRitualPerf --project-prop modelRitualStaticMeshesOff

# 补充：真实新核心展开、空供位/特效关闭、日夜、资源重载及预览。
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/gradle_task.ps1 runClient --project-prop modelRitualPerf --project-prop modelRitualPerfSupplement --project-prop modelRitualPerfNoOffers --project-prop modelRitualPerfFx=off

# 相关 JUnit 与发布包隔离（--tests 紧跟 test，不能接在非 Test 任务后）。
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "& .\tools\gradle_task.ps1 -Task test -GradleArg @('--rerun', '--tests', '*MigrationLedgerTest', '--tests', '*ModelRitualStaticMeshesTest', 'verifyNoTestContent')"

# 迁移与模型世界回归使用各自的隔离目录。
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/gradle_task.ps1 runGameTestServer --project-prop migrationTestsOnly --project-prop gameTestDirectory=build/model-performance-migration-final
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/gradle_task.ps1 runGameTestServer --project-prop modelRitualTestsOnly --project-prop gameTestDirectory=build/model-performance-model-verify-20261204
```

也可用 `modelRitualPerfFx=low/medium/high`，默认 HIGH；默认供位全满，仅显式 `modelRitualPerfNoOffers` 留空。普通客户端不启用这些探针。

## 渲染 A/B

第一组已完成的相邻运行来自 `20261204-100011-runClient.log`（开）与 `20261204-100438-runClient.log`（关），每个模型阶段所有采样帧均达到表内的实际提交数：

| 场景 / 放置与实际提交 | 缓存关 P50 / P95 / P99，ms | 缓存开 P50 / P95 / P99，ms |
|---|---:|---:|
| 空场 0/0 | 0.311 / 0.483 / 0.704 | 0.311 / 0.495 / 0.778 |
| 镇魂 1/1 | 0.557 / 0.796 / 1.516 | 0.409 / 0.653 / 1.359 |
| 镇魂 10/10 | 2.490 / 3.402 / 4.365 | 0.843 / 1.320 / 2.206 |
| 镇魂 50/50 | 11.359 / 12.929 / 15.069 | 3.727 / 5.395 / 6.766 |
| 镇魂 100/100 | 22.600 / 25.750 / 29.900 | 10.327 / 12.764 / 16.577 |
| 混合 4/4，180° | 1.568 / 2.289 / 3.270 | 0.974 / 1.862 / 3.078 |
| 混合 4/4，90° | 1.568 / 2.289 / 3.465 | 0.967 / 1.510 / 2.961 |

此组旧探针的缓存增量包含预热，不能用它计算每采样帧命中/绘制数量；帧时和实际模型提交数不受该计数问题影响。收尾时已将缓存增量对齐到首个/最后一个被采样帧，累计上传与清理次数单列，再运行同场景复测。

复测缓存开启日志 `20261204-104333-runClient.log`：100 座全部提交，P50/P95/P99=10.266/12.891/16.012 ms；10 座阶段 14,011 帧，对应 140,110 次缓存命中/缓存绘制、0 次采样期上传。镇魂各阶段合用一个 275,184 B 网格；加入混合模型后缓存共 3 项、1,243,476 B。100 座并非每个主体都命中缓存：雾带安全回退仍会执行原逐顶点路径。

复测配对日志为 `20261204-104333-runClient.log`（开）与 `20261204-104747-runClient.log`（关），采样窗口及供位/特效条件相同，所有模型帧再次全部提交：

| 场景 / 实际提交 | 缓存关 P50 / P95 / P99，ms | 缓存开 P50 / P95 / P99，ms | P95 降幅 |
|---|---:|---:|---:|
| 空场 0 | 0.292 / 0.413 / 0.669 | 0.291 / 0.464 / 0.822 | — |
| 旧阵 10（模型入口计数 0） | 1.097 / 1.574 / 2.353 | 1.093 / 1.596 / 2.243 | — |
| 镇魂 1 | 0.514 / 0.757 / 1.480 | 0.371 / 0.532 / 0.951 | 29.7% |
| 镇魂 10 | 2.347 / 3.280 / 4.072 | 0.799 / 1.123 / 1.790 | 65.8% |
| 镇魂 50 | 11.427 / 13.338 / 17.625 | 3.532 / 4.778 / 6.003 | 64.2% |
| 镇魂 100 | 22.703 / 25.247 / 29.406 | 10.266 / 12.891 / 16.012 | 48.9% |
| 混合 4，180° | 1.465 / 2.360 / 3.272 | 0.918 / 1.588 / 2.610 | 32.7% |
| 混合 4，90° | 1.630 / 3.130 / 4.258 | 0.883 / 1.270 / 2.580 | 59.4% |

两组 100 座的 P95 降幅约 49–50%，50 座约 58–64%。混合 180° 两轮降幅约 19–33%，90° 约 34–59%，小场景与尾帧波动较大，不用其中最好值作承诺。空场复测 P95 自身相差约 0.05 ms，旧阵相差约 0.02 ms，作为桌面/运行间噪声参照。

服务端不呈同幅度收益。复测部分 MSPT 如下，全部阶段的原始值另存 `after/comparison.json`：

| 场景 | 缓存关 MSPT P50 / P95 / P99，ms | 缓存开 MSPT P50 / P95 / P99，ms |
|---|---:|---:|
| 镇魂 50 | 1.694 / 3.824 / 14.399 | 1.788 / 9.376 / 12.444 |
| 镇魂 100 | 3.129 / 5.489 / 26.314 | 3.422 / 6.388 / 27.236 |
| 混合 4，180° | 2.680 / 3.656 / 5.923 | 2.937 / 4.205 / 5.234 |

缓存关闭组的 hits/uploads/draws、bytes/entries 全为 0；开启组预热后复用已有网格。GPU 缓存的代价是独立缓冲绘制及状态切换，并不保证减少 draw calls；这里证明的是同场景整体帧时和静态顶点复用的改善。

## 光照、资源重载与预览

`20261204-105801-runClient.log` 完成五个补充阶段，并产生 `RITUAL_PERF PASS stages=5 staticMeshes=true offers=false fxQuality=OFF` 标记。空供位日间/夜间均保持 4/4 实际提交；夜间截图中的主体随光照变暗，透明水面及轮廓仍在。主 A/B 的满供位/HIGH 截图保留实际供物及忘川缺灯柱，缓存开关两侧主体形态一致。

真实资源重载记录 `clears=2->3 releasedBytes/entries=1243476/3 uploads=3->5`；旧三项缓冲全部关闭，重载结束前可见网格已重新上传。后续 `mixedReload` 采样继续全部提交 4 座，未使用已释放的旧缓冲。缓存常驻两项与重载前的三项不同，允许此前场景遗留但当前未使用的键不再上传，不要求历史项数相同。

最初补充探针误将“reload future 完成时缓存仍为空”当作通过条件；Minecraft 加载遮罩淡出期间已经能渲染世界并重建缓存。验收改为检查实际释放量和后续上传，同时增加最终完成标记的 Gradle 守卫。首轮失败日志继续保留，不以其 Gradle 零退出码宣告整轮通过。`105801` 这轮的重载阶段尚累计了上一阶段的 tick 样本（480 个），不采用其重载 MSPT；收尾统一在每个采样阶段开始清空 tick 样本，并完成以下复验。

10 座打包预览全部提交，采样期 cache hits/uploads/draws 均为 0，保留原预览路径；P50/P95/P99 为 3.552/4.505/5.620 ms，不能与世界模型阶段直接比价。已逐图核对两组混合场景、夜间、重载后和预览原始截图；它们是选定场景的视觉检查，不是全部动画/特效的逐帧等价证明。

最终补充日志 `20261204-112617-runClient.log` 经完成标记守卫通过，退出码 0，耗时约 2 分 38 秒。每阶段仍为预热 12 秒、采样 12 秒；全部采样帧均达到预期提交数，五个阶段各有 240 个 tick，确认重载统计已隔离。

| 阶段 / 实际提交 | 采样帧数 | 帧时 P50 / P95 / P99，ms | MSPT P50 / P95 / P99，ms |
|---|---:|---:|---:|
| 镇魂 1 | 27,304 | 0.378 / 0.712 / 1.280 | 1.399 / 2.138 / 2.952 |
| 混合日间 4 | 13,056 | 0.812 / 1.420 / 1.872 | 1.385 / 2.894 / 4.528 |
| 混合夜间 4 | 13,053 | 0.829 / 1.339 / 1.898 | 1.289 / 2.018 / 2.530 |
| 重载后 4 | 13,262 | 0.806 / 1.358 / 1.887 | 1.233 / 2.106 / 2.604 |
| 打包预览 10 | 2,983 | 3.857 / 5.077 / 6.239 | 1.256 / 1.943 / 2.670 |

最终重载再次释放 1,243,476 B / 3 项旧缓存，累计上传 3→5；重载后采样期命中/绘制均为 26,524 次、上传 0，常驻 968,292 B / 2 项。预览期仍为 0 命中/上传/缓存绘制。最终混合、夜间、重载和预览截图与完成标记、日志、账本副本及 SHA-256 清单封存于 `after/final-supplement/`，已复核重载和预览画面。

## 持久化与恢复

修改前真实展开基线见 [baseline.md](baseline.md)：T5 首样本 1099.912 ms，后续 T5 462.588 ms，T1 300.717 ms，均命中 4/4 供位。展开测量直接调用玩家使用新核心的事务，不把批量建场 `setupMs` 当作展开耗时。

新核心保留原核心快照，不再保存中间凭证；空 outbox 仅保存受影响已加载区块，等待写入、flush 和磁盘读回核验，从 RESTORED 直接 COMPLETED。有掉落发布保留全世界/实体保存及不确定时冻结的语义。终态收缩保留身份、回执坐标和飞行物 UUID，未完成/FROZEN 保留完整恢复证据。

首轮补充日志 `20261204-105249-runClient.log` 的真实展开结果为 T5 首样本 420.578 ms、后续 T5 121.940 ms、T1 74.382 ms，供位射线均为 4/4。该轮随后在资源重载探针的断言处停止，不能当作整轮客户端验收通过；已完成的展开及已落盘账本数据单列保留。

随后整轮通过的 `20261204-105801-runClient.log` 再次测得 T5 首样本 546.879 ms、后续 T5 120.127 ms、T1 90.835 ms，供位射线仍均为 4/4。两轮后测的热 T5 约 120–122 ms，相比基线的 462.588 ms 下降约 74%；首样本和 T1 的波动照录，不只采用最快样本。

最终 `20261204-112617-runClient.log` 测得 T5 首样本 456.870 ms、后续 T5 202.074 ms、T1 112.004 ms，供位射线均为 4/4。计入此次较慢热样本，后测热 T5 的实测范围为 120–202 ms，相比单次基线热样本下降约 56–74%。本轮 `expand.blocksAndBind`、快照和区块保存等阶段均比前两轮热样本更慢；保留完整日志，不将差异归因于未经测量的因素，也不把 120 ms 当作稳定保证。

相同的三条完成记录（T5/T5/T1）从磁盘核对：修改前账本压缩后 41,938 B、原始 NBT 651,886 B；收缩后为 7,390 B / 40,887 B。Version 仍为 1，三个记录均为 COMPLETED，回执坐标数量仍为 1,136 / 1,136 / 42；收缩后不含原全量库存/方块快照，回执值均为空 compound。结构化核对结果为 `after/ledger-summary.json`，对应账本副本保存在 baseline 与 `after/first-supplement/`。压缩大小下降约 82%，原始 NBT 下降约 94%；完成记录仍按历史数量积累，这不等于全账本总大小永远固定。

修改前后测的是同一真实事务，供物均在计时结束后填入；后测的空供位/特效 OFF 用于额外客户端覆盖，不能将它的帧时与主 A/B 的满供位/HIGH 直接比较。展开仅有少量冷/热样本，不提供 P95 或跨机器收益承诺。后测阶段日志不再出现 `fresh.sealWorld` / `persist.levelSave`，仍逐次记录 `persist.targetChunks`、flush 与 readVerify；有掉落的维度保存路径另由故障边界 GameTest 验证。

单测覆盖旧终态收缩、未完成无尽藏快照、光照/overlay/状态缓存键、静态资格、LRU 释放、有限灯坛包络及完整模型进入雾带时的回退。世界测试另检查普通灵力、40 亿无尽藏库存与组件、重复凭证、发布中断和恢复；收尾补上完成记录从真实账本重载后的核心/水晶回执访问与防重放断言。

## 最终自动回归

| 检查 | 结果 | `build/agent-logs/` 日志 |
|---|---|---|
| 相关 JUnit（账本与静态缓存，各 5 项） | 10/10，通过；`--rerun` 强制重跑 | `20261204-112527-test.log` |
| `verifyNoTestContent` | 通过，发布 JAR 不含测试内容 | 同上 |
| 迁移 GameTest | 37/37 required 通过 | `20261204-110051-runGameTestServer.log` |
| 梦渡夹具专项 | 7/7 required 通过 | `20261204-110812-runGameTestServer.log` |
| 完整模型 GameTest（含玩家安全与新核心恢复） | 222/222 required 通过 | `20261204-111753-runGameTestServer.log` |

以上运行退出码均为 0；保留日志、`.log.exit` 和相关 JUnit XML 的副本于 `after/verification/`。完整回归耗时约 6 分 57 秒，测试阶段约 6.449 分钟。

完整回归的 ERROR 记录只有隔离目录首启缺少 `server.properties`，以及 `rollbackAndRetry` 主动注入的 `injected safety rollback`；后者随后验证原核心恢复、重试成功和玩家安全，不是未处理的真实迁移失败。未出现 GameTest 断言失败。

上一轮 `20261204-110130-runGameTestServer.log` 为 221/222，唯一失败是 `yumewatari_unloaded_owner`：同步 `getChunk` 的临时 ticket 不能覆盖延迟断言，导致被测零件自身区块卸载，取不到原 BE，不能据此判断生产清理逻辑误删。夹具现在只给零件所在区块添加 FULL 保活 ticket，延迟断言仍确认相邻 owner 区块未被加载；完成后 `finally` 释放 ticket。修正后专项及完整回归均通过，未修改生产清理逻辑。原失败日志和退出码 1 同样保留，不以专项通过代替全量复验。

附加只读资产检查：`python tools/check_model_ritual_baseline.py` 通过（171 份冻结资产未变，11 项既有 GUI-only 修订已核验，1,130 项新增资产）；`python tools/model_ritual_items.py --check` 通过（62 模型变体、30 配方、1 种共享物品）。这些检查不生成或改写模型、贴图和配方。

收尾执行 `openspec validate optimize-model-ritual-performance --strict --no-interactive` 通过；本变更涉及的已跟踪源码经 `git diff --check` 通过，新增源码和变更文档另查 UTF-8 无 BOM、末尾换行与空白均通过。最终补充的八份封存证据已按清单逐份复核 SHA-256。保留用户既有的技能、工作约定、设计目录等其他工作区修改；本变更 15/15 任务完成，尚未提交或归档。

## 证据与限制

原始修改前记录保存在 `build/model-ritual-performance-evidence/baseline/`；本轮复测、截图和验证日志保存在 `build/model-ritual-performance-evidence/after/`。这些是本机 build 产物，仓库内的本报告保留命令、结果及可定位日志名。`build/agent-logs/` 内各运行的同名 `.exit` 提供退出码。

已检查的客户端日志中仅有基线同样存在的 `sounds/bgm/NOTICE.txt` 非法资源路径错误，没有新增渲染异常。故障注入 GameTest 的预期异常需结合 required 测试通过数判读，不能把它们当作生产故障或忽略真实失败。

本轮只覆盖这台机器、原生开发渲染管线和选定模型/阶级。没有验证第三方 shader/渲染模组、其他 GPU、全部 62 份布局的逐动画视觉验收、真实掉电/fsync 保证、长期账本增长或所有特效的视锥边缘；对这些不作兼容性/性能承诺。缓存仍按 64 MiB 上限逐出，旋转/缩放、雾带、透明水面、动态骨骼、预览及特殊缓冲保留原路径。MSPT 与尾帧受建场、GC、集成服务端和桌面调度影响，不以渲染收益推断服务器 tick 同比例改善。

用户原有 `gradle.properties` 修改保持原始 SHA-256 `fd0aa01e78e2762995347aa59047b5e1c2c84563515b1329816d8d31b39026ee`。不修改正式布局、模型/图集、碰撞、配方或玩家存档。

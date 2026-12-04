# 修改前基线（2026-12-04）

基线在新增静态 GPU 缓存、有限灯坛裁剪与本轮事务修订前采集。采集时工作区已有改动，逐文件 SHA-256 和补丁快照保存在 `build/model-ritual-performance-evidence/baseline/initial-state.json` 与 `initial.patch`；原始日志及 `.exit` 文件一并保存在该目录。

## 环境与命令

- Windows 11、JDK 21.0.12、NVIDIA GeForce RTX 4060。
- 独立 `build/model-ritual-perf` 客户端，1920×1080，视距/模拟距离 12、FOV 95、关闭 VSync、260 FPS sentinel。
- 展开及帧时命令：`tools/gradle_task.ps1 runClient --project-prop modelRitualPerf`。
- 展开细分及 T1/T5、供位射线探针：`tools/gradle_task.ps1 runClient --project-prop modelRitualPerf --project-prop modelRitualPerfSupplement`。

## 原始结果

帧时来自同一轮独立平地客户端，探针记录实际提交数；100 座样本全部帧均提交 100 座。

| 场景 | 放置/实际提交 | 帧时 P50 / P95 / P99 | MSPT P50 / P95 / P99 |
|---|---:|---:|---:|
| 空场 | 0 / 0 | 0.317 / 0.478 / 0.714 ms | 1.424 / 2.411 / 3.154 ms |
| 镇魂 T5 | 1 / 1 | 0.539 / 0.755 / 1.470 ms | 1.392 / 2.172 / 3.245 ms |
| 镇魂 T5 | 10 / 10 | 2.318 / 3.292 / 4.168 ms | 1.539 / 3.697 / 4.234 ms |
| 镇魂 T5 | 50 / 50 | 11.116 / 13.403 / 16.381 ms | 2.110 / 5.435 / 15.352 ms |
| 镇魂 T5 | 100 / 100 | 21.830 / 24.839 / 29.261 ms | 3.412 / 7.940 / 29.528 ms |

真实新核心展开探针记录：T5 首样本 1099.9 ms（含首次区块/光照等冷态成本），后续 T5 462.6 ms，T1 300.7 ms；四个供位射线命中均为 4/4。原始阶段日志显示新核心路径仍做了 `fresh.sealWorld` 全维度存盘，且目标后还有发布阶段及第二次维度保存。本表仅作这台机器与该场景的基线，不代表跨设备性能承诺。

## 日志

- `build/agent-logs/20261204-091917-runClient.log`
- `build/agent-logs/20261204-092338-runClient.log`
- 封存副本：`build/model-ritual-performance-evidence/baseline/`

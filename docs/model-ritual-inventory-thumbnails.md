# 模型仪式 GUI 缩略图

2026-12-04：现有 62 个仪式阶级全部接入 64×64 透明缩略图。创造栏、背包、快捷栏、JEI 使用每项固定 2 面的模型；其余显示场景继续使用原 OBJ。原来 45 项首屏合计 94,901 面，现在为 90 面。

物品 JSON 保持原路径，通过 `neoforge:separate_transforms` 的 `base` 保存原三维定义，只有 `perspectives.gui` 使用 `gensokyou:item/model_ritual_thumbnail`。共用物品的 layout 组件及旧物品 ID 均沿用既有模型路径。缩略图在导出时离线生成，运行时不进行截图或模型投影。

## 工具与接入

- 公共入口：`design/_model_ritual_inventory.py::export_inventory(name, base, obj_text, atlas, assets, check, writer=...)`。图集可为路径或实际运行 PNG bytes。共享导出器传自己的 writer，保留 `--dry-run` 契约。
- 独立导出器及共用导出器均已接入；18 个仪式导出器覆盖全部 62 阶。目标导出器的 `--check` 同时核对 PNG 和物品 JSON。
- 全库生成/拼图：`python tools/model_ritual_thumbnails.py --montage`。拼图默认在 `build/model-ritual-thumbnails/montage.png`；`--only <layout> ...` 限定阶级。
- 只读核对：`python tools/model_ritual_thumbnails.py --check`。PNG 比较原始字节，JSON 仅归一化换行。与 `--montage` 不能合用。
- 规范入口：`.opencode/skills/model-ritual-code-dev/SKILL.md` 的「GUI 缩略图」，并已链接共享内容接线、导出与验收参考。

## 验证记录

- 全库缩略图重烘焙核对通过；12 项 Python 回归通过，覆盖全阶/面数/图像尺寸与留白、深度遮挡、无写入检查、dry-run、冻结三维定义与基线保护。
- 18 个仪式的运行导出器 `--check` 通过；最后复核共享 writer 路径的造化六阶也通过。
- 改动前保存的 708 份运行网格、layout、原图集及配方哈希全部保持一致。没有修改原冻结快照或 layout 指纹。
- 旧基线中 9 个直接 OBJ 物品定义改成 GUI wrapper，2 个旧导出器接入缩略图：基线兼容检查仅接受原始 OBJ 定义完整保留的标准 wrapper 和两个明确的脚本版本；157 个其他冻结文件保持一致。
- 隔离客户端核对所有 62 阶 GUI 恰两面、纹理身份正确；所有非 GUI 场景保留三维几何；逐阶比较供物 FIXED 包围盒与原 OBJ 的变换结果，通过。
- 创造栏首/末屏已截图并打开检查。打包检查通过，成品包含 62 张 PNG 和共用平面模型，排除客户端验收代码。

客户端命令（Windows，按仓库约定经 wrapper）：

```powershell
.\tools\gradle_task.ps1 runClient verifyNoTestContent -PmodelRitualInventoryPreview
```

最终日志：`build/agent-logs/20261204-004604-runClient.log`。
运行报告：`build/model-ritual-inventory-preview/ritual-inventory-report.json`。
截图：同目录 `screenshots/creative-first-page.png` 与 `creative-last-page.png`。

## 本机绘制成本对照

GPU：NVIDIA GeForce RTX 4060 Laptop GPU/PCIe/SSE2；1600×900，实际 GUI 缩放 3，关闭 VSync。客户端在同一进程内以原 OBJ→缩略图→缩略图→原 OBJ 顺序测量同一批 45 个图标；每档预热 180 帧，再取 360 个样本。每个物品沿用 GUI 的逐项提交/flush，计时含模型选择和缓冲提交。

| 档次 | 中位绘制提交耗时 | P95 |
|---|---:|---:|
| 原 OBJ，第 1 档 | 17.6720 ms | 29.5871 ms |
| 缩略图，第 2 档 | 1.0533 ms | 1.4503 ms |
| 缩略图，第 3 档 | 1.0144 ms | 1.3451 ms |
| 原 OBJ，第 4 档 | 17.2478 ms | 21.5933 ms |

这里测量的是 45 项 GUI 绘制提交的耗时，不能换算为整帧 FPS，也不代表世界仪式渲染性能。首次对照同样显示明显下降：原 OBJ P95 18.65～20.21 ms，缩略图 1.30～1.32 ms。

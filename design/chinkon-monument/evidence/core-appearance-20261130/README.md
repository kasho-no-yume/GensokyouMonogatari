# 2026-11-30 收缩核心外观证据

- 客户端运行：`build/agent-logs/20261130-004135-runClient.log`。
- 命令：`.\tools\gradle_task.ps1 runClient -PchinkonMonumentPreview`，隔离存档 `build/chinkon-monument-preview`。
- `model-ritual-t1-preview.png` ～ `model-ritual-t5-preview.png`：真实未展开模型包近景。各阶原仪式核心底座与休眠晶体正常显示，整个碑的原比例半透明投影仍叠加显示；并非缩小展开后的碑。已逐张打开检查。
- `model-ritual-t4-monument.png`：补齐 T4 展开态稳定全景，画面可见完整主体；已打开检查同场景截图。
- `model-ritual-t5-executed-gui.png`：原 GUI 镇魂后，缓存为零。服务端对五阶均断言 `cache=0 books=3`，随后原 GUI 迁移与迁移包回放全部通过。已打开检查。
- 完整服务端回归：`build/agent-logs/20261130-003353-runGameTestServer.log`，60/60 required tests 通过。
- 这些截图及单座限帧样本用于功能/外观核查，不是多实例性能测试。

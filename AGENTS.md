# Gensokyou — Agent 工作约定

## 构建与运行

- **任何 Gradle 调用必须经 wrapper**：Windows 用 `tools/gradle_task.ps1`；Linux/WSL 用 `bash tools/gradle_task.sh`。禁止裸跑 `gradlew`，包括客户端、服务端和 GameTest。
- 示例：`.\tools\gradle_task.ps1 compileJava`；`.\tools\gradle_task.ps1 runClient -NoWait`；`.\tools\gradle_task.ps1 runServer -TimeoutSec 180`。
- 筛输出用 wrapper 的 `-Filter 'error:|BUILD'`。不要把运行中的构建接到 `Out-String`、`Select-Object -First/-Last` 或重定向后再读；会吞输出或提前终止构建。
- 退出码 124 表示等待超时，构建仍在后台；依据打印的 `build/agent-logs/` 日志续查，不重复启动。禁止用 `Start-Process`、`start /b` 或 VBS 替换 wrapper。
- WMI/句柄原理与故障排查仅按需查 [工具背景](docs/agent-tooling-notes.md)，不作为日常开工必读。

## build 临时产物

- **谁生成，谁登记。** 新的临时文件按任务收在 `build/agent-temp/<任务>/`。生成产物的 agent 收尾时执行 `python tools/clean_build.py --mark true build/agent-temp/<任务>`，统一写入本地 `build/.cleanup-flags.json`。已有固定输出路径的工具按实际产物登记；可一次传多个路径。每个测试世界、截图批次各算一份，Gradle 日志传 wrapper 打印的 `.log` 路径（连同 `.log.exit` 算一份）。
- **允许把 `true` 改为 `false`**：复测要读的存档、待交付证据等用 `python tools/clean_build.py --mark false build/<产物>` 保护。后续登记 `true` 会保留已有的 `false`。JSON 键是相对 `build/` 的路径；同一目录树只登记一个层级，混放时分别登记可独立清理的子项。
- **统一清理**：收尾时用 `python tools/clean_build.py` 预览（`--verbose` 列明细），核对后用 `python tools/clean_build.py --apply` 清理。仅清理标记为 `true` 且整份产物（含子目录和文件）连续 **72 小时无更新**的项。`false`、未登记项和未结束的构建日志保留。日常清理禁止整删 `build/` 或用 Gradle `clean` 代替。
- `python tools/clean_build.py --init` 仅在首次接入时执行一次：已有临时产物全部登记为 `true`，核对并保护要留的内容后，首次清理同样遵守 72 小时规则。Gradle 管理的编译输出、缓存及 `build/libs/` 由构建流程管理。

## 编辑与大资源

- 用编辑工具改源码；脚本化修改用 Python 并显式 `encoding='utf-8'`。禁止用 PowerShell `Get-Content` / `Set-Content` 往返改 `.java`、`.py`、`.md`，避免 GBK 乱码和 Java BOM。
- `tools/*.ps1` 保持纯 ASCII；确需中文则用 UTF-8 with BOM。此例外不适用于 Java 源码。
- **禁止整读/整文件搜索 `preview/data/*.json`**。这是 MB 级回归基准；核对时只抽指定成员/tick，验证用 `.\tools\gradle_task.ps1 checkDanmakuPreview`。
- 弹幕设计源在 `src/main/java/com/bitsson/gensokyou/danmaku/program/content/<owner>Programs.java` 与 `docs/danmaku-program/`；预览契约见 `preview/README.md`。普通小型仪式定义、lang/config JSON 可正常读取。

## 设计表达

- 制定或修改仪式物品合成配方时，遵循[仪式合成规范](docs/ritual-crafting-guidelines.md)；正式成本以 `tools/data/ritual_workbench_costs.json` 为唯一来源，核对居中布局、阶段获取链与严格空核心升阶输入。
- 设计说明、UI 原型与玩家可见文案使用正向、直接、面向体验的表达，优先描述目标、操作、反馈和状态。
- 除用户明确要求边界说明，或技术规格必须精确定义行为外，避免防御式免责声明、排除句和自我辩解式描述；避免“这是 X，不会 Y”“不会……”“并非……”“不影响……”等对照句式。
- 删除说明性文字后，优先把空间用于实际内容：拉长列表、加宽面板与控件、扩大有效操作区并强化视觉层级。

## 模型仪式与读取范围

- 仅做模型外形/动画设计：用 `model-ritual-design`，仅读 `docs/model-ritual-design-briefs.md` 的使用说明、共通硬约束与目标仪式一行；不预读源码、旧 pattern、完整 spec 或其他仪式设计。表内已有模型源的仪式转目标交接续接，不重复建模。
- 模型生成工具按 `model-ritual-design` 内联速查与其按需工具参考使用；`design/_bbmodel_kit.py`、`design/_mesh_winding.py` 可导入执行，不作为开工预读。仅在必需接口缺失/不符或具体报错时定位相关函数，不连续分页通读实现。
- 从零新增模型仪式或业务尚未实现：用 `model-ritual-code-dev`；已有模型且业务已实现：用 `model-ritual-integration`。新仪式不要求旧多方块/旧 pattern，行为与模型按新玩法开发。
- 开发接入或续接时，优先读目标的 `design/<目录>/integration-status.md`（若有），再定位当前待办涉及的源码；缺少事实时只补目标设计交接的对应小节。各 skill 的参考页按触发条件读取，不递归通读整套手册、spec、旧 change 或设计目录。
- 不整读大型 `.bbmodel`、运行布局/网格或历史交付日志来熟悉项目；先用字段摘要、导出器 `--check`、符号定位。相关源代码和必要验证仍须按改动范围核实。
- 模型祭品台选中框统一为**每供位一个覆盖底座、立柱、托盘的完整长方体**，跨格不切分；从台体模型导出到独立客户端资源，禁止用多个格内盒拼选中框或混入供物浮动空间。具体契约与检查见 [祭品台完整选中框](.opencode/skills/model-ritual-integration/references/export-and-slots.md#祭品台完整选中框)。

## 本机

- JDK 21 路径不写进仓库：各机器在用户级 `~/.gradle/gradle.properties` 里用 `org.gradle.java.home` 指向本机的 JDK 21 目录（本机为 `C:/jdk21`）。
- Mojang libraries 镜像配置见 `build.gradle` 的 `afterEvaluate`；构建日志在 `build/agent-logs/`。

# Acceptance record

## 归档说明（2026-12-14）

本记录保留双页签设计和本地演练的验收过程。正式入口与共享草稿见[真实仪式接入验收](../2026-12-12-bind-doll-terminal-to-ritual-state/acceptance.md)，任务执行与暂停见[运行验收](../2026-12-13-enable-doll-runtime-and-remote-movement/acceptance.md)。[终端主规格](../../../specs/doll-terminal-ui/spec.md)将固定样本和本地演练限定在开发预览。截图随本地归档保存。

归档复查通过 `*Doll*Test` 共 49 项测试，日志为 `build/agent-logs/20261214-091354-test.log`。

## 固定布局：1920×1080 全屏、GUI 缩放 2

当前验收图：[自动缩放操形页](screenshots/fullscreen-auto-editor.png) · [自动缩放任务页](screenshots/fullscreen-auto-tasks.png)。1920×1080 自动（逻辑 480×270）、缩放 2（逻辑 960×540），以及 1280×800 缩放 3（逻辑 427×267）均跑通完整输入探针；各捕获 2 张，零业务提交。自动与缩放 2 的两页全帧逐像素对照分别有 99.73%、99.91% 的像素完全相同。日志时间戳：161656、161823、161948。以下缩放 1 与小窗口折叠截图属更改前记录。

## 本轮交互迁移

对照目标是当前默认原型；同尺寸网页实拍：[操形](screenshots/web-editor-1920x1080.png) · [任务](screenshots/web-tasks-1920x1080.png)。Chrome 视口 1920×1080，DPR 1，中文，默认示例，操形页点击全览，任务页保持「给南台供物」选中。游戏窗口外围按设计显示游戏场景。

| 页面 | 游戏实拍 | 同尺寸网页 |
|---|---|---|
| 操形 | [客户端](screenshots/native-editor-1920x1080.png) | [网页](screenshots/web-editor-1920x1080.png) |
| 任务 | [客户端](screenshots/native-tasks-1920x1080.png) | [网页](screenshots/web-tasks-1920x1080.png) |

- **主尺寸实机通过**：`build/agent-logs/20261211-154332-runClient.log`，中文、1920×1080 framebuffer＝逻辑尺寸、GUI 缩放 1。实际输入通过分类/搜索、加卡/撤销、拖动已连接节点、指针缩放、连接/撤销及各状态下渲染端点检查；任务搜索/筛选、从有效图创建、启动、暂停。`PASS captures=2 submissions=0 inputs=true localTasks=create/start/pause`。
- **视觉核对**：两页终端、顶栏、三栏和舞台已恢复主尺寸，操形示例包含 5 节点 5 条线，任务页含 9 行和 16 个核心。原生字体、控件描边与浏览器不同，执行反馈及本地演练标记有意保留。无真实任务提交或库存效果。
- **小窗口**：[三种尺寸双页实拍](screenshots/native-compact.png)。640×360/16 人形、480×270/32 人形、320×240/64 人形；各获得两张截图，检查基本显示，未在这些尺寸执行全套输入探针。紧凑全览会缩小节点文字，编辑时需放大。
- **回归**：`test --tests *Doll*Test` 31 项通过，包括 v1 导入、移动节点保边、替换来源与撤销、满核按入队次序分派、停止出队及继续。57 项导出素材和切片元数据一致；语言审计、OpenSpec 严格校验通过。
- **入口范围**：实拍通过客户端预览加载与核心编排入口共用的 `DollEditorScreen`，真实核心入口已核对接线；未在存档内摆阵并从核心菜单手动打开。图、任务和运行状态驻留在本次会话，关闭后清除。

验收以新版 `tasks.md` 为准。下方保留的是**旧顺序编辑器**的历史证据，含已废弃的禁用控件和保存派遣验收口径。

## Visual review reopened — 2026-12-11

The user rejected the current visual quality and set 1920×1080 as the primary fidelity target. Re-run visual acceptance against the default Nano Banana web prototype at that size; 640×360 and smaller are basic-display checks. The existing opt-in preview explicitly uses GUI scale 1, so primary captures must record framebuffer=1920×1080, guiScale=1, logical=1920×1080.

Current defects identified in source and the saved client captures include the 1080×680 terminal cap, overlapping frame/content regions, ornamental side frames reused behind the task center, stretched curtain parts, and low-alpha color fringes. An offline compositing experiment with the existing PNGs reproduces the colored fringes when blending is omitted and gives clean outlines with standard alpha blending. This experiment diagnoses the asset rendering path; client verification of a fix is pending.

The captures and successful functional checks below are historical evidence. Task 5.2 is reopened and section 6 tracks the visual repair. Main-size visual acceptance remains pending.

### Main-size baseline before repair

- Client log: `build/agent-logs/20261211-135131-runClient_-PdollEditorPreview_true_-PdollEditorPreviewWidth_.log`.
- Reported `framebuffer=1920x1080 guiScale=1 logical=1920x1080`; captured and opened [Editor](screenshots/baseline-1920x1080/editor.png) and [Filtered library](screenshots/baseline-1920x1080/library.png).
- A separate tasks-first run reported the same dimensions and captured/opened [Tasks](screenshots/baseline-1920x1080/tasks.png). Its log is `build/agent-logs/20261211-135351-runClient_-PdollEditorPreview_true_-PdollEditorPreviewPage_t.log`; after the capture, the shared interaction sequence attempted an editor-only flow-category click and stopped at phase 60. The probe needs a page-aware sequence for tasks-first runs.
- The capture confirms the current 1080×680 terminal cap and small text/controls inside the 1920×1080 window, plus stretched frame/curtain regions and colored fringes.
- [Offline alpha comparison](screenshots/baseline-1920x1080/alpha-comparison-offline.png) uses the same runtime PNGs for unblended and standard-alpha composites. It is a diagnostic image.
- The client interaction probe failed at phase 92: `Filtered wait card did not receive a real click`. Gradle completed successfully, but the interaction probe failed. Task 5.3 remains pending, including this large-layout search/click issue.
- Updated OpenSpec artifacts passed `openspec validate replace-doll-terminal-ui --strict` and the change-scoped `git diff --check`.

## Implemented

- Native two-page terminal with full, compact, and overlay layouts; editor controls continue using the existing v1 `steps/body` draft and submit callback.
- Task page preview uses fixed client-only demo data. Regular entry keeps unknown values as `—` and shows task/core empty states.
- Added responsive settings scrolling, compact task-pool layout, focused disabled-action tooltips, and fixed missing doll-avatar texture dimensions.
- Added a multi-state preview capture: editor, library, task list, task detail, and task directory. Preview explicitly sets GUI scale to 1 and logs framebuffer and logical dimensions.

## Screenshot index

All images are captured from the Minecraft client with GUI scale 1. The preview log reported matching framebuffer and logical dimensions.

| Framebuffer / logical size | Demo dolls | Screenshots |
|---|---:|---|
| 640×360 | 16 | [Editor](screenshots/editor-640x360.png), [Tasks](screenshots/tasks-640x360.png) |
| 480×270 | 32 | [Editor](screenshots/editor-480x270.png), [Library](screenshots/library-480x270.png), [Tasks](screenshots/tasks-480x270.png), [Details](screenshots/detail-480x270.png), [Directory](screenshots/directory-480x270.png) |
| 320×240 | 64 | [Editor](screenshots/editor-320x240.png), [Library](screenshots/library-320x240.png), [Tasks](screenshots/tasks-320x240.png), [Details](screenshots/detail-320x240.png), [Directory](screenshots/directory-320x240.png) |

## Verification

- `compileJava` passed through `tools/gradle_task.ps1`.
- `DollScoreTest` and `DollProgramTest` passed through the repository wrapper.
- English and Chinese language JSON parsed successfully.
- Preview client completed at all three sizes and captured the indexed pages/panels. No `doll_terminal` texture load failures appeared after correcting avatar resource names and dimensions.
- The preview log also contains an external Yggdrasil key-fetch failure (the endpoint returned HTML) and the existing ignored `sounds/bgm/NOTICE.txt` path warning; neither prevented the client screenshots.
- `openspec validate --strict` and final whitespace checks are recorded after the remaining live interaction acceptance below.

## Remaining acceptance

Task 5.3 remains open: the disposable client preview verifies all rendered states, but this session did not open a real ritual core in a game world or manually exercise the live entry, item-filter return, search/filter/selection clicks, and save/dispatch callbacks. The implementation still uses the existing `ClientPayloadHandler` entry and v1 payload/callback path; complete this final live interaction pass before archiving.

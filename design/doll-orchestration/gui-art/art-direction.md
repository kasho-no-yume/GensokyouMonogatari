# 月夜人形剧场 · GUI 美术资源

目标：将操形与任务页做成可操作的幻想游戏界面。以 `../full_example.png` 为完成度参考，用月夜森林、提线十字架、星盘、丝带与描金纸牌统一两页。

## 2026-12-10 · 当前 Nano Banana 资源

默认入口为 [操演终端](../gui-redesign.html)，样式在 `../gui-redesign-nano.css`。依据用户提供的 `nano banana/操形.jpeg`、`任务.jpeg` 还原彩窗、彩虹丝带、描金纸面、垂帘舞台、蝴蝶结卡片与三色状态牌。

组件统一从用户亲自清理的 **`nano banana/图集无文字.png`（1448×1086）** 裁切，导出到 `assets/nano/`。`nano_assets.py` 负责裁切、孤立透明杂点清理与动态展示框的内区透明遮罩；行动卡与存储卡各有一张直边版，从同一张卡框取相邻直边拼补，供原型独立绘制流程端口。原始 `扩散图集.png` 保留为来源记录。

共 57 项图像：50 项取自无文字图集（含两张直边版卡框）；画布纸面、星盘与五枚工作图标取自操形效果图的无字区域。每项的来源、裁切坐标、尺寸和 SHA-256 位于 `assets/nano/manifest.json`。

| 资源 | 使用位置 |
|---|---|
| `identity`、`global-state`、`stained-glass`、`header-drapery`、`tab-*` | 顶栏、状态与主页签 |
| `frame-library`、`frame-directory`、`frame-settings`、`frame-detail` | 三栏的独立九宫格装饰；丝带与折角保留在顶角 |
| `stage`、`canvas-paper`、`star-chart` | 画布立柱、帘头、纸面与星盘；装饰固定在视口 |
| `card-action`、`card-storage`、`card-value`、`start`、`end` | 图编排卡片与端点，标题和参数由界面绘制 |
| `summary-*`、`badge-*`、`button-*`、`medal-*` | 摘要、任务状态、动作与筛选 |
| `portrait-frame`、`core-tray` | 实际人形头像与核心池；内区透明以承载动态内容 |
| `glyph-*` | 效果图中的取物、存物、移动、等待、通知图标 |
| `gem-*`、`spool`、`rainbow-valance`、`search` | 同批裁出的配套资源，供后续组件扩展 |

参数线采用淡彩渐变，箭头继续表示输入、输出；流程线的渐变使用 `userSpaceOnUse`，保证纯竖线也能绘制。图形、文本、数值与交互控件分别绘制。人形、背包和物品保持项目实际像素图。

```powershell
python design/doll-orchestration/gui-art/nano_assets.py
python design/doll-orchestration/gui-art/nano_assets.py --check
```

导出依赖 Pillow、numpy、opencv-python-headless（仅用于透明区域连通分量）。拼图预览输出到 `build/doll-gui-art/nano/extracted-contact-sheet.png`。当前两页的素材已齐全。

| 当前截图 | 1440×900 | 960×640 |
|---|---|---|
| 操形 | [常规](../gui-nano-editor.png) | [紧凑](../gui-nano-editor-compact.png) |
| 任务 | [常规](../gui-nano-tasks.png) | [紧凑](../gui-nano-tasks-compact.png) |

布局、资源和运行记录见 `nano-verification.json`；覆盖两页两种尺寸、完整创建与操作入口、`file:` 直接打开。浏览器实际操作复核覆盖卡片添加、拖动、参数修改、撤销、创建、启动、暂停、继续、停止、状态筛选和任务搜索。

上一版便签材质可通过 `?art=materials` 对照；下方保留它与早期 Qwen 资源的生成记录。

### 任务页按钮与核心底板

2026-12-10 由 Kaggle 的 MiniMax H3-Image 生成两张候选，采用 `spdimdriver/genpic-h3-image-batch` 第 5 版的第二张（种子 `91246`、2048×2048、balanced）。`raw/task-skin.webp` 保留选用图的无损缩小版，`task_skin_assets.py` 裁切钴蓝底、修补描金边内的透明缺口，并导出五种按钮配色和两种核心底板。按钮仅改变珐琅色，金框由九宫格统一绘制；核心用整块青绿或暖象牙底板区分运行和空闲。

复现资源检查：`python design/doll-orchestration/gui-art/task_skin_assets.py --check`。

## 早期 Qwen 方向

- 外层：深鸢紫天鹅绒与月夜工房，金色提线从顶端垂下，周边有少量绣花与星屑。
- 主体：淡紫象牙纸，细金框及角部花饰；正文区域留出安静、明亮的阅读底色。
- 卡片：有厚度的纸牌，青瓷色行为标题、香槟色取值标题。流程线用鸢紫，容器参数用蓝，数量参数用琥珀。
- 图标：彩绘珐琅小徽章；取物、存物、移动、等待、通知分别有明确剪影。
- 主操作：深孔雀绿描金按钮；页签沿用「任务／操形」。

## 生成批次

| 请求 | 原图尺寸 | 用途 |
|---|---|---|
| `scenery` | 1536 × 1024 | 月夜森林与人形工房环境画、外层幕布 |
| `components` | 1536 × 1024 | 侧栏与画布纸底、描金框、标题带、页签与主按钮 |
| `icons` | 1024 × 1024 | 4 × 4 彩绘徽章，覆盖卡片、页签与人形 |

三张都使用现有 genpic 的 Qwen-Image-2.1 多图工作流。组件与徽章先给精确分区草稿，再用参考图约束材质与绘画风格；原始生成图、种子、提示词及裁切坐标一并保留。

生成后的组件按清单裁切。金框使用九宫格，纸底与环境画分别缩放；文字、输入框、卡片端口、连线及命中区域由原型绘制。画布纹理固定在视口，节点缩放独立处理。

## 已交付

2026-12-09 使用 genpic 同源的 `tools/genpic_client.py` 构造请求，通过现有 Qwen-Image-2.1 端点完成上述三张素材。未使用额外补图。原图位于 `raw/`；每张旁边的 JSON 保留 job ID、种子、尺寸与服务端耗时。

`assets/` 共 27 个文件：一张环境画、六个面板组件、两张九宫格金框、两张内纸底及十六枚图标。图标先去除与画布边缘连通的浅底，保留内部白色，再以预乘 alpha 缩小。纸与按钮使用 WebP，透明金框使用 PNG。

`generation.json` 的 `components` 是发给模型的目标分区，`crops` 是按实际生成边缘核定的裁切坐标。扩散生成的外框相对草稿有少量偏移，导出阶段按后者定位。

重新导出与检查：

```powershell
python design/doll-orchestration/gui-art/art_pipeline.py prepare
python design/doll-orchestration/gui-art/art_pipeline.py extract
python design/doll-orchestration/gui-art/art_pipeline.py check
```

`prepare` 只在 `build/doll-gui-art/requests/` 生成请求和分区草稿。`serve` 提供本机预览及结果落盘接口，绑定 `127.0.0.1:8794`。发图使用现有 genpic/Qwen 流程；工具本身的这些命令只做本机准备和导出。

入口为 `../gui-redesign.html`；完整剧场方向使用 `?theme=theatre` 和 `../gui-redesign-theatre.css`，默认浅纸方向的材质复用见下节。页签、对话框、任务状态与画布沿用同一份交互逻辑。图标在卡片库与节点标题中引用图片，装饰覆盖层的 `pointer-events` 为 `none`，固定纸底与缩放网格分别定位。

## 2026-12-10 · 上一版浅纸主题

保留当前三栏布局，将现有素材用于浅色纸面与局部装饰。样式入口为 `../gui-redesign-materials.css`，随默认 `puppet` 主题加载；预览仍使用 `../gui-redesign.html`。

| 现有资源 | 默认主题中的位置 |
|---|---|
| `scenery.webp` | 终端外侧的月夜环境 |
| `heading.webp` | 顶栏紫色织物 |
| `tab.webp`、`tab-active.webp` | 主页签、暖米金小标题、卡片分类、任务状态筛选 |
| `panel-paper.webp` | 三栏纸底、操作区与弹窗 |
| `panel-frame.png`、`canvas-frame.png` | 面板的九宫格细金框 |
| `canvas.webp` | 操形画布的星盘与藤花水印 |
| `canvas-paper.webp` | 运行人形的浅色展示底 |
| `primary.webp` | 创建任务与编排新任务按钮 |
| `icon-crest.webp`、`icon-quill.webp`、`icon-doll.webp`、`icon-star.webp`、`icon-repeat.webp` | 顶栏徽章、页签、摘要水印、标题装饰 |
| `note-sheet.png` | 蝴蝶结、花瓣与叠纸边的步骤便签 |
| `note-paper.webp` | 卡片库、任务列表、摘要、现场绑定、人形详情的纸面 |
| `workshop-cloth.webp` | 人形运行核心池的织纹衬底 |

纸面叠加低透明度浅色罩层；花角保持小面积，文字区域依靠明度和细边框分层。人形与物品继续引用 `workshop/` 的项目像素资源。材质固定在界面或画布视口，节点和连线沿现有相机缩放。

真实 Chrome 已完成 1440×900、960×640 两页复核及主要交互检查；便签版共 18 项素材请求均为 HTTP 200，浏览器运行错误为 0。截图位于上级目录的 `gui-materials-editor.png`、`gui-materials-editor-compact.png`、`gui-materials-tasks.png` 和 `gui-materials-tasks-compact.png`；细项见 `../gui-redesign.md` 的纹理与装饰续接记录。

便签续接使用 `../workshop-paper.png` 作为唯一新增加工源。`note_assets.py` 用原图对侧的完整纸角替换右下角笔与投影，外部蓝布通过色差透明遮罩收口；内纸与织纹分别从原图裁取。新增加工资源以浏览器原型尺寸使用，正式游戏导出时按逻辑尺寸收口。重导出：

```powershell
python design/doll-orchestration/gui-art/note_assets.py
```

参数箭头由 SVG 结构层绘制，输入向内伸到参数框，输出从返回值向外。颜色、文字提示与连线类型共同说明语义。小标题使用透明纸签背景及圆角裁切；标题底板与顶栏织物分别处理。当前截图已按便签版更新，新增资源与来源原图均保留在仓库。

## 验收

- 默认预览同时覆盖操形和任务页；主要面板、框饰、按钮与卡片图标使用真实图像资源。
- 1440 × 900、960 × 640 核对文字、留白、可见按钮与三栏边界。
- 检查点选与拖动卡片、缩放、输入、创建任务、任务筛选及详情操作。
- 本目录交付浏览器原型资源；游戏 Screen 的逻辑尺寸、字体和贴图导出随原生接入单独确定。

验收记录为 `verification.json`：100% 页面缩放、设备像素比 1，分别检查 1440 × 900 与 960 × 640 的两页。浏览器实际鼠标事件覆盖卡片点选、拖入、移动、撤销/重做、参数编辑、连接端口、缩放/全览、创建/启动/暂停/继续/停止、任务筛选、只读定位与返回草稿；同时验证双击 HTML 的 `file:` 资源加载。页面无横纵溢出，画布滚动偏移为 0，全部资源存在，运行异常为 0。截图保存在上级目录的 `gui-theatre-*.png`。

2026-12-09 续接完成最终间距与 favicon 的收尾复验。进一步收紧紧凑尺寸的分隔线、阶级行和命名输入间距，两种尺寸均可在首屏完整查看复杂度、每轮最多耗灵、预估组成入口与创建按钮；设置区滚动量为 0。预估组成对话框实际点开通过，四张截图已按最终样式刷新。真实 Chrome 与专用截图浏览器复验均无运行异常和资源请求失败，`file:` 入口及 128 × 128 favicon 加载通过；对应结果记入 `verification.json` 的 `followup`。

生成阶段曾临时将现有端点 `sfhy5bkcvvsojm` 的 `max workers` 从 0 调为 1，三个任务完成后已恢复 0；当时读回 `min=0`、`max=0`、空 worker 列表。实际账单未在该阶段统计。

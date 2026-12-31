# 符卡预览站

当前提供静态基准、第一人称交互试玩、合成多人诊断与记录回放／检查点分支。启动、控制、人机交接与 AI 视觉桥见
[试玩指南](../docs/danmaku-program/playtest-runtime.md)。原有 `?card=rumia:1` 继续打开静态基准；
`?mode=playtest&card=rumia:1` 进入动态试玩。

露米娅五卡重设计见 [谱面 v6](../docs/danmaku-program/rumia-score.md)。
可直接打开 `index.html?card=rumia:1`（到 `rumia:5`）；左上说明随真实投影一同导出，
关键拍点按钮会跳转并暂停。`python tools/check_rumia_score.py` 核对导出中的实际出生时刻/数量及拒绝事件。

把**真实 runtime 算出来的客户端渲染投影**导成一个静态站，用来在不开游戏的情况下看符卡的整体表现。

```
Java 跑一遍卡（真 runtime + 真 wire + 真 replica）
        ↓  逐 tick 读 renderView
preview/data/<owner>_<index>.json   ← 入库基准
        ↓
preview/  静态站（three.js，零构建）
```

## 使用范围

- **同源呈现**：位置、朝向、明暗、粗细、隐藏态、预警、激光长度，
  全部来自 `ProgramRenderView.Snapshot`，前端只画字段，不重算任何语义。
- **静态基准**：固定 BOSS 与木桩，适合观察阵形、机位与时间曲线。`aimed` 弹收束到固定瞄准点。
- **交互试玩**：正式 Java 程序采样真实移动的合成玩家，提供同源几何接触反馈；运动校准适用开阔空域。
- **呈现覆盖**：弹体、预警、激光、引导与公告板；BOSS 模型遮挡、音频、光照和专属屏幕演出继续实机核对。

## 用

```powershell
# 1. 正式程序有更新时按注册表重导；使用已有基准可直接起站
.\tools\gradle_task.ps1 exportDanmakuPreview

# 只重导一张
.\tools\gradle_task.ps1 exportDanmakuPreview --project-prop preview.only=big_fairy:3

# 2. 起站（仓库根为根目录，贴图直接读 assets，不复制）
python tools\danmaku_preview.py
# → http://127.0.0.1:8787/preview/index.html
```

交互启动：

```powershell
.\tools\gradle_task.ps1 runDanmakuPlaytest -NoWait
# 等 wrapper 日志显示 Connection descriptor 后启动代理
python tools\danmaku_preview.py --playtest
# http://127.0.0.1:8787/preview/index.html?mode=playtest&card=rumia:1
```

点击“人工接管”后用 WASD、空格/E、Shift/Q、Ctrl 与鼠标操作；“归还 AI”建立新观察。
“合成玩家”可选 1／2／5 人，“BOSS 测试轨迹”可选静止或左右往返。切换这两项会封存旧运行并重开。示例：`?mode=playtest&card=rumia:1&players=5&bossPath=SWAY_160_V1`。主玩家使用键鼠或 AI，其余身体由脚本控制。调试接口支持联合输入；详见[合成多人指南](../docs/danmaku-program/playtest-runtime.md#合成多人和移动球心)。
AI 通过 `window.__playtest.capture()/step()` 分步操作，采图和模型思考期间仿真保持在原边界。
`referenceStep({version:1,kind:'local_2m'})` / `visible_reactive` 使用 `VISIBLE_ASSIST` 的实际可见采样；`personal_only` 使用经定义 hash 绑定的来源审阅，角色为 `DIAGNOSTIC`。候选评分、首次离区和公共/个人/未知来源计数随运行保存。
诊断角色提供只读自由相机与真实判定叠层。“封存并回放”打开逐 tick 只读投影，可单步、变速、校验固定输入并从检查点建立复盘分支。直接链接为 `?mode=replay&run=<运行 UUID>`；历史 M1/M2 记录展示原有观察与 PNG 覆盖。
接触事件可直接打开 `?mode=replay&run=<运行 UUID>&contact=c100-0`，默认前 60／后 20 tick 窗口，联动玩家眼位／自由机位、真实 AABB／半径／扫掠子段、来源映射和输入观察／生效记录。试玩的接触采样提供“封存并调查”入口；细节见[接触调查指南](../docs/danmaku-program/playtest-runtime.md#接触调查与深链接)。

单人冻结矩阵入口为 `playtest/matrix.html`：10 个 128 tick smoke＋24 个 720 tick 标准样本，包含惯性/延迟敏感性和最后开放的起点/相位复核组。每轮保留 PNG、原始记录与独立重仿真回执；离线 JSON/Markdown 报告及全部分母的生成方式见[矩阵指南](../docs/danmaku-program/playtest-runtime.md#冻结单人矩阵与报告)。
报告 v2 分别提供逃课、逼位、路线净距、可读性、生成／拒绝／近域峰值、域内参与与独立审美评审。新运行记录权威半径余量，历史缺项以 `UNRECORDED` 保留；单窗报告和审美附件用法见[分项报告指南](../docs/danmaku-program/playtest-runtime.md#分项报告-v2)。

命令行用 `.\tools\gradle_task.ps1 runDanmakuPartyMatrix` 生成合成多人矩阵、逐人接触与负载报告。开阔空中运动校准状态以页面为准，真实多人、寻路和伤害另做实机验收。试玩结束先封存运行，按[启停说明](../docs/danmaku-program/playtest-runtime.md#启动与检查)关闭 Java，再在 Python 终端按 Ctrl+C。

## 静态机位与时间轴

鼠标拖拽转视角，`WASD` 平移，`Q/E` 升降，`Shift` 加速，滚轮前后推拉；
`1/2/3/4` 切换预设机位（玩家眼位 / 正俯视 / 侧视 / BOSS 后方）；空格播放暂停，方向键单步。

底部读数：`存活 N · 峰值 M`。N 是当前 tick 真正画出来的弹数，M 是全卡峰值；
时间轴底色是逐 tick 存活曲线，粉色竖线是播放头——一眼能看出哪一段最密。
两个数都由成员的首末采样算出（那就是它的存活区间），不经过任何前端推算。

## 改了卡之后

**必须重导，否则基准是旧的。** 拦截用：

```powershell
.\tools\gradle_task.ps1 checkDanmakuPreview
```

它只比对不写盘；内容与 `preview/data/` 不一致就以非零退出码报告是哪几张卡。
建议和 `lang_audit.py` 等审计一起跑。

## 新增一张卡

不需要登记任何东西：覆盖面由 `BossProgramCards` 决定，导出器读注册表。
把卡加进正式牌组 → 跑一次 `exportDanmakuPreview` → 多出来的 `<owner>_<index>.json`
和 `index.json` 一起提交即可。

## 基准体积（2026-11-02 实测）

| | |
|---|---|
| 卡数 | 19（大妖精 3 / 山女 4 / 蓝 8 / 露米娅 4） |
| 采样 | stride 2 tick（出生 tick 必采），折线简化后共 367,193 个采样 |
| 文本体积 | **17.86 MB**（最大单卡 `yamame_3` 6.35 MB） |
| 导出耗时 | 全量约 62 秒（一次性 `testClasses` 之后） |

省体积靠**折线简化**而不是降采样：程序弹大多直线飞行，一条直线只留两个端点；
简化后仍满足 0.05 格 / 0.02 明暗 / 0.02 朝向的误差界，导出时会逐点自检，超界直接失败。

## 数据形状

```json
{
  "card": "spellcard.gensokyou.big_fairy.1",
  "ticks": 882, "stride": 2, "cycleTicks": 240,
  "scene": { "boss": [0,80,0], "stub": [0,64,10], "groundTop": 64, "fov": 70, "ticksPerSecond": 20 },
  "renderer": { "bullet": "...", "laser": "...", "cap": "...", "circle": "...", "warning": "..." },
  "styles": [ { "mesh": "quad|star", "tint": "#RRGGBB", "radius": 0.22, "scale": 1, "texture": "..." } ],
  "members": [ { "g":3,"b":0,"i":7,"born":41,"life":120,"style":0,"laser":false,
                 "s": [[tick,x,y,z,alpha,brightness,size], ...] } ],
  "warnings": [ { "src":[...], "dir":[...], "from":61, "until":81, "laser":false } ],
  "billboards": [], "guides": [],
  "events": [ { "t":20, "kind":"REJECT", "reason":"clearance", "g":4 } ]
}
```

激光成员的每个采样多三个数（`beamLength, dirX, dirY, dirZ`），因为激光会旋转。

## 加进来之前它是一张白纸

导出器在 `src/test/java/com/bitsson/gensokyou/danmaku/program/preview/PreviewExport.java`，
只跑在 test classpath，**不进 mod jar**（`verifyNoTestContent` 也会拦）。
它消费的正是客户端那一份投影，所以导出能跑通本身就说明网络/投影链路没断。

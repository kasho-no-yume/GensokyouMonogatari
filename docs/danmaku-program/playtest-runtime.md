# 交互试玩、合成多人和证据回放

通过第一人称飞行或 AI 分步动作，检查正式程序对移动目标的采样、发射和接触。使用记录回放定位接触，从同一检查点尝试新动作，按相同条件生成 JSON／Markdown 分项与配对报告。运动档案在本地证据匹配时为 `CALIBRATED_OPEN_AIR_V1`，证据缺失或失配时为 `EXPERIMENTAL`。每个合成身体采用同一开阔空中运动模型。

## 启动与检查

```powershell
.\tools\gradle_task.ps1 checkDanmakuPlaytest
python tools/test_danmaku_playtest.py
node --test tools/test_danmaku_playtest.mjs
python tools/test_danmaku_playtest_matrix_report.py
python tools/test_danmaku_playtest_compare.py
.\tools\gradle_task.ps1 runDanmakuPlaytest -NoWait
# 等 wrapper 日志打印 Connection descriptor
python tools/danmaku_preview.py --playtest
```

Java 默认地址 `http://127.0.0.1:8788`，站点/同源代理默认地址 `http://127.0.0.1:8787`。打开 `http://127.0.0.1:8787/preview/index.html?mode=playtest&card=rumia:1` 进入试玩；原静态页面与 `?card=rumia:1` 保持原方式播放。

Python 代理测试使用标准库；环境已有 `jsonschema` 时同时核对完整 schema 与本地诊断记录，缺少该可选库时明确跳过此项。Java 专项始终检查记录字段与 schema 的对应关系。

自定义端口时，Java 用 wrapper 的 `--project-prop playtest.port=...` 与 `--project-prop playtest.origin=http://127.0.0.1:...`，Python 用对应的 `--port`。服务连接描述保存在 `build/agent-temp/danmaku-playtest/service/connection.json`，含本次进程的本地能力凭证，日志只输出路径。正常终端中断或通过同源客户端调用 `POST /api/playtest/v1/shutdown`（空 JSON）可封存会话并移除连接描述；强制结束进程后先核对描述所属 PID。已有描述文件会阻止新实例覆盖。

结束时先点击“封存并回放”。确认同一服务上的其他使用者已结束，随后在站点的 `preview/index.html` 页面控制台执行：

```js
const {PlaytestClient} = await import('./playtest/client.js');
const client = new PlaytestClient();
await client.connect();
await client.request('/shutdown', 'POST', {});
```

仍驻留的运行以 `INVALID/service-stopped` 封存，保留已完成前缀。看到 wrapper 正常退出后，在 Python 终端按 Ctrl+C。只看静态基准可直接运行 `python tools/danmaku_preview.py`。

## 第一人称与控制权

- 页面默认创建 `PLAYER_VIEW`，显示卡定义 hash、权威 tick、校准、观察角色与控制状态。谱面先验独立声明，设计工作默认 `FAMILIAR_SCORE`。
- “人工接管”先停止调度、清理持键和在途动作余段、更新 epoch，再从当前完整边界接受人工输入。“归还 AI”先清理输入并取得新观察。
- WASD 移动，空格/E 上升，Shift/Q 下降，Ctrl 冲刺；点击画面可锁定鼠标，方向键也可持续转向。相机跟随模型的真实眼位，FOV 70，观察图像保持页面比例并限于 1280×720。
- 人类以独立 `human-realtime-v1` 档案按 20 TPS 推进，每请求一个完整边界。失焦、Esc、鼠标锁释放、上下文丢失、断连或超过 100ms 的调度积压会暂停并清键。恢复由“人工接管”显式开始。
- 人类连接还带 2 秒空闲租约；页面意外退出或代理链路消失后，服务会在完整边界暂停并清输入，仿真 tick 保持不动。
- 人类逐 tick 确认 `RENDERED_HUMAN`；PNG 采样记录为 `CAPTURED_PNG`。AI 视觉动作始终绑定当前已采集 PNG，归还 AI 会清除人类帧。人类实时过程与 4 tick 反应的 AI 档案分别记录。
- `DIAGNOSTIC` 可暂停后用自由相机检查真实玩家 AABB、成员判定半径/光束和当前接触扫掠；自由相机保持身体与权威 tick。回到眼位会建立新 epoch/观察。
- 切换卡、角色或页面模式会释放并关闭旧会话。角色固定于单轮运行；回放里的“从检查点分支”建立带父链的新运行。

## AI 视觉桥

交互页面安装 `window.__playtest`，静态页面保留独立 `window.__preview`。渲染传输被保存在模块闭包内；受限桥返回第一人称 PNG、自身状态、已画出的 HUD 与自身接触。受限观察接口与错误响应均使用明确字段白名单。

| 桥方法 | 行为 |
|---|---|
| `render()` → `confirm(frame)` | 显式绘制当前投影、采集 PNG，并确认 session/tick/revision/epoch/viewport/hash 绑定 |
| `capture()` / `observe()` | 读取已确认观察；`capture()` 可为人类已绘制帧补采 PNG |
| `step({input, holdTicks, frame?})` | 以当前确认帧提交动作，再显式绘制、采图与确认新边界 |
| `referenceStep(strategy)` | 基于当前确认帧取得参考输入，再经普通延迟动作执行并采图；参数与候选评分写入记录 |
| `saveCapture()` | 显式保存当前 PNG 到本轮 `captures/`，校验 PNG 尺寸和确认的图像 hash |
| `takeControl()` / `returnControl()` / `pause()` | 独占控制权交接与暂停 |
| `contacts()` / `contact(tick)` | 最近 32 个自身接触 tick 和已有前后采样帧；采图 tick 与接触 tick 分开显示 |
| `diagnostics()` | 仅诊断角色可读全局投影、真实判定字段和自由相机状态，并写入访问留痕 |
| `participants()` | 仅诊断角色可读本次观察的全部合成身体与接触；返回值绑定当前观察 id |

首次建会话会完成 tick 0 的采图确认。之后可在外部浏览器自动化的 main world 执行：

```javascript
const o = await window.__playtest.capture();
// 将 o.image（PNG）和 o.observation 交给调用者自己的视觉决策器。
const next = await window.__playtest.step({input: {right: 1}, holdTicks: 4, frame: o.frame});
const attachment = await window.__playtest.saveCapture();
```

完整的供应商无关适配器位于 `preview/playtest/agent-example.js`：

```javascript
const {runVisualLoop} = await import('./playtest/agent-example.js');
const journal = await runVisualLoop(window.__playtest,
  async observed => ({input: {}, holdTicks: 20}), // 中立输入的接口 smoke；替换为视觉决策回调
  {steps: 27, saveEvery: 8});
await window.__playtest.pause();
```

循环每次都把真实 PNG 和受限字段传给回调。中立输入示例验证接口闭环，卡的可读性和控制策略另行取证。人工接管会使旧动作/帧失效，外部调用者等待新控制权和新观察后继续。

`VISIBLE_ASSIST` 额外返回同一相机几何经过 GPU ID/深度通道筛选的基元，以及最近 8 张实际采图的有界历史。代理级别为 `GPU_NEAREST_FRAGMENT_PROXY_V1`：视锥裁剪、简单实体墙/地板深度、纹理 alpha > 0.01、色强度 > 1/255；透明重叠采用保守的最近片元。图内采样 HUD 遮盖区域也从辅助基元中排除。此字段表示采样像素/遮挡代理，辨认能力由视觉试玩另测。

AI 时钟由 `step` 独立推进。桥直接调用渲染并读取完成的缓冲，页面 rAF 停顿时仍能取得新帧；失败则返回错误并暂停输入。卡模型遮挡、音频、光照、专属屏幕演出以及未实现的方向提示分别列在覆盖项中；当前方向提示数组为空。

## v1 接口

模式/限制先查 `GET /api/playtest/v1/capabilities`。经 Python 代理使用时，先从同源 `GET /api/playtest/v1/connection` 获取本次能力凭证；其余请求以 `X-Playtest-Token` 传递。客户端保留凭证在内存中，避免写入对话、日志和回放。

| 方法 | 路径（前缀 `/api/playtest/v1`） | 返回 |
|---|---|---|
| POST | `/sessions` | `sessionId` 与初始 `result` 观察 |
| GET | `/sessions/{id}/observation` | 纯读取的当前观察 |
| GET | `/sessions/{id}/participants` | DIAGNOSTIC：同一 tick／epoch 的逐人身体、输入、眼位、AABB、域内与接触计数、当下球心；登记诊断访问 |
| POST | `/sessions/{id}/step` | 观察、实际生效 tick、逐边界事件/接触 |
| POST | `/sessions/{id}/advice` | 绑定当前观察/控制权的参考输入；返回建议，权威 tick 保持原位 |
| GET | `/sessions/{id}/projection` | 诊断投影、`authorityTick` 与原始 snapshot |
| GET | `/sessions/{id}/render` | 模块私有渲染传输，当前权威边界的投影字段 |
| POST | `/sessions/{id}/frame` | 确认当前帧；AI PNG 与人类已绘制帧显式区分 |
| POST | `/sessions/{id}/capture` | 保存与确认 hash/尺寸相符的 PNG 附件 |
| POST | `/sessions/{id}/control` | 暂停/交还 AI 与新 epoch |
| DELETE | `/sessions/{id}` | 结束并封存诊断记录 |
| POST | `/sessions/{id}/checkpoint` | 诊断角色保存当前完整边界；请求绑定 expectedTick/controlEpoch |
| GET | `/recordings/{run}/manifest` | 诊断回放摘要、兼容状态、检查点与 PNG 索引 |
| GET | `/recordings/{run}/frames/{tick}` | 只读的单 tick 权威投影、身体、输入与接触 |
| POST | `/recordings/{run}/verify` | 空 JSON；建立校验作业并完成首批边界 |
| GET/POST/DELETE | `/recordings/{run}/verification/{job}` | 查询/分批校验/取消；POST 绑定 expectedVerifiedTicks |
| POST | `/recordings/{run}/fork` | checkpoint id 与新 role，返回暂停的新会话 |
| GET | `/recordings/{run}/images/{hash}` | 与索引/hash 匹配的实际采图附件 |
| POST | `/shutdown` | 正常停止独立服务；本次实例能力凭证与空 JSON 必需 |

无头诊断创建例：

```json
{"version":1,"owner":"rumia","card":1,"evaluation":"restricted-v1","role":"DIAGNOSTIC"}
```

使用返回的观察提交：

```json
{
  "requestId":"move-001",
  "observationId":"替换为返回的 observationId",
  "expectedTick":0,
  "controlEpoch":1,
  "input":{"right":1,"yawRate":0},
  "holdTicks":4
}
```

观察 id 绑定会话/tick/epoch。重复 requestId 同 payload 返回原结果；冲突/过期请求返回错误及可用的当前观察，不推进。未知字段、非法坐标/时长和直接设置位置的动作在执行前拒绝。完整数据合同见 `tools/data/danmaku_playtest.schema.json`。

## 固定时间与坐标

### 合成多人和移动球心

打开 `?mode=playtest&card=rumia:1&players=5&bossPath=SWAY_160_V1`，或切换“合成玩家”“BOSS 测试轨迹”。每次切换建立独立会话。`STATIONARY` 固定初始位置；`SWAY_160_V1` 从初始位置沿 X 轴以每 tick 0.15 格移动，第 40／120 tick 到达 +6／−6 格，第 160 tick 回到原点。朝向 +Z；速度取本次和上次位置之差，初始速度为零。逐边界 `bossPose.frame.origin` 同时用于世界采样、32 格球心、投影与朝向／距离代理。这条合成路径用于检验采样和绑定，实机 `BossSteering` 寻路、地形及锁定移动另测。

`companions` 传 0、1 或 4 项，主玩家排首位，UUID 见 `capabilities.syntheticPlayers.ids`。名单顺序稳定，正式 `TARGETS` 的目标顺序随采样变化。每人从独立 `initial` 开始；所有人共享场景运动／反应档案和一次授权推进。主玩家由当前控制者操作，其他玩家按 `script` 选择：

- `HOLD` 维持中立输入；`STRAFE_V1`／`VERTICAL_V1` 在观察 tick 的每 24 tick 区间交替取 ±0.35 横向／升降输入，按同一反应延迟生效。页面预设按顺序采用横移、升降、中立、横移。
- `JOINT` 按名单中此脚本的顺序接收 `companionInputs`，每人一个合法输入。缺项、超项或非法轴值使整次请求被拒绝。人工接管时这些位置使用中立输入，归还后重新决策。暂停或交接重置全部持键；保留已产生的速度。

在同源页面控制台单独运行一次诊断：

```js
const {PlaytestClient} = await import('./playtest/client.js');
const client = new PlaytestClient(); await client.connect();
const {sessionId:id, result:o} = await client.request('/sessions','POST',{
  version:1, owner:'rumia', card:1, role:'DIAGNOSTIC', priorKnowledge:'FAMILIAR_SCORE',
  bossPath:'SWAY_160_V1', companions:[{initial:{feet:{x:16,y:80,z:0},yaw:90},script:'JOINT'}]
});
try {
  await client.session(id,'step','POST',{requestId:crypto.randomUUID(),observationId:o.observationId,
    expectedTick:o.tick,controlEpoch:o.controlEpoch,input:{right:1},companionInputs:[{up:0.35}],holdTicks:4});
  console.table((await client.session(id,'participants')).result.players);
} finally { await client.session(id,'','DELETE'); }
```

`PLAYER_VIEW`／`VISIBLE_ASSIST` 只收到主玩家自身反馈，视觉策略沿用已知的初始 BOSS 锚点；诊断策略可读当前球心，来源记入 `bossKnowledge`。多人回放选择接触事件后切到该目标的身体、眼位、输入与判定；脚本眼位由投影重绘，原始 PNG 属于主玩家。`FIRST_CONTACT` 以主玩家首触为结束边界。正式几何判定选择最近目标，激光更换目标时开始新的接触段。联网延迟、玩家模型相互遮挡与实际伤害另做生存实机验收。

### 输入驱动的路线策略

`referenceStep({version:1,kind:'orbit',radius:14,height:0,phase:0,direction:1,speed:0.25,holdTicks:4})`
可用于 `stationary`、`straight`、`orbit`、`vertical`、`radial`、`boss_back`。创建会话的 `initial` 固定实际起点、初速度和视角；策略参数只定义期望路线，之后的位置由正式输入内核连续产生。

- `radius` 是水平半径，`height` 是脚位相对 BOSS 的高度；`phase` 为从 +Z 朝 +X 量起的角度，`heading` 沿用 Minecraft yaw。默认值从场景初态取得。`direction` 为 ±1，`sprint` 表示提交冲刺键。
- `speed` 单位为格/tick，用于直飞、绕圈、背后转位与持续升降；实际速度受运动/反应档案约束。`vertical` 的 `period:0` 为持续升降，正 `period` 与 `amplitude` 控制往返；`radial` 同样使用周期与振幅。
- `boss_back` 沿指定方向绕到可知 BOSS 锚点的 -Z 侧停留，BOSS 声明朝向为 +Z。
- 路线控制器只读自身状态与已声明场景，枚举 125 个固定顺序候选，用同一 `PlaytestMotion` 预测延迟、保持及下一反应窗口。候选在服务端留痕；实际动作照常接受帧、epoch、延迟和预算校验。
- 当前范围为 `OWN_STATE_ROUTE_FOLLOWING_V1`。回归逐 tick 对照真实生效输入与实际身体，轨迹误差、越界和接触保留在原始运行；路线参数按 `tools/data/danmaku_playtest_strategy.schema.json` 校验。

### 自适应参考策略

选择 `VISIBLE_ASSIST` 角色并建立运行后，可执行：

```javascript
await window.__playtest.referenceStep({version:1,kind:'local_2m'});
await window.__playtest.referenceStep({version:1,kind:'visible_reactive'});
```

- 两种策略使用当前已确认 PNG 对应的 GPU 可见基元，以及最多一张更早的实际采图。历史窗口最多 320 tick，每张最多 128 个基元；超额返回 `CONTROLLER_OBSERVATION_BUDGET`，权威 tick 保持原位。
- `visible_reactive` 枚举 125 个固定顺序输入，用采样位移估计弹体或光束端点速度，进行有限时域线性外推。自身运动沿用 `PlaytestMotion`，延迟阶段保持当前输入，预测同时覆盖动作保持及下一反应窗口。
- `local_2m` 以初始身体中心为球心、半径 2 格。候选优先满足空中档案与全预测时域留区约束，再比较视觉风险；全候选均越界时保留真实可执行输入。每个完成边界记录 `localArea.distance` 与永久保留的 `firstExitTick`，回到区内后仍可追溯首次失效。固定站立尺寸下，身体中心相对初始点的位移等于脚位位移。
- `SAMPLED_VISUAL_PROXY_LINEAR_HISTORY_V1` 表示采样视觉代理：弹体/身体采用外接球，光束采用线性预测端点；预警使用当时画出的线段与宽度。首次出现的基元按静止估计，警告基元的空 token 只参与当前样本。可见方向、位置和速度变化由后续采图更新。
- 建议接口返回各候选的评分、视觉代理余量、预测离区距离、空中/留区可行性和选择原因；完整候选及使用的两帧基元进入 provenance。几何接触、域内停留与工具有效性分别记录，控制器能力由指定输入、观察与预测范围说明。

### 个人攻击诊断对照

`DIAGNOSTIC` 角色可执行 `referenceStep({version:1,kind:'personal_only'})`。来源映射在
`tools/data/danmaku_playtest_sources.json` 中按正式定义 hash 冻结，每条精确标签规则附源码位置与审阅理由：

- 当前试点 `moonWeb` 为共享压力：每拍发射一次 16 束全场光网，焦点采样 slot 0。
- `moonCross` 为个人攻击：`personal()` 按占用的玩家槽分别建立瞄准组，发射金色交叉光。
- 未映射的定义、标签缺项及公共/个人规则冲突均计入 `UNKNOWN`。`personal_only` 要求存在匹配的来源审阅，缺项返回 `SOURCE_MAPPING_REQUIRED`。

该对照使用当前有害个人成员的全局位置、当前速度和光束方向，按恒速端点代理选择正常延迟输入，范围为 `DIAGNOSTIC_REVIEWED_PERSONAL_CURRENT_V1`。来源标签访问和映射摘要随建议留痕；玩家与可见辅助观察沿用各自字段白名单。每个 `boundary.sources` 分别记录实际生成成员数、原始接触成员数的公共/个人/未知三类计数，激光接触 tick、episode 和间隔机会继续单列。

### 冻结单人矩阵与报告

打开 `http://127.0.0.1:8787/preview/playtest/matrix.html`。页面从正式服务解析卡、档案与预算，开始前固定完整计划摘要；每次“运行下一样本”执行一个样本、封存原始记录并独立重仿真。浏览器自动化可等待 `window.__playtestMatrix.next()`，通过 `status()` 读取批次分母，`plan()` 取得已冻结的完整计划。运行时间取决于浏览器采图与本机执行速度，仿真仍只按请求推进。

- 配置：`tools/data/danmaku_playtest_matrix.json`；冻结 `rumia:1` 定义、场景、先验、640×360/FOV 70、起点、速度与动作条件。
- 10 个 smoke 各 128 tick；24 个标准样本各 720 tick。试点循环 192 tick，正式最大残留寿命合同 66 tick，标准下限为 `3×192+66=642` tick；报告另核对实际投影成员寿命。
- 主组覆盖固定站位、直飞、绕圈、升降、径向往返、背后停留、局部、可见参考、个人诊断和冲刺直飞。绕圈/可见参考各测惯性开/关与 2/4/6 tick 延迟，共享条件只计一次。
- 最后 4 个起点/相位复核样本使用半径 10、高度 +4、相位 90°、反向；主组和敏感性组全部尝试后开放。结果按预定参数保留。
- 每次决策采集并绑定当前 PNG，附件保存初态、每次跨周期后的首个观察、首次接触后观察和末态；原始逐 tick 投影、输入、候选和来源计数独立保存。所有样本共享定义中的同一程序随机实现。

点击“导出批次索引”，将完整索引及 `plan()` 保存到 `build/agent-temp/danmaku-playtest/` 下的任务目录。待样本封存后生成离线报告：

```powershell
python tools/danmaku_playtest_matrix_report.py --plan build/agent-temp/danmaku-playtest/<任务>/plan.json --batch <批次UUID> --browser-receipts build/agent-temp/danmaku-playtest/<任务>/browser-receipts.json --out build/agent-temp/danmaku-playtest/<任务>/summary
```

导出索引包含 `plan`，可单独保存该字段为 `plan.json`；索引本身可作为 `browser-receipts.json`。同一冻结计划也可由 `node tools/danmaku_playtest_matrix.mjs --capabilities <无凭证能力快照.json> --out <新的plan.json>` 生成。

报告先通过 Node 共用的规范编码核对计划、配置和评估规则摘要，再核对文件长度/hash、核心流整数边界、连续投影分块、记录游标、场景/版本/先验、策略/观察绑定、viewport 和当前运行的完整重仿真回执。计划、完成、无效、不完整、缺失及复核组分母分别输出；重复尝试单列为无效。`COMPLETED` 表示执行与证据完整，接触和越界继续保留为独立事实。

测量规则见 `tools/data/danmaku_playtest_evaluation.json`：近失带 0.35 格、episode 最大接触间隔 1 tick；输出机会代理要求域内、距 BOSS 6–24 格、朝向半角 45°。clearance 取消至少 1 批且占尝试批次至少 5% 时，逃课/逼位/路线安全进入 `REVIEW`；未知拒绝同样待调查。预算/世界拒绝、缺块、未封存或校验不足分别列为 `INVALID`/`INCOMPLETE` 并关联受影响指标。

可读性使用实际采图 tick 与已留存的可见基元，记录 first-observed 和前次采样至本次的区间。空 token 预警按采样时刻计数，逐成员预警关联保持待补；BOSS 遮挡、音频、光照与专属演出列在覆盖差异中。

#### 分项报告 v2

`report.json` 与 `report.md` 分别输出六项机器测量和独立审美评审，格式见 `tools/data/danmaku_playtest_report.schema.json`：

| 分项 | 内容与证据 |
|---|---|
| 逃课 | 域内／域外 tick、首触深链接、越界／回归、实际位移与位置包围范围、标准长窗候选 |
| 逼位 | 首触、首次离开局部区、首次实际位移与有效输入变化；按已执行控制器事实解释 |
| 路线 | 逐完成边界轨迹引用、转向／速度变化 tick、权威半径余量最小值与成员／AABB／子段证据 |
| 可读性 | 实际确认帧与 PNG、first-observed 及采样区间、每个 episode 首触前的成员观察提前量、未关联预警与呈现缺项 |
| 预算 | 真实生成成员数、提交／拒绝批次、公共／个人／未知来源、出生／存活／近域中心峰值、跨轮残弹与安全取消 review |
| 域内参与 | 域内比例与按冻结距离／朝向规则统计的输出机会代理 |
| 独立审美 | 评审者、方法、主题／视觉辨识／构图意见、后续观察和经索引校验的原始 PNG 引用 |

每项保留角色、校准、先验、期限、原始证据和完整执行分母。`status` 表示该运行／指标的有效性，`measurementStatus` 表示采样覆盖；原始执行完成度和新增指标缺项分别统计。采图／控制器结果、审美意见和实机状态分别记录。

新运行在碰撞阶段记录 `boundary.routeMargin`，模型为 `NARROW_PHASE_RADIUS_SLACK_V1`。对同一真实伤害门、玩家采样 AABB、真实 hitRadius 和经正式曲线细分／方块裁剪的子段，记录本 tick 所有有效成员／玩家对的最小值和原始见证：

```text
半径余量 = 中心扫掠段到玩家 AABB 的最小距离 - 真实判定半径
球弹：欧氏距离；激光：与半径扩张 AABB 对应的 L∞ 距离
中心段进入原始 AABB 时距离记 0；数值单位为格
```

该值描述当前采样口径的几何余量，接触事实继续使用正式窄相位事件。记录包含已评估对数、子段数与未解析成员数；未解析扫掠使样本进入 INVALID。每 tick 只持久化最小见证以控制体积，运动、碰撞移除、激光机会和观察白名单沿用原逻辑。

近域中心峰值的口径为：在完成投影的边界，以站立玩家身体中心和声明半径（当前冻结配置为 32 格）统计成员出生中心；另列有害成员中心峰值。该指标描述中心密度，实际光束接触由碰撞证据单列。

旧记录的 `routeMargin` 缺项标为 `UNRECORDED`；部分覆盖标为 INCOMPLETE；完整采样但全窗无有效伤害段标为 `NO_THREAT_SAMPLES`、最小值留空。原冻结 34 项矩阵保持原样，新指标通过独立小窗记录验证。安全取消、预算错误、记录缺失与审美附件校验分别保留各自状态。

独立诊断小窗可直接生成报告：

```powershell
python tools/danmaku_playtest_matrix_report.py --run <运行UUID> --ticks 128 --verification build/agent-temp/danmaku-playtest/<任务>/<运行UUID>.verification.json --out build/agent-temp/danmaku-playtest/<任务>/new-summary
```

校验回执绑定 runId／codeHash／endTick／deadlineTick 和 `FIXED_EFFECTIVE_INPUTS` 的完整边界数。已知循环可用 `--cycle-ticks 192` 声明；未声明时跨轮峰值保持空值。小窗标记为 `DIAGNOSTIC_MEASUREMENT_SMOKE`，标准长窗与配对比较另行取证。

`--aesthetic-review <JSON>` 可附加版本 1 的独立文字评审，绑定 batchId／planHash；每条意见提供 title、reviewer、method=`RECORDED_PNG_REVIEW`、theme、identity、composition、followUp 和 evidence。图像引用须匹配该报告的原始索引 runId／frameId／tick／captureHash。校验失败只将审美轴标为 INVALID。当前交付实例见 `build/agent-temp/danmaku-playtest/m3/sections-20261230/aesthetic-review.json`。

每次使用新输出目录，报告工具保护已有报告与 `runs/` 原始记录。Markdown 的回放链接默认指向 `http://127.0.0.1:8787`，自定义端口通过 `--preview-origin` 指定。交付报告见同任务目录 `matrix/` 和 `smoke/<样本>/`，复核脚本为 `verify-delivery.py`。

### 配对比较 v1

`tools/danmaku_playtest_compare.py` 读取分项报告中的样本引用，重新核对原始文件、场景、投影和核心流，并按原始记录重算指标。输出格式为 `tools/data/danmaku_playtest_comparison.schema.json`，包含 JSON／Markdown、完整分母、逐条件差异、左右原始证据和右侧减左侧的差值。

| 类型 | 被比较变量与条件 |
|---|---|
| `FIXED_INPUT_REGRESSION` | 卡版本可变；逐边界实际输入一致，核对边界、状态和投影，报告首差 tick／字段 |
| `ADAPTIVE_VERSION` | 卡版本可变；控制器及其参数一致，控制器可随各自观察产生不同合法动作 |
| `READING_BENEFIT` | 卡版本与观察角色一致；基线／局部控制器和主动可见控制器分层比较，共同参数及动作预算一致 |
| `FORK_CORRECTION` | 同一父运行／检查点／hash／边界的复盘分支；不同后续输入的结果标为受控复盘比较 |

共同条件包括整个场景（初态、BOSS、地板、障碍、人数／路径等字段）、运动／反应、观察角色、viewport、渲染缺项、谱面先验、协议／runtime、起止期限和种子语义。条件差异列为 `UNPAIRED`，原始指标继续作为描述性对照；安全取消、无效、不完整与缺失各自保留分母和受影响指标。首触／离区尚未出现时保留窗口删失状态；净距未采集时保留原状态和空差值。

新 manifest 的 `evidence.comparisonContext` 分离比较用运行器指纹与卡定义 hash：`runtimeHash` 覆盖 native 源码、环境和证据规则，排除正式 `content/` 定义目录；保守的 `codeHash` 继续用于重仿真兼容检查。随机实现由程序定义固定，重复运行共享这一个程序随机实现。旧记录在整份源码指纹一致时进行保守配对；源码／程序变化且缺少独立比较上下文时列出未采集条件。

计划文件示例：

```json
{"version":1,"mode":"FIXED_INPUT_REGRESSION","pairs":[{"id":"neutral-repeat","left":{"report":"build/agent-temp/danmaku-playtest/<任务>/left/report.json","case":"<左样本id>"},"right":{"report":"build/agent-temp/danmaku-playtest/<任务>/right/report.json","case":"<右样本id>"}}]}
```

```powershell
python tools/danmaku_playtest_compare.py --plan build/agent-temp/danmaku-playtest/<任务>/pairs.plan.json --out build/agent-temp/danmaku-playtest/<任务>/new-comparison
```

使用新输出目录。汇总明确配对数量、每指标实际测量／缺失数量、重复使用的运行及随机实现范围；`personal_only` 标签诊断、不同反应条件与未完成样本在独立类别中呈现。交付实例与完整试点链位于 `build/agent-temp/danmaku-playtest/m3/comparison-20261230/`。

### 注册卡单循环 smoke

`PlaytestRegistrySmokeTest` 通过正式注册表发现每张卡，使用同一单人／中立输入／静止 BOSS 场景推进至少一个完整循环，逐卡输出定义 hash、场景、实际捕获、生成、拒绝和终态。捕获检查使用真实 `TARGETS` 事件；`TARGET_SAMPLE` 表示点采样，其目标列表可为空。注册卡数量从注册表计算，失败记录与完整计划分母一同保存。

本轮交付：`build/agent-temp/danmaku-playtest/m4/registry-20261230/`；20 张卡全部完成，目标捕获均有合成玩家。该 smoke 范围与标准长窗、BOSS 路径、1／2／5 合成目标及性能矩阵分别记录。

### 合成多人矩阵与负载报告

运行 `.\tools\gradle_task.ps1 runDanmakuPartyMatrix`。配置 `tools/data/danmaku_playtest_party.json` 固定两张卡的定义 hash、场景、脚本、角色、保持时长和期限；每批在第一例开始前写 `build/agent-temp/danmaku-playtest/m4/<batch>/plan.json`。同目录 `report.json`／`report.md` 随每例更新；原始回放位于 `runs/<运行 UUID>`。每例使用声明的定义内随机状态和中立主玩家，测量归为合成诊断。`rumia:1` 为 720 tick 的 1／2／5 人 × 惯性开关；`yamame:3` 仅抽取 5 人惯性开启 264 tick 的高负载 smoke。

报告保留计划、完成、无效、不完整、缺失和实际拒绝，逐人列出接触 tick、episode、命中机会、域外 tick 和来源。`otherSlotContacts` 仅统计经审阅为个人攻击且正式目标槽 UUID 与接触玩家不同的事件；未映射的卡独立计入 UNKNOWN。单窗分项报告的路线与受击以主玩家为准，来源总量覆盖全场。计时分开列出正式推进扣除碰撞回调、碰撞回调含净距、wire／replica 投影；堆用量为每 tick 投影后采样的整个 JVM 已用峰值。浏览器、网络、完整游戏帧率和实机多人独立取证。

### 输入时序与运动适用域

- 默认反应延迟 4 tick，保持 4–20 tick；从观察 `t` 提交的新输入在 `t+5` 起生效。一次默认 4 tick 保持动作推进 8 tick，前 4 tick 沿用旧输入。
- `diagnostic-v1` 为零延迟、1–20 tick 保持的工程档案；结果保留档案标识。
- `restricted-latency2-v1` / `restricted-latency6-v1` 为独立延迟敏感性档案；事件提前中断尚未开放，额外动作字段会被拒绝。
- 每边界依次处理输入/运动、世界事实、正式 session、碰撞/事件和真实 wire/replica。观察、HTTP、模型思考耗时不推动仿真。
- yaw 使用 Minecraft 角度：0 朝 +Z，90 朝 -X；`right` 正值表示视角右移，`up` 正值上升。水平飞行不随 pitch 向上倾斜。
- 水平轴按原版输入缩放/归一化，升降采用独立键盘脉冲。冲刺需要前向输入，松开冲刺键但仍前进时沿用冲刺状态，松开前进后解除。
- 惯性关闭时在 tick 后清零水平速度；当前 tick 已发生的位移仍保留。身体为完整站立 AABB，眼位独立于自由相机。
- 首批模型覆盖开阔空中运动。触及地面/障碍时结束为 `INVALID/outside-airborne-motion-profile`，后续地面运动由另一个明确档案承担。

## 碰撞与事件

碰撞用正式 `hitRadius`、`ProgramCollisionSweep` 和 `ProgramCollisionGeometry`，对已采样玩家 AABB 求交。普通弹命中后移除；激光记录连续接触与按正式间隔产生的机会；预警/隐藏门读取 runtime。

`CONTACT`、接触 episode、激光命中机会和宽度为 0.35 格的几何近失带分别统计。它们是几何记录；实际 HP、装备减伤与概率擦弹留给实机伤害管线。

生成/拒绝事件来自正式运行器，包括 clearance 取消。半径 32 格战斗域按玩家身体中心与 BOSS 位姿测量，越界只记录，不夹位置、不反弹。记录中的 `authorityTick` 是本次完成边界；原始投影 snapshot 的 tick 可能是较早的事实修订时间，读取位置时仍由 replica 在当前权威时间求值。

## 记录与校准

每轮记录写到 `build/agent-temp/danmaku-playtest/runs/<id>/`。新记录使用 `recordingLevel=M3_REPLAY`：

```text
scenario.json          已解析的场景/运动/反应/观察档案
inputs.jsonl            逐 tick 实际输入
events.jsonl            正式事实与几何接触
boundaries.jsonl        逐 tick 身体、输入、事件与域内状态
states.jsonl            确定性 gameplay 状态摘要
projection/*.json.gz    最多 40 tick 一块的真实 replica 投影
states/c*.json.gz       完整 checkpoint 与记录游标
requests.jsonl          原始协议请求（provenance）
provenance.jsonl        帧确认、控制权与诊断访问
captures/               显式保存的实际 PNG
captures.jsonl          PNG 与原始帧绑定
manifest.json           版本、文件校验和、游标、分支父链与完整性
```

普通 JSON 请求为 64 KiB，PNG 附件入口为 4 MiB，总记录预算保持 64 MiB，每轮最多 512 个检查点。默认每 40 tick 保存检查点，诊断角色可在当前边界显式保存。配额/写盘失败保留已登记前缀及不完整状态。`completeReplay=true` 表示已封存前缀可完整回放，实际运行期限和终态另见 manifest。PNG 覆盖为 `SAMPLED_ATTACHMENTS`，实际采图 tick 由附件索引给出。

核心流使用稳定 JSON 编码，native 状态摘要对 Map/Set 稳定排序，定义以正式 hash 标识。观察 UUID、帧凭据、图像编码与原始请求单独保存在 provenance/检查点协议段。完整 checkpoint 复用 `ProgramSessionCodec`，同时保存当前身体、未完成动作的反应/保持窗口及累计回执、控制权、接触 episode、激光长度缓存、请求幂等缓存与记录游标。恢复后通过真实 wire/replica 重建投影，核对权威 tick 和首帧渲染字段摘要。

M4 继续读取 M3 投影块。完整检查点格式 2 加入合成 BOSS 位姿、同行玩家、联合输入与目标身份；`nativeFormats` 保存定义 schema、使用的操作及版本、正式 session codec 和检查点格式。旧记录、版本不符或源码指纹变化时，可查看已存投影及附件；重仿真和分支要求版本匹配。

### 回放、重仿真与分支

点击“封存并回放”，或打开 `?mode=replay&run=<运行 UUID>`。页面明确显示 `DIAGNOSTIC` 查看角色与原始运行角色，提供整数 tick 时间轴、单步、变速/循环、记录眼位/自由相机和实际采图附件。核心投影按已记录字段绘制；缺块/损坏时隐藏画面并显示请求 tick、上次有效 tick 和错误。切换记录会清空旧画面与附件，延迟响应按记录代次失效。

“固定输入重仿真校验”从初始完整检查点重新运行正式程序、运动与碰撞，交叉核对输入/事件/边界/状态流与投影块，首差报告包含 tick/字段。每请求最多处理 8 个完整边界，页面显示进度并支持取消；最多 2 个驻留校验作业，2 分钟无请求即回收。继续请求绑定 `expectedVerifiedTicks`，同批重试返回原结果，查询保持只读。校验范围为 `FIXED_EFFECTIVE_INPUTS`：验证已执行输入的结果；延迟队列恢复、控制交接和幂等回执另有专项回归。协议/runtime 版本、运行器源码、Minecraft/NeoForge 版本与卡定义进入保守兼容检查；场景/运动/反应摘要与初始检查点相互核对。版本失配时保留只读投影并列出差异，缺少附件索引时保留投影检查入口并显示证据缺项。

“从检查点分支”选择已完成边界和新观察角色，建立独立目录及 parent run/checkpoint/hash。分支保存完整 native 状态，按一次显式控制交接清理未生效输入和旧帧、递增 epoch，初始暂停并标记 `REVIEW_CORRECTION`。点击“归还 AI”或“人工接管”取得新观察后行动。后续目标采样、clearance、出生和碰撞重新求值；父目录保持原样。

记录 API 是独立诊断入口，除实例能力凭证外显式要求 `X-Playtest-Role: DIAGNOSTIC`。页面客户端的 `recording()` 方法负责该标识；归档访问留痕位于 `runs/access.jsonl`，上限 4 MiB。该入口与受限 `window.__playtest` 观察面分开。

```javascript
const {PlaytestClient} = await import('./playtest/client.js');
const client = new PlaytestClient();
await client.connect();
const archive = await client.recording(runId);
let check = (await client.recording(runId, 'verify', 'POST', {})).result;
while (!check.done) check = (await client.recording(runId,
  'verification/' + check.verificationId, 'POST', {
    expectedVerifiedTicks: check.verifiedTicks
  })).result;
const branch = await client.recording(runId, 'fork', 'POST', {
  checkpoint: archive.result.checkpoints[0].id, role: 'DIAGNOSTIC'
});
```

M1/M2 的历史观察记录继续显示原格式和实际 PNG 附件覆盖；逐 tick 投影与完整检查点以其原始缺项展示。新记录 schema 位于 `tools/data/danmaku_playtest_evidence.schema.json`。

### 接触调查与深链接

在试玩的“自身接触采样”中选择一个 tick，再点“封存并调查此接触 · DIAGNOSTIC”；或在记录回放左侧选择接触事件。事件列表每页 50 项，保留同 tick 的不同成员和连续激光的每次原始接触，另列 episode 与命中机会。

```text
?mode=replay&run=<运行 UUID>&contact=c100-0
?mode=replay&run=<运行 UUID>&contact=c100-0&tick=80&camera=side&overlay=1
```

`c100-0` 指 `events.jsonl` 在 tick 100 的 `contacts[0]`，成员 id 同时显示为 group/batch/index。试玩入口使用 `contact=t100` 定位该 tick 的首个接触，加载后转为精确事件链接。“当前调查深链接”保存所选事件、查看 tick、预设机位与判定叠层状态。

- **回放窗口**：默认接触前 60／后 20 tick，遇原始记录或分支的起止边界裁剪，显示两端裁剪量。选择事件先定位接触边界；“从窗口起点播放”观察接近过程，方向键单步，时间轴与循环限定在该窗口。“查看整轮”恢复完整记录范围。
- **第一人称与自由视角**：机位和时间轴共用同一已记录边界。玩家眼位展示记录投影重绘；正俯视、侧视与 BOSS 后方提供自由观察。回到玩家眼位会清除诊断叠层。原始观察角色与当前 DIAGNOSTIC 查看角色分别显示。
- **真实判定字段**：接触面板显示玩家位置／高度／速度、AABB、半径、profile、damaging 门、扫掠子段和接触点。球弹画记录半径的扫掠体；激光画中心线与按记录半径扩张的玩家 AABB，对应正式 ray/AABB 窄相位。颜色说明见面板。叠层在所选接触的 tick 呈现，普通弹命中移除后的判定仍可查看。
- **来源与输入**：标签、稳定成员 id 与最多 64 条最近来源事件可展开查看，同时给出来源事件总量。公共／个人映射须匹配该边界记录的映射 hash；历史缺项或映射变化列 UNKNOWN。逐 tick 实际输入合并为生效区间，关联原请求的 observationId／观察 tick、生效 tick、frameId、控制者与 epoch；点击区间跳转。控制重置、初态／检查点和缺失回执单独标识。
- **观察与预警**：列出窗口内真实确认帧、已保存 PNG 和可见辅助的实际采样。采样中的预警保留未关联成员状态；未保存 PNG 的已确认帧与仅绘制确认分别显示。PNG 附件保留原始 tick／尺寸，记录眼位重绘另列。音频、BOSS 遮挡、光照与专属演出覆盖沿用原 manifest。
- **证据状态**：接口核对索引文件长度／hash，交叉核对接触、边界与输入流；窗口投影缺块列出具体区间，跳入缺块时隐藏画面并显示错误。诊断访问写入运行目录外的访问记录，原始受限观察保持原样。

诊断 API：`GET /recordings/<run>/contacts[/<offset>]` 返回分页事件；`GET /recordings/<run>/contact/<事件 id 或 t<tick>>` 返回调查关联数据。继续使用实例能力凭证与 `X-Playtest-Role: DIAGNOSTIC`。页面桥 `window.__replay` 增加 `contacts(offset)`、`investigate(id)`、`whole()` 和 `preset(name)`；这些操作读取已保存证据。

运动采样计划与容差已固定在 `tools/data/danmaku_playtest_calibration.json`：7 类输入 × 惯性开/关，每例 120 tick；位置误差上限 0.02 格，速度 0.005 格/tick，AABB 面 0.02 格，服务端采样匹配窗口 ±2 tick。测量过程固定输入并逐 tick 积分，不用每帧纠正位置制造一致。

```powershell
.\tools\gradle_task.ps1 runClient --project-prop danmakuFlightCalibration=true
.\tools\gradle_task.ps1 checkDanmakuFlightCalibration
```

采样在 `build/agent-temp/danmaku-playtest/calibration-client/` 的全新生存世界中进行，结束后客户端自动退出。`runClient` 核对本轮完成标记，错误退出不能沿用旧结果。原始客户端 PRE/POST 和服务端 POST 分别保存在 `traces/<id>/`，误差报告在 `analysis/<id>.json`。

首轮 14 例全部通过：1680 个客户端样本、1681 个服务端样本；最大位置误差 0.000988 格、速度误差 0.000039 格/tick、AABB 面误差 0.000843 格。接受摘要在 `tools/data/danmaku_playtest_calibration_acceptance.json`。运行时同时核对游戏/NeoForge 版本、模型源码、参数、冻结计划与本地原始轨迹摘要；缺项即恢复实验标识。采样完成与误差通过分别记录，新采样结果需要独立核对后才更新接受摘要。

试点版本固定在 `tools/data/danmaku_playtest_pilot.json`；当前目标是动态内核一致性，难度状态保持 `NOT_EVALUATED`。需要保留的测量/记录按项目 `clean_build.py --mark false` 登记，其他临时产物按任务登记。

## 验证交接

交接竞态回归覆盖旧控制者请求的延迟成功、旧 epoch 拒绝和传输失败；操作代次更新后，旧结果统一返回 `STALE_SESSION`，当前控制者用新观察继续。公共桥回归包含在上面的 Node 专项中。

浏览器与自动检查结果见 [实施记录](../../openspec/changes/add-interactive-danmaku-playtest/implementation-status.md)。M2 本地浏览器汇总位于 `build/agent-temp/danmaku-playtest/m2/retest-20261230.json`；M3 证据收在同根目录的 `m3/`，分别引用已保护的原始运行、PNG 与校准证据。首轮冻结矩阵计划 34，完成 33、不完整 1；详细条件与状态见[试点证据](playtest-pilot-evidence.md)。M4 注册表、合成多人矩阵、版本兼容和浏览器验收分别留证。

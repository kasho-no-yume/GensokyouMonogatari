# 交互试玩试点证据

## 固定对象与条件

- 卡：`rumia:1`，定义 hash `e515a6accea788708e949f117b9a62351ab1f727dae3a58947aa6557476a8d8c`。
- M0/M1 调查目标：移动后的玩家采样参与后续瞄准，公共阵列与旧弹保持正式生命周期；原始冻结条件见 `tools/data/danmaku_playtest_pilot.json`。
- M3 扩展条件：`tools/data/danmaku_playtest_matrix.json` 和 `tools/data/danmaku_playtest_evaluation.json`。单人、开阔场景、已校准运动、`FAMILIAR_SCORE`，10 个 smoke＋24 个标准长窗，独立程序随机实现 1 个。
- 详细实施与历次交付：[实施记录](../../openspec/changes/add-interactive-danmaku-playtest/implementation-status.md)。操作与字段口径：[试玩指南](playtest-runtime.md)。

## 证据闭环

| 环节 | 本试点的证据与解释 |
|---|---|
| 盲飞/局部/个人对照 | 冻结矩阵包含输入驱动基线、`local_2m` 首次离区和经 hash 审阅的 `personal_only`；个人对照角色为 DIAGNOSTIC |
| 主动读图 | `visible_reactive` 使用实际第一人称 PNG 的 GPU 可见基元和有界历史，保留所有候选与反应/保持输入 |
| 受击复盘 | 原始记录保存逐 tick 几何、身体、输入和投影；PNG 以实际采样 tick 关联，10.1 已接入前 60／后 20 tick 调查与来源／输入联动 |
| 同条件复测 | 从 tick 16 建立两个复盘分支；同输入复跑与父记录逐边界一致，修正分支改变后续采样，见下方配对比较 |
| 起点/相位复核 | 最后 4 个样本固定半径 10、高度 +4、相位 90°、反向；主组与敏感性组尝试后开放 |

M3 矩阵计划与批次交付放在 `build/agent-temp/danmaku-playtest/m3/matrix-20261230/execution/`，原始运行与交付证据已登记保护。

### 首轮矩阵结果

- 批次 `73b06806-625e-44aa-9fff-69cf01bac23a`：计划 34，完成 33，无效 0，不完整 1，缺失 0；smoke 为 10/10，标准长窗为 23/24，复核组为 4/4。
- 不完整项为惯性开启、6 tick 延迟的 `visible_reactive`：浏览器 `ERR_NO_BUFFER_SPACE` 后停止于 tick 390，391 个已完成边界独立重仿真通过。该前缀保留在不完整分母中。
- 34 个前缀均有独立重仿真回执，1417 份索引文件与 171 张实际 PNG 核对通过。本批实际成员 life 最大 46 tick、跨轮残弹峰值 48；标准期限固定 720 tick。
- 本批域内无接触逃课候选为 0。主组局部策略首次离区 tick 45；直飞和冲刺直飞分别有 607/672 tick 位于域外。按具体输入/观察/参数解释这些事实。
- 原始机器可读与 Markdown 汇总：`execution/summary/report.json` / `report.md`；完整验收：`execution/delivery-verification.json`。分项报告 v2 在独立任务目录输出，保留上述原件。

### 分项报告与净距小窗

交付：`build/agent-temp/danmaku-playtest/m3/sections-20261230/`。

- `matrix/report.json`／`report.md` 输出六项机器测量与独立审美轴；原 34 项完整分母、角色、档案、输入／观察证据和旧不完整前缀继续保留。旧运行的全场窄相位净距未采集，34 项均标为 UNRECORDED。
- 用户选择补充权威采样并用小窗验证；原矩阵及其原始运行共 1455 份输入文件 hash 保持一致。新字段 `boundary.routeMargin` 使用正式伤害门、真实半径、采样 AABB、曲线细分与墙裁剪结果，保存每完成边界的最小见证。
- 四个独立 DIAGNOSTIC／CALIBRATED_OPEN_AIR_V1 小窗各 128 tick，均有 **129 边界 VERIFIED** 回执，报告位于 `smoke/<label>/`：

| 样本 | 运行 | 最小半径余量／tick |
|---|---|---|
| safe | `f39164d6-d2dd-403b-8985-96958f09cb06` | +11.6 格／1 |
| contact | `e750f63e-ea2e-4e6d-b394-8d7d0e7aa346` | −0.0525424 格／5 |
| wall | `7b337d91-5e74-4cd4-a3db-8fb9531de10b` | +7.5 格／1；激光裁至 z=6 |
| formal | `cd5e3cb6-bbb4-46c1-9cf5-63cbe4f60e16` | −0.32 格／34；冻结 rumia:1、中立输入 |

- 小窗用于采样与报告验证，和原标准长窗分母分开。独立审美意见来自实际读取的固定站位 tick 40、绕圈 tick 384、可见参考 tick 720 三张原始 PNG，按 frameId／tick／hash 绑定，评审者与方法单列；连续演出与跨卡辨识保留后续观察项。
- 完整复核脚本与结果：`verify-delivery.py`／`delivery-verification.json`。严格配对对照见下一节。

### 配对比较与正式试点分支闭环

交付：`build/agent-temp/danmaku-playtest/m3/comparison-20261230/`；原始证据沿用冻结定义 `rumia:1`。`reading-benefit/` 保留 13 对计划：**10 对配对、2 对非配对、1 对不完整**。个人标签诊断与不同惯性／反应条件单列；同一运行被多个基线引用时报告复用计数。旧矩阵净距继续为未采集，原 1455 份文件 hash 一致。

`source-index.json` 绑定本轮四份新运行及同一 tick 16 检查点：

| 角色 | 运行 | 期限与验证 |
|---|---|---|
| 原始中立输入 | `a665d7c2-a99c-4d51-8cfc-fe5c8a06abbe` | 0–128，129 边界 VERIFIED |
| 独立固定输入复跑 | `41b75337-0c20-462f-9ab6-09247584b9c0` | 0–128，129 边界 VERIFIED |
| 同边界中立控制分支 | `9bd4699c-7534-4438-a07f-e181deecb535` | 16–128，113 边界 VERIFIED |
| 横移／返回修正分支 | `b0578090-0e74-40e3-b154-623610836a47` | 16–128，113 边界 VERIFIED |

调查目标为原始中立路线的首触 tick 33 与连续接触。两个分支均为 DIAGNOSTIC／REVIEW_CORRECTION、restricted-v1、本机已校准运动；修正分支通过合法轴向输入，在观察 tick 16–48 右移、48–80 反向、随后中立，保留正常 4 tick 反应延迟。之后真实目标采样发生差异，中立控制分支完整复现原始未来，原始父目录 17 份文件 hash 保持一致。

`fixed-inputs/comparison.json` 的独立固定输入复跑为 IDENTICAL。`fork/comparison.json` 显示修正分支接触 **92→39 tick**，episode **94→30**，但首触 **33→29**；两者域外 tick 均为 0，最小半径余量均为 −0.32 格。修正分支首次离开初始 2 格区为 tick 30。该 128 tick 工程演示保留改善与退化事实，卡难度继续 `NOT_EVALUATED`，实机与标准长窗状态分别管理。

### M4 移动球心与合成多人

冻结条件见 `tools/data/danmaku_playtest_party.json`。权威 BOSS 位置在 X 轴 ±6 格范围内往返，周期 160 tick。主玩家中立，同行玩家按独立脚本行动，共用 4 tick 反应延迟和 20 tick 保持。每张卡只使用定义内的一份随机实现。

最终批次位于 `build/agent-temp/danmaku-playtest/m4/1a2b3636-db14-4bde-a19b-8dbd718cd96b/`，7 例全部完成，4,591 个边界独立重仿真一致，预算拒绝和未解析曲线均为 0。试点各例 720 tick、跨轮残弹峰值 48。下表中两档惯性结果相同，脚本持续输入，不能据此推断松键时的差异。

| 人数 | 公共出生 | 个人出生 | 各玩家接触 tick（名单顺序） |
|---|---:|---:|---|
| 1 | 704 | 28 | 657 |
| 2 | 704 | 56 | 558、362 |
| 5 | 704 | 140 | 467、332、331、310、118 |

公共组按正式采样选择焦点，最近命中也随站位变化。本组已映射个人攻击跨槽接触为 0；另用可控交叉路线验证队友截弹与出生净距取消。`yamame:3` 的 5 人高负载 smoke 覆盖 264 tick，存活峰值 1,607，2,002 次实际成员出生均按未审阅来源记为 UNKNOWN。

浏览器运行 `349be584-946e-467e-bf36-0ec246dbcd7a`：五人、PLAYER_VIEW、熟悉谱面，27 次中立视觉动作到 tick 648；人工接管和归还后封存到 tick 666，667 个边界验证一致。主玩家接触 431 tick、1,650 次原始接触，全场共 7,053 次。可用 `?mode=replay&run=349be584-946e-467e-bf36-0ec246dbcd7a&contact=c152-0&tick=152&camera=side&overlay=1` 复查第三个身体。检查汇总见 `m4/acceptance-20261231/`。

## 分开管理的状态

| 状态轴 | 结论范围 |
|---|---|
| 工具能力 | M0–M4 已覆盖开发环境的动态试玩、回放、分支、合成目标、注册卡 smoke 与模式回归 |
| 路线与卡问题 | 以冻结参数、观察角色、期限、接触/越界/局部失效及实际生成/拒绝取证；难度状态保持 `NOT_EVALUATED` |
| 主题、辨识、审美 | 已有三张实际 PNG 的独立文字意见；连续演出与跨卡并排观察继续补充 |
| 生存实机与真实多人 | AABB/伤害、地形/BOSS 运动、相位切换、网络与多人遮挡继续实机验收 |

## 归档交接

合并该 change 的 capability delta 时，同步 `openspec/specs/danmaku-preview/spec.md` 的 **Purpose**：概括“同源投影的静态基准＋开发专用交互试玩/记录回放”双模式范围。静态链接、固定木桩与相机自由移动按静态模式描述；动态输入、玩家身体与诊断相机按交互模式描述。逐卡设计状态沿用[三维设计契约](3d-design-contract.md#设计状态不得混写)独立登记。

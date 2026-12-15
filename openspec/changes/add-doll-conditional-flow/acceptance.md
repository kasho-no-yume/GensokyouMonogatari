# 七色人形操演阵 · 四期条件与逻辑验收

2026-12-15，Minecraft 1.21.1，NeoForge 21.1。按[有箱去箱，无箱回程](interaction.md)编排。`DollConditionalRoute.choose` 是客户端、GameTest 和专服重启共用的测试路线。

## 画法与存档

在「流程」选择条件，拖到已有流程线上，或选中流程线后点卡片。两侧默认直达汇合。拖一张移动或设置变量卡到其中一侧即可插入。右键条件或汇合定位另一张卡，删除时先查看受影响的连线，撤销一次恢复整对和接线。

首次使用布尔、逻辑或配对流程的编辑副本写入图 v7。服务端摘要发布 `graphVersion=7`、`conditions=true` 和可编辑种类。任务库 NBT 仍为 v3。旧图按各自的版本和卡片目录读取。

| 内容 | 约定 |
| --- | --- |
| `boolean` 和 `list<boolean>` | 仅接受 JSON 布尔值。缺少字段表示待填。初值、启动覆盖、当轮变量与记录分别保存 |
| `op_compare` | `type` 指定两侧完整类型，`a` 和 `b` 同型。`eq` 和 `ne` 比较完整值，数字另有 `gt`、`lt`、`ge`、`le` |
| `op_and`、`op_or`、`op_not` | 前两张取 `a`，按需取 `b`。非只取 `value`。四张运算卡均输出 `value` 布尔值 |
| `condition` | `pair` 指向汇合，布尔 `test` 可接线。流程从 `in` 进入，选 `yes` 或 `no` |
| `merge` | `pair` 指回条件，`yes` 和 `no` 各收一条流程线。选中侧到达后沿 `next` 继续，费用和工作步数为零 |

`DollFlow` 检查独占成员、端口、闭合与嵌套。数据供给来自已初始化的任务变量、纯运算和消费时的探知卡。流程卡通过写入变量把值传到汇合之后。图上所有可选步骤用 `document.steps()` 查询，选路后用 `document.route(choices)` 还原实际顺序。未决定的区域仍展开两侧，工作上界由 `bound` 单独计算。

`Runtime.decisions` 按当轮实际发生顺序保存 `step`、`node`、`result`、`exit`、数字比较摘要和发生短路的逻辑卡 ID。`Step`、`Node` 与当前付款阶段共同定位下一次推进。加载时先按决定还原路径，再核对所属消费步骤的 `Readings`。下一轮从启动快照重新取样。执行详情使用原任务版本、执行身份及实际选择，定义预览可同时查看两侧。

## 费用与恢复

每次判断成功消耗 1 灵。上界为前段、判断与可达读数、较贵一侧、共同后续之和。按内部区域向外计算。选择提交后退回差额，已成功的读取按原步骤复用。`DollSensorsTest` 验证两路各 2、1 次移动加一次共同移动时预留 4 灵，选短路实耗 3 灵，退回 1 灵。另一例以「真或查箱」跳过搜索，预留 6 灵，判断后实耗 1 灵，剩余预留 1 灵，退 4 灵，主动停止后总共退回 5 灵。

以下 Gradle 命令均从仓库根目录经 `.\tools\gradle_task.ps1` 运行。日志位于 `build/agent-logs/`。复测时两次专服命令使用同一个全新世界名。

| 专服任务 | 结果 | 日志 |
| --- | --- | --- |
| `runDollRuntimeProbe '-PdollProbe=condition-save' '-PdollProbeWorld=conditional1215a'` | [第 5 tick 存盘](evidence/condition-save.txt)时已选 `choice=yes`，下一步为 `found`。移走箱子，保存两份读数，已耗 7 灵，预留 2 灵 | `20261215-175310-runDollRuntimeProbe.log` |
| `runDollRuntimeProbe '-PdollProbe=condition-resume' '-PdollProbeWorld=conditional1215a'` | 新 JVM 核对磁盘账本和未加载工房，沿同一出口飞到原箱位。[第 166 tick](evidence/condition-resume.txt) 验证两份读数和选择相同，实耗 9 灵，预留 0 灵 | `20261215-175457-runDollRuntimeProbe.log` |

## 真实终端

`runClient '-PdollTerminalAcceptance=conditions'` 从实际成型的 T3 核心打开终端。中文使用 1920×1080，英文使用 1280×720。点击[条件卡](evidence/pair-zh.png)，选择[手填假](evidence/boolean-zh.png)，在缩小画布上把[移动拖到满足侧](evidence/insert-zh.png)，核对另一侧仍直达汇合。撤销插入、手填和配对后回到两张端点卡。任务库内的两份验收图由测试场地预置。

首次走查在返回列表的同一帧选择下一项，列表点击区域尚未生成。改为下一帧操作后通过，见 `20261215-180856-runClient.log`。随后在[定义全览](evidence/definition-zh.png)核对上界和两条路径。在[比较卡](evidence/compare-en.png)检查左侧接管和右侧手填，按「另存为」后打开[新定义](evidence/copy-en.png)核对 18 条连线、9 灵上界、独立身份和原执行记录，见 `20261215-181612-runClient.log`。

全览下将出口和各路费用分行显示后，完整复测通过。[最终客户端报告](evidence/client.json)与本页截图来自 `20261215-182053-runClient.log`。

| 场景 | 实际路径 | 结算 |
| --- | --- | --- |
| [两个箱子](evidence/yes-zh.png) | `2 > 0`，满足，执行 `found`，跳过 `empty`。共同移动到最近箱位 `(6,70,8)` | 5 步，9 灵 |
| [再次派工前移走两个箱子](evidence/no-en.png) | `0 > 0`，不满足，跳过 `found`，执行 `empty`。共同移动回本轮出发格。返航途中接单时从当前逻辑脚点取整 | 5 步，9 灵 |
| [远处区块未就绪](evidence/pending-en.png) | 停在第 2 步 `setboxes` 的来源 `readboxes`，故障 `sensor_unloaded`，两侧待判断 | 已完成自身位置读取和保存，共 2 灵 |

## 回归

- `test --tests '*Doll*' verifyNoTestContent` 通过，20 套件 121 项，失败、错误和跳过均为 0。发布包 `gensokyou-1.1.0.jar` 检查通过。日志 `20261215-183448-test.log`。
- `DollGraphTest.fullSizeConditionalDefinitionCanBeReplayedAndCopiedWithoutGrowing` 用中文文本将图填到 8,128 UTF-8 字节。首次测试中客户端补入序号、空手填目标和小数点后增加至 8,235 字节。v7 读回保留原坐标和缺省字段后，任务库 NBT 往返、回看不满足路径和等长改名另存均通过。
- `runDollTerminalGameTest` 的 30 项必测 GameTest 全部通过，日志 `20261215-181903-test.log`。`conditional_return` 在成型 T3 工房核对选择 `no`、执行 `empty`、共同移动一次、共 5 步 9 灵。两名玩家请求记录后再次核对账本。多人覆盖使用两名服务端 GameTest 玩家，图形走查使用单人集成服务器。
- 前三期覆盖东仓往返与临时入参、巡航高度与除零、就近查箱与空列表越界。新增测试包含单侧写入、嵌套、查询失败前已付样本、重试下游、暂停、停止、换轮与旧图回读。
- `python tools/lang_audit.py` 通过。另核对新增的 47 个中英文键及格式占位符。Patchouli 条目增加条件分路和回程页。`openspec validate add-doll-conditional-flow --strict` 通过。

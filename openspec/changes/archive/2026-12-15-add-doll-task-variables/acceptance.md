# 七色人形操演阵 · 一期任务变量验收

## 数据与兼容

纯移动图沿用 v3。编辑副本首次加入变量时写入 v4。任务库 NBT `Version=3` 保留草稿、定义、提交回执和兼容原文。回退时使用升级前配套的世界和模组快照。

| 位置 | 约定 |
| --- | --- |
| 声明 | `declare_variable` 的 `values` 保存 `name`、`type`、`parameter` 和可选 `initial`。缺少 `initial` 表示未填。名称去首尾空白判重，上限 128 UTF-8 字节 |
| 值 | `number` 使用十进制数，最多 34 位有效数字，scale 在 −64 到 64 之间。`string` 最长 2,048 个 UTF-16 单元。`position` 含 `dimension` 及数值 `x,y,z`，移动时精确转为方块整数。`item_type` 为规范物品 ID，`item` 保存 `id` 和 1 到 2,147,483,647 的整数 `count`。`list<T>` 含上述任一单值类型，最多 128 项 |
| 读取 | `read_variable` 的 `ref` 指向同图声明 ID，空串表示草稿待选。唯一数据线为 `read_variable.value → move.target`，类型为 `position`。移动卡的 `target` 保留原手填值和面向或空位 |
| 启动 | `start_inputs` 使用 `definitionVersion` 和预期执行修订 `expected`，`data` 为 `{"inputs":[{"id":"east","value":{"dimension":"minecraft:overworld","x":220,"y":96,"z":-40}}]}`。接受默认值时发送空数组。旧 `start` 仍用十进制版本号。执行保存原图及可选 `Inputs`，重载和迁移历史由此重建 |
| 容量 | 单图和单次启动数据分别限 8,128 UTF-8 字节。最多 32 个节点，流程线及数据线各 32 条。库内 64 项，含草稿合计 512 KiB。C2S 读界 8,400 字节，S2C JSON 49,152 字节、整包 65,536 字节 |

## 自动检查

Gradle 命令从项目根目录经 `.\tools\gradle_task.ps1` 执行，日志相对 `build/agent-logs/`。

- `test --tests '*Doll*' runDollTerminalGameTest verifyNoTestContent` 通过 16 个套件共 [70 项单测](evidence/tests.json)，失败、错误、跳过均为 0。27 项必测 GameTest 和发布包检查全通过。新增 `variable_dispatch_and_record` 通过真实会话重复派工，验证带转义的中文列表和图各 8,128 字节的详情编解码。日志 `20261215-123022-test.log`。
- 单测验证 20 个节点、17 条流程线和 16 条数据线计 16 步。东仓往返在仅有 2 灵时排队，补足后在第二步暂停，重载保留已付标记和剩余 1 灵预留，第三步结束实耗 3 灵。迁移记录保留临时目标，停止后重新派工恢复定义初值。
- `python tools/lang_audit.py` 与 `openspec validate add-doll-task-variables --strict` 通过。

## 真实终端

`runClient '-PdollTerminalAcceptance=variables'` 在新建平坦世界的成型 T3 工房通过，[客户端报告](evidence/variables.json)与截图来自 `20261215-123501-runClient.log` 对应的运行。测试从空白草稿点选声明卡，输入「东仓」，Tab 依次填写三轴，勾选入参并按 Enter 应用。拖入读取卡后按名称绑定，核对引用 ID，再连续撤销回到开始与结束两张卡。随后使用预置的两份定义走查接线、保存、派工和读回。

| 场景 | 实测结果 |
| --- | --- |
| [参数接管](evidence/connected.png) | 拖动接第一步，再依次点选输出和第三步输入。共 7 张卡、6 条线、3 个工作步骤。双击接管字段保持只读，悬停显示来源 |
| [查看编排](evidence/defaults.png) 与 [启动表单](evidence/launch.png) | 定义首尾为 `120,80,-30`。取消再开仍取该初值。改填 `220,96,-40` 后确认，重复按 Enter 只启动一次 |
| [实际路线](evidence/route.png)、[执行图](evidence/actual.png)、[取值对照](evidence/values.png) | 本次依次为 `220,96,-40`、`0,70,0` 和 `220,96,-40`。停单后同版本改派 `225,98,-44`，再次交付上一单的真实详情包，当前路线保留新值 |
| [物品列表](evidence/list.png)、[背包取样](evidence/inventory.png)、[最后一项](evidence/changed-inputs.png) | 物品列表从沙子、煤炭、沙子开始，第一项改为煤炭再下移。记录保持煤炭 ×4、煤炭 ×32、沙子 ×32。背包取样后原槽仍有 7 颗绿宝石，物品需求量独立填为沙子 ×129 |
| [长文本读回](evidence/long-text.png) | 数字输入 `-` 后确认，输入与焦点保留。修正为零后连同坐标、文本、列表、物品类型、物品一起派工，按执行图读回六份覆盖。文本保留前导零和空格，长初值单独展开 |

在「启动表单 → 列表 → 单项 → 选择物品」输入 `minecraft:coal`。依次核对[1920×1080 缩放 2](evidence/picker-0.png)、[1920×1080 自动](evidence/picker-1.png)、[1280×720 缩放 2](evidence/picker-2.png)、[1280×800 自动](evidence/picker-3.png)、[2560×1080 缩放 2](evidence/picker-4.png)。前三组中文，后两组英文。切换分辨率和语言时保留搜索词、焦点与各层输入，图标命中后可逐层确认。初测发现已打开的弹层标题保留旧语言，且只读弹窗下有卡片提示。改为动态翻译并收起底层提示后复测通过。

## 双端与重启

- `runClient '-PdollTerminalAcceptance=dual-host'` 和 `runDollTerminalGuest` 以两个 TCP 客户端打开同一工房。双方分别输入 `1040,-29,0` 和 `1041,-29,0`，按同一修订竞争派工，只产生一次执行。成功派工端先收到快照，再次点击后请求 ID 保持一致，随后连续两次交付[延迟的成功回执](evidence/dispatch.ordered)，表单正常关闭。来宾暂停、主机停止后，两端对齐同一执行身份。来宾再次填入 `1050,-29,0` 后，主机将定义更新到 v2，来宾的 v1 表单失效，执行修订保持 3。见[主机](evidence/host.pass)、[来宾](evidence/guest.pass)、[过期确认](evidence/guest.expired)。日志为 `20261215-123159-runClient.log`、`20261215-123207-runDollTerminalGuest.log`。
- 在新世界 `variables1215a` 依次运行 `runDollRuntimeProbe '-PdollProbe=save' '-PdollProbeWorld=variables1215a'`、`runDollRuntimeProbe '-PdollProbe=resume' '-PdollProbeWorld=variables1215a'`。复测时选用同一个新世界名。第 633 tick [存盘](evidence/save.txt)时核心已卸载，旧 v3 单次任务持有目标票，v4 轮班取临时目标。另一个 JVM [重载](evidence/resume.txt)后逐项核对账本，恢复目标票，离线完成一次任务和首轮轮班。下一轮等待补灵，目标仍为 `(8199,220,7815)`。第 1118 tick 完成两只人形共 22 格库存核对，合计实耗 2 灵，余额 0。日志为 `20261215-121535-runDollRuntimeProbe.log`、`20261215-122031-runDollRuntimeProbe.log`。
- 首次恢复尝试与另一场构建重叠，NeoForge 扫描开发目录时报告模组无效。错开构建后沿用同一份检查点通过。

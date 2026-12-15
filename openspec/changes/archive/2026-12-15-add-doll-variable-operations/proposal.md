## Why

按[项目总纲](../../project.md)的仪式自动化目标，玩家需要让同一个地点随操作改变高度、按清单组合数据并记住中间结果。承接一期 `add-doll-task-variables`，这一步让一次任务能在运行途中改变下一步要使用的值。

## What Changes

- 新增「设置变量」流程节点，明确先读后写、一次生效、当轮可见。声明独立，读取继续通过具名读取卡完成。
- 加入数字四则、字符串拼接、坐标和物品的构造与拆分、列表构造、追加、长度与按序号取项。复合项支持逐项手填或接线。
- 引入可保存的执行帧。按步骤取值，锁定已开始移动的目标。服务端区分工作步骤、取值运算与执行预算，继续支持旧版路线。
- 让玩家在编辑预览中看懂哪一步改变了哪个值，在运行记录中看到当时实际使用的目标和赋值结果。

## Capabilities

### New Capabilities

- `doll-variable-operations` — 当轮赋值、类型化运算、数据依赖、值快照和错误定位。

### Modified Capabilities

- `doll-ritual-task-state` — 按图能力区分旧路线和扩展程序，保存动态端口与稳定引用。
- `doll-task-execution` — 逐步执行、支付与恢复，区分静态和运行时目标。
- `doll-terminal-ui` — 赋值、运算卡片、接线和步骤取值记录。

## Impact

涉及 `DollTaskGraph`、`DollExecution`、`DollWorkshop`、账本存档、能力同步、图编辑器和运行详情。依赖一期的类型、声明、启动快照和只读参数机制。下一期的探知卡将复用本期建立的按步取值入口。

[五期总览](../../doll-programming-roadmap.md) · [执行设计](design.md) · [升高巡航点交互](interaction.md) · [实施清单](tasks.md)

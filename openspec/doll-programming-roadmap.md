# 七色人形操演阵 · 五期编程系统交接

玩家最终可以把「找到箱子就逐个巡查，查完回到出发地」编成一份任务。下面五行分别对应一个可单独实施、验收、归档的 OpenSpec change。按表中顺序接续。每一期从同目录内的 `proposal.md`、`design.md`、`interaction.md`、`specs/` 和 `tasks.md` 取得完整上下文。

| 顺序与提案 | 交互走查 | 交付判断 | 任务 |
| --- | --- | --- | --- |
| ① [数据类型与任务变量](changes/archive/2026-12-15-add-doll-task-variables/proposal.md)（已归档） | [东仓往返](changes/archive/2026-12-15-add-doll-task-variables/interaction.md) | 同一个坐标可供两步移动，派工临时改值，断线恢复各自原值 | [一期 31/31](changes/archive/2026-12-15-add-doll-task-variables/tasks.md) · [验收](changes/archive/2026-12-15-add-doll-task-variables/acceptance.md) |
| ② [赋值与运算](changes/archive/2026-12-15-add-doll-variable-operations/proposal.md) | [巡航高度](changes/archive/2026-12-15-add-doll-variable-operations/interaction.md) | 同一读取卡先返回 80，赋值后返回 96。暂停和重载保持当前轮 | [二期](changes/archive/2026-12-15-add-doll-variable-operations/tasks.md) |
| ③ [探知卡](changes/archive/2026-12-15-add-doll-sensors/proposal.md)（已归档） | [就近查箱](changes/archive/2026-12-15-add-doll-sensors/interaction.md) | 读取自身位置和背包，给定范围找箱子，能保存搜索结果并取最近一项 | [三期 13/13](changes/archive/2026-12-15-add-doll-sensors/tasks.md) · [验收](changes/archive/2026-12-15-add-doll-sensors/acceptance.md) |
| ④ [条件与逻辑](changes/archive/2026-12-15-add-doll-conditional-flow/proposal.md)（已归档） | [有箱去箱，无箱回程](changes/archive/2026-12-15-add-doll-conditional-flow/interaction.md) | 空列表安全走另一条路，汇合后只继续一次，日志显示实际选择 | [四期 13/13](changes/archive/2026-12-15-add-doll-conditional-flow/tasks.md) · [验收](changes/archive/2026-12-15-add-doll-conditional-flow/acceptance.md) |
| ⑤ [组合、调用与有界循环](changes/archive/2026-12-15-add-doll-subroutines-and-loops/proposal.md)（已归档） | [巡查整条路线](changes/archive/2026-12-15-add-doll-subroutines-and-loops/interaction.md) | 一份子图可多次调用，按列表顺序访问重复路点，重启从原调用原项继续 | [五期 23/23](changes/archive/2026-12-15-add-doll-subroutines-and-loops/tasks.md) · [验收](changes/archive/2026-12-15-add-doll-subroutines-and-loops/acceptance.md) |

## 如何接续

`openspec list --json` 显示未归档 change 和任务进度。规划文档齐全只表示可进入实施。先核对上一期交付的规格、任务和验收，再从本期的第一个未完成项继续。已归档的同名目录在 `openspec/changes/archive/<日期>-<change 名>/`。归档后可把上表对应行的链接改到实际目录。若上一期采用不同的字段名、代码布局或版本号，保留已经发布的语义与数据，按实际交付调整后续提案中的建议表示。

| 本期实施入口 | 开始前可用的能力 | 本期交给下一期的能力 |
| --- | --- | --- |
| [一期正式规格](specs/doll-task-variables/spec.md) | 正式三栏终端、线性移动执行 | 声明身份、类型化值、连接与启动快照 |
| `/opsx-apply add-doll-variable-operations` | 上述静态变量图 | 可恢复执行位置、变量表、按步取值、运算和赋值 |
| [三期正式规格](specs/doll-task-sensors/spec.md) | 可在一个消费步骤内复用取值 | 现场快照、有类型的空结果、查询额度和费用 |
| `/opsx-apply add-doll-conditional-flow` | 可保存读数、取得列表长度及元素 | 显式布尔、短路、配对区域、实际路径和分支上界 |
| [五期正式规格](specs/doll-subroutines/spec.md) 与 [循环规格](specs/doll-bounded-loops/spec.md) | 已能按所选路径执行和恢复 | 任务内复用、迭代快照、调用栈及完整巡查任务 |

当前项目的[项目总纲](project.md)、[终端规格](specs/doll-terminal-ui/spec.md)、[世界目标](specs/doll-world-targets/spec.md)、[执行规格](specs/doll-task-execution/spec.md)、[账本和终端接续](../design/doll-orchestration/integration-status.md)是共同基线。`add-doll-orchestration` 是更大的工房长期规划，旧预览中的取物、制作等示例与本系列正式开放的功能分别验收。

## 五期共用的约定

```text
玩家手填初值 ──▶ 任务声明          启动覆盖 ──▶ 本次启动快照
                     │                              │ 每轮重新初始化
               读取卡按名称选择 ──────────────▶ 当轮变量
                                                    │ 读取
现场 ──▶ 探知卡 ──▶ 运算与比较 ──▶ 当前步骤需要的值 ◀┘
                                     │
流程进入 ───▶ 取值并校验 ───▶ 提交赋值 / 锁定目标 / 选路 / 调用
                                     │
                                推进或挂起
```

- **任务内定义。** 声明卡无端口，读取卡显示名称、内部按稳定身份关联。输入框只有手填或外部接线，接线后只读，断线恢复本地备份。六类值在一期统一，布尔在四期扩展。复合值按值传递。
- **流程与数据。** 上下菱形控制先后，右侧箭头表达数据。查看、预估、拖动和渲染只消费已知值。取值卡依赖有向无环，只有明确执行的步骤可以写入、采样或改变流程。第五期迭代由执行器推进。
- **时间与身份。** 执行绑定启动时的图和实际入参。变量每轮重置，暂停、等待与正常重启延续原轮。记录以执行、轮次、调用路径、迭代、节点及本次进入序号区分。早期平面图的调用路径为空。画布和历史分别使用定义值与当时的值。
- **版本兼容。** 纯移动图沿用 v3，编辑副本首次添加变量时升级为 v4，任务库 NBT 仍为 v3。后续按能力扩展，文中期数不等于存档版本。旧图保持原校验、计费、在途恢复和展示规则。后续的新增规格只作用于支持相应能力的图，遇到冲突按图能力和阶段确定规则。归档时检查与前一期已生效条款的衔接。
- **实施证据。** 真实成型工房、服务端权威、共享草稿、多人冲突、按需详情和旧存档往返贯穿各期。后续每期复用前期的一条成功路线和一条异常路线。按仓库 `AGENTS.md` 经 Gradle wrapper 运行人形测试，按需扩充客户端、GameTest、双端和新进程重载验收。界面核对中英文、1920×1080、1280×720 与画布缩放。交付记录列出实际场景、命令、结果和剩余问题。

## 本轮补充的设计默认值

用户提出的关键玩法包括任务内独立声明、专用读取卡、手填或接线、启动填参、轮班重置、探知卡、条件、组合和列表遍历。「探知卡」用于类别名，单卡沿用「读取背包」「搜索箱子」等功能名称。为便于逐期实现，提案还给出了下列设计选择。它们作为可评审默认值，后续调整时同步修改对应场景。

| 选择 | 原因 |
| --- | --- |
| 列表序号从 1 开始，保留顺序和重复项 | 玩家看到的第 1 项和操作时输入的 1 对应 |
| 探知卡按消费步骤取样，查箱覆盖区块不完整时明确报错 | 玩家可以区分无结果和未能完成查询，重载可以复用已经得到的快照 |
| 条件配对汇合，组合在同一任务内共享，循环通过调用模式选择 | 玩家只需连出向前的流程，执行器可计算上限、定位分支和恢复本次调用 |
| 后续新增步骤的点数和查询阈值用版本化原型参数 | 先用可复现小例核对预留和实耗，最终数值可由实机结果校准。既有移动按每步 1 灵结算 |

## 贯穿五期的最终场景

```text
开始 → 保存出发格 → 保存背包清单 → 搜索并保存箱位列表
                                          │
                                   列表长度 > 0？
                                 是 ↙           ↘ 否
                      遍历箱位，调用巡查       设置记录「未发现」
                                  ↘            ↙
                                      汇合
                                       ↓
                                移动到出发格 → 结束
```

一轮搜索一次，分支和遍历读取同一份结果。没有箱子时也能回程。查到了两个箱子时，第二项中途暂停、重启后继续到达该项。回程目标使用轮初保留的出发格。新一轮重新采样。整条路径可以用五期交付的操作搭出，验收无需引入取放物或制作动作。

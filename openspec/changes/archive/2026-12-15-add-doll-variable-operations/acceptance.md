# 七色人形操演阵 · 二期赋值与运算验收

## 数据与兼容

纯移动图沿用 v3；变量图为 v4；首次加入设置变量或运算卡的编辑副本升级为 v5。旧定义继续按原能力校验合并发，任务库 NBT 仍为 `Version=3`，执行记录新增 `Steps` 与 `Runtime`（当轮变量、锁定目标、阶段和赋值观察）。

| 位置 | 约定 |
| --- | --- |
| 新卡 | `set_variable`；`op_arithmetic`、`op_concat`、`op_position`、`op_split_position`、`op_item`、`op_split_item`、`op_list`、`op_list_append`、`op_list_length`、`op_list_get`。能力摘要 `graphVersion=5`、`operations=true`，`editableKinds` 列出全部新卡 |
| 设置变量 | `values.ref` 为声明节点 ID，`values.value` 为同类型手填备份。流程上各有一入一出；数据上只有一个同类型 `value` 输入。断开后恢复手填备份；改绑先检查连接与手填兼容性 |
| 运算签名 | 四则：`op` ∈ add/sub/mul/div，输入 `a`、`b`；拼接：`a`、`b` 文本；坐标：`x`、`y`、`z`、`dimension` 与可选 `base`；拆分坐标输出 `x`、`y`、`z`、`base`；物品：`type`、`count`，拆分输出 `type`、`count`；列表：`element`，`items:[{id,value?}]`，行 ID 形如 `r1`；列表输入端口 `item:<id>` 随行 ID 稳定 |
| 精度与边界 | 数字最多 34 位有效数字，scale −64..64；加、减、乘按十进制精确计算，除用 16 位有效数字 `HALF_EVEN`。文本最多 2048 个 UTF-16 单元；列表最多 128 项；序号从 1 开始并保留重复项；单个列表构造最多 128 行 |
| 运行值 | 每步新建求值上下文，同一节点输出共享；访问上限 512 节点、深度 32；当轮变量表以 UTF-8 JSON 计最多 24,576 字节，写入前检查，失败保留旧值。观察记录上限 64 条，超限淘汰最旧；单次网络记录只发送 8 KiB 当前值与 6 KiB 观察 |
| 错误定位 | 格式：`code:消费步骤:上游卡片[:细节]`。`expr_divide_by_zero`、`expr_overflow`、`expr_limit`、`expr_index`（所需序号与长度）、`value_text`、`value_list`、`value_limit`、`value_item`、`value_count`、`value_axis_x/y/z`、`target_*`、`variable_ref`、`variable_linked`、`variable_used` |
| 价格 | 每次移动 1 灵、每次成功赋值 1 灵；声明、读取与普通纯运算不另计费。启动时按工作步骤（移动 + 赋值）预留；赋值提交与移动出发时各扣 1；失败、停止退还未用预留，重试不重复扣已提交步骤。赋值在同一调度轮内推进并有 64 步上限，移动抵达后让出下一 tick |
| 容量 | 图文档 8,128 UTF-8 字节、32 节点、v5 最多 128 条线（其中数据线最多 128 条）；流程为单入口单出口直线，发布要求至少一张移动卡且全部工作节点可达；数据依赖无环 |
| 执行阶段 | `Phase=0` 空闲、`1` 已准备（仅内存，重算值/目标）、`2` 移动中（已计费、票据与目标已锁定）。旧存档无 `Runtime` 时按原 `Inputs` 重建当轮变量；`Paid=true` 的旧移动继续用原目标恢复 |

## 自动检查

Gradle 命令从项目根目录经 `.\tools\gradle_task.ps1` 执行，日志相对 `build/agent-logs/`。

- `test --tests '*Doll*'` 通过 18 个套件共 92 项单测（失败、错误、跳过均为 0），见 [tests.json](evidence/tests.json)。新增 `DollOperationsTest` 12 项、`DollOperationsRuntimeTest` 5 项，`DollGraphTest` 扩至 9 项；日志 `20261215-145337-test.log`。
- 单测覆盖数字精度/除零/溢出/空串/前导零、坐标构造拆分与基准维度、单轴接管与整数移动报错、物品数量校验、列表构造/追加/长度/从 1 取项/越界/重复项/复制独立、乱序节点与连线序列化、互引环与端口类型、草稿未完成与发布必填、共享坐标卡在两步的 80→96 与启动覆盖 90→106、赋值前后停服恢复、轮班 90→106→90→106、缺灵、失败退款、重试、停止与迁移中断。
- `runDollTerminalGameTest` 通过全部 28 项 required（含新增 `operations_dispatch_and_record`），日志 `20261215-145428-runDollTerminalGameTest.log`。新用例验证 v5 能力摘要、三步工作预留与首步 90 的目标、除零在设置步骤的定位。
- `verifyNoTestContent` 通过；`python tools/lang_audit.py` 通过（en/zh 对齐，无缺失 Java 字面量键）；`openspec validate add-doll-variable-operations --strict` 通过。
- 新规划的中英文界面文案与 Patchouli 指导书「运算」页已加入；`DollGraph` 节点尺寸/命中按多行端口计算，中英文键名核对通过动态键检查脚本。

## 客户端走查

- 一期回归：`runClient '-PdollTerminalAcceptance=variables'` 在 `zh_cn`、2560×1080（缩放 2，逻辑 1280×540）下通过全部阶段，日志 `20261215-142907-runClient.log`；三栏卡库页签与变量对话框改动未破坏一期东仓往返操作。
- 二期实机：`runClient '-PdollTerminalAcceptance=operations'` 在 `zh_cn`、1920×1080（缩放 2，逻辑 960×540）下通过，报告 `result=PASS`，日志 `20261215-153740-runClient.log`。走查内容：
  - 卡库「运算」分组加入构造坐标卡，点击卡片打开运算对话框并截图[运算卡对话框](evidence/operations-card.png)，随后撤销回空白草稿。
  - 任务页派工 `升高巡航点`（默认高度 80）并在启动表单把巡航高度改为 90，等待完成后打开执行记录：实际路线为 `120, 90, -30` → `120, 106, -30`，记录含 `90 → 106`，只读图仍为 v5 定义，截图[覆盖 90→106](evidence/operations-record.png)。
  - 返回任务页不修改入参再次派工（表单默认值保持 80），完成后执行记录路线为 `120, 80, -30` → `120, 96, -30`，记录含 `80 → 96`，截图[默认 80→96](evidence/operations-default.png)。
- 早先实机未完成的原因不在产品代码：验收脚本修正期间一直在静默等待两个测试辅助条件。其一，真实服务端模式下任务详情动作是独立按钮控件，而脚本等待的 `taskHits` 只包含列表行内动作（选择/编辑/删除），因此 `start` 永远不会出现；其二，执行记录检查等待的 `actualRoute` 只在非可管理的运行中任务上按需请求，完成后的只读记录走的是编辑图快照，路线应从记录图的 `overrides` 还原。两处测试脚本修正后，实机走查一次通过。

## 双端与重启

- 服务端执行恢复由 `DollOperationsRuntimeTest` 覆盖：在首次移动抵达后、赋值提交前的暂停与重载保持 80 和 2 点预留；恢复后一步内提交 96、记录 80→96 并锁定第二步目标 96；再次重载仍为 96；轮班从启动入参 90 重置，每轮 90→106；除零在提交前失败，保留旧值并退回 2 点预留；停止在赋值阶段退回 2 点预留；迁移导出 `INTERRUPTED` 时运行帧回到启动快照。
- 多人查看沿用一期 `DollTerminalSessions` 租约与广播通道；新增 `record` 字段只读合成，未新增双端专用 v5 脚本，实机双端复测列为剩余项。

## 剩余问题

- 二期实机走查以 `zh_cn`、1920×1080 缩放 2 完成；运算对话框在其他分辨率下的逐项截图与双端 v5 专用脚本尚未补充。语言键、英文文案与指导书文案已通过语言审计。
- 实机脚本验证了卡库、运算卡对话框、启动覆盖、默认值与执行记录；数值精度、列表边界、类型冲突、暂停/重载/轮班等内容由 92 项单测与 28 项 GameTest 覆盖。

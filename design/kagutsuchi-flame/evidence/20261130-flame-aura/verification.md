# 共享仪式核心与炎祭火焰修订验证

2026-11-30。本次所有客户端操作均使用 `build/kagutsuchi-model-preview` 下自动创建的一次性世界。

## 交付内容

- 创造栏九种新空核心（镇魂 T1–T5、炎祭 T0–T3）共用 `gensokyou:model_ritual_core`；`gensokyou:model_ritual_layout` 指定仪式和阶级。名称与背包模型随组件变化。放置、预览取回和中键选取返回完整的组件栈。
- 九条无序配方产出全新组件栈；升级校验原仪式和前一阶。旧分阶物品 ID 只保留兼容，仍可放置、参与正确的升级配方。迁移凭证保持独立的世界唯一记录。
- 模型炎祭改用柔软弯曲火舌，覆盖不同高度的模型表面，炉膛使用更宽的火焰。旧贴图炎柱与硬质火焰尖锥不再绘制；真实燃烧状态控制骨骼与火焰层，不新增持续包，不再发送旧模型烟柱点缀。
- 模型布局、槽序、占位、碰撞和迁移指纹未改。运行快照只明确更新九个 `item` 字段。资产基线增加共享物品模型/生成器，并更新两套配方导出器；设计源 `.py/.json` 的哈希统一忽略 CRLF/LF，运行布局、网格、贴图与可编辑模型仍严格按字节核对。

## 已执行验证

| 命令或场景 | 结果 |
|---|---|
| `tools/gradle_task.ps1 compileJava` | 退出码 0 |
| `tools/gradle_task.ps1 test runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/model-ritual-core-flame-regression` | 退出码 0；JUnit 1632，失败 0，跳过 0；GameTest 91 required，全部通过 |
| `tools/gradle_task.ps1 runClient -PkagutsuchiModelPreview` | 最终日志 `build/agent-logs/20261130-221424-runClient.log`，退出码 0 |
| 九种组件核心客户端外观 | 实际网格顶点、图集与对应旧物品外观逐项相同，九种几何互不相同；逐项名称通过 |
| 炎祭 T0–T3 原 GUI | 真实烧煤、吞燃料、灵力核心充能、燃烧迁移确认及凭证重放均通过 |
| 两套 `export_runtime.py --check` | 退出码 0；原几何/布局继续可复现 |
| `python tools/model_ritual_items.py --check` | 退出码 0；九种组件配方及共享物品模型可复现 |
| `python tools/check_model_ritual_baseline.py --check` | 退出码 0；184 文件，原运行模型/布局/贴图逐字节保持 |
| `python tools/lang_audit.py` | 退出码 0 |

服务端配方回归额外核对：另一仪式、另一阶的同 ID 组件栈不能替代升级原料，旧正确空核心仍可升级，迁移凭证被拒绝，合成不继承输入名称和凭证；组件经过 `ItemStack` 存取仍保持身份。

## 实机截图

[三阶前后对照](kagutsuchi-t3-before-after.png) 只裁切并并列两张实机图，不替换游戏内渲染内容。左侧原图来自上一轮验收；右侧为本次最终客户端结果。

| 阶级 | 待机 | 燃烧 |
|---|---|---|
| T0 | [idle](kagutsuchi-t0-idle.png) | [burning](kagutsuchi-t0-burning.png) |
| T1 | [idle](kagutsuchi-t1-idle.png) | [burning](kagutsuchi-t1-burning.png) |
| T2 | [idle](kagutsuchi-t2-idle.png) | [burning](kagutsuchi-t2-burning.png) |
| T3 | [idle](kagutsuchi-t3-idle.png) | [burning](kagutsuchi-t3-burning.png) |

截图已实际打开检查。此记录不签收多实例性能、低画质实机或第三方着色器兼容；火焰骨骼替换只在游戏客户端渲染时生效，原 Blockbench 源仍保留原始网格以维持已发布布局兼容。

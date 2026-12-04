# 思兼神封 (shiken_circle) 模型接入状态

更新时间/对应提交：2026-12-04（仅模型源与交接已交付，尚未提交/未接入代码）
目标范围：业务 ID `gensokyou:shiken_circle`（非 `omoikane_circle`），model family 暂定 `shiken_circle`，阶级 T1 / T2 / T3（4 / 4 / 4 供位）；已有生存业务接入
开发模式：已有业务接入（本次仅完成美术/模型源设计交付，开发侧接续运行导出与代码接线）

## 下一步（续接先读）

- 当前任务：核定 `shiken_circle` 附魔书按业务逻辑升序折叠的真实 `slotOrder`，运行模型导出器生成运行资产与布局并完成 `BuiltinModelRituals` 登记。
- 文件/符号：`design/shiken-circle/shiken_circle_t{1,2,3}.bbmodel`、`design/shiken-circle/shiken_circle_atlas.png`；接入侧按 `model-ritual-integration` 续接。
- 完成判据：三阶运行资产与布局导出通过 `--check`，无旧模板业务/迁移测试与客户端空满台/核心额外槽实机截图验收通过。
- 阻塞/未知：真实 `slotOrder` 与业务行为类/规则类尚未在设计侧核实（待开发定点核对）；模型源已按稳定 ID `slot_0..slot_3` 给出，不随美术坐标重排业务槽序。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/shiken-circle/build_shiken.py` 生成 `shiken_circle_t1.bbmodel`（议事书案）、`shiken_circle_t2.bbmodel`（藏卷封殿）、`shiken_circle_t3.bbmodel`（智神封印殿）、共享 256×256 图集 `shiken_circle_atlas.png`、五视图预览 `shiken_circle_t{1,2,3}_preview.png`、供位定位图 `shiken_circle_slot_map.png`、并排图 `preview_all_tiers_lineup.png`、`stats.json`。坐标系：16 模型单位/格，原点 `(0,0,0)` 在核心底面，Y 向上，+Z 为正面。
- 导出器与核验：待开发侧核对与运行（设计侧已完成 `outward_mesh` 绕序规范化，三阶 `residual_reversed=0, repaired_caps=0`）。
- 行为/业务 spec：待开发核定（速查表事实：核心额外槽放装备/普通书，4 供盘放附魔书/青金石块，附魔书按业务逻辑升序折叠，整批足额预检；背廊装饰书架不作为额外槽）。
- 规则：待开发核定（允许阶级 T1/T2/T3）。
- 特殊接口：核心额外槽位于中央封案案心（T1 Y=17.7、T2 Y=27.3、T3 Y=35.4，正上方与正面均保留操作净空）；T3 悬置「智神方印」底面位于 Y=77.8（距案面约 2.65 格），不遮挡核心操作。
- 配方开发：未纳入本次模型设计任务。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | 待开发核定 | 4 / `[slot_0, slot_1, slot_2, slot_3]`（映射待开发核定） | `idle`（8.0s 无缝循环） | `design/shiken-circle/shiken_circle_t1.bbmodel` |
| T2 | 待开发核定 | 4 / `[slot_0, slot_1, slot_2, slot_3]`（映射待开发核定） | `idle`（8.0s 无缝循环） | `design/shiken-circle/shiken_circle_t2.bbmodel` |
| T3 | 待开发核定 | 4 / `[slot_0, slot_1, slot_2, slot_3]`（映射待开发核定） | `idle`（8.0s 无缝循环） | `design/shiken-circle/shiken_circle_t3.bbmodel` |

## 体积与交互边界交接

- **静态主体 / 动画装饰分离**：静态主体全部位于 `static_body` 与四个供盘实体中；动态装饰（宣纸封条、靛青符幡、悬浮札记、T2 悬印挂牌、T3 智神方印与四角印翼）均为独立组，不生成默认实体占位。无书轮、无自转环。
- **最大动画包络与净空**：
  - T1：静态 `6.25×3.24×6.56` 格，最大动画包络约 `6.7×3.9×7.0` 格，建议净空 `7×4×7` 格。
  - T2：静态 `10.38×6.35×10.06` 格，最大动画包络约 `10.8×7.0×10.5` 格，建议净空 `11×7×11` 格。
  - T3：静态 `14.0×9.5×14.0` 格，最大动画包络约 `14.4×10.1×14.4` 格，建议净空 `15×11×15` 格（方印呼吸 ±2.2 单位、印翼外扩 ≤2.8 单位，均在净空内）。
- **行走碰撞与动线**：八角阶台与石阶坡道（T1 正面 +Z；T2 三向 +Z/±X；T3 四向 ±Z/±X）建议做简化阶梯/台面碰撞，四周及台间动线畅通。
- **实际点击区域**：中央核心封案与四座独立供盘（`slot_0..slot_3`，每盘上方保留完整供物净空；`preview_item_*` 仅作预览假供物，运行导出剔除）。每座供盘由 `desk_<id>_*` 的底座、案身与托盘组成独立台体，开发导出选中框时按每供位一个覆盖底座/台身/托盘的完整长方体导出（不切分跨格、不混入供物浮动空间及 T3 小亭顶盖）。

## 接入待办（按实际范围勾选）

- [ ] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、背包外观及创造栏；配方/升级另行确认。
- [ ] 非 idle 客户端绑定（如需要）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖 T1/T2/T3 与真实业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/shiken-circle/build_shiken.py` | 通过 / 退出码 0；全阶 `residual_reversed=0, repaired_caps=0` | T1, T2, T3 | `design/shiken-circle/stats.json`、`shiken_circle_t{1,2,3}_preview.png`、`shiken_circle_slot_map.png`、`preview_all_tiers_lineup.png` |

## 剩余风险与交付边界

- 已实现：T1/T2/T3 可编辑 `.bbmodel` 源、共享图集、稳定编号供位定位图、五视图与并排预览图、`idle` 循环动画与本交接单。
- 自动测试通过：仅离线模型生成与 `outward_mesh` 绕序复检通过；无 Java/GameTest 测试。
- 实机验证：未测（待开发侧导出与游戏内验收）。
- 未测/失败/后续待办：运行导出、真实 `slotOrder` 核定、代码登记、自动测试与客户端实机验收均未开始。

# 无尽藏（wujinzang_circle）模型接入状态

更新时间/对应提交：2026-12-05（未提交，仅完成模型设计交付）
目标范围：`gensokyou:wujinzang_circle`，model family 待定（建议 `wujinzang_vault`），T0–T5 全六阶；已有业务接入
开发模式：已有业务接入（本轮仅完成美术/模型源交付，未编写导出器与 Java 接入代码）

## 下一步（续接先读）

- 当前任务：核定 `WujinzangStorage` 真实藏晶槽位/逻辑槽序，并编写 `design/wujinzang-vault/export_runtime.py` 导出 T0–T5 运行网格、布局、`pedestal_body_<id>` 完整选中框与 4 态动画绑定。
- 文件/符号：`design/wujinzang-vault/build_wujinzang.py`、`src/main/java/com/bitsson/gensokyou/ritual/` 下无尽藏相关行为（`WujinzangStorage` 等，待开发定点核对）。
- 完成判据：运行导出可复现（`--check` 通过）、完整选中框导出与 `--check` 通过、四态动画客户端状态机接线及 JUnit/GameTest 与实机截图验收通过。
- 阻塞/未知：真实业务 `slotOrder`、运行态与 `opening`/`active`/`closing` 触发衔接条件、以及真实藏晶在台柱上方 2 格净空内的精确挂接高度待开发侧核定。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/wujinzang-vault/build_wujinzang.py`
  - 源模型：`design/wujinzang-vault/wujinzang_tier_0.bbmodel` ~ `wujinzang_tier_5.bbmodel`（16 模型单位/格，Y 向上，正面 +Z，核心居底面中心 `(0, 0..16, 0)`）
  - 共享图集：`design/wujinzang-vault/wujinzang_atlas.png`（256×256 RGBA，青金黛蓝 × 赤金鎏铜 × 象牙白玉 × 天青琉璃 × 暖金琥珀 × 绯朱宫漆）
  - 预览与定位：`preview_tier_0..5.png`、`preview_all_tiers_lineup.png`、`slot_map_t0_t2.png`、`slot_map_t3_t5.png`、`anim_compare_t5.png`、`stats.json`
- 导出器与核验：尚未编写 `export_runtime.py`（待开发侧接手）。
- 行为/业务 spec：已有业务 `gensokyou:wujinzang_circle`（`toggleable=true`，含 `WujinzangStorage` 台上晶位宿主，待开发侧核对）。
- 规则：`toggleable=true`，允许阶级 T0–T5，累计供位数严格 4/8/16/32/64/128，每台单件容量，台柱顶面无假晶体且正上方保留 ≥2.0 格（32 模型单位）零侵入净空。
- 特殊接口：
  - `pedestal_body_<id>`：每座台柱（含微高差台阶、青金底座、白玉八棱柱、赤金莲托）统一归属独立组，便于导出单盒完整选中框；`slot_<id>` 位于台柱顶面正上方 +12 单位（0.75 格）并在全部 4 个 clip 中保持零位移轨道。
  - 动画状态机：`idle`（6.0s 循环，阖阁静谧态）、`opening`（2.4s，由下而上逐层启阁展开，首尾精确衔接 `idle(0) -> active(0)`）、`active`（4.0s 循环，飞檐翼扇外翻、浮空玉简大幅外扩与潮汐起伏、中庭金莲盛开、顶冠拔升悬跃）、`closing`（2.4s，由顶至底逐层敛藏，首尾精确衔接 `active(0) -> idle(0)`）。
  - 动画最大包络提示：`active` 态下外圈浮空玉简径向额外外扩约 +1.2 格、顶冠宝刹额外拔升约 +2.25 格，导出 `bounds` 须覆盖该动态包络；静态 `stats.json` 仅作参考。
  - 纯视觉可动件（飞檐琉璃翼扇、垂灯流苏、浮空玉简、中庭垂幡、顶冠宝刹）不默认生成世界碰撞代理；底层白玉入口坡道与各层环廊楼板作可行走支撑，具体稀疏代理与碰撞由导出器核定。
- 配方开发：模型设计阶段不含配方，待后续独立玩法任务确认。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | 待定（建议 `wujinzang_t0/v1`） | 4 / `[0..3]`（逻辑槽序待开发核定） | `idle` 6.0s / `opening` 2.4s / `active` 4.0s / `closing` 2.4s | `design/wujinzang-vault/wujinzang_tier_0.bbmodel` |
| T1 | 待定（建议 `wujinzang_t1/v1`） | 8 / `[0..7]`（逻辑槽序待开发核定） | `idle` / `opening` / `active` / `closing` | `design/wujinzang-vault/wujinzang_tier_1.bbmodel` |
| T2 | 待定（建议 `wujinzang_t2/v1`） | 16 / `[0..15]`（逻辑槽序待开发核定） | `idle` / `opening` / `active` / `closing` | `design/wujinzang-vault/wujinzang_tier_2.bbmodel` |
| T3 | 待定（建议 `wujinzang_t3/v1`） | 32 / `[0..31]`（逻辑槽序待开发核定） | `idle` / `opening` / `active` / `closing` | `design/wujinzang-vault/wujinzang_tier_3.bbmodel` |
| T4 | 待定（建议 `wujinzang_t4/v1`） | 64 / `[0..63]`（逻辑槽序待开发核定） | `idle` / `opening` / `active` / `closing` | `design/wujinzang-vault/wujinzang_tier_4.bbmodel` |
| T5 | 待定（建议 `wujinzang_t5/v1`） | 128 / `[0..127]`（逻辑槽序待开发核定） | `idle` / `opening` / `active` / `closing` | `design/wujinzang-vault/wujinzang_tier_5.bbmodel` |

## 接入待办（按实际范围勾选）

- [ ] 核对 `WujinzangStorage` 真实槽序与台上藏晶净空坐标。
- [ ] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确；`pedestal_body_<id>` 完整选中框导出通过 `--check`。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、背包外观及创造栏（配方另行确认）。
- [ ] 客户端 4 态动画绑定（`idle` / `opening` / `active` / `closing`）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖 T0–T5 与真实藏晶存储业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/启停四态动画/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/wujinzang-vault/build_wujinzang.py`：完成 T0–T5 须弥多宝藏阁（多环叠垒重楼、单环内外进退与微高差错落、宫廷内饰锦缎/彩绘/金莲封匣）源模型、共享图集、4 态动画及绕序/净空自动断言。
- 已有用户工作：保留用户对旧版目录的清理结果，本次为按“原多方块 Pro Max 多环叠垒藏宝阁”方向全新重构。
- 输入变化检查：已同步更新 `docs/model-ritual-design-briefs.md` 第 54 行摘要。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/wujinzang-vault/build_wujinzang.py` | 退出码 0；全 6 阶 `reversed_faces=0`、`open_components=0`、`clearance_intrusions=0`（4/8/16/32/64/128 台全检） | T0–T5 | `design/wujinzang-vault/stats.json`、`preview_tier_0..5.png`、`anim_compare_t5.png`、`slot_map_t0_t2.png`、`slot_map_t3_t5.png` |

## 剩余风险与交付边界

- 已实现：T0–T5 可编辑 `.bbmodel` 源模型、共享 256×256 图集、4 态动画、完整选中框 `pedestal_body_<id>` 分组、≥2 格台顶净空与全零反转/零敞口离线断言、全套预览与定位图。
- 自动测试通过：离线模型生成、绕序与净空断言通过；Java/GameTest 未测。
- 实机验证：未测（尚未导出运行资产与客户端接线）。
- 未测/失败/后续待办：运行导出脚本、`WujinzangStorage` 槽序核定、4 态动画客户端绑定、Java 注册与实机验收。

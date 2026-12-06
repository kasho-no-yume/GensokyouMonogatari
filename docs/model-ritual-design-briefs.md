# 待建模仪式：模型设计速查表

核对日期：2026-12-05。范围是仓库已有业务、但未发现仪式主体模型源的仪式；不是“尚未登记运行模型”的名单。共 **0 个生存仪式待建模 + 1 个创造调试仪式单列**；另有 16 个仪式已有模型源，不重复设计，见末表。

## 怎么读最省

- **只做模型设计**：读 `model-ritual-design` skill、本节与“共通硬约束”，再按业务 ID 定位下表的**目标一行**即可；不用通读其他行、Java、旧 pattern、完整 spec 或设计历史。
- 表内已提炼建模所需事实。**硬约束列必须保持；意象 / idle 列是建议，不是已定稿外观**。旧材料只用于理解意象，不要求复制旧阵的方块、尺寸、对称和逐格增量。
- 标有 **⚠** 的项目有真实宿主、空间判定或既有演出耦合：设计侧交清宿主、净空与定位；开发侧针对该接口核对模型接线。**业务已经实现不等于模型适配已经完成**，不能在美术交付中勾选代码/实机验收。
- 若目标已有 `integration-status.md`，续接只补读其“下一步”和本次涉及的段落；不重读整套资料。全新、表外仪式先补玩法契约，不套用本表其他仪式的台数。

## 共通硬约束（与目标一行一起交给设计 agent）

1. `Tn` 是真实业务阶级；供位数是**该阶展开后的累计总量**，不是本阶新增量。`0` 就是不设供盘；不能为了美观减台、补齐缺阶或把多个库存合成一个装饰盘。每个普通祭品台维持单件容量。
2. 每个供位有稳定 ID、定位图及显式 `slotOrder`；外观排列不自动决定业务槽序。保留真实台位、供物显示和点击区域；不能用预览假物代替真实供物。顺序敏感处见目标行，具体映射未交接时标“待开发核定”。
3. 轮廓、对称、朝向与构件组合可自由设计；高阶更大、更华丽。占地按 skill 的建议区间，不把旧阵外包络当新模型硬尺寸。大量供位可分层，但必须给出可走、可操作的动线。
4. 每阶必须有名为 `idle` 的循环。下表只建议其意象；燃烧、充能、召唤等业务态特效另行接线，不能让 idle 恒播“正在工作”的假状态。
5. 分别标注静态主体、动画装饰、最大动画包络、必要净空、行走碰撞和实际点击区域；核心菜单入口可达。纯视觉件不默认占世界格；真实床、蜡烛、藏晶等则不能仅画进网格。
6. 材质/配色词是视觉建议，**不是新增方块清单**。模型设计不制定配方、材料成本或进度门槛；这些由独立玩法/代码任务决定，不凭纹理外观推导。特殊宿主未核实时标待开发核对，不宣称接口已经可用。
7. 每阶交付可编辑源、共享图集、供位编号图、idle 和简短 `integration-status.md`；记录业务 ID、阶级、台数、槽序、clip、源/导出路径、特殊接口及未完成项。只设计模型时不要求读运行框架、编写 Java 或提供配方文件。

## 待建模主表（0 个生存仪式）

业务 ID 均省略 `gensokyou:`。当前仓库全部生存仪式均已有主体模型源，见下方“已有模型源”表。

## 创造调试用途（不默认进入生存建模排期）

| 仪式 / 业务 ID | 阶级 / 累计供位 | 已确认用途与边界 | 可选意象 |
|---|---|---|---|
| 赛尔能源 `sair_energy_circle` | T0 / 0 | 创造调试无限供灵源，成型被动生效；共享核心从创造栏领取，无生存配方。模型源与接入记录：`design/sair-energy/integration-status.md`。 | 已制作小型基岩反应堆，青色悬浮晶体，6 秒浮动 idle。 |

## 已有模型源：不要重复设计

“已登记”仅指查到运行内容登记，不代表本文重新完成了全部验收。

| 状态 | 仪式与当前范围 | 最短续接入口 |
|---|---|---|
| 已有模型且已登记 | 镇魂返照 T1–T5；迦具土炎祭 T0–T3；大山祇 T0–T2 | [`BuiltinModelRituals`](../src/main/java/com/bitsson/gensokyou/ritual/model/BuiltinModelRituals.java)；目标 `design/` 交接。 |
| 已有模型且已登记 | 久久能智神庭、草野姬神花亭、绵津见神之藏、埴山姬神之壤，均 T0–T2 | 各目标 `integration-status.md`；必要时查[四类资源仪式接入记录](../design/resource-model-integration.md)，不用预读全文。 |
| 已交付模型、待代码接入 | 源初造化 T0–T5；供位 8/16/24/32/40/48 | [`design/zaohua-orrery/integration-status.md`](../design/zaohua-orrery/integration-status.md)；不要因未登记就重新建模。 |
| 已交付模型、待代码接入 | 忘川灯坛 `bousen_circle` T1–T3；供位 16/32/64（整数高度平顶烛台 + `idle`/`active` 双动画） | [`design/bousen-lantern-altar/integration-status.md`](../design/bousen-lantern-altar/integration-status.md)；真实蜡烛宿主与运行态绑定待开发接入。 |
| 已有模型且已登记 | 付丧之冢 `tsukumogami_no_tsuka` T0–T2；供位 4/8/12 | [`design/tsukumogami-mound/integration-status.md`](../design/tsukumogami-mound/integration-status.md)；登记、验收证据与剩余事项见状态单。 |
| 已有模型且已登记 | 丰穰神的献礼 `houjouno_teihou_circle` T0–T2；供位 4/8/12（田畔种匣坛 → 稻穗注连棚 → 高床谷仓神亭 + `idle` 动画） | [`design/houjouno-teihou/integration-status.md`](../design/houjouno-teihou/integration-status.md)；运行导出、三阶业务/迁移及客户端已验收；模型核心暂无生存配方。 |
| 已接入模型、验收状态见交接 | 众生余录 `shujou_yoroku_circle` T0–T2；供位 4/8/12（众生抄录台 → 博物典籍阁 → 万象余录殿 + `idle` 动画）；T2 两道装饰环已移除 | [`design/shujou-yoroku/integration-status.md`](../design/shujou-yoroku/integration-status.md)；运行导出、共享核心、原业务与验证入口已接线。 |
| 已接入并验收 | 少名渡汤 `sunako_circle` T1–T3；供位 4/4/8（煎汤石灶 → 渡汤药亭 → 少名渡汤阁 + `idle` 动画） | [`design/sunako-apothecary/integration-status.md`](../design/sunako-apothecary/integration-status.md)；运行资产、独立规则、核心试剂槽及原位炼药已接入；16项无旧阵世界测试与三阶客户端 GUI/迁移验收通过，生存配方未纳入。 |
| 已交付模型、待代码接入 | 思兼神封 `shiken_circle` T1–T3；供位 4/4/4（思兼议事书案 → 思兼藏卷封殿 → 思兼智神封印殿 + `idle` 动画，无书轮） | [`design/shiken-circle/integration-status.md`](../design/shiken-circle/integration-status.md)；三阶源模型、共享图集、定位图与绕序复检已交付，待运行导出与代码接入。 |
| 已交付模型、待代码接入 | 八百万神恩 `kami_no_megumi_circle` T1–T5；供位 4/8/12/16/20（神恩初坛 → 御镜拜庭 → 紫宸神殿 → 八百万神庭 → 高天原降神殿 + `idle` 6.0s 循环与 `blessing` 5.0s 进阶/洗练一次性演出动画） | [`design/kami-no-megumi/integration-status.md`](../design/kami-no-megumi/integration-status.md)；五阶源模型、共享图集、完整选中框分组、定位图、5 秒演出分镜与全零反转绕序复检已交付，待运行导出与代码接入。 |
| 已交付模型、待代码接入 | 百鬼夜行 `hyakki_yagyo_circle` T1–T3；供位 4/8/8（夜行鸟居 → 百鬼山道 → 百鬼夜行·大祭 + `idle` 6.0s 循环；核心上方光柱/出生圆柱无几何，不含黑红球） | [`design/hyakki-yagyo/integration-status.md`](../design/hyakki-yagyo/integration-status.md)；逻辑槽序、召唤锚点与运行导出待开发接入。 |
| 已交付模型、待代码接入 | 结界破坏仪式 `barrier_break_circle` T2；供位 8（裂隙钉笼·破界仪：破碎古镜框 + 四隅斜插结界钉与垂符 + 外围黑曜笼肋 + 南北宽坡道 + `idle` 6.0s / `opening` 10.0s / `open_idle` 6.0s 三套动画） | [`design/barrier-break-circle/integration-status.md`](../design/barrier-break-circle/integration-status.md)；T2 源模型、共享图集、`pedestal_body_0..7` 完整选中框分组、单阶供位与核心正上方 2 格主门位净空定位图、三态动画无缝衔接与全零反转/零敞口绕序复检已交付，待运行导出与代码接入。 |
| 已交付模型、待代码接入 | 无尽藏 `wujinzang_circle` T0–T5；供位 4/8/16/32/64/128（初藏玉匣坛 → 紫金八角藏亭 → 重檐多宝亭 → 三叠藏珍楼 → 重楼叠环宝阁 → 无尽须弥大宝阁；原多方块多环叠垒重楼 Pro Max 化 + 青金赤金白玉琉璃华丽宫廷内饰 + 单环花瓣错落与微高差布局 + T2 起连续环形楼梯、24 单位宽双侧围栏走廊、出口栏杆让位与楼层围栏 + `idle` 6.0s / `opening` 2.4s / `active` 4.0s / `closing` 2.4s 四态动画；台柱顶无假晶体且上方 ≥2 格零侵入净空） | [`design/wujinzang-vault/integration-status.md`](../design/wujinzang-vault/integration-status.md)；T0–T5 源模型、共享图集、`pedestal_body_<id>` 完整选中框分组、分阶供位定位图、`idle` vs `active` 动静与内饰特写对比图及全零反转/零敞口/≥2 格净空断言已交付，待运行导出与代码接入。 |
| 已交付模型、待代码接入 | 七色人形操演阵 `doll_orchestration_circle` T3–T5；供位 16/32/64（爱丽丝提线工房 → 魔导傀儡剧场 → 七色大歌剧院；白墙深胡桃木构与共边连续蓝绿青铜瓦顶、中央操偶师指挥谱台、分层马蹄形回廊与东西外翼弧形阶梯/转向平台/入廊桥道 + `idle` 6.0s 无缝循环：七色绕线轴往复卷线、悬吊傀儡操偶十字架倾摆、暖灯微晃与 T5 华盖主吊灯呼吸微浮；台位保留真实人形展示净空且不按颜色限制任务） | [`design/doll-orchestration/integration-status.md`](../design/doll-orchestration/integration-status.md)；T3–T5 源模型、共享图集、完整选中框分组、楼层动线图、并排/建筑特写已交付；楼梯穿墙/入口堵塞与屋面接缝已修正，附 `circulation.json`、离线玩家体积通行与缺陷注入回归。待运行导出、碰撞接入及实机验收。 |

## 维护与事实来源（设计 agent 默认不读）

- 阶级和台数：[`rituals/<业务ID>.json`](../src/main/resources/data/gensokyou/rituals/) 的 `tiers`、`levels[].adds` 和 palette；用 [`validate_ritual_pattern.py`](../tools/validate_ritual_pattern.py) 的 `parse_entry` / `expand_entry` **逐阶展开并累计**，按祭品台谓词计数，不能只数 `P` 字符或当前层。
- 模型状态：[`BuiltinModelRituals`](../src/main/java/com/bitsson/gensokyou/ritual/model/BuiltinModelRituals.java) + `design/` 的实际主体 `.bbmodel` 与交接；旧 pattern 脚本、人形实体模型、预览页面不算仪式主体模型源。盘点合计：7 个已登记 + 3 个已有源待接入/核对 + 17 个生存待建模 + 1 个调试 = 28 个业务。
- 用途/意象：[`zh_cn.json`](../src/main/resources/assets/gensokyou/lang/zh_cn.json) 的仪式名称与书本文案；行为事实以 [`RitualBehaviors`](../src/main/java/com/bitsson/gensokyou/ritual/RitualBehaviors.java) 指向的当前行为为准。旧文案中“忘川少一灯即全停”等描述不能覆盖现行逻辑；右列是基于用途整理的可选美术方向。
- 特殊接口仅需定点核对：`BousenLanterns` / `BousenBehavior`（真实蜡烛与序）；`WujinzangStorage`（台上晶位）；`YumewatariBehavior.scanRect/scanBeds`（床区）；`ReiyokuBehavior.insideBath` + [`GensokyouServerConfig`](../src/main/java/com/bitsson/gensokyou/config/GensokyouServerConfig.java)（默认半径 3、高差 0…2）；`YaoyorozuGraceService.performAnchor`、`BarrierBreakBehavior.mainPortalPos`、`SummonBossEffects`（玩家/门/BOSS 净空）。这些是开发核对入口，不是设计前置阅读包。
- 新增主体模型后将目标从主表移到“已有模型源”，以实际交付阶级为准；业务阶级、台数或特殊宿主改变时由该改动同步更新目标行与核对日期。表外未知项只补目标契约，不重新扫描全仓；未核实的槽序/适配/验收始终保持待办。

# 待建模仪式：模型设计速查表

核对日期：2026-12-03。范围是仓库已有业务、但未发现仪式主体模型源的仪式；不是“尚未登记运行模型”的名单。共 **15 个生存仪式待建模 + 1 个创造调试仪式单列**；另有 12 个仪式已有模型源，不重复设计，见末表。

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

## 待建模主表（15 个生存仪式）

业务 ID 均省略 `gensokyou:`。同一行的阶级与供位数**按位置一一对应**；名称不作为程序标识。

| 仪式 / 业务 ID | 阶级 | 累计供位数 | 硬约束：用途、操作与特殊接口 | 可选设计意象 / idle 方向 |
|---|---|---|---|---|
| 金山彦命煅炉 `kanayamahiko_circle` | T0/T1/T2 | 8/16/32 | 台面是实际加工输入，复用熔炉/烟熏炉/高炉配方；保留逐盘取放、加工显示与落物空间。旧阵原版炉不是新增独立库存的理由；模型改形不改配方、并发和产出。目录里的 `gen_kanayamahiko.py` 只是旧 pattern 生成器。 | 和风锻冶场、煅炉、风箱、铜箍与矿石火道；深板岩/铜/炉橙。idle：风箱或炉饰小幅运动，工作火焰另接状态。 |
| 少名渡汤 `sunako_circle` | T1/T2/T3 | 4/4/8 | 台上每位放 1 瓶三途川水，产物原位替换；试剂在核心 GUI 额外槽，不占供盘。一次一批、灵力不足可部分产出；不为造型新增真实酿造台/额外试剂盘依赖。 | 渡汤药亭、汤锅、药柜、瓶架与桥；深木/玄石/汤青。idle：锅盖、药签或吊架微动，供瓶位置稳定。 |
| 思兼神封 `shiken_circle` | T1/T2/T3 | 4/4/4 | **ID 是 `shiken_circle`，不是 `omoikane_circle`**。装备/普通书在核心额外槽；供盘放附魔书/青金石块。附魔书按业务逻辑升序折叠，槽序不能随美术坐标重排；整批足额预检，不把展示书架变成额外槽。 | 议事书案、封印书轮、卷轴、智神印章；木/铜绿/靛青。idle：装饰纸页或印环缓动。 |
| 星移之仪 `seii_circle` | **T1/T3/T5** | **4/12/20** | 只做这三个非连续阶级，不补 T0/T2/T4。增幅核在核心 GUI 额外槽 0，所有供盘留给催化剂。留核心上方星轨/光柱的净空；采纳/保留在 GUI，不能把模型装饰做成额外功能台。目录里的 `gen_seii.py` 只是旧 pattern 生成器。 | 浑天仪、星盘、可重排命轨与铜制刻环；旧铜/铜绿/紫晶。idle：多轴星环错速转，光柱通道不被实心顶盖堵住。 |
| 八百万神恩 `kami_no_megumi_circle` | T1/T2/T3/T4/T5 | 4/8/12/16/20 | **⚠ 玩家升阶/洗练演出**。祭品与玩家演出位分开；现有演出会在核心正上方 Y+1…Y+8 搜索脚/头连续两格空气并悬浮玩家。留中央人形包络、进出路与上方雷光/光柱净空，不能把玩家钉进模型装饰。 | 神恩祭殿、御座、神镜与层叠纸垂；深木/白石/金紫。idle：神镜、幡穗轻动；升阶演出不是恒定 idle。 |
| 结界破坏仪式 `barrier_break_circle` | T2 | 8 | **⚠ 真实隙间门位**。被动蓄满且祭品齐备即吞祭品并闩锁开门，无普通启停、无灵力核心槽。主门位为核心正上方 2 格，须留门体和玩家通行净空；供能沿既有共鸣/归元链路，不加本地电池入口。 | 裂隙笼、结界钉、撬开的紫色空间、破碎镜框；哭泣黑曜/紫晶/白石。idle：外侧封环或垂饰轻动，不恒播已开门。 |
| 百鬼夜行 `hyakki_yagyo_circle` | T1/T2/T3 | 4/8/8 | **⚠ BOSS 降临区**。按召唤即吞供品，随后充能、黑红球爆散、金色光柱；不是普通启停。召唤锚点在核心上方，现有逻辑沿 Y 寻空；留中心光柱、实体出生和离坛空间，不用实体顶盖封住生成柱。 | 夜行鸟居、山道石灯、鬼面幡与召魂台；黑石/深木/黑红/金。idle：灯、幡轻摆，黑红球仅充能态。 |
| 无尽藏 `wujinzang_circle` | T0/T1/T2/T3/T4/T5 | 4/8/16/32/64/128 | **⚠ 每供位上方 1 格是实际藏晶宿主，数量与供位一一对应**。库存留在晶内，核心只是统一终端；停机仍托管隐藏，降级退出/结构失效后原位独立。为全部晶格预留真实世界位置与恢复空间，不得压成一颗假大晶；分段顺序、点击与模型适配交开发核对。 | 晶库、宝塔式仓储、嵌晶库壁、折叠库房；深石/紫晶/金与白石。idle：非库存装饰环慢转，真实晶位不漂移。 |
| 七色人形操演阵 `doll_orchestration_circle` | T3/T4/T5 | 16/32/64 | 人形从台位接任务，支持等待/重复/通知/取放/合成；每个工位保留真实人形展示和操作，不按颜色新增任务种类限制。高阶大量工位可分层，层间须可达。已有旧阵蓝图/编辑器和人形预览图，**没有仪式主体 bbmodel**。 | 爱丽丝工房与操偶剧场、线轴、七色细丝、白墙木作与蓝绿屋顶。idle：线轮/吊饰缓动；台上真实人形不被假装饰替代。 |

## 创造调试用途（不默认进入生存建模排期）

| 仪式 / 业务 ID | 阶级 / 累计供位 | 已确认用途与边界 | 可选意象 |
|---|---|---|---|
| 赛尔能源 `sair_energy_circle` | T0 / 0 | 创造调试无限供灵源，成型被动生效，无配方/启停；旧阵是核心+同层八邻基岩。是否需要正式模型、如何保留创造专用门槛须另行指定，不能因为新外观将其变成生存无限发电机。 | 小型测试反应堆、清楚的调试标识；idle：能源环缓转。 |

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

## 维护与事实来源（设计 agent 默认不读）

- 阶级和台数：[`rituals/<业务ID>.json`](../src/main/resources/data/gensokyou/rituals/) 的 `tiers`、`levels[].adds` 和 palette；用 [`validate_ritual_pattern.py`](../tools/validate_ritual_pattern.py) 的 `parse_entry` / `expand_entry` **逐阶展开并累计**，按祭品台谓词计数，不能只数 `P` 字符或当前层。
- 模型状态：[`BuiltinModelRituals`](../src/main/java/com/bitsson/gensokyou/ritual/model/BuiltinModelRituals.java) + `design/` 的实际主体 `.bbmodel` 与交接；旧 pattern 脚本、人形实体模型、预览页面不算仪式主体模型源。盘点合计：7 个已登记 + 2 个已有源待接入/核对 + 18 个生存待建模 + 1 个调试 = 28 个业务。
- 用途/意象：[`zh_cn.json`](../src/main/resources/assets/gensokyou/lang/zh_cn.json) 的仪式名称与书本文案；行为事实以 [`RitualBehaviors`](../src/main/java/com/bitsson/gensokyou/ritual/RitualBehaviors.java) 指向的当前行为为准。旧文案中“忘川少一灯即全停”等描述不能覆盖现行逻辑；右列是基于用途整理的可选美术方向。
- 特殊接口仅需定点核对：`BousenLanterns` / `BousenBehavior`（真实蜡烛与序）；`WujinzangStorage`（台上晶位）；`YumewatariBehavior.scanRect/scanBeds`（床区）；`ReiyokuBehavior.insideBath` + [`GensokyouServerConfig`](../src/main/java/com/bitsson/gensokyou/config/GensokyouServerConfig.java)（默认半径 3、高差 0…2）；`YaoyorozuGraceService.performAnchor`、`BarrierBreakBehavior.mainPortalPos`、`SummonBossEffects`（玩家/门/BOSS 净空）。这些是开发核对入口，不是设计前置阅读包。
- 新增主体模型后将目标从主表移到“已有模型源”，以实际交付阶级为准；业务阶级、台数或特殊宿主改变时由该改动同步更新目标行与核对日期。表外未知项只补目标契约，不重新扫描全仓；未核实的槽序/适配/验收始终保持待办。

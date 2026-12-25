## Why

魔法森林最重要的远景应当引人走近，进入之后还应值得飞一圈。现有断冠空树把主要路线压在六段折返梯上，决斗台截断了枝干，解完水尺、登顶作战还需返回半腰领奖；森林里已经出现的黑水菌洼、星冠高林和旧测绘痕迹恰好可以在这里汇成一次完整的探险。

## What Changes

- **断冠古树·逆雨之庭**：雷击劈开一株星冠木，半边旧冠横卧林地，另一半托着新芽。第一次走出倒木时，玩家望见黑水潭里的雨向上落。两道水脉复苏后，玩家循雨登冠，最终让古树开花。
- **A · 独立新版结构**。重新制作整体轮廓、地形、室内外空间、游线、设施与装饰。交付可再生成的图纸、独立 NBT、按站点偏移的分件、GLC3、预览机位、锚点清单及结构实测。放在 `design/magic-forest/inverse-rain/`。以 [交接页](../../../design/magic-forest/inverse-rain/README.md) 和导出的坐标为后续起点。
- **B · 开发环境接入**：用户确认以开发世界验证新版选址、仿地形、保护、颜色、调试传送、观测镜剪影与任务锚点。正式新世界默认 v1，现存实例按各自保存的版本续建。[开发入口](../../../docs/forest-landmark-worldgen.md#inverse-rain-development-world)。
- **C · 后续玩法**：将背诵水尺组合改为观察水痕、调节水闸；用横枝测绘站的守卫和可读扫束构成立体遭遇。两支任意顺序，完成后从树心通过逆雨天井升到花庭。步行、飞行分别成立，允许从树冠倒着发现线索。
- **D · 后续终幕**：花庭由原创古树妖精守护，结合落蕊、逆雨与雷痕打出阶段变化；开放花心主奖与回潭出口。个人纪念物「逆雨灯」、剖面测绘图及阶段素材取代单调的主奖。难度、经济数值和新增素材单独试玩确认。

## Capabilities

### New Capabilities

- `inverse-rain-tree`: 魔法森林巨树的独立建筑交付、探索空间和版本化世界接入契约。
- `inverse-rain-expedition`: 双脉探索、天井穿行、花庭决战、常驻复苏与个人奖励。

### Modified Capabilities

现行 `magic-forest-exploration` 已将地牢留给独立设计；沿用其有效目标、观测引导、森林生态与两宅契约。

## Impact

- 本轮输入：项目结构编译、地标染色与 `tools/preview_landmark.py`，以及已注册方块。交付与分发资源隔离，可直接用离线预览器打开。新增内容不要求先生成旧人偶阵庭。
- 未来生产切换涉及 `worldgen/forest`、`worldgen/forest/dungeon`、`ForestTelescope`、`ForestTelescopeScreen`、地标同步、探针、调试指令、存档、客户端效果、物品与本地化。旧主匣反推站点、旧光束坐标、旧进度位及旧色表均绑定旧版，不能通过覆盖同名 NBT 迁移。
- [详细设计与决策](design.md) · [分期清单](tasks.md) · [建筑契约](specs/inverse-rain-tree/spec.md) · [玩法契约](specs/inverse-rain-expedition/spec.md)。下一会话先读交接页，按已获授权的阶段继续。

# 绵津见神之藏（`gensokyou:watatsumi_circle`）0~2 阶模型仪式设计交接单

> 对应规范：`model-ritual-design`；共享图集：`watatsumi_atlas.png`（256×256）；模型格式：Blockbench `free`（连续多边形 `mesh` + 旋转 `cube`）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于放置格底面中心，**正面朝南（+Z）**。

---

## 1. 原仪式功能、阶级与供位核对（依据 `watatsumi_circle.json` & `WatatsumiBehavior.java`）

- **仪式定位**：**0~2 阶**（`tiers: [0, 1, 2]`）可开关（`toggleable: true`）独立海洋渔获转化仪式（海之神・原版钓鱼池 + 数据驱动海洋特产池 + 2 阶埋藏宝藏大奖）。
  - 消耗祭品台上的合规钓鱼竿（`#gensokyou:fishing_rods`）与灵力（`4000 × 4^L`），1 阶及以上解锁钓鱼宝藏子表与海洋特产池（指导书/花精之滴作为不消耗信物解锁幻想乡低/高阶带），2 阶额外概率触发整表埋藏宝藏；接入仅替换结构表示，不改动 `WatatsumiBehavior` 数值与光柱逻辑。
- **祭品台数量核实（严格一致：三阶恒定 4 座！）**：经核查 `data/gensokyou/rituals/watatsumi_circle.json`：
  - **0 阶**：**4 座**（`['P', 0, 0, 3]`）→ `slot_0` ~ `slot_3`
  - **1 阶**：**4 座**（`level 1` 无新增 `P`）→ `slot_0` ~ `slot_3`
  - **2 阶**：**4 座**（`level 2` 无新增 `P`）→ `slot_0` ~ `slot_3`
- **规范槽序映射（严格遵循原阵 `(y, z, x)` 排序）**：
  - **0 / 1 / 2 阶（均为 4 座）**：`slot_0` 北、`slot_1` 西、`slot_2` 东、`slot_3` 南
- **占位假物规范**：所有预览钓鱼竿（含红白浮标）与海珠信物均以 `preview_item_*` 命名，位于 root 直属 `slot_i` 骨骼下，运行时导出器剔除。

---

## 2. 0~2 阶形体包络、尺寸与交互动线总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 实际静态包络（宽×深×高，格） | 动画最大包络（格） | 必要净空（格） | 祭品台数 | 玩家动线与交互说明 |
|---|---|---|---|---|---|---|---|
| **0 阶** | **潮汐石池小祠**（八边海晶潮池 + 正南木栈缓坡 + 西北珊瑚礁岩尖峰 + 东北浮木系缆灯柱 + 4 座鹦鹉螺贝供台） | `watatsumi_tier_0.bbmodel` | `4.38 × 4.73 × 2.20` | `4.78 × 5.13 × 2.80` | `5 × 6 × 3` | **4** (`slot_0..3`) | 正南木栈坡走入，4 座海贝供台环绕中央漩涡潮池，正上方敞开供渔获空投。 |
| **1 阶** | **海龙栈桥潮祠**（十二边暗海晶蓝冰港池 + 四向深橡木栈桥 + 西北氧化铜海门与海浪飞拱 + 东北双吊海晶灯桅杆 + 4 座暗海晶贝台） | `watatsumi_tier_1.bbmodel` | `8.00 × 8.00 × 3.70` | `8.40 × 8.40 × 4.30` | `9 × 9 × 5` | **4** (`slot_0..3`) | 四向木栈桥直通 4 座正方供台与中央石英潮台，步行无须涉水跳跃。 |
| **2 阶** | **绵津见龙宫海藏殿**（十六边深板岩蓝冰环壕龙宫广场 + 四向石英铜栏拱桥 + 正南氧化铜鎏金海鸟居 + 西北重檐龙宫阁与巨浪飞拱 + 东北灯塔海晶尖塔 + 4 座鎏金巨贝礼台） | `watatsumi_tier_2.bbmodel` | `11.81 × 11.81 × 6.56` | `12.21 × 12.21 × 7.16` | `13 × 13 × 8` | **4** (`slot_0..3`) | 四向拱桥跨过蓝冰海壕直入龙宫中庭，正南海鸟居悬金铃；4 座鎏金巨贝供台对称矗立于中庭四方，通透开阔。 |

---

## 3. 静态主体、动画装饰、碰撞与点击区域分离规格

1. **静态主体（`static_body` + `pedestal_body_*`）**：潮池/海壕台基、石英宫台、木栈桥/石英拱桥、珊瑚礁岩、海鸟居、龙宫重檐阁、巨浪飞拱与灯塔尖塔。
2. **动画装饰（不默认建碰撞/代理 BE）**：
   - T0：`t0_pearl_core`、`t0_lantern_swing`、`slot_0..3`
   - T1：`t1_pearl_core`、`t1_tide_orbit`、`t1_lantern_l/r`、`slot_0..3`
   - T2：`t2_pearl_core`、`t2_tide_orbit_in/out`、`t2_torii_bell`、`t2_torii_lan_l/r`、`slot_0..3`
3. **行走碰撞**：台基、池底、四向栈桥/拱桥、龙宫台座、灯塔与鸟居柱基建简化碰撞；高空飞拱、悬铃、海晶吊灯与悬浮潮环不设阻塞碰撞。
4. **实际点击区域与自动化端点**：三阶恒定 4 处海贝供台映射至真实祭品台；主体部位打开原 `RitualCoreMenu`。
5. **必要净空**：`5×6×3` / `9×9×5` / `13×13×8` 格。

---

## 4. 无缝 `idle` 动画与几何评估

| 阶次 | 周期 | 静态面 | 动态面 | 总面数 | 元件数 | 动画摘要 |
|---|---|---|---|---|---|---|
| **0 阶** | `6.0 s` | 284 | 36 | **320** | 11 mesh / 6 cube | 潮珠核缓浮自转、铁链海晶灯轻摆、`slot_0..3` 缓浮自转 |
| **1 阶** | `8.0 s` | 440 | 122 | **562** | 19 mesh / 18 cube | 龙珠核自转、6 枚海晶/珊瑚碎晶公转、双铁链海晶灯轻摆、`slot_0..3` 缓浮自转 |
| **2 阶** | `12.0 s` | 765 | 206 | **971** | 34 mesh / 31 cube | 海洋之心龙珠自转、内外双轨潮汐环、海鸟居金铃与双灯轻摆、`slot_0..3` 缓浮自转 |

---

## 5. 0~2 阶生存无序合成配方（`recipes.json`，≤ 9 格）

> 注：因绵津见神三阶恒定为 4 座祭品台，1 阶/2 阶升级配方不重复要求额外祭品台，改为对应海洋/龙宫建筑材料。

| 阶次 | layout ID | 无序配料（9 格） |
|---|---|---|
| **0 阶** | `gensokyou:watatsumi_sanctuary` | `ritual_core` ×1 + `ritual_stone_0` ×2 + `ritual_pedestal` ×2 + `minecraft:prismarine_bricks` ×1 + `minecraft:blue_ice` ×1 + `minecraft:fishing_rod` ×1 + `minecraft:lantern` ×1 |
| **1 阶** | `gensokyou:watatsumi_sanctuary_t1` | `watatsumi_sanctuary` ×1 + `ritual_stone_1` ×2 + `minecraft:dark_prismarine` ×1 + `minecraft:sea_lantern` ×1 + `minecraft:waxed_oxidized_copper` ×1 + `minecraft:chain` ×1 + `gensokyou:spirit_iron` ×2 |
| **2 阶** | `gensokyou:watatsumi_sanctuary_t2` | `watatsumi_sanctuary_t1` ×1 + `ritual_stone_2` ×2 + `minecraft:quartz_block` ×1 + `minecraft:gold_block` ×1 + `minecraft:sea_lantern` ×1 + `minecraft:waxed_copper_block` ×1 + `gensokyou:star_silver` ×1 + `gensokyou:refined_cinnabar` ×1 |

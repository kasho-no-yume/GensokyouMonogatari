# 月影水镜（`gensokyou:tsukikage_circle`）T0~T1 结构模型设计交接单

> 对应规范：`model-ritual-design` 与 `docs/model-ritual-design-briefs.md`；共享图集：`tsukikage_circle_atlas.png`（256×256）；模型格式：Blockbench `free`（连续多边形 `mesh` + 旋转 `cube`，全部 `mesh` 均已通过 `design/_mesh_winding.py` 的 `outward_mesh` 外法线绕序校验）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于核心放置格底面中心，**正面朝南（+Z）**。

> **关于原速查表源模型路径的核对说明**：`docs/model-ritual-design-briefs.md` 第 46 行曾记录旧交接入口 `design/tsukikage-monument/`（T0–T3），但核对当前工作树（2026-12-02）中并无该目录或任何 `tsukikage` `.bbmodel` 文件。因此本次严格依据当前业务有效阶级（**T0 / T1**）与累计供位数（**0 / 4**）从零完成可编辑源模型交付，不擅自新增 T2/T3 业务阶级。

---

## 1. 业务硬约束与设计方向核对

- **业务 ID**：`gensokyou:tsukikage_circle`
- **当前业务阶级**：**T0 / T1**
- **累计供位数**：**0 / 4**（T0 严格不设供盘；T1 设 4 个稳定编号供位 `slot_0..slot_3`，每盘保持单件容量与真实供物显示空间）
- **玩法边界**：按月时运转，日落始明、夜半盈满、破晓隐没；不制定配方、材料成本或进度门槛；`idle` 保持清谧观照氛围，不假冒“正在工作”的强发光发电态。
- **视觉意象**：以「月映静水、古镜照影」为核心语言，采用青灰玄石 + 月白寒玉 + 澄净深水镜面 + 涟漪银纹 + 素银古镜框 + 冰蓝月华晶，造型低伏舒展、含蓄清澈，与日轮天台的高昂暖金形成鲜明对位。

---

## 2. T0~T1 形体包络、尺寸与供位总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 静态包络（宽×深×高，格） | 最大动画包络（格） | 必要净空（格） | 累计供位数 | 动线与可达性 |
|---|---|---|---|---|---|---|---|
| **T0** | **映月浅镜盘**（十二角青灰玄石浅水盘 + 镜面静水与双圈涟漪 + 正南月白石踏步短桥 + 中央月相观照座 + 北侧半沉式古银新月镜拱与悬垂银月 + 东西寒霜角灯） | `tsukikage_circle_tier_0.bbmodel` | `4.25 × 4.59 × 3.10` | `4.65 × 4.99 × 3.70` | `5 × 5 × 4` | **0** | 正南 `+Z` 月白石桥直通中央核心观照座；水盘四周低矮开阔，视野无遮挡。 |
| **T1** | **澄泓月影水镜**（十六角双层水镜大池 + 外环观月石廊 + 正南宽石桥与内池踏步 + 四座浮水莲瓣月石供台与对角汀步 + 北侧双环古银照月镜门 + 悬浮清月宝珠与月相刻度银环） | `tsukikage_circle_tier_1.bbmodel` | `7.42 × 7.75 × 5.15` | `7.82 × 8.15 × 5.75` | `8 × 9 × 6` | **4** | 正南 `+Z` 宽石桥直抵核心座；外环石沿贯通四周，4 条对角汀步分别连接 NW/NE/SW/SE 浮水供台，行进流畅不落水。 |

### T1 供位坐标与编号（`slot_map.png`）

模型单位（16 units = 1 block），坐标为供物悬浮中心（台面位于 `Y - 5.2` 处）：

| 稳定 ID | 方位标签 | 供物中心 `(X, Y, Z)`（模型单位） | 对应格偏移（近似） | 逻辑 `slotOrder` |
|---|---|---|---|---|
| `slot_0` | NW | `(-33.0, 24.0, -33.0)` | `(-2.06, +1.50, -2.06)` | 待开发核定（默认 `[slot_0, slot_1, slot_2, slot_3]`） |
| `slot_1` | NE | `( 33.0, 24.0, -33.0)` | `(+2.06, +1.50, -2.06)` | 待开发核定 |
| `slot_2` | SW | `(-33.0, 24.0,  33.0)` | `(-2.06, +1.50, +2.06)` | 待开发核定 |
| `slot_3` | SE | `( 33.0, 24.0,  33.0)` | `(+2.06, +1.50, +2.06)` | 待开发核定 |

> 模型内 `slot_0..slot_3` 组中的 `preview_item_*` 仅用于预览供物高度与间距，导出运行资产时必须剔除，由运行期真实供物渲染替代。

---

## 3. 静态主体、动画装饰、碰撞与点击区域分离规格

1. **静态主体（`static_body`）**：
   - 水盘池体与池沿（`t0_basin_*`、`t1_outer_basin` / `t1_outer_rim` / `t1_inner_basin`）、静水镜面（`t0_water_surface`、`t1_outer_water`）、正南石桥与踏步（`*_front_step` / `*_bridge*`）、T1 四向对角汀步（`t1_ped_walk_*` / `t1_ped_step_in_*`）、中央核心观照座（`*_core_seat`）、北侧古银镜拱与石墩（`t0_mirror_*`、`t1_gate_*`、`t1_mirror_gate_*`）、角灯（`*_lantern_*`）及 T1 四座浮水莲瓣供台（`pedestal_0..3_*`）。
2. **动画装饰（均为 `root` 直属骨骼，纯视觉，不生成实体占位或碰撞）**：
   - T0：`t0_ripple_inner` / `t0_ripple_outer`（水面双圈银蓝涟漪）、`t0_moon_crescent`（镜拱悬垂素银新月）、`t0_reflection_glint`（水面月影微光）。
   - T1：`t1_ripple_ring_0..2`（内外池三层同心涟漪）、`t1_moon_phase_ring`（内池上方缓慢旋转的月相银质刻度环）、`t1_mirror_frame_inner`（镜门内悬镜双环）、`t1_moon_orb`（悬浮清月宝珠）。
3. **行走碰撞建议**：
   - 水盘外池底与池沿、正南石桥/阶梯、T1 对角汀步、中央核心座、北侧镜门底墩与 T1 四座浮水供台生成简化可行走/站立碰撞（水面本身可按浅盘底面或平齐水面做平缓通行面，避免玩家卡入池边）。
   - 高空古银镜拱、侧灯新月饰、悬镜环、涟漪环与全部动画骨骼不生成阻挡通行的实体墙。
4. **实际点击区域**：
   - **核心菜单入口**：中央 `*_core_seat` 及业务核心锚点 `(0, 0, 0)` 保持可达、可点击。
   - **供盘交互（仅 T1）**：`pedestal_0..3` 顶面微缩水镜供盘及上方供物区保留独立点击代理与真实供物展示。

---

## 4. `idle` 无缝循环动画规格

遵循「缓慢涟漪、倒影微颤、月光呼吸，不表现正在工作状态」的静谧原则：

| 阶次 | Clip 名 | 周期 | 静态面 | 动态面 | 总面数 | 动作说明 |
|---|---|---|---|---|---|---|
| **T0** | `idle` | `10.0 s` | 572 | 332 | **904** | 双圈水面涟漪错相微幅呼吸缩放（0.96↔1.05）与微颤；北侧悬垂银月极轻缓摆动；水面月影倒映柔缓明灭缩放。 |
| **T1** | `idle` | `12.0 s` | 1672 | 756 | **2428** | 三层内外池同心涟漪错相柔缓起伏；内池月相刻度银环匀速慢转（-360°/12s）；镜门内悬镜环轻缓倾斜呼吸；清月宝珠慢速自转浮沉（±1.8u）；4 个供位预览物轻柔自转浮沉。 |

---

## 5. 交付清单

- 生成脚本：[build_tsukikage_circle.py](file:///D:/code/Gensokyou/design/tsukikage-circle/build_tsukikage_circle.py)
- 共享图集：[tsukikage_circle_atlas.png](file:///D:/code/Gensokyou/design/tsukikage-circle/tsukikage_circle_atlas.png)
- 源模型：[tsukikage_circle_tier_0.bbmodel](file:///D:/code/Gensokyou/design/tsukikage-circle/tsukikage_circle_tier_0.bbmodel)、[tsukikage_circle_tier_1.bbmodel](file:///D:/code/Gensokyou/design/tsukikage-circle/tsukikage_circle_tier_1.bbmodel)、[tsukikage_circle_all_tiers_lineup.bbmodel](file:///D:/code/Gensokyou/design/tsukikage-circle/tsukikage_circle_all_tiers_lineup.bbmodel)
- 审阅图与统计：[preview_tier_0.png](file:///D:/code/Gensokyou/design/tsukikage-circle/preview_tier_0.png)、[preview_tier_1.png](file:///D:/code/Gensokyou/design/tsukikage-circle/preview_tier_1.png)、[slot_map.png](file:///D:/code/Gensokyou/design/tsukikage-circle/slot_map.png)、[lineup_preview.png](file:///D:/code/Gensokyou/design/tsukikage-circle/lineup_preview.png)、[stats.json](file:///D:/code/Gensokyou/design/tsukikage-circle/stats.json)
- 接入状态交接：[integration-status.md](file:///D:/code/Gensokyou/design/tsukikage-circle/integration-status.md)

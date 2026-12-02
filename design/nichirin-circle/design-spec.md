# 日轮天台（`gensokyou:nichirin_circle`）T0~T1 结构模型设计交接单

> 对应规范：`model-ritual-design` 与 `docs/model-ritual-design-briefs.md`；共享图集：`nichirin_circle_atlas.png`（256×256）；模型格式：Blockbench `free`（连续多边形 `mesh` + 旋转 `cube`，全部 `mesh` 均已通过 `design/_mesh_winding.py` 的 `outward_mesh` 外法线绕序校验）；坐标系：16 模型单位 = 1 格，锚点 `(0, 0, 0)` 位于核心放置格底面中心，**正面朝南（+Z）**。

---

## 1. 业务硬约束与设计方向核对

- **业务 ID**：`gensokyou:nichirin_circle`
- **有效阶级**：**T0 / T1**
- **累计供位数**：**0 / 4**（T0 严格不设供盘；T1 设 4 个稳定编号供位 `slot_0..slot_3`，每盘保持单件容量与真实供物显示空间）
- **玩法边界**：按昼夜时刻产灵，正午峰值、夜间为零；现有业务不做见天/遮光检测，模型设计不附加露天、朝向等额外玩法门槛；不制定配方、材料成本或进度门槛。
- **视觉意象**：以「承光日晷与阳翼天台」为核心语言，采用暖白大理石 + 象牙雕石 + 赤金鎏边 + 青铜日晷表针 + 暖琥珀日心的明朗配色，与月影水镜的冷清静水形成日月对位。

---

## 2. T0~T1 形体包络、尺寸与供位总表

| 阶次 | 名称与造型原型 | 源资产 `.bbmodel` | 静态包络（宽×深×高，格） | 最大动画包络（格） | 必要净空（格） | 累计供位数 | 动线与可达性 |
|---|---|---|---|---|---|---|---|
| **T0** | **日晷初台**（八角双阶暖白承光台基 + 正南石阶 + 中央日晷祭座 + 北侧倾斜青铜表针与半圆承光弧架 + 金色薄翼与日轮刻度内环） | `nichirin_circle_tier_0.bbmodel` | `4.12 × 4.38 × 4.11` | `4.52 × 4.78 × 4.71` | `5 × 5 × 5` | **0** | 正南 `+Z` 宽坡石阶直抵核心日晷祭座；四周留环绕动线。 |
| **T1** | **曦光日轮天台**（十二角三阶暖白大理石承光天台 + 正南双段石阶 + 东西北三向承光飞弧拱肋 + 开放式太阳冠顶环 + 双层赤道/子午日环与双对金色薄翼 + 四隅鎏金供台） | `nichirin_circle_tier_1.bbmodel` | `7.38 × 7.62 × 6.81` | `7.78 × 8.02 × 7.41` | `8 × 9 × 8` | **4** | 正南 `+Z` 宽坡双段阶梯直通核心祭座；外环平台贯通四周，4 座供台位于 NW/NE/SW/SE，无遮挡且伸手可达。 |

### T1 供位坐标与编号（`slot_map.png`）

模型单位（16 units = 1 block），坐标为供物悬浮中心（台面位于 `Y - 5.2` 处）：

| 稳定 ID | 方位标签 | 供物中心 `(X, Y, Z)`（模型单位） | 对应格偏移（近似） | 逻辑 `slotOrder` |
|---|---|---|---|---|
| `slot_0` | NW | `(-34.0, 28.0, -34.0)` | `(-2.12, +1.75, -2.12)` | 待开发核定（默认 `[slot_0, slot_1, slot_2, slot_3]`） |
| `slot_1` | NE | `( 34.0, 28.0, -34.0)` | `(+2.12, +1.75, -2.12)` | 待开发核定 |
| `slot_2` | SW | `(-34.0, 28.0,  34.0)` | `(-2.12, +1.75, +2.12)` | 待开发核定 |
| `slot_3` | SE | `( 34.0, 28.0,  34.0)` | `(+2.12, +1.75, +2.12)` | 待开发核定 |

> 模型内 `slot_0..slot_3` 组中的 `preview_item_*` 仅用于预览供物高度与间距，导出运行资产时必须剔除，由运行期真实供物渲染替代。

---

## 3. 静态主体、动画装饰、碰撞与点击区域分离规格

1. **静态主体（`static_body`）**：
   - 台基（`t0_plinth_base`、`t1_plinth_outer` / `t1_plinth_inner`）、正南坡道与护栏（`*_front_stair*`）、核心祭座（`*_core_altar`）、日晷底座与表针（`*_gnomon_*`）、承光弧架/三向飞弧拱肋（`t0_catch_arc_*`、`t1_sky_rib_*`、`t1_sky_brace_*`、`t1_zenith_halo`）、T1 四座祭品柱台（`pedestal_0..3_*`）。
2. **动画装饰（均为 `root` 直属骨骼，纯视觉，不生成实体占位或碰撞）**：
   - T0：`t0_sun_ring`（倾斜金色刻度内环）、`t0_solar_dial`（琥珀日棱）、`t0_wing_left` / `t0_wing_right`（双侧金色薄翼）。
   - T1：`t1_equatorial_ring`（倾斜赤道金环）、`t1_meridian_ring`（反向子午青铜环）、`t1_solar_core`（穹架焦心日轮核心）、`t1_wing_west` / `t1_wing_east`（双层金色薄翼）。
3. **行走碰撞建议**：
   - 台基、正南坡道/阶梯、核心祭座底座、T1 拱肋底墩（`t1_rib_pier_*`）与 4 座祭品柱台实体生成简化行走/站立碰撞。
   - 高空承光弧架/飞弧拱肋（Y ≥ 24u）、开放式太阳冠顶环、日晷高空表针与全部动画骨骼仅计入必要净空，不生成阻挡通行的实体墙。
4. **实际点击区域**：
   - **核心菜单入口**：中央 `*_core_altar` 及业务核心锚点 `(0, 0, 0)` 保持可达、可点击。
   - **供盘交互（仅 T1）**：`pedestal_0..3` 顶面及上方供物区保留独立点击代理与真实供物展示。

---

## 4. `idle` 无缝循环动画规格

遵循「停产不假冒持续发电」原则，`idle` 仅表现缓慢克制的天文仪器自转与柔和薄翼呼吸：

| 阶次 | Clip 名 | 周期 | 静态面 | 动态面 | 总面数 | 动作说明 |
|---|---|---|---|---|---|---|
| **T0** | `idle` | `10.0 s` | 552 | 212 | **764** | 倾斜日环匀速缓转（360°/10s）；琥珀日棱反向自转并轻柔浮沉（±1.6u）；双侧金色薄翼微幅开合呼吸（±3.5°）。 |
| **T1** | `idle` | `12.0 s` | 1478 | 484 | **1962** | 赤道金环与子午青铜环错向缓转；日轮核心慢速自转与垂直呼吸（±2.2u）；两侧双层金色薄翼轻缓翕动（±4.0°）；4 个供位预览物轻柔自转浮沉。 |

---

## 5. 交付清单

- 生成脚本：[build_nichirin_circle.py](file:///D:/code/Gensokyou/design/nichirin-circle/build_nichirin_circle.py)
- 共享图集：[nichirin_circle_atlas.png](file:///D:/code/Gensokyou/design/nichirin-circle/nichirin_circle_atlas.png)
- 源模型：[nichirin_circle_tier_0.bbmodel](file:///D:/code/Gensokyou/design/nichirin-circle/nichirin_circle_tier_0.bbmodel)、[nichirin_circle_tier_1.bbmodel](file:///D:/code/Gensokyou/design/nichirin-circle/nichirin_circle_tier_1.bbmodel)、[nichirin_circle_all_tiers_lineup.bbmodel](file:///D:/code/Gensokyou/design/nichirin-circle/nichirin_circle_all_tiers_lineup.bbmodel)
- 审阅图与统计：[preview_tier_0.png](file:///D:/code/Gensokyou/design/nichirin-circle/preview_tier_0.png)、[preview_tier_1.png](file:///D:/code/Gensokyou/design/nichirin-circle/preview_tier_1.png)、[slot_map.png](file:///D:/code/Gensokyou/design/nichirin-circle/slot_map.png)、[lineup_preview.png](file:///D:/code/Gensokyou/design/nichirin-circle/lineup_preview.png)、[stats.json](file:///D:/code/Gensokyou/design/nichirin-circle/stats.json)
- 接入状态交接：[integration-status.md](file:///D:/code/Gensokyou/design/nichirin-circle/integration-status.md)

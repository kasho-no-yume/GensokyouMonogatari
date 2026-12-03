# 付丧之冢（Tsukumogami-no-Tsuka）模型仪式设计说明

- **业务 ID**：`gensokyou:tsukumogami_no_tsuka`
- **模型家族（Model Family）**：`tsukumogami-mound`
- **覆盖阶级与累计供位数**：`T0: 4` / `T1: 8` / `T2: 12`（严格与业务一致）
- **可复现构建脚本**：`design/tsukumogami-mound/build_tsukumogami.py`
- **共享图集**：`design/tsukumogami-mound/tsukumogami_atlas.png`（256×256，16 格 64×64 像素风材质块）

---

## 1. 意象定位与硬约束落实

- **核心意象**：器物冢、金缮（Kintsugi）暗金裂纹残石、素烧裂纹陶罐、残旧铁砧与黑胶唱片浮雕、深木供养棚与随风轻摆的镇魂纸签。三阶采用**有机微不对称**构图，随阶级递进由低矮残器小冢演进为重檐双坡瓦顶的百器金缮大冢。
- **单炉口串行燃烧语义**：整座仪式仅在核心 `(0, 0, 0)` 处设**唯一中央灰烬焚炉**，四周所有供盘均以地面暗金导槽汇向中心灰炉，绝不在单个供盘下设火焰炉膛，避免暗示每盘并行燃烧。
- **燃烧位与黑烟表现空间**：T0 / T1 / T2 的中央灰炉正上方均**全程敞开直通天空**（T1/T2 的木构屋檐仅位于后半圈 `-Z ≤ -20` / `-36`），无任何实心顶盖遮挡，为业务燃烧态的火焰与黑烟升腾留出充足垂直通道。
- **非容器雕塑装饰**：残陶罐、旧铁砧造型、半埋黑胶唱片石雕、供养石碑均为纯静态雕塑，不新增额外容器、GUI 或交互功能。
- **非工作态 `idle` 动画**：每阶均提供无缝循环 `idle` clip（T0/T1 为 6.0s，T2 为 8.0s），仅表现为纸签/御币、悬垂暗金小铃与空铁灯笼架的轻柔错相摆动（以及预览供物组 `slot_*` 的微幅浮转）；图集与模型中**不含常亮假火或常驻黑烟**，燃烧演出留待业务态另行绑定。

---

## 2. 三阶体量与四类空间交付

> 坐标系约定：Blockbench 单位（16 units = 1 block），核心方块原点 `(0, 0, 0)`，正面入口朝向 `+Z`。

| 阶级 | 静态外包络 (X × Z × Y 格) | 最大动画包络 (格) | 必要净空 (X × Z × Y 格) | 供位数 | 面数 (静态 / 动画) | `idle` 周期 |
|---|---|---|---|---|---|---|
| **T0 残器小冢** | 4.50 × 4.84 × 2.49 | 4.90 × 5.24 × 3.09 | **5 × 6 × 4** | **4** | 720 (642 / 78) | 6.0 s |
| **T1 器灵供养坛** | 7.75 × 7.66 × 4.77 | 8.15 × 8.06 × 5.37 | **9 × 9 × 6** | **8** | 1286 (1166 / 120) | 6.0 s |
| **T2 百器金缮大冢** | 11.06 × 11.03 × 7.17 | 11.46 × 11.43 × 7.77 | **12 × 12 × 8** | **12** | 2634 (2268 / 366) | 8.0 s |

### 四类体积与交互拆分

1. **静态主体（`static_body` 组）**
   - 切角八边/十二边残石台基、斜坡石阶、中央灰烬焚炉、后半圈供养木构与双坡瓦顶（T1/T2）、残陶/残砧/石碑/唱片雕塑、供盘石座/木座。
   - **纯视觉件不默认生成实体占位**：后侧悬挑木梁、屋檐飞角、残碑顶帽及纸签/灯笼挂臂仅作视觉渲染，不阻塞玩家头顶或四周动线。
2. **动画装饰（`anim_decor` 组）**
   - **T0**：`anim_ofuda_t0_a`、`anim_ofuda_t0_b`（弯木杆悬垂纸签与小铃）、`anim_jar_tag_t0`（陶罐旁纸垂）。
   - **T1**：`anim_ofuda_t1_0` ~ `anim_ofuda_t1_3`（注连绳下 4 组纸签与小铃）。
   - **T2**：`anim_ofuda_t2_0` ~ `anim_ofuda_t2_6`（重檐下及悬挑梁 7 组纸签与铜铃）、`anim_lantern_L_t2` / `anim_lantern_R_t2`（前侧石灯柱悬垂空铁灯笼架）。
3. **行走碰撞（Walkable Collision）与动线**
   - 所有台基与斜坡石阶提供简化平缓阶梯/低台阶碰撞：
     - **T0**：底盘高度 0.375 格，+Z 正面设宽 1.25 格斜坡，四周一步可达全部 4 供位与核心。
     - **T1**：下层坛高 0.5 格、内坛高 0.875 格，+Z 主阶与 ±X 侧阶直通两层台面，8 座供位均可在台面上徒步抵达。
     - **T2**：三层台面（0.5 / 1.0 / 1.5 格），+Z 三段参道斜坡与 ±X 两侧双段斜坡贯通至中层回廊与内坛，全部 12 座供位与核心均可步行直达。
   - 建议四周额外保留至少 1 格外部动线。
4. **实际点击区域（Clickable Hitboxes）**
   - **核心菜单入口**：中央灰烬焚炉主体 `(0, 0, 0)` 柱区（T0 半径 ~0.6 格、T1 ~0.7 格、T2 ~0.85 格，高至炉口），从 +Z 主参道无遮挡直击。
   - **供盘点击区**：每个 `slot_i` 对应其独立石座/木座顶面及上方供物显示区（单件容量，导出时剥离 `preview_item_*` 预览陶片/唱片，保留真实物品渲染锚点）。
   - **燃烧/黑烟锚点建议**（供开发业务态参考）：
     - T0：`Y ≈ 21.5` units（1.34 格）
     - T1：`Y ≈ 30.5` units（1.91 格）
     - T2：`Y ≈ 44.5` units（2.78 格）
     - 以上锚点正上方至模型顶空完全无遮挡。

---

## 3. 供位编号与精确锚点（`slotOrder`）

> 下列坐标为 Blockbench 单位 `(x, y, z)`，对应 `offering_slots/slot_i` 组原点。默认顺序 `slot_0 .. slot_{N-1}` 已在 `slot_map.png` 稳定编号；是否与旧阵存在顺序敏感映射待开发接入时核定。

- **T0（4 供位）**：`slot_0 (-20.0, 19.3, 16.0)`, `slot_1 (20.0, 19.3, 16.0)`, `slot_2 (-22.0, 20.8, -10.0)`, `slot_3 (22.0, 19.8, -10.0)`
  *(注：精确值以 `stats.json` 为准，T0 `slot_1` 高度略抬 1u 呈有机微差)*
- **T1（8 供位）**：
  - 内坛 4 位：`slot_0 (-19, 27.8, 15)`, `slot_1 (19, 27.8, 15)`, `slot_2 (-20, 28.3, -15)`, `slot_3 (20, 28.3, -15)`
  - 外坛 4 位：`slot_4 (-42, 24.8, 24)`, `slot_5 (42, 24.8, 24)`, `slot_6 (-43, 25.3, -24)`, `slot_7 (43, 25.3, -24)`
- **T2（12 供位）**：
  - 内坛 4 位：`slot_0 (-21, 38.3, 18)`, `slot_1 (21, 38.3, 18)`, `slot_2 (-21, 38.8, -18)`, `slot_3 (21, 38.8, -18)`
  - 回廊 8 位：`slot_4 (-30, 32.3, 50)`, `slot_5 (30, 32.3, 50)`, `slot_6 (-54, 32.8, 28)`, `slot_7 (54, 32.8, 28)`, `slot_8 (-54, 32.8, -28)`, `slot_9 (54, 32.8, -28)`, `slot_10 (-29, 33.3, -48)`, `slot_11 (29, 33.3, -48)`

---

## 4. 共享图集材质说明（仅视觉配色，非配方或新增方块清单）

`tsukumogami_atlas.png`（4×4 共 16 格）：
- 石材系：`weathered_stone`（风化残石）、`kintsugi_stone`（金缮裂纹石）、`dark_slate`（暗板岩包边）、`mossy_stone`（枯苔石）
- 木构系：`charred_wood`（烧杉深木）、`aged_cedar`（旧杉木）、`roof_tile`（暗青灰和瓦）、`shimenawa_rope`（注连绳）
- 器物系：`terracotta`（素烧陶土）、`cracked_pottery`（金缮裂陶）、`cold_ash`（冷却灰烬暗炭）、`weathered_iron`（锈蚀旧铁）
- 点缀系：`kintsugi_gold`（暗金金漆）、`ofuda_paper`（米白和纸朱印纸签）、`vinyl_disc`（黑胶唱片纹理）、`vermilion_seal`（朱漆绳结）

---

## 5. 交付文件清单

- `design/tsukumogami-mound/build_tsukumogami.py`
- `design/tsukumogami-mound/tsukumogami_atlas.png`
- `design/tsukumogami-mound/tsukumogami_tier_0.bbmodel` / `tier_1.bbmodel` / `tier_2.bbmodel`
- `design/tsukumogami-mound/tsukumogami_all_tiers_lineup.bbmodel`
- `design/tsukumogami-mound/preview_tier_0.png` / `preview_tier_1.png` / `preview_tier_2.png`
- `design/tsukumogami-mound/preview_all_tiers_lineup.png`
- `design/tsukumogami-mound/slot_map.png`
- `design/tsukumogami-mound/stats.json`
- `design/tsukumogami-mound/design-spec.md`
- `design/tsukumogami-mound/integration-status.md`

# 建模工具参考（按所需小节读取）

契约来源：`design/_bbmodel_kit.py`、`design/_mesh_winding.py`。本页用于替代日常预读这两个实现文件；仅在接口不符、能力缺失或具体报错时定位对应函数。所有仓库路径从根目录算。

## 几何接口

以下均为 `ModelBuilder` 方法；构件自动挂到当前组，返回元素字典。坐标、长度为模型单位，角度为度；`mat` 等参数引用 `uv` 中的材质名，默认空字符串处调用时仍须传实际材质。

```python
cube(name, center, size, side_mat, top_mat=None, bottom_mat=None,
     rotation=(0, 0, 0), origin=None)
profile_mesh(name, center, sides, rings, materials, caps=None,
             phase_deg=None, rotation=(0, 0, 0), scale_xz=(1, 1))
sloped_ramp_mesh(name, center, width, length, h_low, h_high,
                 direction="+Z", top_mat="", side_mat="")
bezier_tube_mesh(name, p_start, p_mid, p_end,
                 radius_start, radius_mid, radius_end, segments=8, sides=6,
                 mat="", accent_mat=None, jitter_amp=0.08, seed=11, cap_ends=False)
spire_mesh(name, base_center, height, base_r, tip_offset=(0, 0), sides=7,
           seed=1, mat="", cap_mat=None, accent_mat=None, jitter_amp=0.16)
crystal_mesh(name, center, radius, half_h, mat, sides=6, rotation=(0, 0, 0))
```

- `profile_mesh`：`rings` 为 `(相对 center.y 的高度, 多边形内切半径)`；`materials` 长度为 `len(rings)-1` 时逐段连接，长度等于 `len(rings)` 时再连末环到首环，适合带内壁的闭合截面。`caps=(首环材质或 None, 末环材质或 None)`；`phase_deg` 是截面相位，`scale_xz` 缩放水平截面。奇数边封盖的既有重叠陷阱见绕序契约。
- `sloped_ramp_mesh`：`center.y` 是底面高度，`h_low/h_high` 相对底面；`direction` 可为 `+Z/-Z/+X/-X`，表示低端方向，`width/length` 是旋转前横宽/纵长。
- `bezier_tube_mesh`：`p_mid` 是二次 Bezier 控制点；三个半径也按二次曲线插值。`segments` 控制沿线分段，`sides` 控制截面边数；默认不封端。`jitter_amp=0` 关闭半径扰动。
- `spire_mesh`：从基部到尖端的扰动尖峰，`tip_offset=(x,z)` 为尖端横向偏移，最高点比基部高 `height+0.14*base_r`；`crystal_mesh`：总高度为 `2*half_h` 的双尖晶体。常规平滑轮廓优先用现有原语，特殊拓扑才自行建面。

通用小工具可直接导入：`make_uid(namespace_prefix, key)` 生成稳定 UUID；`clamp_rgb(r,g,b,a=255)` 返回限幅整数 RGBA；`hash2(x,y,seed=0)` 返回确定性 0–1 噪声；`rot_matrix_zyx(rx_deg,ry_deg,rz_deg)` 返回 `Rz @ Ry @ Rx` 的旋转矩阵。

## 动画与预览供物

```python
kf(ns, channel, time, x, y, z, key, interp="linear")
make_sway_track(ns, tag, length, amp_x=4.5, amp_z=3.0, phase_flip=False)
make_slot_idle_track(ns, tag, length, bob=1.3, phase_idx=0)
make_float_spin_track(ns, tag, length, bob=2.4, spin_deg=360, tilt_x=0, tilt_z=0)
add_preview_tool(m, tool_kind, slot_idx, pos, head_mat, handle_mat, accent_mat=None)
```

- 轨道函数返回关键帧列表，放入 clip 的 `tracks[组名]`。`channel` 使用 `position/rotation/scale`；插值按目标导出支持选择，工具轨道使用 `linear/catmullrom`。工具不检查无缝性，自定义轨道自行核对首尾姿态。
- `make_slot_idle_track` 是轻浮动加 Y 轴整圈旋转，`phase_idx` 奇偶切换转向；只用于允许漂浮的供物 locator，不带动真实台座、蜡烛/箱子等宿主。`make_float_spin_track` 用于浮动装饰，`make_sway_track` 用于摆动；这些是可选动作，非外观模板。
- `add_preview_tool` 支持 `shovel/hoe/axe/rod/token`，只创建 `preview_item_*` 假供物，挂在当前组；需要随供物运动时先进入相应 `slot_<id>` 组，再调用。

## 最小接线示例

将以下内容放在 `design/<目标>/build_*.py` 的模型构建代码之后。`m` 为目标 builder，`slots` 已按真实逻辑槽序提供，`atlas_img` 是共享图集的 256×256 RGBA `PIL.Image`；供位数量/坐标由目标契约决定。

```python
import base64
import io
import json
import sys
from pathlib import Path
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from _bbmodel_kit import make_bbmodel_doc, compute_stats, render_5in1_sheet, kf

duration = 6.0
clips = [{"name": "idle", "length": duration, "tracks": {
    f"slot_{i}": [kf(m.ns, "position", t, 0, 0, 0, f"slot_{i}/p{j}")
                 for j, t in enumerate((0.0, duration))]
    for i in range(len(slots))
}}]  # 构建 m 时须已创建这些 locator 组；非连续 ID 改用实际 ID。
# 将装饰轨道加入 clips[0]["tracks"]；其他 clip 也保留全部 locator。
out_dir = Path(__file__).resolve().parent
atlas_filename = f"{m.model_name}_atlas.png"
atlas_img.save(out_dir / atlas_filename)
buf = io.BytesIO()
atlas_img.save(buf, format="PNG")
doc = make_bbmodel_doc(m, atlas_filename, base64.b64encode(buf.getvalue()).decode("ascii"), clips)
(out_dir / f"{m.model_name}.bbmodel").write_text(
    json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
stats = compute_stats(doc, slots)
render_5in1_sheet(doc, np.array(atlas_img), stats, m.model_name, out_dir / "preview.png")
```

构件/组的定位保持模型坐标；组 `origin` 只定义枢轴。单纯预览脚本无需读取运行导出器。保存或打印 `stats` 摘要即可，不把模型 JSON 打印进上下文。

## 输出接口

```python
make_bbmodel_doc(builder, atlas_filename, atlas_b64, animations)
compute_stats(doc, slots)
extract_scene_faces(doc, hide_preview=False, offset=(0, 0, 0))
render_view(faces, atlas, w, h, center, span, yaw_deg, pitch_deg, label,
            bg_rgb=(22, 26, 34))
render_5in1_sheet(doc, atlas, stats, title, out_path, bg_rgb=(22, 26, 34))
render_slot_map(header, tier_names, slot_labels, all_stats, out_path,
                core_color=(168, 112, 238), slot_color=(224, 174, 78))
build_lineup_and_preview(ns, prefix, atlas_filename, docs, tier_titles, pano_label,
                         atlas, atlas_b64, out_dir, bg_rgb=(22, 26, 34))
run_ritual_build(out_dir, ns, prefix, atlas_img, tier_builders, tier_short_titles,
                 tier_lineup_titles, slot_map_header, slot_labels, pano_label, recipes,
                 bg_rgb=(22, 26, 34), core_color=(168, 112, 238), slot_color=(224, 174, 78))
```

- `atlas` 为 RGBA `numpy` 数组；`out_path/out_dir` 为 `Path`，单项函数调用前自行创建目录。`extract_scene_faces` 返回模型坐标中的 `(顶点数组, UV 数组)` 列表，`offset` 是整体平移；`render_view` 返回 `PIL.Image`，`span` 控制纵向取景范围。
- `render_5in1_sheet` 保存正/侧/俯视与空盘/满盘玩家视角；空满取决于是否滤除 `preview_item_*`，不会自动生成供物或采样动画。
- `render_slot_map`：`tier_names` 为逐阶标题，`slot_labels` 为逐阶逐槽标签，`all_stats` 使用 `{"tier_0": stats0, "tier_1": stats1, ...}`；数字是输入列表索引，真实 T 阶由标题/目标文件名显式表达，不反推业务身份。图中槽索引随输入顺序，不自动核定逻辑槽序。
- `build_lineup_and_preview` 生成同一比例并排 `.bbmodel` 和预览；只用于比较各阶外形，业务阶级仍按目标交接。
- `run_ritual_build` 的每个 `tier_builders` 是零参函数，返回 `(builder, slots, clips)`；各逐阶列表等长且顺序一致。它按索引写 `*_tier_0.bbmodel` 等文件，输出图集、五视图、槽位图、并排图、`stats.json` 及传入的 `recipes.json`。**不含配方的任务用上面的单项接口；不为使用此封装拟定配方，也不把列表索引当作非连续业务阶级。**

## 绕序接口

`from _mesh_winding import outward_mesh`；`render_element, report = outward_mesh(element)`，输入为单个 mesh 元素，返回非原地修改的渲染视图与 `WindingReport`。报告字段为 `name/input_faces/output_faces/reversed_faces/repaired_caps/components/open_components`。

- 它按连通壳校正朝向、保留 UV 与顶点键对应，处理已识别的奇数边重叠封盖；敞口只临时封合用于测向，输出保持敞口。非流形、零体积薄片等不能安全推断时抛 `ValueError`，只按报错定位目标构件。
- 既有曲管可能侧面朝内、奇数边封盖可能重叠；新源网格须检查一致绕序。不要逐面按“背离模型中心”翻面，碗/管内壁会出错；薄片明确正面/双面契约后交开发处理。
- 已发布资产的修正仅用于运行渲染面；源模型与布局采样输入保持原样，修正面不回灌占位/碰撞/净空/bounds。设计任务不因此预读修复实现或运行框架；实际导出接线由开发按其导出手册完成。

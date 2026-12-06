"""七色人形操演阵的共边屋面、弧形楼梯及离线通行检查（16u = 1 格）。"""

from __future__ import annotations

import math

import numpy as np

from _bbmodel_kit import extract_scene_faces
from _mesh_winding import outward_mesh


def polar(radius: float, angle: float, y: float) -> tuple[float, float, float]:
    a = math.radians(angle)
    return radius * math.sin(a), y, -radius * math.cos(a)


def solid(m, name, vertices, faces):
    """创建新的闭合 authored 网格；材质 UV 保持顶点对应，统一法线后再挂入模型。"""
    keyed = {f"v{i}": [round(float(c), 4) for c in p] for i, p in enumerate(vertices)}
    mesh_faces = {}
    for i, (indices, material) in enumerate(faces):
        keys = [f"v{j}" for j in indices]
        u0, v0, u1, v1 = m.uv[material]
        coords = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
        mesh_faces[f"f{i}"] = {
            "vertices": keys,
            "uv": {k: list(uv) for k, uv in zip(keys, coords)},
            "texture": 0,
        }
    element = {
        "type": "mesh", "name": name, "uuid": m._next_uid(name),
        "origin": [0.0, 0.0, 0.0], "rotation": [0.0, 0.0, 0.0],
        "vertices": keyed, "faces": mesh_faces,
        "shading": "flat", "visibility": True, "export": True,
    }
    element, report = outward_mesh(element)
    assert report.open_components == report.repaired_caps == 0, name
    return m._attach(element)


def slab(m, name, corners, y, thickness=6.0, top="oak_floor", side="walnut_dark"):
    vertices = [(x, y, z) for x, z in corners] + [(x, y - thickness, z) for x, z in corners]
    return solid(m, name, vertices, [
        ([0, 1, 2, 3], top), ([7, 6, 5, 4], "plaster_panel"),
        *[([i, (i + 1) % 4, (i + 1) % 4 + 4, i + 4], side) for i in range(4)],
    ])


def arc_slab(m, name, r_inner, r_outer, a0, a1, y, thickness=6.0, top="oak_floor"):
    corners = [(p[0], p[2]) for p in (
        polar(r_inner, a0, y), polar(r_outer, a0, y),
        polar(r_outer, a1, y), polar(r_inner, a1, y),
    )]
    return slab(m, name, corners, y, thickness, top)


def annular_sector_slab(
    m, name, r_inner, r_outer, a0, a1, y, thickness=6.0, segments=24,
    top="oak_floor", inner="brass_gold", side="walnut_dark",
):
    """Create one watertight, non-overlapping mesh for a curved gallery floor."""
    angles = np.linspace(a0, a1, segments + 1)
    inner_top = [polar(r_inner, angle, y) for angle in angles]
    outer_top = [polar(r_outer, angle, y) for angle in angles]
    inner_bottom = [polar(r_inner, angle, y - thickness) for angle in angles]
    outer_bottom = [polar(r_outer, angle, y - thickness) for angle in angles]
    vertices = inner_top + outer_top + inner_bottom + outer_bottom
    count = len(angles)
    it, ot, ib, ob = 0, count, 2 * count, 3 * count
    faces = []

    for index in range(segments):
        nxt = index + 1
        faces.extend((
            ([it + index, ot + index, ot + nxt, it + nxt], top),
            ([ib + index, ib + nxt, ob + nxt, ob + index], "plaster_panel"),
            ([ot + index, ob + index, ob + nxt, ot + nxt], side),
            ([it + index, it + nxt, ib + nxt, ib + index], inner),
        ))
    faces.extend((
        ([it, ib, ob, ot], side),
        ([it + segments, ot + segments, ob + segments, ib + segments], side),
    ))
    return solid(m, name, vertices, faces)


def beam(m, name, p0, p1, width=2.0, material="walnut_trim", top="brass_gold"):
    delta = np.array(p1) - np.array(p0)
    length = float(np.linalg.norm(delta))
    rx = -math.degrees(math.atan2(delta[1], math.hypot(delta[0], delta[2])))
    ry = math.degrees(math.atan2(delta[0], delta[2]))
    return m.cube(name, tuple((np.array(p0) + np.array(p1)) * 0.5),
                  (width, width, length), material, top_mat=top,
                  rotation=(rx, ry, 0.0))


def route(name, points):
    return {"name": name, "points": [[round(float(c), 4) for c in p] for p in points]}


def circle_route(name, radius, a0, a1, y):
    count = max(1, math.ceil(abs(a1 - a0) * math.pi / 180 * radius / 2))
    return route(name, [polar(radius, a0 + (a1 - a0) * i / count, y) for i in range(count + 1)])


def regular_polygon_ray_radius(apothem, sides, phase_deg, angle_deg):
    """Radius where a ray meets ModelBuilder.profile_mesh's regular-polygon edge."""
    step = 360.0 / sides
    normal0 = 180.0 - phase_deg - step * 0.5
    nearest_normal = normal0 + round((angle_deg - normal0) / step) * step
    delta = math.radians(angle_deg - nearest_normal)
    return apothem / math.cos(delta)


def radial_bridge(m, name, angle, r_inner, r_outer, y, width=32.0):
    a = math.radians(angle)
    radial = np.array([math.sin(a), -math.cos(a)])
    tangent = np.array([math.cos(a), math.sin(a)])
    corners = [tuple(radial * r + tangent * t) for r, t in (
        (r_inner, -width / 2), (r_outer, -width / 2),
        (r_outer, width / 2), (r_inner, width / 2),
    )]
    slab(m, name, corners, y)

    # 桥道只有墙厚至平台内缘的一小段外露；两端敞开，避免扶手横挡转向。


def add_stair_wing(m, name, sign, radius, floor_levels, walk_radii, floor_edge_radii):
    """墙外双侧弧形阶梯；每跑高 56u、7 级，每级半格，两端有水平转向平台。"""
    width = 28.0
    ri, ro = radius - width / 2, radius + width / 2
    routes = []
    if not (len(floor_levels) == len(walk_radii) == len(floor_edge_radii)):
        raise ValueError(f"{name}: floor levels, walk radii and floor edges must have equal lengths")
    m.push_group(name)
    landings = [(150.0, floor_levels[0], walk_radii[0]), (90.0, floor_levels[1], walk_radii[1])]
    if len(floor_levels) == 3:
        landings.append((42.0, floor_levels[2], walk_radii[2]))

    for floor, (angle, y, walk_r) in enumerate(landings):
        # Keep only a small 4u seating allowance under the threshold so the
        # player's footprint remains supported while the bridge no longer
        # visibly runs across the main floor.
        bridge_start = floor_edge_radii[floor] - 4.0
        if bridge_start >= ri:
            raise ValueError(f"{name}: floor {floor + 1} edge must end before the stair landing")
        for j in range(8):
            a0 = sign * (angle - 12 + 3 * j)
            a1 = sign * (angle - 9 + 3 * j)
            arc_slab(m, f"{name}_landing_{floor}_{j}", ri, ro, a0, a1, y)
        # The short bridge joins just inside the walk surface edge to the landing's
        # inner edge; a 0.25u rise prevents the threshold from z-fighting with it.
        radial_bridge(m, f"{name}_bridge_{floor}", sign * angle, bridge_start, ri, y + 0.25)
        routes.append(route(f"{name}/floor_{floor + 1}_bridge", [
            polar(walk_r, sign * angle, y),
            polar(bridge_start, sign * angle, y),
            polar(ri, sign * angle, y),
            polar(radius, sign * angle, y),
        ]))
        routes.append(circle_route(f"{name}/floor_{floor + 1}_turn", radius, sign * (angle - 6), sign * (angle + 6), y))

        # 平台外缘有护栏，跨桥方向保持开放；承重柱止于平台底，不伸入转向空间。
        for j in range(8):
            a0, a1 = sign * (angle - 12 + 3 * j), sign * (angle - 9 + 3 * j)
            beam(m, f"{name}_landing_rail_{floor}_{j}", polar(ro - 1, a0, y + 12), polar(ro - 1, a1, y + 12))
        if floor:
            for offset in (-4.5, 4.5):
                x, _, z = polar(ro - 4, sign * (angle + offset), y)
                height = y - floor_levels[0] - 6
                m.cube(f"{name}_pier_{floor}_{offset}", (x, floor_levels[0] + height / 2, z),
                       (4.5, height, 4.5), "walnut_dark", top_mat="walnut_trim", bottom_mat="stone_base")

    flight_angles = ((138.0, 102.0), (78.0, 54.0))
    for flight, (a_start, a_end) in enumerate(flight_angles[:len(floor_levels) - 1]):
        y_low, y_high = floor_levels[flight:flight + 2]
        steps = math.ceil((y_high - y_low) / 8)
        rise = (y_high - y_low) / steps
        path = [polar(radius, sign * a_start, y_low)]
        for j in range(steps):
            a0 = sign * (a_start + (a_end - a_start) * j / steps)
            a1 = sign * (a_start + (a_end - a_start) * (j + 1) / steps)
            y = y_low + (j + 1) * rise
            arc_slab(m, f"{name}_flight_{flight}_tread_{j}", ri, ro, a0, a1, y, thickness=rise + 4)
            # 踏鼻只嵌在踏面前缘；不以悬空长方板替代真正的踏步。
            beam(m, f"{name}_nosing_{flight}_{j}", polar(ri + 1.4, a0, y - 0.5),
                 polar(ro - 1.4, a0, y - 0.5), width=0.8, material="walnut_trim", top="walnut_trim")
            for r_tag, r in (("inner", ri + 1), ("outer", ro - 1)):
                base0 = y_low + j * rise
                beam(m, f"{name}_stringer_{flight}_{r_tag}_{j}", polar(r, a0, base0 - 3),
                     polar(r, a1, y - 3), width=3.5, material="walnut_dark", top="walnut_dark")
                beam(m, f"{name}_handrail_{flight}_{r_tag}_{j}", polar(r, a0, base0 + 12), polar(r, a1, y + 12))
                if j % 2 == 0:
                    x, _, z = polar(r, a0, base0)
                    m.cube(f"{name}_baluster_{flight}_{r_tag}_{j}", (x, base0 + 5.5, z),
                           (1.8, 11, 1.8), "walnut_dark", top_mat="brass_gold")
            path.extend([polar(radius, a0 + (a1 - a0) * t, y) for t in (0.15, 0.5, 0.85, 1.0)])
        routes.append(route(f"{name}/flight_{flight + 1}", path))
    m.pop_group()
    return routes


def add_connected_roof(m, name, eave_y, outer_radius, inner_radius, angle_limit, sides, drum_height, crown_rings, crown_materials=None):
    """同一组多边形控制边生成坡屋面与中央采光顶，屋面接缝不靠板件互相穿插。"""
    step = 360 / sides
    angles = [-angle_limit + step * i for i in range(round(2 * angle_limit / step) + 1)]
    inner_y = eave_y + 26.0
    rows, subdivisions = 3, 2
    # 柱廊外檐低，采光鼓座处高；每条大坡面内部细分仅用于保持瓦片纹理密度。
    vertices = []
    columns = []
    for i in range(len(angles) - 1):
        for j in range(subdivisions):
            t = j / subdivisions
            outside = (1 - t) * np.array(polar(outer_radius, angles[i], eave_y + 2)) + t * np.array(polar(outer_radius, angles[i + 1], eave_y + 2))
            inside = (1 - t) * np.array(polar(inner_radius, angles[i], inner_y)) + t * np.array(polar(inner_radius, angles[i + 1], inner_y))
            columns.append((outside, inside))
    columns.append((np.array(polar(outer_radius, angles[-1], eave_y + 2)), np.array(polar(inner_radius, angles[-1], inner_y))))
    for outside, inside in columns:
        vertices.extend([tuple(outside * (1 - j / rows) + inside * (j / rows)) for j in range(rows + 1)])
    top_count = len(vertices)
    vertices += [(x, y - 4, z) for x, y, z in vertices]
    faces = []
    stride = rows + 1
    for i in range(len(columns) - 1):
        for j in range(rows):
            a, b = i * stride + j, (i + 1) * stride + j
            faces.append(([a, b, b + 1, a + 1], "teal_roof"))
            faces.append(([a + top_count, a + 1 + top_count, b + 1 + top_count, b + top_count], "walnut_dark"))
        for j, material in ((0, "walnut_trim"), (rows, "teal_roof_ridge")):
            a, b = i * stride + j, (i + 1) * stride + j
            faces.append(([a, a + top_count, b + top_count, b], material))
    for i in (0, len(columns) - 1):
        for j in range(rows):
            a = i * stride + j
            faces.append(([a, a + 1, a + 1 + top_count, a + top_count], "walnut_trim"))
    solid(m, f"{name}_continuous_shell", vertices, faces)

    # 共边外檐、整齐的坡面接缝；边线完全由屋面端点导出。
    for i in range(len(angles) - 1):
        beam(m, f"{name}_fascia_{i}", polar(outer_radius, angles[i], eave_y + 0.2),
             polar(outer_radius, angles[i + 1], eave_y + 0.2), width=3, material="walnut_trim", top="teal_roof_ridge")
    for i, angle in enumerate(angles):
        beam(m, f"{name}_hip_{i}", polar(outer_radius, angle, eave_y + 2.7),
             polar(inner_radius, angle, inner_y + 0.7), width=1.2, material="teal_roof_ridge", top="teal_roof_ridge")

    apothem = math.cos(math.pi / sides)
    # phase=0 的顶点与 polar 的整步角度集合一致，鼓座下沿与屋面上沿逐边重合。
    m.profile_mesh(f"{name}_clerestory", (0, inner_y, 0), sides,
                   [(0, inner_radius * apothem), (drum_height, inner_radius * apothem)],
                   ["window_warm"], caps=("walnut_dark", "walnut_trim"), phase_deg=0)
    m.profile_mesh(f"{name}_crown", (0, inner_y + drum_height, 0), sides,
                   [(h, r * apothem) for h, r in crown_rings],
                   crown_materials or (["teal_roof"] * (len(crown_rings) - 2) + ["brass_gold"]),
                   caps=("walnut_dark", "brass_gold"), phase_deg=0)
    return {"name": name, "shared_roof_drum_edges": len(angles) - 1,
            "inner_radius_units": inner_radius, "join_y_units": inner_y,
            "angular_step_degrees": step, "angle_limit_degrees": angle_limit}


def _static_faces(doc):
    """使用预览器相同的变换，排除真实供物预览与动画视觉装饰。"""
    animated = {uid for a in doc.get("animations", []) for uid in a.get("animators", {})}
    omitted = set()

    def walk(nodes, skip=False):
        for node in nodes:
            if isinstance(node, str):
                if skip:
                    omitted.add(node)
            else:
                walk(node.get("children", []), skip or node["uuid"] in animated)

    walk(doc.get("outliner", []))
    static_doc = dict(doc, elements=[e for e in doc["elements"] if e["uuid"] not in omitted and not e["name"].startswith("preview_item_")])
    return extract_scene_faces(static_doc, hide_preview=True)


def _box_intersects_triangles(triangles, center, half):
    local = triangles - center
    keep = np.all(local.min(axis=1) < half - 1e-5, axis=1) & np.all(local.max(axis=1) > -half + 1e-5, axis=1)
    local = local[keep]
    if len(local) == 0:
        return False
    edges = np.roll(local, -1, axis=1) - local
    normal = np.cross(edges[:, 0], edges[:, 1])
    axes = np.concatenate([normal[:, None, :], np.cross(edges[:, :, None, :], np.eye(3)[None, None, :, :]).reshape(-1, 9, 3)], axis=1)
    projection = np.einsum("nvc,nac->nav", local, axes)
    radius = np.abs(axes) @ half
    separated = (projection.min(axis=2) >= radius + 1e-5) | (projection.max(axis=2) <= -radius - 1e-5)
    return bool(np.any(~np.any(separated, axis=1)))


def audit_access(doc, routes, roof_specs):
    """以 0.6×1.8 格玩家及横向 1u 余量检测路线，额外验证脚下支撑与屋顶共边。"""
    faces = _static_faces(doc)
    triangles = np.array([np.array(v)[[0, i, i + 1]] for v, _ in faces for i in range(1, len(v) - 1)])
    tri_min, tri_max = triangles.min(axis=1), triangles.max(axis=1)
    edges0, edges1 = triangles[:, 1] - triangles[:, 0], triangles[:, 2] - triangles[:, 0]
    upward = np.cross(edges0, edges1)[:, 1] > 1e-5
    support = triangles[upward]
    support_min, support_max = tri_min[upward], tri_max[upward]
    sample_count = 0

    def support_height(x, y, z):
        near = ((support_min[:, 0] <= x) & (support_max[:, 0] >= x) &
                (support_min[:, 2] <= z) & (support_max[:, 2] >= z) &
                (support_min[:, 1] <= y + 8.05) & (support_max[:, 1] >= y - 8.05))
        t = support[near]
        if not len(t):
            return None
        a, b, c = t[:, 0], t[:, 1], t[:, 2]
        v0, v1 = b[:, [0, 2]] - a[:, [0, 2]], c[:, [0, 2]] - a[:, [0, 2]]
        q = np.array([x, z]) - a[:, [0, 2]]
        det = v0[:, 0] * v1[:, 1] - v0[:, 1] * v1[:, 0]
        u = (q[:, 0] * v1[:, 1] - q[:, 1] * v1[:, 0]) / det
        v = (v0[:, 0] * q[:, 1] - v0[:, 1] * q[:, 0]) / det
        height = a[:, 1] + u * (b[:, 1] - a[:, 1]) + v * (c[:, 1] - a[:, 1])
        valid = (u >= -1e-4) & (v >= -1e-4) & (u + v <= 1.0001) & (np.abs(height - y) <= 8.05)
        return float(height[valid].max()) if np.any(valid) else None

    for access in routes:
        points = np.array(access["points"])
        for p0, p1 in zip(points[:-1], points[1:]):
            count = max(1, math.ceil(float(np.linalg.norm(p1 - p0)) / 2))
            for t in np.linspace(0, 1, count + 1):
                x, y, z = p0 + (p1 - p0) * t
                # 用玩家脚印最高支撑面解算踏阶高度，再检查完整身体，不能忽略膝盖以下的障碍。
                heights = []
                for dx, dz in ((dx, dz) for dx in (-5.8, 0, 5.8) for dz in (-5.8, 0, 5.8)):
                    height = support_height(x + dx, y, z + dz)
                    assert height is not None, f"{access['name']}: unsupported at {np.round([x + dx, y, z + dz], 2)}"
                    heights.append(height)
                foot_y = max(heights)
                center = np.array([x, foot_y + 15.05, z])
                half = np.array([5.8, 15.0, 5.8])
                near = np.all(tri_min <= center + half, axis=1) & np.all(tri_max >= center - half, axis=1)
                if _box_intersects_triangles(triangles[near], center, half):
                    blockers = []
                    for element in doc["elements"]:
                        ef = _static_faces(dict(doc, elements=[element]))
                        et = np.array([np.array(v)[[0, i, i + 1]] for v, _ in ef for i in range(1, len(v) - 1)])
                        if len(et) and _box_intersects_triangles(et, center, half):
                            blockers.append(element["name"])
                    raise AssertionError(f"{access['name']}: blocked at {np.round([x, y, z], 2)}: {blockers}")
                sample_count += 1

    by_name = {e["name"]: e for e in doc["elements"]}
    seam_edges = 0
    for spec in roof_specs:
        shell = by_name[f"{spec['name']}_continuous_shell"]
        drum = by_name[f"{spec['name']}_clerestory"]
        r, y = spec["inner_radius_units"], spec["join_y_units"]
        drum_vertices = np.array(list(drum["vertices"].values())) + np.array(drum["origin"])
        shell_vertices = np.array(list(shell["vertices"].values()))
        for a in np.arange(-spec["angle_limit_degrees"], spec["angle_limit_degrees"] + 0.1, spec["angular_step_degrees"]):
            p = np.array(polar(r, a, y))
            assert np.linalg.norm(shell_vertices - p, axis=1).min() < 0.001, f"{spec['name']}: roof seam vertex missing"
            assert np.linalg.norm(drum_vertices - p, axis=1).min() < 0.001, f"{spec['name']}: drum seam vertex missing"
        seam_edges += spec["shared_roof_drum_edges"]
    return {"routes_checked": len(routes), "player_volume_samples": sample_count,
            "player_width_blocks": 0.6, "player_height_blocks": 1.8,
            "horizontal_margin_units": 1.0, "headroom_checked_units": 30.05,
            "max_step_height_units": 8.0, "unsupported_samples": 0,
            "blocked_samples": 0, "shared_roof_drum_edges": seam_edges}

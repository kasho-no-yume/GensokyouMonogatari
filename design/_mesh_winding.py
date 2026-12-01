"""Normalize render-only faces of the delivered ritual authoring primitives.

Do not feed the normalized faces back into occupancy/clearance generation: changing
a polygon fan can change rasterization and invalidate an existing layout identity.
UVs stay attached to their original vertex keys. Open tubes stay open; temporary
boundary caps are used only to measure orientation, never exported as new faces.
"""
from collections import defaultdict, deque
from dataclasses import dataclass

import numpy as np


@dataclass(frozen=True)
class WindingReport:
    name: str
    input_faces: int
    output_faces: int
    reversed_faces: int
    repaired_caps: int
    components: int
    open_components: int


def _edges(faces):
    edges = defaultdict(list)
    for fid, face in faces.items():
        keys = face["vertices"]
        for a, b in zip(keys, keys[1:] + keys[:1]):
            if a == b:
                raise ValueError(f"Repeated adjacent vertex in {fid}")
            edges[tuple(sorted((a, b)))].append((fid, a, b))
    return edges


def _cycle(edges):
    outgoing, incoming = {}, {}
    for a, b in edges:
        if a in outgoing or b in incoming:
            raise ValueError("Branching mesh boundary; cannot infer a cap safely")
        outgoing[a], incoming[b] = b, a
    if set(outgoing) != set(incoming):
        raise ValueError("Open boundary chain; expected a closed rim")
    remaining, loops = set(outgoing), []
    while remaining:
        start = min(remaining)
        loop, current = [], start
        while current in remaining:
            remaining.remove(current)
            loop.append(current)
            current = outgoing[current]
        if current != start or len(loop) < 3:
            raise ValueError("Invalid mesh boundary loop")
        loops.append(loop)
    return loops


def _repair_odd_caps(faces):
    """Repair only the known overlapping odd-sided center-fan construction.

    Its final quad wraps past vertex zero and duplicates a perimeter sector.
    Rebuild that existing cap as a non-overlapping triangle fan, using the
    surrounding side edges (not world axes) to preserve its orientation and UVs.
    """
    bad = {edge for edge, rows in _edges(faces).items() if len(rows) > 2}
    if not bad:
        return faces, 0
    centers = sorted({k for f in faces.values() for k in f["vertices"] if k.startswith("vc")})
    replacements, skipped = {}, set()
    for center in centers:
        group = {fid: f for fid, f in faces.items() if center in f["vertices"]}
        rim_vertices = {k for f in group.values() for k in f["vertices"] if k != center}
        if not any(set(edge) <= rim_vertices for edge in bad):
            continue
        side_faces = {fid: f for fid, f in faces.items() if fid not in group}
        rim = [(a, b) for rows in _edges(side_faces).values() if len(rows) == 1
               for _, a, b in rows if a in rim_vertices and b in rim_vertices]
        loops = _cycle(rim)
        if len(loops) != 1 or set(loops[0]) != rim_vertices or len(rim_vertices) % 2 != 1:
            raise ValueError("Non-manifold mesh is not the delivered odd-sided cap pattern")
        uv = {}
        template = next(iter(group.values()))
        for face in group.values():
            if face.get("texture") != template.get("texture"):
                raise ValueError("Cap materials differ; refusing to invent a UV seam")
            for key, point in face["uv"].items():
                if key in uv and not np.allclose(uv[key], point, atol=1e-6, rtol=0):
                    raise ValueError("Cap UVs disagree at a shared vertex")
                uv[key] = point
        first = next(iter(group))
        ring = loops[0]
        new_faces = {}
        for i, (a, b) in enumerate(zip(ring, ring[1:] + ring[:1])):
            keys = [center, b, a]  # Oppose the side's directed boundary edge.
            name = f"{first}_cap_{i:03d}"
            if name in faces:
                raise ValueError("Generated cap face ID collision")
            new_faces[name] = {**template, "vertices": keys, "uv": {k: list(uv[k]) for k in keys}}
        replacements[first] = new_faces
        skipped.update(group)
    result = {}
    for fid, face in faces.items():
        if fid in replacements:
            result.update(replacements[fid])
        if fid not in skipped:
            result[fid] = face
    if any(len(rows) > 2 for rows in _edges(result).values()):
        raise ValueError("Unresolved non-manifold mesh; explicit authoring repair required")
    return result, len(replacements)


def _signed_volume(faces, vertices):
    origin = np.mean([vertices[k] for f in faces.values() for k in f["vertices"]], axis=0)
    volume = 0.0
    for face in faces.values():
        points = [vertices[k] - origin for k in face["vertices"]]
        for i in range(1, len(points) - 1):
            volume += float(np.dot(points[0], np.cross(points[i], points[i + 1]))) / 6
    boundary = [(a, b) for rows in _edges(faces).values() if len(rows) == 1 for _, a, b in rows]
    for loop in _cycle(boundary):
        center = np.mean([vertices[k] for k in loop], axis=0) - origin
        for a, b in zip(loop, loop[1:] + loop[:1]):
            volume += float(np.dot(center, np.cross(vertices[b] - origin, vertices[a] - origin))) / 6
    return volume, bool(boundary)


def outward_mesh(element):
    """Return a non-mutating render view plus a reproducible topology report.

    Orientable edges determine local consistency; signed enclosed volume chooses
    the outside. This preserves connected inner bowl/tube walls, unlike flipping
    each face away from the element's center. Degenerate sheets fail explicitly.
    """
    try:
        faces = {fid: face for fid, face in element["faces"].items() if len(face["vertices"]) >= 3}
        input_faces = len(faces)
        faces, cap_count = _repair_odd_caps(faces)
        adjacency = defaultdict(list)
        for rows in _edges(faces).values():
            if len(rows) == 2:
                (a, x, y), (b, X, Y) = rows
                same = x == X and y == Y
                adjacency[a].append((b, same))
                adjacency[b].append((a, same))
        flips, components = {}, []
        for start in faces:
            if start in flips:
                continue
            flips[start] = False
            queue, component = deque([start]), []
            while queue:
                fid = queue.popleft()
                component.append(fid)
                for neighbor, same in adjacency[fid]:
                    desired = flips[fid] ^ same
                    if neighbor not in flips:
                        flips[neighbor] = desired
                        queue.append(neighbor)
                    elif flips[neighbor] != desired:
                        raise ValueError("Non-orientable face adjacency")
            components.append(component)

        def oriented(fid):
            face = faces[fid]
            if not flips[fid]:
                return face
            keys = face["vertices"]
            return {**face, "vertices": keys[:1] + keys[:0:-1]}

        vertices = {k: np.array(p, dtype=float) for k, p in element["vertices"].items()}
        open_count = 0
        for component in components:
            shell = {fid: oriented(fid) for fid in component}
            volume, opened = _signed_volume(shell, vertices)
            points = np.array([vertices[k] for f in shell.values() for k in f["vertices"]])
            tolerance = max(1e-9, float(np.linalg.norm(np.ptp(points, axis=0))) ** 3 * 1e-12)
            if abs(volume) <= tolerance:
                raise ValueError("Zero-volume sheet needs an explicit front-side contract")
            if volume < 0:
                for fid in component:
                    flips[fid] = not flips[fid]
            open_count += opened
        result = {**element, "faces": {fid: oriented(fid) for fid in faces}}
        report = WindingReport(element["name"], input_faces, len(faces), sum(flips.values()),
                               cap_count, len(components), open_count)
        return result, report
    except (KeyError, ValueError) as error:
        raise ValueError(f"Mesh winding {element.get('name', '<unnamed>')}: {error}") from error

"""One unsplit, model-derived selection box per authored pedestal.

These client assets are independent of the published occupancy layouts and their
migration fingerprints. Never derive them from voxel/collision/item-sweep boxes.
"""
import re
from collections import defaultdict

import numpy as np

from _bbmodel_kit import cube_world_faces, mesh_world_faces


_GROUP = re.compile(r"(?:pedestal_(?:(?:body|base)_)?|candle_pedestal_|lectern_t\d+_)(\d+)$")
_ELEMENTS = tuple(re.compile(pattern) for pattern in (
    r"pedestal_(\d+)_",
    r"pedestal_(?:body|claw|stud|rim|base|leg|tray|ring)_(\d+)(?:_|$)",
    r"ped_(?:stand|lug)_(\d+)(?:_|$)",
    r"cradle_(?:base|prong)_(\d+)(?:_|$)",
    r"desk_(\d+)_(?:plinth|base|body|leg|top|rim|cabinet|scrolls|ear|lapis_band)(?:_|$)",
))


def pedestal_owner(element, parents):
    name = element["name"]
    if name.startswith("preview_item_") or re.match(r"pedestal_\d+_conduit", name):
        return None
    for parent in reversed(parents):
        if match := _GROUP.fullmatch(parent["name"]):
            return int(match[1])
    for pattern in _ELEMENTS:
        if match := pattern.match(name):
            return int(match[1])
    return None


def pedestal_geometry(doc):
    """Return actual, statically transformed vertices, grouped by authored ID."""
    elements = {element["uuid"]: element for element in doc["elements"]}
    moving = set()
    for clip in doc.get("animations", []):
        for animator in clip["animators"].values():
            if any(any(float(frame["data_points"][0][axis]) != (1 if frame["channel"] == "scale" else 0)
                       for axis in "xyz") for frame in animator.get("keyframes", [])):
                moving.add(animator["name"])
    points = defaultdict(list)

    def walk(nodes, parents):
        for node in nodes:
            if isinstance(node, dict):
                walk(node["children"], parents + [node])
                continue
            element = elements[node]
            owner = pedestal_owner(element, parents)
            if owner is None:
                continue
            assert not moving.intersection(parent["name"] for parent in parents), \
                f"Moving pedestal {owner} needs a selection box following its body transform"
            faces = (mesh_world_faces if element["type"] == "mesh" else cube_world_faces)(element, parents)
            points[owner].extend(vertices for vertices, _ in faces)

    walk(doc["outliner"], [])
    return {slot: np.vstack(vertices) / 16 + [.5, 0, .5] for slot, vertices in points.items()}


def selection_asset(doc, layout):
    points = pedestal_geometry(doc)
    expected = {slot["id"] for slot in layout["slots"]}
    assert set(points) == expected, f"{layout['id']}: pedestal geometry IDs {sorted(points)} != slots {sorted(expected)}"
    pedestals = []
    for slot in layout["slots"]:
        vertices = points[slot["id"]]
        lower, upper = vertices.min(axis=0), vertices.max(axis=0)
        assert np.isfinite(vertices).all() and np.all(upper > lower), f"Invalid pedestal {layout['id']}/{slot['id']}"
        pedestals.append({"slot": slot["id"], "bounds": np.round(np.r_[lower, upper], 6).tolist()})
    return {"layout": layout["id"], "pedestals": pedestals}


def export_selection(doc, layout, assets, write_json):
    if not layout["slots"]:
        return
    namespace, name = layout["id"].split(":")
    assert namespace == "gensokyou"
    write_json(assets / "model_ritual_selection" / f"{name}.json", selection_asset(doc, layout))

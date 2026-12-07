"""Generate/check ritual recipes from the sole authored cost manifest.

See docs/ritual-crafting-guidelines.md for progression, layout and state-preserving upgrades.
"""
import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
DATA = RES / "data/gensokyou"
MANIFEST = ROOT / "tools/data/ritual_workbench_costs.json"
COMPONENT = "gensokyou:model_ritual_layout"

PRODUCTION = {"designed", "provisional-high-tier"}
RANGES = [(9, 16), (16, 25), (25, 36), (36, 49), (49, 64), (64, 81)]


def positions(tier):
    radius = [1, 2, 2, 3, 3, 4][tier]
    slots = {r * 9 + c for r in range(4 - radius, 5 + radius)
             for c in range(4 - radius, 5 + radius)
             if tier not in (1, 3) or (abs(r - 4), abs(c - 4)) != (radius, radius)}
    pairs = sorted((s for s in slots if s < 40),
                   key=lambda s: (max(abs(s // 9 - 4), abs(s % 9 - 4)),
                                  abs(s // 9 - 4) + abs(s % 9 - 4), s))
    return [40] + [s for first in pairs for s in (first, 80 - first)]


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def text(data):
    return json.dumps(data, ensure_ascii=False, indent=2) + "\n"


def counted(ingredients):
    grouped = {}
    for ingredient in ingredients:
        key = json.dumps(ingredient, sort_keys=True, separators=(",", ":"))
        grouped.setdefault(key, {"ingredient": ingredient, "count": 0})["count"] += 1
    return list(grouped.values())


def validate(entries):
    identities = set()
    for entry in entries:
        identity = (entry["ritual"], entry["tier"])
        assert identity not in identities, f"Duplicate ritual/tier: {identity}"
        identities.add(identity)
        previous = max((e for e in entries if e["ritual"] == entry["ritual"] and e["tier"] < entry["tier"]),
                       key=lambda e: e["tier"], default=None)
        expected = None if previous is None else previous["layout"]
        assert entry["core_from"] == expected, f'Wrong predecessor: {entry["layout"]}'
        if entry["recipe_status"] not in PRODUCTION:
            assert entry["recipe_status"] == "pending-independent-design" and entry["tier"] > 2 and not entry["costs"], entry["layout"]
            continue
        assert entry["recipe_status"] == ("designed" if entry["tier"] <= 2 else "provisional-high-tier"), entry["layout"]
        core = entry["costs"][0]["ingredient"]
        if previous is None:
            assert core.get("type") == "neoforge:components" and core.get("strict") is True and core["components"] == {}, entry["layout"]
            assert core["items"][0] == "gensokyou:ritual_core", entry["layout"]
        else:
            assert core == {"type": "gensokyou:ritual_core_upgrade", "layout": "gensokyou:" + previous["layout"]}, entry["layout"]
        items = set()
        for cost in entry["costs"][1:]:
            assert cost["count"] > 0, entry["layout"]
            ingredient = cost["ingredient"]
            ids = [ingredient["item"]] if "item" in ingredient else ingredient.get("items", [])
            assert not {"gensokyou:ritual_core", "gensokyou:model_ritual_core"}.intersection(ids), entry["layout"]
            assert COMPONENT not in ingredient.get("components", {}), entry["layout"]
            for item in ids:
                if item.startswith("gensokyou:ritual_stone_"):
                    assert item.endswith("_" + str(entry["tier"])), f'Wrong stone tier: {entry["layout"]}/{item}'
            items.update(ids)
        assert {"gensokyou:ritual_pedestal", "gensokyou:ritual_stone_" + str(entry["tier"]),
                "gensokyou:ritual_stone_stairs_" + str(entry["tier"])} <= items, entry["layout"]


def ordered_recipe(entry, costs=None):
    costs = entry["costs"] if costs is None else costs
    slots = positions(entry["tier"])
    total = sum(c["count"] for c in costs)
    low, high = RANGES[entry["tier"]]
    if total != len(slots) or not low <= total <= high or costs[0]["count"] != 1:
        raise ValueError(f'{entry["layout"]}: expected {len(slots)} single-item cells and one central core')
    cells = []
    for material, cost in enumerate(costs):
        for _ in range(cost["count"]):
            cells.append({"slot": slots[len(cells)], "material": material, "count": 1})
    return {"type": "gensokyou:ritual_workbench", "ritual": entry["ritual"],
            "tier": entry["tier"], "gate": entry["tier"],
            "materials": [c["ingredient"] for c in costs], "cells": sorted(cells, key=lambda c: c["slot"]),
            "result": {"id": "gensokyou:model_ritual_core", "count": 1,
                       "components": {COMPONENT: "gensokyou:" + entry["layout"]}}}


def model_recipe(name, ingredients):
    """Model exporters supply a layout name; authored costs live only in MANIFEST."""
    entries = {e["layout"]: e for e in read(MANIFEST)}
    if name not in entries or entries[name]["recipe_status"] not in PRODUCTION:
        raise ValueError(f"Author {name} in ritual_workbench_costs.json before exporting its recipe")
    return ordered_recipe(entries[name])


def capture():
    raise ValueError("Author independent costs in ritual_workbench_costs.json")


def assets():
    entries = read(MANIFEST)
    validate(entries)
    out = {}
    for entry in entries:
        if entry["recipe_status"] in PRODUCTION:
            out[DATA / "recipe" / (entry["layout"] + ".json")] = ordered_recipe(entry)
    ids = {"gensokyou:" + e["layout"] for e in entries if e["recipe_status"] in PRODUCTION}
    # Replace old book crafting pages in place and add one page per previously
    # structure-only tier, keeping the existing descriptions and progression gates.
    by_ritual = {}
    for entry in entries:
        if entry["recipe_status"] in PRODUCTION:
            by_ritual.setdefault(entry["ritual"], []).append(entry)
    for path in (RES / "assets/gensokyou/patchouli_books/gensokyou_book/en_us/entries").glob("*.json"):
        book = read(path)
        if path.stem == "ritual_crafting_workbench":
            key = "gensokyou.book.ritual.workbench.upgrades"
            if not any(p.get("text") == key for p in book["pages"]):
                book["pages"].insert(1, {"type": "patchouli:text", "text": key})
            out[path] = book
        found = set()
        ritual = None
        for page in book.get("pages", []):
            if page.get("recipe") in ids and page.get("type") in ("patchouli:crafting", "gensokyou:ritual_workbench_page"):
                page["type"] = "gensokyou:ritual_workbench_page"
                found.add(page["recipe"])
            if page.get("ritual") in by_ritual and path.stem == "ritual_" + page["ritual"].split(":")[1]:
                ritual = page["ritual"]
        if ritual:
            for entry in by_ritual[ritual]:
                identifier = "gensokyou:" + entry["layout"]
                if identifier in found:
                    continue
                page = {"type": "gensokyou:ritual_workbench_page", "recipe": identifier}
                gate = [None, "nether_unlock", "end_unlock", "gensokyo_unlock", "tier_4", "tier_5"][entry["tier"]]
                if gate:
                    page["advancement"] = "gensokyou:guide/" + gate
                book["pages"].append(page)
                found.add(identifier)
        if found:
            out[path] = book
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--capture", action="store_true")
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    if args.capture:
        capture()
        return
    for path, data in assets().items():
        if args.check:
            assert read(path) == data, f"Stale workbench resource: {path.relative_to(ROOT)}"
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text(data), encoding="utf-8")
    entries = read(MANIFEST)
    active = sum(e['recipe_status'] in PRODUCTION for e in entries)
    print(f"Ritual workbench {'PASS' if args.check else 'generated'}: {active} recipes, {len(entries)-active} design-pending tiers")


if __name__ == "__main__":
    main()

"""Generate/check explicit ritual workbench recipes against the reviewed cost snapshot.

The snapshot records old acquisition costs. Grid positions are authored concentric
crafting positions, independent of world/model geometry. Run --check in validation.
"""
import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
DATA = RES / "data/gensokyou"
MANIFEST = ROOT / "tools/data/ritual_workbench_costs.json"
COMPONENT = "gensokyou:model_ritual_layout"

# Centre, cardinal arms, corners; subsequent concentric rings retain a readable matrix.
POSITIONS = [40, 4, 76, 36, 44, 0, 8, 72, 80]
POSITIONS += [r * 9 + c for radius in range(1, 5) for r in range(9) for c in range(9)
              if max(abs(r - 4), abs(c - 4)) == radius and r * 9 + c not in POSITIONS]
assert len(POSITIONS) == len(set(POSITIONS)) == 81


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def text(data):
    return json.dumps(data, ensure_ascii=False, indent=2) + "\n"


def counted(ingredients):
    grouped = {}
    for ingredient in ingredients:
        key = json.dumps(ingredient, sort_keys=True, separators=(",", ":"))
        grouped.setdefault(key, {"ingredient": ingredient, "count": 0})["count"] += 1
    return list(grouped.values())


def ordered_recipe(entry, costs=None):
    costs = entry["costs"] if costs is None else costs
    cells = []
    for material, cost in enumerate(costs):
        remaining = cost["count"]
        # Small recipes place repeated items on separate arms; large legacy costs
        # use counted cells (at most 64) to fit within the real inventory.
        step = 1 if sum(c["count"] for c in costs) <= 9 else 64
        while remaining:
            amount = min(step, remaining)
            if len(cells) == 81:
                raise ValueError(f'{entry["layout"]}: acquisition cost exceeds 81 stacks')
            cells.append({"slot": POSITIONS[len(cells)], "material": material, "count": amount})
            remaining -= amount
    return {"type": "gensokyou:ritual_workbench", "ritual": entry["ritual"],
            "tier": entry["tier"], "gate": entry["tier"],
            "materials": [c["ingredient"] for c in costs], "cells": sorted(cells, key=lambda c: c["slot"]),
            "result": {"id": "gensokyou:model_ritual_core", "count": 1,
                       "components": {COMPONENT: "gensokyou:" + entry["layout"]}}}


def model_recipe(name, ingredients):
    """Shared with model_ritual_items.py so model exports keep the dedicated recipe type."""
    entries = {e["layout"]: e for e in read(MANIFEST)}
    if name not in entries:
        raise ValueError(f"Add {name} to ritual_workbench_costs.json before exporting its recipe")
    from model_ritual_items import sources, LEGACY_FAMILIES, ITEM
    variants = {"gensokyou:" + key for key in sources()}
    legacy = {"gensokyou:" + key for key in sources(LEGACY_FAMILIES)}
    converted = [{"type": "neoforge:components", "items": [ITEM, item] if item in legacy else [ITEM],
                  "components": {COMPONENT: item}} if item in variants else {"item": item} for item in ingredients]
    return ordered_recipe(entries[name], counted(converted))


def capture():
    """One-time cost audit, before converting any ordinary crafting recipe."""
    if MANIFEST.exists():
        raise ValueError("The reviewed acquisition snapshot already exists")
    old = {}
    for path in DATA.joinpath("recipe").glob("*.json"):
        recipe = read(path)
        result = recipe.get("result", {})
        layout = result.get("components", {}).get(COMPONENT) if isinstance(result, dict) else None
        if layout:
            old[layout] = (path.name, recipe)
    layouts = {}
    for path in DATA.joinpath("model_rituals").glob("*.json"):
        model = read(path)
        layouts[(model["pattern"], model["level"])] = model["id"].split(":")[1]
    entries = []
    for path in sorted(DATA.joinpath("rituals").glob("*.json")):
        pattern = read(path)
        if path.stem == "sair_energy_circle":
            continue  # Explicitly creative-only in the existing migration ledger.
        for level in pattern["levels"]:
            tier = level["level"]
            if tier not in pattern["tiers"]:
                continue
            layout = layouts[(pattern["id"], tier)]
            previous = old.get("gensokyou:" + layout)
            if previous:
                source, recipe = previous
                costs = counted(recipe["ingredients"])
                origin = "3x3:" + source
            else:
                # User decision: remaining recipes will be independently designed.
                # Do not turn old world-structure materials into production costs.
                costs = []
                origin = "legacy-structure:" + path.name
            entry = {"layout": layout, "ritual": pattern["id"], "tier": tier, "origin": origin,
                     "model_status": "integrated; acceptance remains owned by model migration",
                     "recipe_status": "migrate-existing" if previous else "pending-independent-design", "costs": costs}
            if previous:
                ordered_recipe(entry)
            entries.append(entry)
    MANIFEST.parent.mkdir(parents=True, exist_ok=True)
    MANIFEST.write_text(text(entries), encoding="utf-8")
    print(f"Captured {len(entries)} tiers: {len(old)} existing recipes; {len(entries)-len(old)} pending independent design")


def assets():
    entries = read(MANIFEST)
    out = {}
    for entry in entries:
        if entry["recipe_status"] == "migrate-existing":
            out[DATA / "recipe" / (entry["layout"] + ".json")] = ordered_recipe(entry)
    ids = {"gensokyou:" + e["layout"] for e in entries if e["recipe_status"] == "migrate-existing"}
    # Replace old book crafting pages in place and add one page per previously
    # structure-only tier, keeping the existing descriptions and progression gates.
    by_ritual = {}
    for entry in entries:
        if entry["recipe_status"] == "migrate-existing":
            by_ritual.setdefault(entry["ritual"], []).append(entry)
    for path in (RES / "assets/gensokyou/patchouli_books/gensokyou_book/en_us/entries").glob("*.json"):
        book = read(path)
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
    active = sum(e['recipe_status'] == 'migrate-existing' for e in entries)
    print(f"Ritual workbench {'PASS' if args.check else 'generated'}: {active} recipes, {len(entries)-active} design-pending tiers")


if __name__ == "__main__":
    main()

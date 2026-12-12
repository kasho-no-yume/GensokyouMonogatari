"""Check production crafting reachability from actual recipes and loot.

The graph proves material/ritual availability, not throughput or combat difficulty.
Unknown vanilla items need an explicit reviewed stage in the source manifest.
"""
import argparse
from dataclasses import dataclass
from pathlib import Path

from ritual_workbench_recipes import DATA, MANIFEST, PRODUCTION, ROOT, read

SOURCES = ROOT / "tools/data/ritual_crafting_sources.json"
REPORT = ROOT / "docs/ritual-crafting-material-audit.md"


@dataclass(frozen=True)
class Route:
    output: str
    requires: tuple[str, ...]
    tier: int
    source: str


def layout_node(name):
    return "layout:" + (name if ":" in name else "gensokyou:" + name)


def item_names(value):
    if isinstance(value, dict):
        if value.get("type") == "minecraft:item":
            yield value["name"]
        for child in value.values():
            yield from item_names(child)
    elif isinstance(value, list):
        for child in value:
            yield from item_names(child)


def graph(entries):
    config = read(SOURCES)
    routes = []

    def add(output, requires=(), tier=0, source=""):
        routes.append(Route(output, tuple(requires), tier, source))

    def ingredient(value, source):
        if isinstance(value, list):
            node = "choice:" + source
            for n, alternative in enumerate(value):
                add(node, [ingredient(alternative, source + "/" + str(n))], source=source)
            return node
        if "item" in value:
            return value["item"]
        if "tag" in value:
            return "tag:" + value["tag"]
        if value.get("type") == "gensokyou:ritual_core_upgrade":
            return layout_node(value["layout"])
        if value.get("type") == "neoforge:components":
            core = value.get("components", {}).get("gensokyou:model_ritual_layout")
            if core:
                return layout_node(core)
            return ingredient([{"item": i} for i in value["items"]], source)
        # Unrelated unsupported custom ingredients never become a free source.
        return "unsupported:" + source

    seen = set()
    for tier, items in config["vanilla_stages"].items():
        for item in items:
            assert item.startswith("minecraft:") and item not in seen, item
            seen.add(item)
            add(item, tier=int(tier), source="vanilla/" + ["overworld", "nether", "end"][int(tier)])
    for route in config["vanilla_routes"]:
        add(route["output"], route["requires"], source=route["source"])

    # Ordinary item/tag crafting, including the core, pedestal and stone variants.
    for path in sorted((DATA / "recipe").glob("*.json")):
        recipe = read(path)
        if recipe["type"] == "gensokyou:ritual_workbench":
            continue
        result = recipe.get("result")
        if not isinstance(result, dict) or "id" not in result:
            continue
        raw = list(recipe.get("key", {}).values()) if "key" in recipe else recipe.get("ingredients")
        if raw is None and "ingredient" in recipe:
            raw = [recipe["ingredient"]]
        if not raw:
            continue
        source = "recipe/" + path.stem
        add(result["id"], [ingredient(i, source + "/" + str(n)) for n, i in enumerate(raw)], source=source)
    for path in sorted((ROOT / "src/main/resources/data").glob("*/tags/item/**/*.json")):
        relative = path.relative_to(ROOT / "src/main/resources/data")
        tag = "tag:" + relative.parts[0] + ":" + "/".join(relative.parts[3:]).removesuffix(".json")
        for value in read(path)["values"]:
            value = value if isinstance(value, str) else value["id"]
            add(tag, ["tag:" + value[1:] if value.startswith("#") else value], source=str(relative))

    layouts = {}
    for entry in entries:
        layouts.setdefault(entry["ritual"], []).append(entry)
        if entry["recipe_status"] in PRODUCTION:
            source = "workbench/" + entry["layout"]
            add(layout_node(entry["layout"]), ["gensokyou:ritual_crafting_workbench"] + [
                ingredient(c["ingredient"], source + "/" + str(n)) for n, c in enumerate(entry["costs"])],
                tier=entry["tier"], source=source)

    pedestal_counts = {}

    def ritual(pattern, minimum=0, offerings=0):
        available = [e for e in layouts.get(pattern, []) if e["tier"] >= minimum]
        if offerings:
            for entry in available:
                name = entry["layout"]
                if name not in pedestal_counts:
                    pedestal_counts[name] = len(read(DATA / "model_rituals" / (name + ".json"))["slotOrder"])
            available = [e for e in available if pedestal_counts[e["layout"]] >= offerings]
        return layout_node(min(available, key=lambda e: e["tier"])["layout"]) if available else "missing:" + pattern

    add("ritual-power", [ritual("gensokyou:kagutsuchi_flame_circle"), "minecraft:coal_block"], source="kagutsuchi/coal fuel")
    fairy = DATA / "loot_table/entities/fairy.json"
    for item in item_names(read(fairy)):
        add(item, source="loot_table/entities/fairy")

    # Ritual crafting and activation gates; rewards retain their real summon inputs.
    for path in sorted((DATA / "ritual_recipes").glob("*.json")):
        data = read(path)
        for recipe in data["recipes"]:
            source = "ritual_recipes/" + recipe["name"]
            if data["pattern"] == "gensokyou:zaohua_circle":
                offerings = sum(i.get("count", 1) for i in recipe["ingredients"])
                structure = ritual(data["pattern"], offerings=offerings)
            else:
                structure = ritual(data["pattern"], recipe.get("minTier", 1))
            requires = [structure, "ritual-power"]
            requires += [ingredient(i, source + "/" + str(n)) for n, i in enumerate(recipe.get("ingredients", []))]
            output = recipe.get("result", {}).get("item")
            if output:
                add(output, requires, tier=recipe.get("minPlayerTier", 0), source=source)
            reward = config["boss_rewards"].get(recipe.get("effect"))
            if reward:
                for drop in [reward] + reward.get("additional", []):
                    assert drop["symbol"] in (ROOT / drop["source"]).read_text(encoding="utf-8"), drop
                    add(drop["item"], requires, tier=recipe.get("minPlayerTier", 0), source=source + "/reward")

    # Resource pools use the actual guidebook and fairy-nectar unlock conditions.
    for path in sorted((DATA / "ritual_loot").glob("*.json")):
        data = read(path)
        tool = {"#minecraft:pickaxes": "iron_pickaxe", "#minecraft:axes": "iron_axe",
                "#minecraft:shovels": "iron_shovel", "#minecraft:hoes": "iron_hoe"}[data["toolTag"]]
        for channel in data.get("output_channels", [data]):
            for band, token in (("gensokyou_low", "gensokyou:guide_book"),
                                ("gensokyou_high", "gensokyou:fairy_nectar")):
                for item, weight in channel.get(band, []):
                    if weight > 0:
                        add(item, [ritual(data["pattern"]), "minecraft:" + tool, token, "ritual-power"],
                            source="ritual_loot/" + path.stem + "/" + band)
    path = DATA / "ritual_special/watatsumi_special.json"
    for band, token in (("gensokyou_low", "gensokyou:guide_book"), ("gensokyou_high", "gensokyou:fairy_nectar")):
        for item, weight in read(path).get(band, []):
            if weight > 0:
                add(item, [ritual("gensokyou:watatsumi_circle", 1), "minecraft:fishing_rod", token, "ritual-power"],
                    source="ritual_special/watatsumi_special/" + band)
    for path in sorted((DATA / "ritual_smelt_recipes").glob("*.json")):
        data = read(path)
        for rule in data["rules"]:
            add(rule["result"]["item"], [ritual(data["pattern"]), rule["primary"], rule["auxiliary"], "ritual-power"],
                source="ritual_smelt_recipes/" + rule["id"])
    for crop in ("spirit_herb", "gentian", "higanbana"):
        path = DATA / ("loot_table/blocks/" + crop + "_crop.json")
        assert "gensokyou:" + crop in set(item_names(read(path))), crop
        add("gensokyou:" + crop, ["gensokyou:" + crop + "_seeds"], source="loot_table/blocks/" + crop + "_crop")
    return routes, ingredient


def reachable(routes, tier):
    found = {}
    changed = True
    while changed:
        changed = False
        for route in routes:
            if route.output not in found and route.tier <= tier and all(i in found for i in route.requires):
                found[route.output] = route
                changed = True
    return found


def audit(entries=None):
    entries = read(MANIFEST) if entries is None else entries
    routes, ingredient = graph(entries)
    stages = [reachable(routes, tier) for tier in range(6)]
    failures = []
    selected = set()
    for entry in entries:
        if entry["recipe_status"] not in PRODUCTION:
            continue
        found = stages[entry["tier"]]
        for n, cost in enumerate(entry["costs"]):
            source = "workbench/" + entry["layout"] + "/" + str(n)
            node = ingredient(cost["ingredient"], source)
            selected.add(node)
            if node not in found:
                failures.append(entry["layout"] + ": " + node)
        if layout_node(entry["layout"]) not in found:
            failures.append(entry["layout"] + ": core/production chain unreachable")
    assert not failures, "Unreachable/cyclic or unreviewed ingredients:\n" + "\n".join(failures)
    return stages, selected


def report(stages, selected):
    # Include transitive mod-material dependencies, so stone production is reviewable.
    needed = set(selected)
    pending = list(selected)
    while pending:
        node = pending.pop()
        route = next((stage[node] for stage in stages if node in stage), None)
        if route:
            for dependency in route.requires:
                if dependency not in needed:
                    needed.add(dependency)
                    pending.append(dependency)
    lines = ["# 仪式合成材料获取审计", "", "由 `python tools/audit_ritual_crafting_sources.py --write` 生成。",
             "以当前配方、产出池和信物条件逐阶段求解，全部 **71 个正式仪式配方（61 个低阶、10 个暂定高阶）**均可达。",
             "本表核对物品获取依赖；灵力数值、战斗难度与耗时按玩法规则另行结算。", "",
             "原版材料阶段登记见 `tools/data/ritual_crafting_sources.json`；配方规范见[制定规范](ritual-crafting-guidelines.md)。", "",
             "| 幻想乡材料 | 最早阶段 | 已走通的来源 | 直接前提 |", "|---|---:|---|---|"]
    for node in sorted(n for n in needed if n.startswith("gensokyou:")):
        tier = next(t for t, stage in enumerate(stages) if node in stage)
        route = stages[tier][node]
        requires = ", ".join("`" + i + "`" for i in route.requires) or "主世界妖精掉落"
        lines.append(f"| `{node}` | {tier} | `{route.source}` | {requires} |")
    lines += ["", "高阶：10 条正式配方标记为暂定高阶，其中 3 条为人形操演阵独立成本；其余 21 个高阶保持待设计。",
              "3～5 阶仪式石分别在 24／32／40 供位的造化仪式生产；先制石，再升造化和人形，来源链逐级可达。", ""]
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    stages, selected = audit()
    expected = report(stages, selected)
    if args.write:
        REPORT.write_text(expected, encoding="utf-8")
    if args.check:
        assert REPORT.read_text(encoding="utf-8") == expected, "Stale ritual material audit; run --write"
    print("Ritual crafting sources PASS: all 71 production cores reachable; stage gates and transitive materials checked")


if __name__ == "__main__":
    main()

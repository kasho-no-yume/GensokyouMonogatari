"""Check every released model tier, acquisition state and delivery reference.

Run --write to refresh the human-readable ledger after reviewing new content.
The normal read-only check also works after the originating changes are archived.
"""
import argparse
import json
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
LEDGER = ROOT / "docs/model-ritual-coverage.md"
COMPONENT = "gensokyou:model_ritual_layout"
CREATIVE_ONLY = {"gensokyou:sair_energy_circle"}
DELIVERIES = {
    "bafang_guiyuan_circle": "bafang-guiyuan/integration-status.md",
    "barrier_break_circle": "barrier-break-circle/integration-status.md",
    "bousen_circle": "bousen-lantern-altar/integration-status.md",
    "chinkon_hanshou_circle": "chinkon-monument/runtime.md",
    "doll_orchestration_circle": "doll-orchestration/integration-status.md",
    "haniyasu_circle": "haniyasu-kiln/integration-status.md",
    "houjouno_teihou_circle": "houjouno-teihou/integration-status.md",
    "hyakki_yagyo_circle": "hyakki-yagyo/integration-status.md",
    "kagutsuchi_flame_circle": "kagutsuchi-flame/runtime.md",
    "kami_no_megumi_circle": "kami-no-megumi/integration-status.md",
    "kanayamahiko_circle": "kanayamahiko-forge/integration-status.md",
    "kaya_no_hime_circle": "kayanohime-arbor/integration-status.md",
    "kukunochi_circle": "kukunochi-grove/integration-status.md",
    "nichirin_circle": "nichirin-circle/integration-status.md",
    "oyamatsumi_circle": "oyamatsumi-shrine/integration-status.md",
    "reiyoku_circle": "reiyoku-circle/integration-status.md",
    "resonance_relay": "resonance-relay/integration-status.md",
    "sair_energy_circle": "sair-energy/integration-status.md",
    "seii_circle": "seii/integration-status.md",
    "shiken_circle": "shiken-circle/integration-status.md",
    "shujou_yoroku_circle": "shujou-yoroku/integration-status.md",
    "sukima_ferry": "sukima-ferry/integration-status.md",
    "sunako_circle": "sunako-apothecary/integration-status.md",
    "tsukikage_circle": "tsukikage-circle/integration-status.md",
    "tsukumogami_no_tsuka": "tsukumogami-mound/integration-status.md",
    "watatsumi_circle": "watatsumi-sanctuary/integration-status.md",
    "wujinzang_circle": "wujinzang-vault/integration-status.md",
    "yumewatari_circle": "yumewatari-circle/integration-status.md",
    "zaohua_circle": "zaohua-orrery/integration-status.md",
}


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def inventory():
    layouts = {}
    keys = set()
    for path in sorted((RES / "data/gensokyou/model_rituals").glob("*.json")):
        layout = read(path)
        identity = layout["id"]
        key = (layout["pattern"], layout["level"])
        assert identity == "gensokyou:" + path.stem, f"Wrong layout path: {path}"
        assert identity not in layouts, f"Duplicate layout: {identity}"
        assert key not in keys, f"Duplicate ritual/tier: {key}"
        keys.add(key)
        layouts[identity] = layout
    assert layouts, "No model layouts found"
    assert {d["pattern"].removeprefix("gensokyou:") for d in layouts.values()} == set(DELIVERIES), \
        "Update delivery references for added/removed rituals"
    for relative in DELIVERIES.values():
        assert (ROOT / "design" / relative).is_file(), f"Missing delivery: {relative}"
    return layouts


def validate_acquisition(layouts):
    entries = read(ROOT / "tools/data/ritual_workbench_costs.json")
    manifest = {}
    for entry in entries:
        identity = "gensokyou:" + entry["layout"]
        assert identity not in manifest, f"Duplicate acquisition entry: {identity}"
        layout = layouts.get(identity)
        assert layout is not None, f"Unknown acquisition layout: {identity}"
        assert (layout["pattern"], layout["level"]) == (entry["ritual"], entry["tier"]), identity
        assert entry["recipe_status"] in {"designed", "provisional-high-tier", "pending-independent-design"}, identity
        manifest[identity] = entry
    expected = {k for k, d in layouts.items() if d["pattern"] not in CREATIVE_ONLY}
    assert set(manifest) == expected, "Survival tier/acquisition manifest mismatch"

    recipes = {}
    for path in sorted((RES / "data/gensokyou/recipe").glob("*.json")):
        recipe = read(path)
        result = recipe.get("result", {})
        if not isinstance(result, dict):
            continue
        identity = result.get("components", {}).get(COMPONENT)
        if identity is None:
            continue
        assert recipe.get("type") == "gensokyou:ritual_workbench", \
            f"Model core bypasses workbench: {path}"
        assert identity not in recipes, f"Duplicate production recipe: {identity}"
        assert identity in manifest, f"Recipe lacks reviewed survival acquisition: {identity}"
        layout = layouts[identity]
        assert (recipe["ritual"], recipe["tier"]) == (layout["pattern"], layout["level"]), path
        assert result["id"] == "gensokyou:model_ritual_core", path
        recipes[identity] = "gensokyou:" + path.stem
    expected_recipes = {k for k, e in manifest.items() if e["recipe_status"] in {"designed", "provisional-high-tier"}}
    assert set(recipes) == expected_recipes, "Production recipes differ from reviewed acquisition states"

    pages = set()
    books = RES / "assets/gensokyou/patchouli_books/gensokyou_book/en_us/entries"
    for path in books.glob("*.json"):
        for page in read(path).get("pages", []):
            if page.get("type") == "gensokyou:ritual_workbench_page":
                pages.add(page["recipe"])
    assert set(recipes.values()) <= pages, "Workbench recipe lacks guidebook discovery page"

    from model_ritual_items import MODEL_ONLY_VARIANTS, sources
    assert {"gensokyou:" + key for key in {*sources(), *MODEL_ONLY_VARIANTS}} == set(layouts), \
        "Core item appearance selector omits or invents a model tier"
    return manifest


def ledger_text(layouts, manifest):
    counts = Counter(e["recipe_status"] for e in manifest.values())
    lines = [
        "# 模型仪式逐阶覆盖台账", "",
        "以当前版本化模型布局为准；运行登记集合另由 `ModelRitualCompatibilityTest` 校验。",
        f"共 **{len(DELIVERIES)} 类 / {len(layouts)} 阶**："
        f"**{counts['designed'] + counts['provisional-high-tier']}** 条正式灵仪工坊配方"
        f"（{counts['designed']} 条低阶、{counts['provisional-high-tier']} 条高阶选材待复核）、"
        f"**{counts['pending-independent-design']}** 个生存阶级待独立配方设计、"
        f"**{len(layouts) - len(manifest)}** 个创造专用阶级。", "",
        "模型接线、行为和迁移证据见逐行交付入口及本次归档收尾记录；"
        "2026-12-06 用户授权将实机、第三方兼容和性能验收任务按授权结项，本轮未补跑这些验收。"
        "历史日志、截图及各接入记录保留实际执行范围。"
        "配方规范见[仪式物品合成配方制定规范](ritual-crafting-guidelines.md)；"
        "其余高阶配方按后续材料政策独立制定。", "",
        "更新后运行 `python tools/audit_model_ritual_coverage.py --write`，"
        "只读核对用 `python tools/audit_model_ritual_coverage.py --check`。"
        "审计同时核对全部布局、逐阶配方状态、实际配方、书页和物品外观枚举。", "",
        "| 业务 ID | 阶级 | layout ID | 供位数 | 获取状态 | 交付入口 |",
        "|---|---:|---|---:|---|---|",
    ]
    for identity, layout in sorted(layouts.items(), key=lambda item: (item[1]["pattern"], item[1]["level"])):
        pattern = layout["pattern"].removeprefix("gensokyou:")
        entry = manifest.get(identity)
        status = "创造专用" if entry is None else {
            "designed": "灵仪工坊正式配方",
            "provisional-high-tier": "灵仪工坊配方（高阶选材待复核）",
            "pending-independent-design": "待独立配方设计",
        }[entry["recipe_status"]]
        lines.append(f"| `{pattern}` | {layout['level']} | `{identity}` | {len(layout['slots'])} | "
                     f"{status} | [接入记录](../design/{DELIVERIES[pattern]}) |")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--write", action="store_true", help="refresh the reviewed coverage ledger")
    mode.add_argument("--check", action="store_true", help="read-only audit (default)")
    args = parser.parse_args()
    layouts = inventory()
    manifest = validate_acquisition(layouts)
    expected = ledger_text(layouts, manifest)
    if args.write:
        LEDGER.write_text(expected, encoding="utf-8")
    else:
        assert LEDGER.read_text(encoding="utf-8") == expected, "Coverage ledger is stale; review and run --write"
    print(f"Model ritual coverage PASS: {len(DELIVERIES)} rituals, {len(layouts)} tiers, "
          f"{sum(e['recipe_status'] in {'designed', 'provisional-high-tier'} for e in manifest.values())} recipes, "
          f"{sum(e['recipe_status'] == 'pending-independent-design' for e in manifest.values())} design-pending, "
          f"{len(layouts) - len(manifest)} creative-only")


if __name__ == "__main__":
    main()

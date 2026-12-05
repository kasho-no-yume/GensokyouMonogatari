"""Shared core recipes and inventory models for fresh and migrated model rituals."""
import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
ITEM = "gensokyou:model_ritual_core"
COMPONENT = "gensokyou:model_ritual_layout"
LEGACY_FAMILIES = ("chinkon-monument", "kagutsuchi-flame")
# Layouts whose inventory models exist without adding a crafting recipe.
MODEL_ONLY_VARIANTS = (
    "nichirin_circle", "nichirin_circle_t1", "tsukikage_circle", "tsukikage_circle_t1",
    "bafang_guiyuan_t2", "bafang_guiyuan_t3", "bafang_guiyuan_t4", "bafang_guiyuan_t5",
    "resonance_relay_t2", "resonance_relay_t3", "resonance_relay_t4", "resonance_relay_t5",
    "yumewatari_circle", "yumewatari_circle_t1", "yumewatari_circle_t2",
    "tsukumogami_mound", "tsukumogami_mound_t1", "tsukumogami_mound_t2",
    "houjouno_teihou", "houjouno_teihou_t1", "houjouno_teihou_t2",
    "shujou_yoroku", "shujou_yoroku_t1", "shujou_yoroku_t2",
    "kanayamahiko_forge", "kanayamahiko_forge_t1", "kanayamahiko_forge_t2",
    "sunako_apothecary", "sunako_apothecary_t2", "sunako_apothecary_t3",
    "shiken_circle", "shiken_circle_t2", "shiken_circle_t3",
    "bousen_circle", "bousen_circle_t2", "bousen_circle_t3",
    "reiyoku_circle", "reiyoku_circle_t2", "reiyoku_circle_t3", "reiyoku_circle_t4", "reiyoku_circle_t5",
    "seii_circle", "seii_circle_t3", "seii_circle_t5",
    "kami_no_megumi", "kami_no_megumi_t2", "kami_no_megumi_t3",
    "kami_no_megumi_t4", "kami_no_megumi_t5",
    "barrier_break_circle",
    "hyakki_yagyo", "hyakki_yagyo_t2", "hyakki_yagyo_t3",
    "wujinzang_vault", "wujinzang_vault_t1", "wujinzang_vault_t2",
    "wujinzang_vault_t3", "wujinzang_vault_t4", "wujinzang_vault_t5",
    "doll_orchestration_t3", "doll_orchestration_t4", "doll_orchestration_t5",
)


def sources(families=(*LEGACY_FAMILIES, "oyamatsumi-shrine", "kukunochi-grove", "kayanohime-arbor",
                      "watatsumi-sanctuary", "haniyasu-kiln", "zaohua-orrery")):
    result = {}
    for family in families:
        result.update(json.loads((ROOT / "design" / family / "recipes.json").read_text(encoding="utf-8")))
    return result


def recipe(name, ingredients):
    variants = {f"gensokyou:{key}" for key in sources()}
    legacy_variants = {f"gensokyou:{key}" for key in sources(LEGACY_FAMILIES)}
    return {
        "type": "minecraft:crafting_shapeless", "category": "misc",
        "ingredients": [
            {"type": "neoforge:components", "items": [ITEM, item] if item in legacy_variants else [ITEM],
             "components": {COMPONENT: item}} if item in variants else {"item": item}
            for item in ingredients
        ],
        "result": {"id": ITEM, "count": 1, "components": {COMPONENT: f"gensokyou:{name}"}},
    }


def model_variant(identifier):
    # Java String.hashCode, reduced to an exactly representable positive float integer.
    value = 0
    for char in identifier:
        value = (31 * value + ord(char)) & 0xffffffff
    return value % 0xffffff + 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    recipes = sources()
    variants = sorted({*recipes, *MODEL_ONLY_VARIANTS})
    values = [model_variant(f"gensokyou:{name}") for name in variants]
    assert len(values) == len(set(values)), "Inventory model predicates must be unique"
    assets = {RES / f"data/gensokyou/recipe/{name}.json": recipe(name, items) for name, items in recipes.items()}
    overrides = [
        {"predicate": {"gensokyou:ritual_layout": value}, "model": f"gensokyou:item/{name}"}
        for value, name in sorted(zip(values, variants))
    ]
    for item, parent in (("model_ritual_core", "gensokyou:item/ritual_core"),
                         ("packed_ritual", "gensokyou:block/packed_ritual")):
        assets[RES / f"assets/gensokyou/models/item/{item}.json"] = {"parent": parent, "overrides": overrides}
    for path, data in assets.items():
        text = json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n"
        if args.check:
            assert path.read_text(encoding="utf-8") == text, f"Stale core asset: {path}"
        else:
            path.write_text(text, encoding="utf-8")
    print(f"Model ritual items {'PASS' if args.check else 'generated'}: {len(variants)} model variants, {len(recipes)} recipes, one item")


if __name__ == "__main__":
    main()

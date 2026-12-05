"""Generate/check every pedestal's single complete selection box from its model."""
import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/gensokyou"
LAYOUTS = ROOT / "src/main/resources/data/gensokyou/model_rituals"
sys.path.insert(0, str(ROOT / "design"))
from _model_ritual_selection import export_selection, pedestal_geometry


# Authoring sources only; the runtime resolves layouts and slots through the registry.
SOURCES = {
    "chinkon_monument": ("chinkon-monument", "chinkon_tier_{tier}.bbmodel"),
    "kagutsuchi_hearth": ("kagutsuchi-flame", "kagutsuchi_tier_{tier}.bbmodel"),
    "oyamatsumi_shrine": ("oyamatsumi-shrine", "oyamatsumi_tier_{tier}.bbmodel"),
    "kukunochi_grove": ("kukunochi-grove", "kukunochi_tier_{tier}.bbmodel"),
    "kayanohime_arbor": ("kayanohime-arbor", "kayanohime_tier_{tier}.bbmodel"),
    "watatsumi_sanctuary": ("watatsumi-sanctuary", "watatsumi_tier_{tier}.bbmodel"),
    "haniyasu_kiln": ("haniyasu-kiln", "haniyasu_tier_{tier}.bbmodel"),
    "zaohua_orrery": ("zaohua-orrery", "zaohua_tier_{tier}.bbmodel"),
    "bafang_guiyuan": ("bafang-guiyuan", "bafang_guiyuan_tier_{tier}.bbmodel"),
    "nichirin_circle": ("nichirin-circle", "nichirin_circle_tier_{tier}.bbmodel"),
    "tsukikage_circle": ("tsukikage-circle", "tsukikage_circle_tier_{tier}.bbmodel"),
    "yumewatari_circle": ("yumewatari-circle", "yumewatari_circle_tier_{tier}.bbmodel"),
    "tsukumogami_mound": ("tsukumogami-mound", "tsukumogami_tier_{tier}.bbmodel"),
    "houjouno_teihou": ("houjouno-teihou", "houjouno_tier_{tier}.bbmodel"),
    "shujou_yoroku": ("shujou-yoroku", "shujou_yoroku_tier_{tier}.bbmodel"),
    "kanayamahiko_forge": ("kanayamahiko-forge", "kanayamahiko_t{tier}.bbmodel"),
    "sunako_apothecary": ("sunako-apothecary", "sunako_apothecary_t{tier}.bbmodel"),
    "shiken_circle": ("shiken-circle", "shiken_circle_t{tier}.bbmodel"),
    "bousen_circle": ("bousen-lantern-altar", "bousen_circle_tier_{tier}.bbmodel"),
    "seii_circle": ("seii", "seii_circle_t{tier}.bbmodel"),
    "kami_no_megumi": ("kami-no-megumi", "kami_no_megumi_t{tier}.bbmodel"),
    "barrier_break_circle": ("barrier-break-circle", "barrier_break_t{tier}.bbmodel"),
    "hyakki_yagyo": ("hyakki-yagyo", "hyakki_yagyo_t{tier}.bbmodel"),
    "wujinzang_vault": ("wujinzang-vault", "wujinzang_tier_{tier}.bbmodel"),
    "doll_orchestration": ("doll-orchestration", "doll_orchestration_t{tier}.bbmodel"),
}


def source_document(layout):
    family = ("chinkon_monument" if layout["pattern"] == "gensokyou:chinkon_hanshou_circle"
              else layout["blockFamily"].split(":")[1])
    folder, template = SOURCES[family]
    filename = template.format(tier=layout["level"])
    if family == "chinkon_monument" and layout["level"] == 1:
        filename = "chinkon_hanshou_monument.bbmodel"
    return json.loads((ROOT / "design" / folder / filename).read_text(encoding="utf-8"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Recompute from source and compare without writing")
    parser.add_argument("--only", nargs="+", help="Selected layout IDs without namespace")
    args = parser.parse_args()
    layouts = [json.loads(path.read_text(encoding="utf-8")) for path in sorted(LAYOUTS.glob("*.json"))]
    if args.only:
        known = {layout["id"].split(":")[1] for layout in layouts}
        assert not set(args.only) - known, f"Unknown layouts: {set(args.only) - known}"
        layouts = [layout for layout in layouts if layout["id"].split(":")[1] in args.only]

    def write_json(path, value):
        text = json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\n"
        if args.check:
            assert path.is_file() and path.read_text(encoding="utf-8") == text, f"Stale selection asset: {path}"
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8", newline="\n")

    count = 0
    for layout in layouts:
        if layout["slots"]:
            export_selection(source_document(layout), layout, ASSETS, write_json)
            count += 1
    print(f"Pedestal selection {'PASS' if args.check else 'generated'}: {count} layouts, "
          f"{sum(len(layout['slots']) for layout in layouts)} single unsplit boxes")


if __name__ == "__main__":
    main()

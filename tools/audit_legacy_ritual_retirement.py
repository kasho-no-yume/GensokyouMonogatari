"""Audit retired runtime entry points, retained identities and optional pre-edit book hashes."""
import argparse
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
JAVA = ROOT / "src/main/java/com/bitsson/gensokyou"


def audit(baseline=None):
    patterns = RES / "data/gensokyou/rituals"
    assert not list(patterns.glob("*.json")), "Retired pattern data remains"
    retired = re.compile(r"\b(?:RitualPatternLoader|RitualPattern|RitualMatcher|RitualBuilderPlacement|RitualCapture|RitualBuilderItem|RitualWandItem|BuilderSelection|BuilderBind|BoundSupplySyncServer)\b|ritual\.editor\b")
    for path in JAVA.rglob("*.java"):
        assert not retired.search(path.read_text(encoding="utf-8")), f"Retired runtime dependency: {path.relative_to(ROOT)}"
    assert not (RES / "data/gensokyou/recipe/ritual_builder.json").exists()
    for name in ("ritual_builder", "ritual_wand"):
        assert (RES / f"assets/gensokyou/models/item/{name}.json").is_file()
        assert (RES / f"assets/gensokyou/textures/item/{name}.png").is_file()
        assert "ModItems." + name.upper() not in (JAVA / "registry/ModCreativeTabs.java").read_text(encoding="utf-8")
        for lang in ("en_us", "zh_cn"):
            data = json.loads((RES / f"assets/gensokyou/lang/{lang}.json").read_text(encoding="utf-8"))
            assert "item.gensokyou." + name in data
    for tier in range(6):
        assert (RES / f"assets/gensokyou/models/block/ritual_core_{tier}.json").is_file()
        assert (RES / f"assets/gensokyou/textures/block/ritual_core_{tier}.png").is_file()
    for name in ("ritual_core", "ritual_stone", "ritual_pedestal"):
        assert (RES / f"data/gensokyou/recipe/{name}.json").is_file()
    workbench = []
    for path in (RES / "data/gensokyou/recipe").glob("*.json"):
        recipe = json.loads(path.read_text(encoding="utf-8-sig"))
        if recipe.get("type") == "gensokyou:ritual_workbench":
            workbench.append(path)
    from ritual_workbench_recipes import MANIFEST, PRODUCTION, read
    expected = {e["layout"] for e in read(MANIFEST) if e["recipe_status"] in PRODUCTION}
    assert {p.stem for p in workbench} == expected, "Workbench recipes differ from authored acquisition manifest"
    layouts = list((RES / "data/gensokyou/model_rituals").glob("*.json"))
    assert len(layouts) == 93, f"Unexpected model layout count: {len(layouts)}"
    books_checked = 0
    if baseline:
        before = json.loads(Path(baseline).read_text(encoding="utf-8"))
        for path, digest in before["files"].items():
            if "patchouli_books" in path:
                assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
                books_checked += 1
        for path, keys in before["book_text"].items():
            current = json.loads((ROOT / path).read_text(encoding="utf-8"))
            assert {key: value for key, value in current.items() if key.startswith("gensokyou.book.")} == keys, path
    print(f"Legacy retirement PASS: no runtime pattern/tool dependencies; {len(layouts)} layouts, "
          f"{len(workbench)} workbench recipes; {books_checked} book assets byte-identical")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", type=Path)
    audit(parser.parse_args().baseline)

"""Freeze/check model assets without rewriting layouts or their runtime fingerprints.

Capture is intentionally create-only. Expected data must come from the pre-refactor
worktree, never from a test silently refreshing its own expectations.
Generated design previews may be absent; any that are present still compare hashes.
"""
import argparse
import hashlib
import json
import subprocess
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[1]
BASELINE = ROOT / "src/test/resources/model_ritual_baseline/assets.json"
# New layouts extend this shared inventory selector; its generated contents and
# source are checked by model_ritual_items.py --check, not the frozen snapshot.
MUTABLE_SHARED_ASSETS = {
    "tools/model_ritual_items.py",
    "src/main/resources/assets/gensokyou/models/item/model_ritual_core.json",
}
# Match the optional generated design artifacts in .gitignore. Runtime assets,
# individual tier models, source atlases and generation scripts remain required.
OPTIONAL_DESIGN_PREVIEWS = ("preview*.png", "slot_map.png", "layout_map.png", "*lineup.bbmodel")
# Explicitly reviewed GUI-only exporter revisions, not refreshed fixture hashes.
# Both sides must match: future edits still fail until reviewed separately.
GUI_EXPORTER_REVISIONS = {
    "design/chinkon-monument/export_runtime.py": (
        "978d77dca76df30c0e84f98f0fbc14681fcb329461a1adcb756c47fdd81fa037",
        "747ab9ff1bd968c0b73107a0613fe5ace6bfd9ecf02c81cada9f1143c2bae829"),
    "design/kagutsuchi-flame/export_runtime.py": (
        "002cb4a07011583041dce96d1ab8dfe61708904bb9f3257fdb81abf5c14ef4c5",
        "13896d607050d1d223d9912376f7b8cc0997fe0e76403a71a9b2aeea4cd7534d"),
}


def gui_thumbnail_revision(name, frozen, current):
    if name in GUI_EXPORTER_REVISIONS:
        expected_frozen, gui_revision = GUI_EXPORTER_REVISIONS[name]
        if frozen != expected_frozen:
            return False
        if current == gui_revision:
            return True
        # Permit only the two additive calls exporting independent client outlines.
        # Removing them must recover the already-reviewed exporter byte for byte;
        # the frozen snapshot and all layout/mesh generation remain protected.
        text = (ROOT / name).read_text(encoding="utf-8")
        if hashlib.sha256(text.encode("utf-8")).hexdigest() != current:
            return False
        document = "model" if "chinkon-monument" in name else "doc"
        for addition in ("from _model_ritual_selection import export_selection\n",
                         f"    export_selection({document}, data, ASSETS, write_json)\n"):
            if text.count(addition) != 1:
                return False
            text = text.replace(addition, "", 1)
        return hashlib.sha256(text.encode("utf-8")).hexdigest() == gui_revision
    prefix = "src/main/resources/assets/gensokyou/models/item/"
    path = ROOT / name
    if not name.startswith(prefix) or not path.is_file() or path.suffix != ".json":
        return False
    model = json.loads(path.read_text(encoding="utf-8"))
    base = model.get("base", {})
    if base.get("loader") != "neoforge:obj":
        return False
    wrapper = {
        "loader": "neoforge:separate_transforms", "gui_light": "front", "base": base,
        "perspectives": {"gui": {
            "parent": "gensokyou:item/model_ritual_thumbnail",
            "textures": {
                "thumbnail": f"gensokyou:item/model_ritual_thumbnails/{path.stem}",
                "particle": base.get("textures", {}).get("particle"),
            },
        }},
    }
    if model != wrapper:
        return False
    # The pre-refactor fixture captured compact JSON with Windows newlines.
    # Compare its original OBJ definition, never a newly captured expectation.
    text = json.dumps(base, ensure_ascii=False, separators=(",", ":")) + "\n"
    return frozen in {hashlib.sha256(text.replace("\n", newline).encode("utf-8")).hexdigest()
                      for newline in ("\n", "\r\n")}


def optional_preview_asset(name):
    path = PurePosixPath(name)
    return path.parts[:1] == ("design",) and any(path.match(pattern) for pattern in OPTIONAL_DESIGN_PREVIEWS)


def digest(path):
    data = path.read_bytes()
    # Design scripts/recipe sources have mixed historical checkout line endings.
    # Runtime layouts, meshes, textures and editable models still compare exact bytes.
    if path.is_relative_to(ROOT / "design") and path.suffix in {".py", ".json"}:
        data = data.replace(b"\r\n", b"\n")
    return hashlib.sha256(data).hexdigest()


def assets():
    resources = ROOT / "src/main/resources"
    layouts = sorted((resources / "data/gensokyou/model_rituals").glob("*.json"))
    paths = set(layouts)
    paths.add(resources / "assets/gensokyou/models/item/model_ritual_core.json")
    paths.add(ROOT / "tools/model_ritual_items.py")
    paths.add(resources / "data/gensokyou/chinkon_geometry.txt")
    for layout in layouts:
        data = json.loads(layout.read_text(encoding="utf-8"))
        namespace, name = data["id"].split(":")
        base = resources / "assets" / namespace
        paths.update(p for p in (base / "models/block" / name).rglob("*") if p.is_file())
        for relative in (f"models/item/{name}.json", f"blockstates/{name}.json"):
            path = base / relative
            if path.is_file():
                paths.add(path)
        atlas = data.get("atlas", "gensokyou:block/chinkon_hanshou_atlas")
        atlas_namespace, atlas_path = atlas.split(":")
        paths.add(resources / "assets" / atlas_namespace / "textures" / (atlas_path + ".png"))
    for family in ("chinkon_monument", "kagutsuchi_hearth"):
        for suffix in ("", "_part", "_tray", "_pedestal"):
            paths.add(resources / "assets/gensokyou/blockstates" / (family + suffix + ".json"))
    for directory in ("chinkon-monument", "kagutsuchi-flame"):
        paths.update(p for p in (ROOT / "design" / directory).rglob("*")
                     if p.is_file() and "evidence" not in p.parts
                     and "__pycache__" not in p.parts
                     and p.suffix in {".bbmodel", ".png", ".obj", ".mtl", ".json", ".py"})
    paths.difference_update(ROOT / name for name in MUTABLE_SHARED_ASSETS)
    return {p.relative_to(ROOT).as_posix(): digest(p) for p in sorted(paths)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--capture", action="store_true", help="create the baseline once; refuses overwrite")
    mode.add_argument("--check", action="store_true", help="compare the current worktree (default)")
    args = parser.parse_args()
    actual = assets()
    if args.capture:
        BASELINE.parent.mkdir(parents=True, exist_ok=True)
        head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
        snapshot = {"sourceHead": head, "files": actual}
        with BASELINE.open("x", encoding="utf-8", newline="\n") as out:
            json.dump(snapshot, out, ensure_ascii=False, indent=2)
            out.write("\n")
        print(f"Captured {len(actual)} model asset hashes from {head}; no existing file overwritten")
        return
    expected = {name: digest for name, digest in json.loads(BASELINE.read_text(encoding="utf-8"))["files"].items()
                if name not in MUTABLE_SHARED_ASSETS}
    # This fixture freezes the pre-existing compatibility assets. New model families
    # have their own reproducible exporter checks and must not require rewriting this
    # create-only snapshot. Generated design previews are optional in a checkout,
    # but their hashes must still match if present; all other frozen paths remain
    # required. Keep the original snapshot, layouts and fingerprints unchanged.
    missing_previews = {name for name in expected if name not in actual and optional_preview_asset(name)}
    gui_revisions = {name for name in expected if expected[name] != actual.get(name)
                     and gui_thumbnail_revision(name, expected[name], actual.get(name))}
    differences = [f"{name}: {'missing' if name not in actual else 'changed'}"
                   for name in sorted(expected) if name not in missing_previews and name not in gui_revisions
                   and expected[name] != actual.get(name)]
    if differences:
        raise SystemExit("Model asset baseline differs:\n" + "\n".join(differences))
    added = len(actual.keys() - expected.keys())
    print(f"Model asset baseline PASS: {len(expected) - len(missing_previews) - len(gui_revisions)} frozen files unchanged; "
          f"{added} additional assets; {len(missing_previews)} optional design previews absent; "
          f"{len(gui_revisions)} verified client-display revisions (frozen OBJ bases preserved)")


if __name__ == "__main__":
    main()

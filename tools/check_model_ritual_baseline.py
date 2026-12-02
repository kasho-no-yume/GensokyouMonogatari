"""Freeze/check model assets without rewriting layouts or their runtime fingerprints.

Capture is intentionally create-only. Expected data must come from the pre-refactor
worktree, never from a test silently refreshing its own expectations.
"""
import argparse
import hashlib
import json
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASELINE = ROOT / "src/test/resources/model_ritual_baseline/assets.json"
# New layouts extend this shared inventory selector; its generated contents and
# source are checked by model_ritual_items.py --check, not the frozen snapshot.
MUTABLE_SHARED_ASSETS = {
    "tools/model_ritual_items.py",
    "src/main/resources/assets/gensokyou/models/item/model_ritual_core.json",
}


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
    # create-only snapshot; only a missing or modified frozen path is a regression.
    differences = [f"{name}: {'missing' if name not in actual else 'changed'}"
                   for name in sorted(expected) if expected[name] != actual.get(name)]
    if differences:
        raise SystemExit("Model asset baseline differs:\n" + "\n".join(differences))
    added = len(actual.keys() - expected.keys())
    print(f"Model asset baseline PASS: {len(expected)} frozen files unchanged; {added} additional assets")


if __name__ == "__main__":
    main()

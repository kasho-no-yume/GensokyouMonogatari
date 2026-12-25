"""Register temporary build outputs and remove opted-in artifacts after 72 idle hours."""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import stat
import time
from collections import Counter
from pathlib import Path


BUILD = Path(__file__).resolve().parents[1] / "build"
FLAGS = ".cleanup-flags.json"
IDLE_SECONDS = 72 * 60 * 60
GRADLE = {"classes", "generated", "libs", "moddev", "reports", "resources", "test-results", "tmp"}
SHARED = {"agent-logs", "agent-temp"}


def checked_stat(path: Path):
    info = path.lstat()
    if (getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT
            or not (stat.S_ISDIR(info.st_mode) or stat.S_ISREG(info.st_mode))):
        raise ValueError(f"Not a regular file or directory: {path}")
    return info


def target(key: str) -> Path:
    path = Path(key)
    if (not path.parts or path.anchor or ".." in path.parts or path.as_posix() != key or "\\" in key or ":" in key
            or any(part.endswith((".", " ")) for part in path.parts)
            or key.startswith(".") or path.parts[0].lower() in GRADLE or key.lower() in SHARED
            or (path.parts[0].lower() == "agent-logs" and key.lower().endswith(".log.exit"))):
        raise ValueError(f"Invalid build artifact: {key!r}")
    return BUILD / path


def validate(flags: dict[str, bool]):
    if not isinstance(flags, dict) or any(type(value) is not bool for value in flags.values()):
        raise ValueError(f"{FLAGS} must map build-relative paths to JSON booleans")
    paths = {target(key) for key in flags}
    if len(paths) != len(flags) or any(parent in paths for path in paths for parent in path.parents):
        raise ValueError("Each artifact needs a separate, non-overlapping path")


def legacy_artifacts():
    """One-time inventory. Split shared game directories into independent runs."""
    for item in BUILD.iterdir():
        if item.name.startswith(".") or item.name.lower() in GRADLE:
            continue
        if not stat.S_ISDIR(checked_stat(item).st_mode):
            yield item
        elif item.name in SHARED:
            yield from (p for p in item.iterdir() if not p.name.endswith(".log.exit"))
        else:
            units = []
            for root, dirs, files in os.walk(item):
                folder = Path(root)
                if "level.dat" in files or folder.name in {"screenshots", "village_life_profile"}:
                    units.append(folder)
                    dirs.clear()
                else:
                    for name in dirs:
                        checked_stat(folder / name)
            if units:
                yield from units
                yield from item.glob("*.csv")
            else:
                yield item


def measure(path: Path) -> tuple[float, int]:
    info = checked_stat(path)
    newest = info.st_mtime
    if stat.S_ISREG(info.st_mode):
        return newest, info.st_size
    size = 0
    for child in path.iterdir():
        modified, length = measure(child)
        newest = max(newest, modified)
        size += length
    return newest, size


def artifact_files(path: Path) -> list[Path]:
    # Check each ancestor before entering it, including Windows junctions.
    for parent in reversed(path.relative_to(BUILD).parents):
        checked_stat(BUILD / parent)
    if path.parent == BUILD / "agent-logs" and path.suffix == ".log":
        # Both Gradle wrappers publish the exit code only after the process exits.
        done = path.with_suffix(".log.exit")
        try:
            checked_stat(done)
        except FileNotFoundError:
            return []
        if not re.fullmatch(r"-?[0-9]+", done.read_text(encoding="utf-8").strip()):
            return []
        return [path, done]
    return [path]


def clean(flags: dict[str, bool], apply: bool, verbose: bool):
    cutoff = time.time() - IDLE_SECONDS
    counts, sizes = Counter(), Counter()
    for key, allowed in list(flags.items()):
        if not allowed:
            continue
        path = target(key)
        try:
            files = artifact_files(path)
            if not files:
                continue
            stats = [measure(p) for p in files]
        except FileNotFoundError:
            if apply and not path.exists():
                del flags[key]
            continue
        except ValueError as exc:
            print(f"Skipped {key}: {exc}")
            continue
        if any(modified > cutoff for modified, _ in stats):
            continue
        if verbose:
            print(key)
        if apply:
            for p in files:
                if p.is_dir():
                    shutil.rmtree(p)
                else:
                    p.unlink()
            del flags[key]
        group = key.split("/", 1)[0]
        counts[group] += 1
        sizes[group] += sum(size for _, size in stats)
    for group, size in sizes.most_common():
        print(f"{size / 2**20:9.2f} MiB  {counts[group]:5}  {group}")
    action = "Removed" if apply else "Dry run (use --apply to remove)"
    print(f"{action}: {sum(counts.values())} artifacts, {sum(sizes.values()) / 2**20:.2f} MiB")


def read_flags() -> dict[str, bool]:
    path = BUILD / FLAGS
    try:
        checked_stat(path)
    except FileNotFoundError:
        return {}
    flags = json.loads(path.read_text(encoding="utf-8"))
    validate(flags)
    return flags


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__ + " Defaults to a read-only preview.")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--init", action="store_true", help="once only: register existing artifacts as true for review")
    mode.add_argument("--mark", choices=("true", "false"), help="register build paths; existing false is sticky")
    mode.add_argument("--apply", action="store_true", help="remove eligible artifacts")
    parser.add_argument("--verbose", action="store_true", help="show each eligible path")
    parser.add_argument("paths", nargs="*", type=Path, help="build/... paths for --mark")
    args = parser.parse_args(argv)
    if bool(args.mark) != bool(args.paths):
        parser.error("--mark requires one or more build/... paths")
    if args.init or args.mark:
        BUILD.mkdir(exist_ok=True)
    elif not BUILD.exists():
        print("No build directory")
        return
    checked_stat(BUILD)
    manifest = BUILD / FLAGS
    if not (args.init or args.mark):
        if not manifest.exists():
            print("No registered artifacts")
            return
        if not args.apply:
            clean(read_flags(), False, args.verbose)
            return

    # One writer at a time; readers always see a complete JSON file.
    pending = BUILD / (FLAGS + ".tmp")
    out = pending.open("x", encoding="utf-8")
    try:
        with out:
            flags = read_flags()
            if args.init:
                if manifest.exists():
                    raise ValueError(f"Already initialized: {manifest}")
                flags = {p.relative_to(BUILD).as_posix(): True for p in legacy_artifacts()}
            elif args.mark:
                for path in args.paths:
                    key = path.absolute().relative_to(BUILD).as_posix()
                    if args.mark == "false":
                        flags[key] = False
                    else:
                        flags.setdefault(key, True)
            else:
                clean(flags, True, args.verbose)
            validate(flags)
            json.dump(flags, out, ensure_ascii=False, sort_keys=True, indent=2)
            out.write("\n")
        pending.replace(manifest)
    except BaseException:
        pending.unlink(missing_ok=True)
        raise
    print(f"{manifest}: {len(flags)} registered, {sum(not v for v in flags.values())} protected")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError) as error:
        raise SystemExit(str(error)) from error

"""Compare audited playtest samples, retaining pairing differences and censored/missing metrics."""
import argparse
from collections import Counter
import gzip
import hashlib
import io
import json
from pathlib import Path
import re

import danmaku_playtest_matrix_report as reports

ROOT, BASE = reports.ROOT, reports.BASE
MODES = ("FIXED_INPUT_REGRESSION", "ADAPTIVE_VERSION", "READING_BENEFIT", "FORK_CORRECTION")
BLIND = {"stationary", "straight", "straight_sprint", "orbit", "vertical", "radial", "boss_back", "local_2m"}
ACTIVE = {"visible_reactive"}


def digest(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=False, allow_nan=False).encode()).hexdigest()


def under_base(value):
    path = Path(value).resolve()
    if not path.is_relative_to(BASE.resolve()):
        raise ValueError("EVIDENCE_PATH_OUTSIDE_PLAYTEST")
    return path


def difference(left, right, field=""):
    if type(left) is type(right) and left == right:
        return None
    if isinstance(left, dict) and isinstance(right, dict):
        for key in sorted(left.keys() | right.keys()):
            if key not in left or key not in right:
                return field + "." + key
            found = difference(left[key], right[key], field + "." + key)
            if found:
                return found
    elif isinstance(left, list) and isinstance(right, list) and len(left) == len(right):
        for i, (a, b) in enumerate(zip(left, right)):
            found = difference(a, b, f"{field}[{i}]")
            if found:
                return found
    return field or "$"


def load_sample(reference):
    """Recheck native files and recompute measurements rather than trusting edited report metrics."""
    path = under_base(reference["report"])
    source = reports.read_json(path)
    if source.get("version") != 2:
        raise ValueError("UNSUPPORTED_REPORT_VERSION")
    rows = [row for row in source["rows"] if row["id"] == reference["case"]]
    if len(rows) != 1:
        raise ValueError("MISSING_OR_DUPLICATE_REPORT_CASE")
    row = rows[0]
    if row["completion"] == "MISSING":
        raise FileNotFoundError("MISSING_SAMPLE:" + row["id"])
    run = row.get("runId", "")
    if not re.fullmatch(r"[a-f0-9-]{36}", run):
        raise ValueError("INVALID_RUN_ID")
    folder = BASE / "runs" / run
    manifest, artifacts, boundaries, audit = reports.load_evidence(folder)
    evidence, scenario = manifest["evidence"], manifest["scenario"]
    if "scenario.json" not in artifacts or json.loads(reports.checked(folder, artifacts["scenario.json"])) != scenario:
        raise ValueError("SCENARIO_CORE_MANIFEST_MISMATCH")
    if row.get("conditions", {}).get("programHash") != manifest["programHash"]:
        raise ValueError("REPORT_PROGRAM_MISMATCH")
    for key, value in (("codeHash", evidence["codeHash"]), ("motion", scenario["motion"]),
                       ("evaluation", scenario["evaluation"]), ("initial", scenario["initial"]),
                       ("priorKnowledge", manifest["priorKnowledge"])):
        if row["conditions"].get(key) != value:
            raise ValueError("REPORT_CONDITIONS_MISMATCH:" + key)
    rules = reports.read_json(ROOT / "tools/data/danmaku_playtest_evaluation.json")
    if source.get("evaluationHash") and source["evaluationHash"] != digest(rules):
        raise ValueError("EVALUATION_RULES_MISMATCH")
    context = evidence.get("comparisonContext")
    if context and context.get("evaluationRulesHash") != hashlib.sha256((ROOT / "tools/data/danmaku_playtest_evaluation.json").read_bytes()).hexdigest():
        raise ValueError("EVALUATION_RULES_MISMATCH")
    rejects = Counter(f["reason"] for b in boundaries for f in b["events"] if f["kind"] == "REJECT")
    completion, reasons = reports.validity(manifest["observation"]["status"], manifest["completeReplay"] and evidence["sealed"],
                                           evidence["endTick"], row["deadlineTick"], rejects, rules)
    if row["completion"] not in ("COMPLETED", "INVALID", "INCOMPLETE"):
        raise ValueError("UNKNOWN_COMPLETION")
    if row["completion"] == "INVALID" or row["completion"] == "INCOMPLETE" and completion == "COMPLETED":
        completion = row["completion"]
    reasons += row["reasons"]
    verification = row.get("verification") or {}
    if any(verification.get(key) != value for key, value in {
            "status": "VERIFIED", "scope": "FIXED_EFFECTIVE_INPUTS", "verifiedTicks": len(boundaries),
            "totalTicks": len(boundaries), "done": True}.items()):
        if completion == "COMPLETED":
            completion = "INCOMPLETE"
        reasons.append("missing-independent-resimulation")
    decisions = [entry for entry in audit if entry.get("kind") == "STRATEGY_ADVICE"]
    strategy = row["conditions"]["strategy"]
    if decisions and any(entry["strategy"] != strategy or entry.get("role") != scenario["role"] for entry in decisions):
        raise ValueError("STRATEGY_JOURNAL_MISMATCH")
    cycle = row["conditions"].get("declaredCycleTicks") or 0
    longest, cross_cycle, near = reports.projection_metrics(folder, manifest, artifacts, boundaries, cycle, rules)
    measured = reports.measure_run(folder, {**row, "strategy": strategy}, manifest, artifacts, boundaries, audit, rules, completion, reasons,
                                    verification, longest, cross_cycle, near)
    viewports = sorted({(e["frame"]["width"], e["frame"]["height"], e["frame"]["fov"], e["frame"].get("kind", "CAPTURED_PNG"))
                        for e in audit if e.get("kind") in ("CAPTURED_FRAME", "HUMAN_RENDERED_FRAME")})
    conditions = {"scenario": scenario, "protocolVersion": manifest["version"], "runtimeVersion": manifest["runtimeVersion"],
                  "schemaHash": manifest["schemaHash"], "programHash": manifest["programHash"], "codeHash": evidence["codeHash"],
                  "comparisonContext": context, "strategy": strategy, "priorKnowledge": manifest["priorKnowledge"],
                  "viewport": [list(v) for v in viewports], "renderingNotCovered": manifest["renderingNotCovered"],
                  "startTick": evidence["startTick"], "deadlineTick": row["deadlineTick"], "parent": evidence.get("parent")}
    states = reports.json_lines(reports.checked(folder, artifacts["states.jsonl"]))
    core_frames = []
    for chunk in evidence["chunks"]:
        with gzip.GzipFile(fileobj=io.BytesIO(reports.checked(folder, artifacts[chunk["file"]]))) as archive:
            data = archive.read(reports.LIMIT + 1)
        if len(data) > reports.LIMIT:
            raise ValueError("EVIDENCE_BUDGET")
        for frame in json.loads(data)["frames"]:
            core_frames.append({"tick": frame["tick"], "projectionHash": digest(frame["projection"]),
                                "state": states[frame["tick"] - evidence["startTick"]]})
    return {"reference": reference, "reportHash": hashlib.sha256(path.read_bytes()).hexdigest(), "conditions": conditions,
            "row": measured, "boundaries": boundaries, "audit": audit, "manifest": manifest, "coreFrames": core_frames}


def pairing(left, right, mode):
    a, b = left["conditions"], right["conditions"]
    changes, expected = [], []
    def check(field, x, y, permitted=False):
        if x != y:
            (expected if permitted else changes).append({"field": field, "left": x, "right": y})
    for key in ("scenario", "protocolVersion", "runtimeVersion", "schemaHash", "viewport", "renderingNotCovered", "startTick", "deadlineTick"):
        check(key, a[key], b[key])
    check("priorKnowledge", a["priorKnowledge"], b["priorKnowledge"])
    check("programHash", a["programHash"], b["programHash"], mode in ("FIXED_INPUT_REGRESSION", "ADAPTIVE_VERSION"))
    check("strategy", a["strategy"], b["strategy"], mode in ("READING_BENEFIT", "FORK_CORRECTION"))
    ca, cb = a["comparisonContext"], b["comparisonContext"]
    if ca and cb:
        for key in ("version", "runtimeHash", "runtimeScope", "seedSemantics", "evaluationRulesHash"):
            check("comparisonContext." + key, ca.get(key), cb.get(key))
        if ca.get("version") != 1 or ca.get("seedSemantics") != "PROGRAM_DEFINITION_EMBEDDED_V1" or ca.get("runtimeScope") != "NATIVE_SOURCES_EXCLUDING_CONTENT_V1":
            changes.append({"field": "comparisonContext.support", "left": ca, "right": cb})
        check("contentInclusiveCodeHash", a["codeHash"], b["codeHash"], True)
    else:
        # Old journals establish equal native sources only when their conservative whole-source hash agrees.
        check("legacyWholeSourceHash", a["codeHash"], b["codeHash"])
        if a["programHash"] != b["programHash"]:
            changes.append({"field": "legacySeedSemantics", "left": "UNRECORDED", "right": "UNRECORDED"})
    if a["startTick"] > 0 or b["startTick"] > 0:
        check("parent", a["parent"], b["parent"])
        if a["parent"] is None or b["parent"] is None:
            changes.append({"field": "initialCheckpointHistory", "left": a["parent"], "right": b["parent"]})
    if mode == "FIXED_INPUT_REGRESSION":
        def inputs(sample):
            return [{"tick": r["tick"], "input": r["input"], "companions": [p["input"] for p in r.get("companions", [])]}
                    for r in sample["boundaries"]]
        x, y = inputs(left), inputs(right)
        if x != y:
            changes.append({"field": "effectiveInputs", "left": digest(x), "right": digest(y), "firstDifference": difference(x, y, "inputs")})
    if mode == "READING_BENEFIT":
        if a["strategy"]["kind"] not in BLIND or b["strategy"]["kind"] not in ACTIVE:
            changes.append({"field": "readingBenefitStrategyRoles", "left": a["strategy"], "right": b["strategy"]})
        # Retain the common action budget/route parameters while varying the controller kind.
        check("strategyParameters", {k:v for k,v in a["strategy"].items() if k != "kind"},
              {k:v for k,v in b["strategy"].items() if k != "kind"})
    if mode == "FORK_CORRECTION" and (not a["parent"] or a["priorKnowledge"] != "REVIEW_CORRECTION" or b["priorKnowledge"] != "REVIEW_CORRECTION"):
        changes.append({"field": "reviewBranchProvenance", "left": a["parent"], "right": b["parent"]})
    return changes, expected


def metrics(sample):
    row = sample["row"]
    margin = row["sections"]["route-safety"]["narrowPhaseMargin"]
    valid_margin = margin["status"] == "MEASURED" and margin["minimum"] is not None
    return {**{key: row[key] for key in ("contactTicks", "contactEpisodes", "firstContactTick", "outOfArenaTicks")},
            "inArenaTicks": row["sections"]["participation"]["inArenaTicks"],
            "minimumMargin": margin["minimum"]["margin"] if valid_margin else None,
            "minimumMarginStatus": margin["status"], "firstContactCensored": row["firstContactTick"] is None,
            "firstLocalExitTick": row["firstLocalExitTick"]}


def compare_pair(left, right, mode, pair_id):
    changes, expected = pairing(left, right, mode)
    rows = [left["row"], right["row"]]
    if any(r["completion"] == "INVALID" for r in rows):
        status = "INVALID"
    elif any(r["completion"] != "COMPLETED" for r in rows):
        status = "INCOMPLETE"
    elif changes:
        status = "UNPAIRED"
    elif any(r["safety"]["status"] == "REVIEW" for r in rows):
        status = "REVIEW"
    else:
        status = "PAIRED"
    a, b = metrics(left), metrics(right)
    deltas = {key: {"left": a[key], "right": b[key], "delta": b[key]-a[key] if a[key] is not None and b[key] is not None else None}
              for key in ("contactTicks", "contactEpisodes", "firstContactTick", "outOfArenaTicks", "inArenaTicks", "minimumMargin", "firstLocalExitTick")}
    first = None
    for x, y in zip(left["boundaries"], right["boundaries"]):
        field = difference(x, y, "boundary")
        if field:
            first = {"leftTick": x["tick"], "rightTick": y["tick"], "field": field}
            break
    for x, y in zip(left["coreFrames"], right["coreFrames"]):
        field = difference(x, y, "native")
        if field and (first is None or x["tick"] < first["leftTick"]):
            first = {"leftTick": x["tick"], "rightTick": y["tick"], "field": field}
            break
    if first is None and len(left["boundaries"]) != len(right["boundaries"]):
        first = {"field": "boundaries.length"}
    same_run = left["row"]["runId"] == right["row"]["runId"]
    return {"id": pair_id, "status": status, "differences": changes, "expectedVariables": expected,
            "independentRuns": not same_run, "attribution": "DESCRIPTIVE_ONLY" if status != "PAIRED" or same_run else {
                "FIXED_INPUT_REGRESSION": "FIXED_INPUT_CONTENT_REGRESSION", "ADAPTIVE_VERSION": "ADAPTIVE_CONTENT_COMPARISON",
                "READING_BENEFIT": "MATCHED_CONTROLLER_COMPARISON", "FORK_CORRECTION": "CONTROLLED_REVIEW_BRANCH"}[mode],
            "deltas": deltas, "deltaConvention": "RIGHT_MINUS_LEFT", "leftMetrics": a, "rightMetrics": b,
            "firstBoundaryDifference": first,
            "fixedInputResult": ("DIFFERENT" if first else "IDENTICAL") if mode == "FIXED_INPUT_REGRESSION" and not changes else None,
            "affectedMetrics": sorted(set(rows[0]["affectedMetrics"] + rows[1]["affectedMetrics"])),
            "left": {"reference": left["reference"], "reportHash": left["reportHash"], "conditions": left["conditions"], "evidence": rows[0]["evidence"], "reasons": rows[0]["reasons"]},
            "right": {"reference": right["reference"], "reportHash": right["reportHash"], "conditions": right["conditions"], "evidence": rows[1]["evidence"], "reasons": rows[1]["reasons"]}}


def compare_plan(plan):
    if plan.get("version") != 1 or plan.get("mode") not in MODES or not isinstance(plan.get("pairs"), list) or not 1 <= len(plan["pairs"]) <= 256:
        raise ValueError("INVALID_COMPARISON_PLAN")
    ids = [p["id"] for p in plan["pairs"]]
    if len(set(ids)) != len(ids):
        raise ValueError("DUPLICATE_COMPARISON_ID")
    cache, rows, seen = {}, [], set()
    def sample(ref):
        key = (ref["report"], ref["case"])
        if key not in cache:
            cache[key] = load_sample(ref)
        return cache[key]
    for pair in plan["pairs"]:
        try:
            left, right = sample(pair["left"]), sample(pair["right"])
            key = (left["row"]["runId"], right["row"]["runId"])
            if key in seen:
                raise ValueError("DUPLICATE_RUN_PAIR")
            seen.add(key)
            rows.append(compare_pair(left, right, plan["mode"], pair["id"]))
        except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
            missing = isinstance(error, FileNotFoundError) or "MISSING" in str(error)
            rows.append({"id": pair["id"], "status": "MISSING" if missing else "INVALID", "reasons": [str(error)],
                         "attribution": "DESCRIPTIVE_ONLY", "left": pair["left"], "right": pair["right"]})
    counts = Counter(row["status"] for row in rows)
    run_uses = Counter(side["evidence"]["manifest"].split("/")[1] for row in rows for side in (row["left"], row["right"]) if "evidence" in side)
    usable = [r for r in rows if r["status"] == "PAIRED" and r["independentRuns"]]
    summary = {}
    for key in ("contactTicks", "contactEpisodes", "firstContactTick", "outOfArenaTicks", "minimumMargin"):
        values = [r["deltas"][key]["delta"] for r in usable if r["deltas"][key]["delta"] is not None]
        summary[key] = {"pairedSamples": len(usable), "measuredSamples": len(values), "missingOrCensoredSamples": len(usable)-len(values),
                        "meanDelta": sum(values)/len(values) if values else None}
    return {"version": 1, "mode": plan["mode"], "planHash": digest(plan), "denominator": {"planned": len(rows),
            **{s.lower(): counts[s] for s in ("PAIRED", "UNPAIRED", "REVIEW", "INVALID", "INCOMPLETE", "MISSING")}},
            "sampleCount": len(usable), "pairedDeltas": summary, "rows": rows, "difficultyVerdict": "NOT_EVALUATED",
            "uniqueRuns": len(run_uses), "reusedRuns": {key: n for key, n in run_uses.items() if n > 1},
            "seedScope": "Definitions retain their embedded realization; repeated runs are not independent random seeds."}


def markdown(report):
    lines = ["# 试玩配对比较", "", f"类型 `{report['mode']}` · 配对样本 {report['sampleCount']}", "",
             " · ".join(f"{key} {value}" for key, value in report["denominator"].items()), "",
             "差值采用右侧减左侧；首触与离区的空值表示窗口内尚未观察到，净距空值按原采样状态保留。", ""]
    for row in report["rows"]:
        lines += [f"## {row['id']} · {row['status']}", "", f"归因范围：`{row['attribution']}`", ""]
        for label in ("left", "right"):
            side = row[label]
            if "evidence" in side:
                lines.append(f"- {label}: [{side['reference']['case']}]({side['evidence']['replay']}) · report `{side['reportHash']}`")
        for change in row.get("differences", []):
            lines.append(f"- 条件差异 `{change['field']}`：`{json.dumps(change['left'], ensure_ascii=False)}` → `{json.dumps(change['right'], ensure_ascii=False)}`")
        for key, value in row.get("deltas", {}).items():
            lines.append(f"- {key}: {value['left'] if value['left'] is not None else '未观测/未采集'} → {value['right'] if value['right'] is not None else '未观测/未采集'}；Δ {value['delta'] if value['delta'] is not None else '—'}")
        lines.extend("- " + reason for reason in row.get("reasons", []))
        lines.append("")
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--plan", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    try:
        plan_path, out = under_base(args.plan), under_base(args.out)
        if out == BASE.resolve() or out.is_relative_to((BASE / "runs").resolve()):
            raise ValueError("OUTPUT_MUST_BE_SEPARATE_FROM_RUNS")
        if any((out / name).exists() for name in ("comparison.json", "comparison.md")):
            raise ValueError("EXISTING_REPORT_PRESERVED")
        report = compare_plan(reports.read_json(plan_path))
    except (OSError, ValueError, KeyError, TypeError) as error:
        parser.error(str(error))
    report["generator"] = {"files": {str(p.relative_to(ROOT)).replace("\\", "/"): hashlib.sha256(p.read_bytes()).hexdigest()
                                    for p in (Path(__file__), ROOT / "tools/danmaku_playtest_matrix_report.py", ROOT / "tools/danmaku_playtest_sections.py")}}
    out.mkdir(parents=True, exist_ok=True)
    with (out / "comparison.json").open("x", encoding="utf-8") as f:
        f.write(json.dumps(report, indent=2, ensure_ascii=False, allow_nan=False) + "\n")
    with (out / "comparison.md").open("x", encoding="utf-8") as f:
        f.write(markdown(report))
    print(json.dumps({"out": str(out), "denominator": report["denominator"], "sampleCount": report["sampleCount"]}))


if __name__ == "__main__":
    main()

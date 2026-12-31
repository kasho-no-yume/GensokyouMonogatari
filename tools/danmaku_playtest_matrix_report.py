"""Audit a frozen matrix's native journals. Read-only runs; JSON/Markdown output is separate evidence."""
import argparse
from collections import Counter
import gzip
import hashlib
import io
import json
import math
from pathlib import Path
import re
import subprocess
from urllib.parse import urlsplit
from danmaku_playtest_sections import (METRICS, ProjectionMetrics, make_sections, margin_summary,
                                      summarize_sections, section_markdown, attach_review, href, primary_contacts)

ROOT = Path(__file__).resolve().parent.parent
BASE = ROOT / "build/agent-temp/danmaku-playtest"
LIMIT = 64 * 1024 * 1024


def read_json(path):
    if path.stat().st_size > LIMIT:
        raise ValueError("EVIDENCE_BUDGET")
    return json.loads(path.read_text(encoding="utf-8"))


def validate_plan_file(path):
    result = subprocess.run(["node", str(ROOT / "tools/danmaku_playtest_matrix.mjs"), "--validate-plan", str(path.resolve())],
                            cwd=ROOT, capture_output=True, text=True, encoding="utf-8", timeout=30)
    if result.returncode:
        raise ValueError("FROZEN_PLAN_MISMATCH")
    return json.loads(result.stdout)


def checked(folder, artifact):
    name = artifact["file"]
    if not re.fullmatch(r"[A-Za-z0-9_./-]+", name) or ".." in name or name.startswith("/"):
        raise ValueError("INVALID_PATH")
    path = (folder / name).resolve()
    if not path.is_relative_to(folder.resolve()):
        raise ValueError("INVALID_PATH")
    if not path.is_file():
        raise ValueError("MISSING_BLOCK:" + name)
    if path.stat().st_size > LIMIT:
        raise ValueError("EVIDENCE_BUDGET")
    data = path.read_bytes()
    if len(data) != artifact["bytes"] or hashlib.sha256(data).hexdigest() != artifact["sha256"]:
        raise ValueError("CHECKSUM_MISMATCH:" + name)
    return data


def json_lines(data):
    return [json.loads(line) for line in data.decode("utf-8").splitlines()]


def denominators(rows):
    counts = Counter(row["completion"] for row in rows)
    if counts.keys() - {"COMPLETED", "INVALID", "INCOMPLETE", "MISSING"}:
        raise ValueError("UNKNOWN_COMPLETION")
    return {"planned": len(rows), **{key.lower(): counts[key] for key in ("COMPLETED", "INVALID", "INCOMPLETE", "MISSING")}}


def validity(status, sealed, end, deadline, rejects, rules, issues=()):
    reasons = list(issues)
    if status not in ("ACTIVE", "PAUSED", "CLOSED", "INCOMPLETE", "INVALID", "FIRST_CONTACT"):
        reasons.append("unknown-authority-status")
    if status == "INVALID":
        reasons.append("authority-invalid")
    if any(reason.removeprefix("replace-") in rules["invalidRejections"] for reason in rejects):
        reasons.append("runtime-budget-or-world-rejection")
    if reasons:
        completion = "INVALID"
    elif not sealed or status != "CLOSED" or end != deadline:
        completion = "INCOMPLETE"
        reasons.append("deadline-or-recording-incomplete")
    else:
        completion = "COMPLETED"
    return completion, reasons


def review(attempts, rejects, rules):
    policy = rules["safetyReview"]
    cancelled = sum(n for reason, n in rejects.items() if reason.removeprefix("replace-") == policy["reason"])
    fraction = cancelled / attempts if attempts else 0
    unknown = {key: n for key, n in rejects.items() if key.removeprefix("replace-") not in
               [policy["reason"], *rules["invalidRejections"], *rules["acceptedOtherRejections"]]}
    needs_review = cancelled >= policy["minimumCancelledBatches"] and fraction >= policy["fractionAtLeast"] or bool(unknown)
    return {"status": "REVIEW" if needs_review else "MEASURED", "cancelledBatches": cancelled, "attemptedBatches": attempts,
            "cancelledFraction": fraction, "unknownRejections": unknown,
            "affectedMetrics": policy["affectedMetrics"] if needs_review else []}


def sampled_exposure(audit):
    frames = {entry["frame"]["frameId"]: entry["frame"] for entry in audit if entry.get("kind") == "CAPTURED_FRAME"}
    ticks = sorted({f["expectedTick"] for f in frames.values()})
    first, warning_ticks = {}, set()
    for entry in audit:
        perception = entry.get("perception") if entry.get("kind") == "STRATEGY_ADVICE" else None
        if not perception:
            continue
        sample = perception["current"]
        frame = frames.get(sample["frameId"])
        if not frame or frame["expectedTick"] != sample["tick"] or entry["tick"] != sample["tick"]:
            raise ValueError("UNBOUND_PERCEPTION_SAMPLE")
        previous = max((tick for tick in ticks if tick < sample["tick"]), default=None)
        for primitive in sample["primitives"]:
            if primitive["kind"] in ("warning", "beam-warning"):
                warning_ticks.add(sample["tick"])
            token = primitive["token"]
            if token and token not in first:
                first[token] = {"token": token, "firstObservedTick": sample["tick"],
                                "samplingInterval": [previous, sample["tick"]], "kind": primitive["kind"]}
    return {"clock": "ACTUAL_CAPTURED_OBSERVATION_TICKS", "sampleTicks": ticks,
            "maximumSamplingIntervalTicks": max((b - a for a, b in zip(ticks, ticks[1:])), default=None),
            "firstSampledWarningTick": min(warning_ticks, default=None), "unidentifiedWarningSampleTicks": sorted(warning_ticks),
            "firstObserved": sorted(first.values(), key=lambda value: (value["firstObservedTick"], value["token"])),
            "warningAssociation": "SAMPLED_WARNING_COUNT_WITHOUT_PER_MEMBER_ASSOCIATION"}


def opportunity(boundary, scenario, rules):
    if rules["requiresInArena"] and not boundary["inArena"]:
        return False
    body = boundary["player"]
    feet = [body["feet"][key] for key in "xyz"]
    origin = boundary["bossPose"]["frame"]["origin"] if "bossPose" in boundary else scenario["boss"]
    boss = [origin[key] for key in "xyz"]
    center = [feet[0], feet[1] + scenario["motion"]["height"] / 2, feet[2]]
    distance = math.dist(center, boss)
    if not rules["minimumDistance"] <= distance <= rules["maximumDistance"]:
        return False
    eyes = [feet[0], feet[1] + scenario["motion"]["eyeHeight"], feet[2]]
    direction = [boss[i] - eyes[i] for i in range(3)]
    length = math.sqrt(sum(x*x for x in direction))
    yaw, pitch = math.radians(body["yaw"]), math.radians(body["pitch"])
    gaze = [-math.sin(yaw)*math.cos(pitch), -math.sin(pitch), math.cos(yaw)*math.cos(pitch)]
    return length > 0 and sum(gaze[i]*direction[i] for i in range(3))/length >= math.cos(math.radians(rules["facingHalfAngleDegrees"]))


def expected_scenario(row, scenario, plan):
    create = row["create"]
    if scenario.get("bossPath", "STATIONARY") != create.get("bossPath", "STATIONARY") or scenario.get("companions"):
        return False
    for key in ("version", "owner", "card", "boss", "groundTop", "obstacles", "role", "endPolicy", "maxTicks"):
        if scenario[key] != create[key]:
            return False
    for key in ("feet", "velocity", "yaw", "pitch"):
        if scenario["initial"][key] != create["initial"][key]:
            return False
    motion = next(p for p in plan["native"]["motionProfiles"] if p["inertia"] == create["inertia"])
    evaluation = next(p["profile"] for p in plan["native"]["evaluationProfiles"] if p["profile"]["id"] == create["evaluation"])
    return scenario["motion"] == motion and scenario["evaluation"] == evaluation


def load_evidence(folder):
    manifest = read_json(folder / "manifest.json")
    evidence = manifest["evidence"]
    artifacts = {entry["file"]: entry for entry in evidence["files"]}
    if len(artifacts) != len(evidence["files"]) or sum(e["bytes"] for e in artifacts.values()) > LIMIT:
        raise ValueError("EVIDENCE_BUDGET_OR_DUPLICATE_INDEX")
    for entry in artifacts.values():
        checked(folder, entry)
    def stream(name):
        if name not in artifacts:
            raise ValueError("MISSING_BLOCK:" + name)
        return json_lines(checked(folder, artifacts[name]))
    boundaries = stream("boundaries.jsonl")
    audit = stream("provenance.jsonl") if "provenance.jsonl" in artifacts else []
    end = manifest["observation"]["tick"]
    start = evidence["startTick"]
    expected_ticks = list(range(start, end + 1))
    if start < 0 or end < start or end > 12000 or [b["tick"] for b in boundaries] != expected_ticks:
        raise ValueError("MISSING_BOUNDARY")
    for name in ("inputs.jsonl", "events.jsonl", "states.jsonl"):
        values = stream(name)
        if [entry["tick"] for entry in values] != expected_ticks:
            raise ValueError("MISSING_CORE_PREFIX:" + name)
        for boundary, value in zip(boundaries, values):
            fields = (("input", "input"),) if name == "inputs.jsonl" else (("facts", "events"), ("contacts", "contacts")) if name == "events.jsonl" else ()
            if any(a in value and value[a] != boundary.get(b) for a, b in fields):
                raise ValueError("CORE_STREAM_DISAGREEMENT:" + name)
            if name == "inputs.jsonl" and value.get("companionInputs", []) != [p["input"] for p in boundary.get("companions", [])]:
                raise ValueError("CORE_STREAM_DISAGREEMENT:" + name)
    if evidence["endTick"] != end or any(
            evidence["cursor"][key] != len(boundaries) for key in ("boundaries", "inputs", "events", "states", "projections")):
        raise ValueError("MISSING_EVIDENCE_PREFIX")
    if evidence["cursor"]["auditEntries"] != len(audit):
        raise ValueError("MISSING_AUDIT_PREFIX")
    return manifest, artifacts, boundaries, audit


def projection_metrics(folder, manifest, artifacts, boundaries, cycle_ticks, rules):
    evidence = manifest["evidence"]
    longest_lifetime, cross_cycle_peak, next_tick = 0, 0, evidence["startTick"]
    near = ProjectionMetrics(boundaries, manifest["scenario"], rules["arenaRadius"])
    for chunk in evidence["chunks"]:
        if chunk["from"] != next_tick or chunk["count"] != chunk["until"] - chunk["from"] + 1 or not 1 <= chunk["count"] <= 40:
            raise ValueError("MISSING_PROJECTION_PREFIX")
        data = checked(folder, artifacts[chunk["file"]])
        with gzip.GzipFile(fileobj=io.BytesIO(data)) as archive:
            raw = archive.read(LIMIT + 1)
        if len(raw) > LIMIT:
            raise ValueError("EVIDENCE_BUDGET")
        frames = json.loads(raw)["frames"]
        if len(frames) != chunk["count"] or [f["tick"] for f in frames] != list(range(chunk["from"], chunk["until"] + 1)):
            raise ValueError("MISSING_PROJECTION_PREFIX")
        next_tick = chunk["until"] + 1
        for frame in frames:
            tick = frame["tick"]
            boundary = boundaries[tick - evidence["startTick"]]
            if "boundary" in frame and frame["boundary"] != boundary:
                raise ValueError("CORE_PROJECTION_BOUNDARY_DISAGREEMENT")
            if frame["projection"].get("authorityTick", tick) != tick:
                raise ValueError("CORE_PROJECTION_TICK_DISAGREEMENT")
            members = frame["projection"]["members"]
            longest_lifetime = max(longest_lifetime, max((m["life"] for m in members), default=0))
            cycle_start = (tick-1)//cycle_ticks*cycle_ticks+1 if tick and cycle_ticks else 0
            cross_cycle_peak = max(cross_cycle_peak, sum(tick-m["age"] < cycle_start for m in members))
            near.add(frame)
    if next_tick != evidence["endTick"] + 1:
        raise ValueError("MISSING_PROJECTION_PREFIX")
    return longest_lifetime, cross_cycle_peak, near.summary(folder.name)


def indexed_images(folder, artifacts, audit=()):
    if "captures.jsonl" not in artifacts:
        return []
    result = []
    confirmed = {e["frame"]["frameId"]: e["frame"] for e in audit if e.get("kind") == "CAPTURED_FRAME"}
    for capture in json_lines(checked(folder, artifacts["captures.jsonl"])):
        frame, file = capture["frame"], capture["file"]
        if file != "captures/" + frame["captureHash"] + ".png" or file not in artifacts or artifacts[file]["sha256"] != frame["captureHash"]:
            raise ValueError("UNBOUND_IMAGE_ATTACHMENT")
        if confirmed.get(frame["frameId"]) != frame:
            raise ValueError("UNBOUND_IMAGE_OBSERVATION")
        result.append({"runId": folder.name, "frameId": frame["frameId"], "captureHash": frame["captureHash"],
                       "tick": frame["expectedTick"], "width": frame["width"], "height": frame["height"],
                       "fov": frame["fov"], "observationId": frame["observationId"], "projectionRevision": frame["projectionRevision"],
                       "file": f"runs/{folder.name}/{file}"})
    return result


def audit_run(folder, row, plan, receipt=None):
    manifest, artifacts, boundaries, audit = load_evidence(folder)
    evidence, scenario, end = manifest["evidence"], manifest["scenario"], manifest["observation"]["tick"]
    issues = []
    if evidence["startTick"] != 0:
        issues.append("matrix-start-boundary-differs-from-frozen-plan")
    if not expected_scenario(row, scenario, plan) or manifest["programHash"] != plan["config"]["pilot"]["programHash"]:
        issues.append("scenario-or-program-differs-from-frozen-plan")
    if evidence["codeHash"] != plan["native"]["codeHash"]:
        issues.append("native-code-differs-from-frozen-plan")
    if manifest["priorKnowledge"] != plan["config"]["priorKnowledge"]:
        issues.append("prior-knowledge-differs-from-frozen-plan")
    if scenario["motion"]["calibration"] != "CALIBRATED_OPEN_AIR_V1":
        issues.append("motion-experimental")
    decisions = [entry for entry in audit if entry.get("kind") == "STRATEGY_ADVICE"]
    if any(entry["strategy"] != row["strategy"] for entry in decisions):
        issues.append("strategy-differs-from-frozen-plan")
    interval = scenario["evaluation"]["reactionTicks"] + row["strategy"]["holdTicks"]
    if [entry["tick"] for entry in decisions] != list(range(0, end, interval)):
        issues.append("missing-or-unexpected-strategy-decisions")
    frames_by_observation = {entry["frame"]["observationId"]: entry["frame"] for entry in audit
                             if entry.get("kind") == "CAPTURED_FRAME"}
    if any(entry.get("role") != scenario["role"] or entry.get("observationId") not in frames_by_observation
           or frames_by_observation[entry["observationId"]]["expectedTick"] != entry["tick"] for entry in decisions):
        issues.append("strategy-observation-frame-mismatch")
    for entry in audit:
        if entry.get("kind") == "CAPTURED_FRAME" and any(entry["frame"][key] != value for key, value in plan["config"]["viewport"].items()):
            issues.append("viewport-differs-from-frozen-plan")
            break
    facts = [fact for b in boundaries for fact in b["events"]]
    rejects = Counter(fact["reason"] for fact in facts if fact["kind"] == "REJECT")
    attempts = sum(fact["kind"] in ("COMMIT", "REJECT") for fact in facts)
    completion, reasons = validity(manifest["observation"]["status"], manifest["completeReplay"] and evidence["sealed"],
                                   end, row["deadlineTick"], rejects, plan["evaluation"], issues)
    if receipt and any(receipt.get(key) != value for key, value in {
            "id": row["id"], "runId": folder.name, "codeHash": plan["native"]["codeHash"],
            "deadlineTick": row["deadlineTick"], "endTick": end}.items()):
        completion = "INVALID"
        reasons.append("browser-receipt-does-not-match-run")
    verification = receipt.get("verification") if receipt else None
    if not isinstance(verification, dict):
        verification = None
    if plan["config"]["verification"]["required"] and (not verification or verification.get("status") != "VERIFIED"
            or verification.get("verifiedTicks") != end + 1 or verification.get("totalTicks") != end + 1
            or verification.get("done") is not True or verification.get("scope") != plan["config"]["verification"]["scope"]):
        if completion == "COMPLETED":
            completion = "INCOMPLETE"
        reasons.append("missing-or-unsuccessful-independent-resimulation-receipt")
    if receipt and receipt["completion"] in ("INVALID", "INCOMPLETE"):
        if completion == "COMPLETED" or receipt["completion"] == "INVALID":
            completion = receipt["completion"]
        reasons.append(receipt.get("reason") or "browser-evidence-incomplete")
    longest_lifetime, cross_cycle_peak, near = projection_metrics(folder, manifest, artifacts, boundaries, plan["native"]["card"]["cycleTicks"], plan["evaluation"])
    if row["suite"] == "STANDARD" and end < plan["config"]["windows"]["minimumCycles"]*plan["native"]["card"]["cycleTicks"] + longest_lifetime:
        if completion == "COMPLETED":
            completion = "INCOMPLETE"
        reasons.append("insufficient-actual-resident-tail-coverage")
    return measure_run(folder, row, manifest, artifacts, boundaries, audit, plan["evaluation"], completion, reasons,
                       verification, longest_lifetime, cross_cycle_peak, near)


def measure_run(folder, row, manifest, artifacts, boundaries, audit, rules, completion, reasons, verification,
                longest_lifetime, cross_cycle_peak, near):
    scenario, evidence, end = manifest["scenario"], manifest["evidence"], boundaries[-1]["tick"]
    facts = [fact for b in boundaries for fact in b["events"]]
    rejects = Counter(fact["reason"] for fact in facts if fact["kind"] == "REJECT")
    attempts = sum(fact["kind"] in ("COMMIT", "REJECT") for fact in facts)
    sources = {kind: {source: sum(b["sources"][kind][source] for b in boundaries)
                      for source in ("publicMembers", "personalMembers", "unknownMembers")}
               for kind in ("generated", "rawContacts")}
    contacts = [c for _, _, c in primary_contacts(boundaries)]
    exposure = sampled_exposure(audit)
    safety = review(attempts, rejects, rules)
    margins = margin_summary(boundaries, folder.name)
    if margins["unresolvedMembers"]:
        completion = "INVALID"
        reasons.append("unresolved-collision-sweep")
    in_arena = all(b["inArena"] for b in boundaries[1:])
    local_exit = boundaries[-1]["localArea"]["firstExitTick"]
    eligible = completion == "COMPLETED" and safety["status"] != "REVIEW" and row["suite"] == "STANDARD" and in_arena and not contacts and not scenario.get("companions")
    if row["strategy"]["kind"] == "local_2m" and local_exit is not None:
        eligible = False
    result = {"id": row["id"], "runId": folder.name, "completion": completion, "reasons": reasons, "suite": row["suite"], "cohorts": row["cohorts"],
            "affectedMetrics": list(METRICS) if completion != "COMPLETED" else safety["affectedMetrics"],
            "terminalStatus": manifest["observation"]["status"], "terminalReason": manifest["observation"].get("reason", ""),
            "role": scenario["role"], "calibration": scenario["motion"]["calibration"], "deadlineTick": row["deadlineTick"], "endTick": end,
            "contactTicks": len({c["tick"] for c in contacts}), "rawContacts": len(contacts), "contactEpisodes": len({c["episode"] for c in contacts}),
            "firstContactTick": min((c["tick"] for c in contacts), default=None), "outOfArenaTicks": sum(not b["inArena"] for b in boundaries[1:]),
            "firstLocalExitTick": local_exit, "sources": sources, "peakLive": max(b["liveMembers"] for b in boundaries),
            "rejects": dict(rejects), "safety": safety, "actualLongestMemberLifetime": longest_lifetime, "crossCycleResidentPeak": cross_cycle_peak,
            "inArenaEscapeCandidate": eligible, "outputOpportunity": {"scope": "DISTANCE_AND_GAZE_PROXY",
                "ticks": sum(opportunity(b, scenario, rules["outputOpportunity"]) for b in boundaries[1:]), "denominatorTicks": len(boundaries)-1},
             "readability": {**exposure, "renderingNotCovered": manifest["renderingNotCovered"], "imageCoverage": evidence["imageCoverage"]},
            "verification": verification, "evidence": {"manifest": f"runs/{folder.name}/manifest.json", "filesChecked": len(artifacts),
                "boundaries": f"runs/{folder.name}/boundaries.jsonl", "events": f"runs/{folder.name}/events.jsonl",
                "observations": f"runs/{folder.name}/provenance.jsonl",
                "replay": f"/preview/index.html?mode=replay&run={folder.name}", "checksums": "MATCHED"},
             "conditions": {"programHash": manifest["programHash"], "runtimeVersion": manifest.get("runtimeVersion"),
                 "codeHash": evidence["codeHash"], "motion": scenario["motion"], "evaluation": scenario["evaluation"],
                 "initial": scenario["initial"], "strategy": row["strategy"], "priorKnowledge": manifest.get("priorKnowledge")}}
    result["sections"] = make_sections(result, manifest, boundaries, audit, exposure, near, rules, indexed_images(folder, artifacts, audit))
    return result


def build_report(plan, batch, receipts=None):
    receipts = receipts or {}
    if receipts and (receipts.get("batchId") != batch or receipts.get("planHash") != plan["planHash"]):
        raise ValueError("BROWSER_RECEIPT_BATCH_MISMATCH")
    receipt_rows = [row for row in receipts.get("rows", []) if row.get("runId")]
    receipt_by_run = {row["runId"]: row for row in receipt_rows}
    if len(receipt_by_run) != len(receipt_rows):
        raise ValueError("DUPLICATE_BROWSER_RECEIPT")
    found, unexpected = {}, []
    for folder in sorted((BASE / "runs").glob("*")):
        if not folder.is_dir() or not (folder / "provenance.jsonl").is_file():
            continue
        with (folder / "provenance.jsonl").open(encoding="utf-8") as journal:
            first = journal.readline(65537)
        try:
            header = json.loads(first)
        except (ValueError, UnicodeError):
            continue
        if not isinstance(header, dict) or header.get("kind") != "MATRIX_CASE" or not isinstance(header.get("binding"), dict):
            continue
        if header["binding"].get("batchId") != batch or not isinstance(header["binding"].get("caseId"), str):
            continue
        binding = header["binding"]
        found.setdefault(binding["caseId"], []).append((folder, binding))
    rows = []
    for row in plan["rows"]:
        candidates = found.pop(row["id"], [])
        case_receipts = [entry for entry in receipt_rows if entry.get("id") == row["id"]]
        if len(case_receipts) > 1:
            rows.append({"id": row["id"], "suite": row["suite"], "cohorts": row["cohorts"], "completion": "INVALID",
                         "affectedMetrics": list(METRICS), "reasons": ["duplicate-case-receipts"]})
            continue
        if not candidates:
            attempted = bool(case_receipts)
            rows.append({"id": row["id"], "suite": row["suite"], "cohorts": row["cohorts"],
                         "completion": "INCOMPLETE" if attempted else "MISSING", "affectedMetrics": list(METRICS),
                         "reasons": ["missing-matrix-journal-binding" if attempted else "not-executed"]})
            continue
        if len(candidates) != 1:
            rows.append({"id": row["id"], "suite": row["suite"], "cohorts": row["cohorts"], "completion": "INVALID",
                         "affectedMetrics": list(METRICS), "reasons": ["duplicate-attempts"], "runs": [f.name for f, _ in candidates]})
            continue
        folder, binding = candidates[0]
        expected = {"version": 1, "batchId": batch, "configHash": plan["configHash"], "evaluationHash": plan["evaluationHash"],
                    "planHash": plan["planHash"], "caseId": row["id"], "suite": row["suite"], "deadlineTick": row["deadlineTick"]}
        try:
            if binding != expected:
                raise ValueError("MATRIX_BINDING_MISMATCH")
            result = audit_run(folder, row, plan, receipt_by_run.get(folder.name))
        except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
            message = str(error)
            result = {"id": row["id"], "suite": row["suite"], "cohorts": row["cohorts"], "runId": folder.name,
                      "completion": "INCOMPLETE" if "MISSING" in message or isinstance(error, FileNotFoundError) else "INVALID",
                      "affectedMetrics": list(METRICS), "reasons": [message]}
        rows.append(result)
    for case, cases in found.items():
        unexpected.extend({"caseId": case, "runId": folder.name} for folder, _ in cases)
    return {"version": 2, "batchId": batch, "planHash": plan["planHash"], "configHash": plan["configHash"], "evaluationHash": plan["evaluationHash"],
             "scope": plan["config"]["scope"], "sampling": plan["config"]["coverage"], "denominator": denominators(rows),
            "bySuite": {suite: denominators([r for r in rows if r["suite"] == suite]) for suite in ("SMOKE", "STANDARD")},
            "holdout": denominators([r for r in rows if "HOLDOUT" in r["cohorts"]]), "rows": rows, "unexpectedRuns": unexpected,
            "difficultyVerdict": "NOT_EVALUATED", "aestheticReview": {"status": "PENDING", "scope": "INDEPENDENT_TEXT_REVIEW", "entries": []},
            "sections": summarize_sections(rows)}


def markdown(report):
    d = report["denominator"]
    lines = ["# 试玩分项报告", "", f"范围 `{report['scope']}` · 批次 `{report['batchId'] or '独立样本'}` · plan `{report['planHash'] or '未配对诊断'}`", "",
             f"计划 {d['planned']} · 完成 {d['completed']} · 无效 {d['invalid']} · 不完整 {d['incomplete']} · 缺失 {d['missing']}", ""]
    for label, counts in [("smoke", report["bySuite"]["SMOKE"]), ("标准长窗", report["bySuite"]["STANDARD"]), ("起点/相位复核", report["holdout"])]:
        lines.append(f"- {label}：计划 {counts['planned']} · 完成 {counts['completed']} · 无效 {counts['invalid']} · 不完整 {counts['incomplete']} · 缺失 {counts['missing']}")
    lines += ["",
             "| 样本 | 分类 | tick | 接触 tick | 域外 tick | 首次离区 | review |", "|---|---|---:|---:|---:|---:|---|"]
    for row in report["rows"]:
        label = f"[{row['id']}]({href(report,row['evidence']['replay'])})" if row.get("evidence") else row["id"]
        lines.append(f"| {label} | {row['completion']} | {row.get('endTick', '—')} | {row.get('contactTicks', '—')} | "
                      f"{row.get('outOfArenaTicks', '—')} | {row.get('firstLocalExitTick') if row.get('firstLocalExitTick') is not None else '—'} | {row.get('safety', {}).get('status', '—')} |")
    problem_rows = [row for row in report["rows"] if row["completion"] != "COMPLETED" or row.get("safety", {}).get("status") == "REVIEW"]
    if problem_rows:
        lines += ["", "## 待调查样本", ""]
        for row in problem_rows:
            reasons = row["reasons"] + ([row["terminalReason"]] if row.get("terminalReason") else [])
            if row.get("safety", {}).get("status") == "REVIEW":
                reasons.append("safety-review:" + json.dumps(row["safety"], ensure_ascii=False, separators=(",", ":")))
            lines.append(f"- `{row['id']}`：{'；'.join(reasons)}")
    lines += section_markdown(report)
    lines += ["", "参数与期限按冻结计划或独立样本声明解释；复核组、smoke 与标准长窗分别保留。重复参数共享定义中的同一程序随机实现。",
              "控制器结果按其观察/反应/运动与期限取证；配对归因和逐卡实机状态继续独立记录。", ""]
    return "\n".join(lines)


def single_report(folder, deadline, receipt=None, cycle_ticks=0):
    manifest, artifacts, boundaries, audit = load_evidence(folder)
    end, evidence = manifest["observation"]["tick"], manifest["evidence"]
    rules = read_json(ROOT / "tools/data/danmaku_playtest_evaluation.json")
    rejects = Counter(f["reason"] for b in boundaries for f in b["events"] if f["kind"] == "REJECT")
    completion, reasons = validity(manifest["observation"]["status"], manifest["completeReplay"] and evidence["sealed"], end, deadline, rejects, rules)
    verification = receipt.get("verification") if isinstance(receipt, dict) else None
    if receipt and any(receipt.get(k) != v for k, v in {"runId": folder.name, "codeHash": evidence["codeHash"], "endTick": end, "deadlineTick": deadline}.items()):
        completion = "INVALID"
        reasons.append("verification-receipt-does-not-match-run")
    total = len(boundaries)
    if not isinstance(verification, dict) or any(verification.get(k) != v for k, v in {
            "status": "VERIFIED", "scope": "FIXED_EFFECTIVE_INPUTS", "verifiedTicks": total, "totalTicks": total, "done": True}.items()):
        if completion == "COMPLETED":
            completion = "INCOMPLETE"
        reasons.append("missing-or-unsuccessful-independent-resimulation-receipt")
    longest, cross_cycle, near = projection_metrics(folder, manifest, artifacts, boundaries, cycle_ticks, rules)
    row = {"id": folder.name, "suite": "SMOKE", "cohorts": ["MEASUREMENT_VALIDATION"], "deadlineTick": deadline,
           "strategy": {"kind": "recorded-inputs", "scope": "DIAGNOSTIC_MEASUREMENT_SMOKE"}}
    measured = measure_run(folder, row, manifest, artifacts, boundaries, audit, rules, completion, reasons, verification,
                           longest, cross_cycle if cycle_ticks else None, near)
    measured["conditions"]["declaredCycleTicks"] = cycle_ticks or None
    rows = [measured]
    return {"version": 2, "scope": "DIAGNOSTIC_MEASUREMENT_SMOKE", "batchId": None, "planHash": None,
            "denominator": denominators(rows), "bySuite": {"SMOKE": denominators(rows), "STANDARD": denominators([])},
            "holdout": denominators([]), "rows": rows, "sections": summarize_sections(rows), "unexpectedRuns": [],
            "difficultyVerdict": "NOT_EVALUATED", "aestheticReview": {"status": "PENDING", "scope": "INDEPENDENT_TEXT_REVIEW", "entries": []}}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--plan", type=Path)
    source.add_argument("--run", help="single diagnostic measurement smoke run UUID")
    parser.add_argument("--batch")
    parser.add_argument("--browser-receipts", type=Path)
    parser.add_argument("--ticks", type=int, help="declared absolute end boundary for single-run smoke")
    parser.add_argument("--verification", type=Path)
    parser.add_argument("--cycle-ticks", type=int, default=0)
    parser.add_argument("--aesthetic-review", type=Path)
    parser.add_argument("--preview-origin", default="http://127.0.0.1:8787")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    try:
        origin = urlsplit(args.preview_origin)
        if origin.scheme != "http" or origin.hostname not in ("127.0.0.1", "localhost") or not origin.port or not 1 <= origin.port <= 65535 or origin.username or origin.password or origin.path not in ("", "/") or origin.query or origin.fragment:
            raise ValueError()
    except ValueError:
        parser.error("preview origin must be an explicit loopback HTTP origin")
    if args.plan and (not args.batch or not re.fullmatch(r"[a-f0-9-]{36}", args.batch) or args.ticks is not None or args.verification):
        parser.error("matrix plan requires its batch UUID and browser receipts")
    if args.run and (not re.fullmatch(r"[a-f0-9-]{36}", args.run) or args.ticks is None or not 1 <= args.ticks <= 12000 or args.batch or args.browser_receipts):
        parser.error("single run requires its UUID and --ticks within 1..12000")
    if args.cycle_ticks < 0 or args.cycle_ticks > 12000:
        parser.error("bounded declared cycle required")
    for path in (p for p in (args.plan, args.out, args.browser_receipts, args.verification, args.aesthetic_review) if p is not None):
        if not path.resolve().is_relative_to(BASE.resolve()):
            parser.error("matrix evidence belongs under build/agent-temp/danmaku-playtest")
    if args.out.resolve() == BASE.resolve() or args.out.resolve().is_relative_to((BASE / "runs").resolve()):
        parser.error("report output must be separate from original runs")
    if any((args.out / name).exists() for name in ("report.json", "report.md")):
        parser.error("use a new report output; existing evidence is preserved")
    if args.plan:
        plan = read_json(args.plan)
        validation = validate_plan_file(args.plan)
        report = build_report(plan, args.batch, read_json(args.browser_receipts) if args.browser_receipts else None)
        report["planValidation"] = validation
    else:
        report = single_report(BASE / "runs" / args.run, args.ticks, read_json(args.verification) if args.verification else None, args.cycle_ticks)
    if args.aesthetic_review:
        attach_review(report, read_json(args.aesthetic_review))
    report["previewOrigin"] = args.preview_origin.rstrip("/")
    report["generator"] = {"version": 2, "files": {str(path.relative_to(ROOT)).replace('\\', '/'): hashlib.sha256(path.read_bytes()).hexdigest()
        for path in (Path(__file__), ROOT / "tools/danmaku_playtest_sections.py")}}
    args.out.mkdir(parents=True, exist_ok=True)
    with (args.out / "report.json").open("x", encoding="utf-8") as output:
        output.write(json.dumps(report, ensure_ascii=False, indent=2, allow_nan=False) + "\n")
    with (args.out / "report.md").open("x", encoding="utf-8") as output:
        output.write(markdown(report))
    print(json.dumps({"out": str(args.out), "denominator": report["denominator"], "holdout": report["holdout"]}, ensure_ascii=False))


if __name__ == "__main__":
    main()

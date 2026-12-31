"""Evidence-backed report sections. Diagnostic metrics stay separate from execution validity and reviews."""
from collections import Counter
import hashlib
import html
import json
import math
from urllib.parse import urlencode

METRICS = ("escape", "forcing", "route-safety", "readability", "budget", "participation")
MARGIN_MODEL = "NARROW_PHASE_RADIUS_SLACK_V1"


def replay_link(run, tick=None, contact=None):
    query = {"mode": "replay", "run": run}
    if contact is not None:
        query["contact"] = contact
    if tick is not None:
        query["tick"] = tick
    return "/preview/index.html?" + urlencode(query)


def reference(run, file, tick=None, field=None):
    value = {"file": f"runs/{run}/{file}"}
    if tick is not None:
        value.update(tick=tick, replay=replay_link(run, tick))
    if field is not None:
        value["field"] = field
    return value


def contact_ref(run, boundary, index):
    tick = boundary["tick"]
    return {**reference(run, "events.jsonl", tick, f"contacts[{index}]"),
            "eventId": f"c{tick}-{index}", "replay": replay_link(run, contact=f"c{tick}-{index}")}


def coords(vector):
    result = [vector[k] for k in "xyz"]
    if any(isinstance(x, bool) or not isinstance(x, (int, float)) or not math.isfinite(x) for x in result):
        raise ValueError("INVALID_TRAJECTORY_VECTOR")
    return result


def fraction(count, total):
    return count / total if total else None


def margin_summary(boundaries, run):
    measured, unrecorded, unresolved, pairs, segments, candidates = 0, 0, 0, 0, 0, []
    for boundary in boundaries[1:]:
        sample = boundary.get("routeMargin")
        if sample is None:
            unrecorded += 1
            continue
        if sample.get("version") != 1 or sample.get("model") != MARGIN_MODEL:
            raise ValueError("UNKNOWN_MARGIN_MODEL")
        counts = [sample.get(k) for k in ("evaluatedPairs", "evaluatedSegments", "unresolvedMembers")]
        if any(type(n) is not int or n < 0 for n in counts) or counts[1] < counts[0]:
            raise ValueError("INVALID_MARGIN_COUNTS")
        measured += 1
        pairs += counts[0]
        segments += counts[1]
        unresolved += counts[2]
        witness = sample.get("minimum")
        if bool(counts[0]) != bool(witness):
            raise ValueError("MISSING_MARGIN_WITNESS")
        if witness is not None:
            values = [witness.get(k) for k in ("radius", "distance", "margin")]
            if any(type(n) not in (int, float) or not math.isfinite(n) for n in values) or min(values[:2]) < 0:
                raise ValueError("INVALID_MARGIN_WITNESS")
            if not math.isclose(values[1] - values[0], values[2], rel_tol=0, abs_tol=1e-9):
                raise ValueError("INVALID_MARGIN_WITNESS")
            if witness.get("profile") not in ("LASER", "PROJECTILE") or not 1 <= len(witness.get("segments", [])) <= 8:
                raise ValueError("INVALID_MARGIN_WITNESS")
            candidates.append({**witness, "tick": boundary["tick"],
                               "evidence": reference(run, "boundaries.jsonl", boundary["tick"], "routeMargin.minimum")})
    status = "INVALID" if unresolved else "UNRECORDED" if not measured else "INCOMPLETE" if unrecorded else "MEASURED" if candidates else "NO_THREAT_SAMPLES"
    return {"status": status, "model": MARGIN_MODEL,
            "definition": "MIN_CENTER_SEGMENT_TO_SAMPLED_AABB_DISTANCE_MINUS_RECORDED_HIT_RADIUS",
            "distanceNorm": {"PROJECTILE": "EUCLIDEAN", "LASER": "L_INFINITY"},
            "insideBoxDistance": 0, "units": "blocks", "sampling": "PLAYER_AABB_AT_T_MEMBER_SWEEP_T_TO_T_PLUS_1",
            "measuredTicks": measured, "unrecordedTicks": unrecorded, "unresolvedMembers": unresolved,
            "evaluatedPairs": pairs, "evaluatedSegments": segments,
            "minimum": min(candidates, key=lambda c: (c["margin"], c["tick"], json.dumps(c["member"], sort_keys=True), c["player"])) if candidates else None}


class ProjectionMetrics:
    """Post-collision member-origin density, including hidden/harmless members, with an explicit radius."""
    def __init__(self, boundaries, scenario, radius):
        self.boundaries = {b["tick"]: b for b in boundaries}
        self.height = scenario["motion"]["height"]
        self.radius = radius
        self.ticks = self.missing = 0
        self.peak = self.harmful_peak = None

    def add(self, frame):
        tick = frame["tick"]
        body = self.boundaries[tick]["player"]
        center = coords(body["feet"])
        center[1] += self.height / 2
        members = frame["projection"]["members"]
        if any("sample" not in m or "damaging" not in m for m in members):
            self.missing += 1
            return
        self.ticks += 1
        if any(type(m["damaging"]) is not bool or len(m["sample"]) < 4 or m["sample"][0] != tick
               or any(type(v) not in (int, float) or not math.isfinite(v) for v in m["sample"][1:4]) for m in members):
            raise ValueError("INVALID_PROJECTION_DENSITY_SAMPLE")
        nearby = [m for m in members if math.dist(m["sample"][1:4], center) <= self.radius]
        value = {"tick": tick, "count": len(nearby)}
        harmful = {"tick": tick, "count": sum(bool(m["damaging"]) for m in nearby)}
        if self.peak is None or value["count"] > self.peak["count"]:
            self.peak = value
        if self.harmful_peak is None or harmful["count"] > self.harmful_peak["count"]:
            self.harmful_peak = harmful

    def summary(self, run):
        def with_ref(value):
            return None if value is None else {**value, "evidence": reference(run, "projection/", value["tick"], "members")}
        return {"status": "UNRECORDED" if not self.ticks else "INCOMPLETE" if self.missing else "MEASURED",
                "scope": "POST_COLLISION_MEMBER_ORIGIN_TO_STANDING_PLAYER_BODY_CENTER", "radius": self.radius,
                "includesHarmlessMembers": True, "measuredBoundaries": self.ticks, "unrecordedBoundaries": self.missing,
                "peak": with_ref(self.peak), "damagingPeak": with_ref(self.harmful_peak)}


def route_summary(boundaries, run):
    start = boundaries[0]["tick"]
    positions = [coords(b["player"]["feet"]) for b in boundaries]
    length = sum(math.dist(a, b) for a, b in zip(positions, positions[1:]))
    input_changes, velocity_changes, orientation_changes = [], [], []
    for previous, current in zip(boundaries, boundaries[1:]):
        p, c = previous["player"], current["player"]
        if previous.get("input") != current.get("input"):
            input_changes.append({"tick": current["tick"], "input": current.get("input"),
                                  "evidence": reference(run, "boundaries.jsonl", current["tick"], "input")})
        if p["velocity"] != c["velocity"]:
            velocity_changes.append(current["tick"])
        if (p["yaw"], p["pitch"]) != (c["yaw"], c["pitch"]):
            orientation_changes.append(current["tick"])
    return {"sampling": "EVERY_COMPLETED_INTEGER_BOUNDARY", "recordedBoundaries": len(boundaries),
            "from": start, "until": boundaries[-1]["tick"], "distanceTravelled": length,
            "positionBounds": {axis: [min(p[i] for p in positions), max(p[i] for p in positions)] for i, axis in enumerate("xyz")},
            "firstDisplacementTick": next((b["tick"] for b, p in zip(boundaries[1:], positions[1:]) if p != positions[0]), None),
            "inputChanges": input_changes, "velocityChangeTicks": velocity_changes, "orientationChangeTicks": orientation_changes,
            "changeDetection": "EXACT_RECORDED_VALUE_CHANGE", "evidence": reference(run, "boundaries.jsonl")}


def primary_contacts(boundaries):
    for boundary in boundaries:
        peers = {p["id"] for p in boundary.get("companions", [])}
        for index, contact in enumerate(boundary["contacts"]):
            if contact["kind"] == "CONTACT" and contact.get("player") not in peers:
                yield boundary, index, contact


def make_sections(row, manifest, boundaries, audit, exposure, near, rules, images):
    run = row["runId"]
    scenario = manifest["scenario"]
    samples = boundaries[1:]
    ticks = len(samples)
    contacts = list(primary_contacts(boundaries))
    first = contact_ref(run, contacts[0][0], contacts[0][1]) if contacts else None
    route = route_summary(boundaries, run)
    margin = margin_summary(boundaries, run)
    inside = sum(b["inArena"] for b in samples)
    departures = [reference(run, "boundaries.jsonl", b["tick"], "inArena") for a, b in zip(boundaries, boundaries[1:]) if a["inArena"] and not b["inArena"]]
    returns = [reference(run, "boundaries.jsonl", b["tick"], "inArena") for a, b in zip(boundaries, boundaries[1:]) if not a["inArena"] and b["inArena"]]
    local = boundaries[-1]["localArea"]["firstExitTick"]
    facts = [(b["tick"], i, fact) for b in boundaries for i, fact in enumerate(b["events"])]
    commit = sum(f["kind"] == "COMMIT" for _, _, f in facts)
    rejects = [{"tick": t, "reason": f["reason"], "group": f.get("group"),
                "evidence": reference(run, "boundaries.jsonl", t, f"events[{i}]")} for t, i, f in facts if f["kind"] == "REJECT"]
    generated = [(b["tick"], sum(b["sources"]["generated"].values())) for b in boundaries]
    birth_tick, birth_peak = max(generated, key=lambda value: (value[1], -value[0]))
    peak_live = max(boundaries, key=lambda b: (b["liveMembers"], -b["tick"]))
    contact_readability = []
    episodes = set()
    observed = {p["token"]: p for p in exposure["firstObserved"]}
    for boundary, index, contact in contacts:
        episode = (contact.get("player"), contact["episode"])
        if episode in episodes:
            continue
        episodes.add(episode)
        token = hashlib.sha256(json.dumps(contact["member"], sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")).hexdigest()[:24] if contact.get("member") else None
        seen = observed.get(token)
        prior = seen is not None and seen["firstObservedTick"] <= contact["tick"]
        contact_readability.append({"contact": contact_ref(run, boundary, index),
                                    "status": "SAMPLED_BEFORE_OR_AT_CONTACT" if prior else "NOT_SAMPLED_BEFORE_CONTACT",
                                    "firstObserved": seen, "observedLeadTicks": contact["tick"]-seen["firstObservedTick"] if prior else None,
                                    "warningLeadTicks": None, "warningAssociation": "UNASSOCIATED"})
    opportunities = row["outputOpportunity"]
    common = {"sampleCount": 1, "completedTicks": ticks, "role": row["role"], "calibration": row["calibration"],
              "priorKnowledge": manifest.get("priorKnowledge", "UNDECLARED"), "deadlineTick": row["deadlineTick"],
              "endTick": row["endTick"], "evidence": row["evidence"]}

    def section(key, data, measurement="MEASURED"):
        status = row["completion"] if row["completion"] in ("INVALID", "INCOMPLETE") else "REVIEW" if key in row["affectedMetrics"] else measurement
        return {**common, "status": status, "measurementStatus": measurement, **data}

    return {
        "escape": section("escape", {"inArenaTicks": inside, "outOfArenaTicks": ticks-inside,
            "inArenaFraction": fraction(inside, ticks), "completedInArena": row["completion"] == "COMPLETED" and inside == ticks,
            "inArenaEscapeCandidate": row["inArenaEscapeCandidate"], "firstContact": first,
            "departures": departures, "returns": returns, "routeCoverage": {k: route[k] for k in ("distanceTravelled", "positionBounds", "evidence")}}),
        "forcing": section("forcing", {"firstContact": first, "firstLocalExitTick": local,
            "localExitEvidence": reference(run, "boundaries.jsonl", local, "localArea") if local is not None else None,
            "firstDisplacementTick": route["firstDisplacementTick"], "inputChanges": route["inputChanges"],
            "interpretation": "EXECUTED_CONTROLLER_FACTS_WITHOUT_SOLVABILITY_OR_FORCED_MOVEMENT_INFERENCE"}),
        "route-safety": section("route-safety", {"trajectory": route, "narrowPhaseMargin": margin,
            "alternativeRoutes": {"status": "NOT_EXECUTED", "measuredAlternatives": []}}, margin["status"]),
        "readability": section("readability", {**exposure, "contacts": contact_readability, "images": images,
            "contactSampling": "FIRST_CONTACT_OF_EACH_RECORDED_EPISODE",
            "renderingNotCovered": manifest.get("renderingNotCovered", []), "imageCoverage": manifest["evidence"]["imageCoverage"],
            "visibility": "SAMPLED_GPU_NEAREST_FRAGMENT_PROXY" if exposure["firstObserved"] else "NO_RECORDED_PRIMITIVE_SAMPLES"},
            "SAMPLED_PROXY" if exposure["sampleTicks"] else "NOT_SAMPLED"),
        "budget": section("budget", {"generatedMembers": sum(n for _, n in generated), "sources": row["sources"],
            "committedBatchEvents": commit, "attemptedBatchEvents": commit+len(rejects), "rejectedBatchEvents": len(rejects),
            "rejects": row["rejects"], "rejectionEvidence": rejects, "safetyReview": row["safety"],
            "birthPeak": {"count": birth_peak, "tick": birth_tick, "evidence": reference(run, "boundaries.jsonl", birth_tick, "sources.generated")},
            "livePeak": {"count": peak_live["liveMembers"], "tick": peak_live["tick"], "evidence": reference(run, "boundaries.jsonl", peak_live["tick"], "liveMembers")},
            "nearDomain": near, "crossCycleResidentPeak": row["crossCycleResidentPeak"], "actualLongestMemberLifetime": row["actualLongestMemberLifetime"]}),
        "participation": section("participation", {"inArenaTicks": inside, "outOfArenaTicks": ticks-inside,
            "inArenaFraction": fraction(inside, ticks), "outputOpportunity": {**opportunities,
                "fraction": fraction(opportunities["ticks"], opportunities["denominatorTicks"]), "rules": rules["outputOpportunity"]}})
    }


def summarize_sections(rows):
    result = {}
    for key in METRICS:
        statuses = Counter(r.get("sections", {}).get(key, {}).get("status", r["completion"]) for r in rows)
        measurements = Counter(r.get("sections", {}).get(key, {}).get("measurementStatus", "UNAVAILABLE") for r in rows)
        executions = Counter(r["completion"] for r in rows)
        result[key] = {"plannedSamples": len(rows), "sampleStatuses": dict(sorted(statuses.items())),
                       "measurementStatuses": dict(sorted(measurements.items())),
                       "executionDenominator": {"planned": len(rows), **{k.lower(): executions[k] for k in ("COMPLETED", "INVALID", "INCOMPLETE", "MISSING")}},
                       "rows": [r["id"] for r in rows]}
    result["escape"]["standardInArenaEscapeCandidates"] = [r["id"] for r in rows if r.get("inArenaEscapeCandidate")]
    return result


def attach_review(report, review):
    """An invalid aesthetic attachment affects only this independent review axis."""
    try:
        if review.get("version") != 1 or review.get("batchId") != report["batchId"] or review.get("planHash") != report["planHash"]:
            raise ValueError("AESTHETIC_REVIEW_BINDING_MISMATCH")
        entries = review.get("entries")
        if not isinstance(entries, list) or not 1 <= len(entries) <= 64:
            raise ValueError("INVALID_AESTHETIC_REVIEW_ENTRIES")
        images = {(i["runId"], i["frameId"], i["captureHash"], i["tick"]) for r in report["rows"]
                  for i in r.get("sections", {}).get("readability", {}).get("images", [])}
        for entry in entries:
            if entry.get("method") != "RECORDED_PNG_REVIEW":
                raise ValueError("UNSUPPORTED_AESTHETIC_REVIEW_METHOD")
            for field in ("title", "reviewer", "theme", "identity", "composition", "followUp"):
                if not isinstance(entry.get(field), str) or not 1 <= len(entry[field].strip()) <= 4000:
                    raise ValueError("INVALID_AESTHETIC_REVIEW_TEXT")
            refs = entry.get("evidence")
            if not isinstance(refs, list) or not 1 <= len(refs) <= 32 or any(
                    (r.get("runId"), r.get("frameId"), r.get("captureHash"), r.get("tick")) not in images for r in refs):
                raise ValueError("UNBOUND_AESTHETIC_REVIEW_IMAGE")
        report["aestheticReview"] = {"status": "REVIEWED_SAMPLED_FRAMES", "scope": "INDEPENDENT_TEXT_REVIEW",
                                     "coverage": "REFERENCED_PNG_FRAMES_ONLY", "entries": entries}
    except (ValueError, TypeError, AttributeError) as error:
        report["aestheticReview"] = {"status": "INVALID", "scope": "INDEPENDENT_TEXT_REVIEW", "issues": [str(error)], "entries": []}
    return report


def text(value):
    return html.escape(str(value), quote=False).replace("|", "\\|").replace("`", "\\`").replace("\n", " ")


def href(report, value):
    return report.get("previewOrigin", "http://127.0.0.1:8787") + value if value.startswith("/") else value


def section_markdown(report):
    lines = []
    titles = {"escape": "逃课与路线覆盖", "forcing": "逼位与实际转位", "route-safety": "路线净距", "readability": "可读性采样", "budget": "真实生成、拒绝与峰值", "participation": "域内参与与输出机会代理"}
    for key, title in titles.items():
        lines += ["", "## " + title, ""]
        for row in report["rows"]:
            data = row.get("sections", {}).get(key)
            if data is None:
                lines.append(f"- `{row['id']}`：{row['completion']} · {'；'.join(text(s) for s in row.get('reasons', []))}")
                continue
            prefix = f"- [{row['id']}]({href(report,row['evidence']['replay'])}) · {data['status']} · {data['role']}／{data['calibration']}："
            if key == "escape":
                first = data["firstContact"]
                value = f"域内 {data['inArenaTicks']}/{data['completedTicks']} tick，域外 {data['outOfArenaTicks']}；首触 " + (f"[tick {first['tick']}]({href(report,first['replay'])})" if first else "记录窗口内无接触")
                value += f"；域内逃课候选 {data['inArenaEscapeCandidate']}；位移 {data['routeCoverage']['distanceTravelled']:.4f} 格"
            elif key == "forcing":
                value = f"首次离区 {data['firstLocalExitTick'] if data['firstLocalExitTick'] is not None else '—'}；首次位移 {data['firstDisplacementTick'] if data['firstDisplacementTick'] is not None else '—'}；有效输入变化 {len(data['inputChanges'])} 次"
            elif key == "route-safety":
                margin = data["narrowPhaseMargin"]
                minimum = margin["minimum"]
                value = (f"最小半径余量 {minimum['margin']:.6f} 格 · [tick {minimum['tick']}]({href(report,minimum['evidence']['replay'])})" if minimum else f"{margin['status']} · 数值未提供")
                if minimum:
                    value += f" · {minimum['profile']}／半径 {minimum['radius']}／成员 {minimum['member']['group']}/{minimum['member']['batch']}/{minimum['member']['index']}"
                value += f"；已采 {margin['measuredTicks']} tick／未采 {margin['unrecordedTicks']} tick；轨迹边界 {data['trajectory']['recordedBoundaries']}"
            elif key == "readability":
                value = f"实际确认采图 {len(data['sampleTicks'])} 个 tick，PNG {len(data['images'])} 张；最大采样间隔 {data['maximumSamplingIntervalTicks'] if data['maximumSamplingIntervalTicks'] is not None else '—'} tick；首个采样预警 {data['firstSampledWarningTick'] if data['firstSampledWarningTick'] is not None else '—'}；逐成员预警关联待提供；呈现缺项：{', '.join(data['renderingNotCovered'])}"
                if data['contacts']:
                    first = data['contacts'][0]
                    value += f"；首个接触 episode 的已观察提前量 {first['observedLeadTicks'] if first['observedLeadTicks'] is not None else '未采到接触前成员'}"
            elif key == "budget":
                peak = data['nearDomain']['peak']
                value = f"真实生成 {data['generatedMembers']}，提交批次 {data['committedBatchEvents']}／拒绝 {data['rejectedBatchEvents']}；出生峰值 {data['birthPeak']['count']}，存活峰值 {data['livePeak']['count']}，近域中心峰值 {peak['count'] if peak else '—'}（半径 {data['nearDomain']['radius']}）；跨轮残弹峰值 {data['crossCycleResidentPeak'] if data['crossCycleResidentPeak'] is not None else '周期未声明'}"
                sources = data['sources']['generated']
                value += f"；公共／个人／未知 {sources['publicMembers']}/{sources['personalMembers']}/{sources['unknownMembers']}"
            else:
                proxy = data['outputOpportunity']
                value = f"域内 {data['inArenaTicks']}/{data['completedTicks']} tick；距离／朝向机会代理 {proxy['ticks']}/{proxy['denominatorTicks']} tick（{proxy['scope']}）"
            lines.append(prefix + value)
    lines += ["", "## 独立审美评审", ""]
    review = report['aestheticReview']
    lines.append(f"状态：{review['status']} · {review['scope']}")
    for entry in review.get('entries', []):
        lines += ["", f"### {text(entry['title'])}", "", f"评审者：{text(entry['reviewer'])} · 方法：{text(entry['method'])}", ""]
        for field, label in [('theme', '主题'), ('identity', '视觉辨识'), ('composition', '构图与层次'), ('followUp', '后续观察')]:
            lines.append(f"- {label}：{text(entry[field])}")
        for sample in entry['evidence']:
            lines.append(f"- 原始采图：`{sample['runId']}` · tick {sample['tick']} · `{sample['captureHash']}`")
    lines += ["", "口径：球弹使用欧氏距离、激光使用与扩张 AABB 对应的 L∞ 距离，均减去记录的真实判定半径；中心段进入玩家盒时距离记 0。近域峰值为投影完成边界的成员中心计数。审美评审与几何／实机验收分别记录。", ""]
    return lines

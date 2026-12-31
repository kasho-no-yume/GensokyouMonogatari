"""Matrix report regressions with disposable, checksum-indexed native-format evidence."""
import copy
import gzip
import hashlib
import json
from pathlib import Path
import sys
import tempfile
import unittest
import io
from contextlib import redirect_stderr
from unittest.mock import patch

sys.dont_write_bytecode = True
import danmaku_playtest_matrix_report as report


class MatrixReportTest(unittest.TestCase):
    def setUp(self):
        root = report.BASE / "report-tests"
        root.mkdir(parents=True, exist_ok=True)
        self.temp = tempfile.TemporaryDirectory(dir=root)
        self.addCleanup(self.temp.cleanup)
        self.base = Path(self.temp.name)
        self.run = self.base / "runs" / "run-one"
        self.run.mkdir(parents=True)
        self.batch = "00000000-0000-0000-0000-000000000001"
        self.rules = report.read_json(report.ROOT / "tools/data/danmaku_playtest_evaluation.json")
        motion = {"inertia": True, "calibration": "CALIBRATED_OPEN_AIR_V1", "height": 1.8, "eyeHeight": 1.62}
        evaluation = {"id": "restricted-v1", "reactionTicks": 4}
        create = {"version": 1, "owner": "rumia", "card": 1, "boss": {"x": 0, "y": 80, "z": 0},
                  "groundTop": 64, "obstacles": [], "role": "VISIBLE_ASSIST", "endPolicy": "CONTINUE", "maxTicks": 12000,
                  "inertia": True, "evaluation": "restricted-v1", "initial": {"feet": {"x": 0, "y": 80, "z": 14},
                  "velocity": {"x": 0, "y": 0, "z": 0}, "yaw": 180, "pitch": 0}}
        self.row = {"id": "smoke-stationary", "suite": "SMOKE", "cohorts": ["SMOKE"], "create": create,
                    "strategy": {"version": 1, "kind": "stationary", "holdTicks": 4}, "deadlineTick": 8}
        self.plan = {"planHash": "p", "configHash": "c", "evaluationHash": "e", "rows": [self.row], "evaluation": self.rules,
                     "config": {"pilot": {"programHash": "formal"}, "priorKnowledge": "FAMILIAR_SCORE",
                     "verification": {"required": True, "scope": "FIXED_EFFECTIVE_INPUTS"}, "viewport": {"width": 640, "height": 360, "fov": 70},
                     "windows": {"minimumCycles": 3}, "scope": "M3_SINGLE_PLAYER_PILOT", "coverage": {"independentProgramRealizations": 1}},
                     "native": {"codeHash": "native", "motionProfiles": [motion], "evaluationProfiles": [{"profile": evaluation}],
                                "card": {"cycleTicks": 2}}}
        scenario = {**copy.deepcopy(create), "motion": motion, "evaluation": evaluation}
        self.manifest = {"scenario": scenario, "programHash": "formal", "priorKnowledge": "FAMILIAR_SCORE",
                         "observation": {"tick": 8, "status": "CLOSED", "reason": "explicit-close"}, "completeReplay": True,
                         "renderingNotCovered": ["audio-cues"], "evidence": {"files": [], "chunks": [], "codeHash": "native",
                         "startTick": 0, "endTick": 8, "sealed": True, "imageCoverage": "SAMPLED_ATTACHMENTS",
                         "cursor": {"boundaries": 9, "inputs": 9, "events": 9, "states": 9, "projections": 9, "auditEntries": 4}}}
        self.binding = {"version": 1, "batchId": self.batch, "configHash": "c", "evaluationHash": "e", "planHash": "p",
                        "caseId": self.row["id"], "suite": "SMOKE", "deadlineTick": 8}
        self.receipt = {"id": self.row["id"], "runId": self.run.name, "codeHash": "native", "deadlineTick": 8, "endTick": 8,
                        "completion": "COMPLETED", "verification": {"status": "VERIFIED", "verifiedTicks": 9,
                        "totalTicks": 9, "done": True, "scope": "FIXED_EFFECTIVE_INPUTS"}}
        self.audit = [{"kind": "MATRIX_CASE", "binding": self.binding},
                      {"kind": "CAPTURED_FRAME", "frame": {"frameId": "f0", "observationId": "o0", "expectedTick": 0,
                       "width": 640, "height": 360, "fov": 70}},
                      {"kind": "STRATEGY_ADVICE", "strategy": self.row["strategy"], "role": "VISIBLE_ASSIST", "tick": 0, "observationId": "o0"},
                      {"kind": "CAPTURED_FRAME", "frame": {"frameId": "f8", "observationId": "o8", "expectedTick": 8,
                       "width": 640, "height": 360, "fov": 70}}]
        sources = {key: {s: 0 for s in ("publicMembers", "personalMembers", "unknownMembers")} for key in ("generated", "rawContacts")}
        self.boundaries = [{"tick": tick, "events": [], "contacts": [], "inArena": True, "player": create["initial"],
                            "input": {"forward":0,"right":0,"up":0,"sprint":False,"yawRate":0,"pitchRate":0},
                            "sources": sources, "liveMembers": 0, "localArea": {"firstExitTick": None}} for tick in range(9)]
        self.write_lines("boundaries.jsonl", self.boundaries)
        for name in ("inputs.jsonl", "events.jsonl", "states.jsonl"):
            self.write_lines(name, [{"tick": tick} for tick in range(9)])
        self.write_lines("provenance.jsonl", self.audit)
        self.projection = [{"tick": tick, "projection": {"members": []}} for tick in range(9)]
        self.write_chunk("projection/00000000.json.gz", self.projection)
        self.save_manifest()

    def write_file(self, name, data):
        path = self.run / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        files = self.manifest["evidence"]["files"]
        files[:] = [f for f in files if f["file"] != name]
        files.append({"file": name, "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()})

    def write_lines(self, name, rows):
        self.write_file(name, ("".join(json.dumps(row) + "\n" for row in rows)).encode("utf-8"))

    def write_chunk(self, name, frames):
        self.write_file(name, gzip.compress(json.dumps({"frames": frames}).encode("utf-8")))
        self.manifest["evidence"]["chunks"].append({"file": name, "from": frames[0]["tick"], "until": frames[-1]["tick"], "count": len(frames)})

    def save_manifest(self):
        (self.run / "manifest.json").write_text(json.dumps(self.manifest), encoding="utf-8")

    def audit_run(self):
        self.save_manifest()
        return report.audit_run(self.run, self.row, self.plan, self.receipt)

    def build(self):
        self.save_manifest()
        with patch.object(report, "BASE", self.base):
            return report.build_report(self.plan, self.batch, {"batchId": self.batch, "planHash": "p", "rows": [self.receipt]})

    def test_moving_center_and_personal_contact_indices_are_preserved(self):
        b = self.boundaries[1]
        self.assertTrue(report.opportunity(b, self.manifest["scenario"], self.rules["outputOpportunity"]))
        b["bossPose"] = {"frame": {"origin": {"x": 0, "y": 80, "z": 22}}}
        self.assertFalse(report.opportunity(b, self.manifest["scenario"], self.rules["outputOpportunity"]))
        b["companions"] = [{"id": "peer"}]
        b["contacts"] = [{"kind":"CONTACT", "player": p} for p in ("peer", "main")]
        self.assertEqual([(b, 1, b["contacts"][1])], list(report.primary_contacts(self.boundaries)))

    def test_complete_smoke_is_evidence_complete_but_not_an_escape_candidate(self):
        result = self.audit_run()
        self.assertEqual("COMPLETED", result["completion"])
        self.assertFalse(result["inArenaEscapeCandidate"])
        self.assertEqual(8, result["outputOpportunity"]["denominatorTicks"])
        self.assertEqual([0, 8], result["readability"]["sampleTicks"])

    def test_missing_runs_directory_stays_in_the_denominator(self):
        with patch.object(report, "BASE", self.base / "not-created"):
            result = report.build_report(self.plan, self.batch)
        self.assertEqual({"planned": 1, "completed": 0, "invalid": 0, "incomplete": 0, "missing": 1}, result["denominator"])

    def test_missing_and_duplicate_attempts_are_not_hidden(self):
        missing = copy.deepcopy(self.row)
        missing["id"] = "not-executed"
        self.plan["rows"].append(missing)
        self.assertEqual(1, self.build()["denominator"]["missing"])
        import shutil
        shutil.copytree(self.run, self.run.with_name("duplicate"))
        result = self.build()
        self.assertEqual(1, result["denominator"]["invalid"])
        self.assertEqual(["duplicate-attempts"], result["rows"][0]["reasons"])

    def test_unknown_completion_does_not_silently_shrink_denominator(self):
        with self.assertRaisesRegex(ValueError, "UNKNOWN_COMPLETION"):
            report.denominators([{"completion": "PASSED"}])

    def test_missing_and_corrupt_files_keep_different_failure_categories(self):
        path = self.run / "inputs.jsonl"
        data = path.read_bytes()
        path.unlink()
        self.assertEqual("INCOMPLETE", self.build()["rows"][0]["completion"])
        path.write_bytes(data + b" ")
        self.assertEqual("INVALID", self.build()["rows"][0]["completion"])

    def test_core_stream_tick_gap_is_incomplete_even_when_counts_match(self):
        self.write_lines("states.jsonl", [{"tick": 0}] * 9)
        self.assertEqual("INCOMPLETE", self.build()["rows"][0]["completion"])

    def test_projection_index_must_cover_start_end_and_every_boundary(self):
        chunks = copy.deepcopy(self.manifest["evidence"]["chunks"])
        for changed in ([], [{**chunks[0], "from": 1}], [{**chunks[0], "until": 7}], chunks * 2):
            with self.subTest(chunks=changed):
                self.manifest["evidence"]["chunks"] = changed
                self.assertEqual("INCOMPLETE", self.build()["rows"][0]["completion"])

    def test_cursor_mismatch_cannot_pass_as_complete(self):
        self.manifest["evidence"]["cursor"]["projections"] = 8
        self.assertEqual("INCOMPLETE", self.build()["rows"][0]["completion"])

    def test_wrong_or_missing_strategy_cannot_claim_a_planned_case(self):
        self.audit[2]["strategy"] = {**self.row["strategy"], "kind": "straight"}
        self.write_lines("provenance.jsonl", self.audit)
        self.assertIn("strategy-differs-from-frozen-plan", self.audit_run()["reasons"])
        self.audit[2]["strategy"] = self.row["strategy"]
        self.audit[2]["tick"] = 1
        self.write_lines("provenance.jsonl", self.audit)
        self.assertIn("missing-or-unexpected-strategy-decisions", self.audit_run()["reasons"])

    def test_unbound_observation_and_wrong_viewport_are_invalid(self):
        self.audit[2]["observationId"] = "foreign"
        self.audit[1]["frame"]["width"] = 1280
        self.write_lines("provenance.jsonl", self.audit)
        result = self.audit_run()
        self.assertEqual("INVALID", result["completion"])
        self.assertIn("strategy-observation-frame-mismatch", result["reasons"])
        self.assertIn("viewport-differs-from-frozen-plan", result["reasons"])

    def test_resimulation_receipt_is_required_and_bound_to_case_and_prefix(self):
        for key, value in (("id", "other"), ("runId", "other"), ("codeHash", "old"), ("endTick", 7), ("deadlineTick", 9)):
            original = self.receipt[key]
            self.receipt[key] = value
            self.assertEqual("INVALID", self.audit_run()["completion"])
            self.receipt[key] = original
        self.receipt["verification"]["verifiedTicks"] = 8
        self.assertEqual("INCOMPLETE", self.audit_run()["completion"])

    def test_safety_cancel_and_unknown_rejection_require_review(self):
        for rejects in ({"clearance": 1}, {"replace-clearance": 1}, {"unknown-new-runtime-reason": 1}):
            result = report.review(10, rejects, self.rules)
            self.assertEqual("REVIEW", result["status"])
            self.assertIn("route-safety", result["affectedMetrics"])
        self.assertEqual("MEASURED", report.review(100, {"clearance": 1}, self.rules)["status"])

    def test_runtime_budget_and_unsealed_prefix_never_mean_success(self):
        for reason in self.rules["invalidRejections"]:
            self.assertEqual("INVALID", report.validity("CLOSED", True, 8, 8, {"replace-" + reason: 1}, self.rules)[0])
        self.assertEqual("INCOMPLETE", report.validity("CLOSED", False, 8, 8, {}, self.rules)[0])
        self.assertEqual("INCOMPLETE", report.validity("CLOSED", True, 7, 8, {}, self.rules)[0])

    def test_actual_lifetime_tail_and_local_exit_limit_escape_claims(self):
        self.row["suite"] = "STANDARD"
        self.assertTrue(self.audit_run()["inArenaEscapeCandidate"])
        self.projection[1]["projection"]["members"] = [{"life": 4, "age": 0}]
        self.manifest["evidence"]["chunks"].clear()
        self.write_chunk("projection/00000000.json.gz", self.projection)
        result = self.audit_run()
        self.assertEqual("INCOMPLETE", result["completion"])
        self.assertFalse(result["inArenaEscapeCandidate"])

    def test_first_observed_uses_actual_sampling_interval_and_rejects_unbound_samples(self):
        advice = {"kind": "STRATEGY_ADVICE", "tick": 8, "perception": {"current": {"tick": 8, "frameId": "f8",
                  "primitives": [{"token": "visible", "kind": "body"}, {"token": "", "kind": "beam-warning"}]}}}
        result = report.sampled_exposure(self.audit + [advice])
        self.assertEqual([0, 8], result["firstObserved"][0]["samplingInterval"])
        self.assertEqual(8, result["firstSampledWarningTick"])
        advice["perception"]["current"]["frameId"] = "foreign"
        with self.assertRaisesRegex(ValueError, "UNBOUND_PERCEPTION_SAMPLE"):
            report.sampled_exposure(self.audit + [advice])

    def test_markdown_preserves_suite_denominators_and_invalid_reasons(self):
        self.receipt["completion"] = "INCOMPLETE"
        self.receipt["reason"] = "render-failed"
        text = report.markdown(self.build())
        self.assertIn("smoke：计划 1", text)
        self.assertIn("起点/相位复核：计划 0", text)
        self.assertIn("render-failed", text)
        self.assertNotIn("None", text)

    def test_incomplete_evidence_marks_all_affected_metrics_and_never_claims_escape(self):
        self.manifest["completeReplay"] = False
        result = self.audit_run()
        self.assertEqual("INCOMPLETE", result["completion"])
        self.assertEqual(list(report.METRICS), result["affectedMetrics"])
        self.assertFalse(result["inArenaEscapeCandidate"])

    def test_review_keeps_execution_denominator_but_removes_safety_claim(self):
        self.row["suite"] = "STANDARD"
        self.boundaries[1]["events"] = [{"kind": "REJECT", "reason": "clearance"}]
        self.write_lines("boundaries.jsonl", self.boundaries)
        result = self.audit_run()
        self.assertEqual("COMPLETED", result["completion"])
        self.assertEqual("REVIEW", result["safety"]["status"])
        self.assertEqual(["escape", "forcing", "route-safety"], result["affectedMetrics"])
        self.assertFalse(result["inArenaEscapeCandidate"])

    def test_local_exit_and_arena_exit_are_independent_failures_of_route_scope(self):
        self.row["suite"] = "STANDARD"
        self.row["strategy"]["kind"] = "local_2m"
        # The strategy object in the advice is the same resolved frozen config.
        self.write_lines("provenance.jsonl", self.audit)
        self.boundaries[-1]["localArea"] = {"firstExitTick": 5}
        self.write_lines("boundaries.jsonl", self.boundaries)
        result = self.audit_run()
        self.assertEqual(0, result["outOfArenaTicks"])
        self.assertFalse(result["inArenaEscapeCandidate"])
        self.boundaries[-1]["localArea"] = {"firstExitTick": None}
        self.boundaries[-1]["inArena"] = False
        self.write_lines("boundaries.jsonl", self.boundaries)
        self.assertFalse(self.audit_run()["inArenaEscapeCandidate"])

    def test_wrong_scope_or_unfinished_verification_cannot_count_as_verified(self):
        for key, value in (("scope", "PROJECTION_ONLY"), ("done", False), ("totalTicks", 8)):
            original = self.receipt["verification"][key]
            self.receipt["verification"][key] = value
            self.assertEqual("INCOMPLETE", self.audit_run()["completion"])
            self.receipt["verification"][key] = original

    def test_attempted_run_with_missing_binding_is_incomplete_instead_of_not_executed(self):
        (self.run / "provenance.jsonl").unlink()
        result = self.build()
        self.assertEqual(1, result["denominator"]["incomplete"])
        self.assertEqual(0, result["denominator"]["missing"])
        self.assertEqual(["missing-matrix-journal-binding"], result["rows"][0]["reasons"])

    def test_duplicate_case_receipts_are_invalid_even_with_different_run_ids(self):
        other = {**self.receipt, "runId": "different-run"}
        with patch.object(report, "BASE", self.base):
            result = report.build_report(self.plan, self.batch,
                    {"batchId": self.batch, "planHash": "p", "rows": [self.receipt, other]})
        self.assertEqual(["duplicate-case-receipts"], result["rows"][0]["reasons"])

    def test_wrong_batch_and_duplicate_run_receipts_are_rejected(self):
        with patch.object(report, "BASE", self.base):
            for receipts in ({"batchId": "foreign", "planHash": "p"},
                             {"batchId": self.batch, "planHash": "p", "rows": [self.receipt] * 2}):
                with self.assertRaises(ValueError):
                    report.build_report(self.plan, self.batch, receipts)

    def test_browser_failure_reason_survives_an_already_incomplete_prefix(self):
        self.manifest["completeReplay"] = False
        self.receipt["completion"] = "INCOMPLETE"
        self.receipt["reason"] = "CONTROLLER_OBSERVATION_BUDGET"
        result = self.audit_run()
        self.assertEqual("INCOMPLETE", result["completion"])
        self.assertIn("CONTROLLER_OBSERVATION_BUDGET", result["reasons"])

    def test_unknown_status_and_live_prefix_are_not_complete(self):
        self.assertEqual("INVALID", report.validity("NOT_A_NATIVE_STATUS", True, 8, 8, {}, self.rules)[0])
        for status in ("ACTIVE", "PAUSED", "FIRST_CONTACT"):
            self.assertEqual("INCOMPLETE", report.validity(status, True, 8, 8, {}, self.rules)[0])

    def test_malformed_manifest_or_receipt_keeps_the_case_in_the_denominator(self):
        self.receipt["verification"] = "not-a-verification-result"
        self.assertEqual("INCOMPLETE", self.audit_run()["completion"])
        self.manifest["scenario"] = []
        result = self.build()
        self.assertEqual(1, result["denominator"]["invalid"])

    def test_malformed_binding_header_does_not_abort_other_cases(self):
        for header in ([], {"kind": "MATRIX_CASE", "binding": []}, {"kind": "MATRIX_CASE", "binding": {"batchId": self.batch, "caseId": []}}):
            self.write_lines("provenance.jsonl", [header])
            self.assertEqual(1, self.build()["denominator"]["incomplete"])

    @staticmethod
    def margin(value=.5):
        return {"version":1,"model":"NARROW_PHASE_RADIUS_SLACK_V1","evaluatedPairs":1,"evaluatedSegments":1,"unresolvedMembers":0,
                "minimum":{"member":{"group":1,"batch":0,"index":0},"player":"one","profile":"PROJECTILE",
                "radius":.25,"distance":value+.25,"margin":value,"targetBox":{},"segments":[{"from":{},"until":{}}]}}

    def test_six_sections_keep_evidence_context_and_no_composite_score(self):
        result = self.build()
        self.assertEqual(set(report.METRICS), set(result["rows"][0]["sections"]))
        for key in report.METRICS:
            section = result["rows"][0]["sections"][key]
            self.assertEqual("VISIBLE_ASSIST", section["role"])
            self.assertEqual("CALIBRATED_OPEN_AIR_V1", section["calibration"])
            self.assertEqual(8, section["completedTicks"])
            self.assertIn("boundaries", section["evidence"])
            self.assertEqual(result["denominator"], result["sections"][key]["executionDenominator"])
        self.assertNotIn("overallScore", json.dumps(result))

    def test_legacy_margin_is_unrecorded_without_relabeling_the_original_execution(self):
        result = self.audit_run()
        self.assertEqual("COMPLETED", result["completion"])
        margin = result["sections"]["route-safety"]["narrowPhaseMargin"]
        self.assertEqual("UNRECORDED", margin["status"])
        self.assertEqual(8, margin["unrecordedTicks"])
        self.assertIsNone(margin["minimum"])

    def test_margin_minimum_keeps_authority_witness_and_actual_tick(self):
        for boundary in self.boundaries[1:]:
            boundary["routeMargin"] = self.margin()
        self.boundaries[5]["routeMargin"] = self.margin(-.1)
        self.write_lines("boundaries.jsonl", self.boundaries)
        margin = self.audit_run()["sections"]["route-safety"]["narrowPhaseMargin"]
        self.assertEqual("MEASURED", margin["status"])
        self.assertEqual(5, margin["minimum"]["tick"])
        self.assertEqual(-.1, margin["minimum"]["margin"])
        self.assertEqual(.25, margin["minimum"]["radius"])
        self.assertEqual(8, margin["measuredTicks"])

    def test_partial_and_unresolved_margin_do_not_create_a_complete_measurement(self):
        for boundary in self.boundaries[1:]:
            boundary["routeMargin"] = self.margin()
        self.boundaries[4]["routeMargin"] = None
        self.write_lines("boundaries.jsonl", self.boundaries)
        self.assertEqual("INCOMPLETE", self.audit_run()["sections"]["route-safety"]["measurementStatus"])
        self.boundaries[4]["routeMargin"] = {**self.margin(), "unresolvedMembers":1}
        self.write_lines("boundaries.jsonl", self.boundaries)
        self.assertEqual("INVALID", self.audit_run()["completion"])

    def test_empty_damaging_boundaries_have_no_fictitious_infinite_margin(self):
        for b in self.boundaries[1:]:
            b["routeMargin"] = {"version":1,"model":"NARROW_PHASE_RADIUS_SLACK_V1","evaluatedPairs":0,"evaluatedSegments":0,"unresolvedMembers":0,"minimum":None}
        self.write_lines("boundaries.jsonl", self.boundaries)
        margin = self.audit_run()["sections"]["route-safety"]["narrowPhaseMargin"]
        self.assertEqual("NO_THREAT_SAMPLES", margin["status"])
        self.assertIsNone(margin["minimum"])

    def test_bad_margin_model_and_nonfinite_or_inconsistent_values_are_invalid(self):
        for change in ({"model":"visual-radius"}, {"minimum":{**self.margin()["minimum"],"margin":float("nan")}},
                       {"minimum":{**self.margin()["minimum"],"distance":99}}):
            self.boundaries[1]["routeMargin"] = {**self.margin(), **change}
            self.write_lines("boundaries.jsonl", self.boundaries)
            self.assertEqual(1, self.build()["denominator"]["invalid"])

    def test_authority_origin_density_uses_body_center_and_includes_hidden_members(self):
        self.projection[5]["projection"]["members"] = [
            {"life":1,"age":0,"damaging":True,"sample":[5,0,80.9,14]},
            {"life":1,"age":0,"damaging":False,"visible":False,"sample":[5,0,80.9,14]},
            {"life":1,"age":0,"damaging":True,"sample":[5,0,80.9,47]}]
        self.manifest["evidence"]["chunks"].clear()
        self.write_chunk("projection/00000000.json.gz", self.projection)
        near = self.audit_run()["sections"]["budget"]["nearDomain"]
        self.assertEqual(32, near["radius"])
        self.assertEqual({"tick":5,"count":2}, {k:near["peak"][k] for k in ("tick","count")})
        self.assertEqual(1, near["damagingPeak"]["count"])

    def test_source_birth_counts_are_distinct_from_commit_event_count(self):
        self.boundaries[3]["sources"] = copy.deepcopy(self.boundaries[3]["sources"])
        self.boundaries[3]["sources"]["generated"]["publicMembers"] = 10
        self.boundaries[3]["events"] = [{"kind":"COMMIT","members":[1,2]}]
        self.write_lines("boundaries.jsonl", self.boundaries)
        budget = self.audit_run()["sections"]["budget"]
        self.assertEqual(10, budget["generatedMembers"])
        self.assertEqual(1, budget["committedBatchEvents"])
        self.assertEqual(10, budget["birthPeak"]["count"])

    def test_actual_motion_and_input_changes_link_back_to_completed_boundaries(self):
        for b in self.boundaries[3:]:
            b["player"] = copy.deepcopy(b["player"])
            b["player"]["feet"]["x"] = b["tick"]-2
            b["input"] = {**b["input"],"right":1}
        self.write_lines("boundaries.jsonl", self.boundaries)
        route = self.audit_run()["sections"]["route-safety"]["trajectory"]
        self.assertEqual(3, route["firstDisplacementTick"])
        self.assertEqual(6, route["distanceTravelled"])
        self.assertEqual([3], [x["tick"] for x in route["inputChanges"]])

    def test_first_contact_has_an_exact_investigation_link_and_episode_sampling(self):
        member = {"group":1,"batch":2,"index":3}
        token = hashlib.sha256(json.dumps(member,sort_keys=True,separators=(",",":")).encode()).hexdigest()[:24]
        self.boundaries[8]["contacts"] = [{"kind":"CONTACT","tick":8,"episode":1,"member":member,"player":"one"}]*2
        self.audit[2]["perception"] = {"current":{"tick":0,"frameId":"f0","primitives":[{"token":token,"kind":"body"}]}}
        self.write_lines("boundaries.jsonl",self.boundaries)
        self.write_lines("provenance.jsonl",self.audit)
        sections = self.audit_run()["sections"]
        self.assertIn("contact=c8-0",sections["escape"]["firstContact"]["replay"])
        self.assertEqual(1,len(sections["readability"]["contacts"]))
        self.assertEqual(8,sections["readability"]["contacts"][0]["observedLeadTicks"])
        self.assertIsNone(sections["readability"]["contacts"][0]["warningLeadTicks"])

    def test_independent_review_rejects_foreign_images_without_changing_geometric_results(self):
        from danmaku_playtest_sections import attach_review
        result = self.build()
        review = {"version":1,"batchId":self.batch,"planHash":"p","entries":[{"title":"frame","reviewer":"human","method":"RECORDED_PNG_REVIEW",
                  "theme":"theme","identity":"identity","composition":"composition","followUp":"next","evidence":[{"runId":"foreign"}]}]}
        attach_review(result,review)
        self.assertEqual("INVALID",result["aestheticReview"]["status"])
        self.assertEqual(1,result["denominator"]["completed"])

    def test_markdown_renders_all_sections_even_for_missing_runs(self):
        with patch.object(report,"BASE",self.base/"absent"):
            result = report.build_report(self.plan,self.batch)
        rendered = report.markdown(result)
        for title in ("逃课","逼位","路线净距","可读性","真实生成","域内参与","独立审美"):
            self.assertIn(title,rendered)

    def test_single_smoke_keeps_scope_and_requires_a_matching_resimulation_receipt(self):
        result = report.single_report(self.run,8,self.receipt)
        self.assertEqual("DIAGNOSTIC_MEASUREMENT_SMOKE",result["scope"])
        self.assertEqual(1,result["denominator"]["completed"])
        self.assertFalse(result["rows"][0]["inArenaEscapeCandidate"])
        self.assertIsNone(result["rows"][0]["crossCycleResidentPeak"])
        self.assertEqual(1,report.single_report(self.run,8)["denominator"]["incomplete"])

    def test_semantically_inconsistent_duplicate_core_streams_are_invalid(self):
        self.write_lines("inputs.jsonl",[{"tick":t,"input":{}} for t in range(9)])
        self.assertEqual(1,self.build()["denominator"]["invalid"])

    def test_valid_aesthetic_attachment_is_independent_and_references_only_indexed_images(self):
        from danmaku_playtest_sections import attach_review
        result = self.build()
        image = {"runId":self.run.name,"frameId":"f0","captureHash":"a"*64,"tick":0}
        result["rows"][0]["sections"]["readability"]["images"] = [image]
        review = {"version":1,"batchId":self.batch,"planHash":"p","entries":[{"title":"frame","reviewer":"human","method":"RECORDED_PNG_REVIEW",
                  "theme":"theme","identity":"identity","composition":"composition","followUp":"next","evidence":[image]}]}
        attach_review(result,review)
        self.assertEqual("REVIEWED_SAMPLED_FRAMES",result["aestheticReview"]["status"])
        self.assertEqual(1,result["denominator"]["completed"])
        self.assertIn("独立审美评审",report.markdown(result))
        review["planHash"] = "foreign"
        attach_review(result,review)
        self.assertEqual("INVALID",result["aestheticReview"]["status"])
        self.assertEqual(1,result["denominator"]["completed"])

    def test_cli_rejects_output_inside_original_runs_before_writing(self):
        run_id = "00000000-0000-0000-0000-000000000002"
        with patch.object(report,"BASE",self.base), patch.object(sys,"argv",["report","--run",run_id,"--ticks","8","--out",str(self.base/"runs"/run_id)]), redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit):
                report.main()
        self.assertFalse((self.base/"runs"/run_id/"report.json").exists())

    def test_cli_rejects_overwriting_an_existing_report(self):
        target = self.base/"summary"
        target.mkdir()
        (target/"report.json").write_text("protected",encoding="utf-8")
        with patch.object(report,"BASE",self.base), patch.object(sys,"argv",["report","--run","00000000-0000-0000-0000-000000000002","--ticks","8","--out",str(target)]), redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit):
                report.main()
        self.assertEqual("protected",(target/"report.json").read_text(encoding="utf-8"))

    def test_report_schema_requires_sections_context_and_separate_review_axis(self):
        try:
            import jsonschema
        except ImportError:
            self.skipTest("Optional JSON Schema checks need jsonschema")
        schema = report.read_json(report.ROOT/"tools/data/danmaku_playtest_report.schema.json")
        jsonschema.Draft202012Validator.check_schema(schema)
        validator = jsonschema.Draft202012Validator(schema)
        value = self.build()
        validator.validate(value)
        del value["rows"][0]["sections"]["route-safety"]
        with self.assertRaises(jsonschema.ValidationError):
            validator.validate(value)
        value = self.build()
        value["overallScore"] = 100
        with self.assertRaises(jsonschema.ValidationError):
            validator.validate(value)

    def test_report_schema_supports_explicit_missing_and_invalid_samples(self):
        try:
            import jsonschema
        except ImportError:
            self.skipTest("Optional JSON Schema checks need jsonschema")
        schema = report.read_json(report.ROOT/"tools/data/danmaku_playtest_report.schema.json")
        with patch.object(report,"BASE",self.base/"absent"):
            missing = report.build_report(self.plan,self.batch)
        jsonschema.validate(missing,schema)
        self.manifest["completeReplay"] = False
        jsonschema.validate(self.build(),schema)


if __name__ == "__main__":
    unittest.main()

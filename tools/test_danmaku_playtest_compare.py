"""Pairing contracts use checksum-indexed journals and keep every planned comparison."""
import copy
import hashlib
import io
import json
import shutil
from pathlib import Path
import sys
import unittest
from contextlib import redirect_stderr
from unittest.mock import patch

sys.dont_write_bytecode = True
import danmaku_playtest_compare as compare
import test_danmaku_playtest_matrix_report as fixtures


class CompareTest(unittest.TestCase):
    def setUp(self):
        self.fixture = fixtures.MatrixReportTest()
        self.fixture.setUp()
        self.addCleanup(self.fixture.doCleanups)
        f = self.fixture
        new = f.run.with_name("00000000-0000-0000-0000-000000000001")
        shutil.copytree(f.run, new)
        f.run = new
        f.batch = "00000000-0000-0000-0000-000000000099"
        f.binding["batchId"] = f.batch
        f.receipt["runId"] = new.name
        f.plan["evaluationHash"] = compare.digest(f.rules)
        f.binding["evaluationHash"] = f.plan["evaluationHash"]
        f.write_lines("provenance.jsonl", f.audit)
        f.manifest.update(version=1, runtimeVersion="test-runtime", schemaHash="schema")
        f.write_file("scenario.json", json.dumps(f.manifest["scenario"]).encode())
        self.base = f.base
        self.path = self.base / "report.json"
        self.path.write_text(json.dumps(f.build()), encoding="utf-8")
        self.ref = {"report": str(self.path), "case": f.row["id"]}
        self.addCleanup(patch.stopall)
        patch.object(compare, "BASE", self.base).start()
        self.left = compare.load_sample(self.ref)
        self.right = copy.deepcopy(self.left)
        self.right["row"]["runId"] = "00000000-0000-0000-0000-000000000002"

    def result(self, mode="FIXED_INPUT_REGRESSION"):
        return compare.compare_pair(self.left, self.right, mode, "pair")

    def plan(self, pairs=None, mode="FIXED_INPUT_REGRESSION"):
        return {"version": 1, "mode": mode, "pairs": pairs or [{"id": "pair", "left": self.ref, "right": self.ref}]}

    @staticmethod
    def context(runtime="runtime", seed="PROGRAM_DEFINITION_EMBEDDED_V1"):
        return {"version": 1, "runtimeHash": runtime, "runtimeScope": "NATIVE_SOURCES_EXCLUDING_CONTENT_V1",
                "seedSemantics": seed, "evaluationRulesHash": "rules"}

    def contexts(self):
        for value in (self.left, self.right):
            value["conditions"]["comparisonContext"] = self.context()

    def test_identical_fixed_inputs_and_independent_runs_are_paired(self):
        result = self.result()
        self.assertEqual("PAIRED", result["status"])
        self.assertEqual("IDENTICAL", result["fixedInputResult"])
        self.assertEqual("FIXED_INPUT_CONTENT_REGRESSION", result["attribution"])

    def test_card_version_is_the_intended_variable_with_an_independent_runtime_fingerprint(self):
        self.contexts()
        self.right["conditions"].update(programHash="card-b", codeHash="native-with-card-b")
        self.assertEqual("PAIRED", self.result()["status"])
        self.assertIn("programHash", [x["field"] for x in self.result()["expectedVariables"]])

    def test_legacy_source_change_and_unrecorded_random_semantics_are_unpaired(self):
        self.right["conditions"].update(programHash="card-b", codeHash="other-native")
        result = self.result()
        self.assertEqual("UNPAIRED", result["status"])
        self.assertEqual("DESCRIPTIVE_ONLY", result["attribution"])
        self.assertIn("legacySeedSemantics", [x["field"] for x in result["differences"]])

    def test_every_scenario_field_including_motion_reaction_initial_pose_and_future_fields_is_checked(self):
        for field, value in (("motion", {}), ("evaluation", {}), ("role", "DIAGNOSTIC"), ("initial", {}),
                             ("boss", {}), ("obstacles", [{}]), ("groundTop", 10), ("maxTicks", 100),
                             ("seed", 9), ("players", [{"id": "another-player"}]), ("bossPath", {"kind": "orbit"})):
            with self.subTest(field=field):
                self.right = copy.deepcopy(self.left)
                self.right["conditions"]["scenario"][field] = value
                result = self.result()
                self.assertEqual("UNPAIRED", result["status"])
                self.assertIn("scenario", [x["field"] for x in result["differences"]])

    def test_viewport_prior_deadline_and_protocol_are_pairing_conditions(self):
        for field in ("viewport", "priorKnowledge", "deadlineTick", "schemaHash", "runtimeVersion", "protocolVersion", "renderingNotCovered"):
            with self.subTest(field=field):
                self.right = copy.deepcopy(self.left)
                self.right["conditions"][field] = "changed"
                self.assertEqual("UNPAIRED", self.result()["status"])

    def test_runtime_seed_or_evaluation_rule_changes_prevent_attribution(self):
        for field in self.context():
            with self.subTest(field=field):
                self.contexts()
                self.right["conditions"]["comparisonContext"][field] = "changed"
                self.assertEqual("UNPAIRED", self.result()["status"])

    def test_fixed_input_regression_names_the_first_different_input(self):
        self.right["boundaries"][5]["input"]["right"] = 1
        result = self.result()
        self.assertEqual("UNPAIRED", result["status"])
        self.assertIn("inputs[5].input.right", result["differences"][0]["firstDifference"])
        self.assertIsNone(result["fixedInputResult"])

    def test_joint_fixed_input_regression_detects_a_changed_companion(self):
        for sample in (self.left, self.right):
            sample["boundaries"][5]["companions"] = [{"input": {"right": 0}}]
        self.right["boundaries"][5]["companions"][0]["input"]["right"] = 1
        result = self.result()
        self.assertEqual("UNPAIRED", result["status"])
        self.assertIn("inputs[5].companions[0].right", result["differences"][0]["firstDifference"])

    def test_fixed_same_inputs_report_first_changed_native_outcome(self):
        self.right["boundaries"][5]["liveMembers"] = 1
        result = self.result()
        self.assertEqual("PAIRED", result["status"])
        self.assertEqual("DIFFERENT", result["fixedInputResult"])
        self.assertEqual({"leftTick": 5, "rightTick": 5, "field": "boundary.liveMembers"}, result["firstBoundaryDifference"])

    def test_equal_boundaries_do_not_hide_changed_projection_or_state(self):
        for field in ("projectionHash", "state"):
            with self.subTest(field=field):
                self.right = copy.deepcopy(self.left)
                self.right["coreFrames"][3][field] = "changed"
                result = self.result()
                self.assertEqual("DIFFERENT", result["fixedInputResult"])
                self.assertEqual(3, result["firstBoundaryDifference"]["leftTick"])

    def test_adaptive_version_comparison_allows_different_legal_effective_actions(self):
        self.contexts()
        self.right["conditions"]["programHash"] = "card-b"
        self.right["boundaries"][5]["input"]["right"] = 1
        self.assertEqual("PAIRED", self.result("ADAPTIVE_VERSION")["status"])
        self.assertIsNone(self.result("ADAPTIVE_VERSION")["fixedInputResult"])
        self.right["conditions"]["strategy"]["kind"] = "different-controller"
        self.assertEqual("UNPAIRED", self.result("ADAPTIVE_VERSION")["status"])

    def test_reading_benefit_preserves_role_program_and_all_common_strategy_parameters(self):
        self.right["conditions"]["strategy"]["kind"] = "visible_reactive"
        self.right["boundaries"][5]["input"]["right"] = 1
        self.assertEqual("PAIRED", self.result("READING_BENEFIT")["status"])
        self.right["conditions"]["scenario"]["role"] = "DIAGNOSTIC"
        self.assertEqual("UNPAIRED", self.result("READING_BENEFIT")["status"])
        self.right["conditions"]["scenario"]["role"] = "VISIBLE_ASSIST"
        self.right["conditions"]["programHash"] = "other-card"
        self.assertEqual("UNPAIRED", self.result("READING_BENEFIT")["status"])

    def test_personal_label_filtering_is_a_nonpaired_diagnostic_stratum(self):
        self.left["conditions"]["strategy"]["kind"] = "personal_only"
        self.right["conditions"]["strategy"]["kind"] = "visible_reactive"
        self.assertEqual("UNPAIRED", self.result("READING_BENEFIT")["status"])

    def test_review_invalid_and_incomplete_retain_raw_deltas_without_design_attribution(self):
        self.right["row"]["contactTicks"] = 2
        for status in ("INVALID", "INCOMPLETE"):
            self.right["row"]["completion"] = status
            result = self.result()
            self.assertEqual(status, result["status"])
            self.assertEqual("DESCRIPTIVE_ONLY", result["attribution"])
            self.assertEqual(2, result["deltas"]["contactTicks"]["delta"])
        self.right["row"]["completion"] = "COMPLETED"
        self.right["row"]["safety"]["status"] = "REVIEW"
        self.assertEqual("REVIEW", self.result()["status"])

    def test_censored_contacts_and_unrecorded_margins_are_not_replaced_by_zero(self):
        result = self.result()
        self.assertIsNone(result["deltas"]["minimumMargin"]["delta"])
        self.assertEqual("UNRECORDED", result["leftMetrics"]["minimumMarginStatus"])
        self.assertTrue(result["leftMetrics"]["firstContactCensored"])
        self.assertIsNone(result["deltas"]["firstContactTick"]["delta"])

    def test_window_start_and_complete_parent_checkpoint_chain_must_match(self):
        self.contexts()
        for item in (self.left, self.right):
            item["conditions"].update(startTick=4, priorKnowledge="REVIEW_CORRECTION", parent={"run": "p", "checkpoint": "c", "checkpointHash": "h", "tick": 4})
        self.assertEqual("PAIRED", self.result("FORK_CORRECTION")["status"])
        self.right["conditions"]["parent"]["checkpointHash"] = "other"
        self.assertEqual("UNPAIRED", self.result("FORK_CORRECTION")["status"])
        self.right["conditions"]["parent"] = None
        self.assertEqual("UNPAIRED", self.result("FORK_CORRECTION")["status"])

    def test_report_metrics_are_recomputed_and_manifest_conditions_are_cross_checked(self):
        source = json.loads(self.path.read_text(encoding="utf-8"))
        source["rows"][0]["contactTicks"] = 99
        self.path.write_text(json.dumps(source), encoding="utf-8")
        self.assertEqual(0, compare.load_sample(self.ref)["row"]["contactTicks"])
        source["rows"][0]["conditions"]["codeHash"] = "wrong"
        self.path.write_text(json.dumps(source), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "REPORT_CONDITIONS_MISMATCH"):
            compare.load_sample(self.ref)

    def test_missing_resimulation_is_incomplete_even_if_source_report_says_complete(self):
        source = json.loads(self.path.read_text(encoding="utf-8"))
        source["rows"][0]["verification"] = None
        self.path.write_text(json.dumps(source), encoding="utf-8")
        self.assertEqual("INCOMPLETE", compare.load_sample(self.ref)["row"]["completion"])

    def test_self_comparisons_and_duplicate_pairs_do_not_inflate_sample_count(self):
        with patch.object(compare, "load_sample", return_value=self.left):
            result = compare.compare_plan(self.plan())
            self.assertEqual(0, result["sampleCount"])
            self.assertEqual("DESCRIPTIVE_ONLY", result["rows"][0]["attribution"])
            pairs = self.plan()["pairs"]
            result = compare.compare_plan(self.plan([pairs[0], {**pairs[0], "id": "duplicate"}]))
            self.assertEqual(1, result["denominator"]["invalid"])
            self.assertEqual(2, result["denominator"]["planned"])

    def test_missing_and_corrupt_evidence_stay_in_the_planned_denominator(self):
        path = self.fixture.run / "inputs.jsonl"
        data = path.read_bytes()
        path.unlink()
        result = compare.compare_plan(self.plan())
        self.assertEqual(1, result["denominator"]["missing"])
        path.write_bytes(data + b" ")
        self.assertEqual(1, compare.compare_plan(self.plan())["denominator"]["invalid"])

    def test_summary_counts_censored_metrics_and_keeps_auditable_conditions_in_markdown(self):
        with patch.object(compare, "load_sample", side_effect=[self.left, self.right]):
            other = {**self.ref, "case": "other"}
            result = compare.compare_plan(self.plan([{"id": "pair", "left": self.ref, "right": other}]))
        self.assertEqual(1, result["sampleCount"])
        self.assertEqual(1, result["pairedDeltas"]["minimumMargin"]["missingOrCensoredSamples"])
        self.assertIn("FIXED_INPUT_REGRESSION", compare.markdown(result))
        self.assertNotIn("None", compare.markdown(result))

    def test_cli_preserves_existing_output_and_original_runs(self):
        plan = self.base / "plan.json"
        plan.write_text(json.dumps(self.plan()), encoding="utf-8")
        out = self.base / "out"
        out.mkdir()
        saved = out / "comparison.json"
        saved.write_text("protected", encoding="utf-8")
        for target in (out, self.fixture.run):
            with patch.object(sys, "argv", ["compare", "--plan", str(plan), "--out", str(target)]), redirect_stderr(io.StringIO()):
                with self.assertRaises(SystemExit):
                    compare.main()
        self.assertEqual("protected", saved.read_text(encoding="utf-8"))

    def test_schema_and_rules_are_checked(self):
        with patch.object(compare, "load_sample", return_value=self.left):
            value = compare.compare_plan(self.plan())
        import jsonschema
        schema = json.loads((compare.ROOT / "tools/data/danmaku_playtest_comparison.schema.json").read_text(encoding="utf-8"))
        jsonschema.Draft202012Validator.check_schema(schema)
        jsonschema.validate(value, schema)
        value["mode"] = "OVERALL_FUN_SCORE"
        with self.assertRaises(jsonschema.ValidationError):
            jsonschema.validate(value, schema)
        source = json.loads(self.path.read_text(encoding="utf-8"))
        source["evaluationHash"] = "changed"
        self.path.write_text(json.dumps(source), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "EVALUATION_RULES_MISMATCH"):
            compare.load_sample(self.ref)


if __name__ == "__main__":
    unittest.main()

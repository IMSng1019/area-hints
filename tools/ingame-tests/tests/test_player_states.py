import base64
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from run import execute_cases
from suite import Context, Scenario
from visual_profiles import DEFAULT_DISPLAYS, Display, METRICS, player_state_summary


class PlayerStateTest(unittest.TestCase):
    def test_returning_success_without_every_declared_outcome_fails(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            ctx = Context(None, root, lambda: None)
            ctx.requested_display = Display(1, 1, 1)
            ctx.call = lambda op, **fields: dict.fromkeys(METRICS, 1) if op == "ui" else True
            evidence = ctx.channel / "evidence"
            evidence.mkdir()
            def only_save(ctx):
                png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGNgYGAAAAAEAAH2FzhVAAAAAElFTkSuQmCC"
                (evidence / "saved.png").write_bytes(base64.b64decode(png))
                ctx.visual_evidence.update(screenshots=["saved.png"], checks=["结果已写入存档"])
                ctx.record_player_state("saved", "saved.png")
            case = Scenario("gui.book", "书本", only_save, visual=True, player_states=("saved", "cancelled"))
            rows = []
            execute_cases(ctx, [case], rows, root / "results.json")
            self.assertEqual(rows[0]["status"], "failed")
            self.assertIn("cancelled", rows[0]["detail"])
            self.assertEqual(rows[0]["player_states"], {"saved": "saved.png"})

    def test_unrelated_cases_and_screens_cannot_cover_missing_outcomes(self):
        first, other = DEFAULT_DISPLAYS[:2]
        case = Scenario("gui.book", "书本", None, visual=True, player_states=("saved", "cancelled"))
        profile = {"display": {"requested": first.key, "matched": True}, "cases": [
            {"id": case.id, "status": "failed", "display_verified": True,
             "player_states": {"saved": "first.png"}},
            {"id": "gui.different", "status": "passed", "display_verified": True,
             "player_states": {"cancelled": "other.png"}}]}
        summary = player_state_summary([case], [case], [first, other], [profile])
        self.assertEqual((summary["verified"], summary["expected"]), (1, 4))
        self.assertEqual(summary["by_display"][first.key][case.id]["unverified"], ["cancelled"])
        profile["cases"][0]["display_verified"] = False
        self.assertEqual(player_state_summary([case], [case], [first], [profile])["verified"], 0)
        self.assertEqual(player_state_summary([case], [], [first], [])["by_display"][first.key][case.id]["case_status"],
                         "not_selected")

    def test_states_require_unique_screenshots_from_the_active_case(self):
        with TemporaryDirectory() as tmp:
            ctx = Context(None, tmp, lambda: None)
            ctx.visual_evidence = {"screenshots": ["one.png", "two.png"]}
            with self.assertRaises(AssertionError):
                ctx.record_player_state("saved", "old.png")
            ctx.record_player_state("saved", "one.png")
            with self.assertRaises(AssertionError):
                ctx.record_player_state("cancelled", "one.png")
            with self.assertRaises(AssertionError):
                ctx.record_player_state("saved", "two.png")

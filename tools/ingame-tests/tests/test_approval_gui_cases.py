import sys
import unittest
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import approval_gui_cases as approval_gui


class ApprovalPlayerGuiTest(unittest.TestCase):
    def test_player_workflows_need_real_server_and_screens(self):
        cases = approval_gui.scenarios(SimpleNamespace(loader="fabric", mc="1.20.4"))
        states = [state for case in cases for state in case.player_states]
        self.assertEqual(len(states), len(set(states)))
        self.assertTrue(all(case.dedicated and case.visual for case in cases))
        self.assertIn("approval.personal-history", states)
        self.assertIn("approval.rejected", states)
        self.assertFalse(approval_gui.scenarios(SimpleNamespace(loader="forge", mc="1.7.10")))

    def test_decision_matches_this_revision_and_original_comment(self):
        old = {"id": "r1", "revision": 2}
        latest = dict(old, status="approved", revision=4, reviews=[
            {"result": "approved", "reviewerName": "Tester", "comment": "OK"}])
        self.assertTrue(approval_gui.decided(old, latest, "approved", "Tester", "OK"))
        for wrong in (dict(latest, id="other"), dict(latest, revision=2), dict(latest, status="pending"),
                      dict(latest, reviews=[dict(latest["reviews"][0], comment="old")])):
            self.assertFalse(approval_gui.decided(old, wrong, "approved", "Tester", "OK"))

    def test_review_history_is_read_in_page_order(self):
        pages = [["Reviewer: Tester", "hello"], ["there"]]
        self.assertTrue(approval_gui.contains_in_order(pages, ["Tester", "hello there"]))
        self.assertFalse(approval_gui.contains_in_order(pages, ["there", "hello"]))
        self.assertFalse(approval_gui.contains_in_order(pages, ["missing"]))

    def test_blank_solid_or_single_row_does_not_count_as_a_rendered_reply(self):
        ink = {"scaleX": 2, "scaleY": 2, "inkPixels": 92, "glyphRows": 13, "glyphColumns": 46, "maxRuns": 6}
        self.assertTrue(approval_gui.credible_ink(ink))
        for key, value in [("inkPixels", 0), ("glyphRows", 1), ("glyphColumns", 1), ("maxRuns", 1)]:
            self.assertFalse(approval_gui.credible_ink(dict(ink, **{key: value})))

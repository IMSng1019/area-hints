import sys
import unittest
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import classic_approval_gui as classic


class ClassicApprovalGuiTest(unittest.TestCase):
    def test_preview_must_show_the_requested_color_on_the_exact_domain(self):
        good = '[{"name":"QaTown","color":"#AB5428"}]'
        wrong = '[{"name":"QaTown","color":"#FFFFFF"},{"name":"Other","color":"#AB5428"}]'
        self.assertEqual(classic.preview_source([good, good], "QaTown", "#AB5428"), good)
        with self.assertRaises(AssertionError):
            classic.preview_source([wrong], "QaTown", "#AB5428")

    def test_new_request_must_be_the_players_new_color_change(self):
        old = dict(id="prior", subject="QaTown", operation="recolor", applicant="Tester", status="pending")
        row = dict(old, id="new")
        records = {"prior": old, "other": dict(row, id="other", applicant="Other"), "new": row}
        self.assertEqual(classic.pending_request({"prior"}, records, "QaTown", "Tester"), row)
        for change in (dict(status="approved"), dict(subject="Other"), dict(operation="rename")):
            self.assertIsNone(classic.pending_request({"prior"}, dict(records, new=dict(row, **change)),
                                                      "QaTown", "Tester"))

    def test_both_classic_menu_generations_have_real_player_outcomes(self):
        for mc in ("1.7.10", "1.8.9", "1.12.2", "1.14.4", "1.16.5"):
            cases = classic.scenarios(SimpleNamespace(loader="forge", mc=mc))
            self.assertTrue(cases[0].visual and cases[0].dedicated)
            self.assertIn("classic-approval.personal-history", cases[0].player_states)
        self.assertFalse(classic.scenarios(SimpleNamespace(loader="fabric", mc="1.16.5")))

    def test_decision_must_append_exact_actor_outcome_and_note(self):
        old = dict(id="id", owner="a", subject="Qa", revision=1, status="returned",
                   history=[dict(author="Tester", result="returned", comment="Please amend")])
        new = dict(old, status="pending", revision=2,
                   history=[*old["history"], dict(author="Tester", result="resubmitted", comment="Done")])
        self.assertTrue(classic.transition(old,new,"pending","resubmitted","Tester","Done"))
        for broken in (dict(new, revision=1), dict(new, history=new["history"][1:]), dict(new,status="returned"),
                       dict(new, history=[*old["history"],dict(author="Someone", result="resubmitted",comment="Done")])):
            self.assertFalse(classic.transition(old,broken,"pending","resubmitted","Tester","Done"))

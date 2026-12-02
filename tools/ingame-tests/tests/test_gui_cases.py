import re
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import gui_cases
from targets import ROOT


def screen(widgets):
    return {"width": 320, "height": 240, "framebufferWidth": 640, "framebufferHeight": 480,
            "guiScale": 2, "screenClass": "example.Screen", "title": "Test", "widgets": widgets}


def button(x=20, y=40, hit=True, **kwargs):
    return dict(id="example", text="OK", kind="button", x=x, y=y, width=90, height=20,
                visible=True, enabled=True, hit=hit, **kwargs)


class GuiContractTest(unittest.TestCase):
    def test_command_entry_contract_matches_checked_in_registries(self):
        for root in [ROOT / "src/client/java", ROOT / "modern/src/client/java"]:
            registry = (root / "areahint/commandui/CommandVisualRegistry.java").read_text("utf-8")
            names = set(re.findall(r'handlers\.add\(visual\("([^"]+)"', registry))
            self.assertEqual(set(gui_cases.MODERN_ROUTES), names)
        classic = ROOT / "forge/classic/shared/src/main/java/areahint/classic"
        def names(filename, field):
            source = (classic / filename).read_text("utf-8")
            block = re.search(rf"\b{field} = .*?Arrays\.asList\((.*?)\)\)", source, re.S)
            self.assertIsNotNone(block)
            return set(re.findall(r'"([a-z_]+)"', block[1]))
        self.assertEqual(gui_cases.CLASSIC_ROUTES,
                         names("ClassicMenu.java", "PERSONAL") | names("ClassicCommands.java", "NAMES"))

    def test_misplaced_unreachable_and_truncated_actions_fail(self):
        self.assertFalse(gui_cases.layout_errors(screen([button()])))
        for item in [button(x=281), button(y=-5), button(hit=False),
                     button(textWidth=110)]:
            with self.subTest(item=item):
                self.assertTrue(gui_cases.layout_errors(screen([item]), complete_labels=True))

    def test_scrolled_rows_and_hidden_controls_are_not_fixed_footer_buttons(self):
        hidden = button(y=-70)
        hidden.update(visible=False, hit=False)
        self.assertFalse(gui_cases.layout_errors(screen([button(y=-3, hit=False, inList=True), hidden])))

    def test_new_and_missing_command_entries_do_not_cancel_each_other(self):
        result = gui_cases.inventory_delta({"on", "off"}, ["on", "future"])
        self.assertEqual(result["missing"], ["off"])
        self.assertEqual(result["unexpected"], ["future"])

    def test_empty_and_single_horizontal_line_do_not_prove_button_ink(self):
        expected = [button()]
        ink = dict(id="example", scaleX=2, scaleY=2, inkPixels=56, glyphRows=12, glyphColumns=18, maxRuns=4)
        self.assertFalse(gui_cases.label_ink_errors(expected, [ink]))
        for invalid in ([], [dict(ink, inkPixels=0)], [dict(ink, glyphRows=1)],
                        [dict(ink, glyphColumns=1)], [dict(ink, maxRuns=1)], [dict(ink, id="other")]):
            self.assertTrue(gui_cases.label_ink_errors(expected, invalid))

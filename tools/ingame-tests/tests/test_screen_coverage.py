from pathlib import Path
import struct
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from screen_coverage import class_families, summarize_screens
from visual_profiles import DEFAULT_DISPLAYS


def class_file(name, parent, flags):
    # 最小合法 class 文件，两个类常量分别引用当前类及父类的 UTF-8 名称。
    def constant(value, index):
        data = value.encode("ascii")
        return b"\x01" + struct.pack(">H", len(data)) + data + b"\x07" + struct.pack(">H", index)
    return (struct.pack(">IHHH", 0xcafebabe, 0, 52, 5) + constant(name, 1) + constant(parent, 3) +
            struct.pack(">7H", flags, 2, 4, 0, 0, 0, 0))


class ScreenCoverageTest(unittest.TestCase):
    def test_binary_hierarchy_includes_inner_and_indirect_concrete_screens(self):
        with TemporaryDirectory() as dest:
            jar = Path(dest)/"candidate.jar"
            classes = [("areahint/AbstractUi","net/minecraft/class_437",0x421),
                       ("areahint/Outer$Notice","areahint/AbstractUi",0x21),
                       ("areahint/Preferences","thirdparty/CustomBase",0x21),
                       ("areahint/ScreenUtil","java/lang/Object",0x21)]
            with ZipFile(jar,"w") as out:
                for name, parent, flags in classes:
                    out.writestr(name+".class", class_file(name,parent,flags))
            groups = class_families(jar)
        self.assertEqual(groups, {"net.minecraft.class_437":["areahint.Outer$Notice"],
                                  "thirdparty.CustomBase":["areahint.Preferences"]})

    def test_short_ui_test_does_not_claim_an_unopened_page_or_second_display(self):
        one, two = DEFAULT_DISPLAYS[:2]
        a, b, c = "areahint.Panel", "areahint.Dialog", "areahint.Missing"
        profiles = [{"display":{"requested":one.key,"matched":True}, "screens_observed":[a,b],
                     "screen_bases":{"screens":["external.ModScreen"],"unresolved":[]},
                     "cases":[{"id":"gui.navigation","status":"passed","display_verified":True,
                               "screens_observed":[a,b],"visual":{"layoutEvidence":{a:"main.png"}}}]}]
        result = summarize_screens({"net.minecraft.class_437":[a,b], "external.ModScreen":[c]},
                                   DEFAULT_DISPLAYS, profiles)
        self.assertEqual(result["classes"], sorted([a,b,c]))
        first = result["by_display"][one.key]
        self.assertEqual(first["layout_checked"], [a])
        self.assertEqual(first["observed_without_layout_check"], [b])
        self.assertEqual(first["not_observed"], [c])
        self.assertEqual(result["status"], "coverage_gaps")
        self.assertEqual(result["by_display"][two.key]["not_observed"],sorted([a,b,c]))

    def test_observation_on_wrong_display_gets_no_layout_credit(self):
        display = DEFAULT_DISPLAYS[0]
        screen = "areahint.Dialog"
        result = summarize_screens({"net.minecraft.class_437":[screen]}, [display], [{
            "display":{"requested":display.key, "matched":False}, "screens_observed":[screen],
            "cases":[{"id":"gui.frequency","status":"passed","visual":{"layoutEvidence":{screen:"a.png"}}}]}])
        self.assertEqual(result["by_display"][display.key]["layout_checked"], [])

    def test_failed_menu_walk_only_credits_individually_evidenced_entries(self):
        display = DEFAULT_DISPLAYS[0]
        routes = {"open":{"status":"passed"}, "empty":{"status":"passed"}, "bad":{"status":"failed"}}
        evidence = {"observedRoutes":routes, "entriesWithEvidence":["open"], "inventory":{"unexpected":["new"]}}
        result = summarize_screens({}, [display], [{
            "display":{"requested":display.key, "matched":True}, "cases":[
                {"id":"gui.command-entries", "status":"failed", "display_verified":True,"visual":evidence}]}], set(routes))
        self.assertEqual(result["by_display"][display.key]["menu_entries"], {
            "expected":3, "passed":1, "failed":["bad"], "not_run":["empty"], "unexpected":["new"]})

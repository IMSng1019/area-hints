import argparse
from pathlib import Path
import struct
import sys
from tempfile import TemporaryDirectory
import unittest
import zlib

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from suite import Context, Scenario
from run import execute_cases, measure_display, planned_profiles
from visual_profiles import (Display, DEFAULT_DISPLAYS, check_screenshots, check_viewport, gui_evidence,
                             ui_hud_result, visual_summary)


class VisualProfilesTest(unittest.TestCase):
    def test_empty_or_corrupted_png_and_alternate_names_cannot_be_evidence(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            def chunk(kind, payload):
                return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload))
            header = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0))
            tail = chunk(b"IEND", b"")
            good = header + chunk(b"IDAT", zlib.compress(bytes(4))) + tail
            viewport = {"framebufferWidth": 1, "framebufferHeight": 1}
            def check(shots):
                check_screenshots(root, set(), {"checks": ["frame"], "screenshots": shots}, viewport)
            for bad in (header + tail, good[:-14] + b"!!" + tail, header + chunk(b"IDAT", zlib.compress(b"")) + tail):
                (root / "a.png").write_bytes(bad)
                with self.assertRaises(AssertionError):
                    check(["a.png"])
            (root / "a.png").write_bytes(good)
            check(["a.png"])
            with self.assertRaises(AssertionError):
                check(["a", "a.png"])
    def test_window_recovery_requires_a_fresh_size_and_only_happens_before_a_case(self):
        from suite import NotRun
        with TemporaryDirectory() as tmp:
            ctx = Context(None, tmp, lambda: None)
            ctx.requested_display = Display(960, 540, 2)
            view = {"windowWidth": 960, "windowHeight": 504, "framebufferWidth": 960,
                    "framebufferHeight": 540, "width": 480, "height": 270, "guiScale": 2}
            actions = []
            def reply(op, action, **options):
                actions.append(action)
                if action == "restore-window":
                    view["windowHeight"] = options["height"]
                return view.copy()
            ctx.call = reply
            with self.assertRaises(NotRun):
                measure_display(ctx)
            self.assertEqual(actions, ["viewport"])
            self.assertEqual(measure_display(ctx, prepare=True)["windowHeight"], 540)
            self.assertEqual(actions[1:], ["viewport", "restore-window", "viewport"])

    def test_extra_displays_only_repeat_visual_checks(self):
        normal = Scenario("commands.inventory", "指令树", lambda _: None)
        visual = Scenario("hud.position.opengl", "位置", lambda _: None, visual=True)
        plans = list(planned_profiles([normal, visual], DEFAULT_DISPLAYS, False))
        self.assertEqual([(p[1], [c.id for c in p[2]]) for p in plans], [
            (DEFAULT_DISPLAYS[0], [normal.id, visual.id]),
            (DEFAULT_DISPLAYS[1], [visual.id]),
            (DEFAULT_DISPLAYS[2], [visual.id]),
        ])
        self.assertEqual(plans[0][0], "core")
        self.assertNotEqual(plans[0][0], plans[1][0])

    def test_lan_publication_gets_its_own_private_world_even_with_a_server_template(self):
        private = Scenario("gameplay.singleplayer-approval", "单人免审", lambda _: None, private_world=True)
        shared = Scenario("commands.approval", "专服审批", lambda _: None, dedicated=True)
        normal = Scenario("commands.inventory", "指令树", lambda _: None)
        groups = [(label, cases) for label, _, cases in
                  planned_profiles([shared, private, normal], DEFAULT_DISPLAYS, True)]
        self.assertEqual(groups, [("core-server", [shared, normal]), ("core-private", [private])])

    def test_requested_and_actual_viewport_can_differ(self):
        d = Display.parse("1280x960@3")
        vp = dict(windowWidth=1280, windowHeight=960, framebufferWidth=2560,
                  framebufferHeight=1920, guiScale=3, width=854, height=640)
        self.assertIsNone(check_viewport(d, vp))
        self.assertTrue(check_viewport(d, dict(vp, guiScale=2)))
        self.assertTrue(check_viewport(d, dict(vp, windowWidth=960)))
        self.assertTrue(check_viewport(d, dict(vp, width=1, height=1)))
        self.assertTrue(check_viewport(d, {}))
        self.assertIsNone(check_viewport(Display.parse("1280x960@0"), vp))
        for value in ("-1x540@2", "0x100@2", "1280x960", "1080p", "960x540@-1"):
            with self.assertRaises(argparse.ArgumentTypeError):
                Display.parse(value)

    def test_partial_runs_and_missing_viewport_evidence_stay_unverified(self):
        one, two = DEFAULT_DISPLAYS[:2]
        hud = Scenario("hud.position.opengl", "位置", lambda _: None, visual=True)
        gui = Scenario("gui.navigation", "导航", lambda _: None, visual=True)
        info = {"id": hud.id, "status": "passed", "display_verified":True,
                "visual": {"screenshots":["a.png"], "checks":["bounds"]}}
        profile = {"display": {"requested":one.key, "matched":True}, "cases":[info]}
        summary = visual_summary([hud,gui], [hud], [one,two], [profile])
        self.assertEqual(summary["status"], "incomplete")
        self.assertEqual((summary["passed"], summary["not_run"], summary["not_selected"]), (1,1,2))
        profile["display"]["matched"] = False
        self.assertEqual(visual_summary([hud],[hud],[one],[profile])["passed"], 0)

    def test_screenshot_from_an_earlier_case_cannot_pass_or_be_counted_twice(self):
        def png(path, width=1):
            def chunk(kind, data):
                return struct.pack(">I",len(data)) + kind + data + struct.pack(">I",zlib.crc32(kind + data))
            path.write_bytes(b"\x89PNG\r\n\x1a\n" +
                chunk(b'IHDR', struct.pack('>IIBBBBB',width,1,8,2,0,0,0)) +
                chunk(b'IDAT', zlib.compress(bytes(1 + 3*width))) + chunk(b'IEND',b''))
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            ctx = Context(None, root, lambda: None)
            ctx.requested_display = Display(1,1,1)
            viewport = dict(windowWidth=1,windowHeight=1,framebufferWidth=1,framebufferHeight=1,width=1,height=1,guiScale=1)
            ctx.call = lambda op, **kw: dict(viewport) if op == 'ui' else True
            evidence = ctx.channel / "evidence"
            evidence.mkdir()
            def first(ctx):
                png(evidence / 'sample.png')
                ctx.visual_evidence.update(checks=['center'], screenshots=['sample.png'])
            def stale(ctx):
                ctx.visual_evidence.update(checks=['center'], screenshots=['sample.png'])
            def absent(ctx):
                ctx.visual_evidence.update(checks=['center'], screenshots=[])
            def wrong_size(ctx):
                png(evidence / 'another.png', width=2)
                ctx.visual_evidence.update(checks=['center'], screenshots=['another.png'])
            def changed_scale(ctx):
                png(evidence / 'changed.png')
                ctx.visual_evidence.update(checks=['center'], screenshots=['changed.png'])
                viewport['guiScale'] = 2
            rows = []
            execute_cases(ctx, [Scenario('hud.'+fn.__name__,'位置',fn,visual=True)
                                for fn in (first,stale,absent,wrong_size,changed_scale)], rows, root/'results.json')
            self.assertEqual([r['status'] for r in rows], ['passed','failed','failed','failed','not_run'])
            self.assertFalse(rows[-1]['display_verified'])

    def test_different_menu_routes_cannot_reuse_one_picture(self):
        evidence = {"layoutScreens":["A","B"], "pageCaptures":{"s.png":"A"}, "screenshots":["s.png"],
                    "observedRoutes":{"first":{"status":"passed","screenshot":"s.png","screen":"A"},
                                      "second":{"status":"passed","screenshot":"s.png","screen":"B"}}}
        self.assertEqual(gui_evidence(Path("."),set(),evidence,{"framebufferWidth":1},True)[1], [])

    def test_a_green_selected_case_does_not_cover_an_unknown_page(self):
        passed = {"failed": 0, "status": "passed_for_tested_scope"}
        self.assertEqual(ui_hud_result(passed, {"status":"coverage_gaps"}), "coverage_gaps")
        self.assertEqual(ui_hud_result(passed, {}), "coverage_gaps")
        self.assertEqual(ui_hud_result({"failed":1}, {"status":"known_layouts_checked"}), "failed")
        self.assertEqual(ui_hud_result(passed, {"status":"known_layouts_checked"}), "passed_for_configured_checks")

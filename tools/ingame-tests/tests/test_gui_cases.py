import re
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from zipfile import ZipFile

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
    def test_workspace_keeps_first_error_if_unsaved_draft_interrupts_cleanup(self):
        from contextlib import nullcontext
        from unittest.mock import Mock, patch
        ui = Mock()
        ui.game.config.return_value = {}
        ui.leave.side_effect = AssertionError("仍在未保存确认页")
        with patch.object(gui_cases, "session", return_value=nullcontext(ui)), \
                patch.object(gui_cases, "_open_title_editor", side_effect=AssertionError("缺失目标控件")):
            with self.assertRaisesRegex(AssertionError, "缺失目标控件"):
                gui_cases.title_workspace(SimpleNamespace())
        ui.leave.assert_called_once()

    def test_title_rule_case_uses_the_shared_screen_and_requires_distinct_evidence(self):
        def by_id(loader, mc):
            return {item.id: item for item in gui_cases.scenarios(SimpleNamespace(loader=loader, mc=mc))}
        for loader, mc in (("fabric", "1.20.4"), ("neoforge", "1.21.1"), ("forge", "1.20.4")):
            presets = by_id(loader, mc)["gui.title-gallery-presets"]
            self.assertTrue(presets.visual and presets.fresh_client)
            self.assertIn("presets.gallery", presets.player_states)
            self.assertIn("presets.hollow_knight_return", presets.player_states)
            for item in (ROOT / "src/main/resources/assets/areas-hint/title-presets").glob("*.json"):
                self.assertIn("presets." + item.stem, presets.player_states)
            sender = by_id(loader, mc)["gui.title-interchange"]
            self.assertTrue(sender.visual and sender.fresh_client)
            self.assertEqual(sender.player_states, ("interchange.opacity", "interchange.vector", "interchange.export",
                                                   "interchange.batch", "interchange.preview", "interchange.hud"))
            imported = by_id(loader, mc)["gui.title-interchange-import"]
            self.assertTrue(imported.visual and imported.fresh_client)
            self.assertEqual(imported.player_states, ("interchange.open", "interchange.retime",
                                                     "interchange.reimport", "interchange.playback"))
            scenario = by_id(loader, mc)["gui.title-editor-rules"]
            self.assertTrue(scenario.visual)
            self.assertEqual(scenario.player_states, ("title.rule-preview", "title.rule-gate", "title.rule-bridge",
                                                      "title.rule-union"))
            advanced = by_id(loader, mc)["gui.title-advanced"]
            self.assertTrue(advanced.visual and advanced.fresh_client)
            self.assertEqual(advanced.player_states, ("advanced.gradient", "advanced.gallery", "advanced.keys", "advanced.paths",
                                                      "advanced.component", "advanced.preview", "advanced.hud"))
            linked = by_id(loader, mc)["gui.title-advanced-import"]
            self.assertTrue(linked.visual and linked.fresh_client)
            self.assertEqual(linked.player_states, ("linked.original", "linked.selected", "linked.edited", "linked.hud"))
            recolor = by_id(loader, mc)["gui.title-recolor"]
            self.assertTrue(recolor.visual and recolor.fresh_client)
            self.assertEqual(recolor.player_states, ("recolor.from-package", "recolor.edited", "recolor.playback"))
            tools = by_id(loader, mc)["gui.title-tools"]
            self.assertTrue(tools.visual and tools.fresh_client)
            self.assertEqual(tools.player_states, ("tools.help", "tools.picker", "tools.paint", "tools.mid", "tools.hud"))
            self.assertIn("gui.title-pointer", by_id(loader, mc).keys())
            pointer = by_id(loader, mc)["gui.title-pointer"]
            self.assertTrue(pointer.visual and pointer.fresh_client)
            self.assertEqual(pointer.player_states, ("pointer.menu", "pointer.group", "pointer.keys"))
            self.assertIn("gui.title-workflow", by_id(loader, mc))
            workflow = by_id(loader, mc)["gui.title-workflow"]
            self.assertTrue(workflow.visual and workflow.fresh_client)
            self.assertEqual(workflow.player_states, ("workflow.tracks", "workflow.range", "workflow.projects"))
            workspace = by_id(loader, mc)["gui.title-workspace"]
            self.assertEqual(workspace.player_states, ("title.canvas", "title.curve", "title.transformed"))
            typography = by_id(loader, mc)["gui.title-typography"]
            self.assertTrue(typography.visual)
            self.assertEqual(typography.player_states, ("title.first-unit", "title.all-units", "title.combining",
                                                       "title.reopened-unit", "title.units-hud", "title.missing-hud"))
            audio = by_id(loader, mc)["gui.title-audio"]
            self.assertTrue(audio.visual)
            self.assertEqual(audio.player_states, ("title.audio-keys", "title.audio-paused", "title.audio-hud"))
            sender = by_id(loader, mc)["gui.title-export"]
            receiver = by_id(loader, mc)["gui.title-import"]
            self.assertTrue(sender.visual and receiver.visual and sender.fresh_client and receiver.fresh_client)
            self.assertEqual(sender.player_states, ("title.saved", "title.unsaved", "title.export",
                                                    "title.missing", "title.relinked"))
            self.assertEqual(receiver.player_states, ("title.import-preview", "title.reexport", "title.hud-short",
                                                      "title.hud-long", "title.hud-no_sub"))
        self.assertNotIn("gui.title-editor-rules", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-workspace", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-tools", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-pointer", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-workflow", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-recolor", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-advanced", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-advanced-import", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-interchange", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-interchange-import", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-typography", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-audio", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-export", by_id("forge", "1.7.10"))
        self.assertNotIn("gui.title-import", by_id("forge", "1.7.10"))
        vulkan = by_id("fabric", "1.20.4")["gui.title-gallery-presets-vulkan"]
        self.assertEqual(("vulkanmod",), vulkan.requires)
        self.assertEqual(by_id("fabric", "1.20.4")["gui.title-gallery-presets"].player_states, vulkan.player_states)
        self.assertNotIn("gui.title-gallery-presets-vulkan", by_id("neoforge", "1.21.1"))

    def test_sharing_hands_off_one_file_between_separate_game_processes_per_display(self):
        from run import planned_profiles
        from title_share_cases import _handoff
        from visual_profiles import DEFAULT_DISPLAYS
        selected = [case for case in gui_cases.scenarios(SimpleNamespace(loader="fabric", mc="26.3"))
                    if case.id in ("gui.title-audio", "gui.title-export", "gui.title-import")]
        plans = list(planned_profiles(selected, DEFAULT_DISPLAYS, False))
        self.assertEqual(len(set(label for label, _, _ in plans)), 3 * len(DEFAULT_DISPLAYS))
        paths = set()
        for display in DEFAULT_DISPLAYS:
            exchange = [_handoff(SimpleNamespace(game_dir=Path("target", label, "game"), requested_display=display))
                        for label, viewport, cases in plans if display == viewport and cases[0].fresh_client]
            self.assertEqual(len(exchange), 2)
            self.assertEqual(exchange[0], exchange[1])
            self.assertEqual(exchange[0].suffix, ".areahints")
            paths.add(exchange[0])
        self.assertEqual(len(paths), len(DEFAULT_DISPLAYS))

    def test_share_probe_requires_referenced_media_and_editable_components(self):
        from hashlib import sha256
        import json
        from title_share_cases import _archive
        # 仅用各扩展名的标识字节测试报告核对逻辑，实际媒体必须通过客户端解码。
        files = {"title-sample." + ext: ext.encode() for ext in ("ttf", "wav", "png")}
        resources = {name: "media/" + sha256(data).hexdigest() + Path(name).suffix for name, data in files.items()}
        animation = dict(units=dict(target="CHARACTER"))
        main = dict(source="CURRENT", format={"font": "title-sample.ttf"}, clips=[dict(animation=animation)])
        project = dict(styles=[{}, dict(layers=[main, dict(source="SUBTITLE")])], rules=[dict(level=1, style=1)],
                       components=[[main]], animations=[animation])
        document = dict(images=["title-sample.png"], volume=.8, project=project)
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "sample.areahints"

            def write(doc=document, *, extra=False, corrupt=False):
                raw = json.dumps(doc).encode()
                manifest = dict(resources=resources, version=1, projectSha256=sha256(raw).hexdigest(),
                                events=["minecraft:block.note_block.harp"])
                with ZipFile(path, "w") as archive:
                    archive.writestr("manifest.json", json.dumps(manifest))
                    archive.writestr("project.json", raw)
                    for name, data in files.items():
                        archive.writestr(resources[name], data if not corrupt else b"")
                    if extra:
                        archive.writestr("world.json", "{}")

            write()
            self.assertEqual(_archive(path), (document, resources))
            for bad in (dict(extra=True), dict(corrupt=True), dict(doc=dict(document, recordKey=88)),
                        dict(doc=dict(document, project=dict(project, components=[])))):
                write(**bad)
                with self.assertRaises(AssertionError):
                    _archive(path)

    def test_title_audio_requires_a_user_fixture_and_persisted_relative_levels(self):
        from unittest.mock import patch
        with patch.dict("os.environ", {"AREA_HINT_TEST_WAV": ""}):
            with self.assertRaisesRegex(gui_cases.GameUnavailable, "AREA_HINT_TEST_WAV"):
                gui_cases.title_audio(None)
        note = dict(id="minecraft:block.note_block.harp", pitch=.5, offsetMs=0)
        keys = [dict(ms=980, value=.25, curve="EASE"), dict(ms=1080, value=.8, curve="LINEAR")]
        sample = dict(id="title-sample.wav", volume=.6, offsetMs=0, headMs=1960, fadeInMs=50, fadeOutMs=100,
                      animation={"OPACITY": keys})
        tracks = [dict(clips=[note]), dict(clips=[sample], volume=.75)]
        project = dict(version=5, legacySound=False, styles=[{}, dict(audio=tracks)])
        gui_cases._check_audio_project(project, 980)
        for item, change in ((project, dict(legacySound=True)), (sample, dict(volume=.2)), (note, dict(pitch=1)),
                             (sample, dict(headMs=0)), (sample, dict(offsetMs=1960)),
                             (keys[0], dict(curve="LINEAR")), (keys[1], dict(ms=200)), (tracks[1], dict(volume=.6))):
            with patch.dict(item, change), self.assertRaises(AssertionError):
                gui_cases._check_audio_project(project, 980)

    def test_title_reveal_needs_one_then_two_complete_letters_in_place(self):
        glyph = dict(width=10, height=14, crossbar=True)
        first = dict(bounds=[100, 40, 110, 54], glyphs=[glyph])
        both = dict(bounds=[100, 40, 122, 54], glyphs=[glyph, glyph])
        frame = dict(title=[first], subtitle=[])
        complete = dict(title=[both], subtitle=[])
        gui_cases._check_title_reveal(frame, complete)
        for invalid in (complete, dict(frame, subtitle=[first]), dict(frame, title=[]),
                        dict(frame, title=[dict(first, bounds=[106, 40, 116, 54])]),
                        dict(frame, title=[dict(first, glyphs=[dict(glyph, crossbar=False)])])):
            with self.assertRaises(AssertionError):
                gui_cases._check_title_reveal(invalid, complete)

    def test_typography_samples_reject_clipping_missing_lines_and_overlap(self):
        title = dict(bounds=[2, 20, 318, 32])
        first = dict(bounds=[90, 40, 230, 52])
        second = dict(bounds=[110, 56, 210, 68])
        frame = dict(title=[title], subtitle=[first, second])
        gui_cases._check_title_sample("multiline", frame, 320)
        gui_cases._check_title_sample("no_sub", dict(frame, subtitle=[]), 320)
        for sample, invalid in (("multiline", dict(frame, subtitle=[first])),
                                ("multiline", dict(frame, subtitle=[second, first])),
                                ("no_sub", frame), ("languages", dict(frame, title=[])),
                                ("combining", dict(frame, subtitle=[title])),
                                ("wide", dict(frame, title=[dict(bounds=[0, 20, 320, 32])]))):
            with self.assertRaises(AssertionError):
                gui_cases._check_title_sample(sample, invalid, 320)

    def test_title_rule_images_detect_missing_wrong_or_overlapping_layers(self):
        import base64

        def line(top, bits):
            return dict(bounds=[10, top, 14, top + 2], bits=base64.b64encode(bytes([bits])).decode())
        first, sub, last = line(10, 0xF1), line(14, 0x56), line(18, 0x3C)
        refs = [[first], [sub], [last]]
        expected = ["北门", "往来皆是客", "望川郡"]
        sample = dict(title=[first, last], subtitle=[sub], references=refs)
        rows = gui_cases._check_rule_ink(sample, expected, 2)
        self.assertEqual([row["text"] for row in rows], expected)
        for invalid in (dict(sample, subtitle=[]), dict(sample, title=[first, sub, last], subtitle=[]),
                        dict(sample, references=list(reversed(refs))),
                        dict(sample, subtitle=[line(12, 0x56)])):
            with self.assertRaises(AssertionError):
                gui_cases._check_rule_ink(invalid, expected, 2)

    def test_description_route_waits_for_the_selection_screen(self):
        name = "deletedimensionalitydescription"
        title = "Delete Dimension Description"
        menu = screen([button(commandId=name)])
        loading = dict(screen([button()]), title=title,
                       screenClass="areahint.description.DeleteDimensionalityDescriptionVisualController$MessageScreen")
        other = dict(screen([button()]), title=title, screenClass="areahint.commandui.WizardConfirmScreen")
        ready = dict(screen([button()]), title=title, screenClass="areahint.commandui.WizardSelectionListScreen")
        ui = object.__new__(gui_cases.Gui)
        ui.classic = ui.paged = ui.flow = False
        ui.labels = {f"commandui.{name}.title": title}
        ui.evidence = {"observedRoutes": {}}
        ui.menu = lambda: menu
        ui.edit = ui.click = lambda *_: None

        def wait(predicate, message, timeout):
            try:
                while not (result := predicate()):
                    pass
            except StopIteration:
                raise AssertionError(message) from None
            return result

        ui.ctx = SimpleNamespace(wait=wait)
        ui.snapshot = iter([menu, loading, other, dict(ready, title="Other"), ready]).__next__
        self.assertEqual(ui.route(name), ready)
        ui.snapshot = iter([menu, loading, other]).__next__
        with self.assertRaisesRegex(AssertionError, "WizardSelectionListScreen"):
            ui.route(name)

    def test_a_different_subpage_of_the_same_classic_screen_cannot_supply_evidence(self):
        original = dict(screen([]), classicFlow=True, classicPage="approval-details", classicText="区域")
        for change in ({"classicPage": "approval-list"}, {"classicText": "other"}):
            ui = object.__new__(gui_cases.Gui)
            ui.ctx = SimpleNamespace(case_id="gui.command-entries")
            ui.game = SimpleNamespace(ticks=lambda _: None)
            ui.snapshot = lambda: dict(original, **change)
            with self.assertRaisesRegex(AssertionError, "截图前"):
                ui.capture("approval", original)

    def test_classic_menu_contract_follows_the_selected_release(self):
        target = SimpleNamespace(loader="forge", mc="1.7.10")
        with tempfile.TemporaryDirectory() as directory:
            release = Path(directory) / "candidate.jar"
            with ZipFile(release, "w") as jar:
                jar.writestr("areahint/classic/ClassicMenu.class", b"")
            old = gui_cases.expected_routes(target, release)
            with ZipFile(release, "a") as jar:
                jar.writestr("areahint/classic/ClassicMenuFlow.class", b"")
            current = gui_cases.expected_routes(target, release)
            self.assertEqual(len(old), 51)
            self.assertEqual(current - old, {"description", "addarea", "crosshairadd"})
            self.assertEqual(len(current), 54)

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

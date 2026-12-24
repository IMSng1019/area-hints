"""十二类示例的签收、位置比较和区域切换验证。"""
import base64
from pathlib import Path
from types import SimpleNamespace
import sys
import unittest

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import gui_cases


def _row(mask, x, y):
    return {"bounds": [x, y, x + mask.shape[1], y + mask.shape[0]],
            "bits": base64.b64encode(np.packbits(mask, bitorder="little")).decode()}


class TitleGalleryTest(unittest.TestCase):
    def test_real_crossings_require_distinct_clock_and_queue_signatures(self):
        from title_crossing_cases import _transition
        first = dict(start=100, duration=3800, current="HHHHHHH", fadeMs=0, fadeAt=0)
        second = dict(first, start=1100, current="H")
        snapshots = {"REPLACE": [second], "TEXT": [dict(second, start=first["start"])],
                     "QUEUE": [first, dict(second, start=3900)], "PARALLEL": [first, second],
                     "CROSSFADE": [dict(first, fadeAt=1100, fadeMs=1800), second]}
        for mode, expected in snapshots.items():
            for candidate, entries in snapshots.items():
                state = dict(mode=mode, now=1450, entries=entries)
                if candidate == mode:
                    _transition(mode, first, state)
                else:
                    with self.assertRaises(AssertionError, msg=f"{mode} 接受了 {candidate} 的快照"):
                        _transition(mode, first, state)

    def test_gallery_edit_targets_first_matching_live_rule_not_first_equal_timing(self):
        from title_gallery_cases import _rule_style
        dimension = dict(level=0, visit="ANY", style=1, subtitle="ANY", surface="ANY")
        project = {"rules": [dimension, dict(dimension, level=-1, visit="FIRST", style=2),
                             dict(dimension, level=1, style=3, subtitle="NO", surface="YES")]}
        current = dict(level=1, surfacename="栖霞港", subtitle="江船候渡")
        self.assertEqual(_rule_style(project, current, "FIRST"), 2)
        self.assertEqual(_rule_style(project, current, "RETURN"), 0)
        self.assertEqual(_rule_style(project, dict(current, subtitle="  "), "RETURN"), 3)
        self.assertEqual(_rule_style(project, dict(level=0), "FIRST"), 1)

    def test_galleries_are_isolated_by_side_display_and_backend(self):
        for loader in ("fabric", "forge", "neoforge"):
            cases = {c.id: c for c in gui_cases.scenarios(SimpleNamespace(loader=loader, mc="1.20.4"))}
            export, receive = (cases["gui.title-gallery-" + side] for side in ("export", "import"))
            self.assertEqual(len(export.player_states), 12)
            self.assertEqual(len(receive.player_states), 48)
            self.assertTrue(export.fresh_client and receive.fresh_client and export.visual and receive.visual)
            self.assertFalse(set(export.player_states) & set(receive.player_states))
            if loader == "fabric":
                vulkan = cases["gui.title-gallery-vulkan"]
                self.assertIn("vulkanmod", vulkan.requires)
                self.assertTrue(vulkan.fresh_client and vulkan.visual)
                self.assertFalse(set(vulkan.player_states) & set(receive.player_states))
            else:
                self.assertNotIn("gui.title-gallery-vulkan", cases)
        from title_gallery_cases import _handoff
        ctx = SimpleNamespace(game_dir=Path("target", "sender", "game"), requested_display=SimpleNamespace(key="a"))
        path = _handoff(ctx)
        ctx.game_dir = Path("target", "receiver", "game")
        self.assertEqual(_handoff(ctx), path)
        ctx.requested_display.key = "b"
        self.assertNotEqual(_handoff(ctx), path)

    def test_measuring_masks_rejects_missing_extra_clipped_and_solid_text(self):
        from title_gallery_cases import _measure
        mask = np.zeros((7, 5), bool)
        mask[:, (0, 4)] = True
        mask[3] = True
        title, sub = _row(mask, 5, 5), _row(mask, 5, 15)
        viewport = {"framebufferWidth": 100, "framebufferHeight": 75}
        ink = {"title": title, "subtitle": sub}
        self.assertEqual(_measure(ink, viewport, True)["title"]["pixels"], 17)
        for bad, expected in ((ink, False), ({"title": title}, True), ({"subtitle": sub}, True),
                              ({"title": _row(mask, 0, 5)}, False), ({"title": _row(mask, 96, 5)}, False),
                              ({"title": _row(np.ones_like(mask), 1, 2)}, False)):
            with self.assertRaises(AssertionError):
                _measure(bad, viewport, expected)

    def test_preview_and_hud_must_have_matching_positions_and_strokes(self):
        from title_gallery_cases import _compare
        mask = np.eye(8, dtype=bool)
        original = {"title": _row(mask, 40, 1)}
        self.assertEqual(_compare(original, original)["title"], 1)
        for moved in (_row(mask, 100, 2), _row(mask[::-1], 40, 1)):
            with self.assertRaises(AssertionError):
                _compare(original, {"title": moved})

    def test_archive_check_uses_content_for_relinked_files_but_preserves_non_resource_fields(self):
        from title_gallery_cases import _canonical
        def document(name):
            return {"name": "a.png", "project": {"artworks": [{"layers": [{"ink": name}], "history": [
                {"layers": [{"mask": name}]}]}]}}
        first = _canonical(document("a.png"), {"a.png": "media/1.png"})
        renamed = _canonical(document("b.png"), {"b.png": "media/1.png"})
        self.assertEqual(first, renamed)
        self.assertEqual(first["name"], "a.png")
        self.assertEqual(first["project"]["artworks"][0]["history"][0]["layers"][0]["mask"], "media/1.png")
        self.assertNotEqual(first, _canonical(document("a.png"), {"a.png": "media/2.png"}))

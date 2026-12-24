"""分层、蒙版及文字剪贴验收不能把整张贴图或未生效的蒙版算通过。"""
from pathlib import Path
from types import SimpleNamespace
import sys
import unittest

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import gui_cases


class TitleArtTest(unittest.TestCase):
    def test_art_sharing_uses_two_new_clients_and_its_own_handoff(self):
        for loader in ("fabric", "forge", "neoforge"):
            cases = {c.id: c for c in gui_cases.scenarios(SimpleNamespace(loader=loader, mc="1.20.4"))}
            self.assertIn("gui.title-art-export", cases)
            sender, receiver = (cases["gui.title-art-" + suffix] for suffix in ("export", "import"))
            self.assertTrue(sender.fresh_client and receiver.fresh_client and sender.visual and receiver.visual)
            self.assertIn("art.rebound", sender.player_states)
            self.assertIn("art.layers", receiver.player_states)
            self.assertIn("art.reedited", receiver.player_states)
            self.assertIn("art.hud-long", receiver.player_states)
            self.assertIn("art.hud-chinese", receiver.player_states)
            self.assertFalse(set(sender.player_states) & set(receiver.player_states))
        from title_art_cases import _art_handoff
        from title_share_cases import _handoff
        ctx = SimpleNamespace(game_dir=Path("target", "sender", "game"), requested_display=SimpleNamespace(key="a"))
        dest = _art_handoff(ctx)
        self.assertNotEqual(dest, _handoff(ctx))
        ctx.game_dir = Path("target", "receiver", "game")
        self.assertEqual(dest, _art_handoff(ctx))
        ctx.requested_display.key = "b"
        self.assertNotEqual(dest, _art_handoff(ctx))

    def test_gold_requires_the_correct_number_of_h_shapes_and_variation(self):
        from title_art_cases import _check_letters
        frame = np.zeros((15, 23, 4), np.uint8)
        for start in (3, 9, 15):
            frame[4:11, [start, start + 4]] = (255, 234, 144, 44)
            frame[7, start:start + 5] = (255, 209, 116, 16)
        self.assertEqual(_check_letters(frame, 3)["colors"], 2)
        with self.assertRaises(AssertionError):
            _check_letters(frame, 1)
        leftover = frame.copy()
        leftover[12, 5:7] = (255, 255, 85, 255)
        with self.assertRaises(AssertionError):
            _check_letters(leftover, 3)
        solid = frame.copy()
        solid[solid[:, :, 0] > 0] = (255, 215, 166, 35)
        with self.assertRaises(AssertionError):
            _check_letters(solid, 3)
        frame[4:11, 3:8] = (255, 218, 133, 55)
        with self.assertRaises(AssertionError):
            _check_letters(frame, 3)

    def test_chinese_strokes_are_matched_against_the_local_untextured_hud(self):
        from title_art_cases import _compare_native
        native = np.zeros((15, 23, 4), np.uint8)
        native[1:4, 4:18] = (255, 85, 255, 255)
        native[11:14, 3:16] = (255, 255, 85, 255)
        applied = native.copy()
        applied[1:4, 4:10] = (255, 234, 144, 44)
        applied[1:4, 10:18] = (255, 209, 116, 16)
        self.assertEqual(_compare_native(applied, native)["titleScore"], 1.0)
        for left, top in ((10, 1), (5, 11)):
            missing = applied.copy()
            missing[top:top + 3, left:left + 6] = 0
            with self.assertRaises(AssertionError):
                _compare_native(missing, native)

    def test_flower_requires_both_axes_and_an_effective_reversible_mask(self):
        from title_art_cases import _flower
        ink = np.zeros((32, 32, 4), np.uint8)
        ink[5:27, 5:27] = (255, 255, 206, 87)
        mask = np.full_like(ink, 255)
        with self.assertRaises(AssertionError):
            _flower(ink, mask)
        mask[11:21, 11:21, 1:] = 0
        visible = _flower(ink, mask)
        self.assertEqual(int(visible.sum()), 22 * 22 - 100)
        with self.assertRaises(AssertionError):
            _flower(ink * visible[..., None], mask)
        for row, column in ((6, 7), (15, 13)):
            damaged = ink.copy()
            damaged[row, column] = 0
            with self.assertRaises(AssertionError):
                _flower(damaged, mask)

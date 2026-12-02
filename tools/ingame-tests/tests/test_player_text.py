"""文字验收必须能发现单字丢失、换序、替换方框及位置错误。"""
from pathlib import Path
import sys
import unittest
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from player_text import compare_letters, check_position


def glyph(*rows):
    return np.array([[c == "#" for c in row] for row in rows], dtype=bool)


class PlayerTextTest(unittest.TestCase):
    def setUp(self):
        self.hill = glyph("..#..", "#.#.#", "#.#.#", "#####")
        self.sea = glyph("##..#", "..###", "#.#.#", ".##..")
        self.missing = glyph("#####", "#...#", "#...#", "#####")
        gap = np.zeros((4, 1), dtype=bool)
        self.line = np.column_stack((self.hill, gap, self.sea))

    def compare(self, reference, observed):
        return compare_letters("山海", reference, observed, [0, 6, 11], self.missing, 1)

    def test_correct_glyphs(self):
        self.assertFalse(self.compare(self.line, self.line)["errors"])

    def test_one_deleted_glyph_or_swapped_order_cannot_pass(self):
        damaged = self.line.copy()
        damaged[:, 6:] = False
        self.assertTrue(self.compare(self.line, damaged)["errors"])
        swapped = np.column_stack((self.sea, np.zeros((4, 1), bool), self.hill))
        self.assertTrue(self.compare(self.line, swapped)["errors"])

    def test_vanilla_reference_cannot_vouch_for_its_own_tofu(self):
        tofu = self.line.copy()
        tofu[:, 6:] = self.missing
        self.assertTrue(self.compare(tofu, tofu)["errors"])

    def test_wrong_origin_clipping_and_row_overlap_fail(self):
        self.assertFalse(check_position([40, 20, 60, 27], 50, 20, 100, 80, 1, 1, None))
        self.assertTrue(check_position([53, 20, 73, 27], 50, 20, 100, 80, 1, 1, None))
        self.assertTrue(check_position([0, 20, 100, 27], 50, 20, 100, 80, 1, 1, None))
        self.assertTrue(check_position([40, 20, 60, 27], 50, 20, 100, 80, 1, 1, 21))

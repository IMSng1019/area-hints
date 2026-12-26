from pathlib import Path
import sys
import unittest

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from title_interchange_cases import _measure_rgb


class TitleInterchangeTest(unittest.TestCase):
    def test_semipermeable_fringe_is_not_a_full_opacity_symbol(self):
        raw = np.zeros((70, 172, 3), int)
        raw[10:14, 40:48] = (255, 211, 106)
        raw[28:30, 34:46] = (83, 243, 215)
        raw[47:56, 80:85] = (252, 241, 199)
        raw[14, 40:48] = (253, 210, 106)
        before = _measure_rgb(raw, 1)
        raw[14, 40:48] = (254, 211, 107)
        self.assertEqual(before, _measure_rgb(raw, 1))
        self.assertEqual((32, 24, 45), (before["sun"], before["sea"], before["glyph"]))
        raw[47:56] = 0
        with self.assertRaises(AssertionError):
            _measure_rgb(raw, 1)

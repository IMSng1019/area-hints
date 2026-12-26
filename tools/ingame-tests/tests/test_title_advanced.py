import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from title_advanced_cases import _measure_rgb


class TitleAdvancedTest(unittest.TestCase):
    def setUp(self):
        import numpy as np
        self.rgb = np.zeros((9, 40, 3), int)
        for index, color in enumerate(((255, 206, 87), (255, 153, 85), (255, 243, 172),
                                       (98, 218, 255), (255, 206, 87))):
            self.rgb[2:5, index * 8 + 2:index * 8 + 5] = color

    def test_translucent_edges_change_with_the_world_but_not_the_opaque_core(self):
        self.rgb[5, 2:5] = (246, 200, 85)
        before = _measure_rgb(self.rgb, 1)
        self.rgb[5, 2:5] = (252, 206, 92)
        self.assertEqual(before, _measure_rgb(self.rgb, 1))
        self.assertEqual((before["left"], before["middle"], before["right"]), (9, 9, 9))
        self.assertEqual(before["leftCenter"], [3.5, 3.5])
        # 26.3 以两倍界面缩放显示放大后的花饰时，抗锯齿边缘离实色仅相差两个色阶。
        self.rgb[5, 2:5] = (253, 206, 89)
        self.assertEqual(before, _measure_rgb(self.rgb, 1))
        self.rgb[2, 2] = (254, 205, 86)
        self.assertEqual(before, _measure_rgb(self.rgb, 1))

    def test_the_middle_color_must_be_in_the_title_not_the_emblem(self):
        self.rgb[2:5, 18:21] = 0
        self.rgb[5:8, 2:5] = (255, 243, 172)
        with self.assertRaises(AssertionError):
            _measure_rgb(self.rgb, 1)

    def test_equal_counts_do_not_hide_misplaced_cores_and_missing_sides(self):
        before = _measure_rgb(self.rgb, 1)
        self.rgb[5, 2:5] = self.rgb[2, 2:5]
        self.rgb[2, 2:5] = 0
        self.assertNotEqual(before, _measure_rgb(self.rgb, 1))
        self.rgb[:, :8] = 0
        with self.assertRaises(AssertionError):
            _measure_rgb(self.rgb, 1)

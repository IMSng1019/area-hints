import sys
import unittest
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from area_gui_cases import only_row, check_saved, scenarios


class AreaEditorContracts(unittest.TestCase):
    def test_row_must_be_visible_unique_and_within_tree(self):
        tree = {"rect": [4, 92, 116, 196], "rows": [{"name": "Town", "x": 50, "y": 98}]}
        self.assertEqual(only_row(tree, "Town"), (50, 98))
        for rows in ([], tree["rows"] * 2, [{"name": "Town", "x": 50, "y": 197}]):
            with self.assertRaises(AssertionError):
                only_row(dict(tree, rows=rows), "Town")

    def test_persistence_assertions_compare_fresh_fields_and_geometry(self):
        before = {"name": "Old", "level": 1, "signature": "IngameTester",
                  "vertices": [{"x": 0, "z": 0}, {"x": 4, "z": 0}, {"x": 0, "z": 4}]}
        saved = dict(before, name="新名-W", surfacename="新表面", vertices=before["vertices"][::-1])
        check_saved(saved, before, "新名-W", "新表面")
        for change in ({"name": "Old"}, {"surfacename": ""}, {"vertices": before["vertices"][:-1]}):
            with self.assertRaises(AssertionError):
                check_saved(dict(saved, **change), before, "新名-W", "新表面")

    def test_xaero_manager_has_only_real_supported_targets(self):
        def ids(loader, mc):
            return {s.id for s in scenarios(SimpleNamespace(loader=loader, mc=mc))}
        self.assertIn("gui.area-management", ids("fabric", "1.20.4"))
        self.assertNotIn("gui.area-management", ids("fabric", "1.21.2"))
        self.assertNotIn("gui.area-management", ids("forge", "1.7.10"))
        self.assertIn("gui.area-properties", ids("forge", "1.7.10"))

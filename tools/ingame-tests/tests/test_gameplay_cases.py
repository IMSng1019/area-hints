import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from command_coverage import canonical, compare_commands, expected_paths, path_for
from gameplay_checks import fresh_chat, read_document


FABRIC = SimpleNamespace(mc="1.20.4", loader="fabric")
CLASSIC = SimpleNamespace(mc="1.7.10", loader="forge")


class CommandCoverageTest(unittest.TestCase):
    def test_all_executable_forms_and_aliases_have_an_independent_contract(self):
        paths = expected_paths(FABRIC)
        for name in ("easyadd", "addarea", "crosshairadd"):
            self.assertIn(f"{name} altitude custom", paths)
            self.assertIn(f"{name} undo", paths)
        self.assertIn("replacesoundevent category <> <>", paths)
        self.assertIn("replaceareagamemode gui mode <> <> <>", paths)
        self.assertNotIn("approval list", paths)
        self.assertIn("approval list", expected_paths(CLASSIC))

    def test_missing_and_new_paths_are_both_detected(self):
        expected = expected_paths(FABRIC)
        actual = ["areahint " + path for path in expected - {"tcp approval <> <>"}]
        actual += ["areahint future enabled", "vanilla unrelated"]
        missing, unexpected = compare_commands(FABRIC, {"legacy": False, "paths": actual})
        self.assertEqual(missing, {"tcp approval <> <>"})
        self.assertEqual(unexpected, {"future enabled"})

    def test_legacy_single_command_requires_its_root_and_behavioral_checks(self):
        self.assertEqual(compare_commands(CLASSIC, {"legacy": True, "paths": ["areahint"]}), (set(), set()))
        self.assertEqual(compare_commands(CLASSIC, {"legacy": True, "paths": []})[0], {"areahint"})
        with self.assertRaises(ValueError):
            compare_commands(FABRIC, {"legacy": True, "paths": ["areahint"]})

    def test_resolution_prefers_literals_over_greedy_names(self):
        paths = expected_paths(FABRIC)
        self.assertEqual(canonical("/areahint tcp approval <requestId> <areaIndex>"), "tcp approval <> <>")
        self.assertEqual(path_for(paths, "expandarea select IngameTown"), "expandarea select <>")
        self.assertEqual(path_for(paths, "tcp approval test 0"), "tcp approval <> <>")
        self.assertEqual(path_for(paths, 'tcp "My Town"'), "tcp <>")

    def test_scenarios_declare_both_singleplayer_and_dedicated_coverage(self):
        from cases import scenarios
        for target in (FABRIC, CLASSIC):
            cases = list(scenarios(target))
            self.assertEqual(len(cases), len({case.id for case in cases}))
            self.assertTrue(next(c for c in cases if c.id == "commands.approval").dedicated)
            self.assertFalse(next(c for c in cases if c.id == "gameplay.boundary").dedicated)


class GameplayEvidenceTest(unittest.TestCase):
    def test_chat_observation_cannot_reuse_an_old_message(self):
        self.assertEqual(fresh_chat(["old", "match"], ["old", "match"]), [])
        self.assertEqual(fresh_chat(["old", "match"], ["match", "new"]), ["new"])

    def test_reads_game_json_comments_without_changing_string_contents(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "config.json"
            path.write_text('{\n // 游戏会写入说明\n "url": "https://example.test"\n}', encoding="utf8")
            self.assertEqual(read_document(path), {"url": "https://example.test"})


if __name__ == "__main__":
    unittest.main()

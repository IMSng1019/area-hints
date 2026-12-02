import json
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import integrations


def target(loader, mc):
    return SimpleNamespace(loader=loader, mc=mc)


class IntegrationCoverageTest(unittest.TestCase):
    def test_pause_between_overlay_frames_restarts_minimap_comparison(self):
        ctx = Mock()
        compared = []

        def inspect(ctx, check, **fields):
            if check == "compare":
                compared.extend(fields["frames"])
                return {"fillPixels": 8, "edgePixels": 2}
            return fields.get("enabled", True)

        def wait(predicate, description):
            for _ in range(3):
                if value := predicate():
                    return value
            self.fail(description)

        ctx.wait.side_effect = wait
        # 第三张图应是 HUD，但失焦后游戏弹出了暂停菜单，之后才恢复正常绘制。
        frames = ["off-before", "on-before", None, "off-1", "on-1", "off-2", "on-2"]
        with patch.object(integrations, "_teleport"), patch.object(integrations, "_ticks"), \
                patch.object(integrations, "_inspect", side_effect=inspect), \
                patch.object(integrations, "_capture", side_effect=frames):
            integrations._xaero_pixels(ctx, True)
        self.assertEqual(["off-1", "on-1", "off-2", "on-2"], compared)

    def test_actual_runtime_version_controls_map_coverage(self):
        for version in ("1.18", "1.18.1", "1.21.2"):
            self.assertIn("integration.xaero.worldmap", integrations.exclusions(target("fabric", version)))
        self.assertNotIn("integration.xaero.worldmap", integrations.exclusions(target("fabric", "1.21.3")))
        self.assertNotIn("integration.xaero.minimap", integrations.exclusions(target("forge", "1.7.10")))

    def test_legacy_forge_dependencies_have_independent_ranges(self):
        old = integrations.exclusions(target("forge", "1.12.2"))
        self.assertIn("integration.bluemap", old)
        self.assertNotIn("integration.luckperms", old)
        self.assertNotIn("integration.bluemap", integrations.exclusions(target("forge", "1.14.4")))

    def test_optional_mods_and_absence_are_distinct_runs(self):
        cases = {case.id: case for case in integrations.scenarios(target("fabric", "1.20.4"))}
        self.assertIn("vulkanmod", cases["integration.vulkan"].requires)
        self.assertIn("!vulkanmod", cases["integration.vulkan.fallback"].requires)
        self.assertIn("sodium", cases["integration.sodium"].requires)
        self.assertIn("modmenu", cases["integration.config-menu"].requires)
        self.assertTrue(cases["integration.luckperms"].dedicated)
        self.assertEqual(len(cases), len(list(integrations.scenarios(target("fabric", "1.20.4")))))

    def test_excluded_declared_cases_are_available_to_reports(self):
        selected = target("forge", "1.7.10")
        declared = {case.id for case in integrations.definitions(selected)}
        applicable = {case.id for case in integrations.scenarios(selected)}
        self.assertEqual(declared - applicable, set(integrations.exclusions(selected)))

    def test_marker_requires_geometry_colour_and_height(self):
        record = dict(label="IngameBlueMarker", rgb=0x24CA83, bottom=81, top=89,
                      points=[[60, 8], [66, 8], [63, 14]], extruded=True)
        self.assertTrue(integrations.marker_matches(record, 0x24CA83))
        for key, value in (("rgb", 0), ("bottom", 82), ("points", [[0, 0]]),
                           ("extruded", False), ("label", "IngameBlueMarkerOld")):
            self.assertFalse(integrations.marker_matches(dict(record, **{key: value}), 0x24CA83))

    def test_dedicated_marker_updates_preserve_other_bluemap_settings(self):
        with tempfile.TemporaryDirectory() as directory:
            server = Path(directory)
            plugin = server / "config/bluemap/plugin.conf"
            plugin.parent.mkdir(parents=True)
            plugin.write_text("skin-download: false\nwrite-markers-interval: 0\n", encoding="utf-8")
            integrations.prepare_bluemap_web(server)
            integrations.prepare_bluemap_web(server)
            text = plugin.read_text("utf-8")
            self.assertIn("skin-download: false", text)
            self.assertEqual(text.count("write-markers-interval: 2"), 1)
            markers = server / "bluemap/web/maps/world/live/markers.json"
            markers.parent.mkdir(parents=True)
            item = {"label": "IngameBlueMarker", "type": "extrude", "shapeMinY": 81, "shapeMaxY": 89,
                    "fillColor": {"r": 36, "g": 202, "b": 131},
                    "shape": [{"x": 60, "z": 8}, {"x": 66, "z": 8}, {"x": 63, "z": 14}]}
            markers.write_text(json.dumps({"areas-hint-domains": {"markers": {"test": item}}}), encoding="utf-8")
            result = integrations._web_markers(server, "IngameBlueMarker")
            self.assertTrue(integrations.marker_matches(result["markers"][0], 0x24CA83))


if __name__ == "__main__":
    unittest.main()

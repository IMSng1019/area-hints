"""域名标题的空间基准要能独立识别错误位置、裁切和字形丢失。"""
import copy
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from hud_cases import layout_errors
from driver_build import build_driver


def sample():
    viewport = {"guiWidth": 480, "guiHeight": 270, "fontHeight": 9, "advance": 6}

    def band(glyphs, scale, y):
        left = 480 - glyphs * 6 * scale // 2
        width = (glyphs * 6 - 1) * scale
        strokes = [{"width": 5 * scale, "height": 7 * scale, "crossbar": True}
                   for _ in range(glyphs)]
        return {"bounds": [left, y, left + width, y + 7 * scale], "glyphs": strokes,
                "pixels": glyphs * 17 * scale**2, "residualPixels": 0}

    return viewport, {"width": 960, "height": 540, "title": [band(6, 3, 134)],
                      "subtitle": [band(4, 2, 170), band(2, 2, 192)]}


class HudLayoutTest(unittest.TestCase):
    def test_reference_banner(self):
        viewport, sample_frame = sample()
        self.assertEqual(layout_errors(viewport, sample_frame), [])

    def test_classic_half_screen_or_wrong_horizontal_anchor(self):
        viewport, sample_frame = sample()
        for dx, dy in ((0, 110), (24, 0)):
            with self.subTest(dx=dx, dy=dy):
                shifted = copy.deepcopy(sample_frame)
                for line in shifted["title"] + shifted["subtitle"]:
                    x0, y0, x1, y1 = line["bounds"]
                    line["bounds"] = [x0 + dx, y0 + dy, x1 + dx, y1 + dy]
                self.assertTrue(layout_errors(viewport, shifted))

    def test_clipping_overlap_size_shape_and_fade(self):
        viewport, sample_frame = sample()
        changes = [
            lambda f: f["title"][0].update(bounds=[0, 134, 105, 155]),
            lambda f: f["subtitle"][0].update(bounds=[456, 146, 502, 160]),
            lambda f: f["title"][0].update(bounds=[454, 134, 506, 145]),
            lambda f: f["title"][0]["glyphs"].pop(2),
            lambda f: f["title"][0]["glyphs"][2].update(height=11),
            lambda f: f["subtitle"][1]["glyphs"][0].update(crossbar=False),
            lambda f: f["title"][0].update(residualPixels=400),
            lambda f: f.update(subtitle=[]),
        ]
        for change in changes:
            broken = copy.deepcopy(sample_frame)
            change(broken)
            self.assertTrue(layout_errors(viewport, broken))

    def test_framebuffer_measurement_rejects_visual_regressions(self):
        root = Path(__file__).resolve().parents[3]
        jars = ([Path(os.environ["GSON_JAR"])] if "GSON_JAR" in os.environ else [])
        for home in (root / ".gradle-home", Path.home() / ".gradle"):
            jars.extend((home / "caches/modules-2/files-2.1/com.google.code.gson/gson").glob("2.8.*/*/gson-2*.jar"))
        gson = next((p for p in jars if p.is_file() and not p.stem.endswith(("-sources", "-javadoc"))), None)
        javac, java = shutil.which("javac"), shutil.which("java")
        if not (javac and java and gson):
            self.skipTest("像素负控需要 JDK 和 Gson JAR，可用 GSON_JAR 指定")
        scratch = root / ".deps/ingame-tests/unittests"
        scratch.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=scratch) as tmp:
            path = Path(tmp)
            driver = build_driver("fabric", "1.20.4", path/"driver.jar", classpath=[gson], javac=javac)
            cp = os.pathsep.join(map(str, (gson, driver, path)))
            source = Path(__file__).with_name("HudPixelsProbe.java")
            subprocess.run([javac, "-encoding", "UTF-8", "-cp", cp, "-d", str(path), str(source)], check=True)
            output = subprocess.check_output([java, "-cp", cp, "areahint.testdriver.HudPixelsProbe"])
        viewport, _ = sample()
        results = json.loads(output)
        self.assertEqual(layout_errors(viewport, results.pop("reference")), [])
        for name, measured in results.items():
            with self.subTest(regression=name):
                self.assertTrue(layout_errors(viewport, measured))

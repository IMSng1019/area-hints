"""检查测试驱动与游戏加载器的入口契约。"""

import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from driver_build import build_driver, forge_pack_metadata, loader_files
from launcher import game_java
from targets import matrix


class DriverBuildTest(unittest.TestCase):
    def test_fabric_is_client_only(self):
        files = loader_files('fabric', '1.20.4')
        mod = json.loads(files['fabric.mod.json'])
        self.assertEqual('client', mod['environment'])
        self.assertIn('client', mod['entrypoints'])

    def test_forge_generations_and_early_neoforge(self):
        for loader, game, metadata in (
            ('forge', '1.7.10', 'mcmod.info'),
            ('forge', '1.12.2', 'mcmod.info'),
            ('forge', '1.16.5', 'META-INF/mods.toml'),
            ('forge', '26.3', 'META-INF/mods.toml'),
            ('neoforge', '1.20.1', 'META-INF/mods.toml'),
            ('neoforge', '26.3', 'META-INF/neoforge.mods.toml'),
        ):
            with self.subTest(loader=loader, game=game):
                self.assertIn(metadata, loader_files(loader, game))

    def test_unknown_loader_is_an_error(self):
        with self.assertRaises(ValueError):
            loader_files('unknown', '1.20.4')

    def test_modern_forge_pack_covers_both_client_formats(self):
        with tempfile.TemporaryDirectory() as work:
            jar = Path(work) / "client.jar"
            with ZipFile(jar, "w") as archive:
                archive.writestr("version.json", json.dumps({"pack_version": {
                    "resource_major": 97, "resource_minor": 1, "data_major": 121, "data_minor": 0,
                }}))
            pack = json.loads(forge_pack_metadata(jar))["pack"]
        self.assertEqual([97, 1], pack["min_format"])
        self.assertEqual([121, 0], pack["max_format"])

    def test_compiled_driver_ipc_on_game_javas(self):
        root = Path(__file__).resolve().parents[3]
        candidates = []
        if os.getenv("GSON_JAR"):
            candidates.append(Path(os.environ["GSON_JAR"]))
        for home in (root / ".gradle-home", Path.home() / ".gradle"):
            library = home / "caches/modules-2/files-2.1/com.google.code.gson/gson"
            candidates.extend(sorted(library.glob("2.8.*/*/gson-2*.jar")))
        gson = next((p for p in candidates if p.is_file() and not p.stem.endswith(("-sources", "-javadoc"))), None)
        javac = shutil.which("javac")
        if not (gson and javac):
            self.skipTest("需要 JDK 和 Gson JAR（可指定 GSON_JAR）")
        # 与实机运行位置一致，避免 Windows 用户临时目录的 8.3 别名被 javac 解析成另一条路径。
        scratch = root / ".deps" / "ingame-tests" / "unittests"
        scratch.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=scratch) as work:
            out = Path(work)
            driver = build_driver("forge", "1.7.10", out / "driver.jar", classpath=[gson], javac=javac)
            with ZipFile(driver) as jar:
                classes = [n for n in jar.namelist() if n.endswith(".class")]
                self.assertIn("areahint/testdriver/LoaderEntry.class", classes)
                self.assertTrue(all(n.startswith("areahint/testdriver/") for n in classes))
                self.assertEqual({52}, {int.from_bytes(jar.read(n)[6:8], "big") for n in classes})
            cp = os.pathsep.join(map(str, [gson, driver, out]))
            probe = Path(__file__).with_name("DriverIpcProbe.java")
            subprocess.run([javac, "-encoding", "UTF-8", "-source", "8", "-target", "8", "-Xlint:-options",
                            "-cp", cp, "-d", str(out), str(probe)], check=True)
            # 让每种游戏 Java 加载同一个发布格式的驱动 JAR，并各自交换独立目录里的请求与回执。
            for major in sorted({target.java for target in matrix()}):
                with self.subTest(java=major):
                    try:
                        java = game_java(major)
                    except FileNotFoundError as error:
                        self.skipTest(str(error))
                    directory = out / f"java-{major}"
                    directory.mkdir()
                    subprocess.run([str(java), "-cp", cp, "DriverIpcProbe", str(directory)], check=True)

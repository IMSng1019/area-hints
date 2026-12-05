"""回归验证启动器实例筛选、客户端依赖恢复和 Java 参数编码。"""
import hashlib
import io
import json
import locale
import os
from contextlib import closing
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from types import SimpleNamespace
import unittest
from unittest.mock import patch
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from launcher import find_profile, installation, java_command
from server import LocalServer
from targets import Target


FABRIC = Target("fabric", "1.16.5", "1.16.5", 17, "0.19.5")


class LocalServerTest(unittest.TestCase):
    def test_local_whitelist_admits_both_test_identities(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            template = root / "template"
            template.mkdir()
            (template / "server.properties").write_text("white-list=true\n", encoding="utf-8")
            (template / "whitelist.json").write_text("[]", encoding="utf-8")
            client_mods = root / "mods"
            client_mods.mkdir()
            with patch("server.subprocess.Popen"):
                server = LocalServer(template, ["{java}"], root / "server", client_mods, "java", 25565)
            with closing(server.log):
                allowed = json.loads((server.directory / "whitelist.json").read_text("utf-8"))
                ops = json.loads((server.directory / "ops.json").read_text("utf-8"))
                self.assertEqual({entry["name"]: entry["uuid"] for entry in allowed}, {
                    "IngameTester": ops[0]["uuid"],
                    "IngameGuest": "53dfdfbd-306c-3b1b-b5f8-f38ad00e3925",
                })
                self.assertEqual([entry["name"] for entry in ops], ["IngameTester"])


def profile(root, name, **metadata):
    directory = root / "versions" / name
    directory.mkdir(parents=True)
    (directory / (name + ".json")).write_text(json.dumps({"id": name, **metadata}), encoding="utf-8")
    return directory / (name + ".jar")


class InstallationTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.args = SimpleNamespace(cache=Path(tmp.name) / "cache", minecraft_dir=Path(tmp.name) / "launcher",
                                    instance=None, provision=False)
        self.cache = self.args.cache / "minecraft"

    def fabric(self, root):
        return profile(root, "LocalInstance", inheritsFrom=FABRIC.mc, jar=FABRIC.mc,
                       libraries=[{"name": "net.fabricmc:fabric-loader:" + FABRIC.loader_version}])

    def damaged_client(self, root):
        data = io.BytesIO()
        with ZipFile(data, "w") as archive:
            archive.writestr("version.json", json.dumps({"id": FABRIC.mc}))
        jar = data.getvalue()
        artifact = {"sha1": hashlib.sha1(jar).hexdigest(), "url": "https://example.invalid/client.jar"}
        client = profile(root, FABRIC.mc, downloads={"client": artifact})
        client.write_bytes(jar[:20])
        return client, jar

    def test_ignores_damaged_vanilla_and_unrelated_merged_profiles(self):
        profile(self.cache, "UnrelatedGame", libraries=[]).write_bytes(b"partial vanilla JAR")
        profile(self.cache, "1.20.1-OtherFabric",
                libraries=[{"name": "net.fabricmc:fabric-loader:0.15.0"}]).write_bytes(b"partial merged JAR")
        self.fabric(self.cache)
        self.assertEqual(find_profile(self.cache, FABRIC), "LocalInstance")

    def test_offline_reports_path_of_selected_inherited_client(self):
        self.fabric(self.cache)
        client, _ = self.damaged_client(self.cache)
        with self.assertRaisesRegex(ValueError, r"1\.16\.5\.jar"):
            installation(FABRIC, self.args, "java")

    def test_provision_repairs_selected_cached_client_with_verified_bytes(self):
        self.fabric(self.cache)
        client, jar = self.damaged_client(self.cache)
        self.args.provision = True
        with patch("mods.fetch", return_value=jar):
            self.assertEqual(installation(FABRIC, self.args, "java"), (self.cache, "LocalInstance"))
        self.assertEqual(client.read_bytes(), jar)

    def test_failed_repair_preserves_old_cache_and_reports_path(self):
        self.fabric(self.cache)
        client, _ = self.damaged_client(self.cache)
        original = client.read_bytes()
        self.args.provision = True
        with patch("mods.fetch", return_value=b"truncated") as fetch:
            with self.assertRaisesRegex(ValueError, r"1\.16\.5\.jar"):
                installation(FABRIC, self.args, "java")
        self.assertEqual(client.read_bytes(), original)
        self.assertLessEqual(fetch.call_count, 2)

    def test_preserves_external_installation_when_cache_can_launch(self):
        self.fabric(self.args.minecraft_dir)
        bad, _ = self.damaged_client(self.args.minecraft_dir)
        before = bad.read_bytes()
        self.fabric(self.cache)
        good, jar = self.damaged_client(self.cache)
        good.write_bytes(jar)
        self.args.provision = True
        self.assertEqual(installation(FABRIC, self.args, "java"), (self.cache, "LocalInstance"))
        self.assertEqual(bad.read_bytes(), before)

    def test_26_neoforge_installer_uses_exact_published_release(self):
        target = Target("neoforge", "26.3", "26.3", 25, "26.3.0.118")
        self.args.provision = True
        vanilla = profile(self.cache, target.mc)
        with ZipFile(vanilla, "w") as archive:
            archive.writestr("version.json", json.dumps({"id": target.mc}))

        def installed(command, **kwargs):
            self.assertIn("--install-client", command)
            self.assertIn(str(self.cache), command)
            profile(self.cache, "neoforge-26.3.0.118", jar=target.mc, inheritsFrom=target.mc,
                    libraries=[{"name": "net.neoforged:neoforge:" + target.loader_version}])

        with patch("minecraft_launcher_lib.install.install_minecraft_version"), \
             patch("minecraft_launcher_lib.mod_loader.get_mod_loader") as legacy, \
             patch("launcher.subprocess.run", side_effect=installed), \
             patch("mods.fetch", return_value=b"installer") as fetch:
            actual = installation(target, self.args, "java")
        self.assertEqual(actual, (self.cache, "neoforge-26.3.0.118"))
        legacy.assert_not_called()
        fetch.assert_called_once_with("https://maven.neoforged.net/releases/net/neoforged/neoforge/26.3.0.118/"
                                      "neoforge-26.3.0.118-installer.jar")

    @unittest.skipUnless(os.name == "nt", "Windows Java 启动器按系统代码页解码参数文件")
    def test_jvm_argument_file_round_trips_windows_native_encoding(self):
        marker = next((s for s in ("域名", "café", "Тест") if self.encodable(s)), "Minecraft")
        with TemporaryDirectory() as temp:
            game = Path(temp)
            java_command("java", [marker], game, 17)
            self.assertEqual((game / "client.args").read_text(locale.getencoding()), '"' + marker + '"\n')

    @staticmethod
    def encodable(text):
        try:
            text.encode(locale.getencoding())
            return True
        except UnicodeEncodeError:
            return False

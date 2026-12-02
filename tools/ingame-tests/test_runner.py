import json
import ast
from pathlib import Path
import re
from tempfile import TemporaryDirectory
import threading
import time
import unittest
from types import SimpleNamespace
from zipfile import ZipFile

from targets import ROOT, matrix
from suite import Context, GameUnavailable, Scenario, missing_requirements, write_json
from launcher import find_profile
from fixtures import seed_domains
from mods import install_mods
from run import execute_cases, exclusions_for
from server_install import installer_url, template_command


class MatrixTest(unittest.TestCase):
    def test_shared_jars_keep_real_runtime_versions(self):
        entries = {(entry.loader, entry.mc): entry for entry in matrix()}
        self.assertEqual(entries['fabric', '1.20.5'].baseline, '1.20.6')
        self.assertEqual(entries['neoforge', '1.20.5'].baseline, '1.20.6')
        self.assertNotIn(('forge', '1.20.5'), entries)
        self.assertEqual(entries['forge', '1.16.5'].java, 8)
        self.assertEqual(entries['fabric', '1.16.5'].java, 17)
        self.assertEqual(entries['forge', '26.1'].baseline, '26.1.2')

    def test_release_build_baselines_have_runtime_targets(self):
        expected = {"fabric": set(), "forge": set(), "neoforge": set()}
        for line in (ROOT / "settings.gradle").read_text("utf-8").splitlines():
            if re.match(r"\s*versions[ (]", line):
                expected["fabric"].update(re.findall(r"'(\d+(?:\.\d+)+)'", line))
        expected["fabric"].update(file.parent.name for file in (ROOT/"versions").glob("*/gradle.properties"))
        job = None
        for line in (ROOT/".github/workflows/build.yml").read_text("utf-8").splitlines():
            heading = re.fullmatch(r"  ([\w-]+):", line)
            if heading:
                job = heading[1]
            if job in {"forge", "forge-classic", "neoforge"} and line.strip().startswith("minecraft:"):
                expected["forge" if job == "forge-classic" else job].update(ast.literal_eval(line.partition(":")[2].strip()))
        for loader, versions in expected.items():
            self.assertEqual({t.baseline for t in matrix() if t.loader == loader}, versions, loader)


class BridgeTest(unittest.TestCase):
    def test_waits_for_matching_reply(self):
        with TemporaryDirectory() as tmp:
            ctx = Context(None, Path(tmp), lambda: None, timeout=2)
            write_json(ctx.channel / 'response.json', {'id': 0, 'ok': True, 'value': 'stale'})

            def answer():
                request = ctx.channel / 'request.json'
                while not request.is_file():
                    time.sleep(0.01)
                data = json.loads(request.read_text('utf-8'))
                write_json(ctx.channel / 'response.json', {'id': data['id'], 'ok': True, 'value': 'fresh'})

            thread = threading.Thread(target=answer)
            thread.start()
            try:
                self.assertEqual(ctx.call('ready'), 'fresh')
            finally:
                thread.join(2)

    def test_exit_aborts_immediately(self):
        with TemporaryDirectory() as tmp:
            ctx = Context(None, Path(tmp), lambda: 7, timeout=15)
            with self.assertRaisesRegex(GameUnavailable, '7'):
                ctx.call('ready')

    def test_integration_requirements(self):
        case = Scenario('vk', 'Vulkan', lambda ctx: None, ('vulkanmod', '!sodium'))
        self.assertEqual(missing_requirements(case, {'vulkanmod'}), [])
        self.assertEqual(missing_requirements(case, {'sodium'}), ['vulkanmod', '!sodium'])

    def test_partial_and_failed_runs_are_recorded_distinctly(self):
        with TemporaryDirectory() as tmp:
            ctx = Context(None, Path(tmp), lambda: None)
            report = Path(tmp) / 'results.json'
            def fail(_):
                raise AssertionError('测试断言')
            def crashed(_):
                raise GameUnavailable('lost client')
            ctx.call = lambda op, **params: 'capture.png'
            results = []
            execute_cases(ctx, [Scenario('a', 'A', fail), Scenario('b', 'B', lambda _: None, ('bluemap',)),
                                Scenario('c', 'C', crashed), Scenario('d', 'D', lambda _: True)], results, report)
            rows = json.loads(report.read_text('utf-8'))
            self.assertEqual([r['status'] for r in rows], ['failed', 'not_run', 'failed', 'not_run'])
            self.assertEqual(rows[0]['screenshot'], 'capture.png')


class RuntimeConfigurationTest(unittest.TestCase):
    def test_legacy_coordinates_and_na_are_explicit(self):
        targets = {(t.loader,t.mc): t for t in matrix()}
        self.assertIn('10.13.4.1614-1.7.10', installer_url(targets['forge','1.7.10']))
        self.assertIn('/net/neoforged/forge/', installer_url(targets['neoforge','1.20.1']))
        self.assertIn('integration.xaero.worldmap',
                      exclusions_for(targets['fabric','1.21.2'], ['integration.xaero.*'], 'integrations'))
        self.assertFalse(exclusions_for(targets['fabric','1.21.2'], ['integration.xaero.*'], 'core'))

    def test_server_command_and_domains(self):
        with TemporaryDirectory() as tmp:
            path = Path(tmp)
            (path / 'server.args').write_text('-Xmx2G')
            self.assertEqual(template_command(path), ['{java}', '@server.args'])
            seed_domains(path)
            areas = json.loads((path/'areas-hint/localhost_IngameTest/overworld.json').read_text('utf-8'))
            self.assertEqual([a['name'] for a in areas], ['IngameTown', 'IngameMarket'])
            self.assertEqual(areas[1]['base-name'], areas[0]['name'])

    def test_named_profile_requires_correct_loader_and_game(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            instance = root / 'versions' / 'MyProfile'
            instance.mkdir(parents=True)
            write_json(instance / 'MyProfile.json', {'inheritsFrom':'1.20.4',
                       'libraries':[{'name':'net.fabricmc:fabric-loader:0.16.14'}]})
            valid = next(t for t in matrix() if t.key == 'fabric-1.20.4')
            wrong = next(t for t in matrix() if t.key == 'forge-1.20.4')
            self.assertEqual(find_profile(root, valid, 'MyProfile'), 'MyProfile')
            self.assertIsNone(find_profile(root, wrong, 'MyProfile'))

    def test_only_requested_mods_and_their_dependencies_enter_instance(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            source, game, cache = (root / key for key in ('source', 'game', 'cache'))
            source.mkdir()
            game.mkdir()
            def jar(name, dependencies=()):
                with ZipFile(source / (name + '.jar'), 'w') as output:
                    output.writestr('fabric.mod.json', json.dumps({'id':name, 'depends':dict.fromkeys(dependencies, '*')}))
            jar('fabric-api')
            jar('xaerominimap', ['xaerolib'])
            jar('xaerolib')
            jar('vulkanmod')
            jar('areas-hint')
            release = root / 'candidate.jar'
            release.write_bytes(b'candidate')
            ids, _ = install_mods(SimpleNamespace(loader='fabric'), release, game, [source],
                                  {'xaerominimap'}, cache)
            self.assertEqual(ids, {'fabric-api','xaerominimap','xaerolib'})
            self.assertEqual({p.name for p in (game/'mods').glob('*.jar')},
                             {'fabric-api.jar','xaerominimap.jar','xaerolib.jar','candidate.jar'})

    def test_mixed_mod_directory_uses_game_and_loader_declarations(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            source, game = root / 'source', root / 'game'
            source.mkdir()
            game.mkdir()
            with ZipFile(source / 'A-forge.jar', 'w') as jar:
                jar.writestr('META-INF/mods.toml', '[[mods]]\nmodId="xaerominimap"\n')
            for filename, supported in [('B-old.jar', '<1.20'), ('C-match.jar', '>=1.20.2 <1.21')]:
                with ZipFile(source / filename, 'w') as jar:
                    jar.writestr('fabric.mod.json', json.dumps(
                        {'id':'xaerominimap', 'depends':{'minecraft':supported}}))
            release = root / 'candidate.jar'
            release.write_bytes(b'candidate')
            target = SimpleNamespace(loader='fabric', mc='1.20.4')
            install_mods(target, release, game, [source], {'xaerominimap'}, root/'cache')
            self.assertEqual({p.name for p in (game/'mods').glob('*.jar')}, {'C-match.jar','candidate.jar'})
            (source / 'D-second.jar').write_bytes((source / 'C-match.jar').read_bytes() + b'changed')
            with self.assertRaisesRegex(ValueError, 'xaerominimap'):
                install_mods(target, release, game, [source], {'xaerominimap'}, root/'cache')

    def test_rejection_needs_a_disconnect_linked_to_this_guest(self):
        from world_cases import rejection
        reason = b'This server requires the Areas Hint mod'
        self.assertIsNone(rejection(b'IngameTester lost connection: '+reason, b'Mod homepage: '+reason))
        self.assertIsNone(rejection(b'IngameGuest joined the game', b'Mod homepage: '+reason))
        self.assertIn('专服', rejection(b'IngameGuest lost connection: '+reason, b''))

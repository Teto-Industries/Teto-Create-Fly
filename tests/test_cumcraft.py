import base64
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

from scripts import cumcraft


def jar(mod_id):
    data = io.BytesIO()
    with ZipFile(data, 'w') as archive:
        archive.writestr('fabric.mod.json', json.dumps({'id': mod_id}))
    return data.getvalue()


class StageTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        self.output = root / 'stage'
        self.manifest = root / 'cumcraft/mods.json'
        self.manifest.parent.mkdir()
        suite = root / 'suite'
        suite.mkdir()
        for name in ('sable', 'simulated', 'aeronautics', 'offroad', 'dependency'):
            (suite / f'{name}.jar').write_bytes(jar(name))
        create = root / 'chosen.jar'
        create.write_bytes(jar('create'))
        self.argv = ['cumcraft.py', '--manifest', str(self.manifest), '--create', str(create),
                     '--suite', str(suite), '--output', str(self.output), '--side']
        self.files = {}
        self.mods = {
            'create-fly-old.jar': {'sides': ['client', 'server']},
            'teto-create-fly-old.jar': {'sides': ['client', 'server']},
        }
        self.add('dh', ['client', 'server'], profiles=['dh-opengl'])
        self.add('low', ['client'], profiles=['low'])
        self.add('optional', ['client'], disabled=True)
        self.add('serveronly', ['server'])

    def add(self, name, sides, **extra):
        url = f'https://example.invalid/{name}'
        data = self.files[url] = jar(name)
        self.mods[f'{name}.jar'] = dict(
            url=url, sides=sides, size=len(data), **extra,
            hash='sha256-' + base64.b64encode(hashlib.sha256(data).digest()).decode(),
            sha512=hashlib.sha512(data).hexdigest(), sha1=hashlib.sha1(data).hexdigest())

    def build(self, *args):
        def fetch(url, timeout):
            stream = io.BytesIO(self.files[url])
            stream.geturl = lambda: url
            return stream

        self.manifest.write_text(json.dumps(self.mods))
        with patch.object(cumcraft, 'urlopen', fetch), patch('sys.argv', self.argv + list(args)):
            cumcraft.main()
        return {p.name for p in (self.output / 'mods').iterdir()}

    def test_client(self):
        self.assertEqual(self.build('client', '--profile', 'low'), {
            'chosen.jar', 'sable.jar', 'simulated.jar', 'aeronautics.jar', 'offroad.jar',
            'dependency.jar', 'low.jar', 'optional.jar.disabled'})
        self.assertFalse((self.output / 'server.properties').exists())

    def test_voxy_opt_in_uses_only_verified_dh_pins(self):
        for name in cumcraft.VOXY_REMOVE | {'voxy-0.2.20-beta.jar', 'voxy-server-side-fabric.jar'}:
            self.add(name[:-4], ['client'], profiles=['voxy-opengl'])
        for name in cumcraft.VOXY_ADD:
            self.add(name[:-4], ['client'], profiles=['dh-opengl'])
        opt = '--voxy-without-shaders'
        self.reject('client', '--profile', 'low', opt)
        self.reject('server', '--profile', 'voxy-opengl', opt)
        with patch.dict(self.mods[next(iter(cumcraft.VOXY_ADD))], {'disabled': True}):
            self.reject('client', '--profile', 'voxy-opengl', opt)
        self.add('latest', ['client'], profiles=['test-only'])
        with patch.object(cumcraft, 'VOXY_PIN', self.mods['latest.jar']):
            names = self.build('client', '--profile', 'voxy-opengl', opt)
        self.assertTrue(cumcraft.VOXY_ADD <= names)
        self.assertFalse(cumcraft.VOXY_REMOVE & names)
        self.assertNotIn('voxy-0.2.20-beta.jar', names)
        self.assertTrue({'voxy-0.2.21-beta.jar', 'voxy-server-side-fabric.jar',
                         'sodium-fabric-0.9.4+mc26.3.jar', 'sodium-extra-fabric-0.9.7+mc26.3.jar'} <= names)
        self.assertNotIn('dh.jar', names)

    def test_voxy_iris_trial_uses_beta_1_without_incompatible_addons(self):
        for name in cumcraft.VOXY_REMOVE | {'voxy-0.2.20-beta.jar', 'voxy-server-side-fabric.jar'}:
            self.add(name[:-4], ['client'], profiles=['voxy-opengl'])
        for name in cumcraft.VOXY_ADD:
            self.add(name[:-4], ['client'], profiles=['dh-opengl'])
        opt = '--voxy-with-iris'
        self.reject('client', '--profile', 'low', opt)
        self.reject('server', '--profile', 'voxy-opengl', opt)
        self.reject('client', '--profile', 'voxy-opengl', opt, '--voxy-without-shaders')
        self.add('beta', ['client'], profiles=['test-only'])
        with patch.object(cumcraft, 'SODIUM_BETA_PIN', self.mods['beta.jar']):
            names = self.build('client', '--profile', 'voxy-opengl', opt)
        renderers = {name for name in names if name.startswith(
            ('sodium-', 'bbe-', 'moreculling-', 'iris-', 'EuphoriaPatcher-', 'voxy-'))}
        self.assertEqual(renderers, {
            'sodium-fabric-0.9.3-beta.1+mc26.3.jar',
            'iris-fabric-1.11.7+mc26.3.jar', 'EuphoriaPatcher-1.11.7-r5.10.1-fabric.jar',
            'voxy-0.2.20-beta.jar', 'voxy-server-side-fabric.jar',
        })

    def test_voxy_iris_trial_replaces_current_pack_renderer(self):
        for name in ('iris-fabric-1.11.7+mc26.3.jar', 'EuphoriaPatcher-1.11.7-r5.10.1-fabric.jar',
                     'voxy-0.2.20-beta.jar', 'voxy-server-side-fabric.jar', 'sodium-fabric-0.9.3-beta.3+mc26.3.jar',
                     'bbe-fabric-1.4.1+mc26.3-mod.jar', 'moreculling-fabric-26.3-1.9.2.jar'):
            self.add(name[:-4], ['client'], profiles=['voxy-opengl'])
        selected = dict(cumcraft.selected(self.mods, 'client', 'voxy-opengl'))
        trial = cumcraft.voxy_trial(self.mods, selected, True)
        self.assertEqual(set(selected) - set(trial), {
            'sodium-fabric-0.9.3-beta.3+mc26.3.jar', 'bbe-fabric-1.4.1+mc26.3-mod.jar',
            'moreculling-fabric-26.3-1.9.2.jar',
        })
        self.assertEqual(trial[cumcraft.SODIUM_BETA]['sha1'], '1e6aec741b4134258ba1d7d458bae96a2e8e187e')

    def test_voxy_trials_reject_mixed_renderer_pins(self):
        for name in ('iris-fabric-1.11.7+mc26.3.jar', 'EuphoriaPatcher-1.11.7-r5.10.1-fabric.jar',
                     'voxy-0.2.20-beta.jar', 'voxy-server-side-fabric.jar', 'sodium-fabric-0.9.3-beta.3+mc26.3.jar',
                     'bbe-fabric-1.4.1+mc26.3-mod.jar', 'moreculling-fabric-26.3-1.9.2.jar'):
            self.add(name[:-4], ['client'], profiles=['voxy-opengl', 'dh-opengl'])
        for name in cumcraft.VOXY_ADD - self.mods.keys():
            self.add(name[:-4], ['client'], profiles=['dh-opengl'])
        selected = dict(cumcraft.selected(self.mods, 'client', 'voxy-opengl'))
        extra = 'sodium-extra-fabric-0.9.7+mc26.3.jar'
        self.assertIn(extra, cumcraft.voxy_trial(self.mods, selected, False))
        for unexpected in (extra, 'sodium-fabric-0.9.4+mc26.3.jar', 'moreculling-fabric-26.3-1.9.1.jar'):
            with self.subTest(unexpected=unexpected), self.assertRaisesRegex(ValueError, 'pins changed'):
                cumcraft.voxy_trial(self.mods, selected | {unexpected: {}}, True)

    def test_client_defaults_and_multiline_description(self):
        self.add('presencefootsteps', ['client'])
        self.add('tweakeroo', ['client'])
        with ZipFile(self.manifest.parent.parent / 'suite/simulated.jar', 'w') as archive:
            archive.writestr('fabric.mod.json', '{"id":"simulated","description":"a\nb"}')
        self.build('client', '--profile', 'low')
        config = self.output / 'config'
        self.assertTrue((config / 'presencefootsteps').is_dir())
        self.assertEqual(json.loads((config / 'tweakeroo.json').read_text()), {})

    def test_server_and_no_reuse(self):
        self.add('vmp', ['server'])
        names = self.build('server')
        self.assertTrue({'dh.jar', 'serveronly.jar'} <= names)
        self.assertNotIn('low.jar', names)
        properties = (self.output / 'server.properties').read_text()
        self.assertIn('level-name=cumcraft-staging\n', properties)
        self.assertFalse((self.output / 'config/vmp.properties').exists())
        self.assertIn('server-ip=127.0.0.1\n', properties)
        world = self.output / 'cumcraft-staging'
        self.assertFalse(world.exists())
        world.mkdir()
        self.reject('server')
        self.assertTrue(world.is_dir())

    def reject(self, *args):
        with patch('sys.stderr', io.StringIO()), self.assertRaises(SystemExit) as error:
            self.build(*args)
        self.assertEqual(error.exception.code, 2)

    def test_reject_bad_download_and_clean_up(self):
        for field in ('size', 'hash', 'sha1', 'sha512'):
            with self.subTest(field=field), patch.dict(self.mods['serveronly.jar'], {field: 0}):
                self.reject('server')
                self.assertFalse(self.output.exists())

    def test_reject_duplicate_create_and_escaping_path(self):
        self.add('create', ['server'])
        self.reject('server')
        self.mods['../../escape.jar'] = self.mods.pop('create.jar')
        self.reject('server')
        self.assertFalse((self.output.parent / 'escape.jar').exists())

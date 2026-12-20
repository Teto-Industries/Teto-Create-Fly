import json
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / '.suite/aeronautics/simulated/build/resources/main'


class PortTest(unittest.TestCase):
    @unittest.skipUnless(RESOURCES.is_dir(), 'requires scripts/dev build')
    def test_transmission_model_parents(self):
        models = RESOURCES / 'assets/simulated/models'
        for name in ('gear', 'item'):
            with self.subTest(model=name):
                model = models / f'block/analog_transmission/{name}.json'
                namespace, path = json.loads(model.read_text())['parent'].split(':')
                parent = ROOT / f'src/client/resources/assets/{namespace}/models/{path}.json'
                self.assertTrue(parent.is_file(), parent)

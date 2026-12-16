"""Source-only framing tests: no assets, images, rendering or third-party imports."""
import ast
import json
from pathlib import Path
import subprocess
import unittest
from render_options import model_render_options


class RenderOptionsTests(unittest.TestCase):
    def test_legacy_defaults(self):
        self.assertEqual(model_render_options({'key': 'castle--citadel'}),
                         dict(size=(1200, 900), camera=(1, .85, -1.35), padding=.075, crop=True))
        self.assertEqual(model_render_options({'key': 'scene--village'})['size'], (1500, 1100))

    def test_explicit_framing(self):
        model = dict(key='fortress--whole-site', camera=[1, 4, -1.8],
                     render=dict(size=[1800, 1200], padding=.08, crop=False))
        self.assertEqual(model_render_options(model),
                         dict(size=(1800, 1200), camera=(1, 4, -1.8), padding=.08, crop=False))

    def test_producer_size_fallback_and_nested_override(self):
        # Supply scene producers can specify a wide top-level canvas. Preserve
        # it unless a view explicitly overrides it with nested render options.
        model = dict(key='scene--supply-flow', size=[1800, 760])
        self.assertEqual(model_render_options(model)['size'], (1800, 760))
        model['render'] = dict(size=[1400, 900], crop=False)
        self.assertEqual(model_render_options(model)['size'], (1400, 900))
        self.assertFalse(model_render_options(model)['crop'])
        with self.assertRaises(ValueError):
            model_render_options(dict(key='scene--supply-flow', size=[0, 760]))

    def test_actual_supply_producer_uses_wide_canvas_and_scene_adapter(self):
        root = Path(__file__).resolve().parents[2]
        recipe = subprocess.check_output(['node', '--input-type=module', '-e',
            "import {supplyFlowModel} from './tools/guidebook/supply-flow.mjs';"
            "console.log(JSON.stringify(supplyFlowModel({key:'scene--supply-flow',theme:'plains'})))"],
            cwd=root, text=True)
        model = json.loads(recipe)
        options = model_render_options(model)
        self.assertEqual(options['size'], (1800, 760))
        self.assertEqual(options['camera'], tuple(model['camera']))
        self.assertTrue(options['crop'])
        model['render'] = dict(size=[900, 500], padding=.1, crop=False)
        self.assertEqual(model_render_options(model),
                         dict(size=(900, 500), camera=tuple(model['camera']), padding=.1, crop=False))
        # Inspect the real driver without importing its render/write entrypoint.
        tree = ast.parse((root / 'tools/guidebook/illustrate.py').read_text())
        calls = [n for n in ast.walk(tree) if isinstance(n, ast.Call)
                 and isinstance(n.func, ast.Name) and n.func.id == 'draw']
        scene = next(n for n in calls if any(k.arg is None and isinstance(k.value, ast.Call)
                     and isinstance(k.value.func, ast.Name) and k.value.func.id == 'model_render_options'
                     for k in n.keywords))
        self.assertIsInstance(scene.args[2], ast.Lambda)
        self.assertEqual(ast.unparse(scene.args[2].body), 'scene_faces(model)')

    def test_invalid_framing_fails_before_render(self):
        for override in [dict(camera=[0, 1, 0]), dict(camera=[1, float('nan'), 1]),
                         dict(render=dict(size=[0, 10])), dict(render=dict(padding=.5)),
                         dict(render=dict(crop='false')), dict(render=dict(zoom=2))]:
            with self.subTest(override=override), self.assertRaises(ValueError):
                model_render_options(dict(key='fortress--whole-site', **override))


if __name__ == '__main__':
    unittest.main()

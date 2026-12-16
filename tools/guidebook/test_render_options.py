"""Source-only framing tests: no assets, images, rendering or third-party imports."""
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

    def test_invalid_framing_fails_before_render(self):
        for override in [dict(camera=[0, 1, 0]), dict(camera=[1, float('nan'), 1]),
                         dict(render=dict(size=[0, 10])), dict(render=dict(padding=.5)),
                         dict(render=dict(crop='false')), dict(render=dict(zoom=2))]:
            with self.subTest(override=override), self.assertRaises(ValueError):
                model_render_options(dict(key='fortress--whole-site', **override))


if __name__ == '__main__':
    unittest.main()

"""Per-model orthographic framing. Defaults preserve existing guide artwork."""
import math


def model_render_options(model):
    camera = model.get('camera', (1, .85, -1.35))
    if (len(camera) != 3 or any(not math.isfinite(n) for n in camera)
            or camera[0] ** 2 + camera[2] ** 2 == 0):
        raise ValueError('Camera needs a finite direction away from the vertical axis')
    options = model.get('render', {})
    if set(options) - {'size', 'padding', 'crop'}:
        raise ValueError('Unknown render framing option')
    size = options.get('size', model.get('size', (1500, 1100) if model['key'].startswith('scene--') else (1200, 900)))
    padding = options.get('padding', .075)
    crop = options.get('crop', True)
    if len(size) != 2 or any(type(n) is not int or n <= 0 for n in size):
        raise ValueError('Render size needs two positive pixel dimensions')
    if not math.isfinite(padding) or not 0 <= padding < .5 or type(crop) is not bool:
        raise ValueError('Invalid render padding/crop')
    # crop is only the raster alpha-trim switch; cellCrop is applied during
    # blueprint export, before projection, and is separately fingerprinted.
    return dict(size=tuple(size), camera=tuple(camera), padding=padding, crop=crop)

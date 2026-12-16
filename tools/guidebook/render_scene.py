"""Scene-only presentation effects. Native geometry/textures remain intact."""
import numpy as np
from PIL import ImageOps
from render_geometry import block_faces,entity_faces,cuboid
from render_materials import native_texture

def gray_face(face):
 texture=face['texture']
 gray=ImageOps.grayscale(texture).convert('RGBA')
 gray.putalpha(texture.getchannel('A'))
 return {**face,'texture':gray}

def hopper_faces(position,scale):
 # Native hopper: open rim, tapered bowl, narrow downward outlet. Its pinned
 # terrain textures are used rather than a gray primitive standing for goods.
 top=native_texture('hopper_top');outside=native_texture('hopper_outside')
 inside=native_texture('hopper_inside');p=np.array(position,dtype=float)
 def box(origin,size):
  yield from cuboid(p+np.array(origin)*scale,np.array(size)*scale,
                   lambda face,_:top if face=='up' else outside)
 for origin,size in [([0,.625,0],[1,.375,.125]),([0,.625,.875],[1,.375,.125]),
                     ([0,.625,.125],[.125,.375,.75]),([.875,.625,.125],[.125,.375,.75]),
                     ([.375,0,.375],[.25,.25,.25])]:
  yield from box(origin,size)
 # Frustum sides, with real hopper outside UVs; inward basin remains open.
 a,b,c,d=.125,.875,.375,.625
 for corners,normal in [([(a,.625,a),(b,.625,a),(d,.25,c),(c,.25,c)],(0,.555,-.832)),
                        ([(b,.625,b),(a,.625,b),(c,.25,d),(d,.25,d)],(0,.555,.832)),
                        ([(b,.625,a),(b,.625,b),(d,.25,d),(d,.25,c)],(.832,.555,0)),
                        ([(a,.625,b),(a,.625,a),(c,.25,c),(c,.25,d)],(-.832,.555,0))]:
  # Split the trapezoid into UV-mapped triangles for the scene rasterizer.
  vertices=p+np.array(corners)*scale
  for ids in [(0,1,2),(0,2,3)]:
   yield {'v':vertices[list(ids)],'n':np.array(normal),'uv':np.array([(0,0),(16,0),(16,16),(0,16)],float)[list(ids)],'texture':outside,'triangle':True,'double':True}
 yield from cuboid(p+np.array([.375,.25,.375])*scale,np.array([.25,.015,.25])*scale,
                   lambda *_:inside)

def scene_faces(model):
 world={tuple(b[:3]):b[3] for b in model['blocks']}
 gray={tuple(p) for p in model.get('grayBlocks',[])}
 for block in model['blocks']:
  for face in block_faces(block,world,model.get('theme','plains')):
   yield gray_face(face) if tuple(block[:3]) in gray else face
 for prop in model.get('props',[]):
  if prop['kind']!='hopper':raise ValueError('Unknown scene prop '+prop['kind'])
  yield from hopper_faces(prop['position'],prop['scale'])
 for entity in model.get('entities',[]):yield from entity_faces(**entity)

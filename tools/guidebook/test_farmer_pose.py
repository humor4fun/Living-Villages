"""Source-only native portrait checks. No rasterizer calls or image writes.

Requires the locked native asset cache plus Pillow/NumPy. These geometric
checks do not establish the appearance of the eventual portrait or scene.
"""
import ast
import hashlib
import unittest
from unittest.mock import patch
import numpy as np
from render_geometry import (CACHE, ROOT, entity_faces, entity_geometry,
                             entity_skin, illustration_pose, model_faces)
from render_materials import LOCK, load_image


def cameras(source=None):
 tree=ast.parse(source if source is not None else (ROOT/'tools/guidebook/illustrate.py').read_text())
 draw=next(n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name=='draw')
 # Defaults align with the final positional parameters, not a fixed index:
 # new padding/crop parameters must not become the actual scene camera.
 parameters=draw.args.posonlyargs+draw.args.args
 defaults=dict(zip((a.arg for a in parameters[-len(draw.args.defaults):]),draw.args.defaults))
 scene=ast.literal_eval(defaults['camera'])
 portrait=next(ast.literal_eval(k.value) for n in ast.walk(tree)
               if isinstance(n,ast.Call) and isinstance(n.func,ast.Name) and n.func.id=='draw'
               for k in n.keywords if k.arg=='camera' and isinstance(k.value,ast.Tuple))
 return portrait,scene


def blocks_ray(face,point,eye):
 # Solve a ray/quad intersection, then sample the actual layered UV alpha.
 v=face['v'];a=v[1]-v[0];b=v[3]-v[0]
 try:s,t,distance=np.linalg.solve(np.column_stack((a,b,-eye)),point-v[0])
 except np.linalg.LinAlgError:return False
 if not (0<=s<=1 and 0<=t<=1 and distance>1e-6):return False
 uv=face['uv'];u,w=uv[0]+s*(uv[1]-uv[0])+t*(uv[3]-uv[0]);im=face['texture']
 return im.getpixel((int(np.floor(u))%im.width,int(np.floor(w))%im.height))[3]>5


class FarmerPoseTests(unittest.TestCase):
 def test_camera_lookup_tracks_named_parameter_with_trailing_defaults(self):
  source="def draw(key,camera=(.3,.8,-2),padding=.075,crop=True):pass\ndraw('portrait',camera=(.8,.45,-2.5))"
  portrait,scene=cameras(source)
  self.assertEqual(scene,(.3,.8,-2))
  self.assertEqual(portrait,(.8,.45,-2.5))
  self.assertNotEqual(cameras(source.replace('(.3,.8,-2)','(.4,.9,-3)'))[1],scene)

 def test_locked_native_inputs_and_layered_face_are_preserved(self):
  paths=['resource_pack/models/entity/villager_v2.geo.json',
         'resource_pack/animations/villager.animation.json']+[
         'resource_pack/textures/entity/villager2/'+p for p in
         ['villager.png','biomes/biome_plains.png','biomes/biome_taiga.png','professions/farmer.tga']]
  for path in paths:
   entry=next(a for a in LOCK['assets'] if a['path']==path)
   self.assertEqual(hashlib.sha256((CACHE/path).read_bytes()).hexdigest(),entry['sha256'],path)
  for raider in [False,True]:
   skin=entity_skin('caravan_crew','farmer',raider=raider)
   layers=[load_image('textures/entity/villager2/'+p) for p in
           ['villager','biomes/biome_taiga' if raider else 'biomes/biome_plains','professions/farmer']]
   expected=layers[0].copy()
   for layer in layers[1:]:expected.alpha_composite(layer)
   self.assertEqual(skin.tobytes(),expected.tobytes())
   # Native green eye texels remain exposed by the outfit layers.
   for x in [10,13]:self.assertEqual(skin.getpixel((x,14)),layers[0].getpixel((x,14)))

 def test_brim_is_horizontal_full_size_and_only_changed_bone(self):
  geometry=entity_geometry('caravan_crew');skin=entity_skin('caravan_crew','farmer')
  raw=list(model_faces(geometry,lambda *_:skin))
  fixed=list(model_faces(geometry,lambda *_:skin,pose=illustration_pose('caravan_crew','farmer')))
  changed=[i for i,(a,b) in enumerate(zip(raw,fixed)) if not np.allclose(a['v'],b['v'])]
  brim=next(b for b in geometry['bones'] if b['name']=='brim')
  start=sum(len(b.get('cubes',[]))*6 for b in geometry['bones'][:geometry['bones'].index(brim)])
  self.assertEqual(changed,list(range(start,start+6)))
  vertices=np.concatenate([f['v'] for f in fixed[start:start+6]])
  width,height,depth=np.ptp(vertices,axis=0)
  self.assertGreater(width,16);self.assertGreater(depth,16);self.assertLess(height,1.3)
  self.assertGreater(vertices[:,1].min(),28,'Brim must sit above the native eye row')
  for a,b in zip(raw,fixed):
   np.testing.assert_array_equal(a['uv'],b['uv']);self.assertIs(a['texture'],b['texture'])
   np.testing.assert_allclose(np.linalg.norm(np.roll(a['v'],-1,axis=0)-a['v'],axis=1),
                              np.linalg.norm(np.roll(b['v'],-1,axis=0)-b['v'],axis=1))

 def test_actual_camera_rays_reveal_face_without_reversing_view(self):
  # Eye centers follow the native head north-face UVs; lower cheek samples
  # also cover the elevated scene view, where the real brim can shade eyes.
  points=[np.array([x,y,-4])/16 for y in [27.5,25.5] for x in [-2.5,2.5]]
  for raider in [False,True]:
   fixed=list(entity_faces('caravan_crew','farmer',raider=raider))
   with patch('render_geometry.illustration_pose',return_value={}):
    raw=list(entity_faces('caravan_crew','farmer',raider=raider))
   for index,camera in enumerate(cameras()):
    eye=np.array(camera);eye=eye/np.linalg.norm(eye)
    self.assertGreater(np.dot([0,0,-1],eye),.7,'Camera must face the native face')
    blocked=lambda faces:[any(blocks_ray(f,p,eye) for f in faces) for p in points]
    before,after=blocked(raw),blocked(fixed)
    self.assertTrue(all(before),'Regression witness: original brim hides these face samples')
    self.assertLess(sum(after),sum(before))
    if index==0:self.assertFalse(any(after),'Portrait eyes and cheeks must clear the brim')

 def test_unrelated_portraits_and_scene_placement_are_unchanged(self):
  for kind,roles in [('caravan_crew',['worker','trader','guard','blacksmith']),
                     ('resident',['farmer','explorer']),('builder',['citizen']),
                     ('merchant',['citizen']),('pillager_resident',['citizen'])]:
   for role in roles:
    for raider in [False,True]:
     args=dict(kind=kind,role=role,raider=raider)
     fixed=list(entity_faces(**args))
     with patch('render_geometry.illustration_pose',return_value={}):raw=list(entity_faces(**args))
     self.assertEqual(len(fixed),len(raw))
     for a,b in zip(raw,fixed):
      for key in ['v','n','uv']:np.testing.assert_array_equal(a[key],b[key])
      self.assertEqual(a['texture'].tobytes(),b['texture'].tobytes())
  # The same corrected source feeds portraits and translated caravan scenes.
  origin=list(entity_faces('caravan_crew','farmer'))
  placed=list(entity_faces('caravan_crew','farmer',position=(6,1,26)))
  for a,b in zip(origin,placed):np.testing.assert_allclose(b['v'],a['v']+[6,1,26])


if __name__=='__main__':unittest.main()

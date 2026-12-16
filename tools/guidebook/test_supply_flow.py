"""Source/face checks only: never rasterize, write images or generate the guide."""
import unittest
from unittest.mock import patch
import numpy as np
from PIL import Image
from render_scene import gray_face,hopper_faces,scene_faces

class SupplyFlowTests(unittest.TestCase):
 def test_gray_preserves_native_alpha_uv_and_geometry_without_mutating_texture(self):
  texture=Image.new('RGBA',(2,2),(100,200,30,91))
  face={'texture':texture,'v':object(),'uv':object(),'n':object()}
  gray=gray_face(face)
  self.assertEqual(gray['texture'].getpixel((0,0)),(151,151,151,91))
  self.assertEqual(texture.getpixel((0,0)),(100,200,30,91))
  for key in ['v','uv','n']:self.assertIs(gray[key],face[key])
 def test_only_selected_blocks_are_desaturated_and_default_faces_are_unchanged(self):
  face={'texture':Image.new('RGBA',(1,1),'red')}
  model={'blocks':[[0,0,0,'minecraft:oak_log'],[1,0,0,'minecraft:oak_log']]}
  with patch('render_scene.block_faces',return_value=[face]):
   self.assertTrue(all(f is face for f in scene_faces(model)))
   faces=list(scene_faces({**model,'grayBlocks':[[1,0,0]]}))
  self.assertIs(faces[0],face);self.assertIsNot(faces[1],face)
 def test_native_hopper_has_scaled_open_rim_taper_and_outlet_with_pinned_textures(self):
  textures={name:Image.new('RGBA',(16,16),'white') for name in ['hopper_top','hopper_outside','hopper_inside']}
  with patch('render_scene.native_texture',side_effect=textures.__getitem__) as lookup:
   faces=list(hopper_faces([9,0,8],3))
  self.assertEqual(lookup.call_count,3)
  vertices=np.concatenate([f['v'] for f in faces])
  np.testing.assert_allclose(vertices.min(axis=0),[9,0,8]);np.testing.assert_allclose(vertices.max(axis=0),[12,3,11])
  triangles=[f for f in faces if f.get('triangle')]
  self.assertEqual(len(triangles),8)
  for face in triangles:
   self.assertGreater(np.linalg.norm(np.cross(face['v'][1]-face['v'][0],face['v'][2]-face['v'][0])),0)
   self.assertEqual(face['uv'].shape,(3,2));self.assertIs(face['texture'],textures['hopper_outside'])
  self.assertTrue(any(f['texture'] is textures['hopper_inside'] for f in faces))
  # No full top face closes the open funnel mouth.
  self.assertFalse(any(np.allclose(f['v'][:,1],3) and np.ptp(f['v'][:,0])>2 and np.ptp(f['v'][:,2])>2 for f in faces))
 def test_unknown_props_fail_instead_of_falling_back_to_generic_shapes(self):
  with self.assertRaises(ValueError):list(scene_faces({'blocks':[],'props':[{'kind':'unknown'}]}))
 def test_real_pinned_hopper_textures_resolve_without_rasterizing(self):
  faces=list(hopper_faces([0,0,0],1))
  for face in faces:
   pixels=np.asarray(face['texture'])
   self.assertEqual(pixels.shape,(16,16,4))
   self.assertGreater(len(np.unique(pixels.reshape(-1,4),axis=0)),1)

if __name__=='__main__':unittest.main()

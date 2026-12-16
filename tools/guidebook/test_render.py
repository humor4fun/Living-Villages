"""Renderer invariants: depth, UV orientation, alpha and actual custom geometry."""
import unittest,tempfile
from pathlib import Path
import numpy as np
from PIL import Image
from render_raster import render
class RasterTests(unittest.TestCase):
 def plane(self,z,pixels):
  return {'v':np.array([[-1,1,z],[1,1,z],[1,-1,z],[-1,-1,z]],float),'n':np.array([0,0,1]),'uv':np.array([[0,0],[2,0],[2,2],[0,2]],float),'texture':Image.fromarray(np.array(pixels,np.uint8))}
 def image(self,faces):
  with tempfile.TemporaryDirectory() as d:
   path=Path(d)/'art.png';render(faces,path,size=(80,80),camera=(0,0,1),shadow=False,padding=.1,crop=False);return np.array(Image.open(path))
 def solid(self,c):return [[c,c],[c,c]]
 def test_opaque_depth_is_independent_of_submission_order(self):
  near=self.plane(1,self.solid([0,0,255,255]));far=self.plane(0,self.solid([255,0,0,255]))
  for faces in [[near,far],[far,near]]:
   pixel=self.image(faces)[40,40];self.assertGreater(pixel[2],150);self.assertEqual(pixel[0],0)
 def test_uv_quadrants_keep_their_orientation(self):
  image=self.image([self.plane(0,[[[255,0,0,255],[0,255,0,255]],[[0,0,255,255],[255,255,0,255]]])]);self.assertGreater(image[20,20,0],150);self.assertGreater(image[20,60,1],150);self.assertGreater(image[60,20,2],150);self.assertGreater(image[60,60,0],150)
 def test_transparent_texels_reveal_the_opaque_model_behind(self):
  front=self.plane(1,[[[255,0,0,255],[255,0,0,0]],[[255,0,0,0],[255,0,0,0]]]);back=self.plane(0,self.solid([0,0,255,255]));image=self.image([front,back]);self.assertGreater(image[20,20,0],150);self.assertGreater(image[60,60,2],150)
 def test_waterlike_alpha_blends_with_the_model_behind(self):
  image=self.image([self.plane(0,self.solid([0,0,255,255])),self.plane(1,self.solid([255,0,0,128]))]);self.assertGreater(image[40,40,0],60);self.assertGreater(image[40,40,2],60);self.assertEqual(image[40,40,3],255)
class AssetGeometryTests(unittest.TestCase):
 def test_roof_stairs_follow_all_four_rise_directions(self):
  from render_geometry import _shape
  for direction,expected in [(0,[.5,.5,0]),(1,[0,.5,0]),(2,[0,.5,.5]),(3,[0,.5,0])]:
   shapes=_shape('minecraft:oak_stairs',{'weirdo_direction':direction},{})
   self.assertEqual(shapes[1][0],expected);self.assertAlmostEqual(sum(np.prod(size) for _,size in shapes),.75)
 def test_slabs_and_panes_keep_their_real_dimensions(self):
  from render_geometry import _shape
  self.assertEqual(_shape('minecraft:oak_slab',{'minecraft:vertical_half':'top'},{})[0],([0,.5,0],[1,.5,1]))
  pane=_shape('minecraft:glass_pane',{}, {(1,0,0):'minecraft:stone_bricks',(-1,0,0):'minecraft:glass_pane'})
  self.assertEqual(len(pane),3);self.assertEqual(pane[0][1],[.125,1,.125])
 def test_horizontal_logs_use_end_grain_on_the_beam_ends(self):
  from render_materials import face_alias
  self.assertEqual(face_alias('minecraft:oak_log','east',{'pillar_axis':'x'}),face_alias('minecraft:oak_log','up',{'pillar_axis':'y'}))
  self.assertEqual(face_alias('minecraft:oak_log','up',{'pillar_axis':'x'}),face_alias('minecraft:oak_log','north',{'pillar_axis':'y'}))
 def test_earth_paths_have_their_lowered_walking_surface(self):
  from render_geometry import _shape
  self.assertEqual(_shape('minecraft:grass_path',{},{}),[([0,0,0],[1,15/16,1])])
 def test_stump_uses_the_authored_three_quarter_height(self):
  from render_geometry import custom_block
  faces=list(custom_block('living_villages:oak_stump',(0,0,0)));v=np.concatenate([f['v'] for f in faces]);self.assertAlmostEqual(v[:,1].max(),.75);self.assertAlmostEqual(v[:,0].max()-v[:,0].min(),1);self.assertGreater(len(np.unique(np.asarray(faces[0]['texture']).reshape(-1,4),axis=0)),4)
 def test_paver_inset_points_at_all_six_faces_without_leaving_the_full_cube(self):
  from unittest.mock import patch
  from render_geometry import custom_block,NORMALS
  # Identify the actual light material, independent of its texture colors.
  stone=Image.new('RGBA',(16,16),'gray');light=Image.new('RGBA',(16,16),'yellow')
  for direction,normal in NORMALS.items():
   with patch('render_geometry.native_texture',side_effect=lambda alias:light if alias=='glowstone' else stone):
    faces=list(custom_block('living_villages:light_paver',(2,3,4),{'living_villages:light_face':direction}))
   vertices=np.concatenate([f['v'] for f in faces]);np.testing.assert_allclose(vertices.min(axis=0),[2,3,4],atol=1e-9);np.testing.assert_allclose(vertices.max(axis=0),[3,4,5],atol=1e-9)
   inset=[f for f in faces if f['texture'] is light and np.dot(f['n'],normal)>.99]
   self.assertEqual(len(inset),1)
   np.testing.assert_allclose(inset[0]['v'].mean(axis=0),np.array([2.5,3.5,4.5])+np.array(normal)*.5,atol=1e-9)
 def test_native_general_pose_puts_folded_arms_in_front(self):
  from render_geometry import entity_faces
  vertices=np.concatenate([f['v'] for f in entity_faces('resident','explorer')]);arms=vertices[(vertices[:,1]>.9)&(vertices[:,1]<1.4)];self.assertLess(arms[:,2].min(),-.3)
 def test_missing_materials_fail_instead_of_using_a_schematic_color(self):
  from render_materials import face_alias
  with self.assertRaises(KeyError):face_alias('minecraft:nonexistent_guide_block','up')
if __name__=='__main__':unittest.main()

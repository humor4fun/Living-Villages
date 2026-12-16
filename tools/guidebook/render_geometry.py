"""Bedrock cuboids, model UVs, block states and native entity rest poses."""
import json,math,fnmatch
from functools import lru_cache
from pathlib import Path
import numpy as np
from PIL import Image
from render_materials import ROOT,CACHE,jsonc,block_texture,native_texture,load_image
NORMALS={'north':(0,0,-1),'south':(0,0,1),'east':(1,0,0),'west':(-1,0,0),'up':(0,1,0),'down':(0,-1,0)}
FULL_EXCEPT={'grass_path','bed','chest','anvil','lantern','torch','bell','lectern','brewing_stand','cauldron','grindstone','ladder','iron_bars','web','poppy','dandelion','deadbush','fern','stone_button','stone_pressure_plate','enchanting_table','composter'}
def full(name):return name.startswith('minecraft:') and name.split(':')[1] not in FULL_EXCEPT and not any(s in name for s in ['_fence','_door','_carpet','_leaves','_stairs','_slab','_wall','glass','water'])
def matrix(rotation=(0,0,0),pivot=(0,0,0)):
 x,y,z=np.radians([-rotation[0],-rotation[1],rotation[2]]);cx,sx=math.cos(x),math.sin(x);cy,sy=math.cos(y),math.sin(y);cz,sz=math.cos(z),math.sin(z)
 r=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
 m=np.eye(4);m[:3,:3]=r;m[:3,3]=np.array(pivot)-r@np.array(pivot);return m

def cuboid(origin,size,textures,uv=None,transform=None,inflate=0,mirror=False,skip=()):
 x,y,z=origin;w,h,d=size;u0,v0=(uv if isinstance(uv,list) else [0,0]);x0,y0,z0=x-inflate,y-inflate,z-inflate;x1,y1,z1=x+w+inflate,y+h+inflate,z+d+inflate
 positions={'north':[(x1,y1,z0),(x0,y1,z0),(x0,y0,z0),(x1,y0,z0)],'south':[(x0,y1,z1),(x1,y1,z1),(x1,y0,z1),(x0,y0,z1)],'east':[(x1,y1,z1),(x1,y1,z0),(x1,y0,z0),(x1,y0,z1)],'west':[(x0,y1,z0),(x0,y1,z1),(x0,y0,z1),(x0,y0,z0)],'up':[(x0,y1,z0),(x1,y1,z0),(x1,y1,z1),(x0,y1,z1)],'down':[(x0,y0,z1),(x1,y0,z1),(x1,y0,z0),(x0,y0,z0)]}
 boxes={'west':(u0,v0+d,d,h),'north':(u0+d,v0+d,w,h),'east':(u0+d+w,v0+d,d,h),'south':(u0+2*d+w,v0+d,w,h),'up':(u0+d,v0,w,d),'down':(u0+d+w,v0,w,d)}
 for face,coords in positions.items():
  if face in skip:continue
  texture=textures(face,uv.get(face,{}).get('material_instance','*') if isinstance(uv,dict) else '*')
  if texture is None:continue
  if isinstance(uv,dict):
   spec=uv.get(face)
   if spec is None:continue
   (u,v),(du,dv)=spec['uv'],spec.get('uv_size',{'up':(w,d),'down':(w,d),'north':(w,h),'south':(w,h),'east':(d,h),'west':(d,h)}[face])
  elif isinstance(uv,list):u,v,du,dv=boxes[face]
  else:u,v,du,dv=0,0,texture.width,texture.height
  if mirror:u+=du;du=-du
  vertices=np.array(coords,dtype=float);normal=np.array(NORMALS[face],dtype=float)
  if transform is not None:vertices=np.c_[vertices,np.ones(4)]@transform.T;vertices=vertices[:,:3];normal=transform[:3,:3]@normal;normal/=max(np.linalg.norm(normal),1e-9)
  yield {'v':vertices,'n':normal,'uv':np.array([(u,v),(u+du,v),(u+du,v+dv),(u,v+dv)],dtype=float),'texture':texture}

CUSTOM={}
for file in (ROOT/'packs/living_villages_rp/models/blocks').glob('*.json'):
 for g in jsonc(file).get('minecraft:geometry',[]):CUSTOM[g['description']['identifier']]=g
BLOCK_DEFS={jsonc(p)['minecraft:block']['description']['identifier']:jsonc(p)['minecraft:block'] for p in (ROOT/'packs/living_villages_bp/blocks').glob('*.json')}
def model_faces(geometry,textures,position=(0,0,0),scale=1,hidden=(),rotation=(0,0,0),pose=None):
 pose=pose or {}
 bones=geometry['bones'];by_name={b['name']:b for b in bones};matrices={}
 def bone_matrix(b):
  if b['name'] in matrices:return matrices[b['name']]
  override=pose.get(b['name'],{});m=matrix(override.get('rotation',b.get('rotation',(0,0,0))),b.get('pivot',(0,0,0)));m[:3,3]+=override.get('position',(0,0,0))
  if b.get('parent') in by_name:m=bone_matrix(by_name[b['parent']])@m
  matrices[b['name']]=m;return m
 outer=matrix(rotation);outer[:3,:3]*=scale;outer[:3,3]+=position
 for bone in bones:
  if bone.get('neverRender') or any(fnmatch.fnmatch(bone['name'],p) for p in hidden):continue
  for cube in bone.get('cubes',[]):
   m=outer@bone_matrix(bone)
   if cube.get('rotation'):m=m@matrix(cube['rotation'],cube.get('pivot',(0,0,0)))
   yield from cuboid(cube['origin'],cube['size'],textures,cube.get('uv'),m,cube.get('inflate',bone.get('inflate',0)),cube.get('mirror',bone.get('mirror',False)))
def custom_block(type_id,position,states=None):
 definition=BLOCK_DEFS[type_id];c=dict(definition['components'])
 # Resolve the paver's authored state permutation; missing states use the first
 # declared value, matching native legacy/default placement.
 if type_id=='living_villages:light_paver':
  face=(states or {}).get('living_villages:light_face',definition['description']['states']['living_villages:light_face'][0])
  for permutation in definition.get('permutations',[]):
   if permutation['condition']=="q.block_state('living_villages:light_face') == '"+face+"'":c.update(permutation['components'])
 materials=c['minecraft:material_instances'];g=CUSTOM.get(c['minecraft:geometry'])
 def texture(face,material):return native_texture(materials.get(material,materials['*'])['texture'])
 if c['minecraft:geometry']=='minecraft:geometry.full_block':yield from cuboid(position,[1,1,1],texture);return
 p=np.array(position)+[.5,0,.5]
 if 'minecraft:transformation' not in c:yield from model_faces(g,texture,p,1/16);return
 transform=matrix(c.get('minecraft:transformation',{}).get('rotation',(0,0,0)),np.array(position)+[.5,.5,.5])
 for face in model_faces(g,texture,p,1/16):
  face['v']=(np.c_[face['v'],np.ones(4)]@transform.T)[:,:3];face['n']=transform[:3,:3]@face['n'];yield face

def _shape(name,states,neighbours):
 n=name.removeprefix('minecraft:');unit=1/16
 if n=='grass_path':return [([0,0,0],[1,15*unit,1])]
 if n.endswith('_slab'):return [([0,.5 if states.get('minecraft:vertical_half')=='top' else 0,0],[1,.5,1])]
 if n.endswith('_stairs'):
  direction=states.get('weirdo_direction',0);upper=states.get('upside_down_bit',False)
  origin=[.5 if direction==0 else 0,0 if upper else .5,.5 if direction==2 else 0];size=[.5 if direction in [0,1] else 1,.5,.5 if direction in [2,3] else 1]
  return [([0,.5 if upper else 0,0],[1,.5,1]),(origin,size)]
 if n.endswith('_wall') or n=='glass_pane':
  wall=n.endswith('_wall');width=8*unit if wall else 2*unit;edge=(1-width)/2;shapes=[([edge,0,edge],[width,1,width])]
  for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]:
   other=neighbours.get((dx,0,dz),'')
   if full(other) or other.endswith(('_wall','_pane')) or other=='minecraft:iron_bars':shapes.append(([.5 if dx>0 else 0 if dx<0 else edge,0,.5 if dz>0 else 0 if dz<0 else edge],[.5 if dx else width,.875 if wall else 1,.5 if dz else width]))
  return shapes
 if n.endswith('_carpet'):return [([0,0,0],[1,unit,1])]
 if n.endswith('_pressure_plate'):return [([unit,0,unit],[14*unit,unit,14*unit])]
 if n.endswith('_button'):
  if states.get('facing_direction')==2:return [([5*unit,6*unit,14*unit],[6*unit,4*unit,2*unit])]
  return [([5*unit,6*unit,0],[6*unit,4*unit,2*unit])]
 if n.endswith('_door'):
  direction=states.get('minecraft:cardinal_direction','south');return [([0,0,0],[3*unit,1,1])] if direction in ['east','west'] else [([0,0,0],[1,1,3*unit])]
 if n.endswith('_fence_gate') or n=='fence_gate':
  axis=states.get('minecraft:cardinal_direction','south');shapes=[([0,0,7*unit],[2*unit,1,2*unit]),([14*unit,0,7*unit],[2*unit,1,2*unit])]
  if not states.get('open_bit'):shapes += [([2*unit,6*unit,7*unit],[12*unit,3*unit,2*unit]),([2*unit,12*unit,7*unit],[12*unit,3*unit,2*unit])]
  return [([o[2],o[1],o[0]],[s[2],s[1],s[0]]) for o,s in shapes] if axis in ['east','west'] else shapes
 if n.endswith('_fence'):
  shapes=[([6*unit,0,6*unit],[4*unit,1,4*unit])]
  for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]:
   other=neighbours.get((dx,0,dz),'')
   if other and (full(other) or '_fence' in other):
    for y in [6*unit,12*unit]:shapes.append(([.5 if dx>0 else 0 if dx<0 else 7*unit,y,.5 if dz>0 else 0 if dz<0 else 7*unit],[.5 if dx else 2*unit,3*unit,.5 if dz else 2*unit]))
  return shapes
 if n=='chest':return [([unit,0,unit],[14*unit,14*unit,14*unit]),([7*unit,7*unit,0],[2*unit,4*unit,unit])]
 if n=='lantern':return [([5*unit,unit,5*unit],[6*unit,7*unit,6*unit]),([6*unit,8*unit,6*unit],[4*unit,2*unit,4*unit]),([7*unit,10*unit,7*unit],[2*unit,4*unit,2*unit])]
 if n=='torch':return [([7*unit,0,7*unit],[2*unit,10*unit,2*unit])]
 if n=='ladder':return [([0,0,15*unit if states.get('facing_direction')==2 else 0],[1,1,unit])]
 if n=='iron_bars':return [([7*unit,0,0],[2*unit,1,1]),([0,0,7*unit],[1,1,2*unit])]
 if n=='anvil':return [([2*unit,0,3*unit],[12*unit,4*unit,10*unit]),([4*unit,4*unit,6*unit],[8*unit,5*unit,4*unit]),([0,9*unit,3*unit],[1,7*unit,10*unit])]
 if n=='enchanting_table':return [([0,0,0],[1,.75,1])]
 if n=='lectern':return [([0,0,0],[1,2*unit,1]),([5*unit,2*unit,5*unit],[6*unit,10*unit,6*unit]),([0,12*unit,0],[1,3*unit,1])]
 if n in ['composter','cauldron']:
  return [([0,0,0],[1,3*unit,1]),([0,3*unit,0],[2*unit,13*unit,1]),([14*unit,3*unit,0],[2*unit,13*unit,1]),([2*unit,3*unit,0],[12*unit,13*unit,2*unit]),([2*unit,3*unit,14*unit],[12*unit,13*unit,2*unit])]
 if n=='brewing_stand':return [([1*unit,0,1*unit],[14*unit,2*unit,14*unit]),([7*unit,2*unit,7*unit],[2*unit,12*unit,2*unit])]
 if n=='bell':return [([5*unit,3*unit,5*unit],[6*unit,7*unit,6*unit]),([4*unit,3*unit,4*unit],[8*unit,2*unit,8*unit]),([2*unit,12*unit,6*unit],[12*unit,2*unit,4*unit]),([2*unit,0,6*unit],[2*unit,12*unit,4*unit])]
 if n=='grindstone':return [([2*unit,0,6*unit],[2*unit,12*unit,4*unit]),([12*unit,0,6*unit],[2*unit,12*unit,4*unit]),([4*unit,4*unit,2*unit],[8*unit,12*unit,12*unit])]
 return [([0,0,0],[1,1,1])]

def block_faces(block,world,theme='plains'):
 x,y,z,name=block[:4];states=block[4] if len(block)>4 else {};p=np.array([x,y,z],dtype=float)
 if name.startswith('living_villages:'):yield from custom_block(name,p,states);return
 n=name.split(':')[1]
 if n in ['poppy','dandelion','deadbush','fern','web','wheat']:
  im=block_texture(name,'north',states,theme)
  for corners in [[(0,1,0),(1,1,1),(1,0,1),(0,0,0)],[(1,1,0),(0,1,1),(0,0,1),(1,0,0)]]:
   v=np.array(corners)+p;yield {'v':v,'n':np.array([0,.7,-.7]),'uv':np.array([(0,0),(im.width,0),(im.width,im.height),(0,im.height)],dtype=float),'texture':im,'double':True}
  return
 if n=='bed':
  im=load_image('textures/entity/bed/red');head=states.get('head_piece_bit',False);top=im.crop((6,6 if head else 28,22,22 if head else 44));side=im.crop((0,6 if head else 28,6,22 if head else 44)).rotate(90,expand=True);wood=native_texture('wood_oak')
  yield from cuboid(p+[0,3/16,0],[1,6/16,1],lambda face,mat:top if face=='up' else side if face in ['north','south','east','west'] else wood)
  for dx in [0,13/16]:yield from cuboid(p+[dx,0,13/16 if head else 0],[3/16,3/16,3/16],lambda *_:wood)
  return
 neighbours={delta:world.get((x+delta[0],y+delta[1],z+delta[2]),'') for delta in NORMALS.values()}
 skip=[f for f,delta in NORMALS.items() if full(name) and full(neighbours[delta])]
 def texture(face,mat):return block_texture(name,face,states,theme)
 for origin,size in _shape(name,states,neighbours):
  uv=None
  if n.endswith(('_stairs','_slab','_wall')) or n=='glass_pane':
   ox,oy,oz=origin;w,h,d=size
   uv={}
   for face in NORMALS:
    im=texture(face,'*');a,b,c,e=(ox,1-oy-h,w,h) if face in ['north','south'] else (oz,1-oy-h,d,h) if face in ['east','west'] else (ox,oz,w,d)
    uv[face]={'uv':[a*im.width,b*im.height],'uv_size':[c*im.width,e*im.height]}
  yield from cuboid(p+origin,size,texture,uv=uv,skip=skip if origin==[0,0,0] and size==[1,1,1] else ())

@lru_cache(None)
def entity_geometry(kind):
 if kind.startswith('quarry_'):
  data=jsonc(ROOT/'packs/living_villages_rp/models/entity/quarry_visual.geo.json')
  return next(g for g in data['minecraft:geometry'] if g['description']['identifier']=='geometry.living_villages.'+kind)
 file=CACHE/'resource_pack/models/entity'/({'resident':'villager_v2','builder':'villager_v2','merchant':'villager_v2','caravan_crew':'villager_v2','pillager_resident':'pillager','pillager_builder':'pillager','caravan_llama':'llama'}[kind]+'.geo.json')
 data=jsonc(file)
 return data['minecraft:geometry'][0] if 'minecraft:geometry' in data else next(v for k,v in data.items() if k.startswith('geometry.'))
@lru_cache(None)
def entity_skin(kind,role='citizen',biome='plains',raider=False):
 client=jsonc(ROOT/'packs/living_villages_rp/entity'/(kind+'.entity.json'))['minecraft:client_entity']['description'];textures=client['textures']
 if kind.startswith('quarry_') or kind in ['builder','merchant','pillager_builder']:return load_image(textures['default'])
 if kind=='caravan_llama':return load_image(textures['raider' if raider else 'fur'])
 if kind=='pillager_resident':layers=[textures['default'],textures[role]]
 elif kind=='caravan_crew':layers=[textures['base'],textures['raider' if raider else 'clothes'],textures.get(role,textures['trader'])]
 else:layers=[textures['base'],textures[biome],textures[role]]
 result=load_image(layers[0]).copy()
 for layer in layers[1:]:result.alpha_composite(load_image(layer))
 return result

def illustration_pose(kind,role):
 # The pinned villager mesh authors the brim as a vertical 16x16x1 slab
 # around the head pivot. Its rest transform is absent from general idle.
 # Lay that same slab across the farmer's crown, retaining its UVs and size.
 # Keep this guide correction scoped to the affected convoy appearance.
 return {'brim':{'rotation':[-90,0,0]}} if (kind,role)==('caravan_crew','farmer') else {}

def entity_faces(kind='resident',role='citizen',biome='plains',raider=False,position=(0,0,0),rotation=(0,0,0),cargo=3):
 geometry=entity_geometry(kind);skin=entity_skin(kind,role,biome,raider);scale=(.9375 if kind in ['resident','builder','merchant'] else 1)/16
 client=jsonc(ROOT/'packs/living_villages_rp/entity'/(kind+'.entity.json'))['minecraft:client_entity']['description'];pose={}
 if 'animation.villager.general' in client.get('animations',{}).values():
  animation=jsonc(CACHE/'resource_pack/animations/villager.animation.json')['animations']['animation.villager.general']
  for bone,values in animation['bones'].items():
   pose[bone]={k:[float(v.removesuffix(' - this')) if isinstance(v,str) else v for v in vector] for k,vector in values.items() if k in ['position','rotation']}
 pose.update(illustration_pose(kind,role))
 yield from model_faces(geometry,lambda *_:skin,position,scale,hidden=('chest*',) if kind=='caravan_llama' else (),rotation=rotation,pose=pose)
 if kind=='caravan_llama':
  g=jsonc(ROOT/'packs/living_villages_rp/models/entity/caravan_cargo.geo.json')['minecraft:geometry'][0];texture=load_image('textures/entity/chest/normal');hidden=tuple('chest_'+str(i) for i in range(cargo+1,4));yield from model_faces(g,lambda *_:texture,position,1/16,hidden=hidden,rotation=rotation)

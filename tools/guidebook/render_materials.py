"""Resolve native Bedrock texture aliases; never substitute schematic colors."""
import json,os,re
from pathlib import Path
from functools import lru_cache
from PIL import Image,ImageChops
ROOT=Path(__file__).resolve().parents[2]
LOCK=json.loads((ROOT/'tools/guidebook/render-assets.lock.json').read_text())
CACHE=Path(os.environ.get('GUIDEBOOK_ASSET_CACHE','/tmp/living-villages-bedrock-assets/'+LOCK['commit']))
def jsonc(path):
 text=Path(path).read_text(encoding='utf-8-sig');out=[];i=0;quoted=False
 while i<len(text):
  c=text[i]
  if c=='"':quoted=not quoted;out.append(c);i+=1
  elif quoted and c=='\\':out.extend(text[i:i+2]);i+=2
  elif not quoted and text[i:i+2]=='//':
   i=text.find('\n',i)
   if i<0:break
  elif not quoted and text[i:i+2]=='/*':
   end=text.find('*/',i+2)
   if end<0:raise ValueError('Unterminated JSON comment')
   i=end+2
  else:out.append(c);i+=1
 return json.loads(re.sub(r',\s*([}\]])',r'\1',''.join(out)))
BIOMES=jsonc(CACHE/'resource_pack/biomes_client.json')['biomes']
BLOCKS=jsonc(CACHE/'resource_pack/blocks.json');ATLAS=jsonc(CACHE/'resource_pack/textures/terrain_texture.json')['texture_data']
ALIASES={'grass_block':'grass','snow_block':'snow'}
WOODS=['oak','spruce','birch','jungle','acacia','dark_oak','iron']
COLORS=['white','orange','magenta','light_blue','yellow','lime','pink','gray','light_gray','cyan','purple','blue','brown','green','red','black']
TINTS={'plains':(120,170,65),'taiga':(110,155,106),'snowy':(115,160,135),'desert':(190,190,70),'badlands':(160,150,66),'savanna':(178,174,56),'jungle':(89,175,46),'birch':(116,167,75),'dark_forest':(81,133,53),'mangrove':(101,157,73),'cherry':(132,177,89),'pale':(135,150,126)}
def variant_index(key,name,states):
 if key.startswith('door_'):return next((i for i,w in enumerate(WOODS) if name.startswith(w+'_')),0)
 if key in ['wool','stained_clay','glass','glass_pane_top']:return next((i for i,c in enumerate(COLORS) if name.startswith(c+'_')),0)
 if key in ['log_side','log_top','leaves']:return next((i for i,w in enumerate(WOODS[:4]) if name.startswith(w+'_')),0)
 if key=='sand':return 1 if name=='red_sand' else 0
 if key=='tallgrass':return 2 if name=='fern' else 0
 return 0
@lru_cache(None)
def asset_path(relative):
 local=ROOT/'packs/living_villages_rp'/relative
 if local.is_file():return local
 remote=CACHE/'resource_pack'/relative
 if remote.is_file():return remote
 for suffix in ['.png','.tga']:
  if local.with_suffix(suffix).is_file():return local.with_suffix(suffix)
  if remote.with_suffix(suffix).is_file():return remote.with_suffix(suffix)
 raise FileNotFoundError('Fetch native asset: '+relative)
def atlas_path(key,name='',states=None):
 if key not in ATLAS:raise KeyError('Unresolved Bedrock texture alias '+key+' for '+name)
 value=ATLAS[key]['textures']
 if isinstance(value,list):value=value[min(variant_index(key,name,states or {}),len(value)-1)]
 if isinstance(value,dict):value=value.get('path',value.get('overlay_color'))
 if not isinstance(value,str):raise ValueError('Unsupported atlas entry '+key)
 return value
@lru_cache(None)
def load_image(relative):
 im=Image.open(asset_path(relative)).convert('RGBA')
 # Animated terrain sheets are vertical frame strips; render their first frame.
 if '/blocks/' in relative and im.height>im.width and im.height%im.width==0:im=im.crop((0,0,im.width,im.width))
 return im
@lru_cache(None)
def native_texture(key,name='',theme='plains'):
 relative=atlas_path(key,name);im=load_image(relative).copy()
 tint=None
 if ('leaves' in relative and not any(w in relative for w in ['cherry','pale_oak','spruce','birch'])) or key in ['grass_top','tallgrass','fern']:tint=TINTS.get(theme,TINTS['plains'])
 if tint:
  alpha=im.getchannel('A');im=ImageChops.multiply(im,Image.new('RGBA',im.size,(*tint,255)));im.putalpha(alpha)
 if key=='grass_side':
  overlay=im;alpha=overlay.getchannel('A');overlay=ImageChops.multiply(overlay,Image.new('RGBA',overlay.size,(*TINTS.get(theme,TINTS['plains']),255)));overlay.putalpha(alpha);im=load_image('textures/blocks/dirt').copy();im.alpha_composite(overlay)
 if name=='water':
  biome={'snowy':'cold_taiga','badlands':'mesa','cherry':'cherry_grove','birch':'birch_forest','dark_forest':'roofed_forest','pale':'pale_garden','mangrove':'mangrove_swamp'}.get(theme,theme);shade=BIOMES.get('minecraft:'+biome,BIOMES['default']).get('water_surface_color',BIOMES['default']['water_surface_color']);tint=tuple(int(shade[i:i+2],16) for i in [1,3,5]);im=ImageChops.multiply(im,Image.new('RGBA',im.size,(*tint,255)))
  alpha=im.getchannel('A').point(lambda n:round(n*.65));im.putalpha(alpha)
 return im

def face_alias(name,face,states=None):
 states=states or {};name=name.removeprefix('minecraft:');record=BLOCKS.get(ALIASES.get(name,name))
 if not record:raise KeyError('No native block texture definition for '+name)
 texture=record.get('textures',record.get('carried_textures'))
 if isinstance(texture,dict):
  if name.endswith('_log'):
   axis=states.get('pillar_axis','y');face='up' if face in {'x':['east','west'],'y':['up','down'],'z':['north','south']}[axis] else 'side'
  if name=='chest':texture=texture.get('south' if face==states.get('minecraft:cardinal_direction','north') else 'north' if face in ['north','south','east','west'] else face)
  elif name=='barrel':texture=texture.get('north' if face=='up' else 'south' if face=='down' else 'east')
  else:texture=texture.get(face,texture.get('side',texture.get('up')))
 if not isinstance(texture,str):raise ValueError('Unsupported block texture '+name)
 if name.endswith('_door') or name=='wooden_door':
  texture='door_upper' if states.get('upper_block_bit') else 'door_lower'
  if name.startswith(('mangrove_','cherry_','pale_oak_')):texture=name.removesuffix('_door')+'_door_top' if states.get('upper_block_bit') else name.removesuffix('_door')+'_door_bottom'
 return texture

def block_texture(name,face,states=None,theme='plains'):
 im=native_texture(face_alias(name,face,states),name.removeprefix('minecraft:'),theme)
 axis=(states or {}).get('pillar_axis','y')
 if name.endswith('_log') and (axis=='x' and face in ['north','south','up','down'] or axis=='z' and face in ['east','west']):im=im.rotate(90)
 return im

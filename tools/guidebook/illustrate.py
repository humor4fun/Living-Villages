"""Render original guide artwork from saved build cells; never game screenshots."""
import json, math, hashlib
from pathlib import Path
from PIL import Image, ImageDraw
ROOT=Path(__file__).resolve().parents[2]
RENDER_SOURCE=Path(__file__).read_bytes()
OUT=ROOT/'guidebook/assets'; OUT.mkdir(parents=True,exist_ok=True)
COLORS={'stone':'#919895','stone_bricks':'#929b98','cobblestone':'#7d8581','deepslate':'#525b5d','sandstone':'#ddc592','red_sandstone':'#bf784d','terracotta':'#ac7c62','grass_block':'#81a75b','dirt':'#87634a','glass':'#b9dfe1','water':'#65a8c5','chest':'#bb833c','barrel':'#986b3d','bed':'#b85548','white_wool':'#ede9d9','gray_wool':'#666b68','black_wool':'#313b3a','red_wool':'#bc5e4d','iron_bars':'#a9b9b6','iron_block':'#d5ddd4','gold_block':'#d6b652','coal_block':'#333d3a','lantern':'#edbc59','torch':'#dca84e','bookshelf':'#a48650','hay_block':'#d5b25e','cauldron':'#535f5d','anvil':'#606d69','crafting_table':'#9b7348','brewing_stand':'#b49f5d','poppy':'#ba5944','moss_block':'#7b9854','snow':'#e5ede7','calcite':'#e0dfc8','obsidian':'#4a485e','amethyst_block':'#ad91b7','web':'#c9ccc3'}
WOODS={'oak':'#b99b69','spruce':'#806448','dark_oak':'#604b3a','birch':'#d6c394','jungle':'#bb9475','acacia':'#c9875f','mangrove':'#9e675b','cherry':'#ddb4ad','pale_oak':'#d1c8ae'}
def color(t):
 t=t.replace('minecraft:','')
 if t in COLORS:return COLORS[t]
 if 'leaves' in t or 'sapling' in t:return '#648b53'
 if 'flower' in t:return '#d09a63'
 if 'glass' in t:return '#b9dfe1'
 if 'carpet' in t:t=t.replace('carpet','wool')
 if t in COLORS:return COLORS[t]
 for wood in sorted(WOODS,key=len,reverse=True):
  if t.startswith(wood+'_'):return WOODS[wood]
 for token in ['sandstone','deepslate','stone_bricks','cobblestone','stone','terracotta','iron','gold','water']:
  if token in t:return COLORS.get(token,COLORS.get(token+'_block','#a9ac9b'))
 if 'grass' in t or 'moss' in t:return '#81a75b'
 if 'door' in t or 'fence' in t:return WOODS['oak']
 return '#a6a48f'
def shade(c,k):return tuple(max(0,min(255,round(int(c[i:i+2],16)*k))) for i in [1,3,5])
def render(model):
 W,H=1350,960; image=Image.new('RGBA',(W,H),(255,255,255,0));d=ImageDraw.Draw(image)
 blocks={(x,y,model['depth']-1-z):t for x,y,z,t in model['blocks']}
 width,depth,height=model['width'],model['depth'],max((y+1 for x,y,z in blocks),default=model['height'])
 unit=min((W-90)/(width+depth),(H-85)/((width+depth)*.5+height))*.95
 cx=W/2-(width-depth)*unit/2;cy=H-40-(width+depth)*unit*.5
 def pt(x,y,z):return (cx+(x-z)*unit,cy+(x+z)*unit*.5-y*unit)
 def cube(x,y,z,w,h,dep,c,full=False):
  faces=[([(x+w,y,z),(x+w,y,z+dep),(x+w,y+h,z+dep),(x+w,y+h,z)],.77,(math.floor(x)+1,math.floor(y),math.floor(z))), ([(x,y,z+dep),(x+w,y,z+dep),(x+w,y+h,z+dep),(x,y+h,z+dep)],.9,(math.floor(x),math.floor(y),math.floor(z)+1)), ([(x,y+h,z),(x+w,y+h,z),(x+w,y+h,z+dep),(x,y+h,z+dep)],1.08,(math.floor(x),math.floor(y)+1,math.floor(z)))]
  for points,k,neighbour in faces:
   if full and neighbour in blocks:continue
   outline=shade(c,k*.95) if unit>4 else None
   d.polygon([pt(*p) for p in points],fill=shade(c,k),outline=outline,width=1)
 for (x,y,z),t in sorted(blocks.items(),key=lambda b:sum(b[0])):
  name=t.replace('minecraft:','');c=color(t)
  if name.endswith('_fence') or name.endswith('_fence_gate'):
   cube(x+.4,y,z+.4,.2,1.25,.2,c)
   for dx,dz in [(1,0),(0,1)]:
    n=blocks.get((x+dx,y,z+dz),'')
    if 'fence' in n or (n and not 'air' in n):
     for sy in [.4,.85]:cube(x+.4,y+sy,z+.4,.6 if dx else .16,.16,.6 if dz else .16,c)
  elif name.endswith('_carpet'):cube(x,y,z,1,.07,1,c)
  elif 'bed'==name:cube(x,y,z,1,.55,1,c)
  elif name in ['chest','barrel']:cube(x+.06,y,z+.06,.88,.88,.88,c)
  elif name.endswith('_door') or name.endswith('_standing_sign'):cube(x+.05,y,z+.45,.9,1,.12,c)
  elif name=='lantern':cube(x+.3,y,z+.3,.4,.65,.4,c)
  elif name=='torch':cube(x+.45,y,z+.45,.1,.65,.1,c)
  elif t=='living_villages:pillager_standard':
   cube(x+.47,y,z+.47,.08,1,.08,'#635440');cube(x+.1,y+.3,z+.45,.8,.65,.06,'#5c6460')
  else:cube(x,y,z,1,1,1,c,True)
 image.resize((900,640),Image.Resampling.LANCZOS).save(OUT/(model['key']+'.png'),optimize=True)
def project(x,y,z):return (116+(x-z)*7,285+(x+z)*3.1-y*7)
def box(x,y,z,w,h,dep,c):
 points=[([(x+w,y,z),(x+w,y,z+dep),(x+w,y+h,z+dep),(x+w,y+h,z)],.76), ([(x,y,z+dep),(x+w,y,z+dep),(x+w,y+h,z+dep),(x,y+h,z+dep)],.93), ([(x,y+h,z),(x+w,y+h,z),(x+w,y+h,z+dep),(x,y+h,z+dep)],1.1)]
 return ''.join('<polygon points="'+' '.join('%.1f,%.1f'%project(*p) for p in pts)+'" fill="rgb('+','.join(map(str,shade(c,k)))+')" stroke="#243c3620" stroke-width=".6"/>' for pts,k in points)
def person(role,skin='farmer',pillager=False,charter=False):
 colors={'baker':'#ede8cd','miller':'#b8a675','carpenter':'#bc8756','gardener':'#7c9b5c','herbalist':'#6f865e','healer':'#d7ddd0','cook':'#e9e4d3','innkeeper':'#8c6452','teacher':'#aa755a','archivist':'#a9a383','courier':'#648b8e','stablehand':'#a78559','astronomer':'#66778f','miner':'#8f9290','engineer':'#bb9362','clerk':'#759082','petkeeper':'#b9996e','bath_attendant':'#8fb4b2','quartermaster':'#8f916a','storekeeper':'#ac8b5e','builder':'#ceaa5f','worker':'#b59665','guard':'#697c7d','trader':'#628f90','foreman':'#616a65','settler':'#687166','citizen':'#8d9276'}
 cloth=colors.get(role,{'librarian':'#b87d64','farmer':'#af9463','armorer':'#768986','toolsmith':'#9b7c60','cleric':'#938099','butcher':'#bfa093','cartographer':'#72999b','fletcher':'#a48455','shepherd':'#a7a07f'}.get(skin,'#a58b65'))
 if role in [j['id'] for j in facts['jobs']]:
  import colorsys
  index=1+[j['id'] for j in facts['jobs']].index(role)
  rgb=colorsys.hsv_to_rgb(((index*137.508)%360)/360,.45,.35 if pillager else .68)
  cloth='#'+''.join(f'{round(c*255):02x}' for c in rgb)
 face='#9fa494' if pillager else '#bc9c7b';out=[]
 for x in [.5,4.5]:out.append(box(x,0,1,3,8,3,'#6a7163'));out.append(box(x,0,2,3,2,3,'#514f45'))
 out.append(box(.25,8,0,7.5,12,4,cloth))
 if pillager or charter:out.append(box(.05,9,-.2,7.9,10,4.4,'#515c59'))
 out += [box(-1.75,10,1,2,10,3,cloth),box(7.75,10,1,2,10,3,cloth),box(0,20,-1,8,8,6,face)]
 for x in [1.4,5.3]:
  out.append(box(x,24.2,5.04,1.45,.8,.06,'#efeedc'));out.append(box(x+.45,24.2,5.13,.55,.8,.06,'#536b50' if not pillager else '#473f38'));out.append(box(x-.15,25.3,5.1,1.9,.5,.12,'#50493b'))
 out.append(box(1.2,25.2,5.09,5.6,.3,.1,'#655c48' if not pillager else '#424d48'));out.append(box(3.1,21.1,5,1.9,3.5,2.8,face))
 out += [box(-.5,11,4.2,9,2.8,2.2,cloth),box(2.8,11.1,6.35,2.6,2.5,.8,face)]
 if skin=='farmer' and role not in ['builder','worker']:
  out.extend([box(-1,27.6,-2,10,.8,8,'#d2b16e'),box(.6,28.2,-.3,6.8,2.5,4.8,'#bd9854')])
 elif role in ['builder','engineer','miner','guard','quartermaster'] or skin=='armorer':
  hat='#dbb65a' if role in ['builder','engineer','miner'] else '#a1afaa';out.extend([box(-.3,27.5,-1.3,8.6,1.6,6.6,hat),box(1.1,29.1,0,5.8,.8,4,hat)])
 elif skin in ['librarian','cleric'] or role in ['teacher','archivist','astronomer']:
  out.append(box(-.2,27.5,-1.1,8.4,1.7,6.2,'#806d76' if skin=='cleric' else '#a27358'))
 elif role in ['cook','baker']:out.append(box(.25,27.3,-.7,7.5,3,5.4,'#eee9d7'))
 if role in ['builder','carpenter','worker','blacksmith','repairer','miner','engineer']:
  out.extend([box(9,6,5,.6,9,.6,'#8a6c45'),box(8,14.5,4.5,3.5,1.2,1.4,'#9aa7a0')])
 if role in ['teacher','archivist','librarian','clerk']:out.extend([box(-3,9,5,3.3,4,1.6,'#a46752'),box(-2.8,9.5,6.5,2.8,3,.2,'#e2dac2')])
 if role in ['guard','town_guard','caravan_guard','raider']:out.extend([box(10,5,6,.6,9,.5,'#bdc6ba'),box(9,6,5.7,2.6,.6,1,'#c7ad66')])
 if role=='ranger':out.extend([box(9,6,5,.6,13,.6,'#a68556'),box(8,9,5,.5,6,.5,'#d1c5a0')])
 if role in [j['id'] for j in facts['jobs']]:
  out.extend([box(.8,15,4.1,1.4,2,.2,'#e1bd5c'),box(5.4,9,4.1,.5,10,.2,'#e1bd5c')])
 if pillager:out.extend([box(8,7,6,.5,8,.6,'#a38660'),box(6.5,13,5.8,3.5,.7,1.2,'#635c50')])
 return ''.join(out)
def llama(raider=False):
 fur='#9aa59e' if raider else '#ddd9be';out=[]
 for x,z in [(0,0),(6,0),(0,9),(6,9)]:out.append(box(x,0,z,2,13,2,fur))
 out.extend([box(-.3,11,-.4,8.6,9,12,fur),box(1,18,8,5.5,12,4.5,fur),box(.4,27,8,6.8,5,6,fur),box(.6,32,10,1.2,4,1.4,fur),box(5.8,32,10,1.2,4,1.4,fur),box(1.4,29.8,14.05,1,.7,.1,'#434e45'),box(5,29.8,14.05,1,.7,.1,'#434e45')])
 out.extend([box(-2.5,13,1.2,3.2,5.5,6,'#a67d46'),box(-2.6,18.5,1.1,3.4,1,6.2,'#b58a4d'),box(7.5,13,1.2,3.2,5.5,6,'#a67d46')]);return ''.join(out)
def svg(body,w=250,h=320):return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}">{body}</svg>'
facts=json.loads(Path('/tmp/living-villages-guide/facts.json').read_text())
for job in facts['jobs']: (OUT/('person--'+job['id']+'.svg')).write_text(svg(person(job['id'],job['skin'])))
for role in ['builder','worker','guard','citizen','foreman','settler']:(OUT/('person--'+role+'.svg')).write_text(svg(person(role,pillager=role in ['foreman','settler'])))
(OUT/'person--charter_trader.svg').write_text(svg(person('trader','cartographer',charter=True)))
(OUT/'llama.svg').write_text(svg(llama(),300,340));(OUT/'llama--pillager.svg').write_text(svg(llama(True),300,340))
# All assets are deterministic; only re-render a structure when its cells change.
cache_file=OUT/'render-index.json';cache=json.loads(cache_file.read_text()) if cache_file.exists() else {};updated={}
for line in Path('/tmp/living-villages-guide/models.ndjson').open():
 model=json.loads(line);digest=hashlib.sha256(RENDER_SOURCE+line.encode()).hexdigest();updated[model['key']]=digest
 entry=cache.get(model['key'],{});file=OUT/(model['key']+'.png')
 if not isinstance(entry,dict) or entry.get('input')!=digest or not file.exists() or entry.get('output')!=hashlib.sha256(file.read_bytes()).hexdigest():render(model)
 updated[model['key']]={'input':digest,'output':hashlib.sha256(file.read_bytes()).hexdigest()}
cache_file.write_text(json.dumps(updated,sort_keys=True,indent=2)+'\n')
print(f'Rendered {len(updated)} build/room illustrations and original character portraits.')
# Macro views use the add-on's actual custom-block cuboids.
geometry={}
for file in (ROOT/'packs/living_villages_rp/models/blocks').glob('*.json'):
 for g in json.loads(file.read_text()).get('minecraft:geometry',[]):geometry[g['description']['identifier']]=g
project=lambda x,y,z:(160+(x-z)*7,235+(x+z)*3.5-y*7)
for name in ['quarry','quarry_frame','item_pipe','item_pump','oak_stump','gravestone','pillager_standard']:
 b=json.loads((ROOT/'packs/living_villages_bp/blocks'/f'{name}.json').read_text())['minecraft:block'];c=b['components'];g=geometry[c['minecraft:geometry']];pieces=[]
 for bone in g['bones']:
  for cube in bone.get('cubes',[]):
   x,y,z=cube['origin'];w,h,d=cube['size'];uv=cube.get('uv',{});mat=uv.get('north',{}).get('material_instance','*') if isinstance(uv,dict) else '*';tex=c['minecraft:material_instances'].get(mat,c['minecraft:material_instances']['*'])['texture'];col=color(tex)
   if name.endswith('stump'):col='#cba875' if 'end' in mat or 'top' in mat else '#9d7a4a'
   if 'ink' in mat:col='#2a3937'
   if mat=='face':col='#a7b1a6'
   pieces.append((x+8,y,8-z-d,w,h,d,col))
 body=''.join(box(*p) for p in sorted(pieces,key=lambda p:p[0]+p[1]+p[2]));(OUT/('block--'+name+'.svg')).write_text(svg(body,320,380))
# A simple original field diagram; text remains HTML for readable printing.
(OUT/'tree.svg').write_text('''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 440"><g stroke="#233d3518" stroke-width="2"><path fill="#c8d4b6" d="m55 357 258-104 245 99-264 80z"/><path fill="#8c6943" d="M274 164h58v198h-58z"/><path fill="#b78d55" d="M274 164h18v198h-18z"/><path fill="#50794d" d="m141 116 149-72 166 69v101l-154 76-161-67z"/><path fill="#739b60" d="m141 116 149-72 166 69-154 76z"/><path fill="#608b52" d="m215 64 79-38 91 36v72l-85 41-85-42z"/><path fill="#86a96a" d="m215 64 79-38 91 36-85 42z"/><path fill="#385f43" d="m91 174 85-42 86 36v83l-87 43-84-39z"/><path fill="#7f9d5b" d="m91 174 85-42 86 36-87 44z"/><path fill="#658c54" d="m382 158 76-36 73 35v86l-75 37-74-38z"/><path fill="#c78155" d="M278 264h51v8h-51z"/></g></svg>''')

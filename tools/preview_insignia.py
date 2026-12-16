"""Focused UV outfit preview; does not build/render the guide or release artifacts.
Uses the pinned Mojang models and textures already in the local asset cache.
Orthographic front/back views composite the actual visible cuboid faces.
"""
import argparse, hashlib, json, math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
ROOT=Path(__file__).resolve().parents[1]
LOCK=json.loads((ROOT/'tools/guidebook/render-assets.lock.json').read_text())
p=argparse.ArgumentParser();p.add_argument('--cache',type=Path,default=Path('/tmp/living-villages-bedrock-assets')/LOCK['commit']);p.add_argument('--check',action='store_true');args=p.parse_args()
def native(name):
 rel='resource_pack/'+name;file=args.cache/rel
 entry=next(a for a in LOCK['assets'] if a['path']==rel)
 assert hashlib.sha256(file.read_bytes()).hexdigest()==entry['sha256'],rel
 return file
def model(rival):
 data=json.loads(native('models/entity/'+('pillager' if rival else 'villager_v2')+'.geo.json').read_text())
 geo=data['geometry.pillager'] if rival else data['minecraft:geometry'][0]
 hits=[]
 for bone in geo['bones']:
  for cube in bone.get('cubes',[]):
   u,v=cube['uv'];w,h,d=cube['size']
   faces={'west':(u,v+d,d,h),'north':(u+d,v+d,w,h),'east':(u+d+w,v+d,d,h),'south':(u+2*d+w,v+d,w,h),'up':(u+d,v,w,d),'down':(u+d+w,v,w,d)}
   for face,(x,y,fw,fh) in faces.items():
    if x<28 and x+fw>20 and y<55 and y+fh>45:hits.append((bone['name'],face,cube['uv'],cube['size']))
 assert hits==[('body','south',[0,38],[8,18,6])],hits
 return geo
def portrait(role,rival=False,back=True,cloak=False):
 rival=rival or role=="foreman"
 geo=model(rival);base='pillager' if rival else 'wandering_trader' if role=='builder' else 'villager2/villager'
 tex=Image.open(native('textures/entity/'+base+'.png')).convert('RGBA')
 if not rival and role!='builder':
  biome='taiga' if cloak else 'plains'
  tex=Image.alpha_composite(tex,Image.open(native('textures/entity/villager2/biomes/biome_'+biome+'.png')).convert('RGBA'))
 outfit=Image.open(ROOT/'packs/living_villages_rp/textures/entity/workers'/((('raider_' if cloak else 'pillager_' if rival and role!='foreman' else '')+role)+'.png')).convert('RGBA')
 tex=Image.alpha_composite(tex,outfit)
 canvas=Image.new('RGBA',(20,36));faces=[]
 for bone in geo['bones']:
  if bone.get('neverRender') or bone['name'] in ['helmet','brim']:continue
  for cube in bone.get('cubes',[]):
   x,y,z=cube['origin'];w,h,d=cube['size'];u,v=cube['uv'];inflate=cube.get('inflate',0)
   # Only native front/back faces. The nearest face is painted last.
   uv=(u+2*d+w if back else u+d,v+d,w,h)
   faces.append(((z+d+inflate if back else -z+inflate),x,y,w,h,uv))
 for _,x,y,w,h,(u,v,uw,uh) in sorted(faces):
  crop=tex.crop((int(u),int(v),int(u+uw),int(v+uh)))
  if not back:crop=crop.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
  canvas.alpha_composite(crop,(round(x+10),round(35-y-h)))
 if cloak:
  t=Image.open(ROOT/'packs/living_villages_rp/textures/entity/workers'/('cloak_'+role+'.png')).convert('RGBA')
  crop=t.crop((20,44,28,56)) if back else t.crop((0,0,8,12))
  canvas.alpha_composite(crop,(6,17))
 return canvas
# Semantic IDs and labels are exported by the code source, not inferred from filenames.
import subprocess
marks=json.loads(subprocess.check_output(['node','--input-type=module','-e',"import {INSIGNIA} from './tools/profession-insignia.mjs';console.log(JSON.stringify(INSIGNIA))"],cwd=ROOT))
font=ImageFont.truetype('DejaVuSans.ttf',12)
small=ImageFont.truetype('DejaVuSans.ttf',10)
roles=list(marks)
def sheet(roles,rival=False,cloak=False):
 cols=7;cw,ch=156,174
 im=Image.new('RGB',(cols*cw,math.ceil(len(roles)/cols)*ch+44),'#dce4e8');draw=ImageDraw.Draw(im)
 draw.text((8,6),('Hostile faction' if rival else 'All identifiers')+' | front / back / 36px / 18px',fill='black',font=font)
 draw.text((8,23),'Orthographic UV previews. Pixel heights are samples, not device-distance acceptance.',fill='black',font=font)
 for i,role in enumerate(roles):
  x=i%cols*cw;y=i//cols*ch+44
  draw.text((x+3,y+2),role.replace('_',' '),fill='black',font=small)
  draw.text((x+3,y+15),marks[role]['label'],fill='#374b60',font=small)
  front=portrait(role,rival,False);back=portrait(role,rival,True,cloak and role.startswith("caravan_") and role!="caravan_guard")
  for pic,px in [(front,3),(back,47)]:im.paste(pic.resize((40,72),Image.Resampling.NEAREST),(x+px,y+33),pic.resize((40,72),Image.Resampling.NEAREST))
  im.paste(back,(x+95,y+50),back)
  far=back.resize((10,18),Image.Resampling.BOX);im.paste(far,(x+126,y+61),far)
 return im
out=ROOT/'docs/previews';out.mkdir(exist_ok=True)
for name,im in [('profession-insignia-cloaks',sheet([r for r in roles if r.startswith('caravan_') and r!='caravan_guard'],False,True)),('profession-insignia',sheet(roles)),('profession-insignia-hostile',sheet(['citizen']+[r for r in roles if r not in ['citizen','builder'] and not r.startswith('caravan_')]+['caravan_guard'],True))]:
 # caravan_guard is a profession; convoy crew use caravan_guard_crew.
 import io
 b=io.BytesIO();im.save(b,format='PNG');file=out/(name+'.png')
 if args.check:assert file.read_bytes()==b.getvalue(),str(file)
 else:file.write_bytes(b.getvalue())

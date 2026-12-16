"""Textured 3D renders from real pack cells, cuboids, UVs and pinned Bedrock assets."""
import json,hashlib,os,sys,time
from pathlib import Path
from PIL import Image
from render_materials import ROOT,LOCK,CACHE
from render_geometry import block_faces,entity_faces,custom_block
from render_raster import render
OUT=ROOT/'guidebook/assets';OUT.mkdir(parents=True,exist_ok=True)
SOURCE_NAMES=['tools/guidebook/render-catalog.mjs','tools/guidebook/environment.mjs','tools/guidebook/setup.mjs','tools/guidebook/requirements.lock','tools/guidebook/package-lock.json','tools/guidebook/node-version','tools/guidebook/python-version','packs/living_villages_bp/scripts/streetscape.js','packs/living_villages_bp/scripts/infrastructure.js','packs/living_villages_bp/scripts/road-materials.js']+['tools/guidebook/'+n for n in ['illustrate.py','render_geometry.py','render_materials.py','render_raster.py','render-assets.lock.json','render-themes.mjs','render-scenes.mjs']]
for directory in ['packs/living_villages_bp/blocks','packs/living_villages_rp/models','packs/living_villages_rp/entity','packs/living_villages_rp/render_controllers','packs/living_villages_rp/textures']:SOURCE_NAMES.extend(str(p.relative_to(ROOT)) for p in (ROOT/directory).rglob('*') if p.is_file())
SOURCE=b''.join(n.encode()+b'\0'+(ROOT/n).read_bytes() for n in sorted(SOURCE_NAMES))
for entry in LOCK['assets']:
 file=CACHE/entry['path']
 if not file.is_file() or hashlib.sha256(file.read_bytes()).hexdigest()!=entry.get('sha256'):raise ValueError('Fetch or repair pinned source asset '+entry['path']+' with npm run guidebook:assets')
cache_file=OUT/'render-index.json';old=json.loads(cache_file.read_text()) if cache_file.exists() else {};cache={};count=0

def draw(key,description,faces,size=(1200,900),camera=(1,.85,-1.35)):
 global count
 file=OUT/(key+'.png');digest=hashlib.sha256(SOURCE+description).hexdigest();entry=old.get(key,{})
 if entry.get('input')!=digest or not file.is_file() or entry.get('output')!=hashlib.sha256(file.read_bytes()).hexdigest():
  started=time.time();num=render(faces(),file,size=size,camera=camera);print(f'Rendered {key}: {num} faces in {time.time()-started:.2f}s',flush=True)
 cache[key]={'input':digest,'output':hashlib.sha256(file.read_bytes()).hexdigest()};count+=1
 # Retain successful images across a later asset/render failure. Final writing
 # below prunes entries no longer in the model catalog.
 old[key]=cache[key];cache_file.write_text(json.dumps(old,sort_keys=True,indent=2)+'\n')

for line in (Path(os.environ.get('GUIDEBOOK_WORK_DIR','/tmp/living-villages-guide'))/'models.ndjson').open():
 model=json.loads(line)
 if model.get('type')=='item':
  key=model['key'];file=OUT/(key+'.png');digest=hashlib.sha256(SOURCE+line.encode()).hexdigest();entry=old.get(key,{})
  if entry.get('input')!=digest or not file.is_file() or entry.get('output')!=hashlib.sha256(file.read_bytes()).hexdigest():
   assert any(a['path']==model['source'] for a in LOCK['assets']), 'Unpinned ingredient texture'
   image=Image.open(CACHE/model['source']).convert('RGBA');image.resize((256,256),Image.Resampling.NEAREST).save(file)
  cache[key]={'input':digest,'output':hashlib.sha256(file.read_bytes()).hexdigest()};count+=1
 elif model.get('type')=='entity':
  draw(model['key'],line.encode(),lambda p=model['parameters']:entity_faces(**p),size=(650,720) if model['key'].startswith('llama') else (500,700),camera=(.8,.45,-2.5))
 elif model.get('type')=='custom-block':draw(model['key'],line.encode(),lambda name=model['identifier']:custom_block(name,(0,0,0)),size=(650,580))
 else:
  def faces(model=model):
   world={tuple(b[:3]):b[3] for b in model['blocks']}
   for b in model['blocks']:yield from block_faces(b,world,model.get('theme','plains'))
   for e in model.get('entities',[]):yield from entity_faces(**e)
  draw(model['key'],line.encode(),faces,size=(1500,1100) if model['key'].startswith('scene--') else (1200,900),camera=model.get('camera',(1,.85,-1.35)))
cache_file.write_text(json.dumps(cache,sort_keys=True,indent=2)+'\n')
(OUT/'render-provenance.json').write_text(json.dumps({'kind':'textured-model-renders','not_game_screenshots':True,'repository':LOCK['repository'],'commit':LOCK['commit'],'asset_count':len(LOCK['assets']),'source_sha256':hashlib.sha256(SOURCE).hexdigest(),'render_count':count,'native_assets_notice':'Minecraft textures and base entity meshes © Mojang AB. Source files remain in an external cache; not bundled in the add-on.','limits':['Orthographic studio lighting, not the Bedrock runtime renderer.','Hardcoded vanilla fixtures are reconstructed shape profiles; custom cuboids and UVs come directly from the pack.','Static idle poses; no gameplay or platform acceptance is implied.']},indent=2)+'\n')
print(f'Verified {count} textured model renders.',flush=True)

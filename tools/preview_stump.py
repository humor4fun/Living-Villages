"""Optional Pillow schematic rendered from the custom stump's actual cubes."""
from pathlib import Path
import json
from PIL import Image,ImageDraw,ImageFont
ROOT=Path(__file__).resolve().parents[1]
model=json.loads((ROOT/'packs/living_villages_rp/models/blocks/stump.geo.json').read_text())['minecraft:geometry'][0]
cubes=model['bones'][0]['cubes']
image=Image.new('RGB',(1400,720),'#f5f3eb');d=ImageDraw.Draw(image)
font='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
heading=ImageFont.truetype(font,30);normal=ImageFont.truetype(font,20);small=ImageFont.truetype(font,16)
d.text((40,25),'Living Villages — custom stump',font=heading,fill='#2f3b2b')
d.text((40,75),'Geometry schematic. In-game materials use the matching vanilla bark and end grain.',font=small,fill='#58614e')
scale=25;left=110;ground=575
d.rectangle([left,ground-16*scale,left+16*scale,ground],outline='#c0c5b7',width=2)
for cube in cubes:
 x,y,z=cube['origin'];w,h,depth=cube['size'];a=left+(x+8)*scale;b=ground-(y+h)*scale
 d.rectangle([a,b,a+w*scale,ground-y*scale],fill='#916d42',outline='#5f492f',width=2)
 # Bark lines are diagram hatching, not a texture asset.
 for i in range(1,int(w)):
  if i%2==0:d.line([(a+i*scale,b+3),(a+i*scale,ground-y*scale-3)],fill='#7f5d38',width=2)
d.line([(left+16*scale+32,ground),(left+16*scale+32,ground-12*scale)],fill='#364b38',width=3)
d.text((left+16*scale+45,ground-8*scale),'12 / 16 tall',font=normal,fill='#364b38')
d.text((left+16*scale+45,ground-7*scale),'3/4 block',font=small,fill='#58614e')
d.line([(left-25,ground),(left-25,ground-3*scale)],fill='#a45c2f',width=4)
d.text((40,610),'Bottom flare: 3 units = 25% of stump height',font=normal,fill='#8c542f')
d.text((left,145),'Front / side — identical flare on all four sides',font=small,fill='#58614e')
unit=22;cx=1020;cy=470
project=lambda x,y,z:(cx+(x-z)*unit,cy+(x+z)*unit/2-y*unit)
# Back-to-front cube faces; stem top exposes its end grain.
for cube in cubes:
 x,y,z=cube['origin'];w,h,depth=cube['size'];x1=x+w;y1=y+h;z1=z+depth
 for points,color in [([(x1,y,z),(x1,y,z1),(x1,y1,z1),(x1,y1,z)],'#775435'), ([(x,y,z1),(x1,y,z1),(x1,y1,z1),(x,y1,z1)],'#947049'), ([(x,y1,z),(x1,y1,z),(x1,y1,z1),(x,y1,z1)],'#cfaa70' if cube['uv']['up']['material_instance']=='end' else '#ad8756')]:
  d.polygon([project(*p) for p in points],fill=color,outline='#604c33',width=2)
d.text((820,680),'Narrow stem, stepped root flare, two-plank reward',font=small,fill='#58614e')
out=ROOT/'docs/previews/stump.png';image.save(out);print(out)

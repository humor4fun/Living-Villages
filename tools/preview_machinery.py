"""Draw generated machine geometry as schematics; requires Pillow."""
import json
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
ROOT=Path(__file__).resolve().parents[1]
models=json.loads((ROOT/'packs/living_villages_rp/models/blocks/machinery.geo.json').read_text())['minecraft:geometry']
choices=[('quarry','Framed quarry'),('quarry_frame','Boundary frame'),('item_pipe','Six-way item pipe'),('item_pump_north','Pump — north'),('item_pump_south','Pump — south'),('item_pump_east','Pump — east'),('item_pump_up','Pump — up'),('item_pump_down','Pump — down')]
W,H=340,290
sheet=Image.new('RGB',(W*4,H*2+90),'#eef0e8');draw=ImageDraw.Draw(sheet)
font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',17)
small=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',13)
draw.text((20,16),'Living Villages — quarry and transport blocks',font=font,fill='#26352d')
draw.text((20,48),'Schematics from generated models using approximate colors. Minecraft/device appearance remains untested.',font=small,fill='#4d5c52')
colors={'body':(159,166,167),'accent':(218,178,53),'shaft':(84,90,91)}
for i,(name,title) in enumerate(choices):
    model=next(m for m in models if m['description']['identifier']=='geometry.living_villages.'+name)
    cell=Image.new('RGB',(W,H),'#fbfcf7');d=ImageDraw.Draw(cell);d.text((12,12),title,font=font,fill='#26352d')
    project=lambda x,y,z:(W/2+(x-z)*6.8,H-75+(x+z)*3.4-y*6.8)
    cubes=[c for b in model['bones'] for c in b['cubes']]
    # Painter order follows isometric depth, using cube centers.
    cubes.sort(key=lambda c:sum(c['origin'])+sum(c['size'])/2)
    for c in cubes:
        x,y,z=c['origin'];sx,sy,sz=c['size'];material=c['uv']['up']['material_instance'];color=colors[material]
        faces=[([(x+sx,y,z),(x+sx,y,z+sz),(x+sx,y+sy,z+sz),(x+sx,y+sy,z)],.8),([(x,y,z+sz),(x+sx,y,z+sz),(x+sx,y+sy,z+sz),(x,y+sy,z+sz)],.65),([(x,y+sy,z),(x+sx,y+sy,z),(x+sx,y+sy,z+sz),(x,y+sy,z+sz)],1.05)]
        for points,light in faces:
            d.polygon([project(*p) for p in points],fill=tuple(min(255,int(n*light)) for n in color),outline='#59615b')
    sheet.paste(cell,((i%4)*W,(i//4)*H+90))
out=ROOT/'docs/previews/machinery.png';out.parent.mkdir(exist_ok=True);sheet.save(out);print(out)

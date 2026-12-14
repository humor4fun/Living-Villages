"""Optional schematic preview of actual construction cells; not game screenshots.
Requires Pillow. Run node tools/preview_catalog.mjs, then this script.
"""
import json, math, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
ROOT=Path(__file__).resolve().parents[1]
data=json.loads(Path(sys.argv[1] if len(sys.argv)>1 else '/tmp/living-villages-preview.json').read_text())
S=2; W,H=480*S,360*S
columns=1 if len(data)==1 else 3
rows=math.ceil(len(data)/columns)
sheet=Image.new('RGB',(W*columns,H*rows+100*S),'#eef0e8')
draw=ImageDraw.Draw(sheet)
font_path='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
font=ImageFont.truetype(font_path,13*S)
small=ImageFont.truetype(font_path,10*S)
heading=ImageFont.truetype(font_path,23*S)
draw.text((24*S,18*S),('Living Villages — illager standard' if columns==1 else 'Living Villages — structure layout previews'),font=heading,fill='#26352d')
draw.text((24*S,55*S),('Original model geometry; not a Minecraft screenshot.' if columns==1 else 'Generated from build geometry. Schematic colors and shapes; these are not Minecraft screenshots.'),font=small,fill='#4d5c52')
colors={'white_wool':'#e6e3d8','oak_planks':'#b58d54','spruce_planks':'#715632','oak_log':'#735834','cobblestone':'#777c7b','stone_bricks':'#8b9293','grass_block':'#70a54c','glass':'#9ed2de','chest':'#b4732c','bed':'#bd4a3e','lantern':'#efb84c','oak_fence':'#987347','fence_gate':'#987347','oak_leaves':'#488449','poppy':'#c64f4b','red_carpet':'#ad3d35','green_carpet':'#43774e','white_carpet':'#e6e3d8','bookshelf':'#98744e','gold_block':'#e0bd42','water':'#4d94c6','iron_bars':'#a3afb2','hay_block':'#d5b252','barrel':'#92734a','wooden_door':'#a9824d'}
colors.update({'gray_wool':'#545656','black_wool':'#25282b','gray_carpet':'#545656','black_carpet':'#25282b','dark_oak_planks':'#4b3526','dark_oak_log':'#3c3027','dark_oak_fence':'#513c2c','mossy_cobblestone':'#69775c','mossy_stone_bricks':'#65705d','sandstone':'#d6bd83','smooth_sandstone':'#dcc58f','cut_sandstone':'#c7aa73','living_villages:pillager_standard':'#55585a','web':'#d5d8d5'})
standard=json.loads((ROOT/'packs/living_villages_rp/models/blocks/pillager_standard.geo.json').read_text())['minecraft:geometry'][0]['bones'][0]['cubes']
def rgb(hexcolor): return tuple(int(hexcolor[i:i+2],16) for i in (1,3,5))
def shade(c,k):return tuple(min(255,int(n*k)) for n in rgb(c))
for index,item in enumerate(data):
 cell=Image.new('RGB',(W,H),'#fbfcf7');d=ImageDraw.Draw(cell)
 d.text((15*S,10*S),item['title'],font=font,fill='#26352d')
 blocks={(x,y,item['depth']-1-z):t for x,y,z,t in item['blocks']}
 xmax,ymax,zmax=item['width'],item['height'],item['depth']
 unit=min((W-35*S)/(xmax+zmax),(H-55*S)/((xmax+zmax)*.5+ymax))*0.93
 cx=W/2-(xmax-zmax)*unit/2
 cy=H-18*S-(xmax+zmax)*unit*.5
 def project(x,y,z): return (cx+(x-z)*unit,cy+(x+z)*unit*.5-y*unit)
 for (x,y,z),t in sorted(blocks.items(),key=lambda b:sum(b[0])):
  if t=='living_villages:pillager_standard':
   palette={'pole':'#443326','cloth':'#55585a','face':'#b6b9b7','ink':'#222529'}
   for cube in standard:
    ox,oy,oz=cube['origin'];sx,sy,sz=cube['size'];material=cube['uv']['north']['material_instance'];color=palette[material]
    x0,x1=x+(ox+8)/16,x+(ox+8+sx)/16;y0,y1=y+oy/16,y+(oy+sy)/16;z0,z1=z+1-(oz+8+sz)/16,z+1-(oz+8)/16
    for points,light in [([(x1,y0,z0),(x1,y0,z1),(x1,y1,z1),(x1,y1,z0)],.78),([(x0,y0,z1),(x1,y0,z1),(x1,y1,z1),(x0,y1,z1)],.9),([(x0,y1,z0),(x1,y1,z0),(x1,y1,z1),(x0,y1,z1)],1.08)]:d.polygon([project(*p) for p in points],fill=shade(color,light))
   continue
  color=colors.get(t,'#a8a191');inset=.36 if t in ['oak_fence','fence_gate'] else .06 if t=='chest' else 0
  height=.08 if t.endswith('_carpet') else .55 if t=='bed' else .87 if t=='chest' else 1
  x0,x1,z0,z1=x+inset,x+1-inset,z+inset,z+1-inset
  faces=[((x+1,y,z),[(x1,y,z0),(x1,y,z1),(x1,y+height,z1),(x1,y+height,z0)],.78),((x,y,z+1),[(x0,y,z1),(x1,y,z1),(x1,y+height,z1),(x0,y+height,z1)],.66),((x,y+1,z),[(x0,y+height,z0),(x1,y+height,z0),(x1,y+height,z1),(x0,y+height,z1)],1.08)]
  for neighbour,points,light in faces:
   if neighbour not in blocks or inset or height<1:d.polygon([project(*p) for p in points],fill=shade(color,light),outline=shade(color,light*.84),width=1)
 d.line([(0,H-1),(W,H-1)],fill='#d6ddd2',width=S)
 sheet.paste(cell,((index%columns)*W,(index//columns)*H+100*S))
out=Path(sys.argv[2]) if len(sys.argv)>2 else ROOT/'docs'/'previews'/'catalog.png';out.parent.mkdir(exist_ok=True);sheet.resize((W*columns//S,(H*rows+100*S)//S),Image.Resampling.LANCZOS).save(out)
print(out)

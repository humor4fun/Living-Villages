"""Normalize and inspect the browser PDF without changing its page layout."""
import json,sys,hashlib,io
from pathlib import Path
from pypdf import PdfReader,PdfWriter
from pypdf.generic import ArrayObject,ByteStringObject,NameObject,DictionaryObject,DecodedStreamObject,NumberObject,FloatObject
from PIL import Image
import pdfplumber
pdf=Path(sys.argv[1]);manifest=json.loads((pdf.parent/'manifest.json').read_text())
def guide_targets():
 targets={p['id']:p['number']-1 for p in manifest['pages']}
 targets.update({'building-'+b['id']:b['page']-1 for b in manifest['buildings']})
 for entries in manifest.get('lookups',{}).values():
  targets.update({entry['target']:entry['page']-1 for entry in entries})
 return targets
page_by_id=guide_targets()
def target_of(obj):
 dest=obj.get('/Dest');action=obj.get('/A',{});dest=dest or action.get('/D')
 if isinstance(dest,str):return dest.lstrip('/')
 uri=str(action.get('/URI',''))
 return uri.split('#',1)[1] if uri.startswith('http://127.0.0.1:') and '#' in uri else None
link_arg=next((a for a in sys.argv[2:] if a.startswith('--links=')),None)
links=json.loads(Path(link_arg.split('=',1)[1]).read_text()) if link_arg else []
parts=[a for a in sys.argv[2:] if not a.startswith('--links=')]
if parts:
 merged=PdfWriter();offset=0
 for filename in parts:
  part=PdfReader(filename)
  for index,page in enumerate(part.pages):
   for annot in page.get('/Annots',[]):
    obj=annot.get_object();target=target_of(obj)
    if not link_arg and target in page_by_id:links.append((offset+index,list(obj['/Rect']),target))
  merged.append(part,import_outline=False);offset+=len(part.pages)
 data=io.BytesIO();merged.write(data);data.seek(0);reader=PdfReader(data)
else:reader=PdfReader(pdf)
assert len(reader.pages)==manifest['pageCount'],(len(reader.pages),manifest['pageCount'])
writer=PdfWriter();writer.clone_document_from_reader(reader)
# Retain searchable text and vector art; compact the small printed illustrations.
# The web keeps full-resolution PNGs. Preserve alpha for overlapping cover artwork.
seen=set()
for page in writer.pages:
 for image in page.images:
  ref=image.indirect_reference
  if ref is None or ref.idnum in seen:continue
  seen.add(ref.idnum)
  if image.image.width<128:continue
  art=image.image.convert('RGBA');art.thumbnail((600,600),Image.Resampling.LANCZOS)
  paper=Image.new('RGB',art.size,'white');paper.paste(art,mask=art.getchannel('A'))
  image.replace(paper,quality=90,subsampling=0)
  alpha=art.getchannel('A')
  if alpha.getextrema()!=(255,255):
   mask=DecodedStreamObject();mask.set_data(alpha.tobytes())
   mask.update({NameObject('/Type'):NameObject('/XObject'),NameObject('/Subtype'):NameObject('/Image'),NameObject('/Width'):NumberObject(art.width),NameObject('/Height'):NumberObject(art.height),NameObject('/BitsPerComponent'):NumberObject(8),NameObject('/ColorSpace'):NameObject('/DeviceGray')})
   image.indirect_reference.get_object()[NameObject('/SMask')]=writer._add_object(mask.flate_encode())
writer.add_metadata({'/Title':'Living Villages - The Field Guide','/Author':'Humor4Fun','/Creator':'Living Villages HTML Field Guide','/Producer':'Living Villages print workflow','/Subject':manifest['sourceDigest'],'/CreationDate':'D:20261215000000Z','/ModDate':'D:20261215000000Z'})
identity=bytes.fromhex(manifest['sourceDigest'][:32]);writer._ID=ArrayObject([ByteStringObject(identity),ByteStringObject(identity)])
page_by_id=guide_targets()
for index,page in enumerate(writer.pages):
 assert abs(float(page.mediabox.width)-612)<.01 and abs(float(page.mediabox.height)-792)<.01
 for annot in page.get('/Annots',[]):
  obj=annot.get_object();action=obj.get('/A',{});uri=str(action.get('/URI',''))
  if uri.startswith('http://127.0.0.1:') and '#' in uri:
   target=uri.split('#',1)[1]
   if target in page_by_id:obj[NameObject('/A')]=DictionaryObject({NameObject('/S'):NameObject('/GoTo'),NameObject('/D'):ArrayObject([writer.pages[page_by_id[target]].indirect_reference,NameObject('/Fit')])})
# Range printing can omit destinations on other ranges. Restore every raw
# internal link against the full book, independent of each part's name tree.
if links:
 for page in writer.pages:
  page[NameObject('/Annots')]=ArrayObject([a for a in page.get('/Annots',[]) if target_of(a.get_object()) not in page_by_id])
 for index,rect,target in links:
  assert target in page_by_id and 0<=index<len(writer.pages),(index,target)
  assert len(rect)==4 and 0<=rect[0]<rect[2]<=612 and 0<=rect[1]<rect[3]<=792,rect
  annotation=DictionaryObject({NameObject('/Type'):NameObject('/Annot'),NameObject('/Subtype'):NameObject('/Link'),NameObject('/Rect'):ArrayObject([FloatObject(float(n)) for n in rect]),NameObject('/Border'):ArrayObject([NumberObject(0)]*3),NameObject('/A'):DictionaryObject({NameObject('/S'):NameObject('/GoTo'),NameObject('/D'):ArrayObject([writer.pages[page_by_id[target]].indirect_reference,NameObject('/Fit')])})})
  writer.pages[index]['/Annots'].append(writer._add_object(annotation))
 assert len(links)>=len(manifest['buildings']), 'Missing book navigation links'
 # Chapter/category branches and named entries are easier to browse than
 # a flat list of repeated atlas and profession headings.
 labels={'welcome':'Welcome','editions':'Setup and editions','commands':'Commands','workshop':'Object directory','machinery':'Quarry machinery','villages':'Start a settlement','people':'People and professions','buildings':'Building atlas','rooms':'Room directory','index':'Alphabetical index'}
 parents={};categories={};appendix=None;index_parents={}
 for p in manifest['pages']:
  topic=p['topic']
  if p['id'] in ('cover','contents','edition-notes'):
   writer.add_outline_item(p['title'],p['number']-1);continue
  if p.get('appendix') and appendix is None:appendix=writer.add_outline_item('Appendices',p['number']-1)
  if topic not in parents:parents[topic]=writer.add_outline_item(labels.get(topic,topic.replace('_',' ').title()),p['number']-1,parent=appendix if p.get('appendix') else None)
  parent=parents[topic]
  if p.get('indexKind'):
   kind=p['indexKind']
   if kind not in index_parents:index_parents[kind]=writer.add_outline_item({'buildings':'Buildings','professions':'Professions and special roles','blocks':'New blocks','glossary':'Glossary'}[kind],p['number']-1,parent=parent)
   parent=index_parents[kind]
   writer.add_outline_item(p['title']+' · '+str(p['number']),p['number']-1,parent=parent)
   for entry in manifest.get('lookups',{}).get(kind,[]):
    if entry.get('indexPage')==p['number'] or ('indexPage' not in entry and p['number']==next(s['number'] for s in manifest['pages'] if s.get('indexKind')==kind)):writer.add_outline_item(entry['name'],entry['page']-1,parent=parent)
  elif p.get('category'):
   key=p['category']
   if key not in categories:categories[key]=writer.add_outline_item(p['title'],p['number']-1,parent=parent)
   parent=categories[key]
   for b in manifest['buildings']:
    if b['page']==p['number']:writer.add_outline_item(b.get('name',b['id'].replace('_',' ').title()),p['number']-1,parent=parent)
  else:writer.add_outline_item(p.get('bookmarkTitle') or p['title'],p['number']-1,parent=parent)
# Printing small views repeats font/image objects. Deduplicate them without
# changing text, coordinates, masks or page links.
writer.compress_identical_objects()
with pdf.open('wb') as stream:writer.write(stream)
with pdfplumber.open(pdf) as doc:
 for index,page in enumerate(doc.pages):
  text=page.extract_text() or ''
  assert len(text)>70,f'Empty page {index+1}'
  assert str(index+1) in text,f'Missing folio {index+1}'
  for word in page.extract_words():
   assert word['x0']>=-1 and word['x1']<=613 and word['top']>=-1 and word['bottom']<=793,(index+1,word)
print(f'PDF: {len(links)} internal links restored. {len(reader.pages)} pages; every MediaBox is exactly 612 x 792 pt (8.5 x 11 in). Text and folios verified.')

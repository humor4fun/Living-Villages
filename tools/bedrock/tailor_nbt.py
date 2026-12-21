"""Independent, bounded native structure/NBT inspection. No item reconstruction.

Execution requires a separate root data/runtime grant. The optional established
Amulet LevelDB backend is imported ONLY after its approved closure verifies and
ONLY opens a new private copy of a positively stopped owned BDS world database.
Parser tests are synthetic format correctness, never Minecraft evidence.
"""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import struct
import sys
import re
import uuid
sys.dont_write_bytecode=True
from dataclasses import dataclass

if __package__ in (None, ''):
    sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from tools.bedrock.protocol import EvidenceError, Protocol, structured_payload
from tools.bedrock.runner import plain, inventory, inventory_hash, digest, world_identity, source_binding
from tools.workflow.verify_inputs import load_bound, verify

COLORS='white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()
STRUCTURE='living_villages:tailor_native_components'
MAX=8*1024*1024
@dataclass(frozen=True)
class Tag:
    kind:int
    value:object
    element_kind:int|None=None
    def __post_init__(self):
        if self.kind==9 and self.element_kind is None:
            object.__setattr__(self,'element_kind',self.value[0].kind if self.value else 10)

class Reader:
    def __init__(self,data):
        if not isinstance(data,bytes) or not 1<=len(data)<=MAX:raise EvidenceError('native NBT byte bound')
        self.data=data;self.pos=0;self.nodes=0
    def take(self,n):
        if n<0 or self.pos+n>len(self.data):raise EvidenceError('truncated native NBT')
        value=self.data[self.pos:self.pos+n];self.pos+=n;return value
    def number(self,fmt):return struct.unpack('<'+fmt,self.take(struct.calcsize('<'+fmt)))[0]
    def string(self):return self.take(self.number('H')).decode('utf8','strict')
    def payload(self,kind,depth=0):
        self.nodes+=1
        if depth>64 or self.nodes>200000:raise EvidenceError('native NBT nesting/node bound')
        formats={1:'b',2:'h',3:'i',4:'q'}
        if kind in (5,6):return Tag(kind,self.take(4 if kind==5 else 8))  # Opaque float bits: retain NaN payloads and signed zero.
        if kind in formats:return Tag(kind,self.number(formats[kind]))
        if kind==8:return Tag(kind,self.string())
        if kind in (7,11,12):
            count=self.number('i')
            if not 0<=count<=200000:raise EvidenceError('native NBT array bound')
            return Tag(kind,self.take(count) if kind==7 else tuple(self.number('i' if kind==11 else 'q') for _ in range(count)))
        if kind==9:
            child=self.number('B');count=self.number('i')
            if not 0<=count<=200000 or child not in range(13) or child==0 and count:raise EvidenceError('native NBT list bound/type')
            return Tag(kind,tuple(self.payload(child,depth+1) for _ in range(count)),child)
        if kind==10:
            result={}
            while True:
                child=self.number('B')
                if child==0:break
                name=self.string()
                if name in result:raise EvidenceError('duplicate native NBT field')
                result[name]=self.payload(child,depth+1)
            return Tag(kind,result)
        raise EvidenceError('unknown native NBT type')
    def root(self):
        if self.number('B')!=10:raise EvidenceError('native structure root must be compound')
        self.string();tag=self.payload(10)
        if self.pos!=len(self.data):raise EvidenceError('trailing native NBT bytes')
        return tag

def field(tag,name,kind):
    if tag.kind!=10 or name not in tag.value or tag.value[name].kind!=kind:raise EvidenceError('missing/unsupported native field: '+name)
    return tag.value[name]

def walk(tag,path=()):
    if tag.kind==10:
        yield path,tag
        for key,value in tag.value.items():yield from walk(value,path+(key,))
    elif tag.kind==9:
        for index,value in enumerate(tag.value):yield from walk(value,path+(index,))

def inspect_bytes(raw,token):
    """Examine actual typed native item compounds, not script observations/lore claims."""
    root=Reader(raw).root();structure=field(root,'structure',10)
    position_data=field(field(field(structure,'palette',10),'default',10),'block_position_data',10)
    expected={f'{token}:bed:{color}:plain':('bed',index,'plain') for index,color in enumerate(COLORS)}
    expected.update({f'{token}:banner:{color}:{pattern}':('banner',index,pattern) for index,color in enumerate(COLORS) for pattern in ('plain','white_cross','black_border')})
    seen={};observations=[]
    for path,outer in walk(position_data):
        if outer.value.get('Name')!=Tag(8,'living_villages:tailor_carrier'):continue
        name=field(field(field(outer,'tag',10),'display',10),'Name',8).value
        if name not in expected:raise EvidenceError('unexpected native carrier in inspection volume')
        if name in seen:raise EvidenceError('duplicate native produced carrier')
        if field(outer,'Count',1).value!=1:raise EvidenceError('native carrier count differs')
        kind,index,pattern=expected[name]
        outputs=[(p,item) for p,item in walk(outer) if item.value.get('Name')==Tag(8,'minecraft:'+kind)]
        if len(outputs)!=1:raise EvidenceError('missing/ambiguous actually produced native item')
        item_path,item=outputs[0]
        if field(item,'Count',1).value!=1 or field(item,'Damage',2).value!=(index if kind=='bed' else 15-index):raise EvidenceError('native item count/color mismatch')
        if kind=='banner':
            native=field(item,'tag',10)
            if native.value.get('Type',Tag(3,0))!=Tag(3,0):raise EvidenceError('ominous/unsupported native banner type')
            layers=native.value.get('Patterns',Tag(9,()))
            if layers.kind!=9:raise EvidenceError('unsupported native banner layers')
            wanted=() if pattern=='plain' else (Tag(10,{'Pattern':Tag(8,'cr' if pattern=='white_cross' else 'bo'),'Color':Tag(3,15 if pattern=='white_cross' else 0)}),)
            if layers.value!=wanted:raise EvidenceError('actual native banner layers differ')
        seen[name]=True;observations.append({'name':name,'native_path':list(path+item_path),'kind':kind,'color':COLORS[index],'pattern':pattern})
    if set(seen)!=set(expected):raise EvidenceError('missing native bed/banner outputs')
    return {'beds':16,'banners':48,'observations':observations,'raw_nbt_sha256':hashlib.sha256(raw).hexdigest()}

LIFECYCLE_NAMES=['tailor_transit_before','tailor_transit_after','tailor_death_before','tailor_death_after']
def lifecycle_carrier(raw):
    root=Reader(raw).root();matches=[]
    for path,carrier in walk(field(root,'structure',10)):
        if carrier.value.get('Name')!=Tag(8,'living_villages:tailor_carrier'):continue
        native=carrier.value.get('tag')
        if native is None or native.kind!=10:continue
        display=native.value.get('display')
        if display is None or display.kind!=10 or display.value.get('Name')!=Tag(8,'Native route owner'):continue
        if field(carrier,'Count',1).value!=1:raise EvidenceError('lifecycle native carrier count differs')
        slot=carrier.value.get('Slot')
        if slot is not None and slot.kind!=1:raise EvidenceError('unsupported physical native slot type')
        # Only the outer inventory address differs between actor and destination.
        # All nested/unknown native fields, native types and list order stay exact.
        matches.append(Tag(10,{key:value for key,value in carrier.value.items() if key!='Slot'}))
    if len(matches)!=1:raise EvidenceError('missing/ambiguous native lifecycle carrier')
    return matches[0]

def inspect_lifecycle_bytes(blobs):
    if set(blobs)!=set(LIFECYCLE_NAMES):raise EvidenceError('missing actual lifecycle structures')
    carriers={name:lifecycle_carrier(data) for name,data in blobs.items()}
    for before,after in [('tailor_transit_before','tailor_transit_after'),('tailor_death_before','tailor_death_after')]:
        if carriers[before]!=carriers[after]:raise EvidenceError('native carrier metadata changed across restart/death')
        outputs=[item for _,item in walk(carriers[after]) if item.value.get('Name')==Tag(8,'minecraft:banner')]
        if len(outputs)!=1 or field(outputs[0],'Count',1).value!=1 or field(outputs[0],'Damage',2).value!=4:raise EvidenceError('actual lifecycle banner color/count differs')
        native=field(outputs[0],'tag',10)
        if native.value.get('Type',Tag(3,0))!=Tag(3,0) or field(native,'Patterns',9).value!=(Tag(10,{'Pattern':Tag(8,'bo'),'Color':Tag(3,0)}),):raise EvidenceError('actual lifecycle black-border pattern differs')
    return {'typed_native_restart_metadata_equal':True,'typed_native_death_metadata_equal':True,'actual_blue_black_border_preserved':True,'only_normalized_field':'outer physical Slot','raw_nbt_sha256':{name:hashlib.sha256(data).hexdigest() for name,data in blobs.items()}}

def inspect_closed_world(plan_path,plan_sha,result_path,result_sha,reader_manifest,reader_sha,output):
    """No discovery/install, user-world access or reads of unapproved native providers."""
    if digest(plain(plan_path))!=plan_sha or digest(plain(result_path))!=result_sha:raise EvidenceError('native plan/result hash mismatch')
    plan=structured_payload(Path(plan_path).read_text());result=structured_payload(Path(result_path).read_text())
    if plan.get('world_name')!='probe_'+uuid.UUID(plan['identity']['probe_uuid']).hex:raise EvidenceError('not a named owned probe world')
    if source_binding()!=plan['source']:raise EvidenceError('native inspection source/head/tree changed')
    policy=plan['probe'].get('native_inspection')
    kind=policy.get('kind') if isinstance(policy,dict) else None
    if kind not in ('tailor_components_v1','tailor_lifecycle_v1') or policy!={'kind':kind,'tool':'tools/bedrock/tailor_nbt.py','sha256':digest(Path(__file__)),'structures':[STRUCTURE] if kind=='tailor_components_v1' else ['living_villages:'+name for name in LIFECYCLE_NAMES]}:raise EvidenceError('wrong independent inspection policy')
    if result.get('status')!='OBSERVED_LINUX_BDS_ONLY' or result.get('plan_sha256')!=plan_sha or not result.get('postguards') or not all(v is True for v in result['postguards'].values()):raise EvidenceError('native run not positively guarded')
    phases=result.get('phases',[]);expected_phases=[('initial',plan['cases'])]+([('restart',plan['restart_cases'])] if plan['restart_cases'] else [])
    if len(phases)!=len(expected_phases):raise EvidenceError('missing actual native phases')
    for phase,(name,cases) in zip(phases,expected_phases):
        log=plain(Path(plan['run'])/'evidence'/(name+'.log'))
        if log.stat().st_size>2*1024*1024 or digest(log)!=phase['log_sha256']:raise EvidenceError('native raw log changed/oversized')
        protocol=Protocol(plan['identity'],plan['engine_version'],cases,name,plan['probe']['max_ticks'])
        for line in log.read_text().splitlines():protocol.line(line)
        protocol.complete()
        if protocol.records!=phase['records']:raise EvidenceError('native observations differ from raw log')
    phase=phases[-1]
    if type(phase.get('exit')) is not int or phase['exit']!=0 or phase.get('error') or not all(phase.get(k) is True for k in ('clean_stop_waited','stdout_eof','owned_group_empty')):raise EvidenceError('native process not positively stopped/reaped')
    world=plain(Path(plan['run'])/'worlds'/plan['world_name'],True)
    if world_identity(world)!=plan['world_directory']:raise EvidenceError('owned native world directory replaced')
    before=inventory(world)
    if before!=phase['world_after_exit']:raise EvidenceError('closed native world changed')
    binding=load_bound(reader_manifest,reader_sha);verify(binding)
    # Explicit future runtime approval must include all backend/support bytes.
    import importlib.util
    expected={r['path']:r for r in binding['inventory'] if r['kind']=='file'}
    module_spec=importlib.util.find_spec('leveldb')
    if module_spec is None or not module_spec.origin:raise EvidenceError('approved native reader unavailable')
    module=Path(module_spec.origin).resolve()
    if str(module) not in expected or digest(module)!=expected[str(module)]['sha256']:raise EvidenceError('unbound native database reader')
    output=Path(output).absolute()
    if output.parent!=plain(Path(plan['run'])/'evidence',True) or not re.fullmatch(r'[A-Za-z0-9_-]{1,64}',output.name):raise EvidenceError('inspection must be a direct owned evidence child')
    if output.exists():raise EvidenceError('fresh private inspection output required')
    output.mkdir(mode=0o700)
    store=None
    try:
        db=plain(world/'db',True);files=inventory(db)
        if len(files)>512 or sum(r['bytes'] for r in files)>64*1024*1024:raise EvidenceError('private database copy bound')
        copy=output/'db';copy.mkdir(mode=0o700)
        for row in files:
            target=copy/row['path'];target.parent.mkdir(mode=0o700,parents=True,exist_ok=True);shutil.copyfile(db/row['path'],target);target.chmod(0o600)
        if inventory(copy)!=files:raise EvidenceError('private native database copy differs')
        plain(copy/'CURRENT')  # Existing native database mandatory; never phantom inputs.
        from leveldb import LevelDB
        store=LevelDB(str(copy))
        names=policy['structures']
        blobs={}
        for name in names:
            raw=store[('structuretemplate_'+name).encode()]
            if not isinstance(raw,bytes) or len(raw)>MAX:raise EvidenceError('native structure byte bound')
            p=output/(name.split(':')[1]+'.nbt');p.write_bytes(raw);p.chmod(0o600);blobs[name.split(':')[1]]=raw
        report=inspect_bytes(blobs['tailor_native_components'],plan['identity']['probe_uuid']) if kind=='tailor_components_v1' else inspect_lifecycle_bytes(blobs)
    finally:
        finish_inspection(store,binding,world,before,plan['world_directory'],output,plan['source'])
    report.update(status='NATIVE_TAILOR_COMPONENTS_INSPECTED' if kind=='tailor_components_v1' else 'NATIVE_TAILOR_LIFECYCLE_INSPECTED',source=plan['source'],identity=plan['identity'],plan_sha256=plan_sha,result_sha256=result_sha,reader_manifest_sha256=reader_sha,world_checkpoint_sha256=inventory_hash(before),database_input=files)
    p=output/'inspection.json';p.write_text(json.dumps(report,indent=2)+'\n');p.chmod(0o600);return report

def finish_inspection(store,binding,world,before,directory,output,source=None):
    # Closing proof is independent of parser/backend/close failures. Keep every
    # guard outcome and retained copy/raw bytes; never delete a failed attempt.
    outcomes={};errors=[]
    def guard(name,work):
        try:work();outcomes[name]=True
        except Exception as ex:outcomes[name]=False;errors.append(name+': '+repr(ex))
    if store is not None:guard('owned_reader_close',store.close)
    guard('approved_reader_unchanged',lambda:verify(binding))
    if source is not None:
        def unchanged_source():
            if source_binding()!=source:raise EvidenceError('native inspection source changed')
        guard('source_unchanged',unchanged_source)
    def original():
        if world_identity(world)!=directory or inventory(world)!=before:raise EvidenceError('original native world changed')
    guard('original_closed_world_unchanged',original)
    def modes():
        for child in output.rglob('*'):
            if child.is_symlink():raise EvidenceError('unexpected private reader symlink')
            child.chmod(0o700 if child.is_dir() else 0o600)
    guard('private_evidence_modes',modes)
    p=output/'postguards.json';p.write_text(json.dumps({'guards':outcomes,'errors':errors},indent=2)+'\n');p.chmod(0o600)
    if errors:raise EvidenceError('Independent native inspection closing failure: '+'; '.join(errors))

def main():
    p=argparse.ArgumentParser(description=__doc__)
    for arg in ('plan','plan-sha256','result','result-sha256','reader-manifest','reader-manifest-sha256','output'):p.add_argument('--'+arg,required=True)
    args=p.parse_args();inspect_closed_world(args.plan,args.plan_sha256,args.result,args.result_sha256,args.reader_manifest,args.reader_manifest_sha256,args.output)
if __name__=='__main__':main()

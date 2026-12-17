#!/usr/bin/env python3
"""Prepare a fresh isolated Bedrock action-probe plan; NEVER launches an engine or grants a slot."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import uuid

def sha(path):
    digest=hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda:stream.read(1024*1024),b''):digest.update(block)
    return digest.hexdigest()

def write(path,value):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(value,indent=2)+'\n')

def prepare(root,engine,out,mode,vanilla_cow=None):
    root=root.resolve();engine=engine.resolve();out=out.resolve()
    if mode not in ['shear','eggs','dispenser-milk','dispenser-feed','native-custody','component-feed']:raise ValueError('Unknown probe mode')
    if out.exists():raise ValueError('Use a new exclusive attempt directory; existing receipts are immutable')
    if not out.is_relative_to(root/'.build-cache/issue50'):raise ValueError('Output must be inside this worker issue50 evidence directory')
    binary=engine/'bedrock_server'
    # Root explicitly qualified this exact official Linux runtime for clone
    # smoke only. This pin grants no action, device or 1.26.40 qualification.
    if sha(binary)!='e8acca93e468e523677c2958c9c93c1aab8e26e85c38a7cced9aa1c85514c765':raise ValueError('Unexpected BDS 1.26.71.1 binary')
    if subprocess.check_output(['git','status','--porcelain'],cwd=root,text=True).strip():raise ValueError('Commit clean source before preparing a native probe proposal')
    inventory=[]
    for path in sorted(engine.rglob('*')):
        if path.is_symlink():raise ValueError('Runtime input symlinks require separate explicit qualification')
        if path.is_file():inventory.append({'path':str(path),'sha256':sha(path),'bytes':path.stat().st_size})
    head=subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()
    tree=subprocess.check_output(['git','rev-parse','HEAD^{tree}'],cwd=root,text=True).strip()
    additional=[];cow=None
    if mode=='component-feed':
        if vanilla_cow is None:raise ValueError('Declare exact pinned vanilla cow source for component-feed proposal')
        vanilla_cow=vanilla_cow.resolve();patch=root/'tools/rancher/probe/cow-feed-patch.json';spec=json.loads(patch.read_text())
        if sha(vanilla_cow)!=spec['pinned_vanilla_sha256']:raise ValueError('Pinned vanilla cow bytes differ')
        cow=json.loads(vanilla_cow.read_text());components=cow['minecraft:entity']['components']
        for key,value in spec['add_components'].items():
            if key in components:raise ValueError('Probe patch cannot replace native components')
            components[key]=value
        additional=[{'path':str(vanilla_cow),'sha256':sha(vanilla_cow)},{'path':str(patch),'sha256':sha(patch)}]
    run=str(uuid.uuid4());out.mkdir(parents=True,exist_ok=False)
    pack=out/'behavior_packs/rancher_probe';(pack/'scripts').mkdir(parents=True)
    header=str(uuid.uuid4());module=str(uuid.uuid4())
    write(pack/'manifest.json',{'format_version':2,'header':{'name':'Rancher native action probe','description':'Private probe, never a production pack','uuid':header,'version':[1,0,0],'min_engine_version':[1,26,40]},'modules':[{'type':'script','language':'javascript','uuid':module,'version':[1,0,0],'entry':'scripts/main.js'}],'dependencies':[{'module_name':'@minecraft/server','version':'2.9.0'}]})
    if mode in ['native-custody','component-feed']:
        manifest=json.loads((pack/'manifest.json').read_text());manifest['modules'].insert(0,{'type':'data','uuid':str(uuid.uuid4()),'version':[1,0,0]});write(pack/'manifest.json',manifest);(pack/'entities').mkdir()
        if mode=='native-custody':
            source=root/'packs/living_villages_bp/entities/rancher_custody.json';(pack/'entities/rancher_custody.json').write_bytes(source.read_bytes());additional.append({'path':str(source),'sha256':sha(source)})
        else:write(pack/'entities/cow.json',cow)
    script=root/'tools/rancher/probe/main.js';(pack/'scripts/main.js').write_bytes(script.read_bytes());(pack/'scripts/settings.js').write_text('export const MODE='+json.dumps(mode)+';\nexport const RUN_ID='+json.dumps(run)+';\n')
    write(out/'worlds/RancherProbe/world_behavior_packs.json',[{'pack_id':header,'version':[1,0,0]}])
    write(out/'config/default/permissions.json',{'allowed_modules':['@minecraft/server']})
    for name in ['definitions','data']:
        (out/name).symlink_to('/run/engine/'+name,target_is_directory=True)
    for name in ['behavior_packs','resource_packs']:
        folder=out/name;folder.mkdir(exist_ok=True)
        for path in (engine/name).iterdir():
            if (folder/path.name).exists():raise ValueError('Probe pack collides with vanilla runtime')
            (folder/path.name).symlink_to('/run/engine/'+name+'/'+path.name,target_is_directory=path.is_dir())
    (out/'server.properties').write_text('server-name=Rancher native probe\nlevel-name=RancherProbe\nlevel-type=FLAT\nlevel-seed=50\nallow-cheats=true\nonline-mode=false\nallow-list=false\nmax-players=1\nserver-port=19148\nserver-portv6=19149\nview-distance=4\ntick-distance=4\ncontent-log-file-enabled=true\n')
    write(out/'allowlist.json',[]);write(out/'permissions.json',[])
    argv=['/usr/bin/bwrap','--die-with-parent','--unshare-user','--uid','0','--gid','0','--unshare-net','--unshare-pid','--ro-bind','/','/','--bind',str(out),'/run','--ro-bind',str(engine),'/run/engine','--tmpfs','/tmp','--proc','/proc','--dev','/dev','--chdir','/run','/usr/bin/env','LD_LIBRARY_PATH=/run/engine','/run/engine/bedrock_server']
    prepared_inputs=[];prepared_links=[]
    for path in sorted(out.rglob('*')):
        if path.is_symlink():prepared_links.append({'path':str(path.relative_to(out)),'target':os.readlink(path)})
        elif path.is_file():prepared_inputs.append({'path':str(path.relative_to(out)),'sha256':sha(path),'bytes':path.stat().st_size})
    plan={'schema':1,'status':'PREPARED_NOT_ADMITTED_NOT_EXECUTED','run_id':run,'source_head':head,'source_tree':tree,'mode':mode,'runtime_version':'1.26.71.1','production_api':'2.9.0','production_min_engine':[1,26,40],'runtime_root':str(engine),'runtime_inventory':inventory,'additional_source_inputs':additional,'prepared_inputs':prepared_inputs,'prepared_links':prepared_links,'helper':str(root/'tools/rancher/prepare-probe.py'),'helper_sha256':sha(root/'tools/rancher/prepare-probe.py'),'probe_source':str(script),'probe_source_sha256':sha(script),'argv':argv,'cwd':str(out),'requested_limits':{'wall_seconds':660 if mode=='eggs' else 120 if mode in ['dispenser-feed','component-feed'] else 60,'cleanup_seconds':15,'memory_mib':2048,'cpu_count':2,'output_bytes':1048576},'required_manager_binding':['Fresh explicit executor/slot grant on exact source, plan, native runtime inventory and helper closure','Qualified bounded owned-process stdin/stdout launcher that sends stop after matching run PASS/FAIL and waits for actual terminal exit','Namespace/socket-context review: the successful clone smoke used a separately reviewed helper; do not infer this argv is qualified','Pre/post complete native/runtime/source/overlay guards; no mutation of canonical engine','No long egg execution under a shear/clone/short compile grant'],'scope':'Native exact-source drop shearing/egg, native pickup/whole-stack custody, or milk/feed action hypotheses only; no production/full recovery/platform/oldest-engine qualification; negative hypotheses exclude only exact tested routes'}
    write(out/'plan.json',plan)
    return {'plan':str(out/'plan.json'),'plan_sha256':sha(out/'plan.json'),'mode':mode,'files_hashed':len(inventory),'engine_executed':False,'status':plan['status']}

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--engine',type=Path,required=True);parser.add_argument('--out',type=Path,required=True);parser.add_argument('--mode',choices=['shear','eggs','dispenser-milk','dispenser-feed','native-custody','component-feed'],required=True);parser.add_argument('--vanilla-cow',type=Path);args=parser.parse_args()
    print(json.dumps(prepare(Path.cwd(),args.engine,args.out,args.mode,args.vanilla_cow),indent=2))
if __name__=='__main__':main()

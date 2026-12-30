"""Source-owned explicit Tailor probe closure authoring/verification, never preparation.

No engine/provider imports, runtime discovery, private world copies or subprocess
execution other than read-only Git inventory. Reusable manifests remain tracked.
"""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

ROOT=Path(__file__).resolve().parents[2]
FILES=['tests/native/tailor-bedrock-fixture.js','tests/native/tailor-delivery-bedrock.js','tests/native/tailor-restart-bedrock.js','tests/native/tailor-components-bedrock.js','tests/native/loaded-blocks.js']
ROUTE=['tailor_native_pickup_walk_sealed_arrival_and_collection_no_replay','tailor_native_reinit_and_replacement_require_explicit_endpoint_reapproval','tailor_native_full_destination_retains_paid_transit_batch','tailor_native_transit_cancellation_physically_returns_paid_carrier']
SPECS=[('tailor-delivery.json','feature',FILES[1],ROUTE,[],False),('tailor-restart.json','restart',FILES[2],['tailor_paid_transit_checkpoint_before_process_exit'],['tailor_paid_native_transit_survives_process_restart_once','tailor_worker_death_preserves_one_actual_native_drop_without_replay'],'lifecycle'),('tailor-components.json','feature',FILES[3],['tailor_all_native_beds_and_banner_layers_saved_for_independent_inspection'],[],True)]
def sha(path):return hashlib.sha256(Path(path).read_bytes()).hexdigest()
def manifests(root=ROOT):
    root=Path(root)
    tracked=subprocess.check_output(['git','ls-files','-z','--','packs/living_villages_bp','packs/living_villages_rp'],cwd=root).decode().split('\0')
    scripts=[p for p in tracked if p.startswith('packs/living_villages_bp/scripts/') and p.endswith('.js')]
    pack_files=[]
    for p in sorted(filter(None,tracked)):
        if '/scripts/' in p or p.endswith('/manifest.json'):continue
        prefix='packs/living_villages_bp/' if p.startswith('packs/living_villages_bp/') else 'packs/living_villages_rp/'
        pack_files.append({'path':p,'target':('behavior/' if prefix.endswith('_bp/') else 'resource/')+p[len(prefix):],'sha256':sha(root/p)})
    rows=[{'path':p,'target':p,'sha256':sha(root/p)} for p in sorted(scripts+FILES)]
    result={}
    for name,stage,entry,cases,restart,inspect in SPECS:
        result[name]={'schema':2,'stage':stage,'api':'2.9.0','min_engine':[1,26,40],'entry':entry,'files':rows,'pack_files':pack_files,'cases':cases,'restart_cases':restart,'max_ticks':1200,'native_inspection':{'kind':'tailor_lifecycle_v1' if inspect=='lifecycle' else 'tailor_components_v1','tool':'tools/bedrock/tailor_nbt.py','sha256':sha(root/'tools/bedrock/tailor_nbt.py'),'structures':['living_villages:tailor_'+name for name in ['transit_before','transit_after','death_before','death_after']] if inspect=='lifecycle' else ['living_villages:tailor_native_components']} if inspect else None}
    return result

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('action',choices=['write','verify']);args=p.parse_args()
    for name,spec in manifests().items():
        path=ROOT/'tools/bedrock'/name
        if args.action=='write':path.write_text(json.dumps(spec,indent=2)+'\n')
        elif json.loads(path.read_text())!=spec:raise SystemExit('Source/manifest closure drift: '+name)
        print(name,sha(path),len(spec['files']),len(spec['pack_files']))
if __name__=='__main__':main()

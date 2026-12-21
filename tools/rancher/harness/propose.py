#!/usr/bin/env python3
"""Static current-source proposal ONLY. Never reads runtime/inventory or launches tools."""
import argparse,hashlib,json,subprocess
from pathlib import Path
ROOT=Path(__file__).resolve().parents[3]
def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def proposal():
    git=lambda *args:subprocess.check_output(['git',*args],cwd=ROOT,text=True).strip()
    head,tree,base=git('rev-parse','HEAD'),git('rev-parse','HEAD^{tree}'),git('rev-parse','origin/main')
    if git('status','--porcelain'):raise ValueError('Commit clean source before binding proposal')
    rows=[]
    for mode in ['smoke','metadata-restart','shear','shear-diagnostic','milk','feed','custody']:
        path='tools/bedrock/'+('smoke.json' if mode=='smoke' else 'restart.json') if mode in ['smoke','metadata-restart'] else 'tools/rancher/harness/'+mode+'.json'
        spec=json.loads((ROOT/path).read_text())
        for row in spec['files']:
            if sha(ROOT/row['path'])!=row['sha256']:raise ValueError('source closure mismatch '+row['path'])
        attempt='rancher254-'+head[:12]+'-'+mode+'-UNIQUE'
        argv=['python3','tools/bedrock/runner.py','prepare','--attempt',attempt,'--probe',path,'--preparation-admission','MANAGER_PREPARATION_JSON','--engine','MANAGER_OFFICIAL_ENGINE_ROOT','--version','1.26.71.1','--binary-sha','e8acca93e468e523677c2958c9c93c1aab8e26e85c38a7cced9aa1c85514c765','--readme-sha','MANAGER_README_SHA256','--inventory','MANAGER_PINNED_INVENTORY_JSON','--archive','MANAGER_OFFICIAL_ARCHIVE','--archive-sha','dfc2a3ff333d486442b774afac16ea1ef45bdb6f52bdd894add89573fbba2bb6']
        if spec['stage']!='smoke':argv+=['--smoke-receipt','SAME_SOURCE_QUALIFIED_SMOKE_RESULT']
        rows.append(dict(mode=mode,manifest=path,manifest_sha256=sha(ROOT/path),closure=spec['files'],cases=spec['cases'],restart_cases=spec['restart_cases'],max_ticks=spec['max_ticks'],prepare_argv_template=argv,execute_argv_template=['python3','tools/bedrock/runner.py','execute','--attempt',attempt,'--plan-sha','SEALED_PLAN_SHA256','--admission','MANAGER_EXECUTION_JSON']))
    return dict(schema=1,status='STATIC_UNADMITTED_UNSEALED_NO_RUNTIME_READ',head=head,tree=tree,literal_base=base,engine_version='1.26.71.1',api='2.9.0',minimum_engine_acceptance=False,plans=rows,remaining_bindings=['Manager exact inventory/archive/README paths/hashes and complete immutable support/runtime/helper/tool/environment closure','Current-source full offline/npm/source gates and separate native preparation resources','Same-source smoke then metadata restart receipts; distinct owned attempt and exact-plan execution grant for each feature','Feature per-phase90s/2CPU/4GiB sampled RSS/2MiB output/128MiB disk; restart240s outer, cleanup10s each; hard containment if manager requires'],blocked_profiles={'native-private-pickup':'reviewed data module/entity asset adapter required','component-feed':'reviewed pinned additive native cow data asset adapter required','natural-eggs':'reviewed longer untouched native timer profile/grant required'},full_gates=[['npm','test'],['npm','run','check:source'],['bash','tools/java/gradle.sh','compileJava','compileClientJava','test','runGameTest','--offline','--no-daemon','--max-workers=1']],full_gates_status='NOT_ADMITTED_NOT_EXECUTED; complete qualified full plans still require manager sealing',source_hold=True)
if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--out',type=Path,required=True);args=parser.parse_args()
    out=args.out.resolve()
    if not out.is_relative_to(ROOT/'.build-cache/issue50'):raise ValueError('Output must stay in owned ignored issue50 evidence')
    result=proposal();out.parent.mkdir(parents=True,exist_ok=True)
    with out.open('x') as stream:json.dump(result,stream,indent=2);stream.write('\n')
    print(json.dumps({'status':result['status'],'head':result['head'],'plans':len(result['plans']),'path':str(out),'sha256':sha(out)}))

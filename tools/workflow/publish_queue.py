import argparse
import json
import pathlib
import subprocess
import time
import sys
import textwrap

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[2] / "skills/living-villages-workflow/scripts"))
from workflow import atomic, lock


def main():
    parser = argparse.ArgumentParser(description="Validate the versioned issue queue; publication requires --publish.")
    parser.add_argument('--root', type=pathlib.Path, default=pathlib.Path(__file__).resolve().parents[2])
    parser.add_argument('--repo', default='humor4fun/Living-Villages')
    parser.add_argument('--checkpoint', type=pathlib.Path, help='default: docs/implementation/issues.json')
    parser.add_argument('--publish', action='store_true')
    parser.add_argument('--refresh', nargs='*', default=[], metavar='PLAN_KEY', help='refresh only named issues; requires --publish')
    parser.add_argument('--github-fixture', type=pathlib.Path, help='offline fake API; never contacts GitHub')
    parser.add_argument('--fixture-output', type=pathlib.Path, help='save fake API mutations for isolated tests')
    args = parser.parse_args()
    if args.refresh and not args.publish:
        parser.error('--refresh requires explicit --publish')
    if args.publish:
        with lock(args.root.resolve() / '.build-cache/queue-publisher'):
            execute(args)
    else:
        execute(args)


def execute(args):
    ROOT = args.root.resolve()
    PLAN = ROOT / 'docs/implementation'
    REPO = args.repo
    LABELS = {
        'lv:ready': ('0E8A16', 'Dependencies complete; available for a worker to claim'),
        'lv:blocked': ('D93F0B', 'Waiting for linked implementation dependencies'),
        'lv:in-progress': ('FBCA04', 'Claimed by one worker; ownership recorded in issue'),
        'lv:tracking': ('5319E7', 'Master implementation queue and release coordination'),
        'lv:foundation': ('1D76DB', 'Shared runtime, persistence or edition foundation'),
        'lv:profession': ('0052CC', 'One resident profession or special role'),
        'lv:building': ('006B75', 'One building family and its economic service'),
        'lv:system': ('B60205', 'Gameplay system or native edition port'),
        'lv:guide': ('C5DEF5', 'Player guide, artwork and appendix work'),
    }
    checkpoint = args.checkpoint or PLAN / 'issues.json'
    state = json.loads(checkpoint.read_text()) if checkpoint.exists() else {
        'repository': REPO, 'baseline': '65a95f4', 'master': None, 'issues': {}
    }
    if state['repository'] != REPO:
        raise ValueError('checkpoint repository differs from --repo')
    plans = sum([json.loads((PLAN / file).read_text()) for file in ('systems.json', 'professions.json', 'buildings.json')], [])
    bykey = {p['key']: p for p in plans}
    if not (len(bykey) == len(plans)):
        raise ValueError('Duplicate plan keys')
    catalog = json.loads(subprocess.check_output(['node', str(pathlib.Path(__file__).with_name('catalog.mjs')), str(ROOT)], cwd=ROOT))
    if not ({p['key'] for p in plans if p['key'].startswith('building:')} == {'building:'+p for p in catalog['buildings']}):
        raise ValueError('queue validation failed')
    if not ({p['key'] for p in plans if p['key'].startswith('profession:')} == {'profession:'+p for p in catalog['roles']}):
        raise ValueError('queue validation failed')
    if not (set(sum([p.get('comments', []) for p in plans], [])) == set(range(1,65))):
        raise ValueError('Missing comment coverage')
    ordered = []
    seen = set()
    def visit(key, stack=()):
        if key in seen:
            return
        if not (key in bykey):
            raise ValueError('Unknown dependency '+key)
        if not (key not in stack):
            raise ValueError('Dependency cycle: '+str(stack+(key,)))
        for dep in bykey[key].get('dependsOn', []):
            visit(dep, stack+(key,))
        seen.add(key)
        ordered.append(bykey[key])
    for p in plans:
        visit(p['key'])

    def save():
        atomic(checkpoint, state)

    # gh accepts JSON on stdin: no shared request file or temporary publication paths.
    fixture = json.loads(args.github_fixture.read_text()) if args.github_fixture else None
    writes = []
    last_write = 0

    def api(endpoint, data=None, method=None):
        nonlocal last_write
        if fixture is not None:
            method = method or ('POST' if data is not None else 'GET')
            if method == 'GET':
                if '/labels' in endpoint:
                    return fixture.get('labels', [])
                page = int(endpoint.rsplit('page=', 1)[1])
                return fixture.get('issues', [])[(page-1)*100:page*100]
            writes.append({'endpoint': endpoint, 'method': method, 'data': data})
            if args.fixture_output:
                atomic(args.fixture_output, writes)
            if method == 'PATCH':
                return None
            if '/labels' in endpoint:
                return data
            number = max([r['number'] for r in fixture.get('issues', [])] + [0]) + 1
            result = dict(data, number=number, html_url='https://example.invalid/issues/'+str(number), state='open')
            fixture.setdefault('issues', []).append(result)
            return result
        command = ['gh', 'api', endpoint]
        if data is not None:
            time.sleep(max(0, 2.1-(time.monotonic()-last_write)))
            command += ['--method', method or 'POST', '--input', '-']
        result = subprocess.run(command, input=json.dumps(data) if data is not None else None,
                                cwd=ROOT, check=True, text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        if data is not None:
            last_write = time.monotonic()
        return json.loads(result.stdout) if result.stdout.strip() else None

    gate = '''
    ### Integration and release acceptance

    - [ ] Implement equivalent player behavior in Bedrock and Java; document and test native API differences.
    - [ ] Require real supplies, appropriate staff/tools and intact equipment; show actionable shortages. Keep player stores freely accessible and preserve current free basic clinic care.
    - [ ] Preserve stable UUIDs, appearance IDs, old layouts/save migrations, native item metadata and recoverable pending operations. Test interruption, reload and interference where relevant.
    - [ ] Update authored player-guide source for implemented behavior and manually review mechanic instructions. Generated guide/PDF work follows current manager artifact policy.
    - [ ] Freeze source and pass full `npm test`, the approved source-only checker, and applicable native compile/unit/GameTest checks before ready/review. Bind exact base/dependency/tool/command/log evidence; request a manager slot before expensive suites. Run catalog generation after geometry changes.
    - [ ] Push the coherent tested source and record evidence. Manager owns review and integration; implemented/tested issues may close after confirmed merge without a release. Guide/PDF/package/publication work is paused under current policy; future batches require explicit resumption, the 25-closure milestone or direct user request, and at most one artifact batch per hour.
    - [ ] Report mock tests, native headless server tests and physical Minecraft/Android/Xbox acceptance separately. Hosted CI is currently blocked by an account billing lock; do not claim a CI or device pass without evidence.

    ### Worker claim

    Unclaimed. Coordinator: claim with `lv:in-progress`, record worker and isolated branch/worktree, and remove `lv:ready`. Only one worker owns this issue at a time. Keep blocked dependencies visible. Source must pass its own applicable checks before readiness; closure follows confirmed merge and acceptance evidence. Labels never grant test slots or integration approval.
    '''

    def body(p):
        text = f"<!-- living-villages-plan:{p['key']} -->\n\nPart of #{state['master']['number']}. **Planned work; not implemented.** Plan key: `{p['key']}`.\n\n{p['summary']}\n"
        if p.get('group'):
            text += '\nClassification: '+p['group']+'.\n'
        if p.get('comments'):
            text += '\nUser browser comments: '+', '.join(map(str,p['comments']))+'.\n'
        for field, title in [('inputs','Inputs and custody'), ('outputs','Outputs and player result'), ('staff','Staff'), ('equipment','Equipment / site')]:
            if p.get(field):
                text += '\n### '+title+'\n\n'+'\n'.join('- '+v for v in p[field])+'\n'
        text += '\n### Implementation plan\n\n'+'\n'.join(str(i+1)+'. '+v for i,v in enumerate(p['steps']))+'\n'
        text += '\n### Feature acceptance\n\n'+'\n'.join('- [ ] '+v for v in p['acceptance'])+'\n'
        deps=p.get('dependsOn', [])
        text += '\n### Dependencies\n\n'+ ('\n'.join('- [ ] #'+str(state['issues'][d]['number'])+' — '+bykey[d]['title'] for d in deps) if deps else 'None. Ready for coordinated implementation.')+'\n'
        text += textwrap.dedent(gate)
        text += '\nInitial plan and worker protocol: [source](https://github.com/'+REPO+'/blob/main/docs/implementation/README.md).\n'
        return text

    print(json.dumps({'plans':len(plans), 'buildings':len(catalog['buildings']), 'professionsAndSpecialRoles':len(catalog['roles']), 'commentsCovered':64, 'dependencyGraph':'acyclic', 'previouslyPublished':len(state['issues'])}), flush=True)
    if not args.publish:
        raise SystemExit(0)
    for key in args.refresh:
        if key not in bykey:
            raise ValueError('unknown refresh key: '+key)
    # Reconcile server markers before resuming after any interrupted create/checkpoint.
    existing=[]
    page=1
    while True:
        rows=api(f'repos/{REPO}/issues?state=all&per_page=100&page={page}')
        existing += rows
        if len(rows)<100:
            break
        page+=1
    matched = set()
    master_matched = False
    for row in existing:
        if 'pull_request' in row:
            continue
        if '<!-- living-villages-master-plan -->' in (row.get('body') or '').splitlines()[:2]:
            if state['master'] and state['master']['number'] != row['number']:
                raise ValueError('duplicate master markers; manual reconciliation required')
            master_matched = True
            state['master']={'number':row['number'], 'url':row['html_url']}
        for line in (row.get('body') or '').splitlines()[:2]:
            if line.startswith('<!-- living-villages-plan:') and line.endswith(' -->'):
                key=line[len('<!-- living-villages-plan:'):-len(' -->')]
                if key in bykey:
                    matched.add(key)
                    if key in state['issues'] and state['issues'][key]['number'] != row['number']:
                        raise ValueError('duplicate/conflicting plan markers: '+key)
                    state['issues'][key]={'number':row['number'],'url':row['html_url']}
    if set(state['issues']) - matched or (state['master'] and not master_matched):
        raise ValueError('checkpoint references missing remote markers; reconcile manually')
    existing_labels={v['name'] for v in api(f'repos/{REPO}/labels?per_page=100')}
    for label,(color,desc) in LABELS.items():
        if label not in existing_labels:
            api(f'repos/{REPO}/labels', {'name':label, 'color':color, 'description':desc})
    if not state['master']:
        result=api(f'repos/{REPO}/issues', {'title':'[Master plan] Settlement economy, all roles/buildings, edition parity and guidebook', 'body':'<!-- living-villages-master-plan -->\n\nPublishing the complete dependency-linked implementation queue. All entries are planned work. Full inventory and worker protocol will be attached after publication.', 'labels':['lv:tracking']})
        state['master']={'number':result['number'], 'url':result['html_url']}
        save()
        print('Created master '+result['html_url'],flush=True)
    save()
    for p in ordered:
        if p['key'] in state['issues']:
            continue
        category=p['key'].split(':')[0]
        result=api(f'repos/{REPO}/issues', {'title':p['title'], 'body':body(p), 'labels':['lv:'+category, 'lv:blocked' if p.get('dependsOn') else 'lv:ready']})
        state['issues'][p['key']]={'number':result['number'],'url':result['html_url']}
        save()
        print(f"Created {len(state['issues'])}/{len(plans)} #{result['number']} {p['key']}",flush=True)
    for key in args.refresh:
        if not (key in state['issues']):
            raise ValueError(key)
        p=bykey[key]
        api(f"repos/{REPO}/issues/{state['issues'][key]['number']}", {'body':body(p)}, 'PATCH')
        print('Refreshed '+key,flush=True)
    closed_numbers={row['number'] for row in existing if row.get('state')=='closed'}
    master='<!-- living-villages-master-plan -->\n\n'+(PLAN/'README.md').read_text()
    master += '\n## Issue inventory\n\n'
    for category,title in [('foundation','Shared foundations'),('system','Gameplay systems and native ports'),('guide','Guide and artwork'),('profession','41 professions and four special roles'),('building','89 building families')]:
        master += '\n### '+title+'\n\n'
        for p in plans:
            if p['key'].startswith(category+':'):
                master += '- ['+('x' if state['issues'][p['key']]['number'] in closed_numbers else ' ')+'] #'+str(state['issues'][p['key']]['number'])+' — '+p['title'].split('] ',1)[-1]+'\n'
    master += '\n## Browser comment coverage\n\n'
    for comment in range(1,65):
        master += '- '+str(comment)+': '+', '.join('#'+str(state['issues'][p['key']]['number']) for p in plans if comment in p.get('comments',[]))+'\n'
    if not (len(master)<65536):
        raise ValueError('queue validation failed')
    api(f"repos/{REPO}/issues/{state['master']['number']}", {'body':master}, 'PATCH')
    print('COMPLETE '+state['master']['url'],flush=True)


if __name__ == '__main__':
    main()

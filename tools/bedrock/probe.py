"""Versioned, finite probe interface; all source inputs must be tracked and pinned."""
import re
import subprocess
from pathlib import Path
from .protocol import EvidenceError, structured_payload
from .profiles import STANDARD_STAGES, NATURAL_EGG_STAGE, NATURAL_EGG_CASE, NATURAL_EGG_TICKS


def load_probe(project, name):
    # Import lazily to keep validation usable independently of the CLI.
    from .runner import relative, plain, digest
    project = Path(project)
    path = project / str(relative(name))
    spec = structured_payload(plain(path).read_text())
    fields = {'schema', 'stage', 'api', 'min_engine', 'entry', 'files', 'cases', 'restart_cases', 'max_ticks'}
    version=spec.get('schema')
    if version==2:fields |= {'pack_files','native_inspection'}
    if set(spec) != fields or type(version) is not int or version not in (1,2):
        raise EvidenceError('unknown/missing probe schema fields')
    if spec['stage'] not in (*STANDARD_STAGES, NATURAL_EGG_STAGE) or not re.fullmatch(r'\d+\.\d+\.\d+', spec['api']):
        raise EvidenceError('invalid stage/API declaration')
    if (not isinstance(spec['min_engine'], list) or len(spec['min_engine']) != 3
        or any(type(n) is not int or not 0 <= n <= 999 for n in spec['min_engine'])):
        raise EvidenceError('invalid minimum engine declaration')
    natural = spec['stage'] == NATURAL_EGG_STAGE
    if natural and (version != 1 or spec['api'] != '2.9.0' or spec['min_engine'] != [1,26,40]
                    or spec['entry'] != 'natural-egg.js' or spec['cases'] != [NATURAL_EGG_CASE]
                    or spec['restart_cases'] != []):
        raise EvidenceError('invalid closed natural-egg profile')
    if type(spec['max_ticks']) is not int or (spec['max_ticks'] != NATURAL_EGG_TICKS if natural else not 1 <= spec['max_ticks'] <= 1200):
        raise EvidenceError('invalid finite tick limit')
    for field in ('cases', 'restart_cases'):
        cases = spec[field]
        if (not isinstance(cases, list) or len(cases) > 64
            or any(not isinstance(c, str) or not re.fullmatch(r'[a-z][a-z0-9_]{0,'+str(95 if version==2 else 63)+'}', c) for c in cases)
            or len(set(cases)) != len(cases)):
            raise EvidenceError('invalid/duplicate expected cases')
    if not spec['cases'] or bool(spec['restart_cases']) != (spec['stage'] == 'restart'):
        raise EvidenceError('missing cases or wrong restart stage')
    if spec['stage'] == 'smoke' and spec['cases'] != ['stable_import', 'stackable_property_rejection', 'nonstackable_property_clone']:
        raise EvidenceError('smoke requires stable import, paper rejection and nonstackable clone cases')
    files = spec['files']
    # The complete v2 production fixture imports 130 scripts. Keep the legacy
    # fixture limit and the independent 16 MiB production byte limit.
    max_files = 130 if version == 2 else 128
    if not isinstance(files, list) or not 1 <= len(files) <= max_files:
        raise EvidenceError('finite explicit script/data closure required')
    rows = []; targets = set(); sources = set();script_bytes=0
    for row in files:
        if not isinstance(row, dict) or set(row) != {'path', 'target', 'sha256'}:
            raise EvidenceError('invalid closure row')
        source = str(relative(row['path'])); target = str(relative(row['target']))
        if (target in targets or source in sources or target.split('/')[0] in {'index.js', 'driver.js', 'run-config.js'}
            or not re.fullmatch(r'[a-f0-9]{64}', row['sha256'])):
            raise EvidenceError('duplicate/reserved/unpinned closure entry')
        p = plain(project / source)
        if p.stat().st_size > (8 if version==2 else 1)*1024*1024 or digest(p) != row['sha256']:
            raise EvidenceError('closure bytes differ or oversized')
        script_bytes+=p.stat().st_size
        if version==2 and script_bytes>16*1024*1024:raise EvidenceError('production script closure exceeds byte bound')
        targets.add(target); sources.add(source); rows.append(dict(row))
    entry = str(relative(spec['entry']))
    if entry not in targets or not entry.endswith('.js') or not re.fullmatch(r'[a-zA-Z0-9_./-]+', entry):
        raise EvidenceError('entry must be a declared safe JavaScript file')
    if natural and {(r['path'],r['target']) for r in rows} != {
        ('tools/rancher/harness/natural-egg.js','natural-egg.js'),
        ('tools/bedrock/templates/fixture-blocks.js','fixture-blocks.js')
    }:
        raise EvidenceError('natural-egg profile requires its exact two-file closure')
    extra=[]
    if version==2:
        pack_files=spec['pack_files']
        if not isinstance(pack_files,list) or not 1<=len(pack_files)<=512:raise EvidenceError('finite pinned production pack closure required')
        pack_targets=set();pack_bytes=0
        for row in pack_files:
            if not isinstance(row,dict) or set(row)!={'path','target','sha256'}:raise EvidenceError('invalid production pack row')
            source=str(relative(row['path']));target=str(relative(row['target']))
            role,separator,rest=target.partition('/')
            prefix={'behavior':'packs/living_villages_bp/','resource':'packs/living_villages_rp/'}.get(role)
            if not prefix or not separator or source!=prefix+rest or rest=='manifest.json' or rest.startswith('scripts/') or target in pack_targets or source in sources:raise EvidenceError('production pack path/target mismatch or duplicate')
            p=plain(project/source)
            if p.stat().st_size>4*1024*1024 or not re.fullmatch(r'[a-f0-9]{64}',row['sha256']) or digest(p)!=row['sha256']:raise EvidenceError('production pack bytes differ or oversized')
            pack_bytes+=p.stat().st_size
            if pack_bytes>32*1024*1024:raise EvidenceError('production pack closure exceeds byte bound')
            pack_targets.add(target);sources.add(source);extra.append(source)
        inspection=spec['native_inspection']
        if inspection is not None:
            if not isinstance(inspection,dict) or set(inspection)!={'kind','tool','sha256','structures'} or inspection['kind'] not in ('tailor_components_v1','tailor_lifecycle_v1') or inspection['tool']!='tools/bedrock/tailor_nbt.py' or inspection['structures']!=(['living_villages:tailor_native_components'] if inspection['kind']=='tailor_components_v1' else ['living_villages:tailor_'+name for name in ['transit_before','transit_after','death_before','death_after']]):raise EvidenceError('unsupported independent native inspection')
            p=plain(project/inspection['tool'])
            if digest(p)!=inspection['sha256']:raise EvidenceError('native inspection tool changed')
            sources.add(inspection['tool'])
    tracked = subprocess.check_output(['git', 'ls-files', '-z', '--', name, *sorted(sources)], cwd=project).decode().split('\0')
    if set(filter(None, tracked)) != {name, *sources}:
        raise EvidenceError('probe manifest/closure must be tracked')
    return spec, sorted(rows, key=lambda r: r['target'])

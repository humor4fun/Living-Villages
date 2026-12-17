"""Versioned, finite probe interface; all source inputs must be tracked and pinned."""
import re
import subprocess
from pathlib import Path
from .protocol import EvidenceError, structured_payload


def load_probe(project, name):
    # Import lazily to keep validation usable independently of the CLI.
    from .runner import relative, plain, digest
    project = Path(project)
    path = project / str(relative(name))
    spec = structured_payload(plain(path).read_text())
    fields = {'schema', 'stage', 'api', 'min_engine', 'entry', 'files', 'cases', 'restart_cases', 'max_ticks'}
    if set(spec) != fields or type(spec['schema']) is not int or spec['schema'] != 1:
        raise EvidenceError('unknown/missing probe schema fields')
    if spec['stage'] not in ('smoke', 'feature', 'restart') or not re.fullmatch(r'\d+\.\d+\.\d+', spec['api']):
        raise EvidenceError('invalid stage/API declaration')
    if (not isinstance(spec['min_engine'], list) or len(spec['min_engine']) != 3
        or any(type(n) is not int or not 0 <= n <= 999 for n in spec['min_engine'])):
        raise EvidenceError('invalid minimum engine declaration')
    if type(spec['max_ticks']) is not int or not 1 <= spec['max_ticks'] <= 1200:
        raise EvidenceError('invalid finite tick limit')
    for field in ('cases', 'restart_cases'):
        cases = spec[field]
        if (not isinstance(cases, list) or len(cases) > 64
            or any(not isinstance(c, str) or not re.fullmatch(r'[a-z][a-z0-9_]{0,63}', c) for c in cases)
            or len(set(cases)) != len(cases)):
            raise EvidenceError('invalid/duplicate expected cases')
    if not spec['cases'] or bool(spec['restart_cases']) != (spec['stage'] == 'restart'):
        raise EvidenceError('missing cases or wrong restart stage')
    if spec['stage'] == 'smoke' and spec['cases'] != ['stable_import', 'stackable_property_rejection', 'nonstackable_property_clone']:
        raise EvidenceError('smoke requires stable import, paper rejection and nonstackable clone cases')
    files = spec['files']
    if not isinstance(files, list) or not 1 <= len(files) <= 128:
        raise EvidenceError('finite explicit script/data closure required')
    rows = []; targets = set(); sources = set()
    for row in files:
        if not isinstance(row, dict) or set(row) != {'path', 'target', 'sha256'}:
            raise EvidenceError('invalid closure row')
        source = str(relative(row['path'])); target = str(relative(row['target']))
        if (target in targets or source in sources or target.split('/')[0] in {'index.js', 'driver.js', 'run-config.js'}
            or not re.fullmatch(r'[a-f0-9]{64}', row['sha256'])):
            raise EvidenceError('duplicate/reserved/unpinned closure entry')
        p = plain(project / source)
        if p.stat().st_size > 1024*1024 or digest(p) != row['sha256']:
            raise EvidenceError('closure bytes differ or oversized')
        targets.add(target); sources.add(source); rows.append(dict(row))
    entry = str(relative(spec['entry']))
    if entry not in targets or not entry.endswith('.js') or not re.fullmatch(r'[a-zA-Z0-9_./-]+', entry):
        raise EvidenceError('entry must be a declared safe JavaScript file')
    tracked = subprocess.check_output(['git', 'ls-files', '-z', '--', name, *sorted(sources)], cwd=project).decode().split('\0')
    if set(filter(None, tracked)) != {name, *sources}:
        raise EvidenceError('probe manifest/closure must be tracked')
    return spec, sorted(rows, key=lambda r: r['target'])

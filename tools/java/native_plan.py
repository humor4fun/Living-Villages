#!/usr/bin/env python3
"""New native plan preparation/static validation; never admission or native execution."""
import argparse
import importlib.util
import json
import math
import os
import re
from pathlib import Path
import subprocess
import sys
import time

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'test-runner'))
import canonical_plan as cp
import jvm_contract
import native_guards

c = cp.c
require = c.r.require
HELPERS = ('tools/java/native_plan.py', 'tools/java/verify-required-cases.py',
           'tools/test-runner/canonical_plan.py', 'tools/java/jvm_contract.py', 'tools/java/native_guards.py',
           'tools/workflow/host_metadata.py', *cp.HELPERS)
FIELDS = {'cwd', 'base', 'dependencies', 'bindings', 'guards', 'cache_baseline',
          'executables', 'environment', 'path_directories', 'path_commands',
          'units', 'jobs', 'run_id', 'not_before'}
OPTIONAL_FIELDS = {'project_cache_dir', 'jvm_caps'}
# Reviewed Linux Bash route for the regular Gradle 8.12.1 launcher. xargs uses
# external echo when no command is supplied. This is a supported-template
# contract, not a shell parser or automatic discovery of executable closure.
LINUX_LAUNCHERS = {
    '294480fb29076e476edd9b940ad60ec79930863572cf3a9a99b5721e349a4f7f':
        frozenset(('uname', 'xargs', 'sed', 'tr', 'echo')),
}


def required():
    path = Path(__file__).with_name('verify-required-cases.py')
    spec = importlib.util.spec_from_file_location('native_required_cases', path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def fresh(value, root):
    p = c.inputs.path_name(value)
    c.inputs.no_link_parents(p)
    require(p.is_absolute() and p == p.resolve() and not p.exists(), 'Reused/unsafe output: ' + value)
    cp.workflow_module().stable_state(root, p)
    return p


def add_immutable_claim(claims, item):
    """Keep both byte and ZIP views; no other distinct claims are compatible."""
    kinds = claims.setdefault(item['path'], {})
    kind = item['kind']
    require(kind not in kinds or kinds[kind] == item,
            'Inconsistent immutable inventory overlap')
    combined = set(kinds) | {kind}
    require(len(combined) == 1 or combined <= {'file', 'zip'},
            'Inconsistent immutable inventory overlap')
    kinds[kind] = item


def path_contract(plan, rows):
    """Probe only declared command names; never inventory or approve PATH contents."""
    declared = plan['path_directories']
    names = plan['environment']['PATH'].split(':')
    commands = plan['path_commands']
    require(isinstance(commands, dict) and commands, 'Explicit PATH commands required')
    launcher_sha = plan['bindings'][plan['executables']['gradle']]
    require(sys.platform == 'linux' and launcher_sha in LINUX_LAUNCHERS,
            'Unsupported Linux Gradle launcher template')
    missing = LINUX_LAUNCHERS[launcher_sha] - set(commands)
    require(not missing, 'Incomplete launcher PATH commands: ' + ', '.join(sorted(missing)))
    require(isinstance(declared, list) and len(names) == len(set(names)) and
            len(declared) == len(names), 'Invalid PATH directory contract')
    directories = []
    for name, row in zip(names, declared):
        c.inputs.keys(row, ['path', 'real_path', 'target'])
        require(name == row['path'], 'PATH directory order/identity mismatch')
        literal = c.inputs.path_name(name)
        real = c.inputs.path_name(row['real_path'])
        c.inputs.no_link_parents(literal)
        c.inputs.no_link_parents(real)
        require(literal.is_absolute() and real.is_absolute() and real.is_dir() and
                not real.is_symlink() and real == real.resolve(), 'Unsafe PATH directory')
        if row['target'] is None:
            require(literal == real and not literal.is_symlink(), 'Undeclared PATH directory alias')
        else:
            require(isinstance(row['target'], str) and row['target'] and literal.is_symlink() and
                    os.readlink(literal) == row['target'], 'Changed PATH directory alias')
            target = Path(row['target'])
            target = target if target.is_absolute() else literal.parent / target
            c.inputs.no_link_parents(target)
            require(not target.is_symlink() and target.resolve(strict=True) == real,
                    'Wrong PATH directory referent')
        require(literal.resolve(strict=True) == real, 'Wrong PATH directory referent')
        # A tree descendant has its directory row in the approved tree inventory.
        # Curated system directories instead have explicit approved file/link rows.
        require(rows.get(str(real), {}).get('kind') == 'directory' or any(
            rows.get(str(real / name), {}).get('kind') in ('file', 'symlink') for name in commands),
            'Unbound PATH directory: ' + name)
        directories.append(real)

    direct = {Path(p).name: p for role, p in plan['executables'].items() if role != 'gradle'}
    require(len(direct) == len(plan['executables']) - 1 and all(commands.get(k) == v for k, v in direct.items()),
            'Missing/conflicting pinned PATH command')
    for name, expected in commands.items():
        require(isinstance(name, str) and re.fullmatch(r'[A-Za-z0-9_.+-]+', name) and name not in ('.', '..'),
                'Invalid PATH command name')
        require(expected in plan['bindings'], 'Unbound PATH command referent')
        cp.regular(expected)
        require(os.access(expected, os.X_OK), 'Nonexecutable PATH command referent')
        candidate = next((directory / name for directory in directories
                          if os.path.lexists(directory / name)), None)
        require(candidate is not None, 'Missing PATH command: ' + name)
        seen = set()
        while True:
            current = str(candidate)
            require(current not in seen and len(seen) < 40, 'Cyclic/excessive PATH command links')
            seen.add(current)
            row = rows.get(current)
            require(row is not None and row['kind'] in ('file', 'symlink'), 'Unbound/shadowed PATH command: ' + name)
            require(c.inputs.observe(candidate, row) == row, 'Changed PATH command: ' + name)
            if row['kind'] == 'file':
                require(current == expected and row['sha256'] == plan['bindings'][expected] and
                        os.access(candidate, os.X_OK), 'Incorrect/shadowed PATH command referent: ' + name)
                break
            target = Path(row['target'])
            target = target if target.is_absolute() else candidate.parent / target
            c.inputs.no_link_parents(target)
            candidate = c.inputs.path_name(os.path.normpath(str(target)))


def check(plan, prelaunch=True):
    c.inputs.keys(plan, FIELDS | {'source', 'inventory'} | (set(plan) & OPTIONAL_FIELDS))
    if 'jvm_caps' in plan:
        jvm_contract.validate(plan['jvm_caps'])
    root = c.inputs.path_name(plan['cwd'])
    require(root.is_absolute() and root == root.resolve(), 'Noncanonical checkout')
    require(c.r.source_identity(root) == plan['source'], 'Source changed')
    cp.commit(plan['base'])
    require(isinstance(plan['dependencies'], dict) and 'base' not in plan['dependencies'], 'Invalid dependencies')
    for label, row in {'base': plan['base'], **plan['dependencies']}.items():
        require(isinstance(label, str) and label, 'Invalid dependency label')
        cp.commit(row)
        actual = subprocess.check_output(['git', '-C', str(root), 'rev-parse', row['ref'] + '^{commit}'], text=True).strip()
        require(actual == row['commit'], 'Base/dependency changed')
    require(isinstance(plan['units'], list) and len(plan['units']) == len(set(plan['units'])) and
            all(not Path(x).is_absolute() for x in plan['units']), 'Invalid units')
    unit_sources = set()
    for path in (root / 'java/src/test/java').rglob('*.java'):
        text = path.read_text()
        require(not re.search(r'@(?:[\w$]+\.)*(?:ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b', text),
                'Unsupported unit test template')
        if re.search(r'@(?:[\w$]+\.)*Test\b', text):
            unit_sources.add(path.relative_to(root).as_posix())
    require(set(plan['units']) == unit_sources, 'Incomplete/unsupported unit source selection')
    require(plan['inventory'] == required().inventory(root, plan['units']), 'Required inventory drift')
    require(isinstance(plan['bindings'], dict), 'Invalid bindings')
    for p, h in plan['bindings'].items():
        c.inputs.sha(h)
        require(c.r.digest(cp.regular(p)) == h, 'Changed binding: ' + p)
    for rel in HELPERS:
        p = str(root / rel)
        require(plan['bindings'].get(p) == plan['source']['files'].get(rel), 'Unbound checkout helper')
    for p in plan['bindings']:
        require(Path(p).name not in {Path(x).name for x in HELPERS} or
                p in {str(root / x) for x in HELPERS}, 'Copied checkout helper')
    c.inputs.keys(plan['executables'], ['python', 'env', 'bash', 'java', 'gradle', 'node'])
    for role, p in plan['executables'].items():
        # Gradle is an input to the pinned Bash interpreter, not an exec target.
        mode = os.R_OK if role == 'gradle' else os.X_OK
        require(p in plan['bindings'] and os.access(cp.regular(p), mode),
                'Unbound/unreadable Gradle script' if role == 'gradle' else 'Unbound/nonexecutable runtime: ' + role)
    require(plan['executables']['python'] == str(Path(sys.executable).resolve()), 'Python mismatch')
    guards = plan['guards']
    require(isinstance(guards, list) and guards, 'Explicit immutable guards required')
    seen, covered, immutable_roots, immutable_claims = set(), set(), set(), {}
    for row in [*guards, plan['cache_baseline']]:
        selected = native_guards.kind(row)
        require(row['manifest'] not in seen, 'Duplicate guard')
        seen.add(row['manifest'])
        require(plan['bindings'].get(row['manifest']) == row['sha256'], 'Unbound guard')
        manifest = native_guards.validate(row)
        if selected == 'host_metadata':
            require(row in guards, 'Host metadata cannot replace a cache baseline')
            require(plan['bindings'].get(row['policy']) == row['policy_sha256'], 'Unbound host policy')
            seen.add(row['policy'])
            for name, target in zip(native_guards.host.TARGETS, manifest['rows']):
                expected = plan['executables'].get(name, plan['path_commands'].get(name))
                require(expected is not None and target['realpath'] == expected and
                        target['sha256'] == plan['bindings'].get(expected),
                        'Host/report runtime mismatch: ' + name)
            # Host comparison remains its own actual runtime helper, never a
            # fabricated raw inventory or a replacement for original byte guards.
            continue
        if row in guards or prelaunch:
            c.inputs.verify(manifest)
        if row in guards:
            immutable_roots.update(manifest['roots'])
            covered.update(x['path'] for x in manifest['inventory'] if x['kind'] in ('file', 'zip', 'symlink'))
            for item in manifest['inventory']:
                add_immutable_claim(immutable_claims, item)
    # PATH needs a raw file claim, never a ZIP entry map in its place. Every
    # original manifest/claim remains independently verified above and in argv.
    immutable_rows = {path: kinds.get('file', next(iter(kinds.values())))
                      for path, kinds in immutable_claims.items()}
    require(set(plan['executables'].values()) <= covered, 'Executable closure not declared in immutable guards')
    allowed = covered | seen | {str(root / x) for x in HELPERS}
    require(set(plan['bindings']) <= allowed, 'Undeclared immutable support input')
    env = plan['environment']
    c.inputs.keys(env, ['PATH', 'JAVA_HOME', 'GRADLE_USER_HOME', 'HOME', 'TMPDIR'])
    require(all(isinstance(v, str) and v and '\x00' not in v for v in env.values()), 'Invalid environment')
    require(str(Path(env['JAVA_HOME']) / 'bin/java') == plan['executables']['java'], 'JAVA_HOME mismatch')
    require(all(Path(x).is_absolute() and str(Path(x)) == x for x in env['PATH'].split(':')), 'Invalid PATH')
    path_contract(plan, immutable_rows)
    jdk = c.inputs.path_name(env['JAVA_HOME'])
    c.inputs.no_link_parents(jdk)
    require(jdk.is_absolute() and jdk == jdk.resolve() and not jdk.is_symlink() and
            immutable_rows.get(str(jdk), {}).get('kind') == 'directory', 'Unbound/unsafe JDK directory')
    require(not os.path.lexists(jdk / 'jre/sh/java'), 'Unsupported alternate launcher Java route')
    for key in ('GRADLE_USER_HOME', 'HOME', 'TMPDIR'):
        p = c.inputs.path_name(env[key])
        c.inputs.no_link_parents(p)
        require(p.is_absolute() and p == p.resolve() and p.is_dir(), 'Invalid private/cache path')
        cp.workflow_module().stable_state(root, p)
        if key != 'GRADLE_USER_HOME' and prelaunch:
            require(not list(p.iterdir()), 'Private temporary directory reused')
    baseline = c.inputs.load_bound(plan['cache_baseline']['manifest'], plan['cache_baseline']['sha256'])
    require(env['GRADLE_USER_HOME'] in baseline['roots'], 'Cache baseline must declare Gradle home')
    project_cache = []
    if 'project_cache_dir' in plan:
        p = c.inputs.path_name(plan['project_cache_dir'])
        c.inputs.no_link_parents(p)
        require(p.is_absolute() and p.is_dir() and not p.is_symlink() and p == p.resolve(),
                'Invalid project cache directory')
        require(str(p) in baseline['roots'], 'Cache baseline must declare project cache root')
        require(disjoint(p, root), 'Project cache overlaps source')
        require(all(disjoint(p, Path(x)) for x in immutable_rows.keys() | immutable_roots |
                    set(plan['bindings'])), 'Project cache overlaps immutable inputs')
        project_cache.append(p)
    require(isinstance(plan['run_id'], str) and plan['run_id'], 'Missing run identity')
    value = plan['not_before']
    require(type(value) in (int, float) and math.isfinite(value) and 0 < value <= time.time(), 'Invalid fresh-start bound')
    require(isinstance(plan['jobs'], list) and plan['jobs'], 'Missing jobs')
    names, outputs, reports, tasks = set(), [], set(), []
    for job in plan['jobs']:
        c.inputs.keys(job, ['name', 'tasks', 'output', 'reports', 'timeout', 'cleanup_timeout',
                           'per_stream_limit_bytes', 'total_limit_bytes'])
        require(isinstance(job['name'], str) and job['name'] and job['name'] != 'reports' and
                job['name'] not in names, 'Duplicate/invalid job')
        names.add(job['name'])
        require(job['tasks'] in (['compileJava', 'compileTestJava'], ['test'], ['runGameTest']),
                'Unsupported native task template')
        tasks.append(job['tasks'])
        for key in ('timeout', 'cleanup_timeout'):
            v = job[key]
            require(type(v) in (int, float) and math.isfinite(v) and v > 0, 'Invalid bound')
        for key in ('per_stream_limit_bytes', 'total_limit_bytes'):
            require(type(job[key]) is int and job[key] > 0, 'Invalid log ceiling')
        p = fresh(job['output'], root) if prelaunch else c.inputs.path_name(job['output'])
        outputs.append(p)
        require(isinstance(job['reports'], list), 'Invalid reports')
        for row in job['reports']:
            c.inputs.keys(row, ['kind', 'path'])
            require(row['kind'] == ('unit' if job['tasks'] == ['test'] else 'server') and
                    job['tasks'] != ['compileJava', 'compileTestJava'], 'Report/task mismatch')
            require(row['path'] not in reports, 'Reused report')
            reports.add(row['path'])
            report = fresh(row['path'], root) if prelaunch else c.inputs.path_name(row['path'])
            require(report.is_relative_to(root / 'java/build'), 'Report outside native build')
        require(bool(job['reports']) == (job['tasks'] != ['compileJava', 'compileTestJava']), 'Missing reports')
    require(tasks == [['compileJava', 'compileTestJava'], ['test'], ['runGameTest']],
            'Expected compile, unit, server sequence')
    require([j['name'] for j in plan['jobs']] == ['compile', 'unit', 'server'], 'Unsupported job names/order')
    if prelaunch:
        fresh(str(root / 'java/build/resources/gametest/fabric.mod.json'), root)
    paths = outputs + project_cache + [Path(env[x]) for x in ('HOME', 'TMPDIR', 'GRADLE_USER_HOME')] + [Path(x) for x in reports]
    require(all(not Path(v).is_relative_to(Path(r)) and not Path(r).is_relative_to(Path(v))
                for v in (env['HOME'], env['TMPDIR'], env['GRADLE_USER_HOME']) for r in immutable_roots),
            'Mutable/private path overlaps immutable closure')
    require(all(a != b and not a.is_relative_to(b) and not b.is_relative_to(a)
                for i, a in enumerate(paths) for b in paths[i+1:]), 'Overlapping outputs/cache/temp')
    # Validate every generated actual observer, not just Python signature shape.
    for job in plan['jobs']:
        c.observe.preflight(**observer(plan, job), prelaunch=prelaunch)
    return plan


def disjoint(a, b):
    return not a.is_relative_to(b) and not b.is_relative_to(a)


def preparation_isolation(plan, output):
    if 'project_cache_dir' in plan:
        require(disjoint(Path(plan['project_cache_dir']), output),
                'Project cache overlaps preparation output')


def observer(plan, job):
    e = plan['executables']
    env = dict(plan['environment'])
    extra = []
    if 'jvm_caps' in plan:
        env['JAVA_OPTS'], extra = jvm_contract.options(plan['jvm_caps'], env['HOME'], env['TMPDIR'])
        env.update(jvm_contract.startup_environment(env['HOME'], env['TMPDIR']))
    argv = [e['env'], '-i', *[k + '=' + v for k, v in sorted(env.items())],
            e['bash'], e['gradle'], '--offline', '--no-daemon', '--max-workers=1',
            '-Djava.io.tmpdir=' + env['TMPDIR'], '-Dorg.gradle.java.home=' + env['JAVA_HOME'],
            '--project-dir', plan['cwd'] + '/java',
            *(['--project-cache-dir', plan['project_cache_dir']] if 'project_cache_dir' in plan else []),
            *extra, *job['tasks']]
    result = dict(argv=argv, cwd=plan['cwd'], output=job['output'], bindings=plan['bindings'], node=e['node'],
                  measure_rss=False, rss_limit_mib=None,
                  **{k: job[k] for k in ('timeout', 'cleanup_timeout', 'per_stream_limit_bytes', 'total_limit_bytes')})
    if 'jvm_caps' in plan:
        directories = {'cwd': plan['cwd'], 'project': plan['cwd'] + '/java',
                       **{k: env[k] for k in ('HOME', 'TMPDIR', 'JAVA_HOME', 'GRADLE_USER_HOME')}}
        if 'project_cache_dir' in plan:
            directories['project_cache'] = plan['project_cache_dir']
        result['contract'] = dict(argv=argv, environment=env, directories=directories,
            files=[e['gradle']], executables=sorted(p for role, p in e.items() if role != 'gradle'),
            empty_directories=['HOME', 'TMPDIR'] if job['name'] == 'compile' else [])
    return result


def commands(plan, config, config_sha, observers, remap=lambda x: x):
    root = Path(plan['cwd'])
    python = plan['executables']['python']
    def guards(rows, phase):
        result = []
        for i, row in enumerate(rows):
            argv = native_guards.argv(row, python, root)
            argv = [remap(arg) for arg in argv]
            result.append(dict(name=phase + '-' + str(i), platform='linux-native', argv=argv))
        return result
    result = guards([*plan['guards'], plan['cache_baseline']], 'before')
    for job, path in zip(plan['jobs'], observers):
        result.append(dict(name=job['name'], platform='linux-native', argv=[python,
            str(root / 'tools/test-runner/observe.py'), '--plan', remap(str(path))]))
    result.append(dict(name='reports', platform='linux-native', argv=[python, str(root / HELPERS[0]),
        'reports', '--plan', remap(str(config)), '--plan-sha256', config_sha]))
    return result + guards(plan['guards'], 'after')


def prepare(spec, output):
    c.inputs.keys(spec, FIELDS | (set(spec) & OPTIONAL_FIELDS))
    plan = dict(spec)
    root = Path(plan['cwd'])
    plan['source'] = c.r.source_identity(root)
    plan['inventory'] = required().inventory(root, plan['units'])
    plan['bindings'] = dict(plan['bindings'])
    for rel in HELPERS:
        p = str(root / rel)
        h = c.r.digest(cp.regular(p))
        require(p not in plan['bindings'] or plan['bindings'][p] == h, 'Conflicting helper hash')
        plan['bindings'][p] = h
    check(plan)
    output = fresh(str(output), root)
    preparation_isolation(plan, output)
    output.mkdir()
    config = output / 'native.json'
    c.r.write_json(config, plan)
    observers = []
    for i, job in enumerate(plan['jobs']):
        path = output / ('observer-' + str(i) + '.json')
        c.r.write_json(path, observer(plan, job))
        observers.append(path)
    workflow = output / 'workflow-plan.json'
    c.r.write_json(workflow, commands(plan, config, c.r.digest(config), observers))
    return {'source': plan['source'], 'base': plan['base'], 'dependencies': plan['dependencies'],
            'files': {str(p): c.r.digest(p) for p in [config, *observers, workflow]}}


def validate(path, sha):
    frozen = c.load(cp.regular(str(path)), sha)
    w = cp.workflow_module()
    require(w.unchanged(frozen), 'Workflow freeze changed')
    root = Path(frozen['root'])
    copied = {}
    for row in (frozen.get('tool_bundle') or {}).get('closure', []):
        require(Path(row['original']).name not in {Path(x).name for x in HELPERS}, 'Copied checkout helper')
        require(row['original'] not in copied, 'Duplicate copied input')
        copied[row['original']] = str(Path(frozen['bundle_directory']) / row['path'])
    # Locate only the exact report command, never search bundle contents.
    report_commands = [x for x in frozen['plan'] if x['name'] == 'reports']
    require(len(report_commands) == 1, 'Missing/duplicate report command')
    argv = report_commands[0]['argv']
    require(len(argv) == 7 and argv[1:4] == [str(root / HELPERS[0]), 'reports', '--plan'] and
            argv[5] == '--plan-sha256', 'Bad actual report argv')
    config, config_sha = argv[4], argv[6]
    require(frozen['tools_sha256'].get(config) == config_sha, 'Unbound actual config')
    plan = check(c.load(cp.regular(config), config_sha))
    require(plan['cwd'] == str(root) and plan['source']['head'] == frozen['head_at_freeze'] and
            plan['source']['tree'] == frozen['head_tree_at_freeze'] and
            plan['base']['ref'] == frozen['base_ref'] and
            {k:v['ref'] for k,v in plan['dependencies'].items()} == frozen['dependency_refs'],
            'Source/base/dependency mismatch')
    require(plan['executables']['python'] == frozen['environment']['python_path'], 'Frozen Python mismatch')
    for p, h in plan['bindings'].items():
        if p in {str(root / x) for x in HELPERS}:
            continue
        actual = copied.get(p, p)
        require(frozen['tools_sha256'].get(actual) == h and c.r.digest(cp.regular(actual)) == h,
                'Incomplete frozen closure')
    original = [p for p, actual in copied.items() if actual == config]
    require(len(original) <= 1, 'Ambiguous config copy')
    parent = Path(original[0] if original else config).parent
    preparation_isolation(plan, parent)
    observers = [parent / ('observer-' + str(i) + '.json') for i in range(len(plan['jobs']))]
    remap = lambda p: copied.get(p, p)
    expected = commands(plan, str(parent / 'native.json'), config_sha, observers, remap)
    require(frozen['plan'] == expected, 'Actual frozen argv differs from approved native plan')
    for job, path in zip(plan['jobs'], observers):
        actual = remap(str(path))
        h = frozen['tools_sha256'].get(actual)
        actual_observer = c.load(cp.regular(actual), h) if h is not None else None
        require(actual_observer == observer(plan, job), 'Actual observer config mismatch')
        c.observe.preflight(**actual_observer)
    allowed = set(plan['bindings']) | {str(parent / 'native.json'), *map(str, observers)}
    require(set(copied) <= allowed, 'Undeclared frozen input closure')
    result = {'status': 'static_validated', 'freeze_sha256': sha, 'head': plan['source']['head'],
            'tree': plan['source']['tree'], 'admission': 'external; no native commands executed'}
    if 'jvm_caps' in plan:
        result['jvm_contract'] = jvm_contract.report(plan['jvm_caps'], plan['executables']['java'],
            plan['environment']['JAVA_HOME'], plan['environment']['HOME'], plan['environment']['TMPDIR'])
    return result


def reports(plan):
    """Read only explicit fresh reports and sealed observer logs; never run tests."""
    check(plan, prelaunch=False)
    rows, ends, receipts = [], [], []
    for job in plan['jobs']:
        out = Path(job['output'])
        receipt = cp.regular(str(out / 'receipt.json'))
        raw = json.loads(receipt.read_text(), object_pairs_hook=c.inputs.unique_object)
        wanted = observer(plan, job)
        for key in ('argv', 'cwd', 'bindings', 'timeout', 'cleanup_timeout',
                    'per_stream_limit_bytes', 'total_limit_bytes'):
            require(raw[key] == wanted[key], 'Observer receipt binding mismatch')
        if 'contract' in wanted:
            require(raw.get('requested_contract') == wanted['contract'], 'Observer requested contract mismatch')
        require(raw['status'] == 'passed' and raw['exit_code'] == 0 and not raw['errors'] and
                raw['binding_unchanged'] and raw['cleanup_complete'] and raw['captured_eof'] and
                raw['captured_output_complete'] and not raw['output_overflow'] and
                not raw['residual_witnessed_descendants'], 'Failed observer receipt')
        require(plan['not_before'] <= raw['started_unix'] <= raw['ended_unix'] <= time.time(), 'Invalid start bound')
        require(not ends or ends[-1] <= raw['started_unix'], 'Out of order native jobs')
        ends.append(raw['ended_unix'])
        for name in ('stdout', 'stderr'):
            require(raw['logs'][name]['path'] == name + '.log' and
                    c.r.digest(cp.regular(str(out / (name + '.log')))) == raw['logs'][name]['sha256'],
                    'Changed raw log')
        receipts.append({'path': str(receipt), 'sha256': c.r.digest(receipt), 'started_unix': raw['started_unix']})
        for row in job['reports']:
            p = cp.regular(row['path'])
            require(raw['started_unix'] <= p.stat().st_mtime <= raw['ended_unix'], 'Report outside job start/end')
            rows.append(dict(row, sha256=c.r.digest(p)))
    result = required().verify(Path(plan['cwd']), plan['inventory'], rows, receipts[0]['started_unix'])
    result['generated_registration'] = generated_registration(plan, receipts[0]['started_unix'], ends[-1])
    result['receipts'] = receipts
    return result


def generated_registration(plan, started, ended):
    """Retain the generic generated-descriptor assertion alongside exact XML cases."""
    root = Path(plan['cwd'])
    source = cp.regular(str(root / 'java/src/gametest/resources/fabric.mod.json'))
    path = cp.regular(str(root / 'java/build/resources/gametest/fabric.mod.json'))
    require(c.r.digest(source) == plan['inventory']['registration_sha256'], 'Source registration changed')
    require(started <= path.stat().st_mtime <= ended, 'Generated registration outside native start/end')
    def entries(file):
        data = json.loads(file.read_text(), object_pairs_hook=c.inputs.unique_object)
        values = data['entrypoints']['fabric-gametest']
        require(isinstance(values, list) and values and all(isinstance(x, str) and x for x in values),
                'Invalid generated/source entrypoints')
        require(len(values) == len(set(values)), 'Duplicate generated/source entrypoints')
        return set(values)
    require(entries(path) == entries(source), 'Generated/source registration mismatch')
    return {'path': str(path), 'sha256': c.r.digest(path), 'source_sha256': c.r.digest(source)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='action', required=True)
    p = sub.add_parser('prepare')
    p.add_argument('--spec', required=True)
    p.add_argument('--spec-sha256', required=True)
    p.add_argument('--output', required=True)
    p = sub.add_parser('validate')
    p.add_argument('--freeze', required=True)
    p.add_argument('--freeze-sha256', required=True)
    p = sub.add_parser('reports')
    p.add_argument('--plan', required=True)
    p.add_argument('--plan-sha256', required=True)
    args = parser.parse_args()
    try:
        if args.action == 'prepare':
            result = prepare(c.load(cp.regular(args.spec), args.spec_sha256), args.output)
            result['spec_sha256'] = args.spec_sha256
        elif args.action == 'validate':
            result = validate(args.freeze, args.freeze_sha256)
        else:
            result = reports(c.load(cp.regular(args.plan), args.plan_sha256))
        print(json.dumps(result, sort_keys=True))
        return 0
    except Exception as exc:
        print('FAIL CLOSED: ' + str(exc), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())

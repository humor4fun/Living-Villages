#!/usr/bin/env python3
"""Prepare/validate new ordinary preflight data; no execution or admission authority."""
import argparse
import json
import math
from pathlib import Path
import sys

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/test-runner'))
import canonical_plan as canonical
import host_metadata as host
import live_admission as admission

c = canonical.c
require = c.r.require
MAX_JSON_BYTES = 8 * 1024 * 1024
WORKFLOW = 'skills/living-villages-workflow/scripts/workflow.py'
HELPERS = (*canonical.HELPERS, 'tools/test-runner/canonical_plan.py',
           'tools/workflow/ordinary_plan.py', 'tools/workflow/host_metadata.py',
           'tools/workflow/live_admission.py', 'tools/workflow/worker_control.py',
           'tools/workflow/worktree_owners.py', WORKFLOW)
FIELDS = {'version', 'cwd', 'source', 'base', 'dependencies', 'python', 'node', 'npm_cli',
          'bindings', 'runtime', 'host', 'selection', 'groups', 'run_id', 'not_before', 'limits'}
LIMITS = {'timeout', 'cleanup_timeout', 'per_stream_limit_bytes', 'total_limit_bytes'}
LIMITATION = ('Static preparation and immutable input verification only; no tests, host qualification, '
              'admission or platform acceptance.')
CLOSING_RULE = ('Owner independently attempts both frozen final guards for each actually-started phase '
                'after every outcome; no fail-fast finally workflow.')
STAGES = ('source', 'canonical-before', 'canonical', 'source-runtime-final', 'source-host-final',
          'canonical-runtime-final', 'canonical-host-final')
PYTHON_SUITES = {'tools/workflow/tests', 'skills/living-villages-workflow/tests',
                 'tools/test-runner/tests', 'tools/java/tests'}


def load(path, expected):
    """Parsed control data is bounded separately from streaming immutable bindings."""
    p = canonical.regular(str(path))
    c.inputs.sha(expected)
    with p.open('rb') as stream:
        raw = stream.read(MAX_JSON_BYTES + 1)
    require(len(raw) <= MAX_JSON_BYTES, 'Parsed JSON exceeds byte limit')
    require(c.inputs.digest(raw) == expected, 'JSON binding changed: ' + str(p))
    return json.loads(raw, object_pairs_hook=c.inputs.unique_object,
                      parse_constant=lambda value: require(False, 'Nonfinite JSON: ' + value))


def write(path, value):
    with Path(path).open('x') as stream:
        json.dump(value, stream, indent=2, sort_keys=True, allow_nan=False)
        stream.write('\n')


def ref(row):
    c.inputs.keys(row, {'path', 'sha256'})
    canonical.regular(row['path'])
    c.inputs.sha(row['sha256'])
    require(c.r.digest(row['path']) == row['sha256'], 'Changed input reference')
    return row['path'], row['sha256']


def source_check(spec):
    root = Path(spec['cwd'])
    require(root.is_absolute() and str(root.resolve()) == str(root), 'Canonical source path required')
    require(c.r.source_identity(root) == spec['source'], 'Exact clean source mismatch')
    canonical.commit(spec['base'])
    require(type(spec['dependencies']) is dict, 'Dependencies must be an object')
    for row in spec['dependencies'].values():
        canonical.commit(row)
    return root


def selection_check(spec, live):
    path, sha = ref(spec['selection'])
    selected = load(path, sha)
    admission.validate(selected)
    require(selected['kind'] == 'ordinary' and selected['worktree'] == spec['cwd'] and
            selected['head'] == spec['source']['head'] and selected['tree'] == spec['source']['tree'],
            'Wrong ordinary selection/source')
    if live:
        admission.check(selected, spec['cwd'])
    return selected


def check(spec, live=True):
    c.inputs.keys(spec, FIELDS)
    require(type(spec['version']) is int and spec['version'] == 1, 'Unsupported version')
    root = source_check(spec)
    selected = selection_check(spec, live)
    require(type(spec['bindings']) is dict and spec['bindings'], 'Explicit bindings required')
    for path, sha in spec['bindings'].items():
        canonical.regular(path)
        c.inputs.sha(sha)
        require(c.r.digest(path) == sha, 'Changed immutable binding: ' + path)
        require(Path(path).name not in {Path(x).name for x in HELPERS} or
                path in {str(root / x) for x in HELPERS}, 'Copied checkout helper')
    for key in ('python', 'node', 'npm_cli'):
        path = spec[key]
        require(spec['bindings'].get(str(canonical.regular(path))) == c.r.digest(path), 'Unbound ' + key)
    require(spec['python'] == str(Path(sys.executable).resolve()), 'Use the pinned Python interpreter')
    for key in ('runtime', 'selection'):
        path, sha = ref(spec[key])
        require(spec['bindings'].get(path) == sha, 'Unbound ' + key)
    # Bound parsing first, then delegate the original approved manifest verification.
    runtime = load(*ref(spec['runtime']))
    c.inputs.keys(runtime, {'version', 'roots', 'files', 'inventory'})
    rows = c.inputs.rows_by_path(runtime['inventory'])
    for key in ('python', 'node', 'npm_cli'):
        require(rows.get(spec[key]) == {'path': spec[key], 'kind': 'file',
                                       'sha256': spec['bindings'][spec[key]]},
                'Runtime manifest must bind pinned ' + key + ' bytes')
    c.inputs.keys(spec['host'], {'manifest', 'policy'})
    for row in spec['host'].values():
        path, sha = ref(row)
        require(spec['bindings'].get(path) == sha, 'Unbound host input')
    policy = load(*ref(spec['host']['policy']))
    snapshot = load(*ref(spec['host']['manifest']))
    host.validate_policy(policy, spec['host']['manifest']['sha256'])
    host.validate_snapshot(snapshot, policy)  # No live host observation during preparation.
    for key in ('python', 'node'):
        row = snapshot['rows'][host.TARGETS.index(key)]
        require(row['realpath'] == spec[key] and row['sha256'] == spec['bindings'][spec[key]],
                'Host policy/runtime mismatch: ' + key)
    c.inputs.keys(spec['limits'], LIMITS)
    for key, value in spec['limits'].items():
        require(type(value) in (int, float) and math.isfinite(value) and value > 0 and
                (key not in {'per_stream_limit_bytes', 'total_limit_bytes'} or type(value) is int),
                'Finite positive limits required')
    require(type(spec['groups']) is list and spec['groups'], 'Explicit source/Python groups required')
    names = {'source-runtime-before', 'source-host-before'}
    for group in spec['groups']:
        c.inputs.keys(group, {'name', 'argv', 'platform'})
        require(type(group['name']) is str and group['name'] and group['name'] not in names,
                'Unique source group names required')
        names.add(group['name'])
        require(group['platform'] == 'linux-mock', 'Ordinary platform must be linux-mock')
        argv = group['argv']
        require(type(argv) is list and all(type(x) is str for x in argv), 'Invalid group argv')
        source = argv == [spec['node'], spec['npm_cli'], 'run', 'check:source']
        python = (len(argv) == 8 and argv[:6] == [spec['python'], '-B', '-m', 'unittest', 'discover', '-s']
                  and argv[6] in PYTHON_SUITES and argv[7:] == ['-v'])
        require(source or python, 'Unsupported source/Python group argv')
    require(any(g['argv'] == [spec['node'], spec['npm_cli'], 'run', 'check:source']
                for g in spec['groups']), 'Source-only group required')
    for rel in HELPERS:
        require(spec['source']['files'].get(rel) == c.r.digest(canonical.regular(str(root / rel))),
                'Untracked/changed checkout helper')
    return root, selected


def canonical_spec(spec):
    return {**{key: spec[key] for key in ('cwd', 'base', 'dependencies', 'node', 'npm_cli',
                                         'bindings', 'run_id', 'not_before')},
            **spec['limits'], 'guards': [{'manifest': spec['runtime']['path'],
                                         'sha256': spec['runtime']['sha256']}]}


def source_bindings(spec):
    root = Path(spec['cwd'])
    return {**spec['bindings'], **{str(root / rel): sha for rel, sha in spec['source']['files'].items()}}


def command(name, argv):
    return {'name': name, 'argv': argv, 'platform': 'linux-mock'}


def observer(spec, argv, output, bindings):
    return dict(argv=argv, cwd=spec['cwd'], output=str(output), bindings=bindings,
                node=spec['node'], **spec['limits'], rss_limit_mib=None, measure_rss=False)


def freeze(spec, output, name, plan, inputs):
    """Reuse workflow snapshots, with explicit reference-only immutable inputs."""
    w = canonical.workflow_module()
    plan_path = output / (name + '-plan.json')
    write(plan_path, plan)
    args = argparse.Namespace(root=spec['cwd'], state=str(output / name), plan=str(plan_path),
        base=spec['base']['ref'], dependency=[k + '=' + v['ref'] for k, v in spec['dependencies'].items()],
        tool=[], tool_root=None, tool_binding=None, runtime=[], input=sorted(set(inputs)),
        admission_selection=spec['selection']['path'] if name in ('source', 'canonical-before', 'canonical') else None,
        admission_selection_sha256=spec['selection']['sha256'] if name in ('source', 'canonical-before', 'canonical') else None)
    w.freeze(args)
    return output / name / 'freeze.json'


def prepare(spec_path, spec_sha, output):
    spec = load(spec_path, spec_sha)
    root, selected = check(spec)
    require(str(root) == str(ROOT), 'Run the reviewed adapter from the selected checkout')
    output = Path(output).absolute()
    c.inputs.no_link_parents(output)
    require(output == output.resolve() and not output.is_symlink(), 'Canonical output required')
    canonical.workflow_module().stable_state(root, output)
    # Never reuse, overwrite or remove a partial or historical preparation.
    output.mkdir(exist_ok=False)
    write(output / 'spec.json', spec)
    sealed_spec = output / 'spec.json'
    common = source_bindings(spec)
    common[str(sealed_spec)] = c.r.digest(sealed_spec)
    result = canonical.prepare(canonical_spec(spec), output / 'npm')
    canonical_path = Path(result['plan'])
    common[str(canonical_path)] = result['plan_sha256']
    npm_plan = load(output / 'npm/workflow-plan.json', result['workflow_plan_sha256'])
    layout = observer_layout(spec)
    primary = output / 'primary.json'
    write(primary, primary_data(layout, npm_plan))
    common[str(primary)] = c.r.digest(primary)
    # Before checks are continuation gates, in the actual primary order. Finals
    # have separate states and are never chained to successful before/primary work.
    for stage in ('source', 'canonical-before'):
        for key, row in layout[stage]:
            write(output / (key + '.json'), observer(spec, row['argv'], result_path(output, key), common))
    closing_bindings = {**common, **{str(path): c.r.digest(path) for path in primary_configs(output, layout)}}
    for stage in STAGES:
        if stage.endswith('-final'):
            key, row = layout[stage][0]
            write(output / (key + '.json'), observer(spec, row['argv'], result_path(output, key), closing_bindings))
    plans = outer_plans(spec, output, layout, npm_plan)
    paths = [*common, *map(str, all_configs(output, layout))]
    freezes = {}
    for name in STAGES:
        path = freeze(spec, output, name, plans[name], paths)
        freezes[name] = {'path': str(path), 'sha256': c.r.digest(path)}
    commands = handoff_commands(spec, output, plans)
    handoff = {'version': 1, 'spec': {'path': str(sealed_spec), 'sha256': c.r.digest(sealed_spec)},
               'original_spec': {'path': str(spec_path), 'sha256': spec_sha},
               'primary': {'path': str(primary), 'sha256': c.r.digest(primary)},
               'freezes': freezes, 'owner': {key: selected[key] for key in
                   ('worker', 'owner_thread_id', 'execution_owner', 'worktree')},
               'commands': commands, 'limitations': LIMITATION, 'closing_rule': CLOSING_RULE}
    path = output / 'handoff.json'
    write(path, handoff)
    return validate(path, c.r.digest(path))


def guard_argv(spec, kind):
    root = Path(spec['cwd'])
    if kind == 'runtime':
        return [spec['python'], '-B', str(root / 'tools/workflow/verify_inputs.py'),
                '--manifest', spec['runtime']['path'], '--manifest-sha256', spec['runtime']['sha256']]
    return [spec['python'], '-B', str(root / 'tools/workflow/host_metadata.py'),
            '--manifest', spec['host']['manifest']['path'], '--manifest-sha256', spec['host']['manifest']['sha256'],
            '--policy', spec['host']['policy']['path'], '--policy-sha256', spec['host']['policy']['sha256']]


def observer_layout(spec):
    layout = {}
    for phase, stage in (('source', 'source'), ('canonical', 'canonical-before')):
        layout[stage] = [(phase + '-' + kind + '-before',
                          command(phase + '-' + kind + '-before', guard_argv(spec, kind)))
                         for kind in ('runtime', 'host')]
    layout['source'].extend(('source-' + str(i), row) for i, row in enumerate(spec['groups']))
    for phase in ('source', 'canonical'):
        for kind in ('runtime', 'host'):
            name = phase + '-' + kind + '-final'
            layout[name] = [(name, command(name, guard_argv(spec, kind)))]
    return layout


def primary_data(layout, npm_plan):
    return {**{stage: [row for _, row in layout[stage]] for stage in ('source', 'canonical-before')},
            'canonical': npm_plan}


def primary_configs(output, layout):
    return [output / (key + '.json') for stage in ('source', 'canonical-before') for key, _ in layout[stage]]


def all_configs(output, layout):
    return [output / (key + '.json') for entries in layout.values() for key, _ in entries]


def result_path(output, key):
    return output / ('source-result-' + key[7:] if key.startswith('source-') and key[7:].isdigit()
                     else key + '-result')


def outer_plans(spec, output, layout, npm_plan):
    return {**{stage: [command(row['name'], [spec['python'],
                       str(Path(spec['cwd']) / 'tools/test-runner/observe.py'),
                       '--plan', str(output / (key + '.json'))]) for key, row in entries]
               for stage, entries in layout.items()}, 'canonical': npm_plan}


def handoff_commands(spec, output, plans):
    prefix = [spec['python'], '-B', str(Path(spec['cwd']) / WORKFLOW)]
    # These are data templates, never execution authority. The preparation
    # selector/grant remain immutable provenance only; there is no renderer here.
    return {**{name: {'status': 'not_runnable', 'required_phase': 'ordinary',
                     'argv_template': prefix + ['run', '--state', str(output / name),
                        '--slot-grant', '<ROOT_EXECUTION_GRANT>',
                        '--admission-selection', '<ROOT_EXECUTION_SELECTION>',
                        '--admission-selection-sha256', '<ROOT_EXECUTION_SELECTION_SHA256>']}
               for name in ('source', 'canonical-before', 'canonical')},
            **{name: plans[name][0]['argv'] for name in STAGES if name.endswith('-final')}}


def validate(handoff_path, handoff_sha, *, execution_mode=None):
    # Executor-only freshness scope: retain all immutable semantic checks, but
    # permit prior source outputs when a separately admitted canonical phase
    # consumes this same handoff. Public static validation stays all-fresh.
    require(execution_mode in (None, 'source', 'canonical'), 'Invalid freshness scope')
    h = load(handoff_path, handoff_sha)
    c.inputs.keys(h, {'version', 'spec', 'original_spec', 'primary', 'freezes', 'owner', 'commands', 'limitations', 'closing_rule'})
    require(type(h['version']) is int and h['version'] == 1, 'Invalid handoff version')
    spec = load(*ref(h['spec']))
    root, selected = check(spec, live=False)
    require(h['owner'] == {key: selected[key] for key in ('worker', 'owner_thread_id', 'execution_owner', 'worktree')},
            'Wrong closing owner')
    require(load(*ref(h['original_spec'])) == spec, 'Original/sealed specification mismatch')
    primary = load(*ref(h['primary']))
    c.inputs.keys(primary, {'source', 'canonical-before', 'canonical'})
    require(set(h['freezes']) == set(STAGES), 'Missing/extra independently frozen stage')
    output = Path(handoff_path).parent
    cp_path = output / 'npm/canonical.json'
    expected_plan = {**canonical_spec(spec), 'source': spec['source'],
                     'inventory': c.r.inventory(root, root / 'tests/inventory.json')}
    expected_plan['bindings'] = {**spec['bindings'], **{str(root / rel): c.r.digest(root / rel) for rel in canonical.HELPERS}}
    require(load(cp_path, c.r.digest(cp_path)) == expected_plan, 'Manual/changed canonical substitute')
    cp_commands = load(output / 'npm/workflow-plan.json', c.r.digest(output / 'npm/workflow-plan.json'))
    layout = observer_layout(spec)
    require(primary == primary_data(layout, cp_commands), 'Changed before/primary plan')
    require(len(cp_commands) == 2 and all(row['argv'][-1] == str(output / 'npm/capture')
            for row in cp_commands), 'Wrong canonical capture output')
    expected_plans = outer_plans(spec, output, layout, cp_commands)
    common = {**source_bindings(spec), h['spec']['path']: h['spec']['sha256'],
              str(cp_path): c.r.digest(cp_path), h['primary']['path']: h['primary']['sha256']}
    require(h['limitations'] == LIMITATION and h['closing_rule'] == CLOSING_RULE, 'Changed boundary contract')
    # Validate all nested configurations and unique outputs before examining any
    # outer freeze. Every freeze must bind every before/primary/final config.
    config_hashes = {str(path): c.r.digest(canonical.regular(str(path))) for path in all_configs(output, layout)}
    closing_bindings = {**common, **{str(path): config_hashes[str(path)] for path in primary_configs(output, layout)}}
    outputs = {str(output / 'npm/capture')}
    for stage, entries in layout.items():
        for key, row in entries:
            path = output / (key + '.json')
            config = load(path, config_hashes[str(path)])
            bound = closing_bindings if stage.endswith('-final') else common
            result = result_path(output, key)
            require(config == observer(spec, row['argv'], result, bound), 'Changed nested argv/configuration/bindings')
            c.inputs.no_link_parents(result)
            require(result == result.resolve() and not result.is_symlink() and
                    str(result) not in outputs and (not result.exists() or
                    (execution_mode is not None and not stage.startswith(execution_mode))),
                    'Duplicate/stale observer output')
            # Preserve the executor's phase-scoped freshness in shared preflight.
            c.observe.preflight(**config, prelaunch=execution_mode is None or stage.startswith(execution_mode))
            outputs.add(str(result))
    actual_plans = {}
    frozen_paths = set()
    for name in STAGES:
        path, sha = ref(h['freezes'][name])
        require(path == str(output / name / 'freeze.json') and path not in frozen_paths,
                'Duplicate/wrong freeze path')
        frozen_paths.add(path)
        f = load(path, sha)
        require(canonical.workflow_module().unchanged(f), 'Changed workflow freeze')
        require(f['root'] == spec['cwd'] and f['head_at_freeze'] == spec['source']['head'] and
                f['head_tree_at_freeze'] == spec['source']['tree'] and f['base_ref'] == spec['base']['ref'] and
                f['dependency_refs'] == {k: v['ref'] for k, v in spec['dependencies'].items()}, 'Wrong frozen source')
        actual_plans[name] = f['plan']
        require(f['plan'] == expected_plans[name], 'Wrong actual before/primary/final observer argv/order')
        require(not f['tool_bundle'], 'Copied checkout/data closure unsupported')
        for p, expected in {**common, **config_hashes}.items():
            require(f['tools_sha256'].get(p) == expected, 'Incomplete immutable freeze closure: ' + p)
        if name == 'canonical':
            canonical.validate(path, sha)  # Actual merged capture/verify argv/config check.
    require(h['commands'] == handoff_commands(spec, output, actual_plans), 'Changed handoff commands')
    return {'status': 'static_validated', 'head': spec['source']['head'], 'tree': spec['source']['tree'],
            'base': spec['base'], 'dependencies': spec['dependencies'], 'owner': h['owner'],
            'handoff': str(handoff_path), 'handoff_sha256': handoff_sha, 'freezes': h['freezes'], 'commands': h['commands'],
            'limitations': h['limitations'], 'closing_rule': h['closing_rule']}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='action', required=True)
    p = sub.add_parser('prepare')
    p.add_argument('--spec', required=True)
    p.add_argument('--spec-sha256', required=True)
    p.add_argument('--output', required=True)
    p = sub.add_parser('validate')
    p.add_argument('--handoff', required=True)
    p.add_argument('--handoff-sha256', required=True)
    args = parser.parse_args()
    try:
        result = (prepare(args.spec, args.spec_sha256, args.output) if args.action == 'prepare'
                  else validate(args.handoff, args.handoff_sha256))
        print(json.dumps(result, sort_keys=True))
        return 0
    except Exception as error:
        print('FAIL CLOSED: ' + str(error), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())

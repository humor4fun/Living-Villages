#!/usr/bin/env python3
"""Prepare new, independent native profiles. Preparation never runs Gradle or admits work."""
import argparse
import importlib.util
import json
import math
import os
import re
from pathlib import Path
import shutil
import stat
import subprocess
import sys

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE.parent / 'test-runner'))
sys.path.insert(0, str(HERE.parent / 'workflow'))
import runner
import verify_inputs as inputs
import observe
import jvm_contract
spec = importlib.util.spec_from_file_location('required_cases', HERE / 'verify-required-cases.py')
required = importlib.util.module_from_spec(spec)
spec.loader.exec_module(required)

MUTABLE = ('project', 'gradle_home', 'project_cache', 'build', 'world', 'reports', 'temp', 'home', 'bin')


def require(ok, message):
    if not ok:
        raise ValueError(message)


def absolute(value):
    p = inputs.path_name(value)
    require(p.is_absolute(), 'absolute path required')
    inputs.no_link_parents(p)
    require(not p.is_symlink(), 'symlink path')
    return p


def overlap(a, b):
    return a == b or a.is_relative_to(b) or b.is_relative_to(a)


def bound(path, expected):
    p = absolute(path)
    require(p.is_file() and runner.digest(p) == expected, 'changed pinned JSON: ' + str(p))
    return json.loads(p.read_text(), object_pairs_hook=inputs.unique_object)


def verified_input_paths(rows):
    """Protect typed lexical inputs and only their fully declared, verified referents.

    Every row comes from a hash-bound manifest already checked by verify_inputs.
    Resolve only declared leaf links; never hide an unknown link/parent alias.
    """
    protected = set()
    for name in rows:
        path = inputs.path_name(name)
        require(path.is_absolute(), 'absolute inventory required')
        seen = set()
        while True:
            inputs.no_link_parents(path)
            require(path not in seen, 'input link cycle')
            seen.add(path)
            row = rows.get(str(path))
            require(row is not None, 'undeclared input link target: ' + str(path))
            protected.add(path)
            if row['kind'] != 'symlink':
                absolute(str(path))  # Non-link inputs still forbid a link leaf.
                if len(seen) > 1:
                    require(row['kind'] in ('file', 'directory'), 'raw input link target required')
                break
            require(path.is_symlink() and os.readlink(path) == row['target'],
                    'input link changed: ' + str(path))
            # Normalization applies only to this manifest-verified link text.
            # Every resulting path must itself have a verified inventory row.
            target = path.parent / row['target']
            inputs.no_link_parents(target)  # Check BEFORE collapsing a declared '..'.
            require(target.parent.is_dir(), 'missing input link target parent')
            path = Path(os.path.normpath(str(target)))
    return protected


def validate(config, *, plan_path=None):
    inputs.keys(config, {'version', 'source', 'base', 'paths', 'guards', 'commands', 'jdk', 'gradle', 'seeds', 'limits'} | ({'jvm_caps'} if 'jvm_caps' in config else set()))
    if 'jvm_caps' in config:
        jvm_contract.validate(config['jvm_caps'])
    require(type(config['version']) is int and config['version'] == 1, 'unsupported config')
    source = absolute(config['source'])
    require(source.is_dir(), 'missing source')
    inputs.keys(config['paths'], MUTABLE)
    paths = {k: absolute(v) for k, v in config['paths'].items()}
    values = list(paths.values())
    require(all(not overlap(a, b) for i, a in enumerate(values) for b in values[i+1:]), 'mutable output collision')
    require(all(not overlap(p, source) for p in values), 'outputs overlap source')
    require(config['guards'], 'explicit complete input/runtime guards required')
    rows = {}
    protected = []
    roots = []
    for guard in config['guards']:
        inputs.keys(guard, ['manifest', 'sha256'])
        manifest_path = absolute(guard['manifest'])
        manifest = inputs.load_bound(manifest_path, guard['sha256'])
        inputs.verify(manifest)
        require(all(Path(p).is_absolute() for p in [*manifest['roots'], *manifest['files']]), 'absolute guard selectors required')
        protected.append(manifest_path)
        roots.extend(absolute(p) for p in manifest['roots'])
        for row in manifest['inventory']:
            name = row['path']
            if name in rows:
                require(rows[name] == row, 'conflicting guards')
            rows[name] = row
    protected.extend(verified_input_paths(rows))
    if plan_path is not None:
        require(all(not overlap(plan_path, q) for q in protected), 'plan overlaps pinned input')
    require(all(not overlap(p, q) for p in values for q in protected), 'output overlaps pinned input')
    # A declared directory must have a complete recursive verify_inputs inventory.
    def pinned_file(value):
        p = absolute(value)
        require(rows.get(str(p), {}).get('kind') == 'file', 'undeclared runtime/provider: ' + str(p))
        return p
    jdk = absolute(config['jdk'])
    require(str(jdk) in rows and rows[str(jdk)]['kind'] == 'directory', 'JDK closure missing')
    pinned_file(str(jdk / 'bin/java'))
    gradle = pinned_file(config['gradle'])
    require(gradle.name == 'gradle' and gradle.parent.name == 'bin', 'Gradle distribution entrypoint required')
    require(str(gradle.parent.parent) in rows, 'Gradle closure missing')
    require(all(any(p.is_relative_to(root) for root in roots) for p in (jdk, gradle.parent.parent)), 'complete runtime directory selectors required')
    commands = config['commands']
    require(isinstance(commands, dict) and {'bash', 'node', 'python3'} <= set(commands), 'explicit command closure required')
    for name, path in commands.items():
        require(name and Path(name).name == name and name not in ('.', '..', 'java'), 'unsafe command name')
        pinned_file(path)
        if 'jvm_caps' in config:
            require(os.access(path, os.X_OK), 'nonexecutable typed command: ' + name)
    if 'jvm_caps' in config:
        require(os.access(jdk / 'bin/java', os.X_OK), 'nonexecutable typed Java')
        require(os.access(gradle, os.R_OK), 'unreadable typed Gradle script')
    destinations = set()
    for seed in config['seeds']:
        inputs.keys(seed, ['input', 'destination'])
        provider = pinned_file(seed['input'])
        require(not provider.stat().st_mode & 0o222, 'seed provider must be read-only raw input')
        dest = inputs.path_name(seed['destination'])
        require(not dest.is_absolute() and dest.parts and dest.parts[0] == 'caches', 'only explicit raw caches seeds supported')
        require(all(not overlap(dest, old) for old in destinations), 'seed destination collision')
        destinations.add(dest)
    limits = config['limits']
    inputs.keys(limits, ['timeout', 'cleanup_timeout', 'per_stream_limit_bytes', 'total_limit_bytes'])
    for name in ('timeout', 'cleanup_timeout'):
        require(type(limits[name]) in (int, float) and math.isfinite(limits[name]) and limits[name] > 0, 'invalid deadline')
    for name in ('per_stream_limit_bytes', 'total_limit_bytes'):
        require(type(limits[name]) is int and limits[name] > 0, 'invalid output bound')
    require(isinstance(config['base'], str) and len(config['base']) == 40 and all(c in '0123456789abcdef' for c in config['base']), 'literal base SHA required')
    base = subprocess.check_output(['git', '-C', str(source), 'rev-parse', config['base'] + '^{commit}'], text=True).strip()
    require(base == config['base'], 'base changed')
    return source, paths


def write(path, value):
    with path.open('x') as stream:
        json.dump(value, stream, indent=2, sort_keys=True)
        stream.write('\n')


def mutable_inventory(paths):
    """Preparation inventory only: no shared inodes or links except private command aliases."""
    rows = []
    for label, root in paths.items():
        for path in [root, *sorted(root.rglob('*'))]:
            mode = path.lstat().st_mode
            require(stat.S_ISDIR(mode) or stat.S_ISREG(mode) or
                    (label == 'bin' and path.parent == root and stat.S_ISLNK(mode)),
                    'unsupported mutable path: ' + str(path))
            if stat.S_ISREG(mode):
                require(path.stat().st_nlink == 1, 'hard-linked mutable file: ' + str(path))
            rows.append(inputs.observe(path, {'kind': 'file'}))
    return rows


def execution(config, paths):
    env = {'HOME': str(paths['home']), 'JAVA_HOME': config['jdk'], 'GRADLE_USER_HOME': str(paths['gradle_home']),
           'TMPDIR': str(paths['temp']), 'PATH': str(paths['bin']), 'LANG': 'C.UTF-8',
           'LV_NATIVE_PROJECT': str(paths['project']), 'LV_NATIVE_GRADLE': config['gradle']}
    argv = [config['commands']['bash'], str(paths['project'] / 'tools/java/gradle.sh'), '--offline', '--no-daemon',
            '--max-workers=1', '--project-cache-dir', str(paths['project_cache']),
            '-Djava.io.tmpdir=' + str(paths['temp']), '-Duser.home=' + str(paths['home']),
            '-Dorg.gradle.java.installations.auto-download=false', '-Dorg.gradle.java.installations.auto-detect=false',
            '-Dorg.gradle.java.installations.paths=' + config['jdk'],
            '-PlvTempDir=' + str(paths['temp']), '-PlvHomeDir=' + str(paths['home']),
            '-PlvBuildDir=' + str(paths['build']), '-PlvGameDir=' + str(paths['world']), '-PlvReportsDir=' + str(paths['reports']), 'check']
    if 'jvm_caps' in config:
        env['JAVA_OPTS'], extra = jvm_contract.options(config['jvm_caps'], str(paths['home']), str(paths['temp']))
        env.update(jvm_contract.startup_environment(str(paths['home']), str(paths['temp'])))
        argv[-1:-1] = extra
    return env, argv


def plan_parent_identity(output):
    """The admitted caller supplies a pre-existing private plan parent; create none."""
    absolute(str(output))  # Also recheck linked ancestors before publication.
    parent = output.parent
    require(parent.is_dir(), 'plan parent must be a pre-existing directory: ' + str(parent))
    info = parent.stat()
    require(info.st_uid == os.geteuid(), 'plan parent must be owned by the invoking user')
    require(stat.S_IMODE(info.st_mode) == 0o700, 'plan parent must have mode 0700')
    require(os.access(parent, os.W_OK | os.X_OK, effective_ids=True),
            'plan parent must be writable and searchable')
    name_max = os.pathconf(parent, 'PC_NAME_MAX')
    path_max = os.pathconf(parent, 'PC_PATH_MAX')
    require(name_max < 0 or len(os.fsencode(output.name)) <= name_max,
            'plan filename exceeds parent name limit')
    require(path_max < 0 or len(os.fsencode(output)) < path_max,
            'plan path exceeds parent path limit')
    return info.st_dev, info.st_ino


def prepare(config_path, config_sha, output):
    config = bound(config_path, config_sha)
    output = absolute(str(output))
    source, paths = validate(config, plan_path=output)
    require(all(not overlap(absolute(config_path), p) for p in paths.values()), 'config overlaps output')
    require(all(not overlap(output, p) for p in [source, absolute(config_path), *paths.values()]), 'plan path overlaps source/config/output')
    require(not output.exists(), 'plan already exists')
    parent_identity = plan_parent_identity(output)
    # Reserve every output exclusively before copying anything; never reuse a cache/profile.
    require(all(not p.exists() for p in paths.values()), 'profile paths must all be new')
    identity = runner.source_identity(source)
    units = sorted(str(p.relative_to(source)) for p in (source / 'java/src/test/java').rglob('*.java') if re.search(r'@(?:[\w$]+\.)*Test\b', p.read_text()))
    cases = required.inventory(source, units)
    for p in paths.values():
        p.mkdir(parents=True, exist_ok=False)
    for name, sha in identity['files'].items():
        original, target = source / name, paths['project'] / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(original, target)  # New inode, never link or copy ignored caches.
        target.chmod(stat.S_IMODE(original.stat().st_mode))
        require(runner.digest(target) == sha, 'source changed during copy')
    for seed in config['seeds']:
        target = paths['gradle_home'] / seed['destination']
        target.parent.mkdir(parents=True, exist_ok=True)
        with target.open('xb') as stream:
            stream.write(Path(seed['input']).read_bytes())
        require(runner.digest(target) == runner.digest(Path(seed['input'])), 'seed copy changed')
    for name, target in {**config['commands'], 'java': str(Path(config['jdk']) / 'bin/java')}.items():
        (paths['bin'] / name).symlink_to(target)
    env, argv = execution(config, paths)
    plan = {'version': 1, 'config': str(config_path), 'config_sha256': config_sha, 'source': identity,
            'environment': env, 'argv': argv, 'required_cases': cases,
            'prepared_inventory': mutable_inventory(paths),
            'endpoint_status': 'UNQUALIFIED: pinned Fabric redirects to TestServer; native endpoint observation still required'}
    if 'jvm_caps' in config:
        plan['jvm_contract'] = jvm_contract.report(config['jvm_caps'], str(Path(config['jdk']) / 'bin/java'),
            config['jdk'], str(paths['home']), str(paths['temp']))
    require(runner.source_identity(source) == identity, 'source changed during preparation')
    validate(config, plan_path=output)
    require(plan_parent_identity(output) == parent_identity, 'plan parent changed during preparation')
    write(output, plan)
    return plan


def verify(plan):
    inputs.keys(plan, {'version', 'config', 'config_sha256', 'source', 'environment', 'argv', 'required_cases', 'prepared_inventory', 'endpoint_status'} | ({'jvm_contract'} if 'jvm_contract' in plan else set()))
    require(plan['version'] == 1, 'unsupported plan')
    config = bound(plan['config'], plan['config_sha256'])
    source, paths = validate(config)
    if 'jvm_caps' in config:
        require(plan.get('jvm_contract') == jvm_contract.report(config['jvm_caps'],
            str(Path(config['jdk']) / 'bin/java'), config['jdk'], str(paths['home']), str(paths['temp'])),
            'JVM report/runtime contract mismatch')
    else:
        require('jvm_contract' not in plan, 'Unexpected JVM contract')
    env, argv = execution(config, paths)
    require(plan['environment'] == env and plan['argv'] == argv, 'changed execution configuration')
    require(runner.source_identity(source) == plan['source'], 'source changed')
    require(required.inventory(source, [row['path'] for row in plan['required_cases']['sources'] if row['kind'] == 'unit']) == plan['required_cases'], 'required inventory changed')
    for name, sha in plan['source']['files'].items():
        p = absolute(str(paths['project'] / name))
        require(p.is_file() and runner.digest(p) == sha, 'project source changed: ' + name)
    for name, target in {**config['commands'], 'java': str(Path(config['jdk']) / 'bin/java')}.items():
        p = paths['bin'] / name
        require(p.is_symlink() and os.readlink(p) == target, 'command alias changed')
    require(set(p.name for p in paths['bin'].iterdir()) == set(config['commands']) | {'java'}, 'extra command alias')
    return config, paths


def execute(plan_path, plan_sha, admission_reference):
    require(admission_reference.strip(), 'external master admission reference required')
    plan = bound(str(plan_path), plan_sha)
    config, paths = verify(plan)
    require(mutable_inventory(paths) == plan['prepared_inventory'], 'profile changed since preparation')
    require(Path(sys.executable).resolve() == Path(config['commands']['python3']), 'launcher Python mismatch')
    for tool in (Path(__file__), Path(runner.__file__), Path(observe.__file__), Path(inputs.__file__), Path(required.__file__), Path(jvm_contract.__file__)):
        relative = tool.relative_to(HERE.parent.parent)
        require(plan['source']['files'].get(str(relative)) == runner.digest(tool), 'launcher/tool source mismatch')
    # No inherited injection variables, Gradle init homes, PATH tools or Java options.
    previous = dict(os.environ)
    bindings = {str(plan_path): plan_sha, plan['config']: plan['config_sha256']}
    for guard in config['guards']:
        manifest = inputs.load_bound(guard['manifest'], guard['sha256'])
        bindings[guard['manifest']] = guard['sha256']
        bindings.update({row['path']: row['sha256'] for row in manifest['inventory'] if row['kind'] == 'file'})
    contract = None
    if 'jvm_caps' in config:
        script = str(paths['project'] / 'tools/java/gradle.sh')
        bindings[script] = plan['source']['files']['tools/java/gradle.sh']
        contract = dict(argv=plan['argv'], environment={},
            directories={'cwd': str(paths['project']), **{k: str(v) for k, v in paths.items()},
                         'HOME': str(paths['home']), 'TMPDIR': str(paths['temp']),
                         'JAVA_HOME': config['jdk'], 'GRADLE_USER_HOME': str(paths['gradle_home'])},
            files=[script, config['gradle']],
            executables=[config['commands']['bash'], config['commands']['node'], config['commands']['python3'],
                         str(Path(config['jdk']) / 'bin/java')], empty_directories=['HOME', 'TMPDIR'])
    try:
        os.environ.clear()
        os.environ.update(plan['environment'])
        result = observe.observe(plan['argv'], paths['project'], paths['reports'] / 'capture', bindings=bindings,
                                 node=config['commands']['node'], measure_rss=False, rss_limit_mib=None,
                                 **({'contract': contract} if contract is not None else {}), **config['limits'])
    finally:
        os.environ.clear()
        os.environ.update(previous)
    verify(plan)
    mutable_inventory(paths)
    require(result['status'] == 'passed', 'native command/owned cleanup failed; retain capture')
    reports = [{'kind': 'server', 'path': str(paths['reports'] / 'gametest.xml'),
                'sha256': runner.digest(paths['reports'] / 'gametest.xml')}]
    reports += [{'kind': 'unit', 'path': str(p), 'sha256': runner.digest(p)}
                for p in sorted((paths['reports'] / 'unit').glob('*.xml'))]
    write(paths['reports'] / 'reports.json', reports)
    result = required.verify(paths['project'], plan['required_cases'], reports, result['started_unix'])
    result['admission_reference'] = admission_reference
    write(paths['reports'] / 'verified.json', result)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['prepare', 'verify', 'execute'])
    parser.add_argument('--config', type=Path)
    parser.add_argument('--config-sha256')
    parser.add_argument('--plan', type=Path, required=True)
    parser.add_argument('--plan-sha256')
    parser.add_argument('--admission-reference')
    args = parser.parse_args()
    try:
        if args.action == 'prepare':
            result = prepare(str(args.config), args.config_sha256, args.plan)
        elif args.action == 'verify':
            verify(bound(str(args.plan), args.plan_sha256))
            result = {'status': 'unchanged', 'execution': 'NOT_RUN'}
        else:
            result = execute(args.plan, args.plan_sha256, args.admission_reference or '')
        print(json.dumps(result, indent=2, sort_keys=True))
        return 0
    except Exception as exc:
        print('FAIL CLOSED: ' + str(exc), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())

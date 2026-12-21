#!/usr/bin/env python3
"""Local, explicit preflights and read-only queue inspection. Python standard library."""
import argparse
import contextlib
import datetime as dt
import fcntl
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import platform
import shutil
import signal
import stat
import subprocess
import sys
import tempfile
import time
import uuid


def encoded(value):
    return json.dumps(value, sort_keys=True, separators=(',', ':'), ensure_ascii=True).encode()


def digest(value):
    return hashlib.sha256(encoded(value)).hexdigest()


def file_hash(path):
    h = hashlib.sha256()
    with open(path, 'rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def now():
    return dt.datetime.now(dt.timezone.utc).isoformat()


def read(path):
    return json.loads(Path(path).read_text())


def atomic(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, temporary = tempfile.mkstemp(dir=path.parent, prefix='.write-')
    try:
        with os.fdopen(fd, 'w') as stream:
            json.dump(value, stream, indent=2, sort_keys=True)
            stream.write('\n')
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(temporary, path)
        directory = os.open(path.parent, os.O_RDONLY)
        try:
            os.fsync(directory)
        finally:
            os.close(directory)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)


def git(root, *args):
    return subprocess.check_output(['git', '-C', str(root), *args]).decode().strip()


def source(root):
    names = subprocess.check_output(['git', '-C', str(root), 'ls-files', '-z', '--cached', '--others', '--exclude-standard']).split(b'\0')
    result = []
    for raw in sorted(set(names) - {b''}):
        name = os.fsdecode(raw)
        path = root / name
        try:
            mode = path.lstat().st_mode
        except FileNotFoundError:
            result.append({'path': name, 'kind': 'deleted'})
            continue
        if stat.S_ISLNK(mode):
            # Targets can live outside the manifest. Refuse rather than certify unbound bytes.
            raise ValueError('source symlink requires a regular-file snapshot: ' + name)
        if not stat.S_ISREG(mode):
            raise ValueError('unsupported source entry (including submodules): ' + name)
        result.append({'path': name, 'executable': bool(mode & 0o111), 'sha256': file_hash(path)})
    return result


def bindings(root, refs):
    return {label: git(root, 'rev-parse', ref + '^{commit}') for label, ref in sorted(refs.items())}


def tool_hashes(paths):
    return {p: file_hash(p) for p in sorted(set(paths))}


def bundle_inventory(frozen):
    if not frozen.get('tool_bundle'):
        return []
    root = Path(frozen['bundle_directory'])
    rows = []
    for path in sorted(root.rglob('*')):
        if path.is_symlink():
            raise ValueError('unexpected symlink in frozen tool bundle')
        if path.is_file():
            rows.append({'path': path.relative_to(root).as_posix(), 'sha256': file_hash(path)})
    return rows


def runtime_identity(names):
    runtimes = {}
    for name in names:
        executable = shutil.which(name)
        if not executable:
            raise ValueError('runtime not found: ' + name)
        path = str(Path(executable).resolve())
        runtimes[name] = {'path': path, 'sha256': file_hash(path)}
    return {'system': platform.platform(), 'python_version': sys.version,
            'python_path': str(Path(sys.executable).resolve()), 'python_sha256': file_hash(sys.executable),
            'runtimes': runtimes}


def snapshot(frozen):
    root = Path(frozen['root'])
    return {'source': source(root), 'base_sha': git(root, 'rev-parse', frozen['base_ref'] + '^{commit}'),
            'dependencies': bindings(root, frozen['dependency_refs']), 'tools_sha256': tool_hashes(frozen['tools_sha256']),
            'bundle_inventory': bundle_inventory(frozen), 'runtime': runtime_identity(frozen['runtime_names'])}


def stable_state(root, state):
    # Evidence must not enter its own source manifest, even on the first run.
    if state.is_relative_to(root):
        relative = state.relative_to(root).as_posix()
        if subprocess.run(['git', '-C', str(root), 'check-ignore', '-q', '--', relative + '/probe']).returncode:
            raise ValueError('--state must be ignored or outside the worktree')
        tracked = git(root, 'ls-files', '--', relative)
        if tracked:
            raise ValueError('--state contains tracked files')


@contextlib.contextmanager
def lock(state):
    state.mkdir(parents=True, exist_ok=True)
    with (state / '.lock').open('a') as stream:
        try:
            fcntl.flock(stream, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise ValueError('another invocation owns this state') from None
        yield


def freeze(args):
    root = Path(git(args.root, 'rev-parse', '--show-toplevel')).resolve()
    admission_check(args, {'root': str(root)})
    state = Path(args.state).resolve()
    stable_state(root, state)
    plan = read(args.plan)
    if not isinstance(plan, list) or not plan:
        raise ValueError('plan must be a nonempty JSON array')
    names = set()
    # Explicit immutable references are hashed in place; never copied or discovered.
    references = getattr(args, 'input', [])
    if len(set(references)) != len(references):
        raise ValueError('duplicate immutable input')
    for reference in references:
        path = Path(reference)
        if not path.is_absolute() or str(path) != reference or path.is_symlink() or not path.is_file() or path.resolve() != path or any(
                parent.is_symlink() for parent in path.parents):
            raise ValueError('immutable input must be a canonical regular file')
    tools = [str(Path(__file__).resolve()), *references]
    helper_root = Path(__file__).resolve().parents[3] / 'tools/workflow'
    tools.extend(str(helper_root / name) for name in
                 ('live_admission.py', 'worker_control.py', 'worktree_owners.py'))
    external = [str(Path(p).absolute()) for p in args.tool]
    runtime_names = set(args.runtime)
    external_binding = None
    binding_document = None
    if args.tool_binding:
        binding_document = read(args.tool_binding)
        if 'tools_sha256' in binding_document:
            external_binding = binding_document['tools_sha256']
        else:
            bundle_root = Path(binding_document['bundle_path']).resolve()
            external_binding = {str(bundle_root / row['path']): row['sha256'] for row in binding_document['tool_sha256']}
            for key in ('archive', 'manifest'):
                path = binding_document.get(key + '_path') or (str(bundle_root / 'manifest.json') if key == 'manifest' else None)
                expected = binding_document.get(key + '_sha256')
                if expected and (not path or file_hash(path) != expected):
                    raise ValueError('external binding ' + key + ' hash mismatch')
        external.extend(external_binding)
    if external and not args.tool_root:
        raise ValueError('external tools require --tool-root and an explicitly complete file closure')
    for command in plan:
        if set(command) - {'name', 'argv', 'platform'} or not all(command.get(k) for k in ('name', 'argv', 'platform')):
            raise ValueError('each command requires name, argv and platform only')
        if not isinstance(command['name'], str) or command['name'] in names:
            raise ValueError('command names must be unique strings')
        names.add(command['name'])
        if not isinstance(command['argv'], list) or not all(isinstance(v, str) for v in command['argv']):
            raise ValueError('argv must be an array of strings')
        executable = shutil.which(command['argv'][0])
        if not executable:
            raise ValueError('executable not found: ' + command['argv'][0])
        if Path(command['argv'][0]).name in ('npm', 'npx', 'node'):
            runtime_names.add('node')
        with open(executable, 'rb') as stream:
            if b'env node' in stream.read(128).split(b'\n', 1)[0]:
                runtime_names.add('node')
        command['argv'][0] = str(Path(executable).resolve())
        tools.append(command['argv'][0])
    refs = {}
    for item in args.dependency:
        label, ref = item.split('=', 1)
        if not label or label in refs:
            raise ValueError('dependency labels must be nonempty and unique')
        refs[label] = ref
    with lock(state):
        if (state / 'freeze.json').exists():
            raise ValueError('freeze exists; use a new state directory for a new snapshot')
        bundle = None
        if binding_document is not None:
            atomic(state / 'external-tool-binding.json', binding_document)
            tools.append(str(state / 'external-tool-binding.json'))
        if external:
            if (state / 'tool-bundle').exists():
                raise ValueError('partial tool bundle exists; freeze into a fresh state directory')
            tool_root = Path(args.tool_root).resolve()
            expected = tool_hashes(external)
            if external_binding is not None and any(expected.get(p) != h for p, h in external_binding.items()):
                raise ValueError('external tool binding is stale')
            replacements = {}
            closure = []
            for original in sorted(expected):
                path = Path(original)
                if path.is_symlink() or not path.resolve().is_relative_to(tool_root):
                    raise ValueError('tool closure must contain regular files inside --tool-root')
                relative = path.resolve().relative_to(tool_root)
                destination = state / 'tool-bundle' / relative
                destination.parent.mkdir(parents=True, exist_ok=True)
                # Preserve executable permissions; replace stale partial copies from a failed freeze.
                with contextlib.suppress(FileNotFoundError):
                    destination.unlink()
                shutil.copyfile(path, destination)
                destination.chmod(path.stat().st_mode & 0o555)
                if file_hash(destination) != expected[original]:
                    raise ValueError('external tool changed while copying')
                replacements[original] = str(destination)
                closure.append({'original': original, 'path': relative.as_posix(), 'sha256': expected[original]})
                tools.append(str(destination))
            if tool_hashes(external) != expected:
                raise ValueError('external tool closure changed while freezing')
            for command in plan:
                command['argv'] = [replacements.get(arg, arg) for arg in command['argv']]
            # Explicit closure is supplied by the owner; no heuristic import scanner claims completeness.
            bundle = {'tool_root': str(tool_root), 'closure': closure,
                      'closure_declaration': 'caller-supplied complete runtime dependency closure'}
            atomic(state / 'tool-bundle-manifest.json', bundle)
            tools.append(str(state / 'tool-bundle-manifest.json'))
        admission_check(args, {'root': str(root)})
        frozen = {'schema_version': 1, 'kind': 'worker_preflight', 'root': str(root), 'created_at': now(),
                  'head_at_freeze': git(root, 'rev-parse', 'HEAD'), 'head_tree_at_freeze': git(root, 'rev-parse', 'HEAD^{tree}'),
                  'base_ref': args.base, 'dependency_refs': refs, 'tools_sha256': tool_hashes(tools), 'plan': plan,
                  'tool_bundle': bundle, 'bundle_directory': str(state / 'tool-bundle'),
                  'runtime_names': sorted(runtime_names), 'environment': runtime_identity(runtime_names)}
        frozen['binding'] = snapshot(frozen)
        # Normalize only this comparison: inventory order is part of historical bindings.
        # Keep every path/hash row (including duplicates) in the equality check.
        if bundle and sorted(frozen['binding']['bundle_inventory'], key=lambda r: r['path']) != [
                {'path': row['path'], 'sha256': row['sha256']} for row in sorted(bundle['closure'], key=lambda r: r['path'])]:
            raise ValueError('bundle inventory differs from declared dependency closure')
        frozen['manifest_sha256'] = digest({'binding': frozen['binding'], 'plan': plan, 'environment': frozen['environment']})
        atomic(state / 'freeze.json', frozen)
    return {'manifest_sha256': frozen['manifest_sha256'], 'commands': [p['name'] for p in plan]}


def unchanged(frozen):
    try:
        identity = digest({'binding': frozen['binding'], 'plan': frozen['plan'], 'environment': frozen['environment']})
        return (identity == frozen['manifest_sha256'] and runtime_identity(frozen['runtime_names']) == frozen['environment']
                and snapshot(frozen) == frozen['binding'])
    except (OSError, ValueError, subprocess.CalledProcessError):
        return False


def valid_log(state, result):
    try:
        path = (state / result['log_path']).resolve()
        return path.is_relative_to(state) and file_hash(path) == result['log_sha256']
    except (OSError, KeyError, TypeError):
        return False


def attempts(state):
    return [read(p) for p in sorted((state / 'attempts').glob('*.json'))]


def admission_check(args, frozen):
    selection = getattr(args, 'admission_selection', None)
    sha = getattr(args, 'admission_selection_sha256', None)
    if not selection and not sha:
        return
    if not selection or not sha:
        raise ValueError('both admission selection path and SHA-256 are required')
    directory = Path(__file__).resolve().parents[3] / 'tools/workflow'
    # Reuse merged ownership validation without a daemon or any thread/history scan.
    sys.path.insert(0, str(directory))
    try:
        spec = importlib.util.spec_from_file_location('live_admission', directory / 'live_admission.py')
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        selected = module.load_selection(selection, sha)
        if getattr(args, 'slot_grant', selected['grant']) != selected['grant']:
            raise ValueError('live admission grant differs from recorded slot grant')
        module.check(selected, frozen['root'])
    finally:
        sys.path.pop(0)


def run(args):
    state = Path(args.state).resolve()
    frozen = read(state / 'freeze.json')
    admission_check(args, frozen)
    with lock(state):
        # Taking the lock proves any previous runner no longer owns the state. Never signal its PID.
        previous = attempts(state)
        for old in previous:
            if old['status'] == 'running':
                old.update(status='interrupted', interruption_observed_at=now(), reason='runner lost ownership before completion')
                for result in old['results']:
                    if result['status'] == 'running':
                        result['status'] = 'interrupted'
                atomic(state / 'attempts' / (old['id'] + '.json'), old)
        attempt = {'id': str(time.time_ns()) + '-' + uuid.uuid4().hex[:8], 'started_at': now(),
                   'manifest_sha256': frozen['manifest_sha256'], 'slot_grant': args.slot_grant,
                   'status': 'running', 'results': []}
        if getattr(args, 'admission_selection', None):
            attempt['live_admission'] = {'selection': args.admission_selection,
                                         'sha256': args.admission_selection_sha256}
        record = state / 'attempts' / (attempt['id'] + '.json')
        atomic(record, attempt)
        child = None
        canceled = None

        def cancel(signum, frame):
            nonlocal canceled
            canceled = signum
            if child is not None:
                try:
                    os.killpg(child.pid, signal.SIGTERM)
                except ProcessLookupError:
                    pass

        handlers = {sig: signal.signal(sig, cancel) for sig in (signal.SIGINT, signal.SIGTERM)}
        try:
            admission_check(args, frozen)
            if not unchanged(frozen):
                attempt.update(status='superseded', reason='source/base/dependency/tool drift')
            else:
                for command in frozen['plan']:
                    admission_check(args, frozen)
                    if canceled:
                        attempt['status'] = 'interrupted'
                        break
                    if not unchanged(frozen):
                        attempt['status'] = 'superseded'
                        break
                    environment = dict(os.environ, PYTHONDONTWRITEBYTECODE='1')
                    env_hash = digest(environment)  # Hash only; never persist secret values.
                    identity = digest({'manifest': frozen['manifest_sha256'], 'command': command, 'env': env_hash})
                    reusable = next((r for a in reversed(previous) for r in a['results']
                                     if a.get('manifest_sha256') == frozen['manifest_sha256']
                                     and r.get('identity') == identity and r['status'] == 'passed'
                                     and r.get('source_unchanged') and valid_log(state, r)), None)
                    if args.resume and reusable and unchanged(frozen):
                        attempt['results'].append(dict(reusable, reused=True))
                        atomic(record, attempt)
                        continue
                    log_path = 'logs/' + attempt['id'] + '-' + str(len(attempt['results'])) + '.log'
                    result = dict(command, identity=identity, environment_sha256=env_hash, status='running', started_at=now(),
                                  completed_at=None, exit_code=None, log_path=log_path, log_sha256=None,
                                  source_unchanged=None, reused=False, child_started=False)
                    attempt['results'].append(result)
                    atomic(record, attempt)
                    (state / 'logs').mkdir(exist_ok=True)
                    with (state / log_path).open('wb') as log:
                        try:
                            admission_check(args, frozen)
                            child = subprocess.Popen(command['argv'], cwd=frozen['root'], stdout=log,
                                                     stderr=subprocess.STDOUT, start_new_session=True, env=environment)
                            result['child_started'] = True
                            atomic(record, attempt)
                            deadline = None
                            while child.poll() is None:
                                if canceled:
                                    if deadline is None:
                                        deadline = time.monotonic() + 2
                                    if time.monotonic() >= deadline:
                                        with contextlib.suppress(ProcessLookupError):
                                            os.killpg(child.pid, signal.SIGKILL)
                                time.sleep(0.05)
                            result['exit_code'] = child.wait()
                            if canceled:
                                with contextlib.suppress(ProcessLookupError):
                                    os.killpg(child.pid, signal.SIGKILL)
                        except OSError as error:
                            log.write(str(error).encode())
                        finally:
                            child = None
                            log.flush()
                            os.fsync(log.fileno())
                    result.update(completed_at=now(), log_sha256=file_hash(state / log_path), source_unchanged=unchanged(frozen))
                    result['status'] = ('interrupted' if canceled else 'superseded' if not result['source_unchanged']
                                        else 'passed' if result['exit_code'] == 0 else 'failed')
                    atomic(record, attempt)
                    if result['status'] != 'passed':
                        attempt['status'] = result['status']
                        break
                else:
                    admission_check(args, frozen)
                    attempt['status'] = 'interrupted' if canceled else 'passed' if unchanged(frozen) else 'superseded'
        except BaseException as error:
            if child is not None:
                with contextlib.suppress(ProcessLookupError):
                    os.killpg(child.pid, signal.SIGKILL)
                child.wait()
            for result in attempt['results']:
                if result['status'] == 'running':
                    result.update(status='interrupted', completed_at=now())
                    if (state / result['log_path']).is_file():
                        result['log_sha256'] = file_hash(state / result['log_path'])
            attempt.update(status='interrupted', reason=type(error).__name__ + ': ' + str(error))
            raise
        finally:
            attempt['completed_at'] = now()
            atomic(record, attempt)
            for sig, handler in handlers.items():
                signal.signal(sig, handler)
    return attempt


def evidence(args):
    state = Path(args.state).resolve()
    frozen = read(state / 'freeze.json')
    current = unchanged(frozen)
    active = False
    try:
        with lock(state):
            pass
    except ValueError:
        active = True
    rows = attempts(state)
    for attempt in rows:
        attempt['recorded_status'] = attempt['status']
        if not current:
            attempt['status'] = 'superseded'
        elif attempt['status'] == 'running' and not active:
            attempt['status'] = 'interrupted'
        elif attempt['status'] == 'passed' and (len(attempt['results']) != len(frozen['plan'])
                or not all(r['status'] == 'passed' and r.get('source_unchanged') and valid_log(state, r)
                           and {k: r[k] for k in ('name', 'argv', 'platform')} == command
                           and r.get('identity') == digest({'manifest': frozen['manifest_sha256'], 'command': command,
                                                           'env': r.get('environment_sha256')})
                           for r, command in zip(attempt['results'], frozen['plan']))):
            attempt['status'] = 'invalid_evidence'
    return {'manifest_sha256': frozen['manifest_sha256'], 'source_unchanged': current,
            'status': rows[-1]['status'] if rows else 'not_run', 'attempts': rows,
            'acceptance': 'Only declared command/platform scopes; device acceptance not inferred.'}


def github(repo):
    def api(endpoint):
        return json.loads(subprocess.check_output(['gh', 'api', 'repos/' + repo + '/' + endpoint]))

    def pages(endpoint):
        result = []
        page = 1
        while True:
            rows = api(endpoint + '?state=all&per_page=100&page=' + str(page))
            result.extend(rows)
            if len(rows) < 100:
                return result
            page += 1

    return {'main_sha': api('git/ref/heads/main')['object']['sha'],
            'issues': [v for v in pages('issues') if 'pull_request' not in v], 'prs': pages('pulls')}


def queue(args):
    management = Path(args.management).resolve()
    warnings = []
    def warn(label, message):
        warnings.append(label + ': ' + message)

    def mapping(value, label):
        if isinstance(value, dict):
            return value
        warn(label, 'expected object, got ' + type(value).__name__ + '; state unknown')
        return {}

    def records(value, label):
        if not isinstance(value, list):
            warn(label, 'expected array; records unknown')
            return []
        result = []
        for index, row in enumerate(value):
            if isinstance(row, dict):
                result.append(row)
            else:
                warn(label + '[' + str(index) + ']', 'expected object; record ignored')
        return result

    def positive_id(value):
        return isinstance(value, int) and not isinstance(value, bool) and value > 0

    def optional(relative):
        path = management / relative
        try:
            value = mapping(read(path), relative)
            if 'schema_version' in value and (type(value['schema_version']) is not int or value['schema_version'] != 1):
                warn(relative, 'unsupported schema_version; state unknown')
                return {}
            return value
        except (ValueError, OSError) as error:
            warn(relative, 'missing/unreadable JSON; state unknown (' + str(error) + ')')
            return {}

    def preflight_record(value, label):
        # Prose is retained for historical context, never parsed into passing evidence.
        if isinstance(value, str):
            warn(label, 'legacy summary, not verified head-bound evidence')
            return {'kind': 'legacy_summary', 'reported': value}, None
        if not isinstance(value, dict) or not value:
            warn(label, 'missing/malformed preflight; evidence unknown')
            return {'kind': 'missing' if value is None or value == {} else 'invalid', 'reported': value}, None
        valid = True
        for key in ('source_head', 'status', 'scope', 'npm', 'regular', 'native'):
            if key in value and (not isinstance(value[key], str) or not value[key].strip()):
                warn(label + '.' + key, 'expected nonempty string; evidence unverified')
                valid = False
        if 'evidence' in value:
            evidence = value['evidence']
            if not ((isinstance(evidence, str) and evidence.strip()) or
                    (isinstance(evidence, list) and evidence and
                     all(isinstance(item, str) and item.strip() for item in evidence))):
                warn(label + '.evidence', 'expected path or array of paths; evidence unverified')
                valid = False
        head = value.get('source_head')
        if not isinstance(head, str) or not head.strip():
            warn(label, 'source_head absent/invalid; evidence unverified')
            head = None
        return {'kind': 'mapping' if valid else 'invalid', 'reported': value}, head if valid else None

    local = optional('builds/queue.json')
    registry = optional('worker-chats.json')
    policy = optional('builds/artifact-policy.json')
    admissions = optional('builds/preflights/admissions.json')
    slots = mapping(admissions.get('slots'), 'authoritative admissions.slots')
    if not slots:
        warnings.append('authoritative admissions.slots absent/empty; no slot availability inferred')
    slots = {key: value if isinstance(value, dict) and isinstance(value.get('state'), str) and value['state'].strip()
             else {'state': 'unknown', 'reported': value} for key, value in slots.items()}
    for key, value in slots.items():
        if value['state'] == 'unknown':
            warn('admissions.slots.' + key, 'missing/malformed state; no slot availability inferred')
    entries = records(local.get('entries', []), 'queue.entries')
    incoming_workers = records(local.get('incoming_workers', []), 'queue.incoming_workers')
    if local.get('regular_admissions'):
        warnings.append('queue.regular_admissions is a legacy alias; authoritative admissions.slots take precedence')
    for label, data in (('queue', local), ('admissions', admissions)):
        stamp = data.get('updated_at', data.get('observed_at'))
        try:
            age = (dt.datetime.now(dt.timezone.utc) - dt.datetime.fromisoformat(stamp.replace('Z', '+00:00'))).total_seconds()
            if age > args.max_age_seconds:
                warnings.append(label + ' observation stale beyond ' + str(args.max_age_seconds) + ' seconds')
        except (AttributeError, TypeError, ValueError):
            warnings.append(label + ' observation timestamp absent/invalid')
    repository = registry.get('repository')
    if not isinstance(repository, str) or not repository.strip():
        repository = 'humor4fun/Living-Villages'
    remote = mapping(read(args.github_fixture) if args.github_fixture else github(args.repo or repository), 'GitHub response')

    def remote_index(key):
        result, ambiguous = {}, set()
        for row in records(remote.get(key, []), 'GitHub.' + key):
            number = row.get('number')
            if not positive_id(number):
                warn('GitHub.' + key, 'invalid number; record ignored')
                continue
            if number in result or number in ambiguous:
                result.pop(number, None)
                ambiguous.add(number)
                warn('GitHub.' + key, 'duplicate number ' + str(number) + '; observation unknown')
                continue
            row = dict(row)
            if row.get('state') not in ('open', 'closed'):
                warn('GitHub.' + key + '.' + str(number), 'missing/malformed state; observation unknown')
                row['state'] = 'unknown'
            if key == 'prs':
                if row.get('merged_at') is not None and (not isinstance(row['merged_at'], str) or not row['merged_at'].strip()):
                    warn('GitHub PR #' + str(number), 'malformed merge record; merge not confirmed')
                    row['merged_at'] = None
                row['head'] = mapping(row.get('head'), 'GitHub PR #' + str(number) + '.head')
            result[number] = row
        return result

    prs, issues = remote_index('prs'), remote_index('issues')
    rows = []
    for entry in entries:
        pr_number, issue_number = entry.get('pr'), entry.get('issue')
        pr = prs.get(pr_number) if positive_id(pr_number) else None
        issue = issues.get(issue_number) if positive_id(issue_number) else None
        label = 'queue PR #' + str(pr_number)
        head = pr['head'].get('sha') if pr else None
        if not isinstance(head, str) or not head.strip():
            head = None
            warn(label, 'GitHub head absent/invalid; source identity unknown')
        blockers = []
        for key in ('own_preflight_passed', 'draft'):
            if key in entry and not isinstance(entry[key], bool):
                warn(label + '.' + key, 'expected boolean; claim unverified')
                blockers.append(key + ' malformed; manager review required')
        if pr and pr['state'] == 'unknown':
            blockers.append('GitHub PR state unknown')
        if not positive_id(pr_number):
            warn(label, 'invalid PR number; record unverified')
        if not pr:
            blockers.append('PR missing from GitHub response')
        elif head is None or head != entry.get('head_sha'):
            blockers.append('PR head changed; re-freeze/recheck')
        if pr and pr.get('state') == 'closed' and not pr.get('merged_at'):
            blockers.append('PR closed without merge')
        if entry.get('conflicts'):
            blockers.append('resolve owned source conflicts')
        dependencies = entry.get('dependencies', [])
        if not isinstance(dependencies, list):
            warn(label + '.dependencies', 'expected array; dependencies unverified')
            blockers.append('dependencies malformed; manager review required')
            dependencies = []
        for dependency in dependencies:
            if not positive_id(dependency):
                warn(label + '.dependencies', 'invalid PR number; dependency unverified')
                blockers.append('dependency record malformed')
            elif not prs.get(dependency, {}).get('merged_at'):
                blockers.append('dependency PR #' + str(dependency) + ' not confirmed merged')
        dependency_heads = entry.get('dependency_heads', [])
        normalized_heads = records(dependency_heads, label + '.dependency_heads')
        if not isinstance(dependency_heads, list) or len(normalized_heads) != len(dependency_heads):
            blockers.append('dependency heads malformed; manager review required')
        for dependency in normalized_heads:
            if not positive_id(dependency.get('pr')) or not isinstance(dependency.get('head_sha'), str) or not dependency['head_sha'].strip():
                warn(label + '.dependency_heads', 'missing/invalid PR or head; dependency unverified')
                blockers.append('dependency head record malformed')
            elif prs.get(dependency['pr'], {}).get('head', {}).get('sha') != dependency['head_sha']:
                blockers.append('dependency head changed: #' + str(dependency['pr']))
        preflight, evidence_head = preflight_record(entry.get('worker_preflight'), label + '.worker_preflight')
        if preflight['kind'] != 'mapping':
            blockers.append('own preflight record unverified; manager review required')
        if entry.get('own_preflight_passed') is not True:
            blockers.append('own preflight pending')
        if pr and (head is None or evidence_head != head):
            blockers.append('evidence head stale or unspecified')
        if issue and issue.get('state') == 'closed' and not (pr and pr.get('merged_at')):
            blockers.append('issue closed before confirmed merge')
        if entry.get('draft') != bool(pr and pr.get('draft')):
            blockers.append('draft state changed')
        rows.append({'pr': entry.get('pr'), 'issue': entry.get('issue'), 'local_state': entry.get('state'),
                     'head_sha': head, 'worker_preflight': preflight, 'github_state': 'merged' if pr and pr.get('merged_at') else pr.get('state') if pr else 'missing',
                     'blockers': blockers})
    closed = sum(p.get('state') == 'closed' for p in issues.values())
    milestone = mapping(policy.get('next_group_milestone', {}), 'artifact_policy.next_group_milestone')
    workers = []
    worker_chats = mapping(registry.get('workers', {}), 'registry.workers')
    worktrees = mapping(registry.get('workerWorktrees', {}), 'registry.workerWorktrees')
    for number, chat in worker_chats.items():
        if not isinstance(number, str) or not number.isdecimal() or int(number) <= 0:
            warn('registry.workers.' + str(number), 'invalid issue number; worker ignored')
            continue
        if not isinstance(chat, str) or not chat.strip():
            warn('registry.workers.' + number, 'missing/malformed chat; identity unknown')
            chat = None
        worktree = worktrees.get(number)
        if worktree is not None and (not isinstance(worktree, str) or not worktree.strip()):
            warn('registry.workerWorktrees.' + number, 'malformed path; identity unknown')
            worktree = None
        issue = issues.get(int(number))
        incoming = [row for row in incoming_workers if row.get('issue') == int(number)]
        workers.append({'issue': int(number), 'chat': chat, 'worktree': worktree,
                        'issue_state': issue.get('state') if issue else 'missing', 'local_checks': incoming})
    unregistered_prs = [p['number'] for p in prs.values() if p.get('state') == 'open' and p['number'] not in
                        {e.get('pr') for e in entries if positive_id(e.get('pr'))}]
    observations = {'worker_status': workers, 'unregistered_open_prs': unregistered_prs, 'main_sha': remote.get('main_sha'), 'entries': rows, 'closed_issues': closed,
                    'workers': worker_chats, 'worktrees': worktrees,
                    'admissions': slots, 'admissions_updated_at': admissions.get('updated_at'),
                    'regular_admissions': {key: value for key, value in slots.items() if key.startswith('R')},
                    'build_slot': local.get('build_slot'),
                    'heavy_admission': {key: value for key, value in slots.items() if not key.startswith('R')}, 'artifact_policy': policy}
    previous = mapping(mapping(read(args.previous), 'previous report').get('observations', {}), 'previous observations') if args.previous else {}
    changes = [key for key, value in observations.items() if previous and previous.get(key) != value]
    return {'read_only': True, 'warnings': warnings, 'observed_at': now(), 'observations': observations, 'changed': changes,
            'main_drift': not isinstance(remote.get('main_sha'), str) or not remote.get('main_sha') or remote.get('main_sha') != local.get('remote_main_sha'),
            'artifact_cadence': {'state': policy.get('artifact_work'), 'closed_issues': closed,
                                 'target': milestone.get('target_total_closed'), 'resume_requires': policy.get('resume_requires'),
                                 'frequency_limit': policy.get('frequency_limit')},
            'note': 'Reported preflights are not verified evidence. Labels do not grant slots or readiness. No admissions, merges, closures or publication performed.'}


def output(value, fmt):
    if fmt == 'json':
        print(json.dumps(value, indent=2, sort_keys=True))
    elif 'observations' in value:
        print('Queue: read-only; main ' + str(value['observations']['main_sha']) + (' (local base stale)' if value['main_drift'] else ''))
        for warning in value['warnings']:
            print('- Warning: ' + warning)
        print('Changed: ' + (', '.join(value['changed']) or 'none/no prior snapshot'))
        print('Artifacts: ' + str(value['artifact_cadence']['state']) + '; closures ' + str(value['artifact_cadence']['closed_issues']) + '/' + str(value['artifact_cadence']['target']))
        print('Slots: ' + json.dumps(value['observations']['regular_admissions'], sort_keys=True))
        print('Unregistered open PRs: ' + str(value['observations']['unregistered_open_prs']))
        print('Build/native slots: ' + json.dumps({'build': value['observations']['build_slot'], 'native': value['observations']['heavy_admission']}, sort_keys=True))
        for row in value['observations']['entries']:
            print('- PR #' + str(row['pr']) + ' ' + row['github_state'] + ': ' + ('; '.join(row['blockers']) or 'no reported drift; manager review required'))
            preflight = row['worker_preflight']
            print('  Reported preflight (' + preflight['kind'] + '): ' + json.dumps(preflight['reported'], sort_keys=True))
        print(value['note'])
    else:
        print('Preflight: ' + value.get('status', 'frozen') + '; manifest ' + value.get('manifest_sha256', ''))
        for attempt in value.get('attempts', [value] if 'results' in value else []):
            print('- ' + attempt['id'] + ': ' + attempt['status'])
            for result in attempt['results']:
                print('  - ' + result['name'] + ': ' + result['status'] + (' (reused)' if result.get('reused') else ''))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='action', required=True)
    p = sub.add_parser('freeze', help='bind source, command plan, base, dependencies and tools')
    p.add_argument('--root', default='.')
    p.add_argument('--state', required=True)
    p.add_argument('--base', required=True)
    p.add_argument('--plan', required=True)
    p.add_argument('--input', action='append', default=[], help='explicit immutable regular file hashed in place, never copied')
    p.add_argument('--tool', action='append', default=[], help='one file in the complete external-tool closure; copied into evidence')
    p.add_argument('--tool-root', help='common root of the complete external-tool closure, preserving relative layout')
    p.add_argument('--runtime', action='append', default=[], help='additional installed runtime executable name (node auto-bound for npm/node/env-node)')
    p.add_argument('--tool-binding', help='manager JSON with tools_sha256 mapping or bundle_path/tool_sha256 closure and archive/manifest hashes')
    p.add_argument('--dependency', action='append', default=[], metavar='LABEL=REF')
    p.add_argument('--admission-selection', help='check current admission before preparation probes')
    p.add_argument('--admission-selection-sha256')
    p.set_defaults(func=freeze)
    p = sub.add_parser('run', help='execute frozen tests; requires an existing manager grant')
    p.add_argument('--state', required=True)
    p.add_argument('--slot-grant', required=True)
    p.add_argument('--resume', action='store_true')
    p.add_argument('--admission-selection', help='explicit immutable live-admission selector JSON')
    p.add_argument('--admission-selection-sha256')
    p.set_defaults(func=run)
    for action in ('verify', 'report'):
        p = sub.add_parser(action, help='verify current bindings and recorded log hashes')
        p.add_argument('--state', required=True)
        p.set_defaults(func=evidence)
    p = sub.add_parser('queue', help='read GitHub and existing registry/slots without mutation')
    p.add_argument('--management', default='.build-cache/management')
    p.add_argument('--repo')
    p.add_argument('--github-fixture')
    p.add_argument('--previous')
    p.add_argument('--max-age-seconds', type=int, default=3600, help='warn when queue/admission observations exceed this age')
    p.set_defaults(func=queue)
    for p in sub.choices.values():
        p.add_argument('--format', choices=['json', 'markdown'], default='json')
    args = parser.parse_args()
    try:
        result = args.func(args)
        output(result, args.format)
        return 0 if result.get('status', 'passed') == 'passed' else 1
    except (ValueError, OSError, KeyError, subprocess.CalledProcessError) as error:
        print('workflow: ' + str(error), file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())

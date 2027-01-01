"""Actual two-JVM clearing fixture runner. Execution requires a separate manager native grant.

Without --execute this only prints exact argv; it never starts Java, Gradle, or a server.
Repeat --checkpoint NAME once or twice to select exact matrix row IDs, for example
source-source-forced-proof-before and source-source-forced-proof-after. This is
explicit targeted coverage, not the complete six-case baseline or prefix matrix.
Do not combine --checkpoint with --case or --all-prefixes.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import signal
import subprocess
import time
import uuid

# Signed WorldGenSettings.seed values from each accepted archived scenario.
# Prefix rows inherit ONLY their scenario seed; each row generates its own normal
# world. No structure disabling, reroll, world reuse or snapshot-guard relaxation.
SCENARIO_SEEDS = {'tool-private': -5081771149109570332, 'source-private': 1721208427983043955, 'collector-private': -4582344665809490180, 'return-private': -4596589739054734594, 'collected-before-cursor': 4815745409622494339, 'worker-death': -1858232474113395421}

def fixture_server_properties(scenario):
    seed = SCENARIO_SEEDS[scenario]  # Unknown scenarios must never fall back.
    return (f'level-name=world\nlevel-seed={seed}\ngenerate-structures=true\n'
            'server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nview-distance=2\n'
            'simulation-distance=2\nspawn-protection=0\n')

CASES = ['tool-private', 'source-private', 'collector-private', 'return-private',
         'collected-before-cursor', 'worker-death']

def matrix(all_prefixes=False):
    rows = [dict(name=name, scenario=name) for name in CASES]
    if all_prefixes:
        groups = [
            ('tool', 'tool-private', 'issued', ['worker-baseline-entity-write', 'worker-baseline-entity-sync', 'worker-entity-write', 'worker-entity-sync', 'worker-entity-read', 'worker-entity-region-force-read']),
            ('source', 'source-private', 'evaluated', ['write', 'sync', 'directory-force', 'read', 'source-forced-proof']),
            ('collector', 'collector-private', 'settling', ['write', 'sync', 'directory-force', 'read', 'collector-forced-proof']),
            ('return', 'return-private', 'settling', ['return-entity-write', 'return-entity-sync', 'return-entity-read', 'return-entity-region-force-read']),
        ]
        for group, scenario, phase, stages in groups:
            for stage in stages:
                for edge in ['before', 'after']:
                    rows.append(dict(name=f'{group}-{stage}-{edge}', scenario=scenario,
                                     native_phase=phase, stage=stage, edge=edge))
        for phase in ['issued', 'tool', 'evaluated', 'source', 'settling']:
            for stage in ['pending-write', 'file-force', 'rename', 'directory-force', 'committed-read']:
                for edge in ['before', 'after']:
                    rows.append(dict(name=f'wal-{phase}-{stage}-{edge}', scenario='source-private',
                                     native_phase=phase, stage='wal-' + stage, edge=edge))
    return rows

def select_rows(cases=None, all_prefixes=False, checkpoints=None):
    """Select existing authored rows only; exact checkpoint selection is deliberately small."""
    if checkpoints is not None:
        if cases is not None or all_prefixes:
            raise ValueError('--checkpoint cannot be combined with --case or --all-prefixes')
        if not 1 <= len(checkpoints) <= 2:
            raise ValueError('--checkpoint requires one or two exact matrix row IDs')
        if any(not isinstance(name, str) for name in checkpoints) or len(set(checkpoints)) != len(checkpoints):
            raise ValueError('Duplicate or invalid --checkpoint names')
        rows = matrix(True)
        by_name = {row['name']: row for row in rows}
        if len(by_name) != len(rows):
            raise ValueError('Authored native matrix contains ambiguous row IDs')
        for name in checkpoints:
            if name not in by_name:
                raise ValueError('Unknown --checkpoint exact matrix row ID: ' + name)
        return [by_name[name] for name in checkpoints]
    if cases is not None:
        if not cases or any(name not in CASES for name in cases) or len(set(cases)) != len(cases):
            raise ValueError('--case requires unique exact scenario names')
    rows = matrix(all_prefixes)
    if cases is not None:
        rows = [row for row in rows if row['scenario'] in cases]
    if not rows:
        raise ValueError('Native fixture selection must not be empty')
    return rows

def argv(run_dir, gradle_bin=None):
    launcher = ['bash', str(Path(gradle_bin).resolve()), '-p', 'java'] if gradle_bin else ['bash', 'tools/java/gradle.sh']
    return launcher + ['--offline', '--no-daemon', '--max-workers=1',
            'runClearingRestart', '-PclearingRestartDir=' + str(Path(run_dir).resolve())]

def sha(path):
    h = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for block in iter(lambda: stream.read(65536), b''):
            h.update(block)
    return h.hexdigest()

def check_halt(row, token, head, code, log, receipt):
    if code not in (1, 86) or f'LV_CLEARING_RESTART_HALT_86 {token}' not in log:
        raise RuntimeError('Seed did not reach the declared real native halt boundary')
    if code == 1 and not re.search(r'non-zero exit value 86\b', log):
        raise RuntimeError('A generic Gradle failure is not a native halt pass')
    for key, expected in [('case', row['scenario']), ('token', token), ('head', head)]:
        if receipt.get(key) != expected:
            raise RuntimeError('First-process identity differs: ' + key)
    if not isinstance(receipt.get('pid'), int) or receipt['pid'] <= 0:
        raise RuntimeError('Native first-process PID missing')
    if row.get('stage') and receipt.get('boundary') != row['stage']:
        raise RuntimeError('A different actual fault boundary executed')
    if row.get('edge') and receipt.get('after') != (row['edge'] == 'after'):
        raise RuntimeError('A different actual fault edge executed')

def check_resume(row, token, head, code, first, done, proof):
    if code != 0 or not Path(proof).is_file() or Path(proof).stat().st_size == 0:
        raise RuntimeError('Actual second JVM/native proof did not complete')
    for key, expected in [('case', row['scenario']), ('token', token), ('head', head), ('native_verified', True)]:
        if done.get(key) != expected:
            raise RuntimeError('Second-process native verification differs: ' + key)
    if not isinstance(done.get('pid'), int) or done['pid'] == first['pid']:
        raise RuntimeError('Fixture did not execute in a distinct native JVM')

def snapshot(run_dir):
    world = Path(run_dir) / 'world'
    explicit = {
        'source-world': world / 'region/r.0.0.mca',
        'worker-entities': world / 'entities/r.0.0.mca',
        'output-world': world / 'region/r.1.0.mca',
        'collector-world': world / 'region/r.2.0.mca',
        'authority': world / 'living_villages/restart-fixture/clearing.nbt',
    }
    rows = [dict(participant=name, path=str(path), exists=path.is_file(),
                 sha256=sha(path) if path.is_file() else None) for name, path in explicit.items()]
    # Hash only this tiny fixture authority closure, never Gradle/toolchain caches or backups.
    pages = world / 'living_villages/restart-fixture/clearing.nbt.pages'
    if pages.exists():
        rows += [dict(participant='authority-page', path=str(p), exists=True, sha256=sha(p))
                 for p in sorted(pages.rglob('*.nbt'))]
    return rows

def run_child(command, env, log, timeout):
    start = time.monotonic()
    with Path(log).open('w') as output:
        child = subprocess.Popen(command, env=env, stdout=output, stderr=subprocess.STDOUT,
                                 start_new_session=True)
        try:
            code = child.wait(timeout=timeout)
        except BaseException:
            # This invocation owns the live child/process group; never use a saved PID.
            if child.poll() is None:
                os.killpg(child.pid, signal.SIGTERM)
                try:
                    child.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    os.killpg(child.pid, signal.SIGKILL)
                    child.wait()
            raise
    return dict(argv=command, exit=code, seconds=time.monotonic()-start,
                log=str(log), sha256=sha(log))

def read_stage_receipt(folder, evidence, stage, process, identity):
    """Retain the completed process result before looking for its native proof."""
    expected = evidence / ('stopped.json' if stage == 'seed' else 'completed.json')
    result = dict(stage=stage, identity=identity, process=process,
                  expected_receipt=str(expected), native_receipt_validated=False)
    try:
        receipt = json.loads(expected.read_text())
        if not isinstance(receipt, dict):
            raise ValueError('Native receipt must be a JSON object')
        result['status'] = 'receipt-read-awaiting-native-validation'
    except (OSError, ValueError) as error:
        result.update(status='failed-before-native-receipt', error=str(error))
        with (folder / (stage + '-process-result.json')).open('x') as output:
            json.dump(result, output, indent=2); output.write('\n')
        raise RuntimeError(f'Native {stage} exited {process["exit"]} without a readable '
                           f'{expected.name}; no native prefix proof. Inspect {process["log"]}') from error
    with (folder / (stage + '-process-result.json')).open('x') as output:
        json.dump(result, output, indent=2); output.write('\n')
    return receipt


def main(arguments=None):
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument('--state', type=Path, required=True)
    parser.add_argument('--eula-file', type=Path)
    parser.add_argument('--gradle-bin', type=Path, help='Required for execution: hash-bound preprovisioned Gradle launcher; no wrapper bootstrap')
    parser.add_argument('--case', choices=CASES, action='append')
    parser.add_argument('--all-prefixes', action='count', default=0)
    parser.add_argument('--checkpoint', metavar='NAME', action='append',
                        help='One exact matrix row ID; repeat once for a second. No scenario/prefix-mode mixing; targeted coverage only.')
    parser.add_argument('--execute', action='store_true')
    parser.add_argument('--timeout', type=int, default=300)
    args = parser.parse_args(arguments)
    if args.all_prefixes > 1:
        parser.error('Duplicate --all-prefixes selection')
    try:
        rows = select_rows(args.case, bool(args.all_prefixes), args.checkpoint)
    except ValueError as error:
        parser.error(str(error))
    coverage = dict(kind='targeted-exact-checkpoints', names=[row['name'] for row in rows],
                    worlds=len(rows), jvm_starts=2*len(rows), complete_baseline=False,
                    complete_prefix_matrix=False) if args.checkpoint is not None else None
    plan = [dict(**row, seed_argv=argv(args.state / row['name'] / 'server', args.gradle_bin),
                 resume_argv=argv(args.state / row['name'] / 'server', args.gradle_bin),
                 fixture_level_seed=SCENARIO_SEEDS[row['scenario']],
                 server_properties_sha256=hashlib.sha256(fixture_server_properties(row['scenario']).encode()).hexdigest()) for row in rows]
    if not args.execute:
        report = dict(scope='planned real two-JVM native fixtures; NOT executed/granted', cases=plan, fixture_level_seeds=SCENARIO_SEEDS)
        if coverage is not None:
            report.update(coverage=coverage, scope='TARGETED checkpoint rows only; NOT complete baseline/matrix; NOT executed/granted')
        print(json.dumps(report, indent=2))
        return
    if not args.eula_file or args.eula_file.read_text().strip() != 'eula=true':
        raise SystemExit('Provide an already accepted, hash-bound fixture EULA file; runner does not accept it for you')
    if not args.gradle_bin or not args.gradle_bin.is_file():
        raise SystemExit('Bind an existing preprovisioned Gradle launcher; wrapper downloads are never implicit')
    if args.state.exists():
        raise SystemExit('Use a fresh disposable fixture state; never select restored participant backups')
    if subprocess.check_output(['git', 'status', '--porcelain'], text=True).strip():
        raise SystemExit('Freeze a clean source before the admitted native job')
    head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
    tree = subprocess.check_output(['git', 'rev-parse', 'HEAD^{tree}'], text=True).strip()
    args.state.mkdir(parents=True)
    results = []
    for row in rows:
        folder = args.state / row['name']; run_dir = folder / 'server'; evidence = folder / 'evidence'
        run_dir.mkdir(parents=True); evidence.mkdir()
        (run_dir / 'eula.txt').write_text('eula=true\n')
        (run_dir / 'server.properties').write_text(fixture_server_properties(row['scenario']))
        token = str(uuid.uuid4()); env = dict(os.environ)
        env.update(LV_CLEARING_RESTART_TOKEN=token, LV_CLEARING_RESTART_HEAD=head,
                   LV_CLEARING_RESTART_CASE=row['scenario'],
                   LV_CLEARING_RESTART_EVIDENCE=str(evidence.resolve()))
        for key, suffix in [('stage', 'STAGE'), ('edge', 'EDGE'), ('native_phase', 'NATIVE_PHASE')]:
            env.pop('LV_CLEARING_RESTART_' + suffix, None)
            if key in row:
                env['LV_CLEARING_RESTART_' + suffix] = row[key]
        env['LV_CLEARING_RESTART_PHASE'] = 'seed'
        seed = run_child(argv(run_dir,args.gradle_bin), env, folder/'seed.log', args.timeout)
        identity = dict(case=row, token=token, head=head, tree=tree, run_dir=str(run_dir.resolve()))
        first = read_stage_receipt(folder, evidence, 'seed', seed, identity)
        check_halt(row, token, head, seed['exit'], (folder/'seed.log').read_text(), first)
        seed['native_snapshot'] = snapshot(run_dir)
        env['LV_CLEARING_RESTART_PHASE'] = 'resume'
        resume = run_child(argv(run_dir,args.gradle_bin), env, folder/'resume.log', args.timeout)
        done = read_stage_receipt(folder, evidence, 'resume', resume, identity)
        proof = evidence/'physical-proof.nbt'
        check_resume(row, token, head, resume['exit'], first, done, proof)
        resume['native_snapshot'] = snapshot(run_dir)
        if subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip() != head or subprocess.check_output(['git', 'status', '--porcelain'], text=True).strip():
            raise RuntimeError('Source changed during the admitted native fixture')
        results.append(dict(case=row, head=head, tree=tree, token=token, first=first, done=done,
                            seed=seed, resume=resume, physical_proof_sha256=sha(proof)))
        (args.state/'results.json').write_text(json.dumps(results, indent=2)+'\n')
    report = dict(cases=len(results), head=head, tree=tree, fixture_level_seeds=SCENARIO_SEEDS,
                  scope='actual native JVM/process restart only; no power-loss/device certification')
    if coverage is not None:
        report.update(coverage=coverage, scope='TARGETED checkpoint rows only; NOT complete baseline/matrix; native process restart only, no power-loss/device certification')
    print(json.dumps(report))

if __name__ == '__main__':
    main()

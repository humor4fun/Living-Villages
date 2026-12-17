"""Execute the fixed release gates and bind their logs to one artifact inventory.

This is an execution receipt, not a remote attestation or a device playtest.
"""
from __future__ import annotations
import argparse
import os
from pathlib import Path
import platform
import re
import subprocess
from source_seal import seal_inputs
from prepare import (ROOT, capture, git, json_bytes, require, sha256,
                     source_metadata, write_inventory)

GATES = {
    'bedrock': [['python3', '-m', 'unittest', 'discover', '-s', 'tests/release', '-p', 'test_*.py'],
                ['npm', 'test'], ['npm', 'run', 'check'], ['npm', 'run', 'package']],
    'java': [['python3', '-B', 'tools/release/native.py', 'reset'],
             ['bash', 'tools/java/gradle.sh', 'clean', 'build', '--rerun-tasks', '--no-build-cache', '-PlvReleaseEvidence'],
             ['python3', '-B', 'tools/release/native.py', 'verify']],
    'guide': [['node', '--test', 'tests/guidebook-ci.test.js'],
              ['npm', 'run', 'guidebook:assets'], ['npm', 'run', 'guidebook:render:test'],
              ['npm', 'run', 'guidebook'], ['node', 'tools/guidebook/artifact.mjs']],
}
HOSTS = {'ubuntu-latest': 'Linux', 'macos-latest': 'Darwin'}

def observe():
    system = platform.system()
    require(system in {'Linux', 'Darwin'}, 'Unsupported execution OS')
    if os.environ.get('GITHUB_ACTIONS') == 'true':
        environment = {'github-hosted': 'hosted', 'self-hosted': 'self-hosted'}.get(os.environ.get('RUNNER_ENVIRONMENT'))
        require(environment is not None, 'Unknown Actions runner environment')
        run_id, attempt = os.environ.get('GITHUB_RUN_ID', ''), os.environ.get('GITHUB_RUN_ATTEMPT', '')
        require(run_id.isdecimal() and attempt.isdecimal(), 'Missing Actions run identity')
        require(os.environ.get('RUNNER_OS') == {'Linux': 'Linux', 'Darwin': 'macOS'}[system], 'Runner OS contradicts observed OS')
        return {'environment': environment, 'os': system, 'runId': run_id, 'runAttempt': attempt}
    require(not any(os.environ.get(k) for k in ('RUNNER_ENVIRONMENT', 'GITHUB_RUN_ID', 'GITHUB_RUN_ATTEMPT')), 'Actions identity outside Actions')
    return {'environment': 'local', 'os': system, 'runId': None, 'runAttempt': None}


def validate_execution(manifest, kind, host, files=None):
    e = manifest.get('execution', {})
    require(set(e) == {'schema', 'kind', 'commit', 'version', 'environment', 'os', 'runId', 'runAttempt', 'checks'}, 'Unsupported execution receipt fields')
    require(type(e.get('schema')) is int and e['schema'] == 1 and e.get('kind') == kind, 'Missing or unsupported execution receipt')
    require(e.get('commit') == manifest['commit'] and e.get('version') == manifest['version'], 'Execution source differs from artifact')
    require(e.get('os') == HOSTS[host], 'Execution OS contradicts required platform')
    environment = e.get('environment')
    require(environment in {'hosted', 'self-hosted', 'local'}, 'Unsupported execution environment')
    if environment == 'local':
        require(e.get('runId') is None and e.get('runAttempt') is None, 'Local receipt claims Actions identity')
    else:
        require(all(isinstance(e.get(k), str) and e[k].isdecimal() for k in ('runId', 'runAttempt')), 'Missing Actions run identity')
    checks = e.get('checks', [])
    require([c.get('argv') for c in checks] == GATES[kind], 'Required execution gates differ')
    inventory = {f['path']: f['sha256'] for f in manifest['files']}
    require(len(inventory) == len(manifest['files']), 'Duplicate execution inventory paths')
    require({p for p in inventory if p.startswith('verification/')} == {'verification/' + str(i) + '.log' for i in range(len(checks))}, 'Execution log inventory differs')
    for i, check in enumerate(checks):
        require(set(check) == {'argv', 'exit', 'log', 'sha256'}, 'Unsupported execution check fields')
        name = 'verification/' + str(i) + '.log'
        require(type(check.get('exit')) is int and check['exit'] == 0, 'Required execution gate failed')
        require(check.get('log') == name and inventory.get(name) == check.get('sha256')
                and isinstance(check.get('sha256'), str) and re.fullmatch(r'[0-9a-f]{64}', check['sha256']), 'Missing execution log binding')
        if files is not None:
            require(name in files and sha256(files[name]) == check['sha256'], 'Execution log hash differs')
    return e


def run_gate(argv, root, stream):
    return subprocess.run(argv, cwd=root, stdout=stream, stderr=subprocess.STDOUT)


def verify(root, kind, host, output):
    require(HOSTS[host] == platform.system(), 'Requested platform contradicts observed OS')
    require(kind == 'java' or host == 'ubuntu-latest', 'Guide and Bedrock require Linux')
    require(not output.exists(), 'Choose a new artifact output directory')
    commit = git(root, 'rev-parse', 'HEAD')
    # Generated guide outputs may differ; authored/tracked source must be sealed
    # before this command. The endpoint check also rejects gate source mutations.
    allowed = seal_inputs(root, commit)
    metadata = source_metadata(root)
    evidence = {'schema': 1, 'kind': kind, 'commit': commit, 'version': metadata['version'], **observe(), 'checks': []}
    logs = output.parent / (output.name + '-execution')
    require(not logs.exists(), 'Choose a new execution log directory')
    logs.mkdir(parents=True)
    for i, argv in enumerate(GATES[kind]):
        path = logs / (str(i) + '.log')
        with path.open('wb') as stream:
            result = run_gate(argv, root, stream)
        evidence['checks'].append({'argv': argv, 'exit': result.returncode, 'log': 'verification/' + path.name, 'sha256': sha256(path.read_bytes())})
        (logs / 'execution.json').write_bytes(json_bytes(evidence))
        require(result.returncode == 0, 'Release gate failed; inspect ' + str(path))
    require(git(root, 'rev-parse', 'HEAD') == commit, 'Source changed during verification')
    seal_inputs(root, commit, allowed)
    if kind == 'guide':
        import shutil
        shutil.copytree(root / 'dist/guidebook', output)
        import json
        manifest = json.loads((output / 'artifact-manifest.json').read_text())
        require(manifest['commit'] == commit, 'Guide source changed')
        manifest.pop('files')
    else:
        capture(root, kind, host, output)
        manifest = {'kind': kind, 'platform': host, 'commit': commit, 'version': metadata['version'], 'javaVersion': metadata['javaVersion']}
    for i in range(len(evidence['checks'])):
        target = output / 'verification' / (str(i) + '.log')
        target.parent.mkdir(exist_ok=True)
        target.write_bytes((logs / target.name).read_bytes())
    require(git(root, 'rev-parse', 'HEAD') == commit, 'Source changed during capture')
    seal_inputs(root, commit, allowed)
    write_inventory(output, {**manifest, 'execution': evidence})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT)
    parser.add_argument('--kind', choices=GATES, required=True)
    parser.add_argument('--platform', choices=HOSTS, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    verify(args.root, args.kind, args.platform, args.output.resolve())

if __name__ == '__main__':
    main()

"""Inspect source-only defaults, opt-in artifact gates and publication dependencies."""
import ast
from pathlib import Path
import re
import unittest
import yaml

ROOT = Path(__file__).resolve().parents[2]


def workflow(name):
    return yaml.load((ROOT / '.github/workflows' / name).read_text(), Loader=yaml.BaseLoader)


def enabled(condition=None, *, full=False, guide='skipped', cancelled=False):
    """Evaluate the small boolean/comparison subset used by the workflow gates."""
    if condition is None:
        return True  # Previous steps succeeded in these structural scenarios.
    source = condition.strip().removeprefix('${{').removesuffix('}}').strip()
    for original, name in [('inputs.full_artifacts', 'full'), ('needs.guide.result', 'guide'),
                           ('cancelled()', 'cancelled'), ('always()', 'true')]:
        source = source.replace(original, name)
    source = re.sub(r'!(?!=)', 'not ', source.replace('&&', ' and ').replace('||', ' or ')).strip()
    values = {'full': full, 'guide': guide, 'cancelled': cancelled, 'true': True, 'false': False}

    def read(node):
        if isinstance(node, ast.Constant): return node.value
        if isinstance(node, ast.Name): return values[node.id]
        if isinstance(node, ast.UnaryOp) and isinstance(node.op, ast.Not): return not read(node.operand)
        if isinstance(node, ast.BoolOp):
            return (all if isinstance(node.op, ast.And) else any)(read(n) for n in node.values)
        if isinstance(node, ast.Compare) and len(node.ops) == 1:
            left, right = read(node.left), read(node.comparators[0])
            if isinstance(node.ops[0], ast.Eq): return left == right
            if isinstance(node.ops[0], ast.NotEq): return left != right
        raise AssertionError('Unexpected gate expression: ' + ast.dump(node))
    return read(ast.parse(source, mode='eval').body)


def active_steps(job, *, full=False):
    return [s for s in job['steps'] if enabled(s.get('if'), full=full,
                                             guide='success' if full else 'skipped')]


class WorkflowGraphTests(unittest.TestCase):
    def test_every_publish_dependency_requires_success_at_same_commit(self):
        release = workflow('release.yml'); jobs = release['jobs']
        self.assertEqual(release['permissions'], {'contents': 'read'})
        self.assertEqual(release['on']['push']['tags'], ['v*'])
        self.assertEqual(release['on']['workflow_dispatch']['inputs']['tag']['required'], 'true')
        self.assertEqual(release['concurrency']['cancel-in-progress'], 'false')
        self.assertEqual(set(jobs['prepare']['needs']), {'resolve', 'verify'})
        self.assertEqual(set(jobs['publish']['needs']), {'resolve', 'verify', 'prepare'})
        self.assertEqual(jobs['verify']['needs'], 'resolve')
        self.assertEqual(jobs['verify']['with'], {'ref': '${{ needs.resolve.outputs.commit }}',
                                                 'full_artifacts': 'true'})
        self.assertNotIn('guide', jobs, 'The release must reuse the verification guide, not render twice')
        for name, job in jobs.items():
            self.assertNotIn('if', job, 'Do not override success-only publication dependencies')
            if name == 'publish': self.assertEqual(job['permissions'], {'contents': 'write'})
            else: self.assertNotIn('permissions', job)
            for step in job.get('steps', []):
                if step.get('uses', '').startswith('actions/checkout@'):
                    self.assertEqual(step['with']['persist-credentials'], 'false')
                    if name != 'resolve':
                        self.assertEqual(step['with']['ref'], '${{ needs.resolve.outputs.commit }}')

    def test_pr_receipt_is_lookup_only_and_bound_to_the_same_pr_and_base(self):
        jobs = workflow('verify.yml')['jobs']
        dev = jobs['development']
        steps = dev['steps']
        lookup = next(s for s in steps if s.get('id') == 'previous')
        publish = next(s for s in steps if s.get('uses') == 'actions/cache/save@v4')
        self.assertEqual(lookup['uses'], 'actions/cache/restore@v4')
        self.assertEqual(lookup['with']['lookup-only'], 'true')
        self.assertNotIn('restore-keys', lookup['with'])
        self.assertIn('synchronize', lookup['if'])
        for step in (lookup, publish):
            self.assertIn("github.event_name == 'pull_request'", step['if'])
            self.assertIn("env.SCOPE == 'auto'", step['if'])
            self.assertIn('!inputs.ref', step['if'])
        self.assertIn('success()', publish['if'])
        self.assertIn("steps.plan.outputs.split != 'true'", publish['if'])
        self.assertIn('pull_request', publish['if'])
        self.assertEqual(steps[-1], publish)
        self.assertEqual(lookup['with']['path'], publish['with']['path'])
        key = lookup['with']['key']
        self.assertEqual(publish['with']['key'], key.replace(
            'github.event.before', 'github.event.pull_request.head.sha'))
        for binding in ('runner.os', 'github.event.number', 'env.BASE', 'github.event.before',
                        'tools/workflow/development.py', '.github/workflows/verify.yml'):
            self.assertIn(binding, key)
        self.assertEqual([step['env']['PR_VERIFIED'] for step in steps if 'tools/workflow/development.py' in step.get('run', '')],
                         ['${{ steps.previous.outputs.cache-hit }}'] * 2)

        # A matrix child must never grant credit for its sibling's work.
        self.assertFalse(any(s.get('uses') == 'actions/cache/save@v4' for s in jobs['editions']['steps']))
        receipt = jobs['receipt']
        self.assertEqual(set(receipt['needs']), {'development', 'editions'})
        for gate in ('success()', "needs.editions.result == 'success'",
                     "github.event_name == 'pull_request'", '!inputs.ref'):
            self.assertIn(gate, receipt['if'])
        save = next(s for s in receipt['steps'] if s.get('uses') == 'actions/cache/save@v4')
        self.assertEqual(save['with'], publish['with'])

    def test_single_edition_runs_inline_without_release_artifacts(self):
        verify = workflow('verify.yml')
        jobs = verify['jobs']
        for event in ('workflow_call', 'workflow_dispatch'):
            option = verify['on'][event]['inputs']['full_artifacts']
            self.assertEqual((option['type'], option['default'], option['required']),
                             ('boolean', 'false', 'false'))
        self.assertIn('pull_request', verify['on'])
        self.assertEqual(verify['on']['push']['branches'], ['main'])
        self.assertEqual(verify['concurrency']['cancel-in-progress'], 'true')
        dev = jobs['development']
        self.assertNotIn('strategy', dev)
        self.assertEqual(dev['runs-on'], "${{ inputs.dev_os || 'ubuntu-latest' }}")
        self.assertEqual(verify['on']['workflow_dispatch']['inputs']['dev_os']['options'],
                         ['ubuntu-latest', 'macos-latest', 'windows-latest'])
        self.assertEqual(dev['outputs']['split'], '${{ steps.plan.outputs.split }}')
        plan = next(s for s in dev['steps'] if s.get('id') == 'plan')
        self.assertEqual(plan['run'], 'python tools/workflow/development.py plan')
        inline = next(s for s in dev['steps'] if s.get('run') == 'python tools/workflow/development.py run')
        self.assertEqual(inline['if'], "steps.plan.outputs.split != 'true'")
        self.assertFalse(any('artifact@' in s.get('uses', '') for s in dev['steps']))
        self.assertTrue(enabled(dev['if']))
        self.assertFalse(enabled(dev['if'], full=True))
        for name in ('bedrock', 'java', 'guide'):
            self.assertFalse(enabled(jobs[name]['if']))
            self.assertTrue(enabled(jobs[name]['if'], full=True, guide='success'))

    def test_mixed_editions_run_concurrently_and_cancel_the_peer_on_failure(self):
        jobs = workflow('verify.yml')['jobs']
        mixed = jobs['editions']
        self.assertEqual(mixed['needs'], 'development')
        self.assertIn("needs.development.outputs.split == 'true'", mixed['if'])
        self.assertEqual(mixed['runs-on'], 'ubuntu-latest')
        self.assertEqual(mixed['strategy']['matrix'], {'edition': ['bedrock', 'java']})
        self.assertEqual(mixed['strategy']['fail-fast'], 'true')
        self.assertNotIn('continue-on-error', mixed)
        self.assertNotIn('max-parallel', mixed['strategy'])
        self.assertEqual(jobs['development']['outputs']['verified'], '${{ steps.previous.outputs.cache-hit }}')
        self.assertEqual(mixed['env']['PR_VERIFIED'], '${{ needs.development.outputs.verified }}')
        checkout = next(s for s in mixed['steps'] if s.get('uses', '').startswith('actions/checkout@'))
        self.assertEqual(checkout['with'], jobs['development']['steps'][0]['with'])
        run = next(s for s in mixed['steps'] if '--edition' in s.get('run', ''))
        self.assertEqual(run['run'], 'python tools/workflow/development.py run --edition ${{ matrix.edition }}')
        self.assertNotIn('continue-on-error', run)

    def test_development_and_release_java_do_not_wait_for_the_guide(self):
        jobs = workflow('verify.yml')['jobs']
        for job, full in [('development', False), ('java', True)]:
            self.assertNotIn('needs', jobs[job])
            for result in ('skipped', 'success', 'failure', 'cancelled'):
                self.assertTrue(enabled(jobs[job]['if'], full=full, guide=result))

    def test_optional_guide_skip_failure_and_cancellation_propagate_correctly(self):
        jobs = workflow('verify.yml')['jobs']
        self.assertEqual(jobs['bedrock']['needs'], 'guide')
        for full in (False, True):
            self.assertEqual(enabled(jobs['guide']['if'], full=full), full)
            for result in ('skipped', 'success', 'failure', 'cancelled'):
                for cancelled in (False, True):
                    with self.subTest(full=full, result=result, cancelled=cancelled):
                        expected = full and not cancelled and result == 'success'
                        self.assertEqual(enabled(jobs['bedrock']['if'], full=full, guide=result,
                                                 cancelled=cancelled), expected)

    def test_full_mode_restores_same_run_guide_before_freshness_and_artifact_capture(self):
        jobs = workflow('verify.yml')['jobs']; guide = jobs['guide']
        self.assertEqual(guide['uses'], './.github/workflows/guidebook.yml')
        self.assertEqual(guide['with'], {'ref': '${{ inputs.ref || github.sha }}'})
        steps = active_steps(jobs['bedrock'], full=True)
        self.assertNotIn('npm run check:source', [s.get('run') for s in steps])
        downloads = [(i, s) for i, s in enumerate(steps)
                     if s.get('uses', '').startswith('actions/download-artifact@')]
        self.assertEqual(len(downloads), 1)
        download_index, download = downloads[0]
        self.assertEqual(download['with'], {'name': 'living-villages-guide', 'path': '.build-cache/ci/guide'})
        restore_index = next(i for i, s in enumerate(steps) if s.get('run') ==
                             'python3 tools/release/prepare.py restore-guide --artifact .build-cache/ci/guide')
        for command in ('python3 tools/release/execution.py --kind bedrock --platform ubuntu-latest --output .build-cache/ci/bedrock',):
            index = next(i for i, s in enumerate(steps) if s.get('run') == command)
            self.assertLess(download_index, restore_index)
            self.assertLess(restore_index, index)
        for step in steps[download_index:]: self.assertNotIn('continue-on-error', step)
        for job in (jobs['bedrock'], jobs['java']):
            for step in job['steps']:
                run = step.get('run', ''); name = step.get('with', {}).get('name', '')
                artifact = ('restore-guide' in run or 'execution.py --kind' in run or
                            run in ('npm run check', 'npm run package', 'bash tools/java/gradle.sh build') or
                            step.get('uses', '').startswith('actions/download-artifact@') or
                            name in ('bedrock-import', 'java-${{ matrix.os }}'))
                if artifact:
                    self.assertFalse(enabled(step.get('if'), full=False))
                    self.assertTrue(enabled(step.get('if'), full=True, guide='success'))
        native = active_steps(jobs['java'], full=True)
        self.assertTrue(any('execution.py --kind java' in s.get('run', '') for s in native))
        self.assertNotIn('bash tools/java/gradle.sh check', [s.get('run') for s in native])

    def test_only_successful_same_commit_java_binaries_are_release_inputs(self):
        verify = workflow('verify.yml')
        self.assertEqual(verify['permissions'], {'contents': 'read'})
        self.assertEqual(verify['on']['workflow_call']['inputs']['ref']['type'], 'string')
        self.assertEqual(verify['jobs']['java']['strategy']['matrix']['os'], ['ubuntu-latest', 'macos-latest'])
        for job in verify['jobs'].values():
            self.assertNotIn('continue-on-error', job)
            for step in job.get('steps', []):
                self.assertNotIn('continue-on-error', step)
                if step.get('uses', '').startswith('actions/checkout@'):
                    self.assertEqual(step['with']['ref'], '${{ inputs.ref || github.sha }}')
                    self.assertEqual(step['with']['persist-credentials'], 'false')
                if step.get('uses', '').startswith('actions/upload-artifact@'):
                    if step['with']['name'].startswith('java-test-reports-'):
                        self.assertEqual(step['if'], 'always()')
                        self.assertNotIn('.jar', step['with']['path'])
                    else:
                        self.assertEqual(step['if'], '${{ inputs.full_artifacts == true }}')
                        self.assertEqual(step['with']['if-no-files-found'], 'error')

    def test_python_fixture_cache_cannot_pollute_guide_source_fingerprints(self):
        bedrock = workflow('verify.yml')['jobs']['bedrock']
        self.assertEqual(bedrock['env']['PYTHONPYCACHEPREFIX'], '${{ github.workspace }}/.build-cache/ci/python')
        for step in bedrock['steps']:
            self.assertNotIn('PYTHONPYCACHEPREFIX', step.get('env', {}))


if __name__ == '__main__': unittest.main()

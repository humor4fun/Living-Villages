"""Parse the workflow graph and inspect permissions/commit binding, not text layout."""
from pathlib import Path
import unittest
import yaml

ROOT = Path(__file__).resolve().parents[2]

def workflow(name):
    return yaml.load((ROOT / '.github/workflows' / name).read_text(), Loader=yaml.BaseLoader)

class WorkflowGraphTests(unittest.TestCase):
    def test_every_publish_dependency_requires_success_at_same_commit(self):
        release = workflow('release.yml')
        jobs = release['jobs']
        self.assertEqual(release['permissions'], {'contents': 'read'})
        self.assertEqual(release['on']['push']['tags'], ['v*'])
        self.assertEqual(release['on']['workflow_dispatch']['inputs']['tag']['required'], 'true')
        self.assertEqual(release['concurrency']['cancel-in-progress'], 'false')
        self.assertEqual(set(jobs['prepare']['needs']), {'resolve', 'verify'})
        self.assertEqual(set(jobs['publish']['needs']), {'resolve', 'verify', 'prepare'})
        self.assertEqual(jobs['verify']['needs'], 'resolve')
        self.assertEqual(jobs['verify']['with']['ref'], '${{ needs.resolve.outputs.commit }}')
        # Verification includes the guide success gate; do not render a second
        # guide in parallel in the release workflow.
        self.assertNotIn('guide', jobs)
        for name, job in jobs.items():
            self.assertNotIn('if', job, 'Do not override success-only dependency gates')
            if name == 'publish': self.assertEqual(job['permissions'], {'contents': 'write'})
            else: self.assertNotIn('permissions', job)
            for step in job.get('steps', []):
                if step.get('uses', '').startswith('actions/checkout@'):
                    self.assertEqual(step['with']['persist-credentials'], 'false')
                    if name != 'resolve': self.assertEqual(step['with']['ref'], '${{ needs.resolve.outputs.commit }}')

    def test_only_successful_java_binaries_are_release_inputs(self):
        verify = workflow('verify.yml')
        self.assertEqual(verify['permissions'], {'contents': 'read'})
        self.assertEqual(verify['on']['workflow_call']['inputs']['ref']['type'], 'string')
        self.assertEqual(verify['jobs']['java']['strategy']['matrix']['os'], ['ubuntu-latest', 'macos-latest'])
        for job in verify['jobs'].values():
            for step in job.get('steps', []):
                if step.get('uses', '').startswith('actions/checkout@'):
                    self.assertEqual(step['with']['ref'], '${{ inputs.ref || github.sha }}')
                if step.get('uses', '').startswith('actions/upload-artifact@'):
                    name = step['with']['name']
                    if name.startswith('java-test-reports-'):
                        self.assertEqual(step['if'], 'always()')
                        self.assertNotIn('.jar', step['with']['path'])
                    else:
                        self.assertNotIn('if', step)
                        self.assertEqual(step['with']['if-no-files-found'], 'error')

    def test_fresh_checkout_restores_verified_same_run_guide_before_full_checks(self):
        verify = workflow('verify.yml')
        guide = verify['jobs']['guide']
        self.assertEqual(guide['uses'], './.github/workflows/guidebook.yml')
        self.assertEqual(guide['with'], {'ref': '${{ inputs.ref || github.sha }}'})
        self.assertNotIn('if', guide)
        bedrock = verify['jobs']['bedrock']
        self.assertEqual(bedrock['needs'], 'guide')
        self.assertNotIn('if', bedrock)
        steps = bedrock['steps']
        downloads = [(i, s) for i, s in enumerate(steps) if s.get('uses', '').startswith('actions/download-artifact@')]
        self.assertEqual(len(downloads), 1)
        download_index, download = downloads[0]
        self.assertEqual(download['with'], {'name': 'living-villages-guide', 'path': '.build-cache/ci/guide'})
        restore_index = next(i for i, s in enumerate(steps) if s.get('run') == 'python3 tools/release/prepare.py restore-guide --artifact .build-cache/ci/guide')
        for command in ('npm test', 'npm run check', 'npm run package'):
            index = next(i for i, s in enumerate(steps) if s.get('run') == command)
            self.assertLess(download_index, restore_index)
            self.assertLess(restore_index, index)
        for step in steps[download_index:]:
            self.assertNotIn('if', step)
            self.assertNotIn('continue-on-error', step)
        self.assertFalse(any('npm run guidebook' in s.get('run', '') for s in steps))

    def test_python_fixture_cache_cannot_pollute_guide_source_fingerprints(self):
        bedrock = workflow('verify.yml')['jobs']['bedrock']
        self.assertEqual(bedrock['env']['PYTHONPYCACHEPREFIX'], '${{ github.workspace }}/.build-cache/ci/python')
        for step in bedrock['steps']:
            self.assertNotIn('PYTHONPYCACHEPREFIX', step.get('env', {}))

if __name__ == '__main__': unittest.main()

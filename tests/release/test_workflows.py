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
        self.assertEqual(set(jobs['prepare']['needs']), {'resolve', 'verify', 'guide'})
        self.assertEqual(set(jobs['publish']['needs']), {'resolve', 'verify', 'guide', 'prepare'})
        for key in ('verify', 'guide'):
            self.assertEqual(jobs[key]['needs'], 'resolve')
            self.assertEqual(jobs[key]['with']['ref'], '${{ needs.resolve.outputs.commit }}')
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
            for step in job['steps']:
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

if __name__ == '__main__': unittest.main()

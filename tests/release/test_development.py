import os
import unittest
from unittest.mock import patch

from tools.workflow import development as dev


class DevelopmentChecks(unittest.TestCase):
    def test_edit_runs_only_the_changed_node_test(self):
        example = 'tests/guidebook-ci.test.js'
        self.assertEqual(dev.select([example, example]),
                         [['node', '--test', '--test-concurrency=1', example]])

    def test_java_source_runs_units_without_game_server(self):
        self.assertEqual(dev.select(['java/src/main/java/Service.java']), [dev.GRADLE + ['test']])
        self.assertEqual(dev.select(['tools/java/gradle.sh']), [dev.GRADLE + ['test']])
        self.assertEqual(dev.select([], 'native'), [dev.GRADLE + ['check']])

    def test_windows_native_check_uses_the_java_project_from_the_repo_root(self):
        with patch.dict(os.environ, {'SCOPE': 'native'}), \
                patch('sys.argv', ['development.py', 'run']), \
                patch('os.name', 'nt'), patch('subprocess.run') as run:
            dev.main()
            run.assert_called_once_with([r'.\java\gradlew.bat', '-p', 'java', 'check'],
                                        cwd=dev.ROOT, check=True)

    def test_missing_base_is_conservative_and_renames_cover_both_sides(self):
        for base in ['', '0' * 40, '--output=oops']:
            self.assertEqual(dev.changed_files(base), [])
        self.assertEqual(dev.select([]), [dev.SOURCE, dev.GRADLE + ['test']])
        with patch('subprocess.run') as git:
            git.return_value.returncode = 0
            git.return_value.stdout = b'tests/removed.test.js\0java/src/main/New.java\0'
            self.assertEqual(dev.select(dev.changed_files('a' * 40)), dev.select([]))
            self.assertIn('--no-renames', git.call_args.args[0])

    def test_single_unit_class_and_game_fixture_stay_targeted(self):
        unit = next((dev.ROOT / 'java/src/test/java').rglob('*Test.java'))
        class_name = '.'.join(unit.relative_to(dev.ROOT / 'java/src/test/java').with_suffix('').parts)
        only = [unit.relative_to(dev.ROOT).as_posix()]
        self.assertEqual(dev.select(only), [dev.GRADLE + ['test', '--tests', class_name]])
        self.assertEqual(dev.select(only + ['java/src/main/java/Worker.java']), [dev.GRADLE + ['test']])
        self.assertEqual(dev.select(['java/src/gametest/java/WorkerGameTests.java']),
                         [dev.GRADLE + ['gametestClasses']])

    def test_workflow_and_bedrock_avoid_gradle(self):
        self.assertEqual(dev.select(['.github/workflows/verify.yml']), [dev.WORKFLOW_TESTS])
        self.assertEqual(dev.select(['packs/behavior/scripts/job.js']), [dev.SOURCE])
        self.assertEqual(dev.select(['tests/release/test_workflows.py', 'java/build.gradle']),
                         [dev.WORKFLOW_TESTS, dev.GRADLE + ['test']])

    def test_failure_short_circuits_remaining_commands(self):
        with patch.dict(os.environ, {'SCOPE': 'auto', 'BASE': ''}), \
                patch('sys.argv', ['development.py', 'run']), \
                patch('subprocess.run', side_effect=dev.subprocess.CalledProcessError(2, dev.SOURCE)) as run:
            with self.assertRaises(dev.subprocess.CalledProcessError):
                dev.main()
            self.assertEqual(run.call_count, 1)

    def test_untrusted_scope_cannot_run_arbitrary_commands(self):
        with self.assertRaises(ValueError):
            dev.select([], 'source; echo injected')

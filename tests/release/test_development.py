import os
from pathlib import Path
import subprocess
import tempfile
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

    def test_only_mixed_ubuntu_checks_split(self):
        java = 'java/src/main/java/Service.java'
        source = 'packs/behavior/scripts/job.js'
        for paths, runner, expected in [
            ([java], 'Linux', 'false'),
            ([source], 'Linux', 'false'),
            (['tests/release/test_workflows.py', java], 'Linux', 'false'),
            (['tests/guidebook-ci.test.js', java], 'Linux', 'true'),
            ([source, java], 'Linux', 'true'),
            ([], 'Linux', 'true'),  # Missing base requires both suites.
            ([source, java], 'Windows', 'false'),
            ([source, java], 'macOS', 'false'),
        ]:
            with self.subTest(paths=paths, runner=runner), tempfile.TemporaryDirectory() as tmp:
                flags = Path(tmp) / 'flags'
                with patch.dict(os.environ, SCOPE='auto', RUNNER_OS=runner, GITHUB_OUTPUT=str(flags)), \
                        patch.object(dev, 'edit_paths', return_value=paths), \
                        patch('sys.argv', ['development.py', 'plan']):
                    dev.main()
                self.assertIn('split=' + expected, flags.read_text().splitlines())

    def test_split_runners_preserve_the_targeted_checks_without_duplication(self):
        unit = next((dev.ROOT / 'java/src/test/java').rglob('*Test.java'))
        paths = [unit.relative_to(dev.ROOT).as_posix(), 'tests/guidebook-ci.test.js',
                 'tests/release/test_workflows.py', 'packs/behavior/scripts/job.js']
        checks = dev.select(paths)
        self.assertIn('--tests', checks[-1])
        for edition, expected in [('bedrock', checks[:-1]), ('java', checks[-1:])]:
            with self.subTest(edition=edition), patch.dict(os.environ, SCOPE='auto', RUNNER_OS='Linux'), \
                    patch.object(dev, 'edit_paths', return_value=paths), \
                    patch('sys.argv', ['development.py', 'run', '--edition', edition]), \
                    patch('subprocess.run') as run:
                dev.main()
                self.assertEqual([call.args[0] for call in run.call_args_list], expected)
                self.assertTrue(all(call.kwargs['check'] for call in run.call_args_list))

    def test_wrong_edition_cannot_silently_pass_an_empty_selection(self):
        with self.assertRaises(ValueError):
            dev.edition_commands([dev.SOURCE], 'java')
        with self.assertRaises(ValueError):
            dev.edition_commands([dev.GRADLE + ['test']], 'bedrock')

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


class PriorPullRequestTests(unittest.TestCase):
    def test_only_a_checked_update_can_drop_unchanged_java_work(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(dev, 'ROOT', Path(tmp)):
            def git(*args):
                return subprocess.check_output(['git', *args], cwd=tmp, text=True).strip()

            def commit(subject):
                git('add', '.')
                git('commit', '-qm', subject)
                return git('rev-parse', 'HEAD')

            git('init', '-q', '-b', 'main')
            git('config', 'user.name', 'Verification fixture')
            git('config', 'user.email', 'test@example.invalid')
            (dev.ROOT / 'README.md').write_text('base')
            base = commit('base')
            git('checkout', '-qb', 'feature')
            (dev.ROOT / 'java').mkdir()
            (dev.ROOT / 'java/service.java').write_text('class Service {}')
            before = commit('Java changes already tested')
            (dev.ROOT / 'tests').mkdir()
            (dev.ROOT / 'tests/loot.test.js').write_text('assertion')
            commit('Add a focused script test')
            (dev.ROOT / 'README.md').write_text('new example')
            head = commit('Explain the test')
            git('checkout', '-q', 'main')
            git('merge', '--no-ff', '-qm', 'PR merge', head)
            delta = dev.edit_paths(base, head, before, 'true')
            self.assertEqual(delta, ['README.md', 'tests/loot.test.js'])
            self.assertEqual(dev.select(delta), [
                ['node', '--test', '--test-concurrency=1', 'tests/loot.test.js'],
            ])
            for previous, tip, hit in [(before, head, 'false'), (before, head, ''),
                                       (before, head, 'True'), ('-', head, 'true'),
                                       ('0' * 40, head, 'true'), ('a' * 40, head, 'true'),
                                       (head, head, 'true'), (before, before, 'true')]:
                with self.subTest(previous=previous, tip=tip, cache=hit):
                    self.assertIn(dev.GRADLE + ['test'], dev.select(
                        dev.edit_paths(base, tip, previous, hit)))
            # A stale event must select the supplied base, even when that base
            # happens to have the same files as the earlier PR tip.
            with patch.object(dev, 'changed_files', wraps=dev.changed_files) as full:
                dev.edit_paths(before, head, before, 'true')
                full.assert_called_once_with(before)
            with patch.object(dev, 'changed_files', return_value=[]) as files:
                self.assertEqual(dev.edit_paths(base, head, before, 'true'), [])
                self.assertEqual(files.call_args.args, (base,))
            git('checkout', '-q', 'feature')
            self.assertIn('java/service.java', dev.edit_paths(base, head, before, 'true'))
            # A very old pass must not prune checks even with a complete local
            # history. Hosted PR fetches deliberately have a bounded depth.
            for n in range(2):
                (dev.ROOT / 'README.md').write_text('another edit ' + str(n))
                tip = commit('More documentation')
            git('checkout', '-q', '--detach', base)
            git('merge', '--no-ff', '-qm', 'Updated PR merge', tip)
            self.assertIn('java/service.java', dev.edit_paths(base, tip, before, 'true'))

    def test_plan_and_execution_pick_the_same_affected_suite(self):
        scope = dict(BASE='1' * 40, PR_HEAD='2' * 40, PR_BEFORE='3' * 40,
                     PR_VERIFIED='true', SCOPE='auto')
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp) / 'flags'
            with patch.dict(os.environ, dict(scope, GITHUB_OUTPUT=str(output))), \
                    patch.object(dev, 'edit_paths', return_value=['tests/guidebook-ci.test.js']) as paths, \
                    patch.object(dev.subprocess, 'run') as run:
                for phase in ('plan', 'run'):
                    with patch.object(dev.sys, 'argv', ['development.py', phase]):
                        dev.main()
                self.assertEqual(paths.call_count, 2)
                paths.assert_called_with(scope['BASE'], scope['PR_HEAD'], scope['PR_BEFORE'], 'true')
                self.assertIn('java=false', output.read_text())
                run.assert_called_once_with(
                    ['node', '--test', '--test-concurrency=1', 'tests/guidebook-ci.test.js'],
                    cwd=dev.ROOT, check=True)

"""Pure actual-argv regressions: no child, runtime payload or SDK execution."""
import copy
import sys
import tempfile
from pathlib import Path
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import observe


class PreflightTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.files = {}
        for name in ('env', 'bash', 'node', 'gradle', 'controller.py', 'dependency.py', 'init.gradle'):
            p = self.root / name
            p.write_text('inert fixture ' + name)
            p.chmod(0o700)
            self.files[name] = str(p)
        self.dirs = {}
        for name in ('home', 'tmp', 'jdk', 'cache'):
            p = self.root / name
            p.mkdir()
            self.dirs[name] = str(p)
        env = dict(HOME=self.dirs['home'], TMPDIR=self.dirs['tmp'],
                   JAVA_HOME=self.dirs['jdk'], GRADLE_USER_HOME=self.dirs['cache'])
        argv = [self.files['env'], '-i', *[k + '=' + v for k, v in env.items()],
                self.files['bash'], self.files['gradle'], '-Djava.io.tmpdir=' + env['TMPDIR']]
        self.kw = dict(argv=argv, cwd=str(self.root), output=str(self.root / 'capture'),
            bindings={p: observe.digest(Path(p)) for p in self.files.values()}, node=self.files['node'],
            timeout=1, cleanup_timeout=1, rss_limit_mib=None, measure_rss=False,
            per_stream_limit_bytes=1000, total_limit_bytes=2000)
        self.contract = dict(argv=argv, environment=env,
            directories={'cwd': str(self.root), **env},
            files=[self.files['gradle'], self.files['init.gradle']],
            executables=[self.files[n] for n in ('env', 'bash', 'node')],
            empty_directories=['HOME', 'TMPDIR'])

    def test_positive_is_pure_and_does_not_reserve_output(self):
        with patch('subprocess.Popen', side_effect=AssertionError('payload execution')):
            self.assertEqual(observe.preflight(**self.kw, contract=self.contract)['status'], 'preflight_validated')
        self.assertFalse(Path(self.kw['output']).exists())

    def test_native_profile_path_cwd_preserves_actual_directory_contract(self):
        # native-profile.execute passes its configured project as a pathlib.Path.
        kw = copy.deepcopy(self.kw)
        kw['cwd'] = self.root
        with patch('subprocess.Popen', side_effect=AssertionError('payload execution')):
            self.assertEqual(observe.preflight(**kw, contract=self.contract)['status'],
                             'preflight_validated')
        self.assertFalse(Path(kw['output']).exists())

    def test_path_cwd_does_not_normalize_a_wrong_or_aliased_contract(self):
        for cwd in (Path(self.dirs['home']), str(self.root) + '/.'):
            kw = copy.deepcopy(self.kw)
            kw['cwd'] = cwd
            with self.subTest(cwd=cwd), self.assertRaisesRegex(ValueError, 'Working directory contract mismatch'):
                observe.preflight(**kw, contract=self.contract)
            self.assertFalse(Path(kw['output']).exists())

    def test_v8_wrong_tmp_directory_and_embedded_java_flags(self):
        for mutate in ('missing', 'embedded', 'java_opts', 'driver'):
            kw = copy.deepcopy(self.kw)
            if mutate == 'missing':
                kw['argv'][3] = 'TMPDIR=' + str(self.root / 'missing')
            elif mutate == 'embedded':
                kw['argv'][-1] = '-Djava.io.tmpdir=' + self.dirs['home']
            elif mutate == 'driver':
                kw['argv'].append('-Dorg.gradle.jvmargs=-Xmx64m -Djava.io.tmpdir=' + self.dirs['home'])
            else:
                kw['argv'].insert(2, 'JAVA_OPTS=-Xmx64m -Djava.io.tmpdir=' + self.dirs['home'])
            with self.subTest(mutate=mutate), self.assertRaises(ValueError):
                observe.preflight(**kw)

    def test_v9_actual_executable_node_and_nested_executable_are_required(self):
        for name in ('env', 'node', 'bash'):
            kw = copy.deepcopy(self.kw)
            del kw['bindings'][self.files[name]]
            with self.subTest(name=name), self.assertRaises(ValueError):
                observe.preflight(**kw)
        Path(self.files['env']).chmod(0o600)
        with self.assertRaisesRegex(ValueError, 'Nonexecutable'):
            observe.preflight(**self.kw)

    def test_stale_controller_dependency_fails_before_output(self):
        Path(self.files['dependency.py']).write_text('changed controller dependency')
        with self.assertRaisesRegex(ValueError, 'binding mismatch'):
            observe.preflight(**self.kw)
        self.assertFalse(Path(self.kw['output']).exists())

    def test_init_and_declared_actual_file_must_be_bound(self):
        kw = copy.deepcopy(self.kw)
        kw['argv'].extend(['--init-script', str(self.root / 'missing.gradle')])
        with self.assertRaisesRegex(ValueError, 'init script'):
            observe.preflight(**kw)
        kw = copy.deepcopy(self.kw)
        kw['argv'].append('--init-script=' + str(self.root / 'missing.gradle'))
        with self.assertRaisesRegex(ValueError, 'init script'):
            observe.preflight(**kw)
        kw = copy.deepcopy(self.kw)
        kw['argv'].append('-Dorg.gradle.java.installations.paths=' + self.dirs['home'])
        with self.assertRaisesRegex(ValueError, 'JAVA_HOME'):
            observe.preflight(**kw)
        contract = copy.deepcopy(self.contract)
        contract['files'].append(str(self.root / 'controller-missing.py'))
        with self.assertRaisesRegex(ValueError, 'declared actual file'):
            observe.preflight(**self.kw, contract=contract)

    def test_before_outputs_do_not_require_entire_evidence_parent_empty(self):
        (self.root / 'completed-before-guard').mkdir()
        observe.preflight(**self.kw, contract=self.contract)
        (Path(self.dirs['tmp']) / 'first-writer-output').write_text('owned mutation')
        with self.assertRaisesRegex(ValueError, 'First-writer'):
            observe.preflight(**self.kw, contract=self.contract)
        later = copy.deepcopy(self.contract)
        later['empty_directories'] = []
        observe.preflight(**self.kw, contract=later)
        Path(self.kw['output']).mkdir()
        observe.preflight(**self.kw, contract=later, prelaunch=False)
        with self.assertRaisesRegex(ValueError, 'output already exists'):
            observe.preflight(**self.kw, contract=later)


if __name__ == '__main__':
    unittest.main()

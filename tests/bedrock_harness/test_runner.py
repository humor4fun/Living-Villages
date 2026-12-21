"""Manager-admitted offline tests; no BDS, network, Gradle or npm invocation."""
import copy
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
from tools.bedrock import runner, supervisor
from tools.bedrock.protocol import EvidenceError, Protocol, structured_payload
from tools.bedrock.native_directories import prepare_native_directories, validate_native_directories
from tools.bedrock.native_output import inspect_native_output
from tools.bedrock.ns_exec import validate_network
from tools.bedrock.probe import load_probe

IDENTITY = {'probe_uuid':'fixture','source_head':'a'*40,'source_tree':'b'*40,
            'runtime_sha256':'c'*64,'declared_module':'2.9.0','stage':'smoke'}
FAKE = str(Path(__file__).with_name('fake_server.py').resolve())
VERSION = '1.26.71.1'
def row(kind, **extra):
    return '[LV26] '+json.dumps({**IDENTITY,'phase':'initial','tick':0,'kind':kind,**extra})
def parser(): return Protocol(IDENTITY,VERSION,['stable_import'],'initial')

class ParserTests(unittest.TestCase):
    def test_exact_cases_required(self):
        for lines in [[],[row('READY'),row('END',status='observed')],
                      [row('READY'),row('CASE_START',case='stable_import'),row('END',status='observed')],
                      [row('READY'),row('CASE_START',case='other')],
                      [row('READY'),row('CASE_START',case='stable_import'),row('CASE_START',case='stable_import')],
                      [row('CASE_START',case='stable_import')],
                      [row('READY'),row('OBS',case='other')]]:
            with self.subTest(lines=lines),self.assertRaises(EvidenceError):
                p=parser()
                for line in lines:p.line(line)
                p.complete()
    def test_identity_phase_ticks_and_json(self):
        for line in [row('READY',phase='restart'),row('READY',probe_uuid='wrong'),row('READY',tick=-1),
                     row('READY',tick=True),row('READY',tick=6001),'[LV26] {"kind":"READY","kind":"END"}',
                     '[LV26] {"tick":NaN}',row('READY',unsupported_required=True)]:
            with self.subTest(line=line),self.assertRaises(EvidenceError):parser().line(line)
    def test_initial_tick_requires_nonnegative_integer_without_coercion(self):
        for tick in [-2, -1, False, True, 0.0, '0', None]:
            with self.subTest(tick=tick):
                p=parser()
                with self.assertRaisesRegex(EvidenceError,'tick'):
                    p.line(row('READY',tick=tick))
                self.assertEqual(p.last_tick,-1)
                self.assertFalse(p.ready)
                self.assertEqual(p.records,[])
    def test_zero_and_same_tick_case_events_remain_valid(self):
        p=parser()
        p.line('Version: '+VERSION)
        p.line('[LV26-NET] '+json.dumps(dict(host_inode=1,net_inode=2,interfaces=['lo'],loopback_up=True)))
        for line in [row('READY'),row('CASE_START',case='stable_import'),
                     row('OBS',case='stable_import'),row('CASE_END',case='stable_import',status='observed'),
                     row('END',status='observed')]:p.line(line)
        p.complete()
        self.assertEqual([record['tick'] for record in p.records],[0]*5)
    def test_nonnegative_tick_still_cannot_move_backwards(self):
        p=parser()
        p.line(row('READY',tick=0))
        p.line(row('CASE_START',case='stable_import',tick=1))
        with self.assertRaisesRegex(EvidenceError,'tick'):
            p.line(row('OBS',case='stable_import',tick=0))
        self.assertEqual(p.last_tick,1)
        self.assertEqual(len(p.records),2)
    def test_wrapper_nul_and_native_error_guards(self):
        wrapper='[2026-12-17 02:02:37:786 WARN] [Scripting] '
        p=parser();p.line('\0'+wrapper+row('READY'));self.assertTrue(p.ready)
        for bad in ['\0'+row('READY'),'\0\0'+wrapper+row('READY'),'prefix'+row('READY'),
                    wrapper+row('READY')+'\0','[ERROR] '+row('READY'),row('READY',error='SyntaxError: failure')]:
            with self.subTest(bad=bad),self.assertRaises(EvidenceError):parser().line(bad)
    def test_restart_has_own_expected_cases(self):
        p=Protocol(IDENTITY,VERSION,['reload'],'restart')
        p.line(row('READY',phase='restart'))
        with self.assertRaises(EvidenceError):p.line(row('CASE_START',phase='restart',case='stable_import'))
    def test_complete_needs_native_boundary_and_version(self):
        p=parser()
        for line in [row('READY'),row('CASE_START',case='stable_import'),row('CASE_END',case='stable_import',status='observed'),row('END',status='observed')]:p.line(line)
        with self.assertRaises(EvidenceError):p.complete()
        with self.assertRaises(EvidenceError):p.line(row('READY'))
        with self.assertRaises(EvidenceError):parser().line('Version: 1.26.40.1')

class InputTests(unittest.TestCase):
    def test_paths_world_and_private_properties(self):
        for name in ['../old','/tmp/world','a//b','a/./b','a\\b','x\n']:
            with self.subTest(name=name),self.assertRaises(EvidenceError):runner.relative(name)
        for name in ['../user','a/b','', 'x'*65]:
            with self.assertRaises(EvidenceError):runner.output_path(name)
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);(root/'file').write_text('safe');(root/'link').symlink_to(root/'file')
            with self.assertRaises(EvidenceError):runner.inventory(root)
        props=(runner.TOOLS/'templates/server.properties').read_text()
        runner.validate_private_properties(props)
        for bad in [props+'online-mode=false\n',props.replace('server-ip=127.0.0.1','server-ip=0.0.0.0'),props.replace('enable-lan-visibility=false','enable-lan-visibility=true')]:
            with self.assertRaises(EvidenceError):runner.validate_private_properties(bad)
    def test_namespace_and_immutable_outputs(self):
        for host,current,interfaces in [(1,1,['lo']),(1,2,['lo','eth0'])]:
            with self.assertRaises(RuntimeError):validate_network(host,current,interfaces)
        with tempfile.TemporaryDirectory() as tmp:
            prepare_native_directories(tmp);validate_native_directories(tmp)
            (Path(tmp)/'minecraftpe'/'foreign').write_text('x')
            with self.assertRaises(EvidenceError):validate_native_directories(tmp)
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp)/'content_log.txt').symlink_to('/dev/null')
            # The typed output verifier must reject any reserved symlink.
            from tools.bedrock.native_output import NAMES
            name=next(iter(NAMES));(Path(tmp)/name).symlink_to('/dev/null')
            with self.assertRaises(EvidenceError):inspect_native_output(tmp)
    def test_probe_closure_is_pinned_and_finite(self):
        spec,closure=load_probe(runner.PROJECT,'tools/bedrock/smoke.json')
        self.assertEqual(spec['cases'],['stable_import','stackable_property_rejection','nonstackable_property_clone']);self.assertEqual(len(closure),2)
        base=copy.deepcopy(spec)
        for mutate in [lambda s:s.update(command='say arbitrary'),lambda s:s.update(cases=['a','a']),
                       lambda s:s.update(cases=['stable_import']),lambda s:s.update(max_ticks=0),lambda s:s['files'][0].update(target='../escape'),
                       lambda s:s['files'][0].update(sha256='0'*64),lambda s:s.update(restart_cases=['reload'])]:
            bad=copy.deepcopy(base);mutate(bad)
            with patch('tools.bedrock.probe.structured_payload',return_value=bad),self.assertRaises(EvidenceError):
                load_probe(runner.PROJECT,'tools/bedrock/smoke.json')

class OwnedFakeEngineTests(unittest.TestCase):
    def run_fake(self,mode,log_bytes=131072):
        with tempfile.TemporaryDirectory() as tmp:
            prepare_native_directories(tmp);log=Path(tmp)/'raw.log'
            result=supervisor.supervise([sys.executable,FAKE,mode],tmp,log,parser(),
                'scriptevent lv_probe:driver initial',dict(wall_seconds=1,rss_kib=128*1024,
                log_bytes=log_bytes,cpus=1,stop_seconds=.05,disk_bytes=4*1024*1024))
            raw=log.read_bytes()
            return result,raw
    def test_clean_exit_has_case_eof_and_cleanup_receipts(self):
        result,raw=self.run_fake('good')
        self.assertIsNone(result['error']);self.assertEqual(result['exit'],0)
        for field in ['clean_stop_waited','stdout_eof','owned_group_empty']:self.assertTrue(result[field])
        self.assertIn(b'CASE_END',raw)
    def test_missing_duplicate_wrong_phase_failure_truncation_and_timeout(self):
        for mode in ['no-ready','missing','duplicate','wrong-phase','server-error','truncated','overflow','failed-stop','orphan']:
            with self.subTest(mode=mode):
                result,raw=self.run_fake(mode)
                self.assertTrue(result['error']);self.assertFalse(result['clean_stop_waited'])
                self.assertIsNotNone(result['exit']);self.assertTrue(raw)
                self.assertTrue(result['owned_group_empty'])
    def test_overflow_preserves_chunk_that_caused_failure(self):
        result,raw=self.run_fake('overflow',512)
        self.assertIn('log limit',result['error']);self.assertGreater(len(raw),512)
    def test_no_saved_pid_control(self):
        class Exited:
            returncode=0
        with patch('os.killpg',side_effect=AssertionError('must not signal exited/recycled PID')):
            self.assertEqual(supervisor.stop_owned(Exited(),.01),'already-exited')


class RestartGuardTests(unittest.TestCase):
    def test_restart_rejects_changed_identity_and_incomplete_cleanup(self):
        plan={'identity':dict(IDENTITY),'engine_version':VERSION,'run':'/unused','world_name':'owned'}
        previous={'identity':dict(IDENTITY),'engine_version':VERSION,'exit':0,'error':None,
                  'clean_stop_waited':True,'stdout_eof':True,'owned_group_empty':True}
        for key,value in [('identity',{**IDENTITY,'source_head':'d'*40}),('engine_version','1.26.40.1'),
                          ('exit',1),('error','failed'),('clean_stop_waited',False),('stdout_eof',False),('owned_group_empty',False)]:
            bad={**previous,key:value}
            with self.subTest(key=key),self.assertRaisesRegex(EvidenceError,'positive initial'):
                runner.validate_restart(plan,bad)
    def test_restart_rejects_world_replacement_or_mutation(self):
        with tempfile.TemporaryDirectory() as tmp:
            world=Path(tmp)/'worlds/owned';world.mkdir(parents=True);(world/'db').write_text('checkpoint')
            plan={'identity':dict(IDENTITY),'engine_version':VERSION,'run':tmp,'world_name':'owned',
                  'world_directory':runner.world_identity(world)}
            previous={'identity':dict(IDENTITY),'engine_version':VERSION,'exit':0,'error':None,
                      'clean_stop_waited':True,'stdout_eof':True,'owned_group_empty':True,
                      'world_after_exit':runner.inventory(world)}
            (world/'db').write_text('changed')
            with self.assertRaisesRegex(EvidenceError,'whole owned world'):runner.validate_restart(plan,previous)
            (world/'db').write_text('checkpoint');world.rename(world.with_name('old'))
            world.mkdir();(world/'db').write_text('checkpoint')
            with self.assertRaises(EvidenceError):runner.validate_restart(plan,previous)

if __name__=='__main__':unittest.main()

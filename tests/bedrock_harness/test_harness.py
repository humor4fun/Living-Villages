import argparse
import copy
import errno
import json
import io
import hashlib
import os
import signal
import shutil
from pathlib import Path
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch

from tools.bedrock import runner
from tools.bedrock.ns_exec import validate_network
from tools.bedrock.protocol import EvidenceError, Protocol
from tools.bedrock.structure import empty_structure
from tools.bedrock.supervisor import supervise
from tools.bedrock import supervisor
from tools.bedrock import ns_exec
from tools.bedrock.layout_probe import LayoutProtocol, CHECKS
from tools.bedrock import layout_probe
from tools.bedrock.native_directories import TREE, prepare_native_directories, validate_native_directories
from tools.bedrock.native_output import NAME as NATIVE_OUTPUT, MAX_BYTES, inspect_native_output
from tools.bedrock.native_output import STATS_NAME, STATS_MAX_BYTES, POLICY, STATS_POLICY
from tools.bedrock import native_output

IDENTITY = {"probe_uuid": "fixture", "source_head": "a"*40, "runtime_sha256": "b"*64}
FAKE = str(Path(__file__).with_name("fake_server.py").resolve())
FIXTURES = Path(__file__).with_name('fixtures')
NATIVE_WARN = '[2026-12-17 02:02:37:786 WARN] [Scripting] '


class HarnessTests(unittest.TestCase):
    def captured_capacity_frame(self):
        line=(FIXTURES/'capacity56072-nul-case-start.bin').read_bytes()
        prefix=b'\x00[2026-12-17 03:49:53:146 WARN] [Scripting] [LV26] '
        self.assertTrue(line.startswith(prefix));self.assertEqual(len(line),441)
        self.assertEqual(hashlib.sha256(line).hexdigest(),'a4c9bfe65139cbf60e8f320df58cb26fcdcd9d39d02517e6f8d097b156b654a0')
        record=json.loads(line[len(prefix):]);identity={k:record[k] for k in ['probe_uuid','source_head','source_tree','runtime_sha256','declared_module','stage']}
        return line,record,identity

    def test_exact_binary_leading_nul_frame_after_captured_capacity_end(self):
        line,record,identity=self.captured_capacity_frame();prior=(FIXTURES/'capacity56072-capacity-end.bin').read_bytes()
        self.assertEqual(len(prior),6710);self.assertEqual(hashlib.sha256(prior).hexdigest(),'ad1481650e2e8e5a4cae4a0e605cbda17ac0c10ae83702ec51797a196380e889')
        p=Protocol(identity,'1.26.71.1',['capacity','native_vessel_staging'],'initial')
        for kind,extra in [('READY',{}),('CASE_START',{'case':'capacity'})]:
            p.line(NATIVE_WARN+'[LV26] '+json.dumps({**record,'kind':kind,**extra}))
        p.line(prior.decode('utf-8'));p.line(line.decode('utf-8'))
        self.assertEqual([r['kind'] for r in p.records],['READY','CASE_START','CASE_END','CASE_START'])
        self.assertEqual(p.records[-1]['case'],'native_vessel_staging')
        with self.assertRaises(EvidenceError):p.complete()  # No synthetic retrofit to a native pass.

    def test_nul_acceptance_is_only_one_leading_byte_on_exact_native_warn(self):
        line,record,identity=self.captured_capacity_frame()
        ready={**record,'kind':'READY'}
        valid=NATIVE_WARN+'[LV26] '+json.dumps(ready)
        p=Protocol(identity,'1.26.71.1',[],'initial');p.line('\0'+valid);self.assertTrue(p.ready)
        for bad in ['\0\0'+valid,valid+'\0',valid.replace('[Scripting]','[Scrip\0ting]'),
                    '\0'+valid+'\0','prefix\0'+valid,' \0'+valid,'\x01'+valid,
                    '\0[LV26] '+json.dumps(ready),'\0[Scripting][warning]-[LV26] '+json.dumps(ready),
                    '\0'+valid.replace('WARN','DEBUG'),'\0'+valid.replace(':786',':78'),
                    '\0'+valid+' trailing','\0'+valid.replace('"tick": 2','"tick": NaN'),
                    '\0'+valid.replace(identity['source_head'],'WRONG_TOKEN')]:
            with self.subTest(bad=bad),self.assertRaises(EvidenceError):Protocol(identity,'1.26.71.1',[],'initial').line(bad)
        for bad in ['\0'+valid.replace('WARN','ERROR'),'\0'+valid.replace('[Scripting]','[Scripting][error]'),
                    '\0\0'+valid.replace('WARN','FATAL')]:
            with self.subTest(error=bad),self.assertRaisesRegex(EvidenceError,'native loader/script error'):
                Protocol(identity,'1.26.71.1',[],'initial').line(bad)
        p=Protocol(identity,'1.26.71.1',['native_vessel_staging'],'initial')
        with self.assertRaises(EvidenceError):p.line(line.decode()) # State remains enforced before READY.

    def test_full_supervisor_capture_preserves_nul_bytes_and_rejects_bad_framing(self):
        line,_,identity=self.captured_capacity_frame();prior=(FIXTURES/'capacity56072-capacity-end.bin').read_bytes()
        for mode in ['captured-capacity-good','captured-capacity-double','captured-capacity-error']:
            with self.subTest(mode=mode),tempfile.TemporaryDirectory() as tmp:
                prepare_native_directories(tmp);log=Path(tmp)/'captured.log'
                result=supervise([sys.executable,FAKE,mode],tmp,log,
                    Protocol(identity,'1.26.71.1',['capacity','native_vessel_staging'],'initial'),'fixture_start',
                    {'wall_seconds':2,'rss_kib':128*1024,'log_bytes':128*1024,'cpus':1,'stop_seconds':.1})
                self.assertIsNotNone(result['exit']);self.assertIn(prior+b'\n',log.read_bytes())
                if mode=='captured-capacity-good':
                    self.assertIsNone(result['error']);self.assertTrue(result['clean_stop_waited']);self.assertEqual(result['exit'],0)
                    self.assertIn(line+b'\n',log.read_bytes());self.assertEqual(log.read_bytes().count(b'\0'),1)
                    self.assertEqual([r.get('case') for r in result['records'] if r['kind']=='CASE_START'],['capacity','native_vessel_staging'])
                else:
                    self.assertIsNotNone(result['error']);self.assertFalse(result['clean_stop_waited'])
                    self.assertIn('native loader/script error' if mode.endswith('error') else 'NUL framing',result['error'])
    def api_fixture(self,root):
        identity={**IDENTITY,'source_tree':'c'*40,'declared_module':'2.9.0','stage':'smoke'}
        original={'typeId':'minecraft:water_bucket','amount':1,'maxAmount':1,'weight':64,'nameTag':'fixture'}
        records=[{**identity,'phase':'initial','tick':0,'kind':kind,**extra} for kind,extra in [
            ('READY',{}),('CASE_START',{'case':'stable_import'}),
            ('CASE_END',{'case':'stable_import','status':'observed','observation':{'sample':original,'clone':original,
             'method':{'type':'function'},'consoleSourceEntityPresent':False}}),('END',{'status':'observed'})]]
        log=root/'actual-run/evidence/initial.log';log.parent.mkdir(parents=True)
        log.write_text('[LV26-NET] {"host_inode":1,"net_inode":2,"interfaces":["lo"],"loopback_up":true}\nVersion: 1.26.71.1\n'+''.join(NATIVE_WARN+'[LV26] '+json.dumps(r)+'\n' for r in records))
        result={'status':'OBSERVED_LINUX_BDS_ONLY','engine_version':'1.26.71.1','identity':identity,'postguards':{'source':True},
                'phases':[{'exit':0,'error':None,'clean_stop_waited':True,'records':records,'log_sha256':runner.digest(log)}]}
        evidence={'scope':'ACTUAL_LINUX_BDS_STABLE_2_9_IMPORT_AND_NATIVE_ITEM_CLONE_SMOKE_ONLY','actual_outer_exit':0,
                  'owned_waited':True,'actual_result':result,'archive':[{'path':str(log),'sha256':runner.digest(log)}]}
        path=root/'qualified.json';path.write_text(json.dumps(evidence));return path,evidence,log

    def test_pinned_prior_api_evidence_is_explicit_lineage_never_new_source_pass(self):
        with tempfile.TemporaryDirectory() as tmp:
            path,evidence,log=self.api_fixture(Path(tmp));pin=runner.digest(path)
            q=runner.qualified_api(path,pin,'1.26.71.1','b'*64)
            self.assertEqual(q['qualified_source_head'],'a'*40);self.assertTrue(q['new_source_requires_native_run'])
            self.assertFalse(q['minimum_engine_qualified'])
            for version,binary in [('1.26.40.1','b'*64),('1.26.71.1','c'*64)]:
                with self.assertRaises(EvidenceError):runner.qualified_api(path,pin,version,binary)
            with self.assertRaises(EvidenceError):runner.qualified_api(path,'f'*64,'1.26.71.1','b'*64)
            log.write_text(log.read_text()+'changed\n')
            with self.assertRaisesRegex(EvidenceError,'log changed'):runner.qualified_api(path,pin,'1.26.71.1','b'*64)

    def test_api_qualification_cannot_hide_failed_exit_guards_or_non_clone_evidence(self):
        for change in ['exit','guard','clone','scope']:
            with self.subTest(change=change),tempfile.TemporaryDirectory() as tmp:
                path,evidence,log=self.api_fixture(Path(tmp))
                if change=='exit':evidence['actual_result']['phases'][0]['exit']=3
                if change=='guard':evidence['actual_result']['postguards']['source']=False
                if change=='clone':evidence['actual_result']['phases'][0]['records'][2]['observation']['clone']={}
                if change=='scope':evidence['scope']='device/full-paid-service'
                path.write_text(json.dumps(evidence))
                with self.assertRaises(EvidenceError):runner.qualified_api(path,runner.digest(path),'1.26.71.1','b'*64)

    def test_capacity_and_ordinary_reload_preparation_bind_new_production_helpers_without_actor(self):
        for stage,cases,restart in [('capacity',['capacity','native_vessel_staging'],[]),('custody-reload',['native_custody_checkpoint'],['native_custody_reload'])]:
            with self.subTest(stage=stage),tempfile.TemporaryDirectory() as tmp:
                root=Path(tmp);engine,inv,_=self.fake_engine(root);run=root/'private'
                args=argparse.Namespace(attempt='offline',engine=str(engine),version='1.26.71.1',binary_sha=runner.digest(engine/'bedrock_server'),
                    readme_sha=runner.digest(engine/'bedrock_server_how_to.html'),archive=str(root/'fixture.zip'),archive_sha=runner.digest(root/'fixture.zip'),
                    inventory=str(inv),stage=stage,fixture=None,fixture_manifest=None,gametest_version=None,api_qualification='PINNED ROOT RECEIPT',api_qualification_sha='f'*64,capacity_qualification='fixture',capacity_qualification_sha='c'*64,capacity_independent='fixture',capacity_independent_sha='d'*64,capacity_log='fixture')
                with patch.object(runner,'source_binding',return_value={'head':'d'*40,'tree':'e'*40,'files':[]}),\
                     patch.object(runner,'qualified_api',return_value={'new_source_requires_native_run':True}),\
                     patch.object(runner,'qualified_capacity',return_value={'scope':'fixture capacity lineage'}),patch.object(runner,'output_path',return_value=run):
                    p=runner.prepare(args)
                self.assertEqual(p['cases'],cases);self.assertEqual(p['restart_cases'],restart)
                self.assertLessEqual(p['limits']['overall_alarm_seconds']+p['limits']['cleanup_reserve_seconds'],600)
                scripts=run/'behavior_packs/lv26_probe/scripts'
                for name in ['moat-vessels.js','moat-claims.js','moat-native-custody.js']:
                    self.assertEqual(runner.digest(scripts/name),runner.digest(runner.PROJECT/'packs/living_villages_bp/scripts'/name))
                self.assertEqual(json.loads((scripts.parent/'manifest.json').read_text())['dependencies'],[{'module_name':'@minecraft/server','version':'2.9.0'}])
                self.assertEqual(runner.digest(scripts/'fixture-area.js'),runner.digest(runner.TOOLS/'templates/fixture-area.js'))
                self.assertFalse(p['executed']);self.assertFalse((run/'worlds'/p['world_name']/'level.dat').exists())
    def capacity_fixture(self,root):
        identity={**IDENTITY,'source_tree':'c'*40,'declared_module':'2.9.0','stage':'capacity'}
        rows=[{**identity,'phase':'initial','tick':0,'kind':'READY'}]
        for case in ['capacity','native_vessel_staging']:
            rows.extend([{**identity,'phase':'initial','tick':1,'kind':'CASE_START','case':case},
                         {**identity,'phase':'initial','tick':1,'kind':'CASE_END','case':case,'status':'observed','observation':{'offline':'lineage fixture only'}}])
        rows.append({**identity,'phase':'initial','tick':2,'kind':'END','status':'observed'})
        log=root/'raw.log';log.write_text('[LV26-NET] {"host_inode":1,"net_inode":2,"interfaces":["lo"],"loopback_up":true}\nVersion: 1.26.71.1\n'+''.join(NATIVE_WARN+'[LV26] '+json.dumps(r)+'\n' for r in rows))
        guards={k:True for k in ['native_directories','source','layout','host_tools','runtime_directories','archive','engine_full_runtime','native_output']}
        q={'status':'QUALIFIED_CAPACITY_NATIVE_VESSEL_STAGING_ONLY','head':'a'*40,'plan_sha256':'f'*64,'actual_handle':1,
           'actual_outer_exit':0,'native_exit':0,'owned_wait':True,'clean_stop_waited':True,'postguards':guards,'capacity_observations':[r for r in rows if r['kind']=='CASE_END']}
        path=root/'q.json';path.write_text(json.dumps(q))
        audit={'status':'INDEPENDENT_QUALIFIED_CAPACITY_AND_PRIVATE_STAGING_ONLY','manager_qualification_sha256':runner.digest(path),
               'head':q['head'],'plan_sha256':q['plan_sha256'],'actual_handle':1,'actual_exit':0,'native_exit':0,'owned_waited':True,'clean_stop_waited':True,
               'raw_log_sha256':runner.digest(log),'raw_log_bytes':log.stat().st_size}
        independent=root/'audit.json';independent.write_text(json.dumps(audit));return path,independent,log,q,audit

    def test_capacity_lineage_pins_independent_review_raw_protocol_and_runtime(self):
        with tempfile.TemporaryDirectory() as tmp:
            path,audit,log,_,_=self.capacity_fixture(Path(tmp))
            args=[path,runner.digest(path),audit,runner.digest(audit),log,'1.26.71.1','b'*64]
            lineage=runner.qualified_capacity(*args)
            self.assertEqual(lineage['qualified_source_head'],'a'*40);self.assertFalse(lineage['reload_qualified']);self.assertFalse(lineage['paid_backend_qualified'])
            for index,value in [(1,'0'*64),(3,'0'*64),(5,'1.26.40.1'),(6,'0'*64)]:
                bad=args.copy();bad[index]=value
                with self.subTest(index=index),self.assertRaises(EvidenceError):runner.qualified_capacity(*bad)
            plan={'stage':'custody-reload','capacity_qualification':lineage,'engine_version':'1.26.71.1','binary_sha256':'b'*64}
            self.assertTrue(runner.capacity_lineage_unchanged(plan))
            log.write_text(log.read_text()+'changed')
            with self.assertRaisesRegex(EvidenceError,'raw evidence mismatch'):runner.capacity_lineage_unchanged(plan)
            with self.assertRaisesRegex(EvidenceError,'raw evidence mismatch'):runner.qualified_capacity(*args)
        with self.assertRaises(EvidenceError):runner.qualified_capacity(None,None,None,None,None,'1.26.71.1','b'*64)

    def test_capacity_lineage_cannot_hide_failed_guard_incomplete_records_or_foreign_observations(self):
        for change in ['wait','guard','scope','observation','audit','truncated']:
            with self.subTest(change=change),tempfile.TemporaryDirectory() as tmp:
                path,audit,log,q,a=self.capacity_fixture(Path(tmp))
                if change=='wait':q['clean_stop_waited']=False
                if change=='guard':q['postguards']['source']=False
                if change=='scope':q['status']='FULL_PAID_PASS'
                if change=='observation':q['capacity_observations'][0]['observation']={}
                if change=='audit':a['head']='different'
                if change=='truncated':
                    log.write_text(log.read_text().rsplit('\n',2)[0]+'\n');a['raw_log_sha256']=runner.digest(log);a['raw_log_bytes']=log.stat().st_size
                path.write_text(json.dumps(q));a['manager_qualification_sha256']=runner.digest(path);audit.write_text(json.dumps(a))
                with self.assertRaises(EvidenceError):runner.qualified_capacity(path,runner.digest(path),audit,runner.digest(audit),log,'1.26.71.1','b'*64)

    def test_restart_fixture_setup_never_recreates_persisted_ticking_area(self):
        # Executes the actual imported runtime helper with command/world mocks.
        import subprocess
        result=subprocess.run(['node','tests/bedrock_harness/fixture-area.test.mjs'],cwd=runner.PROJECT,
                              capture_output=True,text=True,timeout=10)
        self.assertEqual(result.returncode,0,result.stdout+result.stderr)
        self.assertIn('# tests 6',result.stdout);self.assertIn('# fail 0',result.stdout)
        stable=(runner.TOOLS/'templates/stable.js').read_text()
        self.assertIn("const fixtureArea=await load('initial');",stable)
        self.assertIn("async function custodyReload(){\n const fixtureArea=await load('restart');",stable)
        self.assertIn("async function resumed(){\n await load('restart');",stable)
        self.assertNotIn('tickingarea add',stable)

    def test_protocol_requires_identity_cases_and_terminal_without_assuming_observation_values(self):
        p = Protocol(IDENTITY,"1.26.71.1",["x"],"initial")
        def send(kind, **kw):
            p.line('[LV26] '+json.dumps({**IDENTITY,"phase":"initial","tick":1,"kind":kind,**kw}))
        p.line('[LV26-NET] {"host_inode":1,"net_inode":2,"interfaces":["lo"],"loopback_up":true}')
        p.line('Version: 1.26.71.1');send('READY');send('CASE_START',case='x')
        send('CASE_END',case='x',status='observed',observation={"accepted":False,"events":[]})
        send('END',status='observed');p.complete()
        with self.assertRaises(EvidenceError):send('OBS')

    def test_marker_rejections(self):
        for change in [{"source_head":"wrong"},{"tick":7000},{"unsupported_required":True},{"truncated":True}]:
            p=Protocol(IDENTITY,'1.26.71.1',['x'],'initial')
            with self.assertRaises(EvidenceError):p.line('[LV26] '+json.dumps({**IDENTITY,'phase':'initial','tick':0,'kind':'READY',**change}))
        with self.assertRaises(EvidenceError):Protocol(IDENTITY,'1.26.71.1',[],'initial').complete()
        for interfaces in [['lo','eth0'],['eth0']]:
            with self.assertRaises(RuntimeError):validate_network(1,2,interfaces)
        with self.assertRaises(RuntimeError):validate_network(1,1,['lo'])

    def test_captured_native_warn_ready_and_full_finite_protocol_sequence(self):
        line=(FIXTURES/'ready-warn-42613.txt').read_text().rstrip('\n')
        self.assertTrue(line.startswith(NATIVE_WARN+'[LV26] '))
        captured=json.loads(line[len(NATIVE_WARN+'[LV26] '):])
        identity={k:captured[k] for k in ['probe_uuid','source_head','source_tree','runtime_sha256','declared_module','stage']}
        p=Protocol(identity,'1.26.71.1',['stable_import'],'initial')
        p.line('[LV26-NET] {"host_inode":1,"net_inode":2,"interfaces":["lo"],"loopback_up":true}')
        p.line('Version: 1.26.71.1');p.line(line)
        for tick,kind in enumerate(['CASE_START','OBS','CASE_END','END'],1):
            p.line(NATIVE_WARN+'[LV26] '+json.dumps({**captured,'kind':kind,'tick':tick,'case':'stable_import','status':'observed'}))
        p.complete();self.assertEqual([x['kind'] for x in p.records],['READY','CASE_START','OBS','CASE_END','END'])

    def test_native_warn_rejects_unobserved_wrappers_errors_and_invalid_state_json(self):
        payload=json.dumps({**IDENTITY,'phase':'initial','tick':0,'kind':'READY'})
        wrappers=[NATIVE_WARN.replace('WARN','INFO'),NATIVE_WARN.replace('WARN','DEBUG'),NATIVE_WARN.replace('WARN','warn'),
                  NATIVE_WARN.replace(':786',':78'),NATIVE_WARN.replace(':786',':7860'),NATIVE_WARN.replace(':786','.786'),
                  NATIVE_WARN.replace(':786',''),NATIVE_WARN.replace('[Scripting]','[OtherModule]'),
                  NATIVE_WARN.replace('] [Scripting]',']  [Scripting]'),NATIVE_WARN+' ',
                  '[Scripting] ','arbitrary '+NATIVE_WARN]
        for wrapper in wrappers:
            with self.subTest(wrapper=wrapper),self.assertRaisesRegex(EvidenceError,'unqualified'):
                Protocol(IDENTITY,'1.26.71.1',[],'initial').line(wrapper+'[LV26] '+payload)
        for wrapper in [NATIVE_WARN.replace('WARN','ERROR'),NATIVE_WARN.replace('WARN','FATAL'),
                        NATIVE_WARN.replace('[Scripting]','[Scripting][error]')]:
            with self.subTest(error=wrapper),self.assertRaisesRegex(EvidenceError,'native loader/script error'):
                Protocol(IDENTITY,'1.26.71.1',[],'initial').line(wrapper+'[LV26] '+payload)
        for bad in [payload+' trailing',payload+payload,'{"tick":NaN}','{"tick":Infinity}',
                    '{"kind":"READY","kind":"END"}','not json']:
            with self.subTest(json=bad),self.assertRaises(EvidenceError):
                Protocol(IDENTITY,'1.26.71.1',[],'initial').line(NATIVE_WARN+'[LV26] '+bad)
        for change in [{'source_head':'wrong'},{'tick':float('nan')},{'kind':'CASE_END','case':'x','status':'observed'},
                       {'kind':'END','status':'observed'},{'kind':'OBS'}]:
            row={**IDENTITY,'phase':'initial','tick':0,'kind':'READY',**change}
            with self.subTest(change=change),self.assertRaises(EvidenceError):
                Protocol(IDENTITY,'1.26.71.1',['x'],'initial').line(NATIVE_WARN+'[LV26] '+json.dumps(row))
        p=Protocol(IDENTITY,'1.26.71.1',[],'initial');p.line(NATIVE_WARN+'[LV26] '+payload)
        with self.assertRaises(EvidenceError):p.line(NATIVE_WARN+'[LV26] '+payload)
        p=Protocol(IDENTITY,'1.26.71.1',['x'],'initial')
        def send(kind,**extra):p.line(NATIVE_WARN+'[LV26] '+json.dumps({**IDENTITY,'phase':'initial','tick':0,'kind':kind,**extra}))
        send('READY');send('CASE_START',case='x')
        with self.assertRaises(EvidenceError):send('CASE_END',case='x',status='failed')
        send('CASE_END',case='x',status='observed')
        with self.assertRaises(EvidenceError):send('END',status='failed')
        send('END',status='observed')
        with self.assertRaises(EvidenceError):send('OBS')

    def test_private_loopback_already_up_is_query_only_and_reports_actual_flags(self):
        from types import SimpleNamespace
        response=struct.pack('16sH14s',b'lo',73,b'')
        with patch.object(ns_exec.os,'stat',return_value=SimpleNamespace(st_ino=2)),\
             patch.object(ns_exec.socket,'if_nameindex',return_value=[(1,'lo')]),\
             patch.object(ns_exec.socket,'socket') as channel,\
             patch.object(ns_exec.fcntl,'ioctl',return_value=response) as ioctl:
            channel.return_value.__enter__.return_value.fileno.return_value=17
            observed=ns_exec.verify_private_loopback(1)
            self.assertEqual(observed['flags_decimal'],73);self.assertEqual(observed['flags_hex'],'0x49')
            self.assertEqual(observed['stage'],'SIOCGIFFLAGS_REQUIRE_UP');self.assertTrue(observed['loopback_up'])
            self.assertFalse(observed['set_ioctl_called'])
            ioctl.assert_called_once_with(17,0x8913,struct.pack('16sH14s',b'lo',0,b''))

    def test_private_loopback_down_denied_and_unexpected_queries_fail_without_set(self):
        from types import SimpleNamespace
        for response in [struct.pack('16sH14s',b'lo',72,b''),PermissionError(errno.EPERM,'denied'),
                         OSError(errno.EIO,'IO fault'),b'truncated',42,struct.pack('16sH14s',b'eth0',73,b'')]:
            with self.subTest(response=response),patch.object(ns_exec.os,'stat',return_value=SimpleNamespace(st_ino=2)),\
                 patch.object(ns_exec.socket,'if_nameindex',return_value=[(1,'lo')]),\
                 patch.object(ns_exec.socket,'socket'),patch.object(ns_exec.fcntl,'ioctl') as ioctl:
                if isinstance(response,Exception):ioctl.side_effect=response
                else:ioctl.return_value=response
                with self.assertRaisesRegex(RuntimeError,'stage=SIOCGIFFLAGS_REQUIRE_UP'):ns_exec.verify_private_loopback(1)
                self.assertEqual(ioctl.call_count,1);self.assertEqual(ioctl.call_args.args[1],0x8913)
        for inode,interfaces in [(1,[(1,'lo')]),(2,[(1,'lo'),(2,'eth0')])]:
            with patch.object(ns_exec.os,'stat',return_value=SimpleNamespace(st_ino=inode)),\
                 patch.object(ns_exec.socket,'if_nameindex',return_value=interfaces),patch.object(ns_exec.fcntl,'ioctl') as ioctl:
                with self.assertRaises(RuntimeError):ns_exec.verify_private_loopback(1)
                ioctl.assert_not_called()

    def test_native_errors_precede_even_valid_ready_case_end_and_namespace_markers(self):
        def row(kind, **extra):
            return '[LV26] '+json.dumps({**IDENTITY,'phase':'initial','tick':1,'kind':kind,**extra})
        sequence=[row('READY'),row('CASE_START',case='x'),row('CASE_END',case='x',status='observed'),row('END',status='observed')]
        for index,marker in enumerate(sequence):
            for error in ['[Scripting][error] ', '[Scripting][fatal]-', '[ERROR] ',
                          '[2026-12-17 01:02:03:004 ERROR] ', 'Unhandled rejection: ', 'SyntaxError: ']:
                with self.subTest(marker=index,error=error):
                    p=Protocol(IDENTITY,'1.26.71.1',['x'],'initial')
                    for prior in sequence[:index]:p.line(prior)
                    with self.assertRaisesRegex(EvidenceError,'native loader/script error'):p.line(error+marker)
                    self.assertEqual(len(p.records),index)
        p=Protocol(IDENTITY,'1.26.71.1',[],'initial')
        with self.assertRaisesRegex(EvidenceError,'native loader/script error'):
            p.line('[Scripting][error] [LV26-NET] {"host_inode":1,"net_inode":2,"interfaces":["lo"],"loopback_up":true}')
        self.assertFalse(p.isolated)

    def test_only_pinned_wrappers_and_single_json_objects_are_accepted(self):
        row=json.dumps({**IDENTITY,'phase':'initial','tick':1,'kind':'READY'})
        for wrapper in ['', '[Scripting][warning]-', '[2026-12-17 01:02:03:004 INFO] [Scripting][warning]-']:
            p=Protocol(IDENTITY,'1.26.71.1',[],'initial');p.line(wrapper+'[LV26] '+row);self.assertTrue(p.ready)
        for wrapper in ['spoof ', '[Scripting][warning] ', '[INFO] ', 'chat: ',
                        '[2026-12-17 01:02:03 INFO] [Scripting][warning]-']:
            with self.subTest(wrapper=wrapper),self.assertRaisesRegex(EvidenceError,'unqualified'):
                Protocol(IDENTITY,'1.26.71.1',[],'initial').line(wrapper+'[LV26] '+row)
        for payload in [row+' trailing',row+row,'[]','{"kind":"READY","kind":"END"}','{"tick":NaN}']:
            with self.subTest(payload=payload),self.assertRaises(EvidenceError):
                Protocol(IDENTITY,'1.26.71.1',[],'initial').line('[LV26] '+payload)
        with self.assertRaisesRegex(EvidenceError,'unqualified namespace'):
            Protocol(IDENTITY,'1.26.71.1',[],'initial').line('spoof [LV26-NET] {}')

    def test_owned_rss_denial_errors_and_disappearance_are_distinct(self):
        entry=Path('/proc/424242')
        # Membership is established before each injected status read failure.
        stat='424242 (owned worker) S 1 424242 0 0'
        for failure in [PermissionError(errno.EACCES,'denied'),OSError(errno.EIO,'IO fault'),
                        FileNotFoundError(errno.ENOENT,'gone'),ProcessLookupError(errno.ESRCH,'gone')]:
            def read(path,*args,**kwargs):
                if path.name=='stat':return stat
                raise failure
            with self.subTest(errno=failure.errno),patch.object(Path,'iterdir',return_value=iter([entry])),patch.object(Path,'read_text',read):
                if failure.errno in (errno.ENOENT,errno.ESRCH):self.assertEqual(supervisor.process_rss_kib(424242),0)
                else:
                    with self.assertRaisesRegex(EvidenceError,'cannot read process RSS'):supervisor.process_rss_kib(424242)
        for status in ['Name: owned\n','VmRSS: nonsense kB\n','VmRSS: 12 bytes\n','VmRSS: 12 kB\nVmRSS: 12 kB\n']:
            def read(path,*args,**kwargs):return stat if path.name=='stat' else status
            with self.subTest(status=status),patch.object(Path,'iterdir',return_value=iter([entry])),patch.object(Path,'read_text',read):
                with self.assertRaises(EvidenceError):supervisor.process_rss_kib(424242)

    def test_rss_accounting_failure_cleans_up_owned_popen(self):
        with tempfile.TemporaryDirectory() as tmp,patch.object(supervisor,'process_rss_kib',side_effect=EvidenceError('confirmed owned RSS denied')):
            prepare_native_directories(tmp)
            r=supervise([sys.executable,FAKE,'sleep'],tmp,Path(tmp)/'denied.log',
                Protocol(IDENTITY,'1.26.71.1',['fixture'],'initial'),'fixture_start',
                {'wall_seconds':2,'rss_kib':128*1024,'log_bytes':128*1024,'cpus':1,'stop_seconds':.1})
            self.assertIn('confirmed owned RSS denied',r['error']);self.assertIsNotNone(r['exit'])
            self.assertFalse(r['clean_stop_waited'])

    def test_owned_fake_process_normal_stop_and_fail_closed_limits(self):
        # Every fixture is an explicitly started small Python Popen. Never calls
        # bwrap, BDS, a host socket, a saved PID, or any real world/cache.
        with tempfile.TemporaryDirectory() as tmp:
            prepare_native_directories(tmp)
            for mode in ['good','version','network','loader','mixederror','spoofwrapper','missing','unsupported','truncated','flood','sleep','rss','exit']:
                with self.subTest(mode=mode):
                    limits={'wall_seconds':.6 if mode=='sleep' else 2,'rss_kib':24000 if mode=='rss' else 128*1024,
                            'log_bytes':1024 if mode=='flood' else 128*1024,'cpus':1,'stop_seconds':.1}
                    p=Protocol(IDENTITY,'1.26.71.1',['fixture'],'initial')
                    r=supervise([sys.executable,FAKE,mode],tmp,Path(tmp)/(mode+'.log'),p,'fixture_start',limits)
                    self.assertEqual(r['error'] is None,mode=='good',r)
                    if mode=='good':self.assertTrue(r['clean_stop_waited']);self.assertEqual(r['exit'],0)
                    else:
                        self.assertIsNotNone(r['exit'])  # child/group reaped, including SIGKILL fixture
                        if mode=='mixederror':self.assertIn('native loader/script error',r['error'])
                        if mode=='spoofwrapper':self.assertIn('unqualified script marker wrapper',r['error'])

    def fake_engine(self, root):
        engine=root/'engine';engine.mkdir();(engine/'behavior_packs').mkdir();(engine/'behavior_packs/vanilla').mkdir()
        (engine/'bedrock_server').write_text('OFFLINE FIXTURE NEVER EXECUTED')
        (engine/'bedrock_server_how_to.html').write_text('Fixture README')
        (engine/'server.properties').write_text('server-ip=\nserver-udp-ports=\nenable-lan-visibility=true\ncontent-log-console-output-enabled=false\n')
        (engine/'definitions').mkdir();(engine/'definitions/tiny.json').write_text('{}')
        archive=root/'fixture.zip';archive.write_bytes(b'OFFLINE ARCHIVE FIXTURE NEVER EXECUTED')
        rows=runner.inventory(engine);inv=root/'inventory.json';inv.write_text(json.dumps({'files':rows,'archive_sha256':runner.digest(archive)}))
        return engine,inv,rows

    def test_interruption_unwinds_through_owned_child_cleanup(self):
        def interrupted(number, frame):
            raise EvidenceError('offline fixture alarm')
        previous=signal.signal(signal.SIGALRM,interrupted)
        try:
            with tempfile.TemporaryDirectory() as tmp:
                prepare_native_directories(tmp)
                signal.setitimer(signal.ITIMER_REAL,.1)
                result=supervise([sys.executable,FAKE,'sleep'],tmp,Path(tmp)/'interrupted.log',
                    Protocol(IDENTITY,'1.26.71.1',['fixture'],'initial'),'fixture_start',
                    {'wall_seconds':2,'rss_kib':128*1024,'log_bytes':128*1024,'cpus':1,'stop_seconds':.1})
                self.assertIn('offline fixture alarm',result['error'])
                self.assertIsNotNone(result['exit'])
        finally:
            signal.setitimer(signal.ITIMER_REAL,0)
            signal.signal(signal.SIGALRM,previous)

    def test_private_prepare_has_stable_console_actor_and_never_executes_binary(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);engine,inv,rows=self.fake_engine(root);run=root/'private'
            args=argparse.Namespace(attempt='offline',engine=str(engine),version='1.26.71.1',binary_sha=runner.digest(engine/'bedrock_server'),
                 readme_sha=runner.digest(engine/'bedrock_server_how_to.html'),archive=str(root/'fixture.zip'),archive_sha=runner.digest(root/'fixture.zip'),inventory=str(inv),stage='smoke',fixture=None,fixture_manifest=None,gametest_version=None)
            binding={'head':'a'*40,'tree':'b'*40,'files':[]}
            with patch.object(runner,'source_binding',return_value=binding),patch.object(runner,'output_path',return_value=run):
                p=runner.prepare(args)
                self.assertFalse(p['executed']);self.assertEqual(p['cases'],['stable_import'])
                self.assertEqual(p['limits']['overall_alarm_seconds']+p['limits']['cleanup_reserve_seconds'],120)
                self.assertEqual(p['limits']['stop_seconds']*3,p['limits']['cleanup_reserve_seconds'])
                self.assertEqual(p['limits']['rss_kib'],4*1024*1024);self.assertEqual(p['limits']['cpus'],2)
                self.assertEqual(p['archive_sha256'],runner.digest(root/'fixture.zip'))
                self.assertEqual(p['native_argv'],runner.execution_argv(p))
                self.assertTrue((run/'engine').is_dir());self.assertEqual(list((run/'engine').iterdir()),[])
                argv=p['native_argv'];bind=argv.index('--bind');ro=argv.index('--ro-bind',argv.index('--ro-bind')+1)
                self.assertLess(bind,ro);self.assertEqual(argv[bind:bind+3],['--bind',str(run),'/run'])
                self.assertEqual(argv[ro:ro+3],['--ro-bind',str(engine),'/run/engine'])
                self.assertNotIn('/engine',argv)
                self.assertEqual(os.readlink(run/'bedrock_server'),'/run/engine/bedrock_server')
                self.assertEqual(os.readlink(run/'behavior_packs/vanilla'),'/run/engine/behavior_packs/vanilla')

                self.assertEqual(p['identity']['max_ticks'],1200)

                self.assertEqual(p['layout_sha256'],runner.layout_hash(run))
                manifest=json.loads((run/'behavior_packs/lv26_probe/manifest.json').read_text())
                self.assertEqual(manifest['dependencies'],[{'module_name':'@minecraft/server','version':'2.9.0'}])
                props=(run/'server.properties').read_text();self.assertIn('enable-lan-visibility=false',props)
                self.assertEqual(runner.validate_private_properties(props)['online-mode'],'false')
                self.assertEqual(runner.validate_private_properties(props)['allow-list'],'false')
                self.assertEqual(p['native_directory_policy'],TREE)
                self.assertEqual(p['native_directories'],validate_native_directories(run))
                self.assertEqual(len(p['native_directories']),8)
                self.assertIn('content-log-file-enabled=false',props);self.assertIn('content-log-console-output-enabled=true',props)
                self.assertEqual(json.loads((run/'allowlist.json').read_text()),[])
                self.assertEqual(inspect_native_output(run,require_absent=True),[])
                self.assertEqual(p['native_output_policy'],[POLICY,STATS_POLICY])
                self.assertIn('server-udp-ports=39127-39128',props);self.assertNotIn('server-portv6',props)
                self.assertFalse((run/'worlds'/p['world_name']/'level.dat').exists())
                # A correct-looking admission cannot authorize changed world
                # bytes. Guard fires before any process/native engine launch.
                grant=root/'grant.json';plan_sha=runner.digest(run/'plan.json')
                grant.write_text(json.dumps({'authority':'manager','grant':'OFFLINE-FIXTURE-ONLY','plan_sha256':plan_sha}))
                (run/'worlds'/p['world_name']/'changed.dat').write_bytes(b'changed after preparation')
                execute=argparse.Namespace(attempt='offline',plan_sha=plan_sha,admission=str(grant))
                with patch.object(runner,'supervise',side_effect=AssertionError('must not launch')):
                    with self.assertRaisesRegex(EvidenceError,'initial private world'):runner.execute(execute)
                with self.assertRaises(EvidenceError):runner.prepare(args)
                args.stage='gametest';args.attempt='unknown-binding'
                with patch.object(runner,'output_path',return_value=root/'second-private'):
                    with self.assertRaisesRegex(EvidenceError,'exact module'):runner.prepare(args)
            self.assertEqual(rows,runner.inventory(engine))

    def test_paths_inventory_mutation_and_no_host_fallback(self):
        for path in ['../world','/world','a/../world','a\\world','a//world','a\nworld']:
            with self.assertRaises(EvidenceError):runner.relative(path)
        for name in ['../other','a/b','bad\nname']:
            with self.assertRaises(EvidenceError):runner.output_path(name)
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);engine,_,rows=self.fake_engine(root)
            pins=[runner.digest(engine/'bedrock_server'),runner.digest(engine/'bedrock_server_how_to.html')]
            runner.verify_engine(engine,{'files':rows},*pins)
            (engine/'definitions/tiny.json').write_text('{"changed":true}')
            with self.assertRaises(EvidenceError):runner.verify_engine(engine,{'files':rows},*pins)
            link=root/'linked';link.symlink_to(engine,target_is_directory=True)
            with self.assertRaises(EvidenceError):runner.plain(link,True)
            with patch.object(runner.shutil,'which',return_value=None):
                with self.assertRaisesRegex(EvidenceError,'no host-network'):runner.execution_argv({})

    def test_structure_is_owned_little_endian_nbt_and_bounded(self):
        raw=empty_structure();self.assertEqual(raw[:3],b'\x0a\x00\x00')
        self.assertLess(len(raw),70000);self.assertIn(struct.pack('<i',8192),raw)
        self.assertIn(b'block_indices',raw);self.assertIn(b'structure_world_origin',raw)

    def test_private_configuration_cannot_override_offline_or_console_guards(self):
        text=(runner.TOOLS/'templates/server.properties').read_text()
        runner.validate_private_properties(text)
        for modified in [text+'\nonline-mode=true\n',text.replace('online-mode=false','online-mode=true'),
                         text.replace('content-log-file-enabled=false','content-log-file-enabled=true'),
                         text.replace('content-log-console-output-enabled=true','content-log-console-output-enabled=false'),
                         text.replace('allow-list=false','allow-list=true'),text.replace('enable-lan-visibility=false','enable-lan-visibility=true')]:
            with self.subTest(config=modified),self.assertRaises(EvidenceError):runner.validate_private_properties(modified)

    def test_only_exact_typed_native_log_is_mutable_and_other_layout_changes_fail(self):
        with tempfile.TemporaryDirectory() as tmp:
            run=Path(tmp);prepare_native_directories(run);(run/'server.properties').write_text('immutable input')
            before=runner.layout_hash(run);self.assertEqual(inspect_native_output(run,require_absent=True),[])
            log=run/NATIVE_OUTPUT;log.write_bytes(b'native fixture output')
            self.assertEqual(runner.layout_hash(run),before)
            captured=inspect_native_output(run,capture=True)[0]
            self.assertEqual(captured['bytes'],21);self.assertEqual(captured['sha256'],runner.digest(log))
            with self.assertRaisesRegex(EvidenceError,'must be absent'):inspect_native_output(run,require_absent=True)
            for rel in ['Other.txt','nested/Dedicated_Server.txt','logs/ContentLog.txt']:
                path=run/rel;path.parent.mkdir(parents=True,exist_ok=True);path.write_text('unexpected')
                self.assertNotEqual(runner.layout_hash(run),before);path.unlink()
                if path.parent!=run:path.parent.rmdir()
                self.assertEqual(runner.layout_hash(run),before)
            (run/'server.properties').write_text('changed input');self.assertNotEqual(runner.layout_hash(run),before)
        for kind in ['symlink','directory','hardlink','oversize']:
            with self.subTest(kind=kind),tempfile.TemporaryDirectory() as tmp:
                run=Path(tmp);prepare_native_directories(run);log=run/NATIVE_OUTPUT
                if kind=='symlink':log.symlink_to('missing')
                if kind=='directory':log.mkdir()
                if kind=='hardlink':
                    (run/'foreign').write_text('preserve');os.link(run/'foreign',log)
                if kind=='oversize':
                    with log.open('wb') as stream:stream.truncate(MAX_BYTES+1)
                with self.assertRaises(EvidenceError):inspect_native_output(run,capture=True)
                with self.assertRaises(EvidenceError):runner.layout_hash(run)

    def test_fake_native_output_service_errors_and_output_limits_reap_owned_process(self):
        for mode in ['native-output','native-service-error','native-oversize','native-symlink','native-directory','native-hardlink','native-allowlist-error','native-empty-tree']:
            with self.subTest(mode=mode),tempfile.TemporaryDirectory() as tmp:
                prepare_native_directories(tmp)
                result=supervise([sys.executable,FAKE,mode],tmp,Path(tmp)/'console.log',
                    Protocol(IDENTITY,'1.26.71.1',['fixture'],'initial'),'fixture_start',
                    {'wall_seconds':2,'rss_kib':128*1024,'log_bytes':128*1024,'cpus':1,'stop_seconds':.1})
                self.assertIsNotNone(result['exit'])
                if mode in ['native-output','native-empty-tree']:
                    self.assertIsNone(result['error']);self.assertTrue(result['clean_stop_waited'])
                    self.assertEqual(result['native_outputs'][0]['sha256'],runner.digest(Path(tmp)/NATIVE_OUTPUT))
                else:
                    self.assertIsNotNone(result['error']);self.assertFalse(result['clean_stop_waited'])
                if mode in ['native-service-error','native-allowlist-error']:
                    self.assertIn('native loader/script error',result['error']);self.assertEqual(result['records'],[])
                    self.assertTrue(result['native_outputs'])  # Allowed output never suppresses ERROR.
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp)/NATIVE_OUTPUT).write_text('preexisting pretend native log')
            with patch.object(supervisor.subprocess,'Popen',side_effect=AssertionError('must not launch')):
                with self.assertRaisesRegex(EvidenceError,'must be absent'):
                    supervise([sys.executable,FAKE,'good'],tmp,Path(tmp)/'console.log',
                        Protocol(IDENTITY,'1.26.71.1',['fixture'],'initial'),'fixture_start',
                        {'wall_seconds':2,'rss_kib':128*1024,'log_bytes':128*1024,'cpus':1})

    def test_native_warn_supervisor_handshake_with_both_typed_outputs_and_failures(self):
        for mode in ['warn-good','warn-error','warn-stats-oversize']:
            with self.subTest(mode=mode),tempfile.TemporaryDirectory() as tmp:
                prepare_native_directories(tmp)
                console=Path(tmp)/'evidence/console.log';console.parent.mkdir()
                # Seal the evidence directory too; its contents are mutable.
                before=runner.layout_hash(Path(tmp))
                result=supervise([sys.executable,FAKE,mode],tmp,console,
                    Protocol(IDENTITY,'1.26.71.1',['fixture'],'initial'),'fixture_start',
                    {'wall_seconds':2,'rss_kib':128*1024,'log_bytes':128*1024,'cpus':1,'stop_seconds':.1})
                self.assertIsNotNone(result['exit']);self.assertIsNone(result['native_directory_error'])
                if mode=='warn-good':
                    self.assertIsNone(result['error']);self.assertTrue(result['clean_stop_waited']);self.assertEqual(result['exit'],0)
                    self.assertEqual([r['kind'] for r in result['records']],['READY','CASE_START','OBS','CASE_END','END'])
                    self.assertEqual({r['path'] for r in result['native_outputs']},{NATIVE_OUTPUT,STATS_NAME})
                    self.assertEqual(runner.layout_hash(Path(tmp)),before)
                    stats=next(r for r in result['native_outputs'] if r['path']==STATS_NAME)
                    self.assertEqual(stats['bytes'],250);self.assertEqual(stats['sha256'],runner.digest(FIXTURES/'packet-statistics-42613.txt'))
                else:
                    self.assertIsNotNone(result['error']);self.assertFalse(result['clean_stop_waited'])
                    if mode=='warn-error':self.assertIn('native loader/script error',result['error'])
                    if mode=='warn-stats-oversize':self.assertIn('packet-statistics.txt',result['error'])

    def test_separate_exact_stats_policy_raw_nan_text_and_unknown_outputs(self):
        fixture=(FIXTURES/'packet-statistics-42613.txt').read_bytes()
        self.assertEqual(len(fixture),250);self.assertIn(b'-nan%',fixture)
        self.assertEqual(POLICY,{'path':'Dedicated_Server.txt','type':'bds-dedicated-server-log','max_bytes':1048576,
            'initially_absent':True,'regular_owned_single_link_only':True})
        with tempfile.TemporaryDirectory() as tmp:
            run=Path(tmp);prepare_native_directories(run);before=runner.layout_hash(run)
            (run/NATIVE_OUTPUT).write_text('dedicated fixture');(run/STATS_NAME).write_bytes(fixture)
            rows=inspect_native_output(run,capture=True);self.assertEqual(len(rows),2)
            stats=next(row for row in rows if row['path']==STATS_NAME)
            self.assertEqual(stats['max_bytes'],65536);self.assertEqual(stats['bytes'],250)
            self.assertEqual(stats['sha256'],'14c7ef870177ee0dc734742dea5a8918e391e3286034eb1457b58db8ba2dda51')
            self.assertEqual(runner.layout_hash(run),before)
            for name in ['packet-statistics.TXT','other-statistics.txt','nested/packet-statistics.txt']:
                path=run/name;path.parent.mkdir(exist_ok=True);path.write_text('unknown')
                self.assertNotEqual(runner.layout_hash(run),before);path.unlink()
                if path.parent!=run:path.parent.rmdir()
                self.assertEqual(runner.layout_hash(run),before)
            with self.assertRaisesRegex(EvidenceError,'must be absent'):inspect_native_output(run,require_absent=True)

    def test_stats_type_link_owner_preexisting_and_size_negatives_fail_closed(self):
        for kind in ['symlink','directory','hardlink','oversize','preexisting','owner']:
            with self.subTest(kind=kind),tempfile.TemporaryDirectory() as tmp:
                run=Path(tmp);prepare_native_directories(run);path=run/STATS_NAME
                if kind=='symlink':path.symlink_to('missing')
                elif kind=='directory':path.mkdir()
                elif kind=='hardlink':
                    (run/'foreign').write_text('preserve');os.link(run/'foreign',path)
                else:
                    path.write_text('stats fixture')
                    if kind=='oversize':
                        with path.open('wb') as stream:stream.truncate(STATS_MAX_BYTES+1)
                if kind=='preexisting':
                    with patch.object(supervisor.subprocess,'Popen',side_effect=AssertionError('must not launch')):
                        with self.assertRaisesRegex(EvidenceError,'must be absent'):
                            supervise([sys.executable,FAKE,'good'],tmp,run/'console.log',
                                Protocol(IDENTITY,'1.26.71.1',['fixture'],'initial'),'fixture_start',
                                {'wall_seconds':2,'rss_kib':128*1024,'log_bytes':128*1024,'cpus':1})
                elif kind=='owner':
                    uid=os.getuid()
                    with patch.object(native_output.os,'getuid',return_value=uid+1):
                        with self.assertRaisesRegex(EvidenceError,'owned regular'):inspect_native_output(run,capture=True)
                else:
                    with self.assertRaises(EvidenceError):inspect_native_output(run,capture=True)
                    with self.assertRaises(EvidenceError):runner.layout_hash(run)

    def test_stats_capture_detects_replacement_and_mid_capture_mutation(self):
        with tempfile.TemporaryDirectory() as tmp:
            run=Path(tmp);path=run/STATS_NAME;path.write_text('original');other=run/'replacement';other.write_text('other')
            actual_open=os.open
            def replaced(name,flags):return actual_open(other,flags)
            with patch.object(native_output.os,'open',side_effect=replaced):
                with self.assertRaisesRegex(EvidenceError,'replaced during capture'):inspect_native_output(run,capture=True)
            actual_fstat=os.fstat;calls=0
            def changed(descriptor):
                nonlocal calls
                calls+=1
                if calls==2:
                    with path.open('ab') as stream:stream.write(b'changed')
                return actual_fstat(descriptor)
            with patch.object(native_output.os,'fstat',side_effect=changed):
                with self.assertRaisesRegex(EvidenceError,'changed during capture'):inspect_native_output(run,capture=True)

    def test_failed_execution_still_captures_independent_postguards_and_typed_output(self):
        for interference in ['none','unexpected-file','changed-config']:
            with self.subTest(interference=interference),tempfile.TemporaryDirectory() as tmp:
                root=Path(tmp);engine,inv,_=self.fake_engine(root);run=root/'private'
                args=argparse.Namespace(attempt='offline',engine=str(engine),version='1.26.71.1',binary_sha=runner.digest(engine/'bedrock_server'),
                    readme_sha=runner.digest(engine/'bedrock_server_how_to.html'),archive=str(root/'fixture.zip'),archive_sha=runner.digest(root/'fixture.zip'),
                    inventory=str(inv),stage='smoke',fixture=None,fixture_manifest=None,gametest_version=None)
                binding={'head':'a'*40,'tree':'b'*40,'files':[]}
                def failed_child(argv,cwd,log,*unused,**kw):
                    # A mocked execution result, NOT an engine launch.
                    Path(log).write_text('[ERROR] offline service fixture\n')
                    (run/NATIVE_OUTPUT).write_text('offline native failure fixture\n')
                    if interference=='unexpected-file':(run/'Other.txt').write_text('reject')
                    if interference=='changed-config':(run/'server.properties').write_text('changed')
                    return {'error':'native loader/script error: offline fixture','exit':3,'clean_stop_waited':False,
                            'native_outputs':inspect_native_output(run,capture=True)}
                with patch.object(runner,'source_binding',return_value=binding),patch.object(runner,'output_path',return_value=run):
                    runner.prepare(args);plan_sha=runner.digest(run/'plan.json');grant=root/'grant.json'
                    grant.write_text(json.dumps({'authority':'manager','grant':'OFFLINE MOCK ONLY','plan_sha256':plan_sha}))
                    execute=argparse.Namespace(attempt='offline',plan_sha=plan_sha,admission=str(grant))
                    with patch.object(runner,'supervise',side_effect=failed_child):
                        with self.assertRaisesRegex(EvidenceError,'native loader/script error'):runner.execute(execute)
                receipt=json.loads((run/'evidence/result.json').read_text())
                self.assertEqual(receipt['status'],'FAILED');self.assertTrue(receipt['native_output_absent_preflight'])
                self.assertEqual(receipt['native_outputs'][0]['sha256'],runner.digest(run/NATIVE_OUTPUT))
                self.assertEqual(receipt['postguards']['layout'],interference=='none')
                for guard in ['source','host_tools','runtime_directories','engine_full_runtime','archive','native_output','native_directories']:
                    self.assertTrue(receipt['postguards'][guard],receipt)

    def test_eight_native_directories_are_exact_sealed_inputs_not_layout_exceptions(self):
        with tempfile.TemporaryDirectory() as tmp:
            run=Path(tmp);rows=prepare_native_directories(run)
            self.assertEqual(len(rows),8);self.assertEqual(sum(not row['children'] for row in rows),7)
            self.assertEqual(next(row['children'] for row in rows if row['path']=='treatments'),['treatment_packs2'])
            self.assertTrue(all(row['owned_by_current_user'] for row in rows))
            before=runner.layout_hash(run)
            (run/NATIVE_OUTPUT).write_text('bounded native output fixture')
            self.assertEqual(runner.layout_hash(run),before)
            for name in ['unexpected-directory','Other.txt']:
                path=run/name
                if name.endswith('.txt'):path.write_text('unexpected')
                else:path.mkdir()
                self.assertNotEqual(runner.layout_hash(run),before)
                if path.is_dir():path.rmdir()
                else:path.unlink()
                self.assertEqual(runner.layout_hash(run),before)

    def test_full_noop_child_reports_each_check_with_offline_paths_not_real_namespaces(self):
        from types import SimpleNamespace
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);run=root/'run';run.mkdir();private_tmp=root/'tmp';private_tmp.mkdir()
            prepare_native_directories(run)
            for name in ['engine','home']: (run/name).mkdir()
            marker=run/'engine/marker.txt';marker.write_text('offline fake marker')
            (run/'server.properties').write_text((runner.TOOLS/'templates/server.properties').read_text().replace('$WORLD_NAME','offline_fixture'))
            (run/'allowlist.json').write_text('[]')
            network={'host_inode':1,'net_inode':2,'interfaces':['lo'],'loopback_up':True,'flags_decimal':73,'set_ioctl_called':False}
            actual_stat=os.stat
            def stat(path,*args,**kwargs):
                if str(path) in ['/proc/self/ns/pid','/proc/1/ns/pid']:return SimpleNamespace(st_ino=2)
                return actual_stat(path,*args,**kwargs)
            output=io.StringIO()
            with patch.object(layout_probe,'verify_private_loopback',return_value=network),\
                 patch.object(layout_probe.os,'stat',side_effect=stat),patch.object(layout_probe,'denied',return_value=True) as denied,\
                 patch.object(layout_probe.sys,'stdin',io.StringIO('layout_go\nstop\n')),patch.object(layout_probe.sys,'stdout',output):
                layout_probe.inside(['offline-token','1','1',str(root/'host-sentinel'),str(run),runner.digest(marker)],run=run,private_tmp=private_tmp)
            records=[json.loads(line.removeprefix('[LV26-LAYOUT] ')) for line in output.getvalue().splitlines()]
            self.assertEqual([r['kind'] for r in records],['READY','END'])
            self.assertEqual(records[0]['checks'],{k:True for k in CHECKS})
            self.assertTrue(all(isinstance(k,str) for k in records[0]['checks']))
            self.assertEqual(len(records[0]['native_directories']),8);self.assertEqual(denied.call_count,3)

    def test_every_native_directory_rejects_missing_file_symlink_and_foreign_owner(self):
        for name in TREE:
            for kind in ['missing','file','symlink']:
                with self.subTest(name=name,kind=kind),tempfile.TemporaryDirectory() as tmp:
                    run=Path(tmp);prepare_native_directories(run);path=run/name
                    shutil.rmtree(path)
                    if kind=='file':path.write_text('not a directory')
                    if kind=='symlink':path.symlink_to(run/'foreign',target_is_directory=True)
                    with self.assertRaises(EvidenceError):validate_native_directories(run)
                    with self.assertRaises(EvidenceError):runner.layout_hash(run)
        with tempfile.TemporaryDirectory() as tmp:
            prepare_native_directories(tmp);uid=os.getuid()
            with patch('tools.bedrock.native_directories.os.getuid',return_value=uid+1):
                with self.assertRaisesRegex(EvidenceError,'owned nonsymlink'):validate_native_directories(tmp)

    def test_seven_empty_native_leaves_and_treatments_only_child_are_enforced(self):
        for name,children in TREE.items():
            for kind in ['file','subdirectory']:
                with self.subTest(name=name,kind=kind),tempfile.TemporaryDirectory() as tmp:
                    run=Path(tmp);prepare_native_directories(run);before=runner.layout_hash(run)
                    path=run/name/'unexpected-sibling'
                    if kind=='file':path.write_text('do not load')
                    else:path.mkdir()
                    with self.assertRaisesRegex(EvidenceError,'children differ'):validate_native_directories(run)
                    with self.assertRaises(EvidenceError):runner.layout_hash(run)

    def test_mount_layout_requires_private_empty_mountpoint_and_noop_invariants(self):
        with tempfile.TemporaryDirectory() as tmp:
            run=Path(tmp);plan={'run':str(run),'engine':'/fake-engine'}
            with self.assertRaises(EvidenceError):runner.mount_argv(plan)
            (run/'engine').mkdir();argv=runner.mount_argv(plan)
            first=argv.index('--bind');second=argv.index('--ro-bind',argv.index('--ro-bind')+1)
            self.assertLess(first,second);self.assertEqual(argv[second+2],'/run/engine')
            (run/'engine/unexpected').write_text('no overlay masking')
            with self.assertRaisesRegex(EvidenceError,'must be empty'):runner.mount_argv(plan)
        ns=(runner.TOOLS/'ns_exec.py').read_text()
        self.assertIn('"/run/engine/bedrock_server"',ns);self.assertIn('"LD_LIBRARY_PATH": "/run/engine"',ns)
        self.assertNotIn('"/engine',ns)
        row={'token':'offline','kind':'READY','checks':{k:True for k in CHECKS}}
        p=LayoutProtocol('offline');p.line('[LV26-LAYOUT] '+json.dumps(row))
        p.line('[LV26-LAYOUT] '+json.dumps({'token':'offline','kind':'END'}));p.complete()
        for key in CHECKS:
            bad=copy.deepcopy(row);bad['checks'][key]=False
            with self.subTest(check=key),self.assertRaises(EvidenceError):LayoutProtocol('offline').line('[LV26-LAYOUT] '+json.dumps(bad))
        with self.assertRaisesRegex(EvidenceError,'no-op child failure.*permission denied'):
            LayoutProtocol('offline').line('[LV26-LAYOUT] '+json.dumps({'token':'offline','kind':'FATAL','error':'permission denied','traceback':'bounded trace'}))

    def test_official_archive_directory_rows_are_verified_without_relaxing_paths(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);engine,_,rows=self.fake_engine(root)
            dirs=[{'path':p+'/', 'bytes':0,'original_mode':'0o40755'} for p in runner.runtime_directories(engine)]
            pins=[runner.digest(engine/'bedrock_server'),runner.digest(engine/'bedrock_server_how_to.html')]
            self.assertEqual(runner.verify_engine(engine,{'files':rows+dirs},*pins),rows)
            for bad in [dirs[:-1],dirs+[dirs[0]],dirs+[{'path':'../escape/','bytes':0,'original_mode':'0o40755'}],
                        [{**d,'bytes':1} for d in dirs],[{**d,'original_mode':'0o100644'} for d in dirs]]:
                with self.subTest(rows=bad),self.assertRaises(EvidenceError):
                    runner.verify_engine(engine,{'files':rows+bad},*pins)

    def test_whole_world_checkpoint_detects_any_mutation_not_mixed_backup_restore(self):
        with tempfile.TemporaryDirectory() as tmp:
            world=Path(tmp);(world/'db').mkdir();(world/'db/000001.ldb').write_bytes(b'actual saved bytes')
            first=runner.inventory(world);stamp=runner.inventory_hash(first)
            self.assertEqual(first,runner.inventory(world))
            (world/'db/000001.ldb').write_bytes(b'changed')
            self.assertNotEqual(stamp,runner.inventory_hash(runner.inventory(world)))


if __name__=='__main__':unittest.main()

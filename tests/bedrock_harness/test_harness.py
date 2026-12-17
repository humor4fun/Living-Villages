import argparse
import copy
import json
import os
import signal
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

IDENTITY = {"probe_uuid": "fixture", "source_head": "a"*40, "runtime_sha256": "b"*64}
FAKE = str(Path(__file__).with_name("fake_server.py").resolve())


class HarnessTests(unittest.TestCase):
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

    def test_owned_fake_process_normal_stop_and_fail_closed_limits(self):
        # Every fixture is an explicitly started small Python Popen. Never calls
        # bwrap, BDS, a host socket, a saved PID, or any real world/cache.
        with tempfile.TemporaryDirectory() as tmp:
            for mode in ['good','version','network','loader','missing','unsupported','truncated','flood','sleep','rss','exit']:
                with self.subTest(mode=mode):
                    limits={'wall_seconds':.6 if mode=='sleep' else 2,'rss_kib':24000 if mode=='rss' else 128*1024,
                            'log_bytes':1024 if mode=='flood' else 128*1024,'cpus':1,'stop_seconds':.1}
                    p=Protocol(IDENTITY,'1.26.71.1',['fixture'],'initial')
                    r=supervise([sys.executable,FAKE,mode],tmp,Path(tmp)/(mode+'.log'),p,'fixture_start',limits)
                    self.assertEqual(r['error'] is None,mode=='good',r)
                    if mode=='good':self.assertTrue(r['clean_stop_waited']);self.assertEqual(r['exit'],0)
                    else:self.assertIsNotNone(r['exit'])  # child/group reaped, including SIGKILL fixture

    def fake_engine(self, root):
        engine=root/'engine';engine.mkdir();(engine/'behavior_packs').mkdir();(engine/'behavior_packs/vanilla').mkdir()
        (engine/'bedrock_server').write_text('OFFLINE FIXTURE NEVER EXECUTED')
        (engine/'bedrock_server_how_to.html').write_text('Fixture README')
        (engine/'server.properties').write_text('server-ip=\nserver-udp-ports=\nenable-lan-visibility=true\ncontent-log-console-output-enabled=false\n')
        (engine/'definitions').mkdir();(engine/'definitions/tiny.json').write_text('{}')
        rows=runner.inventory(engine);inv=root/'inventory.json';inv.write_text(json.dumps({'files':rows}))
        return engine,inv,rows

    def test_interruption_unwinds_through_owned_child_cleanup(self):
        def interrupted(number, frame):
            raise EvidenceError('offline fixture alarm')
        previous=signal.signal(signal.SIGALRM,interrupted)
        try:
            with tempfile.TemporaryDirectory() as tmp:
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
                 readme_sha=runner.digest(engine/'bedrock_server_how_to.html'),inventory=str(inv),stage='smoke',fixture=None,fixture_manifest=None,gametest_version=None)
            binding={'head':'a'*40,'tree':'b'*40,'files':[]}
            with patch.object(runner,'source_binding',return_value=binding),patch.object(runner,'output_path',return_value=run):
                p=runner.prepare(args)
                self.assertFalse(p['executed']);self.assertEqual(p['cases'],['stable_import'])
                self.assertEqual(p['layout_sha256'],runner.layout_hash(run))
                manifest=json.loads((run/'behavior_packs/lv26_probe/manifest.json').read_text())
                self.assertEqual(manifest['dependencies'],[{'module_name':'@minecraft/server','version':'2.9.0'}])
                props=(run/'server.properties').read_text();self.assertIn('enable-lan-visibility=false',props)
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

    def test_whole_world_checkpoint_detects_any_mutation_not_mixed_backup_restore(self):
        with tempfile.TemporaryDirectory() as tmp:
            world=Path(tmp);(world/'db').mkdir();(world/'db/000001.ldb').write_bytes(b'actual saved bytes')
            first=runner.inventory(world);stamp=runner.inventory_hash(first)
            self.assertEqual(first,runner.inventory(world))
            (world/'db/000001.ldb').write_bytes(b'changed')
            self.assertNotEqual(stamp,runner.inventory_hash(runner.inventory(world)))


if __name__=='__main__':unittest.main()

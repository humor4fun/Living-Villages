"""Offline runner fail-closed tests; none starts a native JVM or proves physical behavior."""
import importlib.util
from contextlib import redirect_stdout, redirect_stderr
import io
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location('clearing_restart', Path(__file__).parents[1] / 'clearing_restart.py')
runner = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(runner)

class RestartPlanTests(unittest.TestCase):
    def setUp(self):
        self.row = dict(name='source-private', scenario='source-private', stage='write', edge='before')
        self.token = '00000000-0000-4000-8000-000000000024'
        self.head = '1' * 40
        self.first = dict(case='source-private', token=self.token, head=self.head,
                          boundary='write', after=False, pid=103)
        self.log = 'LV_CLEARING_RESTART_HALT_86 ' + self.token + '\nnon-zero exit value 86\n'

    def test_plain_gradle_failure_cannot_be_reported_as_a_native_halt(self):
        for log in ['', 'compileJava FAILED', 'LV_CLEARING_RESTART_HALT_86 ' + self.token]:
            with self.assertRaises(RuntimeError):
                runner.check_halt(self.row,self.token,self.head,1,log,self.first)

        with tempfile.TemporaryDirectory() as tmp:
            folder=Path(tmp); evidence=folder/'evidence';evidence.mkdir()
            process=dict(argv=['bound-gradle'],exit=1,log=str(folder/'seed.log'),sha256='a'*64)
            identity=dict(head=self.head,token=self.token,run_dir=str(folder/'server'))
            with self.assertRaisesRegex(RuntimeError, 'without a readable stopped.json'):
                runner.read_stage_receipt(folder,evidence,'seed',process,identity)
            saved=json.loads((folder/'seed-process-result.json').read_text())
            self.assertEqual(saved['process'],process)
            self.assertEqual(saved['identity'],identity)
            self.assertEqual(saved['status'],'failed-before-native-receipt')
            self.assertFalse(saved['native_receipt_validated'])
            for raw in ['broken JSON','[]']:
                case=folder/str(len(raw));case.mkdir();ev=case/'evidence';ev.mkdir();(ev/'completed.json').write_text(raw)
                with self.assertRaises(RuntimeError):runner.read_stage_receipt(case,ev,'resume',process,identity)
                self.assertEqual(json.loads((case/'resume-process-result.json').read_text())['status'],'failed-before-native-receipt')

    def test_real_halt_requires_exact_hook_edge_token_and_source(self):
        runner.check_halt(self.row,self.token,self.head,1,self.log,self.first)
        for key,value in [('token','foreign'),('head','2'*40),('boundary','sync'),('after',True),('pid',None)]:
            with self.assertRaises(RuntimeError):
                runner.check_halt(self.row,self.token,self.head,1,self.log,{**self.first,key:value})

    def test_timeout_or_infrastructure_exit_is_not_a_native_seed_pass(self):
        for code in [0,2,124,-9]:
            with self.assertRaises(RuntimeError):
                runner.check_halt(self.row,self.token,self.head,code,self.log,self.first)

    def test_resume_requires_distinct_jvm_success_and_actual_native_proof_file(self):
        done=dict(case='source-private',token=self.token,head=self.head,pid=104,native_verified=True)
        with tempfile.TemporaryDirectory() as tmp:
            proof=Path(tmp)/'physical-proof.nbt'
            with self.assertRaises(RuntimeError):
                runner.check_resume(self.row,self.token,self.head,0,self.first,done,proof)
            proof.write_bytes(b'fixture report only, not native positive evidence')
            for patch in [dict(pid=103),dict(head='f'*40),dict(native_verified=False)]:
                with self.assertRaises(RuntimeError):
                    runner.check_resume(self.row,self.token,self.head,0,self.first,{**done,**patch},proof)
            runner.check_resume(self.row,self.token,self.head,0,self.first,done,proof)

    def test_initial_admission_defaults_to_six_independent_seed_resume_worlds(self):
        rows=runner.matrix()
        self.assertEqual(len(rows),6)
        self.assertEqual([r['scenario'] for r in rows],runner.CASES)
        self.assertTrue(all('stage' not in r for r in rows))
        # The seed's real source-private failure referenced start chunk33,4 outside
        # the three participant chunks. Audit the actual Java fixture's loading
        # contract without generating a world or relaxing production ownership.
        java=Path(__file__).parents[3]/'java/src'
        fixture=(java/'gametest/java/com/humor4fun/livingvillages/ClearingRestartServer.java').read_text()
        tick=fixture.split('private void tick(',1)[1].split('private void holdNativeInputs(',1)[0]
        self.assertLess(tick.index('holdNativeInputs(w)'),tick.index('if(!ready)'))
        self.assertLess(tick.index('holdNativeInputs(w)'),tick.index('seed(w);else load(w)'))
        inputs=fixture.split('private void holdNativeInputs(',1)[1].split('private void seed(',1)[0]
        self.assertIn('List.of(source,output,collectorAt)',inputs)
        self.assertLess(inputs.index('for(var at:participants)holdFixtureChunk'),inputs.index('getStructureReferences().values()'))
        self.assertLess(inputs.index('starts.add(new ChunkPos(packed))'),inputs.index('for(var start:starts)holdFixtureChunk(w,start)'))
        self.assertIn('if(fixtureTickets.add(chunk))w.setChunkForced(chunk.x,chunk.z,true)',inputs)
        self.assertIn('w.getChunk(chunk.getStartPos())',inputs)
        self.assertIn('if(!w.isChunkLoaded(',inputs)
        self.assertNotIn('setStructureReferences',inputs)
        self.assertNotIn('setStructureStarts',inputs)
        self.assertNotIn('fixtureNatural',inputs)
        seed=fixture.split('private void seed(',1)[1].split('private void load(',1)[0]
        self.assertLess(seed.index('Seed requires a fresh disposable native world'),seed.index('prepareFixtureVolume(w)'))
        self.assertLess(seed.index('prepareFixtureVolume(w)'),seed.index('Blocks.DIAMOND_ORE'))
        resume=fixture.split('private void load(',1)[1].split('private void nativeBoundary(',1)[0]
        self.assertNotIn('prepareFixtureVolume',resume)
        volume=fixture.split('private void prepareFixtureVolume(',1)[1].split('private void seed(',1)[0]
        self.assertIn('dx=-1;dx<=3;dx++',volume)
        self.assertIn('clearFixtureColumn(w,source.add(dx,0,dz))',volume)
        self.assertIn('clearFixtureColumn(w,collectorAt.add(dx,0,dz))',volume)
        self.assertIn('dy=0;dy<=2;dy++',volume)
        self.assertIn('feet.down(),Blocks.STONE.getDefaultState()',volume)
        self.assertIn('lastWait=loading.getMessage()',fixture)
        self.assertIn('lastBoundary=',fixture)
        # Source and collector persist use the same actual native IO sequence;
        # selecting read-before must still halt before the native read, after force.
        native=(java/'main/java/com/humor4fun/livingvillages/NativeStoreCustody.java').read_text()
        io=native.split('static NbtCompound persistSnapshot(',1)[1].split('public void retire(',1)[0]
        boundaries=['hook.boundary("write", false)','worker.setResult(pos, snapshot)',
                    'hook.boundary("sync", false)','hook.boundary("directory-force", true)',
                    'hook.boundary("read", false)','readChunkData(pos)','hook.boundary("read", true)']
        offsets=[io.index(part) for part in boundaries]
        self.assertEqual(offsets,sorted(offsets))
        for filename in ['ClearingAfterimage.java','ClearingStoreAdmission.java']:
            producer=(java/'main/java/com/humor4fun/livingvillages'/filename).read_text()
            self.assertIn('NativeStoreCustody.persistSnapshot(',producer)
            self.assertIn('ClearingAfterimage.unchanged' if filename=='ClearingStoreAdmission.java' else 'unchanged(w, at, baseline, hook)',producer)

        protection=(java/'main/java/com/humor4fun/livingvillages/ClearingProtection.java').read_text()
        ownership=protection.split('static String structureReason(',1)[1].split('static NbtCompound remember(',1)[0]
        self.assertIn('if(!w.isChunkLoaded(probe))return "Load referenced native structure-start chunk ',ownership)
        self.assertIn('if(start==null||!start.hasChildren())return "Referenced native structure bounds unavailable',ownership)
        self.assertIn('if(start.getBoundingBox().contains(at))return "Preserve the native generated structure',ownership)

        # Actual execution uses a fresh run directory per row and two native processes;
        # this offline plan check does not execute any Minecraft prefix.

    def test_complete_matrix_covers_each_native_participant_and_both_real_hook_edges(self):
        rows=runner.matrix(True)
        self.assertEqual(len(rows),len({r['name'] for r in rows}))
        self.assertTrue(set(runner.CASES)<=set(r['scenario'] for r in rows))
        for phase,stage in [('issued','worker-entity-write'),('evaluated','write'),('settling','write'),('settling','return-entity-read')]:
            self.assertEqual({r['edge'] for r in rows if r.get('native_phase')==phase and r.get('stage')==stage},{'before','after'})
        for phase in ['issued','tool','evaluated','source','settling']:
            self.assertEqual({r['edge'] for r in rows if r.get('native_phase')==phase and r.get('stage')=='wal-rename'},{'before','after'})

        before='source-source-forced-proof-before'
        after='source-source-forced-proof-after'
        expected={r['name']:r for r in rows}
        self.assertEqual(runner.select_rows(checkpoints=[before]),[expected[before]])
        self.assertEqual(runner.select_rows(checkpoints=[before,after]),[expected[before],expected[after]])
        self.assertEqual(runner.select_rows(checkpoints=[after,before]),[expected[after],expected[before]])
        self.assertEqual(runner.select_rows(),runner.matrix())
        self.assertEqual(runner.select_rows(all_prefixes=True),rows)
        self.assertEqual(runner.select_rows(cases=['source-private']),[dict(name='source-private',scenario='source-private')])
        self.assertEqual(runner.select_rows(cases=['source-private'],all_prefixes=True),[r for r in rows if r['scenario']=='source-private'])
        for kwargs in [dict(checkpoints=[]),dict(checkpoints=[before,before]),
                       dict(checkpoints=[before,after,'tool-private']),dict(checkpoints=['source-forced-proof-before']),
                       dict(checkpoints=['source-source-forced-proof-*']),dict(checkpoints=['../source-private']),
                       dict(checkpoints=[before],cases=['source-private']),dict(checkpoints=[before],all_prefixes=True),
                       dict(cases=[]),dict(cases=['source-private','source-private'])]:
            with self.subTest(selection=kwargs),self.assertRaises(ValueError):runner.select_rows(**kwargs)
        with patch.object(runner,'matrix',return_value=[expected[before],expected[before]]):
            with self.assertRaisesRegex(ValueError,'ambiguous row IDs'):runner.select_rows(checkpoints=[before])

        # Exercise the actual CLI in dry-run only; any engine callback is fatal.
        with tempfile.TemporaryDirectory() as tmp,patch.object(runner,'run_child',side_effect=AssertionError('No native launch in selector tests')) as launch:
            state=Path(tmp)/'absent-worlds'
            def plan(flags):
                output=io.StringIO()
                with redirect_stdout(output):runner.main(['--state',str(state),*flags])
                self.assertFalse(state.exists(),'Dry-run must not create a world/state')
                return json.loads(output.getvalue())
            def check_metadata(result):
                self.assertEqual(result['fixture_level_seeds'],runner.SCENARIO_SEEDS)
                for row in result['cases']:
                    selected=expected[row['name']]
                    metadata={'seed_argv','resume_argv','fixture_level_seed','server_properties_sha256'}
                    self.assertEqual(set(row),set(selected)|metadata)
                    self.assertEqual(row['fixture_level_seed'],runner.SCENARIO_SEEDS[selected['scenario']])
                    config=runner.fixture_server_properties(selected['scenario']).encode()
                    self.assertEqual(row['server_properties_sha256'],hashlib.sha256(config).hexdigest())
                    self.assertEqual({k:v for k,v in row.items() if k not in metadata},selected)
                    self.assertEqual(row['seed_argv'],row['resume_argv'])
                    self.assertIn('-PclearingRestartDir='+str((state/row['name']/'server').resolve()),row['seed_argv'])
            cross_scenarios=[next(r['name'] for r in rows if r['scenario']==case) for case in ['tool-private','collector-private']]
            for names in [[before],[before,after],cross_scenarios]:
                flags=[arg for name in names for arg in ['--checkpoint',name]]
                result=plan(flags)
                self.assertIn('TARGETED',result['scope']);self.assertIn('NOT complete baseline/matrix',result['scope'])
                self.assertEqual(result['coverage'],dict(kind='targeted-exact-checkpoints',names=names,worlds=len(names),jvm_starts=2*len(names),complete_baseline=False,complete_prefix_matrix=False))
                self.assertEqual([r['name'] for r in result['cases']],names)
                check_metadata(result)
            baseline=plan([]);self.assertEqual(len(baseline['cases']),6);check_metadata(baseline)
            complete=plan(['--all-prefixes']);self.assertEqual(len(complete['cases']),len(rows));check_metadata(complete)
            for field,value in [('fixture_level_seed',0),('server_properties_sha256','0'*64)]:
                bad=plan(['--checkpoint',before]);bad['cases'][0][field]=value
                with self.subTest(field=field),self.assertRaises(AssertionError):check_metadata(bad)
            legacy=plan(['--all-prefixes','--case','source-private'])
            self.assertEqual([r['name'] for r in legacy['cases']],[r['name'] for r in rows if r['scenario']=='source-private'])
            self.assertNotIn('coverage',legacy,'Keep existing legacy dry-run contract')
            check_metadata(legacy)
            invalid=[['--checkpoint'],['--checkpoint='],['--checkpoint','missing'],
                     ['--checkpoint','source-source-forced-proof-*'],['--checkpoint','source-forced-proof-before'],
                     ['--checkpoint',before[:-1]],
                     ['--checkpoint',before,'--checkpoint',before],
                     ['--checkpoint',before,'--checkpoint',after,'--checkpoint','tool-private'],
                     ['--checkpoint',before,'--case','source-private'],
                     ['--all-prefixes','--checkpoint',before],
                     ['--case','source-private','--case','source-private'],
                     ['--all-prefixes','--all-prefixes'],
                     ['--checkp',before],['--ca','source-private'],['--all-p'],['--timeo','1']]
            for flags in invalid:
                with self.subTest(flags=flags),redirect_stderr(io.StringIO()),self.assertRaises(SystemExit) as failure:
                    runner.main(['--state',str(state),'--execute',*flags])
                self.assertEqual(failure.exception.code,2,'Invalid selection must fail before EULA, world or process work')
                self.assertFalse(state.exists())
            launch.assert_not_called()


    def test_commands_use_same_world_directory_offline_and_never_select_backups(self):
        expected_seeds = {'tool-private': -5081771149109570332, 'source-private': 1721208427983043955, 'collector-private': -4582344665809490180, 'return-private': -4596589739054734594, 'collected-before-cursor': 4815745409622494339, 'worker-death': -1858232474113395421}
        self.assertEqual(runner.SCENARIO_SEEDS,expected_seeds)
        self.assertEqual(set(runner.CASES),set(expected_seeds))
        for row in runner.matrix(True):
            properties=runner.fixture_server_properties(row['scenario'])
            lines=dict(line.split('=',1) for line in properties.splitlines())
            self.assertEqual(int(lines['level-seed']),expected_seeds[row['scenario']])
            self.assertTrue(-(1<<63)<=int(lines['level-seed'])<(1<<63))
            self.assertEqual(lines['generate-structures'],'true')
            self.assertEqual(lines['level-name'],'world')
            self.assertEqual(lines['server-ip'],'127.0.0.1')
            self.assertEqual(lines['server-port'],'0')
            self.assertEqual(lines['view-distance'],'2')
            self.assertEqual(lines['simulation-distance'],'2')
            self.assertNotIn('level-type',lines)
            self.assertNotIn('generator-settings',lines)
            self.assertEqual(len(properties.splitlines()),len(lines),'No duplicate config keys')
        with self.assertRaises(KeyError):runner.fixture_server_properties('unknown-scenario')
        source=Path(runner.__file__).read_text()
        self.assertIn("(run_dir / 'server.properties').write_text(fixture_server_properties(row['scenario']))",source)
        command=runner.argv('/tmp/clearing fixture 24/server')
        self.assertIn('--offline',command)
        self.assertEqual(command.count('runClearingRestart'),1)
        self.assertIn('-PclearingRestartDir=/tmp/clearing fixture 24/server',command)
        gradle=(Path(__file__).parents[3]/'java/build.gradle').read_text()
        run=gradle.split('clearingRestart {',1)[1].split('gameTest {',1)[0]
        self.assertIn("runDir providers.gradleProperty('clearingRestartDir')",run)
        self.assertIn('.map { project.relativePath(file(it)) }',run)
        self.assertNotIn("runDir project.findProperty('clearingRestartDir')",run)
        # Static Loom path model, not actual Gradle or server execution.
        import os
        java=(Path(__file__).parents[3]/'java').resolve()
        world=Path('/tmp/clearing fixture 24/server')
        relative=os.path.relpath(world,java)
        self.assertEqual((java/relative).resolve(),world)

        self.assertFalse(any('copy' in arg or 'download' in arg or 'assemble' in arg for arg in command))

    def test_execution_launcher_can_be_bound_without_implicit_wrapper_bootstrap(self):
        command=runner.argv('/tmp/fresh-native-server','/tmp/preprovisioned-gradle/bin/gradle')
        self.assertEqual(command[:4],['bash','/tmp/preprovisioned-gradle/bin/gradle','-p','java'])
        self.assertNotIn('tools/java/gradle.sh',command)
        self.assertIn('--offline',command)

    def test_snapshot_hashes_separate_actual_native_participants_without_copying(self):
        with tempfile.TemporaryDirectory() as tmp:
            world=Path(tmp)/'world';(world/'region').mkdir(parents=True)
            for region in range(3):(world/'region'/f'r.{region}.0.mca').write_bytes(bytes([region]))
            rows=runner.snapshot(tmp)
            actual=[r for r in rows if r['participant'].endswith('world')]
            self.assertEqual(len(actual),3)
            self.assertEqual(len({r['sha256'] for r in actual}),3)
            self.assertTrue(all(r['exists'] for r in actual))

if __name__=='__main__':
    unittest.main()

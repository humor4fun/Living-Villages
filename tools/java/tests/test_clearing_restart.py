"""Offline runner fail-closed tests; none starts a native JVM or proves physical behavior."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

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

    def test_commands_use_same_world_directory_offline_and_never_select_backups(self):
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

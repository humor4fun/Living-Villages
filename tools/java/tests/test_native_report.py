"""Pure V9 audit fixtures; no Java/SDK/backend imports or subprocesses."""
import copy
import datetime
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import sys
import tempfile
import time
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import native_report as p


class ReportTests(unittest.TestCase):
    def fixture(self, count=1):
        temp = tempfile.TemporaryDirectory(prefix='lv-native-report-')
        self.addCleanup(temp.cleanup)
        home = Path(temp.name)
        root = home / 'source'
        build = root / 'java/build'
        units = build / 'test-results/test'
        units.mkdir(parents=True)
        sdk = home / 'sdk'
        java = sdk / 'bin/java'
        java.parent.mkdir(parents=True)
        java.write_text('inert Java fixture, NEVER execute'); java.chmod(0o700)
        init = home / 'init.gradle'
        init.write_text('inert init fixture')
        for rel, text in {
            'java/src/gametest/resources/fabric.mod.json': json.dumps({'entrypoints': {'fabric-gametest': ['demo.Server']}}),
            'java/src/gametest/java/demo/Server.java': 'package demo; class Server implements FabricGameTest { @GameTest void server() {} }',
            'java/src/test/java/demo/Unit.java': 'package demo; class Unit { ' + ' '.join('@Test void unit%d() {}' % i for i in range(count)) + ' }',
        }.items():
            q = root / rel; q.parent.mkdir(parents=True, exist_ok=True); q.write_text(text)
        helper = root / 'tools/java/verify-required-cases.py'
        helper.parent.mkdir(parents=True)
        shutil.copyfile(Path(p.__file__).with_name('verify-required-cases.py'), helper)
        s = importlib.util.spec_from_file_location('fixture_cases', helper)
        case = importlib.util.module_from_spec(s); s.loader.exec_module(case)
        unit_sources = ['java/src/test/java/demo/Unit.java']
        inventory = home / 'required.json'; self.save(inventory, case.inventory(root, unit_sources))
        freeze = home / 'freeze.json'

        start = time.time()-100
        caps = {role: dict(heap=(64+i*64)*1024*1024, metaspace=16*1024*1024,
                         code=8*1024*1024, direct=4*1024*1024, processors=2)
                for i, role in enumerate(('launcher', 'driver', 'unit', 'server'))}
        c = dict(version=1, root=str(root), head='1'*40, tree='2'*40, base='3'*40,
            bindings={str(java):p.bound_digest(java), str(init):p.bound_digest(init)},
            primary_freeze=str(freeze), primary_freeze_sha256='',
            required_cases=str(inventory), required_cases_sha256=p.digest(inventory), unit_sources=unit_sources,
            not_before=start, caps=caps, java=str(java), jdk=str(sdk), tmpdir=str(home/'tmp'), home=str(home/'h'),
            daemon_directory=str(home/'g/daemon/8.12.1'), jobs=[], prefix_observers=[], absence_receipt='',
            init_script=str(init), init_script_sha256=p.digest(init), run_id='inert-fixture', observer_rss_mib=512,
            build_root=str(build), report_root=str(build), unit_report_dir=str(units))
        node = home / 'node'; node.write_text('inert Node fixture, NEVER execute'); node.chmod(0o700)
        c['bindings'][str(node)] = p.bound_digest(node)
        for helper in (Path(p.__file__), Path(p.jvm_contract.__file__), Path(p.observe.__file__),
                       Path(p.observe.__file__).with_name('runner.py'), Path(p.inputs.__file__),
                       Path(p.__file__).with_name('verify-required-cases.py'), Path(p.native_absence.__file__),
                       Path(p.native_guards.__file__), Path(p.native_guards.host.__file__)):
            c['bindings'][str(helper)] = p.bound_digest(helper)
        for path in (c['home'], c['tmpdir']):
            Path(path).mkdir(mode=0o700)
        Path(c['daemon_directory']).mkdir(parents=True)
        local = Path(p.__file__).resolve().parents[2]
        for relative in ('tools/java/native_absence.py', 'tools/java/export.mjs', 'tools/workflow/verify_inputs.py'):
            target = root / relative; target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(local / relative, target)
            c['bindings'][str(target)] = p.bound_digest(target)
        runtimes = {}
        for name in ('python', 'env', 'bash'):
            path=home/name; path.write_text('inert '+name+' fixture, NEVER execute'); path.chmod(0o700)
            runtimes[name]=str(path); c['bindings'][str(path)]=p.bound_digest(path)
        gradle=home/'gradle/bin/gradle';gradle.parent.mkdir(parents=True);gradle.write_text('inert Gradle fixture')
        c['bindings'][str(gradle)]=p.bound_digest(gradle)
        guard=home/'guard.json'; self.save(guard,dict(version=1,roots=[],files=[str(java)],inventory=[dict(path=str(java),kind='file',sha256=p.bound_digest(java))]))
        c['bindings'][str(guard)]=p.digest(guard)
        absence=home/'absence-contract.json'
        def actual(name):
            if name=='before-runtime': return [runtimes['python'],str(root/'tools/workflow/verify_inputs.py'),'--manifest',str(guard),'--manifest-sha256',p.digest(guard)]
            if name=='fresh-absence': return [runtimes['python'],'-B',str(root/'tools/java/native_absence.py'),'--contract',str(absence),'--contract-sha256',c['bindings'].get(str(absence),'0'*64)]
            if name=='source-assets': return [str(node),str(root/'tools/java/export.mjs')]
            return [runtimes['env'],'-i','HOME='+c['home'],'TMPDIR='+c['tmpdir'],'JAVA_HOME='+c['jdk'],
                'GRADLE_USER_HOME='+str(home/'g'),runtimes['bash'],str(gradle),'--offline','--no-daemon','--max-workers=1',
                '-Djava.io.tmpdir='+c['tmpdir'],'-Dorg.gradle.java.home='+c['jdk'],'--project-dir',str(root/'java'),'-I',str(init),
                *dict(compile=['compileJava','compileTestJava'],unit=['test'],server=['runGameTest'])[name]]
        def flags(role, heap=False):
            a=caps[role]
            return ' '.join((['-Xmx'+str(a['heap'])] if heap else ['-XX:MaxHeapSize='+str(a['heap'])])+
                ['-XX:MaxMetaspaceSize='+str(a['metaspace']), '-XX:ReservedCodeCacheSize='+str(a['code']),
                 '-XX:MaxDirectMemorySize='+str(a['direct']), '-XX:ActiveProcessorCount='+str(a['processors'])])
        def observation(name, text, begin, end, reports=None):
            out=home/name;out.mkdir();(out/'stdout.log').write_text(text);(out/'stderr.log').write_text('')
            cfg=dict(argv=actual(name), node=str(node), cwd=str(root), output=str(out), bindings=c['bindings'],
                timeout=3,cleanup_timeout=1,per_stream_limit_bytes=1024*1024,total_limit_bytes=2*1024*1024,
                measure_rss=True,rss_limit_mib=512)
            cp=home/(name+'.json');self.save(cp,cfg)
            rec={k:cfg[k] for k in p.RECEIPT_KEYS};rec.update(status='passed',exit_code=0,errors=[],binding_unchanged=True,
                cleanup_complete=True,captured_eof=True,captured_output_complete=True,output_overflow=False,
                residual_witnessed_descendants=[],started_unix=begin,ended_unix=end,
                logs={s:dict(path=s+'.log',sha256=p.digest(out/(s+'.log'))) for s in ('stdout','stderr')})
            self.save(out/'receipt.json',rec)
            row=dict(name=name,config=str(cp),config_sha256=p.digest(cp),output=str(out))
            if reports is not None:row['reports']=reports
            return row
        for i,name in enumerate(('before-runtime','fresh-absence','source-assets')):
            row=observation(name,'prefix',start+i,start+i+.5);c['prefix_observers'].append(row)
        c['absence_receipt']=str(home/'fresh-absence/receipt.json')
        for i,name in enumerate(('compile','unit','server')):
            begin=start+10+i*20;end=begin+10;pid=str(100+i);daemon=Path(c['daemon_directory'])/('daemon-'+pid+'.out.log')
            stamp=datetime.datetime.fromtimestamp(begin+1,datetime.timezone.utc).isoformat()
            daemon.write_text(stamp+' [INFO] start() called on daemon - DefaultDaemonContext[uid=fixture,javaHome='+c['jdk']+',pid='+pid+',daemonOpts='+flags('driver').replace(' ', ',')+',-Djava.io.tmpdir='+c['tmpdir']+']\n')
            os.utime(daemon,(begin+1,begin+1))
            text="Starting process 'Gradle build daemon'. Working directory: "+c['daemon_directory']+' Command: '+c['java']+' '+flags('driver',True)+' -Djava.io.tmpdir='+c['tmpdir']+' org.gradle.launcher.daemon.bootstrap.GradleDaemon 8.12.1\n'
            text+='The client will now receive all logging from the daemon (pid: '+pid+'). The daemon log file: '+str(daemon)+'\n'+flags('launcher')+'\n';reports=[]
            if name=='unit':
                text+='LV_ROLE_CAP role=unit maxHeapSize='+str(caps['unit']['heap'])+'\n'
                text+="Starting process 'Gradle Test Executor 1'. Working directory: "+str(root)+' Command: '+c['java']+' -Xmx'+str(caps['unit']['heap'])+' -Duser.home='+c['home']+' -Djava.io.tmpdir='+c['tmpdir']+' org.junit.Main\n'
                for j in range(count):
                    q=units/('TEST-Unit-'+str(j)+'.xml');q.write_text('<testsuite tests="1"><testcase classname="demo.Unit" name="unit%d()"/><system-out>%s</system-out></testsuite>'%(j,flags('unit')));os.utime(q,(begin+2,begin+2));reports.append(dict(kind='unit',path=str(q)))
            if name=='server':
                text+='LV_ROLE_CAP role=server maxHeapSize='+str(caps['server']['heap'])+'\n'+flags('server')+'\n'
                text+="Starting process 'command'. Working directory: "+str(root)+' Command: '+c['java']+' -Duser.home='+c['home']+' -Djava.io.tmpdir='+c['tmpdir']+' net.fabricmc.devlaunchinjector.Main\n'
                q=build/'reports/gametest.xml';q.parent.mkdir(parents=True);q.write_text('<testsuite tests="1"><testcase classname="demo.Server" name="server"/></testsuite>');os.utime(q,(begin+2,begin+2));reports=[dict(kind='server',path=str(q))]
            c['jobs'].append(observation(name,text,begin,end,reports))
        generated=build/'resources/gametest/fabric.mod.json';generated.parent.mkdir(parents=True);shutil.copyfile(root/'java/src/gametest/resources/fabric.mod.json',generated);os.utime(generated,(start+12,start+12))
        self.save(absence,p.expected_absence(c)); c['bindings'][str(absence)]=p.digest(absence)
        row=c['prefix_observers'][1];out=Path(row['output'])
        (out/'stdout.log').write_text(json.dumps(p.native_absence.evidence(p.expected_absence(c),p.digest(absence))))
        for row in [*c['prefix_observers'],*c['jobs']]:
            cfg=p.load(row['config']);cfg['argv']=actual(row['name']);cfg['bindings']=dict(c['bindings']);self.save(row['config'],cfg)
            row['config_sha256']=p.digest(row['config'])
            rec=p.load(Path(row['output'])/'receipt.json');rec.update({key:cfg[key] for key in p.RECEIPT_KEYS})
            rec['logs']['stdout']['sha256']=p.digest(Path(row['output'])/'stdout.log');self.save(Path(row['output'])/'receipt.json',rec)
        frozen=dict(root=str(root),head_at_freeze=c['head'],head_tree_at_freeze=c['tree'],base_ref=c['base'],
            binding=dict(base_sha=c['base'],source=[dict(path=q.relative_to(root).as_posix(),sha256=p.bound_digest(q),executable=False)
                for q in root.rglob('*') if q.is_file() and not q.is_relative_to(build)]),
            plan=[dict(name=row['name'],argv=[runtimes['python'],'-B',str(Path(p.observe.__file__)),'--plan',row['config']])
                for row in [*c['prefix_observers'],*c['jobs']]],
            tools_sha256={**c['bindings'],**{row['config']:row['config_sha256'] for row in [*c['prefix_observers'],*c['jobs']]}})
        self.save(freeze,frozen);c['primary_freeze_sha256']=p.digest(freeze)
        return c

    def save(self,p,d):
        Path(p).write_text(json.dumps(d))

    def edit_receipt(self,c,job,key,value):
        q=Path(c['jobs'][job]['output'])/'receipt.json';d=p.load(q);d[key]=value;self.save(q,d)

    def edit_log(self,c,job,old,new):
        out=Path(c['jobs'][job]['output']);q=out/'stdout.log';q.write_text(q.read_text().replace(old,new));rec=p.load(out/'receipt.json');rec['logs']['stdout']['sha256']=p.digest(q);self.save(out/'receipt.json',rec)

    def test_positive_pure_source_cases_caps_and_35_37_exact_xml_lists(self):
        for n in (1,35,37):
            with self.subTest(xml=n),patch('subprocess.Popen',side_effect=AssertionError('SDK/process execution')):
                c=self.fixture(n);result=p.verify(c)
                self.assertEqual(result['status'],'PASS')
                self.assertFalse(result['caps_evidence']['unit']['driver']['numeric_effective_flags'])
                self.assertEqual(result['caps_evidence']['unit']['driver']['driver_user_home'],'UNPROVEN')

    def test_large_immutable_streams_but_raw_log_and_xml_are_bounded(self):
        c=self.fixture();node=Path(c['home']).parent/'node-125MiB'
        with node.open('wb') as f:f.truncate(124827920)
        c['bindings'][str(node)]=p.bound_digest(node)
        self.assertEqual(p.verify(c)['status'],'PASS')
        with self.assertRaisesRegex(ValueError,'Oversized'):p.regular(node)
        q=Path(c['jobs'][0]['output'])/'stdout.log'
        with q.open('wb') as f:f.truncate(p.LOG_LIMIT+1)
        with self.assertRaisesRegex(ValueError,'Oversized'):p.verify(c)
        c=self.fixture();q=Path(c['jobs'][1]['reports'][0]['path'])
        with q.open('wb') as f:f.truncate(p.XML_LIMIT+1)
        with self.assertRaisesRegex(ValueError,'Oversized'):p.verify(c)

    def test_bounded_read_does_not_trust_only_initial_stat(self):
        c=self.fixture();path=Path(c['init_script']);path.write_text('more than two bytes')
        with patch.object(p,'regular',return_value=path),self.assertRaisesRegex(ValueError,'during read'):
            p.read_text(path,2)

    def test_receipt_raw_hash_order_prefix_and_cleanup_failures(self):
        for field,value in [('argv',['wrong']),('captured_eof',False),('cleanup_complete',False),('binding_unchanged',False),('captured_output_complete',False),('output_overflow',True),('residual_witnessed_descendants',[99]),('errors',['bad']),('exit_code',1),('started_unix',time.time()+100)]:
            c=self.fixture();self.edit_receipt(c,0,field,value)
            with self.subTest(field=field),self.assertRaises((ValueError,KeyError)):p.verify(c)
        c=self.fixture();q=Path(c['prefix_observers'][0]['output'])/'stdout.log';q.write_text('changed')
        with self.assertRaisesRegex(ValueError,'raw log hash'):p.verify(c)
        c=self.fixture();self.edit_receipt(c,1,'started_unix',c['not_before']+1)
        with self.assertRaisesRegex(ValueError,'order'):p.verify(c)

    def test_contract_source_binding_sdk_init_and_schema_failures(self):
        for mutate in ('unknown','java','reportjdk','freeze','inventory','source','hidden_source','init','binding'):
            c=self.fixture()
            if mutate=='unknown':c['extra']=True
            if mutate=='java':c['jdk']=c['jdk']+'-wrong'
            if mutate=='reportjdk':c['report_root']=c['jdk']
            if mutate=='freeze':
                q=Path(c['primary_freeze']);f=p.load(q);f['head_at_freeze']='4'*40;self.save(q,f);c['primary_freeze_sha256']=p.digest(q)
            if mutate=='inventory':c['required_cases_sha256']='0'*64
            if mutate=='hidden_source':(Path(c['root'])/'java/src/test/java/demo/Hidden.java').write_text('package demo; class Hidden { @Test void hidden() {} }')
            if mutate=='source':(Path(c['root'])/c['unit_sources'][0]).write_text('package demo; class Unit { @Test void missing() {} }')
            if mutate=='init':Path(c['init_script']).write_text('changed')
            if mutate=='binding':Path(c['java']).write_text('changed')
            with self.subTest(mutate=mutate),self.assertRaises(ValueError):p.verify(c)

    def test_driver_argv_context_pid_jdk_time_caps_and_numeric_proofs(self):
        for mutate in ('argvjava','argvcaps','tmp','pid','contextjdk','contexttime','launcher','duplicate_driver','duplicate_launcher','daemon_changed'):
            c=self.fixture();q=Path(c['daemon_directory'])/'daemon-100.out.log'
            if mutate=='argvjava':self.edit_log(c,0,'Command: '+c['java'],'Command: /wrong/java')
            if mutate=='argvcaps':self.edit_log(c,0,'-Xmx'+str(c['caps']['driver']['heap']),'-Xmx1')
            if mutate=='tmp':self.edit_log(c,0,'-Djava.io.tmpdir='+c['tmpdir'],'-Djava.io.tmpdir=/wrong')
            if mutate=='pid':q.write_text(q.read_text().replace('pid=100,','pid=200,'))
            if mutate=='contextjdk':q.write_text(q.read_text().replace('javaHome='+c['jdk'],'javaHome=/wrong'))
            if mutate=='contexttime':q.write_text(q.read_text().replace(q.read_text().split(' ',1)[0],'2000-01-01T00:00:00+00:00'))
            if mutate=='duplicate_driver':self.edit_log(c,0,'-Xmx'+str(c['caps']['driver']['heap']),'-Xmx'+str(c['caps']['driver']['heap'])+' -Xmx'+str(c['caps']['driver']['heap']))
            if mutate=='duplicate_launcher':self.edit_log(c,0,'-XX:MaxHeapSize='+str(c['caps']['launcher']['heap']),'-XX:MaxHeapSize='+str(c['caps']['launcher']['heap'])+' -XX:MaxHeapSize='+str(c['caps']['launcher']['heap']))
            if mutate=='daemon_changed':os.utime(q,(1,1))
            if mutate=='launcher':self.edit_log(c,0,'-XX:MaxHeapSize='+str(c['caps']['launcher']['heap']),'-XX:MaxHeapSize=1')
            if mutate in ('pid','contextjdk','contexttime'):os.utime(q,(c['not_before']+11,c['not_before']+11))
            with self.subTest(mutate=mutate),self.assertRaises(ValueError):p.verify(c)

    def test_same_byte_daemon_inode_swap_and_prefix_config_are_rejected(self):
        c=self.fixture();daemon=Path(c['daemon_directory'])/'daemon-100.out.log';real=p.digest;swapped=False
        def digest(path,limit=p.LOG_LIMIT):
            nonlocal swapped
            value=real(path,limit)
            if Path(path)==daemon and not swapped:
                swapped=True;replacement=daemon.with_suffix('.replacement');shutil.copy2(daemon,replacement);os.replace(replacement,daemon)
            return value
        with patch.object(p,'digest',side_effect=digest),self.assertRaisesRegex(ValueError,'changed while reading'):
            p.verify(c)
        c=self.fixture();c['prefix_observers'][0]['config_sha256']='0'*64
        with self.assertRaisesRegex(ValueError,'Config not bound'):p.verify(c)

    def test_unit_server_markers_forks_numeric_and_exact_reports(self):
        for mutate in ('unitmarker','servermarker','unitfork','serverfork','unitnumeric','servernumeric','extra','missing','duplicate','badcase','descriptor','descriptortime'):
            c=self.fixture()
            if mutate in ('unitmarker','servermarker'):
                i=1 if mutate=='unitmarker' else 2;self.edit_log(c,i,'LV_ROLE_CAP','MISSING')
            if mutate=='unitfork':self.edit_log(c,1,'-Xmx'+str(c['caps']['unit']['heap']),'-Xmx1')
            if mutate=='serverfork':self.edit_log(c,2,'Command: '+c['java'],'Command: /wrong/java')
            if mutate=='unitnumeric':
                q=Path(c['jobs'][1]['reports'][0]['path']);q.write_text(q.read_text().replace('-XX:MaxHeapSize='+str(c['caps']['unit']['heap']),'-XX:MaxHeapSize=1'));os.utime(q,(c['not_before']+32,c['not_before']+32))
            if mutate=='servernumeric':self.edit_log(c,2,'-XX:MaxHeapSize='+str(c['caps']['server']['heap']),'-XX:MaxHeapSize=1')
            if mutate=='extra':(Path(c['unit_report_dir'])/'TEST-extra.xml').write_text('extra')
            if mutate=='missing':Path(c['jobs'][1]['reports'][0]['path']).unlink()
            if mutate=='duplicate':c['jobs'][1]['reports']*=2
            if mutate=='badcase':
                q=Path(c['jobs'][1]['reports'][0]['path']);q.write_text(q.read_text().replace('unit0()','foreign()'));os.utime(q,(c['not_before']+32,c['not_before']+32))
            if mutate.startswith('descriptor'):
                q=Path(c['build_root'])/'resources/gametest/fabric.mod.json'
                if mutate=='descriptor':self.save(q,{'entrypoints':{'fabric-gametest':['foreign.Server']}});os.utime(q,(c['not_before']+12,c['not_before']+12))
                else:os.utime(q,(1,1))
            with self.subTest(mutate=mutate),self.assertRaises((ValueError,OSError)):p.verify(c)

    def reseal_freeze(self, c, change):
        path=Path(c['primary_freeze']);f=p.load(path);change(f);self.save(path,f)
        c['primary_freeze_sha256']=p.digest(path)

    def reseal_observer(self, c, row, change):
        cfg=p.load(row['config']);change(cfg);self.save(row['config'],cfg)
        row['config_sha256']=p.digest(row['config'])
        recpath=Path(row['output'])/'receipt.json';rec=p.load(recpath)
        rec.update({key:cfg[key] for key in p.RECEIPT_KEYS});self.save(recpath,rec)
        self.reseal_freeze(c,lambda f:f['tools_sha256'].update({row['config']:row['config_sha256']}))

    def test_complete_ordered_primary_prefix_and_exact_config_mapping(self):
        for mutation in ('omitted-assets','omitted-guard','extra','swap','cross-root','cross-config','wrong-outer'):
            c=self.fixture()
            if mutation=='omitted-assets':c['prefix_observers'].pop()
            if mutation=='omitted-guard':c['prefix_observers'].pop(0)
            if mutation=='extra':c['prefix_observers'].insert(0,dict(c['prefix_observers'][0],name='extra'))
            if mutation=='swap':c['prefix_observers'][0:2]=c['prefix_observers'][1::-1]
            if mutation=='cross-root':self.reseal_freeze(c,lambda f:f.update(root=str(Path(c['root']).parent)))
            if mutation=='cross-config':
                other=self.fixture();row=c['jobs'][0];foreign=other['jobs'][0]
                row.update(config=foreign['config'],config_sha256=foreign['config_sha256'],output=foreign['output'])
            if mutation=='wrong-outer':self.reseal_freeze(c,lambda f:f['plan'][-1]['argv'].__setitem__(-1,c['jobs'][0]['config']))
            with self.subTest(mutation=mutation),self.assertRaises(ValueError):p.verify(c)

    def test_actual_absence_export_and_guard_roles_not_just_names(self):
        for mutation in ('fake-absence','wrong-semantics','wrong-proof','wrong-export','wrong-guard','prefix-order','wrong-receipt'):
            c=self.fixture();row=c['prefix_observers'][1]
            if mutation=='fake-absence':self.reseal_observer(c,row,lambda cfg:cfg['argv'].__setitem__(2,str(Path(c['root'])/'tools/workflow/verify_inputs.py')))
            if mutation=='wrong-semantics':
                cfg=p.load(row['config']);q=Path(cfg['argv'][4]);d=p.load(q);d['run_id']='old';self.save(q,d)
                # Even correctly re-bound control data cannot change the declared run's absence semantics.
                c['bindings'][str(q)]=p.digest(q)
                def alter(cfg):cfg['argv'][6]=p.digest(q);cfg['bindings'][str(q)]=p.digest(q)
                self.reseal_observer(c,row,alter)
            if mutation=='wrong-proof':
                out=Path(row['output']);(out/'stdout.log').write_text('{}')
                rec=p.load(out/'receipt.json');rec['logs']['stdout']['sha256']=p.digest(out/'stdout.log');self.save(out/'receipt.json',rec)
            if mutation=='wrong-export':
                row=c['prefix_observers'][2];self.reseal_observer(c,row,lambda cfg:cfg['argv'].__setitem__(1,str(Path(c['root'])/'tools/java/native_absence.py')))
            if mutation=='wrong-guard':
                row=c['prefix_observers'][0];self.reseal_observer(c,row,lambda cfg:cfg['argv'].__setitem__(1,str(Path(c['root'])/'tools/java/native_absence.py')))
            if mutation=='prefix-order':
                q=Path(row['output'])/'receipt.json';r=p.load(q);r['started_unix']=c['not_before'];self.save(q,r)
            if mutation=='wrong-receipt':c['absence_receipt']=str(Path(c['prefix_observers'][0]['output'])/'receipt.json')
            with self.subTest(mutation=mutation),self.assertRaises(ValueError):p.verify(c)

    def test_report_and_actual_gradle_output_roles_are_canonical(self):
        for mutation in ('build-root','unit-root','unit-file','server-file','project','task','redirect','foreign-init','cwd'):
            c=self.fixture()
            if mutation=='build-root':c['build_root']=str(Path(c['root']).parent/'other-build')
            if mutation=='unit-root':c['unit_report_dir']=c['report_root']
            if mutation=='unit-file':c['jobs'][1]['reports'][0]['path']=str(Path(c['report_root'])/'foreign.xml')
            if mutation=='server-file':c['jobs'][2]['reports'][0]['path']=str(Path(c['report_root'])/'server.xml')
            if mutation in ('project','task','redirect','foreign-init','cwd'):
                row=c['jobs'][0]
                def alter(cfg):
                    if mutation=='project':cfg['argv'][cfg['argv'].index('--project-dir')+1]=c['root']
                    if mutation=='task':cfg['argv'][-1]='test'
                    if mutation=='redirect':cfg['argv'].insert(-2,'-PbuildDir=/foreign')
                    if mutation=='foreign-init':cfg['argv'][cfg['argv'].index('-I')+1]=str(Path(c['root'])/'tools/java/native_absence.py')
                    if mutation=='cwd':cfg['cwd']=str(Path(c['root']).parent)
                self.reseal_observer(c,row,alter)
            with self.subTest(mutation=mutation),self.assertRaises(ValueError):p.verify(c)

    def test_actual_child_private_home_temp_reject_old_missing_and_duplicate_overrides(self):
        for role,i in (('unit',1),('server',2)):
            for key,value in (('user.home','home'),('java.io.tmpdir','tmpdir')):
                for kind in ('old','missing','same-duplicate','old-last','old-first'):
                    c=self.fixture();token='-D'+key+'='+c[value];stale='-D'+key+'=/old/v9/private'
                    replacement=dict(old=stale,missing='',**{'same-duplicate':token+' '+token,'old-last':token+' '+stale,'old-first':stale+' '+token})[kind]
                    out=Path(c['jobs'][i]['output']);log=out/'stdout.log'
                    lines=log.read_text().splitlines(keepends=True)
                    marker="Gradle Test Executor" if role=='unit' else 'net.fabricmc.devlaunchinjector.Main'
                    log.write_text(''.join(line.replace(token,replacement) if marker in line else line for line in lines))
                    rec=p.load(out/'receipt.json');rec['logs']['stdout']['sha256']=p.digest(log);self.save(out/'receipt.json',rec)
                    with self.subTest(role=role,key=key,kind=kind),self.assertRaisesRegex(ValueError,'actual '+role+' '+key):p.verify(c)


class AbsenceTests(unittest.TestCase):
    def fixture(self):
        temp=tempfile.TemporaryDirectory();self.addCleanup(temp.cleanup);root=Path(temp.name)
        home=root/'home';home.mkdir(mode=0o700);tmp=root/'tmp';tmp.mkdir(mode=0o700)
        return dict(version=1,root=str(root),run_id='fixture',absent=[str(root/'fresh')],
                    empty_unit_directory=str(root/'units'),private_empty=[str(home),str(tmp)])

    def test_actual_finite_absence_check_and_reuse_rejection(self):
        c=self.fixture();self.assertEqual(p.native_absence.check(c,'a'*64)['status'],'ABSENCE_PASSED')
        for mutate in ('output','xml','private-reuse','private-mode','symlink','alias-parent'):
            c=self.fixture();root=Path(c['root'])
            if mutate=='output':Path(c['absent'][0]).write_text('old')
            if mutate=='xml':q=Path(c['empty_unit_directory']);q.mkdir();(q/'TEST-old.xml').write_text('old')
            if mutate=='private-reuse':(Path(c['private_empty'][0])/'old').write_text('old')
            if mutate=='private-mode':Path(c['private_empty'][0]).chmod(0o755)
            if mutate=='symlink':Path(c['absent'][0]).symlink_to('missing')
            if mutate=='alias-parent':
                (root/'alias').symlink_to(root/'home',target_is_directory=True);c['absent']=[str(root/'alias/fresh')]
            with self.subTest(mutate=mutate),self.assertRaises(ValueError):p.native_absence.check(c,'a'*64)


if __name__=='__main__':unittest.main()

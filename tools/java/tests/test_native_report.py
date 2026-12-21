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
        self.save(freeze, dict(head_at_freeze='1'*40, head_tree_at_freeze='2'*40, base_ref='3'*40))
        start = time.time()-100
        caps = {role: dict(heap=(64+i*64)*1024*1024, metaspace=16*1024*1024,
                         code=8*1024*1024, direct=4*1024*1024, processors=2)
                for i, role in enumerate(('launcher', 'driver', 'unit', 'server'))}
        c = dict(version=1, root=str(root), head='1'*40, tree='2'*40, base='3'*40,
            bindings={str(java):p.bound_digest(java), str(init):p.bound_digest(init)},
            primary_freeze=str(freeze), primary_freeze_sha256=p.digest(freeze),
            required_cases=str(inventory), required_cases_sha256=p.digest(inventory), unit_sources=unit_sources,
            not_before=start, caps=caps, java=str(java), jdk=str(sdk), tmpdir=str(home/'tmp'), home=str(home/'h'),
            daemon_directory=str(home/'daemon'), jobs=[], prefix_observers=[], absence_receipt='',
            init_script=str(init), init_script_sha256=p.digest(init), run_id='inert-fixture', observer_rss_mib=512,
            build_root=str(build), report_root=str(build), unit_report_dir=str(units))
        node = home / 'node'; node.write_text('inert Node fixture, NEVER execute'); node.chmod(0o700)
        c['bindings'][str(node)] = p.bound_digest(node)
        for helper in (Path(p.__file__), Path(p.jvm_contract.__file__), Path(p.observe.__file__),
                       Path(p.observe.__file__).with_name('runner.py'), Path(p.inputs.__file__),
                       Path(p.__file__).with_name('verify-required-cases.py')):
            c['bindings'][str(helper)] = p.bound_digest(helper)
        Path(c['daemon_directory']).mkdir()
        def flags(role, heap=False):
            a=caps[role]
            return ' '.join((['-Xmx'+str(a['heap'])] if heap else ['-XX:MaxHeapSize='+str(a['heap'])])+
                ['-XX:MaxMetaspaceSize='+str(a['metaspace']), '-XX:ReservedCodeCacheSize='+str(a['code']),
                 '-XX:MaxDirectMemorySize='+str(a['direct']), '-XX:ActiveProcessorCount='+str(a['processors'])])
        def observation(name, text, begin, end, reports=None):
            out=home/name;out.mkdir();(out/'stdout.log').write_text(text);(out/'stderr.log').write_text('')
            cfg=dict(argv=[str(java),'never-executed'], node=str(node), cwd=str(root), output=str(out), bindings=c['bindings'],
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
        for i,name in enumerate(('absence','assets')):
            row=observation(name,'prefix',start+i,start+i+.5);c['prefix_observers'].append(row)
        c['absence_receipt']=str(home/'absence/receipt.json')
        for i,name in enumerate(('compile','unit','server')):
            begin=start+10+i*20;end=begin+10;pid=str(100+i);daemon=Path(c['daemon_directory'])/('daemon-'+pid+'.out.log')
            stamp=datetime.datetime.fromtimestamp(begin+1,datetime.timezone.utc).isoformat()
            daemon.write_text(stamp+' [INFO] start() called on daemon - DefaultDaemonContext[uid=fixture,javaHome='+c['jdk']+',pid='+pid+',daemonOpts='+flags('driver').replace(' ', ',')+',-Djava.io.tmpdir='+c['tmpdir']+']\n')
            os.utime(daemon,(begin+1,begin+1))
            text="Starting process 'Gradle build daemon'. Working directory: "+c['daemon_directory']+' Command: '+c['java']+' '+flags('driver',True)+' -Djava.io.tmpdir='+c['tmpdir']+' org.gradle.launcher.daemon.bootstrap.GradleDaemon 8.12.1\n'
            text+='The client will now receive all logging from the daemon (pid: '+pid+'). The daemon log file: '+str(daemon)+'\n'+flags('launcher')+'\n';reports=[]
            if name=='unit':
                text+='LV_ROLE_CAP role=unit maxHeapSize='+str(caps['unit']['heap'])+'\n'
                text+="Starting process 'Gradle Test Executor 1'. Working directory: "+str(root)+' Command: '+c['java']+' -Xmx'+str(caps['unit']['heap'])+' org.junit.Main\n'
                for j in range(count):
                    q=units/('TEST-Unit-'+str(j)+'.xml');q.write_text('<testsuite tests="1"><testcase classname="demo.Unit" name="unit%d()"/><system-out>%s</system-out></testsuite>'%(j,flags('unit')));os.utime(q,(begin+2,begin+2));reports.append(dict(kind='unit',path=str(q)))
            if name=='server':
                text+='LV_ROLE_CAP role=server maxHeapSize='+str(caps['server']['heap'])+'\n'+flags('server')+'\n'
                text+="Starting process 'command'. Working directory: "+str(root)+' Command: '+c['java']+' net.fabricmc.devlaunchinjector.Main\n'
                q=build/'server.xml';q.write_text('<testsuite tests="1"><testcase classname="demo.Server" name="server"/></testsuite>');os.utime(q,(begin+2,begin+2));reports=[dict(kind='server',path=str(q))]
            c['jobs'].append(observation(name,text,begin,end,reports))
        generated=build/'resources/gametest/fabric.mod.json';generated.parent.mkdir(parents=True);shutil.copyfile(root/'java/src/gametest/resources/fabric.mod.json',generated);os.utime(generated,(start+12,start+12))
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
        with self.assertRaisesRegex(ValueError,'observer config'):p.verify(c)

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


if __name__=='__main__':unittest.main()

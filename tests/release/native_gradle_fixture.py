"""Exercise the real opt-in Gradle hook script with tiny fake producers, offline.

No game compiler, exporter, renderer or release packager is invoked. The Jar tasks
here write only fixture archives; Loom is represented by a tiny fake transform.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'tools/release'))
import native
import prepare

ROOT = Path(__file__).resolve().parents[2]
BUILD = r'''
import groovy.json.JsonOutput
import java.security.MessageDigest

def digest = { byte[] bytes -> MessageDigest.getInstance('SHA-256').digest(bytes).encodeHex().toString() }
def put = { String path, String value -> def f=file(path);f.parentFile.mkdirs();f.text=value;f }
configurations { include }
dependencies { include files('../pinned-1.jar') }
tasks.register('clean', Delete) { delete layout.buildDirectory }
tasks.register('compileJava') {
    ext.source=fileTree('src/main/java')
    ext.destinationDirectory=layout.buildDirectory.dir('classes/java/main')
    doLast { put('build/classes/java/main/example/Fixture.class','fixture named class') }
}
tasks.register('exportCatalog') {
    doLast {
        put('src/generated/resources/data/fixture.json','canonical fixture')
        put('build/lv-generated.json',JsonOutput.toJson(['data/fixture.json':digest('canonical fixture'.bytes)]))
        if (findProperty('fixtureInject')=='generated') put('src/generated/resources/extra.txt','unknown')
    }
}
tasks.register('processResources', Copy) {
    dependsOn 'exportCatalog'
    from 'src/generated/resources'
    into layout.buildDirectory.dir('resources/main')
}
tasks.register('jar', Jar) {
    dependsOn 'compileJava','processResources'
    archiveFileName='named-fixture.jar';destinationDirectory=layout.buildDirectory.dir('dev')
    from layout.buildDirectory.dir('classes/java/main')
    from layout.buildDirectory.dir('resources/main')
    from('../NOTICE') { rename { 'NOTICE_LivingVillages' } }
    from('licenses') { into 'META-INF/living-villages-licenses' }
}
tasks.register('processIncludeJars') {
    inputs.files configurations.include
    ext.outputDirectory=layout.buildDirectory.dir('nested')
    doLast { put('build/nested/pinned-1.jar','transformed fixture dependency') }
}
tasks.register('remapJar', Jar) {
    dependsOn 'jar','processIncludeJars'
    ext.inputFile=tasks.named('jar').flatMap { it.archiveFile }
    ext.nestedJars=files(layout.buildDirectory.dir('nested').map { fileTree(it) })
    archiveFileName='remapped-fixture.jar';destinationDirectory=layout.buildDirectory.dir('libs')
    from layout.buildDirectory.dir('resources/main')
}
tasks.register('build') { dependsOn 'remapJar' }
apply from: project.property('fixtureHook')
// Same filtered-copy ordering as the actual mod. A late details.file access
// would throw UnsupportedOperationException even for this harmless expansion.
tasks.named('processResources') {
    filesMatching('data/fixture.json') { expand(version: 'test') }
}
if (findProperty('fixtureInject') in ['resources','compiler']) {
    def kind=property('fixtureInject')
    tasks.register('injectUnknownFixture') {
        dependsOn(kind=='compiler' ? 'lvRecordReleaseCompiler' : 'processResources')
        doLast { put(kind=='compiler' ? 'build/classes/java/main/Extra.class' : 'build/resources/main/extra.txt','unknown') }
    }
    tasks.named('jar') { dependsOn 'injectUnknownFixture' }
}
'''


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--gradle',required=True);p.add_argument('--java-home',required=True)
    args=p.parse_args()
    with tempfile.TemporaryDirectory(prefix='lv-native-hooks-') as tmp:
        root=Path(tmp)/'fixture'; (root/'java/licenses').mkdir(parents=True)
        for name in ['native.py','prepare.py','source_seal.py']:
            out=root/'tools/release'/name;out.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(ROOT/'tools/release'/name,out)
        (root/'java/src/main/java').mkdir(parents=True)
        (root/'java/src/main/java/Fixture.java').write_text('class Fixture {}')
        (root/'java/build.gradle').write_text(BUILD)
        (root/'java/settings.gradle').write_text("rootProject.name='offline-native-fixture'\n")
        (root/'.gitignore').write_text('java/build/\njava/src/generated/\n.build-cache/\n')
        (root/'NOTICE').write_text('fixture notice')
        dependency=b'pinned fixture dependency';(root/'pinned-1.jar').write_bytes(dependency)
        (root/'java/licenses/interpreter-dependencies.json').write_text(json.dumps({'artifacts':[{'artifact':'pinned-1.jar','bytes':len(dependency),'sha256':prepare.sha256(dependency)}]}))
        for cmd in [['init','-q'],['add','.'],['-c','user.name=Offline Fixture','-c','user.email=fixture@example.invalid','commit','-qm','fixture']]:
            subprocess.run(['git','-C',str(root),*cmd],check=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
        env={**os.environ,'JAVA_HOME':args.java_home,'GRADLE_USER_HOME':str(Path(tmp)/'gradle-cache'),'JAVA_OPTS':'-Xmx64m','PYTHONPYCACHEPREFIX':str(Path(tmp)/'python-cache')}
        for injection in ['none','generated','resources','compiler']:
            state=root/native.STATE
            if state.exists(): shutil.rmtree(state)
            native.reset(root,state)
            argv=['bash',args.gradle,'--offline','--no-daemon','--max-workers=1','-Dorg.gradle.jvmargs=-Xmx256m','clean','build','--rerun-tasks','--no-build-cache',
                  '-PfixtureHook='+str(ROOT/'tools/java/release-inputs.gradle'),'-PfixtureInject='+injection]
            result=subprocess.run(argv,cwd=root/'java',env=env,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=50)
            if injection=='none':
                if result.returncode: sys.stdout.buffer.write(result.stdout);raise RuntimeError('Clean hook fixture failed')
                native.verify(root,state)
            else:
                if not result.returncode: raise RuntimeError('Injected native input accepted: '+injection)
                expected=b'canonical generated resource' if injection=='generated' else b'producer output changed'
                if expected not in result.stdout: sys.stdout.buffer.write(result.stdout);raise RuntimeError('Unexpected fixture failure: '+injection)
            print('Real Gradle offline hook fixture:',injection,'PASS',flush=True)

if __name__=='__main__': main()

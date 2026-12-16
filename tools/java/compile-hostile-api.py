#!/usr/bin/env python3
"""Bounded affected-source javac against existing pinned caches; never Gradle or copying caches.

This checks Java signatures/types only (-proc:none), not mixin application, native
execution, resources, complete source compilation, or the required native gates.
"""
import argparse
import hashlib
import json
import subprocess
import time
from pathlib import Path


def digest(p):
    with p.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dependency-root', type=Path, required=True)
    parser.add_argument('--javac', type=Path, required=True)
    parser.add_argument('--state', type=Path, required=True)
    parser.add_argument('--extra-jar', type=Path, action='append', default=[])
    a = parser.parse_args()
    state = a.state.resolve()
    state.mkdir(parents=True, exist_ok=True)
    (state/'classes').mkdir(exist_ok=True)
    (state/'empty-sourcepath').mkdir(exist_ok=True)
    root = a.dependency_root.resolve()
    jars = sorted((root/'java/.gradle/loom-cache/remapped_mods').rglob('*.jar'))
    named = sorted((root/'java/.gradle/loom-cache/minecraftMaven').rglob('*.jar'))
    jars += named
    jars += a.extra_jar
    jars += sorted((root/'.build-cache/gradle/caches/modules-2/files-2.1').rglob('*.jar'))
    jars = list(dict.fromkeys(p for p in jars if not p.name.endswith(('-sources.jar', '-javadoc.jar'))))
    classes = root/'java/build/classes/java/main'
    if not named or not classes.is_dir():
        raise SystemExit('Missing pinned named cache/classes; no bootstrap or cache copies authorized')
    paths = subprocess.check_output(['git','diff','--name-only','origin/main','--','*.java'],text=True).splitlines()
    paths += subprocess.check_output(['git','ls-files','--others','--exclude-standard','--','*.java'],text=True).splitlines()
    paths = sorted(set(paths))
    command = [str(a.javac.resolve()), '-J-Xint', '-J-XX:ActiveProcessorCount=1', '-J-Xmx64m', '-J-XX:MaxMetaspaceSize=32m', '-J-XX:CompressedClassSpaceSize=16m', '-J-XX:ReservedCodeCacheSize=12m',
               '-J-XX:+UseSerialGC', '-proc:none', '-implicit:none', '--release','21','-encoding','UTF-8',
               '-Xprefer:source', '-sourcepath', str(Path('java/src/main/java').resolve()), '-classpath', ':'.join([str(classes)]+[str(p) for p in jars]),
               '-d', str(state/'classes')] + paths
    (state/'argv.json').write_text(json.dumps(command, indent=2)+'\n')
    binding = {'kind':'AFFECTED_SOURCE_API_CHECK_ONLY','base':subprocess.check_output(['git','rev-parse','origin/main'],text=True).strip(),
               'sources':[{'path':p,'sha256':digest(Path(p))} for p in paths],
               'project_source_closure':[{'path':str(p),'sha256':digest(p)} for p in sorted(Path('java/src/main/java').rglob('*.java'))],
               'dependencies':[{'path':str(p),'sha256':digest(p)} for p in jars],
               'dependency_classes':[{'path':str(p),'sha256':digest(p)} for p in sorted(classes.rglob('*.class'))],
               'javac':{'path':str(a.javac.resolve()),'sha256':digest(a.javac.resolve())}}
    (state/'binding.json').write_text(json.dumps(binding,indent=2)+'\n')
    with (state/'compile.log').open('w') as output:
        process = subprocess.Popen(command,stdout=output,stderr=subprocess.STDOUT)
        started=time.monotonic(); peak=0; violation=None
        while process.poll() is None:
            status=Path(f'/proc/{process.pid}/status')
            try:
                for line in status.read_text().splitlines():
                    if line.startswith('VmRSS:'):peak=max(peak,int(line.split()[1]))
            except FileNotFoundError: pass
            if peak>220*1024 or time.monotonic()-started>50:
                violation='RSS/time guard';process.kill();break
            time.sleep(.01)
        process.wait()
        if violation: output.write('Stopped: '+violation+'\n')
        result=process
    (state/'result.json').write_text(json.dumps({'exit':result.returncode,'source_count':len(paths),'jar_count':len(jars),'monitored_child_peak_rss_kib':peak,'budget_violation':violation,
        'binding_sha256':digest(state/'binding.json'),'log_sha256':digest(state/'compile.log'),'native_execution':False,'mixin_application':False},indent=2)+'\n')
    print((state/'compile.log').read_text())
    print((state/'result.json').read_text())
    return result.returncode


if __name__ == '__main__':
    raise SystemExit(main())

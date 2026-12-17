#!/usr/bin/env python3
"""Explicitly admitted no-op bwrap layout probe. Creates only a tiny fake engine; NEVER BDS."""
import argparse
import errno
import json
import os
from pathlib import Path
import resource
import signal
import sys
import uuid
import traceback
from string import Template

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from tools.bedrock import runner
from tools.bedrock.ns_exec import verify_private_loopback
from tools.bedrock.protocol import EvidenceError, structured_payload
from tools.bedrock.supervisor import supervise
from tools.bedrock.native_directories import prepare_native_directories, validate_native_directories
from tools.bedrock.native_output import NAME as NATIVE_OUTPUT, STATS_NAME, NAMES, inspect_native_output

PREFIX = '[LV26-LAYOUT] '
CHECKS = ['private_net', 'loopback_up', 'private_pid', 'private_proc', 'engine_readonly',
          'host_readonly', 'original_run_alias_readonly', 'run_writable', 'home_writable', 'tmp_writable', 'typed_output_validated','sealed_native_directories','private_config_validated']


class LayoutProtocol:
    """Versionless no-op protocol; never emits or qualifies a native BDS version."""
    def __init__(self, token):
        self.token = token; self.records = []
        self.ready = self.terminal = self.isolated = False
        self.version_seen = True  # Not applicable: no engine is launched.

    def line(self, line):
        if not line.startswith(PREFIX): raise EvidenceError('unexpected no-op output: ' + line[:300])
        row = structured_payload(line[len(PREFIX):])
        if row.get('token') != self.token or self.terminal: raise EvidenceError('wrong no-op identity/terminal')
        if row.get('kind') == 'FATAL': raise EvidenceError('no-op child failure: '+str(row.get('error'))+' '+str(row.get('traceback')))
        if row.get('kind') == 'READY' and not self.ready:
            if row.get('checks') != {k: True for k in CHECKS}: raise EvidenceError('no-op invariant failed')
            self.ready = self.isolated = True
        elif row.get('kind') == 'END' and self.ready:
            self.terminal = True
        else: raise EvidenceError('missing/duplicate no-op sequence')
        self.records.append(row)

    def complete(self):
        if not (self.ready and self.terminal and self.isolated): raise EvidenceError('no-op markers missing')


def denied(path):
    try:
        with Path(path).open('ab') as stream: stream.write(b'UNEXPECTED-WRITE')
    except OSError as exc:
        if exc.errno == errno.EROFS: return True
        raise EvidenceError('write denial did not prove readonly mount: ' + str(exc)) from exc
    raise EvidenceError('readonly write unexpectedly succeeded: ' + str(path))


def inside(args, *, run=Path('/run'), private_tmp=Path('/tmp')):
    token, host_net, host_pidns, sentinel, original_run, marker_sha = args
    network = verify_private_loopback(int(host_net))
    private_pid = os.stat('/proc/self/ns/pid').st_ino != int(host_pidns)
    private_proc = os.stat('/proc/1/ns/pid').st_ino == os.stat('/proc/self/ns/pid').st_ino
    marker = run/'engine/marker.txt'
    if sorted(p.name for p in marker.parent.iterdir()) != ['marker.txt'] or runner.digest(marker) != marker_sha:
        raise EvidenceError('fake marker/layout mismatch')
    checks = {'private_net': network['net_inode'] != int(host_net) and network['interfaces'] == ['lo'],
              'loopback_up': network['loopback_up'], 'private_pid': private_pid, 'private_proc': private_proc,
              'engine_readonly': denied(marker), 'host_readonly': denied(sentinel),
              'original_run_alias_readonly': denied(Path(original_run)/'alias-sentinel')}
    runner.validate_private_properties((run/'server.properties').read_text())
    checks['private_config_validated']=json.loads((run/'allowlist.json').read_text())==[]
    for name, path in [('run_writable',run/'private-write'),('home_writable',run/'home/private-write'),
                       ('tmp_writable',private_tmp/('lv26-layout-'+token))]:
        path.write_text(token); checks[name] = path.read_text() == token
    # A small clearly labelled FAKE output exercises the exact typed-log path.
    # It is never an engine log or evidence of native API startup.
    with (run/NATIVE_OUTPUT).open('x') as stream: stream.write('FAKE NO-OP OUTPUT '+token+'\n')
    with (run/STATS_NAME).open('x') as stream: stream.write('FAKE NO-OP STATISTICS -nan% '+token+'\n')
    output=inspect_native_output(run,capture=True)
    directories=validate_native_directories(run)
    checks['sealed_native_directories']=len(directories)==8
    checks['typed_output_validated']={row['path'] for row in output}==set(NAMES)
    if not all(checks.values()): raise EvidenceError('actual namespace/layout invariant failed')
    def emit(kind, **extra): print(PREFIX+json.dumps({'token':token,'kind':kind,**extra}),flush=True)
    emit('READY',checks=checks,network=network,native_output_fixture=output,native_directories=directories,
         pid_inode=os.stat('/proc/self/ns/pid').st_ino,pid=os.getpid(),marker_sha256=marker_sha,
         scope='REAL NO-OP MOUNT LAYOUT ONLY; NO ENGINE/API EVIDENCE')
    if sys.stdin.readline().strip() != 'layout_go': raise EvidenceError('no-op start command mismatch')
    emit('END')
    if sys.stdin.readline().strip() != 'stop': raise EvidenceError('no-op stop command mismatch')


def probe(attempt):
    # Always makes its OWN fake marker. There is no engine path argument and
    # no path to ns_exec/bedrock_server in the child command.
    if not runner.re.fullmatch(r'[a-zA-Z0-9_-]{1,64}',attempt): raise EvidenceError('invalid attempt')
    root = runner.PROJECT/'.build-cache/issue26/layout-probes'
    for p in [root,*root.parents]:
        if p.is_symlink(): raise EvidenceError('symlink output ancestor')
    scratch=root/attempt;scratch.mkdir(parents=True,mode=0o700)
    run=scratch/'run';engine=scratch/'fake-engine';engine.mkdir();run.mkdir()
    prepare_native_directories(run)
    for directory in ['engine','home','cache']: (run/directory).mkdir()
    marker=engine/'marker.txt';marker.write_text('LV26 FAKE READONLY MARKER\n')
    sentinel=scratch/'host-sentinel';sentinel.write_text('UNRELATED OWNED SENTINEL\n')
    (run/'alias-sentinel').write_text('ORIGINAL ALIAS READONLY\n')
    (run/'server.properties').write_text(Template((runner.TOOLS/'templates/server.properties').read_text()).substitute(WORLD_NAME='noop_only_not_an_engine_world'))
    runner.validate_private_properties((run/'server.properties').read_text())
    runner.write_json(run/'allowlist.json',[])
    inspect_native_output(run,require_absent=True)
    token=str(uuid.uuid4());tmp=Path('/tmp')/('lv26-layout-'+token)
    if tmp.exists(): raise EvidenceError('unexpected host tmp collision')
    before={str(p):runner.digest(p) for p in [marker,sentinel,run/'alias-sentinel']}
    immutable_layout=[row for row in runner.layout_inventory(run) if row['path']!='private-write']
    plan={'engine':str(engine),'run':str(run)}
    argv=runner.mount_argv(plan)+['/usr/bin/python3',str(Path(__file__).resolve()),'--inside',token,
          str(os.stat('/proc/self/ns/net').st_ino),str(os.stat('/proc/self/ns/pid').st_ino),str(sentinel),str(run),runner.digest(marker)]
    limits={'wall_seconds':8,'rss_kib':96*1024,'cpus':2,'log_bytes':64*1024,'stop_seconds':2,'disk_bytes':2*1024*1024}
    receipt={'scope':'REAL NO-OP ONLY; NO BDS','source':runner.source_binding(),'host_tools':runner.host_tools(),
             'argv':argv,'limits':limits,'overall_alarm_seconds':8,'maximum_cleanup_seconds':6,
             'parent_address_space_limit_bytes':128*1024*1024,'marker_sha256':runner.digest(marker),'status':'STARTED',
             'native_output_absent_preflight':True}
    runner.write_json(scratch/'started.json',receipt)
    old={}
    def interrupted(number, frame):
        signal.setitimer(signal.ITIMER_REAL,0);raise EvidenceError('no-op signal '+str(number))
    try:
        resource.setrlimit(resource.RLIMIT_AS,(128*1024*1024,128*1024*1024))
        os.sched_setaffinity(0,sorted(os.sched_getaffinity(0))[:2])
        for number in [signal.SIGINT,signal.SIGTERM,signal.SIGALRM]:old[number]=signal.signal(number,interrupted)
        signal.setitimer(signal.ITIMER_REAL,8)
        log=scratch/'layout.log'
        result=supervise(argv,run,log,LayoutProtocol(token),'layout_go',limits)
        receipt['result']=result;receipt['log_sha256']=runner.digest(log)
        receipt['postguards']={'sentinels_unchanged':all(runner.digest(Path(p))==h for p,h in before.items()),
            'engine_mountpoint_still_empty':not list((run/'engine').iterdir()),'fake_engine_only_marker':sorted(p.name for p in engine.iterdir())==['marker.txt'],
            'host_tmp_absent':not tmp.exists(),
            'source_unchanged':runner.source_binding()==receipt['source'],
            'host_tools_unchanged':runner.host_tools()==receipt['host_tools'],
            'immutable_layout_unchanged':[row for row in runner.layout_inventory(run) if row['path']!='private-write']==immutable_layout,
            'sealed_native_directories_unchanged':validate_native_directories(run)==result['native_directories'],
            'typed_output_fixture_captured':{row['path'] for row in result['native_outputs']}==set(NAMES) and all(row['sha256']==runner.digest(run/row['path']) for row in result['native_outputs']) if result['error'] is None else False,
            'run_writes_match':all((run/p).read_text()==token for p in ['private-write','home/private-write']) if result['error'] is None else False}
        receipt['status']='PASS_NOOP_ONLY' if not result['error'] and all(receipt['postguards'].values()) else 'FAILED_OR_UNSUPPORTED'
    except Exception as exc:
        receipt.update(status='FAILED_OR_UNSUPPORTED',error=str(exc))
    finally:
        signal.setitimer(signal.ITIMER_REAL,0)
        for number,handler in old.items():signal.signal(number,handler)
    runner.write_json(scratch/'result.json',receipt)
    print(json.dumps(receipt,indent=2))
    return 0 if receipt['status']=='PASS_NOOP_ONLY' else 1


if __name__=='__main__':
    if len(sys.argv)>1 and sys.argv[1]=='--inside':
        try:
            inside(sys.argv[2:])
        except Exception as exc:
            print(PREFIX+json.dumps({'token':sys.argv[2],'kind':'FATAL','error':str(exc),
                                    'traceback':traceback.format_exc(limit=8)}),flush=True)
            raise SystemExit(1)
    else:
        parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--attempt',required=True)
        raise SystemExit(probe(parser.parse_args().attempt))

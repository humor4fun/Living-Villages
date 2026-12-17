"""Offline subprocess fixture, never an engine or acceptance result."""
import json
import signal
import sys
import time
mode = sys.argv[1]
identity = {'probe_uuid':'fixture','source_head':'a'*40,'source_tree':'b'*40,
            'runtime_sha256':'c'*64,'declared_module':'2.9.0','stage':'smoke'}
def emit(kind, **extra):
    print('[LV26] '+json.dumps({**identity,'phase':'initial','tick':0,'kind':kind,**extra}), flush=True)
print('Version: 1.26.71.1', flush=True)
print('[LV26-NET] '+json.dumps(dict(host_inode=1,net_inode=2,interfaces=['lo'],loopback_up=True)), flush=True)
if mode == 'orphan':
    import subprocess
    subprocess.Popen([sys.executable,'-c','import time; time.sleep(5)'])
    sys.exit(0)
if mode == 'no-ready': time.sleep(5); sys.exit(0)
if mode == 'overflow': print('x'*70000, flush=True); time.sleep(5); sys.exit(0)
if mode == 'server-error': print('[Scripting][error] failed loader', flush=True); sys.exit(2)
emit('READY')
if mode == 'failed-stop': signal.signal(signal.SIGTERM, signal.SIG_IGN)
for command in sys.stdin:
    if command.strip() == 'stop':
        if mode == 'failed-stop': time.sleep(5)
        sys.exit(0)
    emit('CASE_START', case='stable_import')
    if mode == 'duplicate': emit('CASE_START', case='stable_import')
    if mode == 'missing': continue
    if mode == 'wrong-phase':
        print('[LV26] '+json.dumps({**identity,'phase':'restart','tick':0,'kind':'CASE_END','case':'stable_import','status':'observed'}),flush=True)
        continue
    emit('CASE_END', case='stable_import', status='observed')
    if mode == 'truncated':
        sys.stdout.write('[LV26] {');sys.stdout.flush();sys.exit(0)
    emit('END', status='observed')

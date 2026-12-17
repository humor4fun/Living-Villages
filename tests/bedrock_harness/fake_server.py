"""Offline supervisor fixture, not a Bedrock implementation or native observation."""
import json
import signal
import sys
import time
import os
from pathlib import Path

mode = sys.argv[1]
identity = {"probe_uuid": "fixture", "source_head": "a"*40, "runtime_sha256": "b"*64}
def row(kind, **kw):
    wrapper = '[Scripting][error] ' if mode == 'mixederror' and kind == 'END' else 'spoof ' if mode == 'spoofwrapper' and kind == 'READY' else ''
    if mode.startswith('warn-'):wrapper='[2026-12-17 02:02:37:786 WARN] [Scripting] '
    if mode=='warn-error' and kind=='END':wrapper='[2026-12-17 02:02:37:786 ERROR] [Scripting] '
    print(wrapper + "[LV26] " + json.dumps({**identity, "phase": "initial", "tick": 1, "kind": kind, **kw}), flush=True)
print('[LV26-NET] ' + json.dumps({"host_inode": 1, "net_inode": 2, "interfaces": ["eth0"] if mode == "network" else ["lo"], "loopback_up": True}), flush=True)
print("Version: " + ("9.9.9.9" if mode == "version" else "1.26.71.1"), flush=True)
if mode == "loader":
    print("[Scripting][error] Missing required module", flush=True); sys.exit(1)
if mode.startswith('warn-'):
    Path('Dedicated_Server.txt').write_text('OFFLINE TWO-OUTPUT FIXTURE\n')
    Path('packet-statistics.txt').write_bytes((Path(__file__).parent/'fixtures/packet-statistics-42613.txt').read_bytes())
if mode=='warn-stats-oversize':
    with Path('packet-statistics.txt').open('wb') as stream:stream.truncate(65537)
if mode in ['native-output','native-service-error','native-oversize','native-allowlist-error','native-empty-tree']:
    Path('Dedicated_Server.txt').write_text('OFFLINE FAKE NATIVE OUTPUT\n' if mode!='native-oversize' else 'x'*(1024*1024+1))
if mode=='native-symlink':Path('Dedicated_Server.txt').symlink_to('foreign-fixture')
if mode=='native-directory':Path('Dedicated_Server.txt').mkdir()
if mode=='native-hardlink':
    Path('foreign-fixture').write_text('preserve');os.link('foreign-fixture','Dedicated_Server.txt')
if mode=='native-empty-tree':
    for name in ['development_behavior_packs','development_resource_packs','development_skin_packs','minecraftpe','premium_cache','treatments/treatment_packs2','world_templates']:
        Path(name).mkdir(parents=True,exist_ok=True)
if mode=='native-allowlist-error':
    print('[2026-12-17 01:21:06:361 ERROR] Using an allowlist without online authentication can be dangerous and is not allowed.',flush=True);sys.exit(2)
if mode=='native-service-error':
    print('[2026-12-16 23:54:29:066 ERROR] Could not connect to Minecraft services. This is required to accept connections in online mode.',flush=True)
    sys.exit(3)
row("READY")
if mode == "sleep":
    signal.signal(signal.SIGTERM, signal.SIG_IGN); time.sleep(3); sys.exit()
if mode == "rss":
    payload = bytearray(64*1024*1024); time.sleep(3); sys.exit()
if mode == "flood":
    print("x"*70000, flush=True); time.sleep(1); sys.exit()
if sys.stdin.readline().strip() != "fixture_start": sys.exit(4)
row("CASE_START", case="fixture")
if mode.startswith('warn-'):row('OBS',case='fixture',sample='plain-text stats -nan% is not JSON numeric data')
if mode == "unsupported": row("FATAL", unsupported_required=True); sys.exit(1)
if mode == "truncated":
    sys.stdout.write('[LV26] {"kind":'); sys.stdout.flush(); sys.exit(0)
row("CASE_END", case="fixture", status="observed")
if mode != "missing": row("END", status="observed")
if mode == "missing": sys.exit(0)
if sys.stdin.readline().strip() == "stop": sys.exit(0 if mode != "exit" else 7)
sys.exit(5)

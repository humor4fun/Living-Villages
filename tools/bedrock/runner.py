#!/usr/bin/env python3
"""Owned private BDS probe preparation/execution; explicit admission, no arbitrary console commands."""
import argparse
import hashlib
import json
import os
import platform
from pathlib import Path, PurePosixPath
import re
import shutil
import signal
import stat
import subprocess
from string import Template
import sys
import uuid

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from tools.bedrock.protocol import EvidenceError, Protocol, structured_payload
from tools.bedrock.supervisor import supervise
from tools.bedrock.native_directories import TREE as NATIVE_DIRECTORY_TREE, prepare_native_directories, validate_native_directories
from tools.bedrock.native_output import NAMES as NATIVE_OUTPUTS, POLICIES as OUTPUT_POLICIES, inspect_native_output

PROJECT = Path(__file__).resolve().parents[2]
TOOLS = Path(__file__).resolve().parent


def runtime_limits(stage):
    if stage not in ("smoke", "feature", "restart"):
        raise EvidenceError("unknown probe stage")
    return {"wall_seconds": 90, "overall_alarm_seconds": 240,
            "rss_kib": 4*1024*1024, "cpus": 2, "log_bytes": 2*1024*1024,
            "stop_seconds": 10, "disk_bytes": 128*1024*1024}


def digest(path):
    with open(path, "rb") as stream: return hashlib.file_digest(stream, "sha256").hexdigest()


def relative(value):
    p = PurePosixPath(value)
    if not value or p.is_absolute() or any(x in ("", ".", "..") for x in value.split("/")) or "\\" in value or any(ord(c) < 32 for c in value):
        raise EvidenceError("unsafe relative inventory path")
    return p


def plain(path, directory=False):
    path = Path(path).absolute()
    if ".." in path.parts: raise EvidenceError("parent traversal input")
    for parent in [path, *path.parents]:
        if parent.is_symlink(): raise EvidenceError("symlink input/ancestor: " + str(parent))
    if not (path.is_dir() if directory else path.is_file()): raise EvidenceError("missing plain input: " + str(path))
    return path


def inventory(root):
    root = plain(root, True); result = []
    for p in sorted(root.rglob("*")):
        if p.is_symlink(): raise EvidenceError("symlink in hashed world/runtime")
        if not p.is_file() and not p.is_dir(): raise EvidenceError("special input file")
        if p.is_file() and p.stat().st_nlink != 1: raise EvidenceError("hardlinked input file")
        if p.is_file(): result.append({"path": p.relative_to(root).as_posix(), "bytes": p.stat().st_size, "sha256": digest(p)})
    return result


def inventory_hash(rows): return hashlib.sha256(json.dumps(rows, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def runtime_directories(engine):
    # inventory() has already rejected symlinks throughout this tree.
    return sorted(p.relative_to(engine).as_posix() for p in engine.rglob("*") if p.is_dir())


def verify_engine(engine, supplied, binary_sha, readme_sha):
    engine = plain(engine, True); rows = supplied["files"]
    expected = {}; directories = set(); seen = set()
    for row in rows:
        directory = row["path"].endswith("/")
        path = str(relative(row["path"][:-1] if directory else row["path"]))
        if path in seen: raise EvidenceError("duplicate runtime inventory entry")
        seen.add(path)
        if directory:
            if row.get("bytes") != 0 or "sha256" in row or not stat.S_ISDIR(int(row.get("original_mode", "0"), 8)):
                raise EvidenceError("invalid declared archive directory")
            directories.add(path)
        else: expected[path] = row
    actual = inventory(engine)
    if directories and directories != set(runtime_directories(engine)):
        raise EvidenceError("runtime directory inventory mismatch")
    if set(expected) != {r["path"] for r in actual}: raise EvidenceError("runtime file inventory mismatch")
    for r in actual:
        if r["sha256"] != expected[r["path"]]["sha256"] or r["bytes"] != expected[r["path"]]["bytes"]:
            raise EvidenceError("runtime bytes changed: " + r["path"])
    if digest(engine / "bedrock_server") != binary_sha or digest(engine / "bedrock_server_how_to.html") != readme_sha:
        raise EvidenceError("wrong explicit binary/readme pin")
    props = (engine / "server.properties").read_text()
    for key in ["server-ip", "server-udp-ports", "enable-lan-visibility", "content-log-console-output-enabled"]:
        if not re.search(r"(?m)^\s*(?:#\s*)?" + re.escape(key) + r"=", props):
            raise EvidenceError("unqualified runtime property: " + key)
    return actual


def source_binding():
    def git(*a): return subprocess.check_output(["git", *a], cwd=PROJECT, text=True).strip()
    if git("status", "--porcelain"): raise EvidenceError("source must be committed/clean before preparation")
    paths = sorted(p for p in TOOLS.rglob("*") if p.is_file() and "__pycache__" not in p.parts)
    return {"head": git("rev-parse", "HEAD"), "tree": git("rev-parse", "HEAD^{tree}"),
            "files": [{"path": str(p.relative_to(PROJECT)), "sha256": digest(p)} for p in paths if p.is_file()]}


def output_path(attempt):
    if not re.fullmatch(r"[a-zA-Z0-9_-]{1,64}", attempt): raise EvidenceError("invalid private attempt name")
    root = PROJECT / ".build-cache/bedrock"
    for p in [root, *root.parents]:
        if p.is_symlink(): raise EvidenceError("symlink output ancestor")
    return root / attempt


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x") as stream: json.dump(value, stream, indent=2); stream.write("\n")


def layout_inventory(run):
    validate_native_directories(run)
    inspect_native_output(run)
    rows = []
    # World files evolve only while this run's native process owns them. Seal
    # all preparation files/links separately from the ordinary whole-world hash.
    for p in sorted(run.rglob("*")):
        rel = p.relative_to(run).as_posix()
        if rel.startswith(("worlds/", "evidence/", "home/", "cache/")) or rel in ("plan.json", "plan.sha256", *NATIVE_OUTPUTS):
            continue
        if p.is_symlink(): rows.append({"path": rel, "link": os.readlink(p)})
        elif p.is_file(): rows.append({"path": rel, "sha256": digest(p)})
        elif p.is_dir(): rows.append({"path": rel, "type": "directory"})
        else: raise EvidenceError("special file in sealed layout")
    return rows


def layout_hash(run): return inventory_hash(layout_inventory(run))


def validate_private_properties(text):
    values = {}
    for line in text.splitlines():
        if not line.strip() or line.lstrip().startswith("#"): continue
        if "=" not in line: raise EvidenceError("malformed private property")
        key, value = (s.strip() for s in line.split("=", 1))
        if key in values: raise EvidenceError("duplicate private property: " + key)
        values[key] = value
    for key, expected in {"online-mode":"false", "allow-list":"false", "enable-lan-visibility":"false",
                          "server-ip":"127.0.0.1", "content-log-file-enabled":"false",
                          "content-log-console-output-enabled":"true"}.items():
        if values.get(key) != expected: raise EvidenceError("unsafe private property: " + key)
    return values


def host_tools():
    bwrap = shutil.which("bwrap")
    if not bwrap: raise EvidenceError("bwrap required; no host-network fallback")
    python = Path("/usr/bin/python3").resolve()
    return {"bwrap": {"path": str(Path(bwrap).resolve()), "sha256": digest(bwrap)},
            "namespace_python": {"path": str(python), "sha256": digest(python)},
            "runner_python": {"path": str(Path(sys.executable).resolve()), "sha256": digest(sys.executable), "version": sys.version},
            "host_kernel": platform.uname()._asdict()}


def qualified_smoke(path, version, binary_sha, source):
    path = plain(path)
    receipt = structured_payload(path.read_text())
    planfile = plain(path.parent.parent / "plan.json")
    plan = structured_payload(planfile.read_text())
    if (digest(planfile) != receipt.get("plan_sha256") or plan.get("stage") != "smoke"
        or plan.get("engine_version") != version or plan.get("binary_sha256") != binary_sha
        or plan.get("source") != source):
        raise EvidenceError("smoke source/runtime mismatch")
    phases = receipt.get("phases", [])
    if (receipt.get("status") != "OBSERVED_LINUX_BDS_ONLY" or len(phases) != 1
        or not receipt.get("postguards") or not all(receipt["postguards"].values())):
        raise EvidenceError("smoke did not pass guards")
    phase = phases[0]
    if (phase.get("error") or phase.get("exit") != 0 or not phase.get("clean_stop_waited")
        or not phase.get("stdout_eof") or not phase.get("owned_group_empty")):
        raise EvidenceError("smoke lacks positive exit/EOF/cleanup")
    log = plain(path.parent / "initial.log")
    if digest(log) != phase.get("log_sha256"): raise EvidenceError("smoke raw log changed")
    protocol = Protocol(plan["identity"], version, plan["cases"], "initial")
    for line in log.read_text().splitlines(): protocol.line(line)
    protocol.complete()
    if protocol.records != phase.get("records"): raise EvidenceError("smoke records changed")
    return {"receipt": str(path), "receipt_sha256": digest(path), "plan_sha256": digest(planfile), "log_sha256": digest(log)}


def prepare(args):
    from tools.bedrock.probe import load_probe
    source = source_binding()
    probe_spec, closure = load_probe(PROJECT, args.probe)
    admission = structured_payload(plain(args.preparation_admission).read_text())
    if (admission.get("authority") != "manager" or not admission.get("grant")
        or admission.get("source_head") != source["head"] or admission.get("source_tree") != source["tree"]
        or admission.get("probe_manifest_sha256") != digest(PROJECT / args.probe)
        or admission.get("engine") != str(Path(args.engine).absolute())
        or admission.get("archive_sha256") != args.archive_sha):
        raise EvidenceError("explicit exact-source/input preparation grant required")
    if not re.fullmatch(r"\d+\.\d+\.\d+\.\d+", args.version): raise EvidenceError("explicit native version required")
    for pin in [args.binary_sha, args.readme_sha, args.archive_sha]:
        if not re.fullmatch(r"[a-f0-9]{64}", pin): raise EvidenceError("explicit SHA-256 required")
    engine = plain(args.engine, True); invpath = plain(args.inventory)
    supplied = structured_payload(invpath.read_text()); archive = plain(args.archive)
    if digest(archive) != args.archive_sha or supplied.get("archive_sha256") != args.archive_sha:
        raise EvidenceError("archive bytes/inventory provenance mismatch")
    runtime = verify_engine(engine, supplied, args.binary_sha, args.readme_sha)
    tools = host_tools()
    stage = probe_spec["stage"]
    smoke = None
    if stage != "smoke":
        if not args.smoke_receipt: raise EvidenceError("same-source smoke required")
        smoke = qualified_smoke(args.smoke_receipt, args.version, args.binary_sha, source)
    run = output_path(args.attempt)
    if run.exists(): raise EvidenceError("fresh attempt required")
    run.mkdir(parents=True, mode=0o700)
    inspect_native_output(run, require_absent=True); prepare_native_directories(run)
    probe = str(uuid.uuid4()); pack, script, data = (str(uuid.uuid4()) for _ in range(3))
    world_name = "probe_" + probe.replace("-", "")
    for name in ["engine", "home", "cache", "evidence", "behavior_packs", "config", "worlds/" + world_name]:
        (run / name).mkdir(parents=True, exist_ok=True)
    for child in engine.iterdir():
        if child.name in ["config", "worlds", "server.properties", "permissions.json", "allowlist.json", "behavior_packs"] or probe_spec["schema"]==2 and child.name=="resource_packs": continue
        if child.name in {p.split("/")[0] for p in NATIVE_DIRECTORY_TREE} or child.name in NATIVE_OUTPUTS:
            raise EvidenceError("runtime collides with sealed native output/directory")
        (run / child.name).symlink_to("/run/engine/" + child.name, target_is_directory=child.is_dir())
    for child in plain(engine / "behavior_packs", True).iterdir():
        if child.name == "lv_probe": raise EvidenceError("reserved probe pack in runtime")
        (run / "behavior_packs" / child.name).symlink_to("/run/engine/behavior_packs/" + child.name, target_is_directory=child.is_dir())
    if probe_spec['schema']==2:
        (run/'resource_packs').mkdir(mode=0o700)
        for child in plain(engine/'resource_packs',True).iterdir():
            if child.name=='lv_probe':raise EvidenceError('reserved private resource pack in runtime')
            (run/'resource_packs'/child.name).symlink_to('/run/engine/resource_packs/'+child.name,target_is_directory=child.is_dir())
    target = run / "behavior_packs/lv_probe"; scripts = target / "scripts"; scripts.mkdir(parents=True)
    manifest = structured_payload(Template((TOOLS / "templates/manifest.json").read_text()).substitute(PACK_UUID=pack, SCRIPT_UUID=script, DATA_UUID=data))
    manifest["dependencies"] = [{"module_name": "@minecraft/server", "version": probe_spec["api"]}]
    manifest["header"]["min_engine_version"] = probe_spec["min_engine"]
    write_json(target / "manifest.json", manifest)
    for row in closure:
        dest = scripts / row["target"]; dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(PROJECT / row["path"], dest)
    if probe_spec['schema']==2:
        resource_id=str(uuid.uuid4())
        for row in probe_spec['pack_files']:
            role,rel=row['target'].split('/',1)
            pack_root=target if role=='behavior' else run/'resource_packs/lv_probe'
            dest=pack_root/rel;dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(PROJECT/row['path'],dest)
        if any(row['target'].startswith('resource/') for row in probe_spec['pack_files']):
            write_json(run/'resource_packs/lv_probe/manifest.json',{'format_version':2,'header':{'name':'Private exact production resources','description':'Source-bound native acceptance only','uuid':resource_id,'version':[1,0,0],'min_engine_version':probe_spec['min_engine']},'modules':[{'type':'resources','uuid':str(uuid.uuid4()),'version':[1,0,0]}]})
            manifest['dependencies'].append({'uuid':resource_id,'version':[1,0,0]})
            (target/'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
            write_json(run/'worlds'/world_name/'world_resource_packs.json',[{'pack_id':resource_id,'version':[1,0,0]}])
    identity = {"probe_uuid": probe, "source_head": source["head"], "source_tree": source["tree"],
                "runtime_sha256": args.binary_sha, "declared_module": probe_spec["api"], "stage": stage,
                "probe_sha256": inventory_hash({"spec": probe_spec, "closure": closure})}
    config = {"identity": identity, "max_ticks": probe_spec["max_ticks"],
              "cases": probe_spec["cases"], "restart_cases": probe_spec["restart_cases"]}
    (scripts / "run-config.js").write_text("export const CONFIG=" + json.dumps(config) + ";\n")
    shutil.copyfile(TOOLS / "templates/driver.js", scripts / "driver.js")
    (scripts / "index.js").write_text("import {install} from './driver.js';\nimport {run} from './" + probe_spec["entry"] + "';\ninstall(run);\n")
    write_json(run / "worlds" / world_name / "world_behavior_packs.json", [{"pack_id": pack, "version": [1,0,0]}])
    (run / "server.properties").write_text(Template((TOOLS / "templates/server.properties").read_text()).substitute(WORLD_NAME=world_name))
    validate_private_properties((run / "server.properties").read_text())
    write_json(run / "permissions.json", []); write_json(run / "allowlist.json", [])
    for module in ["default", script]: write_json(run / "config" / module / "permissions.json", {"allowed_modules": ["@minecraft/server"]})
    plan = {"schema": 1, "run": str(run), "engine": str(engine), "engine_version": args.version,
            "binary_sha256": args.binary_sha, "readme_sha256": args.readme_sha,
            "archive": str(archive), "archive_sha256": args.archive_sha, "archive_bytes": archive.stat().st_size,
            "runtime_files": runtime, "runtime_inventory_sha256": inventory_hash(runtime),
            "runtime_directories": runtime_directories(engine), "manager_inventory_sha256": digest(invpath),
            "source": source, "identity": identity, "probe_manifest": args.probe, "probe": probe_spec, "probe_closure": closure,
            "world_name": world_name, "stage": stage, "smoke_qualification": smoke,
            "initial_world_files": inventory(run / "worlds" / world_name),
            "world_directory": world_identity(run / "worlds" / world_name),
            "cases": probe_spec["cases"], "restart_cases": probe_spec["restart_cases"],
            "limits": runtime_limits(stage), "layout_sha256": layout_hash(run), "layout_files": layout_inventory(run),
            "host_tools": tools, "preparation_admission": admission, "native_output_policy": OUTPUT_POLICIES,
            "native_directory_policy": NATIVE_DIRECTORY_TREE, "native_directories": validate_native_directories(run)}
    plan["native_argv"] = execution_argv(plan)
    write_json(run / "plan.json", plan); (run / "plan.sha256").write_text(digest(run / "plan.json") + "\n")
    return plan


def mount_argv(plan):
    bwrap = shutil.which("bwrap")
    if not bwrap: raise EvidenceError("bwrap required; no host-network fallback")
    if any(plain(Path(plan["run"]) / "engine", True).iterdir()):
        raise EvidenceError("private engine mountpoint must be empty")
    # The helper is immutable source at a fixed mount. Only /run and private
    # tmp/proc/dev are writable. No host ports/firewall/default settings changed.
    return [bwrap, "--die-with-parent", "--unshare-user", "--uid", "0", "--gid", "0", "--unshare-net", "--unshare-pid",
            "--ro-bind", "/", "/", "--bind", plan["run"], "/run", "--ro-bind", plan["engine"], "/run/engine",
            "--tmpfs", "/tmp", "--proc", "/proc", "--dev", "/dev", "--chdir", "/run"]


def execution_argv(plan):
    return mount_argv(plan) + ["/usr/bin/python3", str(TOOLS / "ns_exec.py"), str(os.stat("/proc/self/ns/net").st_ino), plan["binary_sha256"], str(os.stat("/proc/self/ns/pid").st_ino)]


def world_identity(world):
    world = plain(world, True)
    info = world.stat()
    if info.st_uid != os.getuid(): raise EvidenceError("foreign world directory")
    if sorted(p.name for p in world.parent.iterdir()) != [world.name]:
        raise EvidenceError("unexpected world sibling")
    return {"device": info.st_dev, "inode": info.st_ino, "uid": info.st_uid}


def validate_restart(plan, previous):
    world = Path(plan["run"]) / "worlds" / plan["world_name"]
    if (previous.get("error") or previous.get("exit") != 0
        or not all(previous.get(k) is True for k in ("clean_stop_waited", "stdout_eof", "owned_group_empty"))
        or previous.get("identity") != plan["identity"] or previous.get("engine_version") != plan["engine_version"]):
        raise EvidenceError("restart lacks exact positive initial phase receipt")
    if world_identity(world) != plan["world_directory"] or inventory(world) != previous["world_after_exit"]:
        raise EvidenceError("whole owned world changed between exit and restart")
    if inspect_native_output(plan["run"], capture=True) != previous["native_outputs"]:
        raise EvidenceError("native output changed between exit and restart")
    if (source_binding() != plan["source"] or layout_hash(Path(plan["run"])) != plan["layout_sha256"]
        or host_tools() != plan["host_tools"] or digest(plain(plan["archive"])) != plan["archive_sha256"]
        or verify_engine(plan["engine"], {"files": plan["runtime_files"]}, plan["binary_sha256"], plan["readme_sha256"]) != plan["runtime_files"]
        or runtime_directories(Path(plan["engine"])) != plan["runtime_directories"]):
        raise EvidenceError("restart immutable source/runtime/probe inputs changed")


def execute(args):
    run = plain(output_path(args.attempt), True)
    if run.stat().st_uid != os.getuid() or run.stat().st_mode & 0o077:
        raise EvidenceError("attempt must be owned and private")
    path = plain(run / "plan.json")
    if digest(path) != args.plan_sha: raise EvidenceError("wrong frozen plan SHA")
    plan = structured_payload(path.read_text()); admission = structured_payload(plain(args.admission).read_text())
    if plan.get("schema") != 1 or plan["world_name"] != "probe_" + plan["identity"]["probe_uuid"].replace("-", ""):
        raise EvidenceError("invalid owned world identity")
    if plan["limits"] != runtime_limits(plan["stage"]) or plan["native_argv"] != execution_argv(plan):
        raise EvidenceError("execution bounds/namespace invocation changed")
    if plan["native_directory_policy"] != NATIVE_DIRECTORY_TREE or validate_native_directories(run) != plan["native_directories"]:
        raise EvidenceError("sealed native directory policy/tree changed")
    if plan["native_output_policy"] != OUTPUT_POLICIES: raise EvidenceError("native output policy changed")
    inspect_native_output(run, require_absent=True)
    validate_private_properties((run / "server.properties").read_text())
    if admission.get("plan_sha256") != args.plan_sha or admission.get("authority") != "manager" or not admission.get("grant"):
        raise EvidenceError("explicit manager plan-bound grant required")
    if plan["run"] != str(run) or source_binding() != plan["source"] or layout_hash(run) != plan["layout_sha256"] or host_tools() != plan["host_tools"]:
        raise EvidenceError("source/path/config changed since preparation")
    if (run / "evidence/execution.json").exists() or any((run / "evidence").iterdir()):
        raise EvidenceError("attempt already used; no automatic retry")
    from tools.bedrock.probe import load_probe
    spec, closure = load_probe(PROJECT, plan["probe_manifest"])
    if spec != plan["probe"] or closure != plan["probe_closure"]:
        raise EvidenceError("probe closure changed")
    expected_identity = {"probe_uuid": str(uuid.UUID(plan["identity"]["probe_uuid"])),
                         "source_head": plan["source"]["head"], "source_tree": plan["source"]["tree"],
                         "runtime_sha256": plan["binary_sha256"], "declared_module": spec["api"],
                         "stage": spec["stage"], "probe_sha256": inventory_hash({"spec": spec, "closure": closure})}
    if (plan["identity"] != expected_identity or plan["cases"] != spec["cases"]
        or plan["restart_cases"] != spec["restart_cases"] or plan["stage"] != spec["stage"]):
        raise EvidenceError("inconsistent frozen probe/source/runtime identity")
    if plan["smoke_qualification"]:
        q = plan["smoke_qualification"]
        if qualified_smoke(q["receipt"], plan["engine_version"], plan["binary_sha256"], plan["source"]) != q:
            raise EvidenceError("smoke qualification changed")
    verify_engine(plan["engine"], {"files": plan["runtime_files"]}, plan["binary_sha256"], plan["readme_sha256"])
    if runtime_directories(Path(plan["engine"])) != plan["runtime_directories"]:
        raise EvidenceError("runtime directories changed since preparation")
    if digest(plain(plan["archive"])) != plan["archive_sha256"]:
        raise EvidenceError("archive changed since preparation")
    if world_identity(run / "worlds" / plan["world_name"]) != plan["world_directory"]: raise EvidenceError("owned world directory replaced")
    if inventory(run / "worlds" / plan["world_name"]) != plan["initial_world_files"]: raise EvidenceError("initial private world changed since freeze")
    receipt = {"plan_sha256": args.plan_sha, "grant": admission, "phases": [], "status": "STARTED",
               "engine_version": plan["engine_version"], "identity": plan["identity"], "scope": "Linux BDS observations only",
               "native_output_absent_preflight": True, "native_output_policy": OUTPUT_POLICIES}
    write_json(run / "evidence/execution.json", receipt)
    try:
        for phase, cases in [("initial", plan["cases"])] + ([("restart", plan["restart_cases"])] if plan["restart_cases"] else []):
            world = run / "worlds" / plan["world_name"]
            if phase == "restart":
                validate_restart(plan, receipt["phases"][-1])
            identity = plan["identity"]
            protocol = Protocol(identity, plan["engine_version"], cases, phase, plan["probe"]["max_ticks"])
            command = "scriptevent lv_probe:driver " + phase
            log = run / "evidence" / (phase + ".log")
            result = supervise(execution_argv(plan), run, log, protocol, command, plan["limits"], allow_existing_native_output=phase=="restart")
            result.update({"identity": identity, "engine_version": plan["engine_version"], "phase": phase, "console_command": command, "log_sha256": digest(log), "world_after_exit": inventory(world)})
            result["world_checkpoint_sha256"] = inventory_hash(result["world_after_exit"]); receipt["phases"].append(result)
            if result["error"]: raise EvidenceError(result["error"])
        receipt["status"] = "OBSERVED_LINUX_BDS_ONLY"
        if plan['probe'].get('native_inspection'):
            receipt['required_independent_native_inspection']=plan['probe']['native_inspection']
            receipt['native_components_qualified']=False  # Only the separately admitted DB/NBT reader may certify these.

    except Exception as exc:
        receipt["status"] = "FAILED"; receipt["error"] = str(exc)
    # Capture postguards on failure too. A service/loader failure never becomes
    # success merely because its native log is a permitted output.
    receipt["postguards"] = {}
    try:
        receipt["native_directories"] = validate_native_directories(run)
        receipt["postguards"]["native_directories"] = receipt["native_directories"] == plan["native_directories"]
    except Exception as exc:
        receipt["postguards"]["native_directories"] = False
        receipt.setdefault("postguard_errors", {})["native_directories"] = str(exc)
    for name, check in {"source":lambda: source_binding()==plan["source"],
                        "layout":lambda: layout_hash(run)==plan["layout_sha256"],
                        "host_tools":lambda: host_tools()==plan["host_tools"],
                        "runtime_directories":lambda: runtime_directories(Path(plan["engine"]))==plan["runtime_directories"],
                        "archive":lambda: digest(plain(plan["archive"]))==plan["archive_sha256"],
                        "engine_full_runtime":lambda: verify_engine(plan["engine"], {"files":plan["runtime_files"]}, plan["binary_sha256"], plan["readme_sha256"])==plan["runtime_files"]}.items():
        try: receipt["postguards"][name] = check()
        except Exception as exc: receipt["postguards"][name] = False; receipt.setdefault("postguard_errors", {})[name] = str(exc)
    try:
        receipt["native_outputs"] = inspect_native_output(run, capture=True)
        receipt["postguards"]["native_output"] = True
    except Exception as exc: receipt["postguards"]["native_output"] = False; receipt.setdefault("postguard_errors", {})["native_output"] = str(exc)
    if not all(receipt["postguards"].values()):
        receipt["status"] = "FAILED"; receipt.setdefault("error", "post-run immutable input/native output check failed")
    # Keep STARTED receipt immutable. Final receipt is a new file, never a replay.
    write_json(run / "evidence/result.json", receipt)
    if receipt["status"] == "FAILED": raise EvidenceError(receipt["error"])
    return receipt


def main():
    parser = argparse.ArgumentParser(description=__doc__); sub = parser.add_subparsers(dest="action", required=True)
    prep = sub.add_parser("prepare"); prep.add_argument("--attempt", required=True); prep.add_argument("--engine", required=True)
    prep.add_argument("--version", required=True); prep.add_argument("--binary-sha", required=True); prep.add_argument("--readme-sha", required=True)
    prep.add_argument("--archive", required=True); prep.add_argument("--archive-sha", required=True)
    prep.add_argument("--inventory", required=True); prep.add_argument("--probe", required=True)
    prep.add_argument("--smoke-receipt"); prep.add_argument("--preparation-admission", required=True)
    run = sub.add_parser("execute"); run.add_argument("--attempt", required=True); run.add_argument("--plan-sha", required=True); run.add_argument("--admission", required=True)
    args = parser.parse_args()
    previous = {}
    def interrupted(number, frame):
        # Disarm before unwinding so owned-process cleanup can finish. The
        # two-phase budget reserves thirty seconds per phase for cleanup.
        signal.setitimer(signal.ITIMER_REAL, 0)
        raise EvidenceError("runner interrupted by signal " + str(number))
    try:
        if args.action == "execute":
            for number in [signal.SIGINT, signal.SIGTERM, signal.SIGALRM]:
                previous[number] = signal.signal(number, interrupted)
            frozen = structured_payload(plain(output_path(args.attempt) / "plan.json").read_text())
            signal.setitimer(signal.ITIMER_REAL, runtime_limits(frozen["stage"])["overall_alarm_seconds"])
        result = prepare(args) if args.action == "prepare" else execute(args)
        print(json.dumps({"attempt": args.attempt, "status": result.get("status", "PREPARED_NOT_EXECUTED"),
                          "plan_sha256": digest(output_path(args.attempt) / "plan.json"),
                          "source_head": result.get("source", {}).get("head", result.get("identity", {}).get("source_head"))}, indent=2))
    except Exception as exc: print("BEDROCK REFUSED: " + str(exc), file=sys.stderr); return 1
    finally:
        if previous:
            signal.setitimer(signal.ITIMER_REAL, 0)
            for number, handler in previous.items(): signal.signal(number, handler)
    return 0


if __name__ == "__main__": raise SystemExit(main())

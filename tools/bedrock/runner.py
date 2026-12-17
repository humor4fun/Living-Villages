#!/usr/bin/env python3
"""LV26 private BDS preparation/execution. No download, install, host networking or crash mode."""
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
from tools.bedrock.protocol import EvidenceError, Protocol
from tools.bedrock.structure import empty_structure
from tools.bedrock.supervisor import supervise
from tools.bedrock.native_directories import TREE as NATIVE_DIRECTORY_TREE, prepare_native_directories, validate_native_directories
from tools.bedrock.native_output import NAMES as NATIVE_OUTPUTS, POLICIES as OUTPUT_POLICIES, inspect_native_output

PROJECT = Path(__file__).resolve().parents[2]
TOOLS = Path(__file__).resolve().parent
STABLE = ["stable_import"]
NATIVE = ["capacity", "native_vessel_staging", "basin_1", "basin_20", "basin_21", "basin_40", "aba_command",
          "aba_permutation", "flow_liner", "two_sources", "collision", "piston", "unload_reload", "checkpoint"]


def runtime_limits(stage):
    # Smoke's ninety-second overall alarm reserves thirty seconds for the
    # three bounded stop/TERM/KILL waits. No engine execution may exceed120s.
    short = stage in ("smoke", "capacity")
    return {"wall_seconds": 90 if short else 120 if stage == "custody-reload" else 240,
            "overall_alarm_seconds": 90 if short else 300 if stage == "custody-reload" else 540,
            "cleanup_reserve_seconds": 30 if short else 60,
            "rss_kib": 4*1024*1024, "cpus": 2,
            "log_bytes": (2 if short else 8)*1024*1024,
            "stop_seconds": 10 if short else 20,
            "disk_bytes": (128 if short else 256)*1024*1024}


def digest(path):
    with open(path, "rb") as stream: return hashlib.file_digest(stream, "sha256").hexdigest()


def relative(value):
    p = PurePosixPath(value)
    if not value or p.is_absolute() or any(x in ("", ".", "..") for x in value.split("/")) or "\\" in value or any(ord(c) < 32 for c in value):
        raise EvidenceError("unsafe relative inventory path")
    return p


def plain(path, directory=False):
    path = Path(path).absolute()
    for parent in [path, *path.parents]:
        if parent.is_symlink(): raise EvidenceError("symlink input/ancestor: " + str(parent))
    if not (path.is_dir() if directory else path.is_file()): raise EvidenceError("missing plain input: " + str(path))
    return path


def inventory(root):
    root = plain(root, True); result = []
    for p in sorted(root.rglob("*")):
        if p.is_symlink(): raise EvidenceError("symlink in hashed world/runtime")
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
    paths = sorted([*TOOLS.glob("*.py"), *TOOLS.glob("templates/*"),
                    PROJECT / "tests/bedrock/moat-capacity-fixture.js",
                    PROJECT / "packs/living_villages_bp/scripts/moat-vessels.js",
                    PROJECT / "packs/living_villages_bp/scripts/moat-claims.js",
                    PROJECT / "packs/living_villages_bp/scripts/moat-native-custody.js"])
    return {"head": git("rev-parse", "HEAD"), "tree": git("rev-parse", "HEAD^{tree}"),
            "files": [{"path": str(p.relative_to(PROJECT)), "sha256": digest(p)} for p in paths if p.is_file()]}


def output_path(attempt):
    if not re.fullmatch(r"[a-zA-Z0-9_-]{1,64}", attempt): raise EvidenceError("invalid private attempt name")
    root = PROJECT / ".build-cache/issue26/bds"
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
    path = plain(path); receipt = json.loads(path.read_text())
    planfile = plain(path.parent.parent / "plan.json"); plan = json.loads(planfile.read_text())
    if digest(planfile) != receipt.get("plan_sha256") or plan.get("stage") != "smoke" or plan.get("engine_version") != version or plan.get("binary_sha256") != binary_sha or plan.get("source") != source:
        raise EvidenceError("smoke qualification source/runtime binding mismatch")
    phases = receipt.get("phases", [])
    if receipt.get("status") != "OBSERVED_LINUX_BDS_ONLY" or len(phases) != 1 or not phases[0].get("clean_stop_waited") or phases[0].get("error") or phases[0].get("exit") != 0:
        raise EvidenceError("smoke qualification was not completed")
    log = plain(path.parent / "initial.log")
    if digest(log) != phases[0].get("log_sha256"): raise EvidenceError("smoke log changed")
    identity = {k: plan["identity"][k] for k in ["probe_uuid", "source_head", "source_tree", "runtime_sha256", "declared_module", "stage"]}
    protocol = Protocol(identity, version, STABLE, "initial")
    for line in log.read_text().splitlines(): protocol.line(line)
    protocol.complete()
    return {"receipt": str(path), "receipt_sha256": digest(path), "plan_sha256": digest(planfile), "log_sha256": digest(log)}


def qualified_api(path, pin, version, binary_sha):
    """Pinned manager evidence qualifies only its old native clone contract.

    This is explicit cross-source lineage, never passing evidence for new code.
    """
    path=plain(path)
    if not re.fullmatch(r"[a-f0-9]{64}", pin or "") or digest(path)!=pin:
        raise EvidenceError("wrong explicit API qualification hash")
    evidence=json.loads(path.read_text());result=evidence["actual_result"]
    if evidence.get("scope")!="ACTUAL_LINUX_BDS_STABLE_2_9_IMPORT_AND_NATIVE_ITEM_CLONE_SMOKE_ONLY":
        raise EvidenceError("wrong API qualification evidence scope")
    identity=result["identity"];phases=result["phases"]
    if evidence.get("actual_outer_exit")!=0 or not evidence.get("owned_waited") or result.get("status")!="OBSERVED_LINUX_BDS_ONLY" or result.get("engine_version")!=version:
        raise EvidenceError("API qualification incomplete/wrong engine")
    if identity.get("stage")!="smoke" or identity.get("declared_module")!="2.9.0" or identity.get("runtime_sha256")!=binary_sha or len(phases)!=1:
        raise EvidenceError("API qualification scope/runtime mismatch")
    phase=phases[0]
    if phase.get("exit")!=0 or phase.get("error") or not phase.get("clean_stop_waited") or not result.get("postguards") or not all(result["postguards"].values()):
        raise EvidenceError("API qualification failed native exit/guards")
    logs=[r for r in evidence["archive"] if r["path"].endswith("/actual-run/evidence/initial.log")]
    if len(logs)!=1:raise EvidenceError("ambiguous archived API log")
    log=plain(logs[0]["path"])
    if digest(log)!=logs[0]["sha256"] or digest(log)!=phase["log_sha256"]:raise EvidenceError("API qualification log changed")
    fields={k:identity[k] for k in ["probe_uuid","source_head","source_tree","runtime_sha256","declared_module","stage"]}
    protocol=Protocol(fields,version,STABLE,"initial")
    for line in log.read_text().splitlines():protocol.line(line)
    protocol.complete()
    if protocol.records!=phase["records"]:raise EvidenceError("archived API record mismatch")
    cases=[r for r in protocol.records if r.get("kind")=="CASE_END"]
    observation=cases[0]["observation"]
    if observation.get("consoleSourceEntityPresent") is not False or observation.get("sample")!=observation.get("clone") or observation.get("sample",{}).get("typeId")!="minecraft:water_bucket":
        raise EvidenceError("API clone observation mismatch")
    sample=observation["sample"]
    if (sample.get("amount"),sample.get("maxAmount"),sample.get("weight"))!=(1,1,64) or observation.get("method",{}).get("type")!="function":
        raise EvidenceError("API native water vessel contract mismatch")
    return {"qualification":str(path),"sha256":pin,"raw_log_sha256":digest(log),
            "qualified_source_head":identity["source_head"],"qualified_source_tree":identity["source_tree"],
            "scope":"stable2.9 import/console/no-actor/native water clone on this engine only",
            "new_source_requires_native_run":True,"minimum_engine_qualified":False}


def qualified_capacity(path, pin, independent, independent_pin, raw_log, version, binary_sha):
    """Explicit old-source capacity lineage; never authority for a new run."""
    if not all([path,pin,independent,independent_pin,raw_log]):
        raise EvidenceError("custody-reload requires explicit pinned capacity qualification and raw log")
    path=plain(path); independent=plain(independent); raw_log=plain(raw_log)
    for file, expected in [(path,pin),(independent,independent_pin)]:
        if not re.fullmatch(r"[a-f0-9]{64}",expected or "") or digest(file)!=expected:
            raise EvidenceError("capacity qualification hash changed")
    q=json.loads(path.read_text()); audit=json.loads(independent.read_text())
    guards={"native_directories","source","layout","host_tools","runtime_directories","archive","engine_full_runtime","native_output"}
    if (q.get("status")!="QUALIFIED_CAPACITY_NATIVE_VESSEL_STAGING_ONLY" or
        q.get("actual_outer_exit")!=0 or q.get("native_exit")!=0 or q.get("owned_wait") is not True or q.get("clean_stop_waited") is not True or
        set(q.get("postguards",{}))!=guards or any(v is not True for v in q["postguards"].values())):
        raise EvidenceError("capacity qualification incomplete/failed guards")
    if (audit.get("status")!="INDEPENDENT_QUALIFIED_CAPACITY_AND_PRIVATE_STAGING_ONLY" or
        audit.get("manager_qualification_sha256")!=pin or audit.get("head")!=q.get("head") or
        audit.get("plan_sha256")!=q.get("plan_sha256") or audit.get("actual_handle")!=q.get("actual_handle") or
        audit.get("actual_exit")!=0 or audit.get("native_exit")!=0 or audit.get("owned_waited") is not True or audit.get("clean_stop_waited") is not True or
        audit.get("raw_log_sha256")!=digest(raw_log) or audit.get("raw_log_bytes")!=raw_log.stat().st_size):
        raise EvidenceError("independent capacity/raw evidence mismatch")
    observations=q.get("capacity_observations",[])
    if len(observations)!=2: raise EvidenceError("capacity observations missing")
    identity={k:observations[0][k] for k in ["probe_uuid","source_head","source_tree","runtime_sha256","declared_module","stage"]}
    if identity["stage"]!="capacity" or identity["source_head"]!=q["head"] or identity["runtime_sha256"]!=binary_sha or identity["declared_module"]!="2.9.0":
        raise EvidenceError("capacity source/runtime mismatch")
    protocol=Protocol(identity,version,["capacity","native_vessel_staging"],"initial")
    for line in raw_log.read_text().splitlines(): protocol.line(line)
    protocol.complete()
    if [r for r in protocol.records if r["kind"]=="CASE_END"]!=observations:
        raise EvidenceError("capacity raw observations mismatch")
    return {"qualification":str(path),"sha256":pin,"independent":str(independent),"independent_sha256":independent_pin,
            "raw_log":str(raw_log),"raw_log_sha256":digest(raw_log),"qualified_source_head":identity["source_head"],
            "qualified_source_tree":identity["source_tree"],"plan_sha256":q["plan_sha256"],
            "scope":"one filled vessel per storage item; native private staging only",
            "new_source_requires_native_run":True,"reload_qualified":False,"paid_backend_qualified":False}


def prepare(args):
    source = source_binding()
    if not re.fullmatch(r"\d+\.\d+\.\d+\.\d+", args.version): raise EvidenceError("explicit native version required")
    for pin in [args.binary_sha, args.readme_sha, args.archive_sha]:
        if not re.fullmatch(r"[a-f0-9]{64}", pin): raise EvidenceError("explicit SHA-256 required")
    engine = plain(args.engine, True); invpath = plain(args.inventory)
    supplied = json.loads(invpath.read_text()); archive = plain(args.archive)
    if digest(archive) != args.archive_sha or supplied.get("archive_sha256") != args.archive_sha:
        raise EvidenceError("archive bytes/inventory provenance mismatch")
    runtime = verify_engine(engine, supplied, args.binary_sha, args.readme_sha)
    capacity = None
    if args.stage == "custody-reload":
        capacity = qualified_capacity(args.capacity_qualification,args.capacity_qualification_sha,
            args.capacity_independent,args.capacity_independent_sha,args.capacity_log,args.version,args.binary_sha)
    tools = host_tools()
    run = output_path(args.attempt)
    if run.exists(): raise EvidenceError("fresh empty attempt required; no retry/resume overwrite")
    # GameTest activation must be an explicitly attested pristine disposable
    # fixture, not guessed NBT experiment bits or a copied real-user world.
    fixture = None
    if args.stage == "gametest":
        if not args.gametest_version or not args.fixture or not args.fixture_manifest:
            raise EvidenceError("GameTest stage needs exact module binding and legitimate activated fixture")
        fixture = json.loads(plain(args.fixture_manifest).read_text())
        if fixture.get("purpose") != "lv26-disposable-beta-world" or fixture.get("engine_version") != args.version or fixture.get("gametest_module_version") != args.gametest_version:
            raise EvidenceError("unqualified Beta/GameTest world fixture")
        if inventory(plain(args.fixture, True)) != fixture.get("files"):
            raise EvidenceError("activated fixture bytes differ")
    smoke = None
    if args.stage != "smoke":
        if getattr(args,"api_qualification",None):
            smoke=qualified_api(args.api_qualification,args.api_qualification_sha,args.version,args.binary_sha)
        else:
            if not getattr(args, "smoke_receipt", None): raise EvidenceError("qualify stable 2.9 smoke before native/GameTest stages")
            smoke = qualified_smoke(args.smoke_receipt, args.version, args.binary_sha, source)
    run.mkdir(parents=True, mode=0o700)
    inspect_native_output(run, require_absent=True)
    prepare_native_directories(run)
    probe = str(uuid.uuid4()); pack, script, data = (str(uuid.uuid4()) for _ in range(3))
    world_name = "moat_" + probe.replace("-", "")
    for name in ["engine", "home", "cache", "evidence", "behavior_packs", "config", "worlds/" + world_name]: (run / name).mkdir(parents=True, exist_ok=True)
    for child in engine.iterdir():
        if child.name in ["config", "worlds", "server.properties", "permissions.json", "allowlist.json", "behavior_packs"]: continue
        if child.name in {p.split("/")[0] for p in NATIVE_DIRECTORY_TREE}: raise EvidenceError("runtime asset collides with sealed native directory")
        if child.name in NATIVE_OUTPUTS: raise EvidenceError("runtime contains pretend native output input")
        (run / child.name).symlink_to("/run/engine/" + child.name, target_is_directory=child.is_dir())
    for child in (engine / "behavior_packs").iterdir():
        if child.name == "lv26_probe": raise EvidenceError("reserved probe pack name in runtime")
        (run / "behavior_packs" / child.name).symlink_to("/run/engine/behavior_packs/" + child.name, target_is_directory=child.is_dir())
    target = run / "behavior_packs/lv26_probe"; scripts = target / "scripts"; scripts.mkdir(parents=True)
    manifest = json.loads(Template((TOOLS / "templates/manifest.json").read_text()).substitute(PACK_UUID=pack, SCRIPT_UUID=script, DATA_UUID=data))
    if args.stage == "gametest": manifest["dependencies"].append({"module_name": "@minecraft/server-gametest", "version": args.gametest_version})
    write_json(target / "manifest.json", manifest)
    for name in ["stable.js", "gametest.js"]: (scripts / name).write_bytes((TOOLS / "templates" / name).read_bytes())
    (scripts / "fixture-area.js").write_bytes((TOOLS / "templates/fixture-area.js").read_bytes())
    (scripts / "moat-capacity-fixture.js").write_bytes((PROJECT / "tests/bedrock/moat-capacity-fixture.js").read_bytes())
    for name in ["moat-vessels.js","moat-claims.js","moat-native-custody.js"]:
        (scripts/name).write_bytes((PROJECT/"packs/living_villages_bp/scripts"/name).read_bytes())
    config = {"probe_uuid": probe, "source_head": source["head"], "source_tree": source["tree"],
              "runtime_sha256": args.binary_sha, "declared_module": "2.9.0", "stage": args.stage,
              "max_ticks": 1200 if args.stage in ("smoke","capacity") else 2400 if args.stage=="custody-reload" else 4000, "gametest_version": args.gametest_version, "capacity_lineage": capacity}
    (scripts / "run-config.js").write_text("export const CONFIG=" + json.dumps(config) + ";\n")
    (scripts / "index.js").write_text("import './stable.js';\n" + ("import './gametest.js';\n" if args.stage == "gametest" else ""))
    if fixture:
        world = run / "worlds" / world_name
        for row in fixture["files"]:
            dest = world / str(relative(row["path"])); dest.parent.mkdir(parents=True, exist_ok=True); shutil.copyfile(Path(args.fixture) / row["path"], dest)
        structure = target / "structures/lv26/empty.mcstructure"; structure.parent.mkdir(parents=True); structure.write_bytes(empty_structure())
    activation = run / "worlds" / world_name / "world_behavior_packs.json"
    activation.write_text(json.dumps([{"pack_id": pack, "version": [1, 0, 0]}]) + "\n")
    (run / "server.properties").write_text(Template((TOOLS / "templates/server.properties").read_text()).substitute(WORLD_NAME=world_name))
    validate_private_properties((run / "server.properties").read_text())
    write_json(run / "permissions.json", []); write_json(run / "allowlist.json", [])
    write_json(run / "config/default/permissions.json", {"allowed_modules": ["@minecraft/server"]})
    write_json(run / "config" / script / "permissions.json", {"allowed_modules": ["@minecraft/server"] + (["@minecraft/server-gametest"] if fixture else [])})
    plan = {"schema": 1, "run": str(run), "engine": str(engine), "engine_version": args.version,
            "binary_sha256": args.binary_sha, "readme_sha256": args.readme_sha,
            "archive": str(archive), "archive_sha256": args.archive_sha, "archive_bytes": archive.stat().st_size,
            "runtime_files": runtime, "runtime_inventory_sha256": inventory_hash(runtime),
            "runtime_directories": runtime_directories(engine),
            "manager_inventory_sha256": digest(invpath), "source": source, "identity": config,
            "world_name": world_name, "stage": args.stage, "fixture": fixture, "smoke_qualification": smoke, "capacity_qualification": capacity,
            "fixture_input": str(plain(args.fixture, True)) if fixture else None,
            "fixture_manifest_sha256": digest(args.fixture_manifest) if fixture else None,
            "initial_world_files": inventory(run / "worlds" / world_name),
            "cases": STABLE if args.stage == "smoke" else ["capacity","native_vessel_staging"] if args.stage=="capacity" else ["native_custody_checkpoint"] if args.stage=="custody-reload" else NATIVE if args.stage == "native" else ["simulated_bucket_actions"],
            "restart_cases": ["native_custody_reload"] if args.stage=="custody-reload" else ["checkpoint_reload"] if args.stage == "native" else [],
            "limits": runtime_limits(args.stage),
            "layout_sha256": layout_hash(run), "layout_files": layout_inventory(run), "host_tools": tools,
            "executed": False}
    inspect_native_output(run, require_absent=True)
    plan["native_output_policy"] = OUTPUT_POLICIES
    plan["native_directory_policy"] = NATIVE_DIRECTORY_TREE
    plan["native_directories"] = validate_native_directories(run)
    if args.stage == "smoke":
        plan["expected_evidence"] = {
            "version": args.version, "declared_module": "@minecraft/server@2.9.0",
            "namespace": "different host/net inode; interfaces exactly lo; private loopback up",
            "records": ["READY", "CASE_START stable_import", "CASE_END stable_import observed", "END observed"],
            "ready_methods": {"itemConstructor": "function", "scriptEvent": "function"},
            "api_observations": {"consoleSourceEntityPresent": False, "sample_type": "minecraft:water_bucket",
                                 "sample_amount": 1, "name": "LV26 water original 0",
                                 "lore": ["Native original vessel", probe], "dynamic_property": {"lv26:original": probe+":water:0"},
                                 "clone": "actual ItemStack.clone method/signature and matching observable sample metadata"},
            "completion": "console stop, awaited exit0, no errors/limits or missing markers; read actual API observations",
            "reject": ["loader/script/native errors before marker parsing", "unknown console wrapper",
                       "wrong source/runtime/version/phase", "missing/duplicate/truncated records", "unsupported required API",
                       "RSS/disk/log/tick/wall bound or accounting error", "stop did not exit cleanly"],
            "excluded": ["GameTest/Beta/SimulatedPlayer", "paid moat backend", "flow/bucket-event ownership",
                         "save/restart/crash durability", "physical client/device acceptance"]}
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
    return mount_argv(plan) + ["/usr/bin/python3", str(TOOLS / "ns_exec.py"), str(os.stat("/proc/self/ns/net").st_ino), plan["binary_sha256"]]


def capacity_lineage_unchanged(plan):
    if plan["stage"]!="custody-reload": return True
    q=plan.get("capacity_qualification")
    if not q: raise EvidenceError("custody-reload missing capacity lineage")
    return qualified_capacity(q["qualification"],q["sha256"],q["independent"],q["independent_sha256"],
                              q["raw_log"],plan["engine_version"],plan["binary_sha256"])==q


def execute(args):
    run = plain(output_path(args.attempt), True); path = plain(run / "plan.json")
    if digest(path) != args.plan_sha: raise EvidenceError("wrong frozen plan SHA")
    plan = json.loads(path.read_text()); admission = json.loads(plain(args.admission).read_text())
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
    verify_engine(plan["engine"], {"files": plan["runtime_files"]}, plan["binary_sha256"], plan["readme_sha256"])
    if runtime_directories(Path(plan["engine"])) != plan["runtime_directories"]:
        raise EvidenceError("runtime directories changed since preparation")
    if digest(plain(plan["archive"])) != plan["archive_sha256"]:
        raise EvidenceError("archive changed since preparation")
    if inventory(run / "worlds" / plan["world_name"]) != plan["initial_world_files"]: raise EvidenceError("initial private world changed since freeze")
    if not capacity_lineage_unchanged(plan): raise EvidenceError("capacity lineage changed since preparation")
    receipt = {"plan_sha256": args.plan_sha, "grant": admission, "phases": [], "status": "STARTED",
               "engine_version": plan["engine_version"], "identity": plan["identity"], "scope": "Linux BDS observations only",
               "native_output_absent_preflight": True, "native_output_policy": OUTPUT_POLICIES}
    write_json(run / "evidence/execution.json", receipt)
    try:
        for phase, cases in [("initial", plan["cases"])] + ([("restart", plan["restart_cases"])] if plan["restart_cases"] else []):
            world = run / "worlds" / plan["world_name"]
            if phase == "restart":
                if inventory(world) != receipt["phases"][-1]["world_after_exit"]: raise EvidenceError("whole world changed between clean exit and restart")
                if inspect_native_output(run, capture=True) != receipt["phases"][-1]["native_outputs"]:
                    raise EvidenceError("native output changed between exit and restart")
            identity = {k: plan["identity"][k] for k in ["probe_uuid", "source_head", "source_tree", "runtime_sha256", "declared_module", "stage"]}
            protocol = Protocol(identity, plan["engine_version"], cases, phase)
            command = "gametest run lv26:qualified" if plan["stage"] == "gametest" else "scriptevent lv26:driver " + ("resume" if phase == "restart" else "start")
            log = run / "evidence" / (phase + ".log")
            result = supervise(execution_argv(plan), run, log, protocol, command, plan["limits"], allow_existing_native_output=phase=="restart")
            result.update({"phase": phase, "console_command": command, "log_sha256": digest(log), "world_after_exit": inventory(world)})
            result["world_checkpoint_sha256"] = inventory_hash(result["world_after_exit"]); receipt["phases"].append(result)
            if result["error"]: raise EvidenceError(result["error"])
        receipt["status"] = "OBSERVED_LINUX_BDS_ONLY"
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
    if plan["stage"]=="custody-reload":
        try: receipt["postguards"]["capacity_lineage"] = capacity_lineage_unchanged(plan)
        except Exception as exc:
            receipt["postguards"]["capacity_lineage"] = False
            receipt.setdefault("postguard_errors", {})["capacity_lineage"] = str(exc)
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
    prep.add_argument("--inventory", required=True); prep.add_argument("--stage", choices=["smoke", "capacity", "custody-reload", "native", "gametest"], required=True)
    prep.add_argument("--gametest-version"); prep.add_argument("--fixture"); prep.add_argument("--fixture-manifest")
    prep.add_argument("--smoke-receipt")
    prep.add_argument("--api-qualification");prep.add_argument("--api-qualification-sha")
    prep.add_argument("--capacity-qualification");prep.add_argument("--capacity-qualification-sha")
    prep.add_argument("--capacity-independent");prep.add_argument("--capacity-independent-sha");prep.add_argument("--capacity-log")
    run = sub.add_parser("execute"); run.add_argument("--attempt", required=True); run.add_argument("--plan-sha", required=True); run.add_argument("--admission", required=True)
    args = parser.parse_args()
    previous = {}
    def interrupted(number, frame):
        # Disarm before unwinding so owned-process cleanup can finish. The
        # stage budget reserves thirty (smoke) or sixty seconds for cleanup.
        signal.setitimer(signal.ITIMER_REAL, 0)
        raise EvidenceError("runner interrupted by signal " + str(number))
    try:
        if args.action == "execute":
            for number in [signal.SIGINT, signal.SIGTERM, signal.SIGALRM]:
                previous[number] = signal.signal(number, interrupted)
            frozen = json.loads(plain(output_path(args.attempt) / "plan.json").read_text())
            signal.setitimer(signal.ITIMER_REAL, runtime_limits(frozen["stage"])["overall_alarm_seconds"])
        print(json.dumps(prepare(args) if args.action == "prepare" else execute(args), indent=2))
    except Exception as exc: print("LV26 REFUSED: " + str(exc), file=sys.stderr); return 1
    finally:
        if previous:
            signal.setitimer(signal.ITIMER_REAL, 0)
            for number, handler in previous.items(): signal.signal(number, handler)
    return 0


if __name__ == "__main__": raise SystemExit(main())

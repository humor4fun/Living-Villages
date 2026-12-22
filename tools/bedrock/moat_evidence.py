"""Historical moat evidence inspection only; never runtime admission or new-source proof."""
import json
import re
from .runner import plain,digest
from .protocol import Protocol,EvidenceError
STABLE=['stable_import']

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

def capacity_lineage_unchanged(plan):
    if plan["stage"]!="custody-reload": return True
    q=plan.get("capacity_qualification")
    if not q: raise EvidenceError("custody-reload missing capacity lineage")
    return qualified_capacity(q["qualification"],q["sha256"],q["independent"],q["independent_sha256"],
                              q["raw_log"],plan["engine_version"],plan["binary_sha256"])==q

"""Strict LV26 console protocol; observations never become executable commands."""
import json
import re
from .profiles import NATURAL_EGG_STAGE, NATURAL_EGG_CASE, NATURAL_EGG_TICKS

PREFIX = "[LV26] "
# Deliberately finite transport grammar. These wrappers are candidates for the
# admitted smoke to qualify, not a claim of observed native output. Unknown
# wrappers containing a marker fail rather than being stripped heuristically.
TIMESTAMP = r"\[\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}:\d{3} INFO\] "
SCRIPT_RECORD = re.compile(r"(?:" + TIMESTAMP + r")?\[Scripting\]\[warning\]-(\[LV26\] .*)")
# Exact additional transport observed in failed native42613. Accepting this
# wrapper does not retroactively qualify its incomplete READY-only attempt.
NATIVE_WARN_RECORD = re.compile(r"\[\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}:\d{3} WARN\] \[Scripting\] (\[LV26\] .*)")
NATIVE_ERROR = re.compile(r"\[Scripting\]\[(?:error|fatal)\]|Unhandled (?:exception|rejection)|SyntaxError:|\[ERROR\]|\[[^\]\r\n]* (?:ERROR|FATAL)\]", re.I)


class EvidenceError(RuntimeError):
    pass


def structured_payload(text):
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if key in result: raise EvidenceError("duplicate JSON field")
            result[key] = value
        return result
    def invalid_constant(value): raise EvidenceError("non-JSON constant")
    try:
        value = json.loads(text, object_pairs_hook=unique, parse_constant=invalid_constant)
    except (ValueError, TypeError) as exc:
        raise EvidenceError("malformed marker JSON") from exc
    if not isinstance(value, dict): raise EvidenceError("marker payload must be an object")
    return value


class Protocol:
    def __init__(self, identity, version, cases, phase, max_ticks=6000):
        self.identity, self.version, self.phase = identity, version, phase
        natural = identity.get('stage') == NATURAL_EGG_STAGE
        tick_bound = (cases == [NATURAL_EGG_CASE] and phase == 'initial' and max_ticks == NATURAL_EGG_TICKS
                      if natural else 1 <= max_ticks <= 6000) if type(max_ticks) is int else False
        if (not cases or len(set(cases)) != len(cases) or phase not in ("initial", "restart")
            or not tick_bound):
            raise EvidenceError("invalid expected cases/phase/tick bound")
        self.max_ticks = max_ticks
        self.expected = set(cases)
        self.started, self.ended = set(), set()
        self.ready = self.terminal = self.version_seen = self.isolated = False
        self.records = []
        self.last_tick = -1

    def line(self, line):
        # Errors take priority even when the same line contains valid markers.
        if NATIVE_ERROR.search(line):
            raise EvidenceError("native loader/script error: " + line[:400])
        if "\0" in line:
            # Failed56072 captured ONE byte0 immediately before this exact
            # native wrapper. Never strip arbitrary controls/prefixes; error
            # detection above inspects the original line, and supervisor raw
            # capture is unchanged. Any other NUL position/count is invalid.
            framed = NATIVE_WARN_RECORD.fullmatch(line[1:]) if line.startswith("\0") and "\0" not in line[1:] else None
            if not framed: raise EvidenceError("unqualified NUL framing")
            line = framed[1]
        if "[LV26-NET]" in line:
            if not line.startswith("[LV26-NET] "):
                raise EvidenceError("unqualified namespace marker wrapper")
            if self.isolated:
                raise EvidenceError("duplicate namespace marker")
            n = structured_payload(line[len("[LV26-NET] "):])
            if any(type(n.get(k)) is not int or n[k] <= 0 for k in ("host_inode", "net_inode")) or n.get("host_inode") == n.get("net_inode") or n.get("interfaces") != ["lo"] or n.get("loopback_up") is not True:
                raise EvidenceError("network boundary not established")
            if "probe_sha256" in self.identity and (any(type(n.get(k)) is not int or n[k] <= 0 for k in ("host_pid_inode", "pid_inode")) or n["host_pid_inode"] == n["pid_inode"]):
                raise EvidenceError("PID namespace boundary not established")
            self.isolated = True
            return
        if "[LV26]" not in line:
            if re.search(r"\bVersion:\s*" + re.escape(self.version) + r"(?![\d.])", line):
                self.version_seen = True
            elif re.search(r"\bVersion:\s*\d", line):
                raise EvidenceError("wrong native version banner")
            return
        if not line.startswith(PREFIX):
            wrapped = SCRIPT_RECORD.fullmatch(line) or NATIVE_WARN_RECORD.fullmatch(line)
            if not wrapped: raise EvidenceError("unqualified script marker wrapper")
            line = wrapped[1]
        row = structured_payload(line[len(PREFIX):])
        if self.terminal:
            raise EvidenceError("record after overall END")
        if any(row.get(k) != v for k, v in self.identity.items()) or row.get("phase") != self.phase:
            raise EvidenceError("wrong probe/source/runtime identity")
        tick = row.get("tick")
        if type(tick) is not int or tick < 0 or tick < self.last_tick or tick > self.max_ticks:
            raise EvidenceError("invalid/backwards/unbounded tick")
        self.last_tick = tick
        kind = row.get("kind")
        if row.get("truncated") or kind == "FATAL" or row.get("unsupported_required"):
            raise EvidenceError("native evidence incomplete: " + str(row)[:700])
        if kind == "READY":
            if self.ready or self.started:
                raise EvidenceError("duplicate/late READY")
            self.ready = True
        elif kind == "CASE_START":
            name = row.get("case")
            if not self.ready or name not in self.expected or name in self.started:
                raise EvidenceError("unknown/duplicate/early case")
            self.started.add(name)
        elif kind == "CASE_END":
            name = row.get("case")
            if name not in self.started or name in self.ended or row.get("status") != "observed":
                raise EvidenceError("missing/duplicate/failed case end")
            self.ended.add(name)
        elif kind == "END":
            if not self.ready or self.started != self.expected or self.ended != self.expected or row.get("status") != "observed":
                raise EvidenceError("missing cases or terminal failure")
            self.terminal = True
        elif kind == "OBS":
            if not self.ready or row.get("case") not in self.started - self.ended:
                raise EvidenceError("observation outside a started case")
        else:
            raise EvidenceError("unknown record kind")
        self.records.append(row)

    def complete(self):
        if not all([self.version_seen, self.isolated, self.ready, self.terminal]):
            raise EvidenceError("missing version/isolation/READY/END markers")

"""Strict LV26 console protocol; observations never become executable commands."""
import json
import re

PREFIX = "[LV26] "


class EvidenceError(RuntimeError):
    pass


class Protocol:
    def __init__(self, identity, version, cases, phase):
        self.identity, self.version, self.phase = identity, version, phase
        self.expected = set(cases)
        self.started, self.ended = set(), set()
        self.ready = self.terminal = self.version_seen = self.isolated = False
        self.records = []
        self.last_tick = -1

    def line(self, line):
        if "[LV26-NET] " in line:
            if self.isolated:
                raise EvidenceError("duplicate namespace marker")
            n = json.loads(line.split("[LV26-NET] ", 1)[1])
            if n.get("host_inode") == n.get("net_inode") or n.get("interfaces") != ["lo"] or not n.get("loopback_up"):
                raise EvidenceError("network boundary not established")
            self.isolated = True
            return
        if PREFIX not in line:
            if re.search(r"\bVersion:\s*" + re.escape(self.version) + r"(?![\d.])", line):
                self.version_seen = True
            elif re.search(r"\bVersion:\s*\d", line):
                raise EvidenceError("wrong native version banner")
            if re.search(r"\[Scripting\]\[(?:error|fatal)\]|Unhandled (?:exception|rejection)|SyntaxError:|\[ERROR\]", line, re.I):
                raise EvidenceError("native loader/script error: " + line[:400])
            return
        row = json.loads(line.split(PREFIX, 1)[1])
        if self.terminal:
            raise EvidenceError("record after overall END")
        if any(row.get(k) != v for k, v in self.identity.items()) or row.get("phase") != self.phase:
            raise EvidenceError("wrong probe/source/runtime identity")
        tick = row.get("tick")
        if type(tick) is not int or tick < self.last_tick or tick > 6000:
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
            if not self.ready or self.started == self.ended:
                raise EvidenceError("observation outside a started case")
        else:
            raise EvidenceError("unknown record kind")
        self.records.append(row)

    def complete(self):
        if not all([self.version_seen, self.isolated, self.ready, self.terminal]):
            raise EvidenceError("missing version/isolation/READY/END markers")

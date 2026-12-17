"""Two exact typed BDS outputs; never authored inputs, JSON or item receipts."""
import errno
import hashlib
import os
from pathlib import Path
import stat
from .protocol import EvidenceError

NAME = 'Dedicated_Server.txt'
MAX_BYTES = 1024 * 1024
POLICY = {'path':NAME,'type':'bds-dedicated-server-log','max_bytes':MAX_BYTES,
          'initially_absent':True,'regular_owned_single_link_only':True}
STATS_NAME = 'packet-statistics.txt'
STATS_MAX_BYTES = 64 * 1024
STATS_POLICY = {'path':STATS_NAME,'type':'bds-packet-statistics','max_bytes':STATS_MAX_BYTES,
                'initially_absent':True,'regular_owned_single_link_only':True}
POLICIES = [POLICY, STATS_POLICY]
NAMES = (NAME, STATS_NAME)


def inspect_native_output(run, require_absent=False, capture=False):
    outputs=[]
    for policy in POLICIES:
        outputs.extend(_inspect_one(run,policy,require_absent,capture))
    return outputs


def _inspect_one(run, policy, require_absent, capture):
    path=Path(run)/policy['path']
    maximum=policy['max_bytes']
    try: before=path.lstat()
    except OSError as exc:
        if exc.errno==errno.ENOENT:return []
        raise EvidenceError('cannot inspect native output: '+str(exc)) from exc
    if require_absent:raise EvidenceError('native output must be absent before execution')
    def validate(info):
        if not stat.S_ISREG(info.st_mode) or info.st_nlink!=1 or info.st_uid!=os.getuid():
            raise EvidenceError('native output must be owned regular nonsymlink single-link file')
        if info.st_size>maximum:raise EvidenceError('native output exceeds size bound: '+policy['path'])
    validate(before)
    row={**policy,'bytes':before.st_size,
         'provenance':'declared run-root output; creator provenance requires absent preflight and owned-process receipt, not API success'}
    if capture:
        descriptor=os.open(path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
        with os.fdopen(descriptor,'rb') as stream:
            opened=os.fstat(stream.fileno());validate(opened)
            if (opened.st_dev,opened.st_ino)!=(before.st_dev,before.st_ino):raise EvidenceError('native output replaced during capture')
            digest=hashlib.sha256();count=0
            while chunk:=stream.read(65536):
                count+=len(chunk)
                if count>maximum:raise EvidenceError('native output exceeds capture bound: '+policy['path'])
                digest.update(chunk)
            after=os.fstat(stream.fileno());validate(after)
            if after.st_size!=count or after.st_mtime_ns!=opened.st_mtime_ns or after.st_ctime_ns!=opened.st_ctime_ns:
                raise EvidenceError('native output changed during capture')
            current=path.lstat();validate(current)
            if (current.st_dev,current.st_ino)!=(after.st_dev,after.st_ino):raise EvidenceError('native output replaced after capture')
            row.update(bytes=count,sha256=digest.hexdigest())
    return [row]

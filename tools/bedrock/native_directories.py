"""Exact immutable run directory tree observed from pinned BDS1.26.71.1."""
import os
from pathlib import Path
import stat
from .protocol import EvidenceError

TREE = {
    'development_behavior_packs': [],
    'development_resource_packs': [],
    'development_skin_packs': [],
    'minecraftpe': [],
    'premium_cache': [],
    'treatments': ['treatment_packs2'],
    'treatments/treatment_packs2': [],
    'world_templates': [],
}


def validate_native_directories(run):
    rows=[]
    for name, expected in TREE.items():
        path=Path(run)/name
        try:
            info=path.lstat()
            if not stat.S_ISDIR(info.st_mode) or info.st_uid!=os.getuid():
                raise EvidenceError('sealed native directory must be owned nonsymlink directory: '+name)
            descriptor=os.open(path,os.O_RDONLY|os.O_DIRECTORY|os.O_NOFOLLOW)
            try:
                opened=os.fstat(descriptor)
                if (opened.st_dev,opened.st_ino)!=(info.st_dev,info.st_ino):
                    raise EvidenceError('sealed native directory replaced: '+name)
                children=[]
                with os.scandir(descriptor) as entries:
                    for entry in entries:
                        # At most the declared child count, never an unbounded
                        # scan/sort of an accidentally populated cache/pack dir.
                        if entry.name not in expected or len(children)>=len(expected):
                            raise EvidenceError('sealed native directory children differ: '+name)
                        children.append(entry.name)
                children.sort()
                after=path.lstat()
                if (after.st_dev,after.st_ino)!=(info.st_dev,info.st_ino) or after.st_uid!=os.getuid():
                    raise EvidenceError('sealed native directory replaced: '+name)
            finally:
                os.close(descriptor)
        except OSError as exc:
            raise EvidenceError('cannot inspect sealed native directory '+name+': '+str(exc)) from exc
        if children!=expected:raise EvidenceError('sealed native directory children differ: '+name)
        rows.append({'path':name,'type':'directory','owned_by_current_user':True,'children':children})
    return rows


def prepare_native_directories(run):
    # Fresh owned run only; never normalize, populate, reuse or repair an old tree.
    for name in TREE:
        (Path(run)/name).mkdir()
    return validate_native_directories(run)

#!/usr/bin/env python3
"""Read pinned named class signatures without launching a JVM, Gradle or Minecraft.

This is static API evidence, never a compilation/unit/server pass.
"""
import argparse
import hashlib
import json
import struct
import zipfile
from pathlib import Path


def signatures(data):
    cursor = 0

    def take(n):
        nonlocal cursor
        value = data[cursor:cursor + n]
        if len(value) != n:
            raise ValueError('Truncated class')
        cursor += n
        return value

    def u2():
        return struct.unpack('>H', take(2))[0]

    if take(4) != b'\xca\xfe\xba\xbe':
        raise ValueError('Not a class file')
    take(4)
    count = u2()
    pool = [None] * count
    i = 1
    while i < count:
        tag = take(1)[0]
        if tag == 1:
            pool[i] = take(u2()).decode('utf-8', errors='replace')
        elif tag in (3, 4):
            take(4)
        elif tag in (5, 6):
            take(8)
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            take(2)
        elif tag in (9, 10, 11, 12, 17, 18):
            take(4)
        elif tag == 15:
            take(3)
        else:
            raise ValueError(f'Unknown class constant {tag}')
        i += 1
    take(6)
    take(2 * u2())

    def members():
        result = []
        for _ in range(u2()):
            flags, name, descriptor = u2(), u2(), u2()
            for _ in range(u2()):
                take(2)
                take(struct.unpack('>I', take(4))[0])
            result.append({'name': pool[name], 'descriptor': pool[descriptor], 'flags': flags})
        return result

    members()  # fields
    return members()


EXPECTED = {
    'net/minecraft/entity/Entity': ['tick()V', 'move(Lnet/minecraft/entity/MovementType;Lnet/minecraft/util/math/Vec3d;)V', 'setPosition(DDD)V', 'setUuid(Ljava/util/UUID;)V'],
    'net/minecraft/entity/LivingEntity': ['isPushable()Z'],
    'net/minecraft/server/world/ServerWorld': ['save(Lnet/minecraft/util/ProgressListener;ZZ)V'],
    'net/minecraft/server/world/ServerChunkManager': ['getChunkIoWorker()Lnet/minecraft/world/storage/NbtScannable;', 'save(Z)V'],
    'net/minecraft/world/storage/StorageIoWorker': ['completeAll(Z)Ljava/util/concurrent/CompletableFuture;'],
    'net/minecraft/world/chunk/Chunk': ['setNeedsSaving(Z)V'],
    'net/minecraft/util/math/Vec3i': ['toShortString()Ljava/lang/String;'],
    'net/minecraft/test/TestContext': ['createMockCreativeServerPlayerInWorld()Lnet/minecraft/server/network/ServerPlayerEntity;'],
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--named-jar', type=Path, required=True)
    args = parser.parse_args()
    rows, missing = [], []
    with zipfile.ZipFile(args.named_jar) as jar:
        for owner, wanted in EXPECTED.items():
            actual = {m['name'] + m['descriptor']: m for m in signatures(jar.read(owner + '.class'))}
            for signature in wanted:
                method = actual.get(signature)
                if method is None or not method['flags'] & 1:
                    missing.append(owner + '#' + signature)
                rows.append({'owner': owner, 'signature': signature, 'public': bool(method and method['flags'] & 1), 'final': bool(method and method['flags'] & 16)})
    with args.named_jar.open('rb') as stream:
        digest = hashlib.file_digest(stream, 'sha256').hexdigest()
    print(json.dumps({'kind': 'STATIC_API_ONLY', 'jar': str(args.named_jar), 'sha256': digest, 'methods': rows, 'missing': missing}, indent=2))
    return bool(missing)


if __name__ == '__main__':
    raise SystemExit(main())

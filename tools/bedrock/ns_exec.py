#!/usr/bin/env python3
"""Executed ONLY inside the manager-admitted bwrap namespace, before native exec."""
import fcntl
import hashlib
import json
import os
import socket
import struct
import sys


def validate_network(host, current, interfaces):
    if host == current or interfaces != ["lo"]:
        raise RuntimeError("Refusing native execution without private network namespace")


def verify_private_loopback(host):
    """Query only: require an already-UP private lo. Never changes any flags."""
    current = os.stat("/proc/self/ns/net").st_ino
    interfaces = sorted(name for _, name in socket.if_nameindex())
    validate_network(host, current, interfaces)
    stage = "SIOCGIFFLAGS_REQUIRE_UP"
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as channel:
            request = struct.pack("16sH14s", b"lo", 0, b"")
            raw = fcntl.ioctl(channel.fileno(), 0x8913, request)
        if not isinstance(raw, (bytes, bytearray)) or len(raw) != 32:
            raise RuntimeError("Unexpected loopback query response stage=" + stage)
        name, flags, _ = struct.unpack("16sH14s", raw)
        if name.rstrip(b"\0") != b"lo":
            raise RuntimeError("Unexpected queried interface stage=" + stage)
    except OSError as exc:
        raise RuntimeError("Private loopback query failed stage=" + stage + " errno=" + str(exc.errno)) from exc
    if not flags & 1:
        raise RuntimeError("Private loopback DOWN stage=" + stage + " flags=" + str(flags) + "/" + hex(flags) + "; master decision required")
    return {"host_inode": host, "net_inode": current, "interfaces": interfaces,
            "loopback_up": bool(flags & 1), "flags_decimal": flags, "flags_hex": hex(flags),
            "stage": stage, "set_ioctl_called": False}


def main():
    network = verify_private_loopback(int(sys.argv[1]))
    current_pid = os.stat("/proc/self/ns/pid").st_ino
    if current_pid == int(sys.argv[3]):
        raise RuntimeError("private PID namespace missing")
    network.update(host_pid_inode=int(sys.argv[3]), pid_inode=current_pid)
    with open("/run/engine/bedrock_server", "rb") as stream:
        actual = hashlib.file_digest(stream, "sha256").hexdigest()
    if actual != sys.argv[2]:
        raise RuntimeError("Native binary changed before exec")
    print("[LV26-NET] " + json.dumps(network), flush=True)
    os.execve("/run/engine/bedrock_server", ["/run/engine/bedrock_server"],
              {"PATH": "/usr/bin:/bin", "LANG": "C.UTF-8", "LD_LIBRARY_PATH": "/run/engine",
               "HOME": "/run/home", "TMPDIR": "/tmp", "XDG_CACHE_HOME": "/run/cache"})


if __name__ == "__main__":
    main()

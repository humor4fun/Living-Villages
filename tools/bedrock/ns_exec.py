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


def main():
    host = int(sys.argv[1])
    current = os.stat("/proc/self/ns/net").st_ino
    interfaces = sorted(name for _, name in socket.if_nameindex())
    validate_network(host, current, interfaces)
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as channel:
        request = struct.pack("16sH14s", b"lo", 0, b"")
        flags = struct.unpack("16sH14s", fcntl.ioctl(channel.fileno(), 0x8913, request))[1]
        fcntl.ioctl(channel.fileno(), 0x8914, struct.pack("16sH14s", b"lo", flags | 1, b""))
    with open("/run/engine/bedrock_server", "rb") as stream:
        actual = hashlib.file_digest(stream, "sha256").hexdigest()
    if actual != sys.argv[2]:
        raise RuntimeError("Native binary changed before exec")
    print("[LV26-NET] " + json.dumps({"host_inode": host, "net_inode": current,
          "interfaces": interfaces, "loopback_up": True}), flush=True)
    os.execve("/run/engine/bedrock_server", ["/run/engine/bedrock_server"],
              {"PATH": "/usr/bin:/bin", "LANG": "C.UTF-8", "LD_LIBRARY_PATH": "/run/engine",
               "HOME": "/run/home", "TMPDIR": "/tmp", "XDG_CACHE_HOME": "/run/cache"})


if __name__ == "__main__":
    main()

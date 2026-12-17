"""Minimal owned little-endian NBT GameTest structure, not world/experiment editing."""
import struct


def empty_structure(size=(32, 8, 32)):
    def name(s):
        b = s.encode(); return struct.pack("<H", len(b)) + b
    def tag(t, n, payload): return bytes([t]) + name(n) + payload
    def integer(n, v): return tag(3, n, struct.pack("<i", v))
    def integers(n, values): return tag(9, n, b"\x03" + struct.pack("<i", len(values)) + b"".join(struct.pack("<i", v) for v in values))
    def compound(n, payload): return tag(10, n, payload + b"\0")
    count = size[0] * size[1] * size[2]
    # Both layers use -1: structure placement leaves no copied fixtures. Native
    # tests explicitly construct their own bounded floor/basin in this volume.
    layer = b"\x03" + struct.pack("<i", count) + struct.pack("<i", -1) * count
    indices = tag(9, "block_indices", b"\x09" + struct.pack("<i", 2) + layer + layer)
    entities = tag(9, "entities", b"\x0a" + struct.pack("<i", 0))
    palette = compound("palette", compound("default", tag(9, "block_palette", b"\x0a\0\0\0\0") + compound("block_position_data", b"")))
    return compound("", integer("format_version", 1) + integers("size", list(size)) +
                    compound("structure", indices + entities + palette) + integers("structure_world_origin", [0, 0, 0]))

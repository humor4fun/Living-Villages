#!/usr/bin/env python3
"""Inspect the exact pinned declaration archive without installing/executing it."""
import argparse
import base64
import hashlib
import io
import json
import re
import tarfile
from pathlib import Path

PIN = "tzPwJbcXs4H3daAy5v0KldOMUwgSr4cc5x6TpEvsr3Jto9XtvsBcNUVLVdni5NEZCizQ0mzBwnLCXgxyYpR91A=="


def inspect(path):
    data = Path(path).read_bytes()
    if len(data) > 2_000_000 or base64.b64encode(hashlib.sha512(data).digest()).decode() != PIN:
        raise ValueError("Not the pinned @minecraft/server 2.9.0 declaration archive")
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as archive:
        declarations = archive.extractfile("package/index.d.ts").read()
        package = json.load(archive.extractfile("package/package.json"))
    if package["version"] != "2.9.0":
        raise ValueError("Unexpected declaration version")
    text = declarations.decode()
    def body(name):
        match = re.search(r"export class " + name + r"\b.*?(?=\nexport (?:class|interface|enum|type|const|function)|\Z)", text, re.S)
        if match is None:
            raise ValueError("Missing class " + name)
        return re.sub(r"/\*.*?\*/", "", match.group(), flags=re.S)
    classes = {name: body(name) for name in ["World", "WorldBeforeEvents", "WorldAfterEvents", "Container", "Block", "Structure", "ItemStack"]}
    # This is a declaration-surface observation, not a claim about hidden engine
    # persistence. saveToWorld void provides no source/collector atomic-save proof.
    assert re.search(r"saveToWorld\(\): void;", classes["Structure"])
    assert re.search(r"moveItem\([^;]+\): void;", classes["Container"], re.S)
    assert "setDynamicProperty(" in classes["World"]
    before = re.findall(r"readonly (\w+):", classes["WorldBeforeEvents"])
    unsupported = ["blockChanged", "blockChange", "fluidFlow", "blockMutation"]
    assert not set(before).intersection(unsupported)
    return {
        "package": "@minecraft/server", "version": "2.9.0",
        "archive_sha256": hashlib.sha256(data).hexdigest(),
        "declarations_sha256": hashlib.sha256(declarations).hexdigest(),
        "archive_integrity": "sha512-" + PIN,
        "before_events": before,
        "save_to_world_return": "void",
        "container_move_return": "void",
        "required_missing_contracts": [
            "Checked source inventory mutation+receipt commit before public fluid admission",
            "Private native refund+receipt write/sync/read before players/hoppers can collect",
            "Universal block mutation generation or callback, including scripts/commands/flow ABA",
            "Pre-mutation native fluid containment callback for all managed source/flow cells",
        ],
        "scope": "Pinned API declarations only; native disk/device probe NOT_RUN",
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive")
    args = parser.parse_args()
    print(json.dumps(inspect(args.archive), indent=2))

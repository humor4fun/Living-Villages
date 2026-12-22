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
    locations = {}
    def body(name):
        match = re.search(r"export class " + name + r"\b.*?(?=\nexport (?:class|interface|enum|type|const|function)|\Z)", text, re.S)
        if match is None:
            raise ValueError("Missing class " + name)
        locations[name] = {"first_line": text[:match.start()].count("\n") + 1,
                           "last_line": text[:match.end()].count("\n") + 1}
        return re.sub(r"/\*.*?\*/", "", match.group(), flags=re.S)
    names = ["World", "WorldBeforeEvents", "WorldAfterEvents", "Container", "Block", "Structure", "ItemStack",
             "ItemInventoryComponent", "BlockEvent", "PlayerInteractWithBlockBeforeEvent",
             "PlayerInteractWithBlockAfterEvent", "PlayerInventoryItemChangeAfterEvent",
             "PlayerBreakBlockBeforeEvent", "PlayerBreakBlockAfterEvent", "PlayerPlaceBlockAfterEvent",
             "ExplosionBeforeEvent", "ExplosionAfterEvent", "PistonActivateAfterEvent", "BlockPistonComponent",
             "BlockFluidContainerComponent"]
    classes = {name: body(name) for name in names}
    # This is a declaration-surface observation, not a claim about hidden engine
    # persistence. saveToWorld void provides no source/collector atomic-save proof.
    assert re.search(r"saveToWorld\(\): void;", classes["Structure"])
    assert re.search(r"moveItem\([^;]+\): void;", classes["Container"], re.S)
    assert "setDynamicProperty(" in classes["World"]
    before = re.findall(r"readonly (\w+):", classes["WorldBeforeEvents"])
    unsupported = ["blockChanged", "blockChange", "fluidFlow", "blockMutation"]
    assert not set(before).intersection(unsupported)
    after = re.findall(r"readonly (\w+):", classes["WorldAfterEvents"])
    event_matrix = {}
    for name in names[7:]:
        parent = re.search(r"export class \w+ extends (\w+)", classes[name])
        event_matrix[name] = {"declaration": locations[name],
                             "extends": parent.group(1) if parent else None,
                             "fields": dict(re.findall(r"^    (?:readonly )?(\w+\??): ([^;\r\n]+);", classes[name], re.M)),
                             "methods": re.findall(r"^    (\w+)\(", classes[name], re.M)}
    assert "beforeItemStack?" in event_matrix["PlayerInteractWithBlockAfterEvent"]["fields"]
    assert "blockFace" in event_matrix["PlayerInteractWithBlockBeforeEvent"]["fields"]
    assert re.search(r"clone\(\): ItemStack;", classes["ItemStack"])
    assert "readonly weight: number;" in classes["Container"]
    assert "readonly containerRules?: ContainerRules;" in classes["Container"]
    return {
        "package": "@minecraft/server", "version": "2.9.0",
        "archive_sha256": hashlib.sha256(data).hexdigest(),
        "declarations_sha256": hashlib.sha256(declarations).hexdigest(),
        "archive_integrity": "sha512-" + PIN,
        "before_events": before,
        "after_events": after,
        "event_and_component_matrix": event_matrix,
        "native_vessel_capabilities": {
            "exact_clone": "ItemStack.clone():ItemStack; exact-copy semantics documented in pinned declaration comments",
            "handoff": "Container.moveItem; actual operation can reject container rules",
            "capacity_observations": ["Container.size", "Container.weight", "Container.containerRules.weightLimit",
                                      "ContainerRules.allowedItems", "ContainerRules.bannedItems", "ItemStack.weight", "ItemStack.maxAmount"],
            "item_inventory": "ItemInventoryComponent.container; presence/capacity must be observed for each actual storage item",
            "two_filled_buckets_fit_one_bundle": "NOT_ESTABLISHED; native capacity probe NOT_RUN",
            "independent_per_vessel_storage": "Probe separately; native clones/private scratch items are not source/world ownership proof",
        },
        "save_to_world_return": "void",
        "container_move_return": "void",
        "contracts_not_established_by_declarations": [
            "Checked source inventory mutation+receipt commit before public fluid admission",
            "Private native refund+receipt write/sync/read before players/hoppers can collect",
            "Universal block mutation generation or callback, including scripts/commands/flow ABA",
            "Pre-mutation native fluid containment callback for all managed source/flow cells",
        ],
        "scope": "Pinned declaration observations only. No claim that manually mixed backups are supported native crash prefixes, or that Bedrock paid controls are impossible. Native capacity/event/save probes NOT_RUN.",
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive")
    args = parser.parse_args()
    print(json.dumps(inspect(args.archive), indent=2))

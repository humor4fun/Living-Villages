"""Read-only, hash-pinned Bedrock API audit for issue 24; never grants a build slot."""
import argparse
import hashlib
import json
from pathlib import Path
import re

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("declarations", type=Path)
args = parser.parse_args()
raw = args.declarations.read_bytes()
expected = "21abb5fe1b5d8a74e83c50267aa5eae4574699458c63114ca8be7a6c396ab9d2"
actual = hashlib.sha256(raw).hexdigest()
if actual != expected:
    raise SystemExit("API bytes differ from inspected @minecraft/server 2.9.0; re-audit required")
text = raw.decode()
classes = {}
for name in ["World", "Block", "Container", "ItemStack", "Structure", "StructureManager", "ISerializable"]:
    match = re.search(r"export class " + name + r"(?: extends \w+)? \{(.*?)\n\}", text, re.S)
    if not match:
        raise SystemExit("Missing inspected class: " + name)
    classes[name] = re.findall(r"^    (\w+)\([^;]*?\)[^;]*;", match.group(1), re.M)
print(json.dumps({"package": "@minecraft/server@2.9.0", "sha256": actual,
                  "class_methods": classes,
                  "scope": "Declaration audit only; no native persistence experiment",
                  "finding": "Inspected classes expose separate loot calculation and mutations. No reviewed documented durable harvest receipt sequence is established by this audit; native command/AI semantics and actual reload prefixes remain to be tested. This is not an impossibility proof."}, indent=2))

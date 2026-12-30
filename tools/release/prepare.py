"""Validate one source commit and assemble its deterministic public release files."""
from __future__ import annotations
import argparse
import base64
from io import BytesIO
import hashlib
import importlib.util
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import subprocess
from zipfile import ZipFile, ZIP_DEFLATED, ZipInfo

ROOT = Path(__file__).resolve().parents[2]
STAMP = (2026, 1, 1, 0, 0, 0)
TAG = re.compile(r"v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)\Z")
SHA = re.compile(r"[0-9a-f]{40}\Z")
# Existing world/import identity is a release contract, independent of version.
PACK_UUIDS = {
    "living_villages_bp": {"header": "14ba6b02-8457-4cde-b721-46793975ca01", "modules": {"data": "9bfd647c-7f34-4422-88cb-e6f740ca2c01", "script": "e385352d-385a-4eeb-bb80-f653da51b001"}},
    "living_villages_rp": {"header": "7e287881-d39d-44e2-a38a-90d34c9cb001", "modules": {"resources": "82ed2c71-803a-4652-bd21-9bd83536b001"}},
}

def require(condition, message):
    if not condition:
        raise ValueError(message)

def sha256(data):
    return hashlib.sha256(data).hexdigest()

def json_bytes(value):
    return (json.dumps(value, indent=2, sort_keys=True) + "\n").encode()

def properties(path):
    return dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line)

def version_for_tag(tag):
    require(bool(TAG.fullmatch(tag)), "Use an existing numeric version tag such as v0.29.1")
    return tag[1:]

def source_metadata(root, tag=None):
    version = json.loads((root / "package.json").read_text())["version"]
    require(bool(TAG.fullmatch("v" + version)), "Package version must have three numeric components")
    if tag is not None:
        require(version_for_tag(tag) == version, "Release tag does not match package.json")
    props = properties(root / "java/gradle.properties")
    require(re.fullmatch(r"[0-9A-Za-z.+-]+", props["mod_version"]), "Unsafe Java version")
    for name in ("living_villages_bp", "living_villages_rp"):
        manifest = json.loads((root / "packs" / name / "manifest.json").read_text())
        require(manifest["header"]["uuid"] == PACK_UUIDS[name]["header"], "Keep the stable pack UUID")
        modules = {part["type"]: part["uuid"] for part in manifest["modules"]}
        for kind, uuid in PACK_UUIDS[name]["modules"].items():
            require(modules.get(kind) == uuid, "Keep the stable pack module UUID")
        for part in [manifest["header"], *manifest["modules"]]:
            require(part["version"] == [int(n) for n in version.split(".")], "Pack version differs from package.json")
    return {"version": version, "javaVersion": props["mod_version"], "minecraft": props["minecraft_version"]}

def git(root, *args):
    return subprocess.check_output(["git", "-C", str(root), *args], text=True).strip()

def resolve(root, tag):
    version = version_for_tag(tag)
    commit = git(root, "rev-parse", "--verify", "refs/tags/" + tag + "^{commit}")
    require(bool(SHA.fullmatch(commit)), "Tag does not resolve to a commit")
    package = json.loads(git(root, "show", commit + ":package.json"))
    require(package["version"] == version, "Tag and tagged package.json version differ")
    return {"tag": tag, "commit": commit, "version": version}

def archive_files(data):
    with ZipFile(BytesIO(data)) as z:
        names = z.namelist()
        require(len(names) == len(set(names)), "Duplicate archive entries")
        for name in names:
            p = PurePosixPath(name)
            require(not p.is_absolute() and ".." not in p.parts and "\\" not in name, "Unsafe archive entry")
        require(z.testzip() is None, "Corrupt archive")
        return {n: z.read(n) for n in names if not n.endswith("/")}

def zip_bytes(files, executable=()):
    output = BytesIO()
    with ZipFile(output, "w", compression=ZIP_DEFLATED) as z:
        for name, data in sorted(files.items()):
            entry = ZipInfo(name, date_time=STAMP)
            entry.compress_type = ZIP_DEFLATED
            entry.external_attr = (0o100755 if name in executable else 0o100644) << 16
            z.writestr(entry, data)
    return output.getvalue()

def validate_addon(data, root):
    outer = archive_files(data)
    expected = {name + ".mcpack" for name in ("living_villages_bp", "living_villages_rp")}
    require(set(outer) == expected, "Import must contain exactly the behavior and resource packs")
    for name in expected:
        inner = archive_files(outer[name])
        folder = root / "packs" / name.removesuffix(".mcpack")
        source = {p.relative_to(folder).as_posix(): p.read_bytes() for p in folder.rglob("*") if p.is_file()}
        require(inner == source, "Pack contents or UUIDs differ from the checked-out source")

def validate_jar(data, metadata):
    files = archive_files(data)
    require(not any("gametest" in name.lower() for name in files), "Do not publish test-only Java classes")
    mod = json.loads(files["fabric.mod.json"])
    require(mod.get("id") == "living_villages", "Wrong Java mod")
    require(mod["version"] == metadata["javaVersion"], "Java JAR version differs from gradle.properties")
    require(mod["depends"]["minecraft"] == metadata["minecraft"], "Java Minecraft dependency differs")
    catalog = json.loads(files["data/living_villages/catalog/index.json"])
    require(catalog["sourceVersion"] == metadata["version"], "Java catalog was exported from a different Bedrock version")
    # ZIP timestamps may differ across hosts; actual uncompressed bytecode/resources must match.
    return sha256(json_bytes({name: sha256(content) for name, content in sorted(files.items())}))

def write_inventory(folder, metadata):
    files = [{"path": p.relative_to(folder).as_posix(), "sha256": sha256(p.read_bytes())}
             for p in sorted(folder.rglob("*")) if p.is_file() and p.name != "artifact-manifest.json"]
    (folder / "artifact-manifest.json").write_bytes(json_bytes({"schema": 1, **metadata, "files": files}))

def load_inventory(folder, commit, version, kind=None):
    require(folder.is_dir(), "Missing build artifact: " + str(folder))
    for path in folder.rglob("*"):
        require(not path.is_symlink(), "Build artifacts must not contain symlinks")
    manifest = json.loads((folder / "artifact-manifest.json").read_text())
    require(manifest["commit"] == commit, "Artifact came from another source commit")
    require(manifest["version"] == version, "Artifact came from another package version")
    if kind is not None:
        require(manifest.get("kind") == kind, "Wrong build artifact kind")
    listed = {}
    for entry in manifest["files"]:
        name = entry["path"]
        p = PurePosixPath(name)
        require(name and not p.is_absolute() and ".." not in p.parts and "\\" not in name, "Unsafe artifact path")
        require(name not in listed, "Duplicate artifact inventory path")
        data = (folder / name).read_bytes()
        require(sha256(data) == entry["sha256"], "Corrupt artifact file: " + name)
        listed[name] = data
    actual = {p.relative_to(folder).as_posix() for p in folder.rglob("*") if p.is_file()}
    require(actual == set(listed) | {"artifact-manifest.json"}, "Unlisted build artifact files")
    return manifest, listed

def capture(root, kind, platform, output):
    require(not output.exists() or not any(output.iterdir()), "Artifact output must be empty")
    commit = git(root, "rev-parse", "HEAD")
    require(bool(SHA.fullmatch(commit)), "Invalid checkout commit")
    meta = source_metadata(root)
    output.mkdir(parents=True, exist_ok=True)
    if kind == "bedrock":
        file = root / "dist" / ("LivingVillages-" + meta["version"] + ".mcaddon")
        validate_addon(file.read_bytes(), root)
    else:
        file = root / "java/build/libs" / ("living-villages-java-" + meta["javaVersion"] + ".jar")
        from native import verify as verify_native, STATE
        recorded = verify_native(root, root / STATE)
        require(Path(recorded['path']).resolve() == file.resolve()
                and recorded['sha256'] == sha256(file.read_bytes()), 'Captured JAR differs from verified fresh native output')
        validate_jar(file.read_bytes(), meta)
    (output / file.name).write_bytes(file.read_bytes())
    write_inventory(output, {"kind": kind, "commit": commit, "version": meta["version"], "javaVersion": meta["javaVersion"], "platform": platform, "runId": os.environ.get("GITHUB_RUN_ID", "local"), "runAttempt": os.environ.get("GITHUB_RUN_ATTEMPT", "local")})

def validate_offline_links(public, guide):
    # Outfit swatches in inline SVG reference the real pack PNG twice (front
    # and back). Accept only exact worker textures from the sealed inventory.
    workers = {row["hash"] for row in guide.get("pack", [])
               if re.fullmatch(r"packs/living_villages_rp/textures/entity/workers/[a-z0-9_]+\.png", row["path"])}
    prefix = "data:image/png;base64,"
    for relative in re.findall(r'(?:src|href)="([^"#]+)"', public["index.html"].decode()):
        if relative.startswith(("https:", "http:", "#")):
            continue
        if relative.startswith(prefix):
            png = base64.b64decode(relative[len(prefix):], validate=True)
            require(png.startswith(b'\x89PNG\r\n\x1a\n') and sha256(png) in workers,
                    "Embedded insignia is not a pinned worker texture")
            continue
        require(relative in public, "Offline guide link is missing: " + relative[:140])


def validate_guide(folder, commit, metadata):
    manifest, files = load_inventory(folder, commit, metadata["version"])
    guide = json.loads(files["guidebook/manifest.json"])
    proof = json.loads(files["guidebook/print-proof.json"])
    pdf = files["guidebook/Living-Villages-Field-Guide.pdf"]
    require(guide["version"] == metadata["version"], "Guide edition differs from tag")
    require(guide["sourceDigest"] == proof["sourceDigest"] == manifest["sourceDigest"], "Guide/PDF provenance differs")
    require(proof["pdfSha256"] == sha256(pdf), "Guide PDF does not match verified proof")
    require(guide["pageCount"] == proof["pageCount"] > 0, "Guide/PDF page counts differ")
    require(proof["paperPoints"] == [612, 792], "Guide must use Letter pages")
    for check in ("layoutChecked", "searchChecked", "renderInspectionChecked"):
        require(proof.get(check) is True, "Guide verification did not pass: " + check)
    require(pdf.startswith(b"%PDF-"), "Invalid guide PDF")
    public = {}
    allowed = {"index.html", "guide.css", "showcase.css", "appendices.css", "guide.js", "Living-Villages-Field-Guide.pdf", "manifest.json", "print-proof.json"}
    for name, data in files.items():
        if not name.startswith("guidebook/"):
            continue  # QA and build metadata stay in Actions artifacts, not the offline player guide.
        relative = name.removeprefix("guidebook/")
        require(not any(part.startswith(".") for part in PurePosixPath(relative).parts), "Do not publish guide settings or credentials")
        require(relative in allowed or relative.startswith("assets/") or ("/" not in relative and PurePosixPath(relative).suffix in {".css", ".js"}), "Unexpected public guide file: " + relative)
        public[relative] = data
    require({"index.html", "guide.css", "showcase.css", "guide.js", "Living-Villages-Field-Guide.pdf", "manifest.json", "print-proof.json"} <= set(public), "Missing offline guide files")
    validate_offline_links(public, guide)
    return manifest, guide, public

def restore_guide(root, folder, commit):
    """Restore verified generated output, preserving the checkout's guide sources."""
    _, _, public = validate_guide(folder, commit, source_metadata(root))
    guide = root / "guidebook"
    # Styles and scripts are source, not generated output. An artifact must not
    # change code that the subsequent freshness gate would otherwise inspect.
    for name, data in public.items():
        if "/" not in name and PurePosixPath(name).suffix in {".css", ".js"}:
            require((guide / name).is_file() and (guide / name).read_bytes() == data,
                    "Guide artifact source differs from checkout: " + name)
    generated = {"index.html", "manifest.json", "print-proof.json", "Living-Villages-Field-Guide.pdf"}
    require(not guide.is_symlink() and not (guide / "assets").is_symlink(), "Guide output must not be symlinks")
    for name in generated:
        require(not (guide / name).is_symlink(), "Guide output must not be symlinks")
    # An overlay alone can retain stale illustrations that change the inventory.
    if (guide / "assets").exists():
        shutil.rmtree(guide / "assets")
    for name, data in public.items():
        if name in generated or name.startswith("assets/"):
            target = guide / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)

def prepare(root, tag, commit, artifacts, output):
    from execution import validate_execution
    require(bool(SHA.fullmatch(commit)), "Invalid release commit")
    metadata = source_metadata(root, tag)
    require(not output.exists() or not any(output.iterdir()), "Release output must be empty; choose a new directory")
    bedrock_manifest, bedrock = load_inventory(artifacts / "bedrock-import", commit, metadata["version"], "bedrock")
    linux_manifest, linux = load_inventory(artifacts / "java-ubuntu-latest", commit, metadata["version"], "java")
    mac_manifest, mac = load_inventory(artifacts / "java-macos-latest", commit, metadata["version"], "java")
    require(linux_manifest["javaVersion"] == mac_manifest["javaVersion"] == metadata["javaVersion"], "Native artifact Java version differs")
    require(bedrock_manifest["platform"] == "ubuntu-latest", "Missing verified Bedrock host metadata")
    require(linux_manifest["platform"] == "ubuntu-latest" and mac_manifest["platform"] == "macos-latest", "Both native Java hosts must provide their own artifact")
    guide_manifest, guide, web = validate_guide(artifacts / "living-villages-guide", commit, metadata)
    for manifest, files, kind, host in ((bedrock_manifest, bedrock, "bedrock", "ubuntu-latest"),
                                        (linux_manifest, linux, "java", "ubuntu-latest"),
                                        (mac_manifest, mac, "java", "macos-latest")):
        validate_execution(manifest, kind, host, files)
        for name in list(files):
            if name.startswith("verification/"):
                del files[name]
    _, guide_files = load_inventory(artifacts / "living-villages-guide", commit, metadata["version"])
    validate_execution(guide_manifest, "guide", "ubuntu-latest", guide_files)
    addon_name = "LivingVillages-" + metadata["version"] + ".mcaddon"
    jar_name = "living-villages-java-" + metadata["javaVersion"] + ".jar"
    require(set(bedrock) == {addon_name} and set(linux) == set(mac) == {jar_name}, "Unexpected build outputs")
    validate_addon(bedrock[addon_name], root)
    fingerprint = validate_jar(linux[jar_name], metadata)
    require(validate_jar(mac[jar_name], metadata) == fingerprint, "Linux/macOS Java contents differ")
    source = {"tag": tag, "commit": commit, **metadata, "guideSourceDigest": guide["sourceDigest"]}
    web["release-source.json"] = json_bytes(source)
    web["README.txt"] = ("Living Villages Field Guide " + tag + "\n\nUnzip this entire folder, then open index.html. Keep assets beside it.\nFor printing, open Living-Villages-Field-Guide.pdf and choose Actual size / 100%.\nSource: " + commit + "\n").encode()
    output.mkdir(parents=True, exist_ok=True)
    for name, data in {addon_name: bedrock[addon_name], jar_name: linux[jar_name], "Living-Villages-Field-Guide.pdf": web["Living-Villages-Field-Guide.pdf"], "LivingVillages-Field-Guide-" + metadata["version"] + ".zip": zip_bytes({"LivingVillages-Field-Guide/" + n: data for n, data in web.items()})}.items():
        (output / name).write_bytes(data)
    # Reuse the normal Mac packager with explicit artifact inputs; never overwrite source files.
    spec = importlib.util.spec_from_file_location("lv_java_package", root / "tools/java/package.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.package_mac(root, output / jar_name, output / "Living-Villages-Field-Guide.pdf", output)
    assets = [{"name": p.name, "sha256": sha256(p.read_bytes()), "size": p.stat().st_size} for p in sorted(output.iterdir())]
    provenance = {"schema": 2, **source, "javaContentDigest": fingerprint, "verifiedBuilds": [bedrock_manifest, linux_manifest, mac_manifest, guide_manifest], "assets": assets}
    (output / "release-provenance.json").write_bytes(json_bytes(provenance))
    sums = "".join(sha256(p.read_bytes()) + "  " + p.name + "\n" for p in sorted(output.iterdir()))
    (output / "SHA256SUMS.txt").write_text(sums)
    return provenance

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    commands = parser.add_subparsers(dest="command", required=True)
    resolve_args = commands.add_parser("resolve")
    resolve_args.add_argument("--tag", required=True)
    resolve_args.add_argument("--github-output", type=Path)
    capture_args = commands.add_parser("capture", help="Inventory bytes only; not accepted as verified release input without execution.py")
    capture_args.add_argument("--kind", choices=["bedrock", "java"], required=True)
    capture_args.add_argument("--platform", required=True)
    capture_args.add_argument("--output", type=Path, required=True)
    restore_args = commands.add_parser("restore-guide")
    restore_args.add_argument("--artifact", type=Path, required=True)
    prepare_args = commands.add_parser("assemble")
    prepare_args.add_argument("--tag", required=True)
    prepare_args.add_argument("--commit", required=True)
    prepare_args.add_argument("--artifacts", type=Path, required=True)
    prepare_args.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.command == "resolve":
        result = resolve(args.root, args.tag)
        if args.github_output:
            with args.github_output.open("a") as stream:
                stream.write("".join(key + "=" + value + "\n" for key, value in result.items()))
        print(json.dumps(result))
    elif args.command == "capture":
        capture(args.root, args.kind, args.platform, args.output)
    elif args.command == "restore-guide":
        restore_guide(args.root, args.artifact, git(args.root, "rev-parse", "HEAD"))
    else:
        require(git(args.root, "rev-parse", "HEAD") == args.commit, "Checkout does not match resolved tag")
        require(resolve(args.root, args.tag)["commit"] == args.commit, "Tag changed after resolution")
        result = prepare(args.root, args.tag, args.commit, args.artifacts, args.output)
        print("Prepared " + str(len(result["assets"]) + 2) + " assets from " + args.commit)

if __name__ == "__main__":
    main()

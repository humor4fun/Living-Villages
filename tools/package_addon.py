"""Create reproducible Bedrock import archives, with manifests at pack roots."""
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED, ZipInfo
import json

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "dist"

def archive(entries):
    stream = BytesIO()
    with ZipFile(stream, "w", compression=ZIP_DEFLATED) as bundle:
        for name, data in sorted(entries):
            info = ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            bundle.writestr(info, data)
    return stream.getvalue()

def main():
    OUT.mkdir(exist_ok=True)
    packs = []
    for name in ("living_villages_bp", "living_villages_rp"):
        folder = ROOT / "packs" / name
        json.loads((folder / "manifest.json").read_text())
        data = archive([(p.relative_to(folder).as_posix(), p.read_bytes()) for p in folder.rglob("*") if p.is_file()])
        with ZipFile(BytesIO(data)) as check:
            assert "manifest.json" in check.namelist()
            assert check.testzip() is None
        filename = name + ".mcpack"
        (OUT / filename).write_bytes(data)
        packs.append((filename, data))
    version = json.loads((ROOT / "package.json").read_text())["version"]
    target = OUT / f"LivingVillages-{version}.mcaddon"
    target.write_bytes(archive(packs))
    with ZipFile(target) as check:
        assert check.testzip() is None
        assert len(check.namelist()) == 2
    print(f"Created {target} ({target.stat().st_size:,} bytes)")

if __name__ == "__main__":
    main()

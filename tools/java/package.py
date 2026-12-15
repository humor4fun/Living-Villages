"""Package the verified native JAR with an offline Mac installation helper."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import hashlib
import json

root = Path(__file__).resolve().parents[2]
props = dict(line.split('=', 1) for line in (root/'java/gradle.properties').read_text().splitlines() if '=' in line)
version = props['mod_version']
jar = root/'java/build/libs'/f"living-villages-java-{version}.jar"
if not jar.is_file():
    raise SystemExit('Build first: bash tools/java/gradle.sh build')
with ZipFile(jar) as archive:
    metadata = json.loads(archive.read('fabric.mod.json'))
    assert metadata['version'] == version
    assert metadata['depends']['minecraft'] == props['minecraft_version']
    assert 'data/living_villages/catalog/index.json' in archive.namelist()
    assert not any('gametest' in n.lower() for n in archive.namelist()), 'Do not ship test-only classes'
files = {jar.name: jar.read_bytes()}
for dest, source in {
    'Install Living Villages.command': 'tools/java/mac/Install Living Villages.command',
    'README.txt': 'tools/java/mac/README.txt',
    'JAVA_EDITION.md': 'docs/JAVA_EDITION.md',
    'NOTICE.txt': 'NOTICE',
    'Living-Villages-Field-Guide.pdf': 'guidebook/Living-Villages-Field-Guide.pdf',
}.items():
    files[dest] = (root/source).read_bytes()
files['SHA256SUMS.txt'] = ''.join(f'{hashlib.sha256(data).hexdigest()}  {name}\n' for name, data in sorted(files.items())).encode()
out = root/'dist'/f'LivingVillages-Java-Mac-{version}.zip'
out.parent.mkdir(exist_ok=True)
with ZipFile(out, 'w', ZIP_DEFLATED) as archive:
    for name, data in sorted(files.items()):
        info = ZipInfo('LivingVillages-Java-Mac/'+name, date_time=(2026, 12, 15, 0, 0, 0))
        info.compress_type = ZIP_DEFLATED
        info.external_attr = (0o100755 if name.endswith('.command') else 0o100644) << 16
        archive.writestr(info, data)
print(f'Packaged {out.relative_to(root)} ({out.stat().st_size:,} bytes); offline files and SHA-256 checksums included.')

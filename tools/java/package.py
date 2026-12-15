"""Package a verified native JAR with an offline Mac installation helper."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import argparse
import hashlib
import json

ROOT = Path(__file__).resolve().parents[2]

def package_mac(root=ROOT, jar=None, guide=None, output_dir=None):
    props = dict(line.split('=', 1) for line in (root/'java/gradle.properties').read_text().splitlines() if '=' in line)
    version = props['mod_version']
    jar = Path(jar) if jar else root/'java/build/libs'/f"living-villages-java-{version}.jar"
    guide = Path(guide) if guide else root/'guidebook/Living-Villages-Field-Guide.pdf'
    if not jar.is_file():
        raise ValueError('Build first: bash tools/java/gradle.sh build')
    with ZipFile(jar) as archive:
        metadata = json.loads(archive.read('fabric.mod.json'))
        if metadata['version'] != version or metadata['depends']['minecraft'] != props['minecraft_version']:
            raise ValueError('JAR version or Minecraft dependency differs from gradle.properties')
        if 'data/living_villages/catalog/index.json' not in archive.namelist() or any('gametest' in n.lower() for n in archive.namelist()):
            raise ValueError('Do not ship missing catalog data or test-only classes')
        if archive.testzip() is not None:
            raise ValueError('Corrupt Java archive')
    files = {f'living-villages-java-{version}.jar': jar.read_bytes(), 'Living-Villages-Field-Guide.pdf': guide.read_bytes()}
    for dest, source in {
        'Install Living Villages.command': 'tools/java/mac/Install Living Villages.command',
        'README.txt': 'tools/java/mac/README.txt', 'JAVA_EDITION.md': 'docs/JAVA_EDITION.md', 'NOTICE.txt': 'NOTICE',
    }.items():
        files[dest] = (root/source).read_bytes()
    files['SHA256SUMS.txt'] = ''.join(f'{hashlib.sha256(data).hexdigest()}  {name}\n' for name, data in sorted(files.items())).encode()
    out = Path(output_dir or root/'dist')/f'LivingVillages-Java-Mac-{version}.zip'
    out.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(out, 'w', ZIP_DEFLATED) as archive:
        for name, data in sorted(files.items()):
            info = ZipInfo('LivingVillages-Java-Mac/'+name, date_time=(2026, 12, 15, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = (0o100755 if name.endswith('.command') else 0o100644) << 16
            archive.writestr(info, data)
    return out

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jar', type=Path)
    parser.add_argument('--guide', type=Path)
    parser.add_argument('--output-dir', type=Path)
    args = parser.parse_args()
    out = package_mac(ROOT, args.jar, args.guide, args.output_dir)
    print(f'Packaged {out} ({out.stat().st_size:,} bytes); offline files and SHA-256 checksums included.')

if __name__ == '__main__':
    main()

"""Explicit maintainer command; normal setup/build never refreshes dependency pins."""
import json
import urllib.request
from pathlib import Path

directory=Path(__file__).resolve().parent
lines=['# Locked guide dependencies; hashes are from each exact PyPI release.',
       '# Regenerate intentionally: python3 tools/guidebook/lock-requirements.py',
       '# All release hashes permit supported platforms; setup installs binary wheels only.','']
for raw in (directory/'requirements.txt').read_text().splitlines():
    raw=raw.strip()
    if not raw or raw.startswith('#'):
        continue
    name,version=raw.split('==')
    with urllib.request.urlopen('https://pypi.org/pypi/'+name+'/'+version+'/json',timeout=30) as response:
        metadata=json.load(response)
    if metadata['info']['version']!=version:
        raise ValueError('Unexpected PyPI version for '+name)
    hashes=sorted({entry['digests']['sha256'] for entry in metadata['urls']})
    if not hashes:
        raise ValueError('No release files for '+name)
    lines.append(raw+' '+chr(92))
    for index,digest in enumerate(hashes):
        lines.append('    --hash=sha256:'+digest+(' '+chr(92) if index<len(hashes)-1 else ''))
    lines.append('')
(directory/'requirements.lock').write_text(chr(10).join(lines)+chr(10))

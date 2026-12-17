"""Publish one validated asset set; retries never rewrite an already public release."""
from __future__ import annotations
import argparse
import json
import os
from pathlib import Path
import re
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, build_opener, HTTPRedirectHandler
from execution import validate_execution
from prepare import require, sha256, version_for_tag, SHA

class SafeRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        require(urlsplit(newurl).scheme == 'https', 'Do not redirect release credentials or assets to HTTP')
        redirect = super().redirect_request(req, fp, code, msg, headers, newurl)
        if redirect and urlsplit(req.full_url).netloc != urlsplit(newurl).netloc:
            redirect.remove_header('Authorization')
        return redirect

class GitHub:
    def __init__(self, repository, token):
        require(re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', repository), 'Invalid repository')
        require(bool(token), 'GITHUB_TOKEN is required')
        self.base = 'https://api.github.com/repos/' + repository
        self.token = token
        self.opener = build_opener(SafeRedirect())

    def request(self, path, method='GET', data=None, binary=False, upload=False):
        url = path if upload else self.base + path
        if upload:
            require(urlsplit(url).scheme == 'https' and urlsplit(url).hostname == 'uploads.github.com', 'Unexpected asset upload host')
        headers = {'Authorization': 'Bearer ' + self.token, 'Accept': 'application/octet-stream' if binary else 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28', 'User-Agent': 'Living-Villages-release'}
        if data is not None:
            if isinstance(data, dict):
                data = json.dumps(data).encode(); headers['Content-Type'] = 'application/json'
            else:
                headers['Content-Type'] = 'application/octet-stream'
        try:
            with self.opener.open(Request(url, data=data, method=method, headers=headers), timeout=120) as response:
                content = response.read()
                return content if binary else json.loads(content) if content else None
        except HTTPError as error:
            if error.code == 404 and method == 'GET':
                return None
            raise RuntimeError('GitHub API request failed: HTTP ' + str(error.code)) from error

    def tag_commit(self, tag):
        ref = self.request('/git/ref/tags/' + tag)
        require(ref is not None, 'Remote tag does not exist')
        obj = ref['object']
        for _ in range(8):
            if obj['type'] == 'commit':
                return obj['sha']
            require(obj['type'] == 'tag', 'Tag does not point to a commit')
            record = self.request('/git/tags/' + obj['sha'])
            require(record is not None, 'Annotated tag is unavailable')
            obj = record['object']
        raise ValueError('Too many nested annotated tags')

    def release(self, tag):
        # The tag endpoint is documented for published releases. List with the
        # write-scoped token so interrupted drafts are visible on a fresh retry.
        matches = [record for record in self.pages('/releases') if record['tag_name'] == tag]
        require(len(matches) <= 1, 'Multiple releases use this tag; leave them unchanged')
        if not matches:
            return None
        record = self.request('/releases/' + str(matches[0]['id']))
        require(record is not None, 'Release disappeared during lookup')
        # Do not rely on an embedded asset list: preserve user assets even when
        # they fall on a later API page.
        record['assets'] = self.pages('/releases/' + str(record['id']) + '/assets')
        return record

    def pages(self, path):
        records = []
        page = 1
        while True:
            batch = self.request(path + '?per_page=100&page=' + str(page))
            require(isinstance(batch, list), 'Missing paginated GitHub response')
            records.extend(batch)
            if len(batch) < 100:
                return records
            page += 1

    def create(self, tag, commit, body):
        return self.request('/releases', 'POST', {'tag_name': tag, 'target_commitish': commit, 'name': 'Living Villages ' + tag, 'body': body, 'draft': True, 'prerelease': True})

    def download(self, asset):
        require(isinstance(asset['id'], int), 'Invalid asset ID')
        result = self.request('/releases/assets/' + str(asset['id']), binary=True)
        require(result is not None, 'Release asset disappeared')
        return result

    def delete(self, asset):
        self.request('/releases/assets/' + str(asset['id']), 'DELETE')

    def upload(self, release, name, data):
        return self.request(release['upload_url'].split('{', 1)[0] + '?' + urlencode({'name': name}), 'POST', data, upload=True)

    def finish(self, release, body):
        self.request('/releases/' + str(release['id']), 'PATCH', {'draft': False, 'prerelease': True, 'body': body, 'make_latest': 'false'})

def sums_for(files):
    return {name: sha256(data) for name, data in files.items() if name != 'SHA256SUMS.txt'}

def parse_sums(content):
    rows = content.decode().splitlines()
    result = {}
    for row in rows:
        match = re.fullmatch(r'([0-9a-f]{64})  ([A-Za-z0-9_.+-]+)', row)
        require(match is not None, 'Invalid checksum manifest')
        digest, name = match.groups()
        require(name not in result, 'Duplicate checksum filename')
        result[name] = digest
    return result

def validate_files(folder):
    require(folder.is_dir(), 'Missing prepared release directory')
    require(not any(p.is_symlink() or not p.is_file() for p in folder.iterdir()), 'Release directory must contain only regular files')
    files = {p.name: p.read_bytes() for p in folder.iterdir()}
    return validate_payload(files)

def validate_payload(files):
    require('release-provenance.json' in files and 'SHA256SUMS.txt' in files, 'Missing release provenance/checksums')
    provenance = json.loads(files['release-provenance.json'])
    require(provenance['schema'] == 2 and SHA.fullmatch(provenance['commit']), 'Invalid provenance')
    version = version_for_tag(provenance['tag'])
    require(version == provenance['version'], 'Release provenance version differs from tag')
    java_version = provenance['javaVersion']
    require(re.fullmatch(r'[0-9A-Za-z.+-]+', java_version), 'Invalid Java version')
    expected_names = {'LivingVillages-' + version + '.mcaddon', 'living-villages-java-' + java_version + '.jar', 'LivingVillages-Java-Mac-' + java_version + '.zip', 'Living-Villages-Field-Guide.pdf', 'LivingVillages-Field-Guide-' + version + '.zip', 'release-provenance.json', 'SHA256SUMS.txt'}
    require(set(files) == expected_names, 'Release must contain exactly the seven intended assets')
    require(parse_sums(files['SHA256SUMS.txt']) == sums_for(files), 'Prepared release files differ from checksums')
    assets = provenance['assets']
    require(len({entry['name'] for entry in assets}) == len(assets), 'Duplicate provenance asset names')
    require({entry['name'] for entry in assets} == set(files) - {'SHA256SUMS.txt', 'release-provenance.json'}, 'Unexpected release files')
    for entry in assets:
        require(entry['sha256'] == sha256(files[entry['name']]) and entry['size'] == len(files[entry['name']]), 'Release provenance hash differs')
    for field in ('guideSourceDigest', 'javaContentDigest'):
        require(isinstance(provenance.get(field), str) and re.fullmatch(r'[0-9a-f]{64}', provenance[field]), 'Invalid content digest')
    builds = provenance.get('verifiedBuilds', [])
    require(len(builds) == 4, 'Missing required verified builds')
    for build, kind, host in zip(builds, ['bedrock', 'java', 'java', 'guide'],
                                 ['ubuntu-latest', 'ubuntu-latest', 'macos-latest', 'ubuntu-latest']):
        require(build.get('commit') == provenance['commit'] and build.get('version') == version, 'Build source differs from release')
        if kind != 'guide':
            require(build.get('kind') == kind and build.get('platform') == host, 'Build platform differs')
            require(build.get('javaVersion') == java_version, 'Build Java version differs')
        else:
            require(build.get('sourceDigest') == provenance['guideSourceDigest'], 'Guide source digest differs')
        validate_execution(build, kind, host)
    return provenance, files

def asset_map(release):
    result = {}
    for asset in release.get('assets', []):
        require(asset['name'] not in result, 'Duplicate remote asset names')
        result[asset['name']] = asset
    return result

def publish(client, folder):
    provenance, files = validate_files(folder)
    tag, commit = provenance['tag'], provenance['commit']
    require(client.tag_commit(tag) == commit, 'Remote tag changed or differs from prepared source')
    marker = '<!-- living-villages-release ' + tag + ' ' + commit + ' -->'
    release = client.release(tag)
    descriptions = []
    for build in provenance['verifiedBuilds']:
        e = build['execution']
        label = {'hosted': 'GitHub Actions hosted', 'self-hosted': 'GitHub Actions self-hosted', 'local': 'local'}[e['environment']]
        identity = '' if e['environment'] == 'local' else ' (run ' + e['runId'] + ', attempt ' + e['runAttempt'] + ')'
        descriptions.append('- ' + e['kind'] + ': ' + e['os'] + ', ' + label + identity + '; required gates passed.')
    body = (marker + '\n\nPrototype prerelease built from `' + commit + '`.\n\nVerified execution:\n'
            + '\n'.join(descriptions)
            + '\n\nDownload the add-on, Java JAR/Mac kit, printable guide or offline web guide below. '
              '`SHA256SUMS.txt` and `release-provenance.json` record the exact files, source and execution receipts.\n\n'
              'Graphical Minecraft, Android and Xbox device acceptance is separate; these builds do not establish a device playtest.\n')
    if release is None:
        release = client.create(tag, commit, body)
    require(marker in (release.get('body') or ''), 'Existing release is not owned by this source commit; leave it unchanged')
    remote = asset_map(release)
    require(set(remote) <= set(files), 'Existing release contains user assets; leave them unchanged')
    if not release['draft']:
        # A rerun may have different binary ZIP/PDF bytes. Validate the already
        # published set against its own recorded checksums, then leave it intact.
        require(set(remote) == set(files), 'Published release is incomplete; do not replace public assets automatically')
        downloaded = {name: client.download(asset) for name, asset in remote.items()}
        for name, digest in parse_sums(downloaded['SHA256SUMS.txt']).items():
            require(name in downloaded and sha256(downloaded[name]) == digest, 'Published asset is corrupt: ' + name)
        remote_provenance, _ = validate_payload(downloaded)
        require(remote_provenance['commit'] == commit and remote_provenance['tag'] == tag and remote_provenance['version'] == provenance['version'] and remote_provenance['javaVersion'] == provenance['javaVersion'], 'Published source differs')
        require(client.tag_commit(tag) == commit, 'Remote tag moved during verification')
        return 'already-published'
    for name, data in sorted(files.items()):
        previous = remote.get(name)
        if previous is not None:
            if sha256(client.download(previous)) == sha256(data):
                continue
            client.delete(previous)  # Only this workflow's unpublished draft.
        client.upload(release, name, data)
    refreshed = client.release(tag)
    require(refreshed is not None and refreshed['id'] == release['id'] and refreshed['draft']
            and marker in (refreshed.get('body') or ''), 'Draft ownership changed during upload')
    release = refreshed
    remote = asset_map(release)
    require(set(remote) == set(files), 'Draft release asset inventory differs')
    for name, data in files.items():
        require(sha256(client.download(remote[name])) == sha256(data), 'Uploaded asset verification failed: ' + name)
    require(client.tag_commit(tag) == commit, 'Remote tag moved during upload; leave the release as a draft')
    client.finish(release, body)
    return 'published'

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--assets', type=Path, required=True)
    args = parser.parse_args()
    client = GitHub(os.environ.get('GITHUB_REPOSITORY', ''), os.environ.get('GITHUB_TOKEN', ''))
    print(publish(client, args.assets))

if __name__ == '__main__':
    main()

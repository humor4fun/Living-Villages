"""Native guard schema/dispatch. Never guesses a verifier from a filename."""
import json
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'workflow'))
import verify_inputs as raw
import host_metadata as host

MAX_CONTROL = 8 * 1024 * 1024


def load_json(path, expected):
    raw.sha(expected)
    p = raw.path_name(path)
    raw.no_link_parents(p)
    if not p.is_absolute() or p.is_symlink() or not p.is_file() or p.stat().st_size > MAX_CONTROL:
        raise ValueError('Unsafe/oversized native guard control file')
    with p.open('rb') as stream:
        data = stream.read(MAX_CONTROL + 1)
    if len(data) > MAX_CONTROL:
        raise ValueError('Oversized native guard control file')
    if raw.digest(data) != expected:
        raise ValueError('Native guard binding changed')
    return json.loads(data, object_pairs_hook=raw.unique_object)


def kind(row):
    value = row.get('kind', 'verify_inputs')
    fields = {'manifest', 'sha256'} | ({'kind'} if 'kind' in row else set())
    if value == 'host_metadata':
        fields |= {'policy', 'policy_sha256'}
    if value not in ('verify_inputs', 'host_metadata') or set(row) != fields:
        raise ValueError('Unsupported native guard kind/schema')
    return value


def validate(row):
    """Static schema validation only; host SDK targets are not read or imported."""
    selected = kind(row)
    data = load_json(row['manifest'], row['sha256'])
    if selected == 'verify_inputs':
        # In particular schema_version/rows/ns host data cannot enter this route.
        return raw.load_bound(row['manifest'], row['sha256'])
    policy = load_json(row['policy'], row['policy_sha256'])
    host.validate_policy(policy, row['sha256'])
    host.validate_snapshot(data, policy)
    return data


def argv(row, python, root):
    validate(row)
    helper = 'host_metadata.py' if kind(row) == 'host_metadata' else 'verify_inputs.py'
    result = [python, str(Path(root) / 'tools/workflow' / helper),
              '--manifest', row['manifest'], '--manifest-sha256', row['sha256']]
    if kind(row) == 'host_metadata':
        result += ['--policy', row['policy'], '--policy-sha256', row['policy_sha256']]
    return result

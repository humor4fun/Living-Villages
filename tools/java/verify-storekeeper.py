"""Verify native registration and exact-once successful Storekeeper report cases. Runs no tests."""
import hashlib
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

REQUIRED = {
    'unit': {
        'nativeComponentCompatibilityAndCapacityChooseMergeBeforeEmptySlot',
        'categoriesDescribeActualNativeInputs',
        'crossChunkMergeInputAndCancellationAuthorityCannotChangeAfterDebit',
    },
    'server': {
        'storekeeperSameChunkMergeEveryExtractionAndAdmissionFaultRestartAndThirdRecipient',
        'storekeeperMergeRejectsMetadataChangesCrossChunkInputsAndFullOutputRetainsCustody',
        'storekeeperProductionEngineRequiresHousedStaffStationLinksTargetsAndLiveNativeSlots',
        'storekeeperCrossChunkBoundaryMergeEveryIoFaultIndependentReloadAndThirdRecipient',
        'storekeeperCrossChunkPlayerEditsAndCancellationRespectEachActualInput',
    },
}


def registration(root=Path('.')):
    entries = json.loads((root / 'java/src/gametest/resources/fabric.mod.json').read_text())['entrypoints']['fabric-gametest']
    classes = set()
    for path in (root / 'java/src/gametest/java/com/humor4fun/livingvillages').glob('*.java'):
        classes.update('com.humor4fun.livingvillages.' + name for name in re.findall(
            r'public\s+class\s+(\w+)\s+implements\s+FabricGameTest', path.read_text()))
    assert len(entries) == len(set(entries)), 'Duplicate native GameTest registration'
    assert set(entries) == classes, f'Native registration differs: {set(entries) ^ classes}'
    assert 'com.humor4fun.livingvillages.StorekeeperGameTests' in entries
    return sorted(classes)


def verify(units, server):
    assert units and server.is_file(), 'Missing fresh native reports'
    reports = []
    counts = {kind: {name: 0 for name in names} for kind, names in REQUIRED.items()}
    for kind, paths in [('unit', units), ('server', [server])]:
        for path in paths:
            root = ET.parse(path).getroot()
            for suite in root.iter():
                if suite.tag in ('testsuite', 'testsuites'):
                    for field in ('failures', 'errors', 'skipped'):
                        assert int(suite.get(field, '0')) == 0, f'{path}: {field}'
            for case in root.iter('testcase'):
                assert case.get('status') != 'skipped' and not any(
                    list(case.iter(tag)) for tag in ('failure', 'error', 'skipped')), str(path)
                actual = case.get('name', '').lower().removesuffix('()').rsplit('.', 1)[-1]
                for name in REQUIRED[kind]:
                    if actual == name.lower():
                        counts[kind][name] += 1
            reports.append({'path': str(path), 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()})
    for kind, names in counts.items():
        for name, count in names.items():
            assert count == 1, f'Required {kind} case must occur exactly once: {name} ({count})'
    return {'counts': counts, 'reports': reports}


if __name__ == '__main__':
    result = verify(sorted(Path('java/build/test-results/test').glob('TEST-*.xml')),
                    Path('java/build/reports/gametest.xml'))
    result['registered_classes'] = registration()
    print(json.dumps(result, sort_keys=True))

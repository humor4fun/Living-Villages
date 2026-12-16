"""Require fresh successful Storekeeper native cases after the foundation report proof."""
import hashlib
import json
from pathlib import Path
import xml.etree.ElementTree as ET

unit = sorted(Path('java/build/test-results/test').glob('TEST-*.xml'))
server = Path('java/build/reports/gametest.xml')
required = {
    'nativeComponentCompatibilityAndCapacityChooseMergeBeforeEmptySlot',
    'categoriesDescribeActualNativeInputs',
    'storekeeperSameChunkMergeEveryExtractionAndAdmissionFaultRestartAndThirdRecipient',
    'storekeeperMergeRejectsMetadataChangesCrossChunkInputsAndFullOutputRetainsCustody',
    'storekeeperProductionEngineRequiresHousedStaffStationLinksTargetsAndLiveNativeSlots',
}
found = set()
assert unit and server.is_file(), 'Missing fresh native reports'
reports = []
for path in [*unit, server]:
    root = ET.parse(path).getroot()
    for case in root.iter('testcase'):
        assert not any(list(case.iter(tag)) for tag in ('failure', 'error', 'skipped')), str(path)
        for name in required:
            if name.lower() in case.get('name', '').lower():
                found.add(name)
    reports.append({'path': str(path), 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()})
assert found == required, 'Missing required Storekeeper cases: ' + str(sorted(required - found))
print(json.dumps({'required_cases': sorted(found), 'reports': reports}, sort_keys=True))

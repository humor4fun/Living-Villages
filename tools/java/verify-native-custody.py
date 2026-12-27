"""Manager-run fresh report proof; no test execution or artifact generation."""
import argparse
import hashlib
import json
import re
from pathlib import Path
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("mode", choices=["fresh", "results"])
args = parser.parse_args()
build = Path("java/build")
server = build / "reports/gametest.xml"
units = sorted((build / "test-results/test").glob("TEST-*.xml"))
if args.mode == "fresh":
    assert not (build / "gametest").exists(), "Old server world exists"
    assert not server.exists() and not units, "Old native XML exists"
    assert not Path("java/run").exists(), "Unexpected legacy server world exists"
    print("Fresh native world and XML absence verified")
    raise SystemExit()
assert server.is_file() and units, "Missing fresh native reports"

def cases(path):
    root = ET.parse(path).getroot()
    for suite in root.iter():
        if suite.tag in ("testsuite", "testsuites"):
            for key in ("failures", "errors", "skipped"):
                assert int(suite.get(key, "0")) == 0, f"{path}: {key}"
    result = list(root.iter("testcase"))
    assert result, f"Empty native report: {path}"
    assert not any(list(c.iter("failure")) + list(c.iter("error")) + list(c.iter("skipped")) for c in result), str(path)
    return result

unit_cases = [case for path in units for case in cases(path)]
server_cases = cases(server)
required_units = [
    "fiveStepRemainderProtocolReopensEveryCommitAndRetriesUncreditedOutput",
    "wholeTwelveCancellationBeforeProofAndOnlyThreeAfterProofRemainDistinct",
    "authorityMutationsAndGenericSamePhaseRemainRefusedWithBytesIntact",
    "malformedReopenAndInitialLaterPhasesPreserveRawFile",
    "exactThreeRecipePayloadShapesAndMalformedInitialAuthority",
    "seedEmergencyAndWholeBatchTargetsRemainIndependentUnderDemand",
    "reservesRejectFractionalNegativeOverflowAndText",
    "bakeryAcceptsOnlyEnoughRealPlainWheatAndPreservesSpecialIngredients",
    "validVersionTwoJsonRequiresLiveCheckedIssuanceAuthority",
    "everyMigrationBoundaryPreservesLegacyAuthorityAndResumesChecked",
    "retirementRenewsCapacityBeyondTwiceLimitAndNeverReadmitsOldIds",
    "everyRetirementWalBoundaryFailsClosedAndRestartCannotReplay",
    "checkedLegacyMigrationPreservesRecordsAndUnknownMetadata",
    "thirdRecipientCannotCollectBeforeDurableAdmissionEvenWhenTargetProofFails",
    "legacyUnprovenAdmissionVersionIsPreservedAndNeverUpgraded",
    "independentPartialSavesEveryJournalAndPhysicalBoundaryBothSaveOrdersRepeatedRestart",
    "actualWalWriteReadForceRenameAndDirectoryFailuresNeverAuthorizeDebit",
    "missingCorruptUnknownAndExternallyChangedJournalsPreserveRawFiles",
    "cancellationRetainsIntentAndTerminalTombstoneWithoutRecipeKnowledge",
    "everyJournalBoundaryPreservesOneNativeOwnerAndNeverReplays",
]
required_server = [
    "bakerOldSourceFileAndIndependentRecipientsCannotDuplicateUnprovedRemainder",
    "bakerPaidBreadPickedUpBeforeDoneNeverReplaysAfterIndependentSave",
    "bakerEveryCheckedWalBoundaryReloadsPartialDebitAndOnePaidRecipe",
    "bakerPhysicalProofFailuresAndThirdRecipientsNeverEscapeUnpaidBread",
    "bakerNativeEngineChecksHousingStaffStationEditsAndRecoverableCancellation",
    "custodyProductionBeginRefusesValidUnissuedVersionTwoBeforeNativeMutation",
    "custodyUnloadedTerminalChunksRetainBoundedHistoryAndNeverForceLoad",
    "custodyOverTwiceLifetimeLimitReclaimsActualReceiptsAndRejectsStaleNativeOrders",
    "custodyRetirementEveryActualChunkBoundaryPreservesPayloadAndResumes",
    "custodyPlayerAndHopperCannotEscapeStagedCreditOnAnyProofFailureOrReplayAfterPickup",
    "custodyActualChunkIoFailuresReconstructNewParticipantsAndJournalAtEveryBoundary",
    "custodyPhysicalChunkDiskReconstructionAcrossBorderPreservesExactComponents",
    "custodyDoubleChestPhysicalHalvesAliasesAndReplacementFailClosed",
    "custodyEditedSourceFullOutputAndMissingJournalNeverGuessOrOverwrite",
    "serviceHandoffPreservesNativeEnchantedCustomEquipmentAndNeverReplays",
    "clinicAssignsHealerAtRealStationAndTreatsWithoutTakingItems",
]
# Every merged registered server case must remain in the fresh report, including
# faction private-pack/home provenance, grave, harvest/forestry and Baker cases.
registration = json.loads(Path("java/src/gametest/resources/fabric.mod.json").read_text())
for entry in registration["entrypoints"]["fabric-gametest"]:
    source = Path("java/src/gametest/java") / (entry.replace(".", "/") + ".java")
    declared = re.findall(r"@GameTest\b.*?\bpublic\s+void\s+(\w+)\s*\(", source.read_text(), re.S)
    assert declared, f"No native cases for registered class: {entry}"
    required_server.extend(name for name in declared if name not in required_server)

for names, reports in [(required_units, unit_cases), (required_server, server_cases)]:
    for name in names:
        assert any(name.lower() in case.get("name", "").lower() for case in reports), f"Required case missing: {name}"
print(json.dumps({"unit_cases": len(unit_cases), "server_cases": len(server_cases), "required_units": required_units,
                  "required_server": required_server, "reports": [{"path": str(p), "sha256": hashlib.sha256(p.read_bytes()).hexdigest()} for p in [*units, server]]}, indent=2))

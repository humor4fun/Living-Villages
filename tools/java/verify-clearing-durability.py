"""Require issue 24 native adapter/unit execution; never starts a server or grants readiness."""
from pathlib import Path
import hashlib
import json
import sys
import xml.etree.ElementTree as ET

if sys.argv[1:] not in ([], ['--support-only']):
    raise SystemExit('Usage: verify-clearing-durability.py [--support-only]')
support_only = sys.argv[1:] == ['--support-only']
server = Path('java/build/reports/gametest.xml')
units = sorted(Path('java/build/test-results/test').glob('TEST-*ClearingJournalTest.xml'))
if not units:
    raise SystemExit('ClearingJournalTest native unit report missing')

def cases(report):
    root = ET.parse(report).getroot()
    found = list(root.iter('testcase'))
    if not found or any(list(c.iter('failure')) + list(c.iter('error')) + list(c.iter('skipped')) for c in found):
        raise SystemExit('Missing, failed or skipped cases: ' + str(report))
    for suite in root.iter():
        if suite.tag in ('testsuite', 'testsuites') and any(int(suite.get(k, '0')) for k in ('failures', 'errors', 'skipped')):
            raise SystemExit('Suite reports failures/errors/skips: ' + str(report))
    return found

required_server = [
    'actualDispatchRetainsSoleBridgeUntilFarSideWorkThenClearsItsCommissionedFloor',
    'actualDispatchCanClearBridgeFirstWhenNativeWalkingUsesAnAlternateReturnRoute',
    'actualDispatchCompletesEveryCommissionedCorridorFloorWithoutBanningSupportHarvest',
    'actualDispatchWithNoSupportedRemainingAccessWaitsWithoutToolOrTerrainDebit',
    'explicitManualUnpaidResurveyClearsStaleGateKeepsSeedSuppliesAndRefusesPaidOrActiveOrders',
    'actualNativeStructureStartBoundsProtectNaturalLookingForeignBuildWithoutWholeChunkLock',
    'actualNativeRaycastAndLivingSupportPreventHiddenFaceAndOwnFloorToolIssuance',
    'nativeStandingSupportLostAtPrivateToolWriteLeavesOriginalToolAndOreIntact',
    'nativeOneStepNavigationStopsBeforeChangedSupportAndRejectsGapWaterAndRoof',
    'actualNewChunkGenerationRetainsEarlierLoadListenerMutationInsteadOfCertifyingIt',
    'explicitLegacyMissingHistoryModelNeverTreatsMatchingNativeStoneAsNaturalProof',
    'nativeUndergroundFrontierWalksPastBuriedCursorAndReturnsHarvestToDistantStore',
    'nativeCapacityHoldsEmptySlotsAndForeignFillCancelsWithoutTerrainOrToolDebit',
    'privateSourceAfterimageContainsExactSilkLootAndWearWhileForeignInventorySurvives',
    'eachSourceNativeWriteSyncReadFailureExposesNeitherLiveAirNorPublicLoot',
    'durableForeignEditBeforeSourceWriteIsNeverReplacedByStaleWholeChunkAfterimage',
    'nativeToolTierWornToolLastUseAndFullRealOutputNeverSilentlyRemoveSource',
    'equippedNativeWorkerToolOreAndCollectedStoreSettleAcrossFreshWalObjectsThenRetire',
    'retainedNativeHarvestWithoutOriginalEntityNeedsPhysicalReceipt',
    'ordinarySaveAfterPrivateSourceFailureRetainsEscrowAndNewerForeignEditUntilSafeRetry',
    'ordinarySaveAfterPrivateCollectorFailureRetainsExactlyOneCreditAndForeignInventory',
    'largeFinalPlotScanRestartsAfterAnAlreadyInspectedNativeCellChanges',
    'actualNativePlayerPlacementProtectsOreAndRootedTreeWithColdSectionBits',
    'interruptedToolProofThenRemovedWorkerSettlesExactOriginalToolWithoutHarvest',
    'removalBeforeToolProofDebitsRealToolBeforeOriginalEntityDisappears',
    'nativeWorkerDeathReturnsOriginalToolToCheckedRecipientBeforeCancellationCompletes',
    'issuedToolSurvivesNativeUnloadedRemovalReasonAndCancellation',
    'exactOpaqueToolReturnsAndIsReissuedAcrossTwoNativeOreCells',
    'nativeLastTwoUsesBreakToolOnlyAfterSecondProvenCell',
    'frozenOrderUsesBothCrewsRetainsTreeAttachmentsAndResumesOnlyOriginalDesign',
]
required_units = [
    'accessEnumerationReadsInactivePartialBatchProofWithoutInventingCompletionFromCurrentCursor',
    'overlappingCrewsCannotIssueTheSameFaceBeforeTheOriginalNativeOperationRetires',
    'generationReceiptPreservesLoadTimeChangesAndMalformedBitmapsRemainConservative',
    'noncontiguousFrontierProofSurvivesRestartWithoutMovingTheFrozenCursorAcrossAHole',
    'partialFrontierBatchesSwitchColdAndRepeatedNoChangeArchivesRemainReadableThroughGc',
    'oldMonotonicBatchPrefixMigratesAsCompletedAndNeverReissuesRetiredCells',
    'treeAttachmentDependencyIsGlobalAcrossColdFrontierBatchSwitches',
    'checkedCapacityRoundTripsAndReleasesOnlySettledPhysicalObligations',
    'oldPendingConstructionNbtRoundTripDoesNotCreateOrRewriteClearing',
    'checkedIssuanceSurvivesFreshObjectsAndStaleCellCannotReplayAfterRetirement',
    'everyActualWalBoundaryKeepsSourceAuthoritativeUntilCheckedIssuanceReturns',
    'detachedPaletteExpansionChangesOnlyApprovedCellAndPreservesUnrelatedNativeData',
    'nativeBatchCursorRequiresTerminalHarvestAndSurvivesOldJsonAndRetirement',
    'orderMigrationAcceptsDurableOperationButNeverChangesOldConstruction',
    'checkedClearedPreimageChangesOnlyProvenFundingCellsAndKeepsDesign',
    'largeFrozenSurveyRestoresLaterBatchFromOlderOrderProjection',
    'opaqueNativeOperationPagesRoundTripBeyondTheOldWholeWalReaderBound',
    'finishedOrdersReleaseActiveCapacityWhileAnInflightOriginalToolRemainsAuthoritative',
    'immutableSurveyShardsSurviveColdReadersAndGcNeverTouchesAnotherOrdersProof',
    'terminalReceiptInterruptedBeforeRootReleaseRetriesAfterOtherIssuance',
    'deferredCanopyOver4096AndMutableJsonIndexResumeIn32CellWindows',
    'preimagesTraverseTheEntireLargeFrozenTemplateWithoutSkippingOrRewritingLegacyJournals',
    'placementBitsScalePast8192WithoutBlockingUneditedNaturalCellsAndKeepLegacyMarkers',
]
server_cases = cases(server)
if support_only:
    required_server = required_server[:4]  # Explicit partial mechanics admission, never the full gate.
    if len(server_cases) != len(required_server):
        raise SystemExit('Unexpected/missing server cases outside the four-case support-only admission')
for required, actual in [(required_server, server_cases), (required_units, [case for p in units for case in cases(p)])]:
    for name in required:
        matched = [c for c in actual if name.lower() in c.get('name', '').lower()]
        if len(matched) != 1:
            raise SystemExit('Required native case did not execute exactly once: ' + name)
print(json.dumps({'reports': [{'path': str(p), 'sha256': hashlib.sha256(p.read_bytes()).hexdigest()} for p in [server, *units]],
                  'required_server': required_server, 'required_units': required_units,
                  'support_only': support_only, 'scope': 'PARTIAL four support/dispatch GameTests plus full ClearingJournalTest; NOT full Java/issue24 readiness' if support_only else 'Java native source/tool/admission fixtures only; full issue24 acceptance remains incomplete'}))

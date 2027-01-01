"""Exhaustive owned live-job admission audit; static/model checks, not native proof."""
import importlib.util
import json
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[3]
FIXTURES = ROOT / 'java/src/gametest/java/com/humor4fun/livingvillages'
spec = importlib.util.spec_from_file_location('fixture_job_views', ROOT/'tools/java/verify-required-cases.py')
v = importlib.util.module_from_spec(spec); spec.loader.exec_module(v)


def body(source, name):
    code, _ = v.java_views(source)
    m = re.search(r'\b' + re.escape(name) + r'\s*\([^)]*\)\s*(?:throws[^{}]+)?\{', code)
    if not m: raise AssertionError('Missing authored method ' + name)
    depth = 1
    for end in range(m.end(), len(code)):
        depth += (code[end] == '{') - (code[end] == '}')
        if depth == 0: return source[m.end():end]
    raise AssertionError('Unclosed authored method')


def require_order_failure_cleanup(source):
    """Check the actual async catch, allowing diagnostics between stop and cleanup."""
    code, _ = v.java_views(source)
    matches=list(re.finditer(r'catch\s*\(\s*Exception\s*\|\s*Error\s+ex\s*\)\s*\{',code))
    if len(matches)!=1:raise AssertionError('Ambiguous order async failure handler')
    match=matches[0];depth=1
    for end in range(match.end(),len(code)):
        depth+=(code[end]=='{')-(code[end]=='}')
        if depth==0:break
    else:raise AssertionError('Unclosed order async failure handler')
    failure=source[match.end():end]
    failure_code=code[match.end():end]
    if not re.match(r'\s*done\[0\]\s*=\s*true\s*;',failure_code):
        raise AssertionError('Order async failure must stop callback before cleanup')
    if 'try{throw ClearingFixtureJobs.failed(w,town,ex,miner,logger);}finally{chunks.close();}' not in failure_code:
        raise AssertionError('Order failure must retain exact own-worker/foreign-town cleanup and ticket release')
    return failure


# Every site that publishes an active job into a real shared ServerWorld town
# registry. Detached JUnit NBT migration models never publish to such a world.
SITES = {
    ('ClearingApproachGameTests.java', 'nativeUndergroundFrontierWalksPastBuriedCursorAndReturnsHarvestToDistantStore'): (21, 3, 1),
    ('ClearingApproachGameTests.java', 'explicitManualUnpaidResurveyClearsStaleGateKeepsSeedSuppliesAndRefusesPaidOrActiveOrders'): (1, 2, 1),
    ('ClearingSourceGameTests.java', 'frozenOrderUsesBothCrewsRetainsTreeAttachmentsAndResumesOnlyOriginalDesign'): (3, 4, 6),
    ('ClearingSourceGameTests.java', 'normalWorldTicksReviewApproveCancelPackedOutputThenHarvestNativeOre'): (3, 2, 2),
    ('ClearingSourceGameTests.java', 'largeFinalPlotScanRestartsAfterAnAlreadyInspectedNativeCellChanges'): (130, 2, 1),
    ('ClearingSupportGameTests.java', 'run'): None,  # Declared real cottage-parlor bounds, independently checked by its layout guard.
}


def audit(sources):
    found = set()
    for file, source in sources.items():
        code, _ = v.java_views(source)
        if re.search(r'\btowns\s*\.\s*add\s*\(', code):
            raise AssertionError('Unguarded live publication in ' + file)
        if re.search(r'\btowns\s*\.\s*(?:remove|clear)\s*\(', code):
            raise AssertionError('Unchecked live cleanup in ' + file)
        count = len(re.findall(r'ClearingFixtureJobs\s*\.\s*publish\s*\(', code))
        sites = [site for site in SITES if site[0] == file]
        if count != len(sites): raise AssertionError('Unaccounted fixture publisher in ' + file)
        for site in sites:
            text = body(source, site[1]); dims = SITES[site]
            if 'ClearingFixtureJobs.publish(c,town' not in text: raise AssertionError('Missing admission ' + str(site))
            if dims is not None:
                actual = tuple(int(re.search(r'template\.addProperty\("'+key+r'",(\d+)\)', text).group(1)) for key in ('width','height','depth')) if site[1] != 'explicitManualUnpaidResurveyClearsStaleGateKeepsSeedSuppliesAndRefusesPaidOrActiveOrders' else tuple(int(re.search(r'\\"'+key+r'\\":(\d+)', text).group(1)) for key in ('width','height','depth'))
                if actual != dims: raise AssertionError('Wrong declared dimensions ' + str(site))
            if site[0] == 'ClearingSupportGameTests.java':
                required = ['java.nio.file.Files.createDirectories(file.getParent())',
                            'CustodyJournal.forceDirectory(file.getParent().getParent())',
                            'CustodyJournal.write(file,proof)',
                            'CustodyJournal.read(file).equals(proof)', 'c.complete()']
                offset = -1
                for token in required:
                    at = text.find(token)
                    if at <= offset: raise AssertionError('Missing or reordered durable support proof ' + token)
                    offset = at
            found.add(site)
    if found != set(SITES): raise AssertionError('Missing owned publication sites')
    return found


class FixtureJobsTests(unittest.TestCase):
    def setUp(self):
        self.sources = {p.name:p.read_text() for p in FIXTURES.glob('Clearing*GameTests.java')}

    def test_all_owned_synthetic_live_job_publishers_are_accounted_and_admitted(self):
        self.assertEqual(audit(self.sources), set(SITES))
        helper = (FIXTURES/'ClearingFixtureJobs.java').read_text()
        self.assertLess(helper.index('Fixture dimensions must be positive'), helper.index('towns.add(town)'))
        self.assertLess(helper.index('Fixture cell escapes declared dimensions'), helper.index('towns.add(town)'))
        for assertion in ['PublicSpaces.within(bounds,at,0)', 'PublicSpaces.reserved(w,origin,null)', 'job.add("project",project)', 'intValueExact()', 'isNumber()']:
            self.assertIn(assertion, helper)

    def test_schema_drift_or_new_unchecked_publisher_cannot_hide_in_the_audit(self):
        changed = dict(self.sources)
        changed['ClearingApproachGameTests.java'] = changed['ClearingApproachGameTests.java'].replace('template.addProperty("width",21);', '', 1)
        with self.assertRaises((AssertionError, AttributeError)): audit(changed)
        changed = dict(self.sources)
        changed['ClearingApproachGameTests.java'] += '\nclass Extra { void f() { SettlementState.get(w).towns.add(town); } }'
        with self.assertRaisesRegex(AssertionError, 'Unguarded'): audit(changed)
        changed = dict(self.sources)
        changed['ClearingSourceGameTests.java'] = changed['ClearingSourceGameTests.java'].replace('template.addProperty("width",130)', 'template.addProperty("width",129)', 1)
        with self.assertRaisesRegex(AssertionError, 'Wrong declared'): audit(changed)
        changed = dict(self.sources)
        changed['ClearingSupportGameTests.java'] = changed['ClearingSupportGameTests.java'].replace('ClearingFixtureJobs.cleanup(w,town,worker)', 'SettlementState.get(w).towns.remove(town)', 1)
        with self.assertRaisesRegex(AssertionError, 'Unchecked live cleanup'): audit(changed)
        order=body(self.sources['ClearingSourceGameTests.java'],'frozenOrderUsesBothCrewsRetainsTreeAttachmentsAndResumesOnlyOriginalDesign')
        original=require_order_failure_cleanup(order)
        self.assertIn('LV_CLEARING_ORDER_FAILURE',original)
        for damaged in [original.replace('done[0]=true;','',1),
                        original.replace('ClearingFixtureJobs.failed(w,town,ex,miner,logger)','new RuntimeException(ex)',1),
                        original.replace('chunks.close();','',1)]:
            with self.subTest(damaged=damaged),self.assertRaises(AssertionError):
                require_order_failure_cleanup(order.replace(original,damaged,1))

        for token in ['java.nio.file.Files.createDirectories(file.getParent())',
                      'CustodyJournal.forceDirectory(file.getParent().getParent())',
                      'CustodyJournal.write(file,proof)', 'CustodyJournal.read(file).equals(proof)']:
            changed = dict(self.sources)
            changed['ClearingSupportGameTests.java'] = changed['ClearingSupportGameTests.java'].replace(token, 'removedRequiredProof', 1)
            with self.assertRaisesRegex(AssertionError, 'durable support proof'): audit(changed)


    def test_authored_extents_cover_cells_without_changing_world_harvest_positions(self):
        underground = [(x,y+1,0) for x in range(15,21) for y in range(2)]
        large = [(x,1,0) for x in range(130)]
        # Explicit fixture tree geometry: trunk/canopy/cocoa and ore, with the
        # original world coordinates retained when only design origin is shifted.
        tree = [(0,0,0), (1,0,-4)] + [(0,y,-4) for y in range(3)] + [(dx,2,-4+dz) for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]]
        origin = (-1,-1,-5)
        shifted = [tuple(p-o for p,o in zip(at,origin)) for at in tree]
        for cells,dims in [(underground,(21,3,1)),(large,(130,2,1)),(shifted,(3,4,6)),([(0,1,0)],(1,2,1))]:
            self.assertTrue(all(all(0 <= n < d for n,d in zip(at,dims)) for at in cells))
        self.assertEqual([tuple(n+o for n,o in zip(at,origin)) for at in shifted], tree)
        source = body(self.sources['ClearingSourceGameTests.java'], 'frozenOrderUsesBothCrewsRetainsTreeAttachmentsAndResumesOnlyOriginalDesign')
        self.assertIn('var designOrigin=source.add(-1,-1,-5)', source)
        live_order=body(self.sources['ClearingSourceGameTests.java'],'normalWorldTicksReviewApproveCancelPackedOutputThenHarvestNativeOre')
        for token in ['ClearingOrders.review(player,town)','ClearingOrders.approve(player,town,worker.getUuid())','ClearingOrders.cancel(player,town)',
                      'Production approved clearing enabled without fixture authority','store.setStack(25,ItemStack.EMPTY)','GraveDisk.chunk(w,worker.getChunkPos(),true)','worn.setDamage(13)']:
            self.assertIn(token,live_order)
        self.assertNotIn('stepNative(',live_order)
        self.assertNotIn('new ClearingHarvest(',live_order)
        self.assertNotIn('ClearingStoreAdmission.admit(',live_order)
        orders=(ROOT/'java/src/main/java/com/humor4fun/livingvillages/ClearingOrders.java').read_text()
        admission=body(orders,'enabled')
        self.assertIn('!ClearingHarvest.VERIFIED||w==null||town==null||!w.getServer().isOnThread()',admission)
        self.assertIn('for(var registered:SettlementState.get(w).towns)if(registered==town)return true;',admission)
        self.assertIn('return false;',admission)
        self.assertNotRegex(admission,r'\.equals\s*\(|\.contains\s*\(|deepCopy|PERMIT|ACTIVE')
        for token in ['Copied/foreign registration cannot borrow activation','Stale registration cannot borrow replacement authority','Fresh deserialized authoritative registration enabled','Removed registration loses native authority','finally{registrations.set(registration,town);}']:
            self.assertIn(token,live_order)
        self.assertNotIn('Only this exact fixture town enabled',live_order)
        self.assertIn('boolean allowBegin=enabled(w,town)',orders)
        self.assertIn('static final boolean VERIFIED = true',(ROOT/'java/src/main/java/com/humor4fun/livingvillages/ClearingHarvest.java').read_text())
        self.assertFalse((FIXTURES/'ClearingLivePermit.java').exists())
        self.assertFalse((FIXTURES/'testmixin/ClearingLiveGateMixin.java').exists())
        self.assertNotIn('ClearingLiveGateMixin',(ROOT/'java/src/gametest/resources/living_villages_test.mixins.json').read_text())


        for method in ['privateSourceAfterimageContainsExactSilkLootAndWearWhileForeignInventorySurvives',
                       'durableForeignEditBeforeSourceWriteIsNeverReplacedByStaleWholeChunkAfterimage']:
            witness=body(self.sources['ClearingSourceGameTests.java'],method)
            self.assertIn('var foreign=sameParticipantNeighbor(at)',witness)
            self.assertIn('try(var chunks=new ClearingFixtureJobs.Chunks(w,at,foreign))',witness)
            self.assertIn('new ChunkPos(at).equals(new ChunkPos(foreign))',witness)
        neighbor=body(self.sources['ClearingSourceGameTests.java'],'sameParticipantNeighbor')
        self.assertIn('(at.getX()&15)==15?at.west():at.east()',neighbor)
        for x in [*range(-33,34),4717900+3]:
            with self.subTest(x=x):
                adjacent=x-1 if (x&15)==15 else x+1
                self.assertNotEqual(adjacent,x);self.assertEqual(adjacent>>4,x>>4)
        self.assertNotEqual((4717900+3)>>4,(4717900+3+1)>>4,'Observed old east-neighbor assumption crosses actual chunk boundary')
        inventory=body(self.sources['ClearingSourceGameTests.java'],'inventory')
        for required in ['image.contains("xPos",3)','image.contains("zPos",3)','image.getInt("xPos")== (at.getX()>>4)','image.getInt("zPos")== (at.getZ()>>4)']:
            self.assertIn(required,inventory)
        foreign=body(self.sources['ClearingSourceGameTests.java'],'durableForeignEditBeforeSourceWriteIsNeverReplacedByStaleWholeChunkAfterimage')
        self.assertLess(foreign.index('NbtHelper.fromBlockState(Blocks.GLASS.getDefaultState())'),foreign.index('NbtHelper.fromBlockState(Blocks.DIRT.getDefaultState())'))

        self.assertIn('new ClearingFixtureJobs.Chunks(w,source,trunk,output)', source)
        self.assertNotIn('w.getChunk(trunk.add(x,0,z))', source)
        self.assertIn('w.getForcedChunks().contains(new ChunkPos(participant).toLong())', source)
        self.assertGreaterEqual(source.count('finally{chunks.close();}'),3)
        self.assertIn('LV_CLEARING_ORDER_FAILURE', source)
        self.assertIn('w.shouldTickEntity(logger.getBlockPos())', source)
        self.assertIn('++turns[0]<1800', source)
        # Actual failed geometry: GameTest base z is a chunk boundary; the tree
        # at source.north(4) crosses it. Loading that chunk once is not a ticket.
        base_z=-6676384
        self.assertEqual((base_z+3)>>4,base_z>>4)
        self.assertNotEqual((base_z+3-4)>>4,base_z>>4)

        live = body(self.sources['ClearingSourceGameTests.java'], 'sameLiveFailure')
        self.assertIn('var participant=sourceFault?at:output', live)
        self.assertIn('(participant.getZ()&15)==15?participant.north():participant.south()', live)
        self.assertIn('new ChunkPos(participant).equals(new ChunkPos(foreign))', live)
        self.assertIn('ClearingAfterimage.remove(GraveDisk.chunk(w,new ChunkPos(foreign),false),foreign', live)
        self.assertLess(live.index('var acceptedCopy=accepted.copy()'), live.index('var ordinaryImage='))
        self.assertLess(live.index('var ordinaryImage='), live.index('var ordinarySaved=NativeStoreCustody.persist'))
        self.assertLess(live.index('var ordinarySaved=NativeStoreCustody.persist'), live.index('var fresh=new ClearingJournal'))
        for image in ['authority-before-save.nbt','accepted-private.nbt','ordinary-image.nbt','ordinary-forced.nbt']:
            self.assertIn(image, live)
        self.assertIn('ordinarySaved.equals(cold)&&accepted.equals(acceptedCopy)&&j.get(id).equals(authorityBefore)', live)


        for axis in ('X','Y','Z'):
            self.assertIn('at.get'+axis+'()-designOrigin.get'+axis+'()', source)
            self.assertIn('origin.addProperty("'+axis.lower()+'",designOrigin.get'+axis+'())', source)

    def test_owned_failure_cleanup_and_required_settlement_defaults_cannot_clear_foreign_towns(self):
        helper = (FIXTURES/'ClearingFixtureJobs.java').read_text()
        for key in ['last','bank','age','layoutSeed','builder','paused','project','completed','residents','stores','credit']:
            self.assertIn('"'+key+'"', helper)
        for text in ['if(towns.get(n)==town)towns.remove(n)', 'towns.get(n)!=foreign.get(n)', 'worker.discard()', 'failure.addSuppressed(cleanup)', 'return new RuntimeException(failure)']:
            self.assertIn(text, helper)
        self.assertNotIn('towns.clear()', helper)
        for file,method in SITES:
            text=body(self.sources[file],method)
            if method in ['nativeUndergroundFrontierWalksPastBuriedCursorAndReturnsHarvestToDistantStore','frozenOrderUsesBothCrewsRetainsTreeAttachmentsAndResumesOnlyOriginalDesign']:
                self.assertIn('catch(Exception|Error ex)', text)
                if method == 'nativeUndergroundFrontierWalksPastBuriedCursorAndReturnsHarvestToDistantStore':
                    self.assertIn('done[0]=true;try{throw ClearingFixtureJobs.failed(w,town,ex,worker);}finally{tickets.close();}', text)
                else:require_order_failure_cleanup(text)
            elif method == 'normalWorldTicksReviewApproveCancelPackedOutputThenHarvestNativeOre':
                self.assertIn('done[0]=true;player.discard();try{throw ClearingFixtureJobs.failed(w,town,ex,worker);}finally{chunks.close();}',text)
                self.assertIn('Production approved clearing enabled without fixture authority',text)
                self.assertNotIn('permit',text)
                self.assertIn('ClearingFixtureJobs.failed(w,town,ex,worker)',text)
                self.assertIn('finally{chunks.close();}',text)
            elif method == 'run':
                self.assertIn('done[0]=true;ClearingFixtureJobs.cleanup(w,town,worker);',text)
                self.assertIn('done[0]=true;var failure=ClearingFixtureJobs.failed(w,town,ex,worker);',text)
                self.assertEqual(text.count('w.setChunkForced(cp.x,cp.z,false)'),4)
                self.assertNotIn('worker.discard()',text)
                self.assertNotIn('towns.remove',text)
            else:self.assertIn('try(var fixture=ClearingFixtureJobs.publish(c,town))',text)
        self.assertIn('@Override public void close(){cleanup(world,town,workers);}',helper)
        underground = body(self.sources['ClearingApproachGameTests.java'], 'nativeUndergroundFrontierWalksPastBuriedCursorAndReturnsHarvestToDistantStore')
        self.assertIn('new ClearingFixtureJobs.Chunks(w,start,start.east(23),start.south())', underground)
        self.assertEqual(underground.count('finally{tickets.close();}'), 3)
        self.assertIn('LV_CLEARING_UNDERGROUND_FAILURE', underground)
        self.assertIn('!world.getForcedChunks().contains(at.toLong())', helper)
        self.assertIn('acquired.add(at);world.setChunkForced(at.x,at.z,true)', helper)
        self.assertIn('world.setChunkForced(at.x,at.z,false);acquired.remove(at)', helper)

        producer = body(self.sources['ClearingSourceGameTests.java'], 'equippedNativeWorkerToolOreAndCollectedStoreSettleAcrossFreshWalObjectsThenRetire')
        self.assertIn('List.of(source,output,collectorAt)', producer)
        self.assertIn('if(!w.getForcedChunks().contains(chunk.toLong()))', producer)
        self.assertIn('acquired.add(chunk);w.setChunkForced(chunk.x,chunk.z,true)', producer)
        self.assertLess(producer.index('w.setChunkForced(chunk.x,chunk.z,true)'), producer.index('backend.begin('))
        self.assertIn('for(var chunk:acquired)w.setChunkForced(chunk.x,chunk.z,false);acquired.clear()', producer)
        self.assertEqual(producer.count('finally{release.run();}'), 3)
        self.assertIn('catch(Exception|Error setupFailure)', producer)
        self.assertIn('catch(Exception|Error ex){complete[0]=true', producer)
        native = (ROOT/'java/src/main/java/com/humor4fun/livingvillages/NativeStoreCustody.java').read_text()
        self.assertIn('if (!world.isChunkLoaded(at)) throw new IOException("Custody chunk unloaded")', native)

        self.assertIn('++ticks[0]<(blocked?1100:2800)',self.sources['ClearingSupportGameTests.java'])


if __name__ == '__main__': unittest.main()

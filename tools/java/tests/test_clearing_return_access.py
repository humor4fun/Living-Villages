"""Bounded route countermodel and authored dispatch guards, not native behavior proof."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / 'java/src/main/java/com/humor4fun/livingvillages'
FIXTURE = ROOT / 'java/src/gametest/java/com/humor4fun/livingvillages/ClearingSupportGameTests.java'


def component(supports, start):
    seen = set(); queue = [start]
    while queue:
        at = queue.pop()
        if at in seen or at not in supports: continue
        seen.add(at); queue.extend([at-1, at+1])
    return seen


def ready(supports, source, stand, remaining, anchor):
    reachable = component(supports - {source}, stand)
    # 1D authored corridor abstraction: native vertical/LOS/headroom checks
    # remain separate. A barrel one block north is visible up to dx=3.
    docks = reachable & ({anchor} if anchor is not None else set(range(-3, 4)))
    if not docks: return False
    future = component(supports - {source}, next(iter(docks)))
    return all(any(0 < abs(at - target) <= 3 for at in future) for target in remaining - {source})


class ReturnAccessTests(unittest.TestCase):
    def test_disconnected_mining_range_island_is_not_a_walking_return(self):
        # Assumed model, not an exact reconstructed old engine prefix: x2 was
        # cleared, worker stands on x3, and x1 is a proposed near-side cut.
        supports = {0, 1, 3, 4}
        self.assertTrue(ready(supports, 1, 3, {1, 3, 4}, None))
        self.assertFalse(ready(supports, 1, 3, {1, 3, 4}, 0))

    def test_retained_anchor_allows_complete_corridor_in_a_safe_order(self):
        supports = set(range(-7, 11)); pending = set(range(1, 8))
        while pending:
            choices = [(cell, stand) for cell in sorted(pending)
                       for stand in sorted(component(supports, 0))
                       if 0 < abs(stand-cell) <= 3 and ready(supports, cell, stand, pending, 0)]
            self.assertTrue(choices, pending)
            cell, stand = choices[0]; supports.remove(cell); pending.remove(cell)
            self.assertIn(0, component(supports, stand))
        self.assertTrue(set(range(1, 8)).isdisjoint(supports))
        # Rejecting a far-side approach must not erase the commissioned source.
        # The same bridge is safely removable from the retained dock's component.
        supports = set(range(5)); rejected = {(2, 3)}
        self.assertFalse(ready(supports, 2, 3, {2}, 0))
        self.assertTrue(ready(supports, 2, 1, {2}, 0))
        candidates = [(2, stand) for stand in [3, 1]
                      if (2, stand) not in rejected and ready(supports, 2, stand, {2}, 0)]
        self.assertEqual(candidates, [(2, 1)])


    def test_production_binds_before_dispatch_and_checks_exact_retained_stance(self):
        orders = (JAVA/'ClearingOrders.java').read_text()
        self.assertLess(orders.index('j.bindReturnStand(uuid,'), orders.index('producer.begin(uuid,'))
        self.assertIn('Searching supported access to remaining frozen faces; keep commissioned supports intact, restore a dry approach or cancel', orders)
        access = (JAVA/'ClearingAccess.java').read_text()
        self.assertIn('if(p.equals(dock)&&actual.visible(worker,p,output))', access)
        self.assertIn('Previsit the real output store', access)
        self.assertIn('record Face(long source,long stand)', access)
        self.assertIn('d.positions.add(new Face(source.asLong(),worker.getBlockPos().asLong()))', access)
        frontier = (JAVA/'ClearingFrontier.java').read_text()
        self.assertIn('s.excluded.contains(new ClearingAccess.Face(at.asLong(),s.node.asLong()))', frontier)
        self.assertNotIn('excluded.contains(at.asLong())', frontier)
        approach = (JAVA/'ClearingApproach.java').read_text()
        continuation = approach.split('if(previous!=null&&previous.to().equals(to))',1)[1].split('var from=worker.getBlockPos()',1)[0]
        self.assertIn('worker.getMoveControl().moveTo(to.getX()+.5,to.getY(),to.getZ()+.5,.65)', continuation)
        for reset in ['MOVES.put(', 'startMovingAlong(', 'new Move(']:
            self.assertNotIn(reset, continuation)
        self.assertIn('worker.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(at))<.04', approach)
        self.assertIn('w.getTime()-move.progress()>100', approach)
        stopped = approach.split('static void stop(WorkerEntity worker)',1)[1].split('static boolean moving(',1)[0]
        self.assertIn('worker.getNavigation().stop()', stopped)
        self.assertIn('worker.getMoveControl().moveTo(worker.getX(),worker.getY(),worker.getZ(),0)', stopped)
        self.assertIn('worker.setVelocity(0,velocity.y,0)', stopped)



        journal = (JAVA/'ClearingJournal.java').read_text()
        self.assertIn('Retained store approach differs', journal)
        self.assertIn('"treeProgress","returnStands"', journal)

    def test_native_fixture_has_valid_protection_dimensions_and_owned_failure_cleanup(self):
        fixture = FIXTURE.read_text()
        self.assertIn('for(String dimension:List.of("width","height","depth"))', fixture)
        failure = fixture.split('LV_CLEARING_SUPPORT_FAILURE', 1)[1]
        for operation in ['done[0]=true;var failure=ClearingFixtureJobs.failed(w,town,ex,worker)', 'setChunkForced(cp.x,cp.z,false)', 'throw failure;']:
            self.assertIn(operation, failure)
        helper = (ROOT/'java/src/gametest/java/com/humor4fun/livingvillages/ClearingFixtureJobs.java').read_text()
        for operation in ['worker.discard()', 'if(towns.get(n)==town)towns.remove(n)', 'towns.get(n)!=foreign.get(n)', 'checkpoint(w)']:
            self.assertIn(operation, helper)
        self.assertIn('done[0]=true;ClearingFixtureJobs.cleanup(w,town,worker);',fixture)
        self.assertNotIn('towns.remove(town)',fixture)
        self.assertNotIn('towns.clear()', fixture)
        self.assertIn('Every commissioned cell has retained raw physical source proof', fixture)


if __name__ == '__main__': unittest.main()

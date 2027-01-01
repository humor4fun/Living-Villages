"""Static authored fixture geometry, NOT Minecraft walking or native custody proof."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[3]
FIXTURE = ROOT / 'java/src/gametest/java/com/humor4fun/livingvillages/ClearingSupportGameTests.java'
TEMPLATE = ROOT / 'java/src/gametest/resources/data/living_villages/gametest/structure/clearing_support.snbt'


class SupportLayoutTests(unittest.TestCase):
    def test_actual_fixture_edits_and_protected_design_fit_its_declared_structure(self):
        source = FIXTURE.read_text()
        size = tuple(map(int, re.search(r'size:\s*\[(\d+),\s*(\d+),\s*(\d+)\]', TEMPLATE.read_text()).groups()))
        markers = re.findall(r'pos:\s*\[(\d+),\s*(\d+),\s*(\d+)\],\s*state:\s*"minecraft:air"', TEMPLATE.read_text())
        self.assertTrue(markers, 'Native structure placement needs actual block entries, not an empty palette selection')
        self.assertTrue(all(all(0 <= int(at) < extent for at, extent in zip(marker, size)) for marker in markers))
        origin = tuple(map(int, re.search(r'var origin=c.getAbsolutePos\(new BlockPos\((\d+),(\d+),(\d+)\)\)', source).groups()))
        # These are the authored loop bounds and native cottage-parlor project
        # dimensions. Check the real source literals so widening edits cannot
        # silently leave the region reserved with GameTest's placement scheduler.
        self.assertIn('for(int x=-9;x<=13;x++)for(int z=-4;z<=4;z++)for(int y=-4;y<=5;y++)', source)
        low = (origin[0]-9, origin[1]-4, origin[2]-4)
        high = (max(origin[0]+13, origin[0]+14-1), origin[1]+5, max(origin[2]+4, origin[2]+21-1))
        self.assertTrue(all(0 <= a <= b < limit for a, b, limit in zip(low, high, size)), (low, high, size))
        self.assertEqual(source.count('templateName="living_villages:clearing_support"'), 4)

    def test_old_observed_thirteen_block_spacing_overlaps_but_declared_regions_do_not(self):
        # Model only: the actual failed run placed the 8-wide empty templates
        # 13 blocks apart. It is not an induced engine crash or pathfinding test.
        overlaps = lambda first, second: max(first[0], second[0]) <= min(first[1], second[1])
        self.assertTrue(overlaps((-9, 13), (13-9, 13+13)))
        width = int(re.search(r'size:\s*\[(\d+),', TEMPLATE.read_text()).group(1))
        # Reserving disjoint declared boxes alone must contain disjoint edits,
        # even before any extra inter-template padding is added by the engine.
        self.assertFalse(overlaps((12-9, 12+13), (width+12-9, width+12+13)))


if __name__ == '__main__':
    unittest.main()

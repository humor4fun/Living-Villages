package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class PumpTiersTest {
  @Test void everyNativeTickAdvancesTheSpecifiedPerItemDistanceAndReturnIsSymmetric() {
    int[] speeds={1,2,3,5,6,8,10,15};
    for(int tier=1;tier<=8;tier++) {
      int units=0;
      for(int tick=1;tick<=20;tick++) {
        units=PumpTiers.advance(units,40,tier,false);
        assertEquals(tick*speeds[tier-1],units);
      }
      assertEquals(speeds[tier-1],units/20.0,0.000001);
      for(int tick=1;tick<=20;tick++)units=PumpTiers.advance(units,40,tier,true);
      assertEquals(0,units);
      assertEquals(20,PumpTiers.advance(19,1,tier,false));
      assertEquals(0,PumpTiers.advance(0,1,tier,true));
      assertEquals((int)Math.ceil(10.0/speeds[tier-1]),PumpTiers.strokeTicks(tier));
    }
    assertThrows(IllegalStateException.class,()->PumpTiers.speed(0));
    assertThrows(IllegalStateException.class,()->PumpTiers.speed(9));
    assertThrows(IllegalStateException.class,()->PumpTiers.advance(-1,40,1,false));
  }
}

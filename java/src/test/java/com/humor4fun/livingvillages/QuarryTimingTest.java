package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class QuarryTimingTest {
  @Test void baseQuarterSecondStepsAndSafeCap() {
    assertEquals(40,MachineBlockEntity.excavationTicks(-1));
    for(int count=0;count<=64;count++)assertEquals(Math.max(10,40-5*count),MachineBlockEntity.excavationTicks(count));
    assertEquals(10,MachineBlockEntity.excavationTicks(Integer.MAX_VALUE));
  }
}

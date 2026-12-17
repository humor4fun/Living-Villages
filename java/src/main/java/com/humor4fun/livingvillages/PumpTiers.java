package com.humor4fun.livingvillages;

/** Fixed-point twentieths of a block: one increment per loaded native tick. */
final class PumpTiers {
  private static final int[] SPEEDS = {1, 2, 3, 5, 6, 8, 10, 15};
  static int speed(int tier) {
    if(tier < 1 || tier > 8) throw new IllegalStateException("Invalid pump tier; preserve native custody");
    return SPEEDS[tier-1];
  }
  static int advance(int units, int length, int tier, boolean returning) {
    if(units<0 || units>length*20) throw new IllegalStateException("Invalid packet distance");
    return Math.max(0, Math.min(length*20, units+(returning?-1:1)*speed(tier)));
  }
  static int strokeTicks(int tier) { return Math.max(1, (10+speed(tier)-1)/speed(tier)); }
  private PumpTiers() {}
}

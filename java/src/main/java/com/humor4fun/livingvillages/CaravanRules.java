package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Existing convoy contract, independent of resident professions and future service orders. */
public final class CaravanRules {
  public static final int ACTIVE = 4,
      RECORDS = 64,
      INTERVAL = 12000,
      TRADE_BUILDINGS = 4,
      CHEST_SLOTS = 27,
      MAX_CHESTS = 5,
      TAIL_DISTANCE = 26;
  public static final List<String> ROSTER =
      List.of(
          "worker",
          "worker",
          "trader",
          "trader",
          "guard",
          "guard",
          "farmer",
          "blacksmith",
          "pack",
          "pack");
  public static final List<String> APPEARANCES =
      List.of(
          "caravan_worker",
          "caravan_trader",
          "caravan_guard_crew",
          "caravan_farmer",
          "caravan_blacksmith");

  public static boolean eligible(JsonObject town) {
    return town != null
        && town.has("completed")
        && town.getAsJsonArray("completed").size() >= TRADE_BUILDINGS
        && !(town.has("defeated") && town.get("defeated").getAsBoolean());
  }

  public static boolean disband(String phase, Set<Integer> dead) {
    if (!Set.of("forming", "travelling").contains(phase)) return false;
    return phase.equals("forming") && !dead.isEmpty()
        || dead.contains(8)
        || dead.contains(9)
        || dead.contains(4) && dead.contains(5)
        || dead.stream().filter(i -> i < 8).count() >= 4;
  }

  public static String appearance(String role) {
    int index = List.of("worker", "trader", "guard", "farmer", "blacksmith").indexOf(role);
    if (index < 0) throw new IllegalArgumentException("Unknown convoy crew role");
    return APPEARANCES.get(index);
  }

  /** Only the first terminal owner may be chosen, including after arrival retries/cancellation. */
  public static String chooseOwner(String current, boolean recovery) {
    String wanted = recovery ? "recovery" : "delivery";
    if (!Set.of("", "delivery", "recovery").contains(current))
      throw new IllegalArgumentException("Unknown convoy cargo owner; preserve manifest");
    if (!current.isEmpty() && !current.equals(wanted))
      throw new IllegalArgumentException("Cargo already committed to " + current);
    return wanted;
  }

  /** Final approach uses the existing physical arrival radius, never an early route cursor. */
  static boolean arrivalZone(int cursor, int waypoints, double squaredDistance) {
    return waypoints > 0 && cursor >= Math.max(0, waypoints - 2) && cursor < waypoints
        && Double.isFinite(squaredDistance) && squaredDistance >= 0 && squaredDistance <= 16;
  }

  /** Match ordinary route checkpoints rather than imposing a tighter staging-only precision. */
  static boolean waypointReached(double squaredDistance) {
    return Double.isFinite(squaredDistance) && squaredDistance >= 0 && squaredDistance <= 2.25;
  }

  static int[] arrivalOffset(int member) {
    if (member < 0 || member >= ROSTER.size()) throw new IllegalArgumentException("Invalid convoy member");
    return new int[] {member % 5 - 2, member < 5 ? -2 : 2};
  }

  private CaravanRules() {}
}

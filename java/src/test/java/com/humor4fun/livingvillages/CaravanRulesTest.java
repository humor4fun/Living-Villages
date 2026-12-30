package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class CaravanRulesTest {
  @Test
  void companyCrewIsNotAResidentJobRoster() {
    assertEquals(10, CaravanRules.ROSTER.size());
    assertEquals(2, Collections.frequency(CaravanRules.ROSTER, "guard"));
    assertEquals(2, Collections.frequency(CaravanRules.ROSTER, "pack"));
    assertEquals(5, new HashSet<>(CaravanRules.APPEARANCES).size());
    assertEquals("caravan_guard_crew", CaravanRules.appearance("guard"));
    assertThrows(IllegalArgumentException.class, () -> CaravanRules.appearance("road_builder"));
  }

  @Test
  void casualtyThresholdsMatchExistingBedrockConvoys() {
    assertTrue(CaravanRules.disband("forming", Set.of(0)));
    assertFalse(CaravanRules.disband("travelling", Set.of(0, 4, 6)));
    assertTrue(CaravanRules.disband("travelling", Set.of(4, 5)));
    assertTrue(CaravanRules.disband("travelling", Set.of(8)));
    assertTrue(CaravanRules.disband("travelling", Set.of(0, 1, 2, 3)));
    assertFalse(CaravanRules.disband("delivering", Set.of(8)));
  }

  @Test
  void repeatedArrivalAndCancellationCannotChooseTwoOwners() {
    assertEquals("delivery", CaravanRules.chooseOwner("", false));
    assertEquals("delivery", CaravanRules.chooseOwner("delivery", false));
    assertThrows(IllegalArgumentException.class, () -> CaravanRules.chooseOwner("delivery", true));
    assertThrows(IllegalArgumentException.class, () -> CaravanRules.chooseOwner("recovery", false));
  }

  @Test
  void charterNeedsFourCompletedAdditionsAndAnActiveRecipient() {
    var town = new JsonObject();
    var done = new JsonArray();
    town.add("completed", done);
    for (int i = 0; i < 3; i++) done.add(new JsonObject());
    assertFalse(CaravanRules.eligible(town));
    done.add(new JsonObject());
    assertTrue(CaravanRules.eligible(town));
    town.addProperty("defeated", true);
    assertFalse(CaravanRules.eligible(town));
  }

  static JsonObject road(String id, String from, String to, long... points) {
    var r = new JsonObject();
    r.addProperty("id", id);
    r.addProperty("from", from);
    r.addProperty("to", to);
    r.addProperty("ready", true);
    var p = new JsonArray();
    for (long n : points) p.add(n);
    r.add("points", p);
    return r;
  }

  @Test
  void relayOrientationUsesEveryAdjacentWaypointAndRefusesBrokenLegs() {
    var a = new net.minecraft.util.math.BlockPos(0, 64, 0);
    var b = a.east();
    var c = b.east();
    var roads = new JsonArray();
    roads.add(road("ab", "a", "b", a.asLong(), b.asLong()));
    roads.add(road("cb", "c", "b", c.asLong(), b.asLong()));
    var path = CaravanItinerary.connect(roads, List.of("ab", "cb"), "a");
    assertEquals(List.of(a, b, c), path.points());
    assertEquals("c", path.target());
    assertEquals(
        List.of(c, b, a), CaravanItinerary.connect(roads, List.of("cb", "ab"), "c").points());
    roads.get(1).getAsJsonObject().addProperty("dirty", true);
    assertThrows(
        IllegalArgumentException.class,
        () -> CaravanItinerary.connect(roads, List.of("ab", "cb"), "a"));
  }

  @Test
  void endpointOnlyRoadCannotTeleportPastAnUnrecordedGap() {
    var roads = new JsonArray();
    roads.add(
        road(
            "gap",
            "a",
            "b",
            new net.minecraft.util.math.BlockPos(0, 64, 0).asLong(),
            new net.minecraft.util.math.BlockPos(20, 64, 0).asLong()));
    assertThrows(
        IllegalArgumentException.class, () -> CaravanItinerary.connect(roads, List.of("gap"), "a"));
  }
  @Test
  void arrivalAreaRequiresFinalApproachAndActualPhysicalProximity() {
    assertTrue(CaravanRules.arrivalZone(23, 25, 16));
    assertTrue(CaravanRules.arrivalZone(24, 25, 0));
    assertFalse(CaravanRules.arrivalZone(22, 25, 0), "Endpoint proximity cannot bypass earlier waypoints");
    assertFalse(CaravanRules.arrivalZone(0, 25, 0), "Fresh dispatch cannot teleport to arrival");
    assertFalse(CaravanRules.arrivalZone(23, 25, 16.01));
    assertFalse(CaravanRules.arrivalZone(24, 25, Double.NaN));
    assertFalse(CaravanRules.arrivalZone(25, 25, 0));
    assertFalse(CaravanRules.arrivalZone(0, 0, 0));
  }

  @Test void allTenArrivalBerthsAreDistinctInsideTheExistingPhysicalArrivalRadius() {
    var occupied = new HashSet<String>();
    for (int i = 0; i < 10; i++) {
      var at = CaravanRules.arrivalOffset(i);
      assertTrue(occupied.add(Arrays.toString(at)));
      assertTrue(at[0] * at[0] + at[1] * at[1] <= 16);
    }
    assertThrows(IllegalArgumentException.class, () -> CaravanRules.arrivalOffset(10));
  }

  @Test void nativeTerminalPoseUsesOrdinaryWaypointToleranceAndNeverSkipsRouteProgress() {
    assertTrue(CaravanRules.waypointReached(.85 * .85));
    assertTrue(CaravanRules.waypointReached(.93 * .93));
    assertTrue(CaravanRules.waypointReached(2.25));
    assertFalse(CaravanRules.waypointReached(2.2501));
    assertFalse(CaravanRules.waypointReached(Double.NaN));
    assertFalse(CaravanRules.waypointReached(-1));
    assertFalse(CaravanRules.arrivalZone(0, 25, 0), "A nearby berth cannot replace walking the route");
    assertFalse(CaravanRules.arrivalZone(23, 25, 16.001), "Arrival area remains four blocks");
  }

  @Test void savedItineraryLookupAndMissingLegRefusalNeedNoWorldInitialization() {
    var roads = new JsonArray();
    var road = road("ab", "a", "b", 0L);
    roads.add(road);
    var before = roads.deepCopy();
    assertSame(road, CaravanItinerary.find(roads, "ab"));
    assertNull(CaravanItinerary.find(roads, "absent"));
    var rejected = assertThrows(IllegalArgumentException.class,
        () -> CaravanItinerary.connect(roads, List.of("absent"), "a"));
    assertTrue(rejected.getMessage().contains("Finish/repair road absent"));
    assertEquals(before, roads, "Pure path inspection never changes the saved route records");
  }

}

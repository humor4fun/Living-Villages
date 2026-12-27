package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.util.Set;
import java.util.concurrent.atomic.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.text.Text;
import org.junit.jupiter.api.*;

class ServiceOrdersTest {
  @BeforeAll
  static void bootstrap() {
    SharedConstants.createGameVersion();
    Bootstrap.initialize();
  }

  static JsonObject order() {
    return JsonParser.parseString(
            """
            {"version":1,"id":"order:1","village":"town","staff":"staff","role":"storekeeper",
             "service":"native_delivery","definition":1,"source":0,"destination":1,"slot":0,
             "progress":0,"state":"queued","reason":"Waiting"}
            """)
        .getAsJsonObject();
  }

  static ItemStack personal() {
    var s = new ItemStack(Items.DIAMOND_PICKAXE);
    s.setDamage(37);
    s.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Heirloom"));
    var data = new NbtCompound();
    data.putString("unknown-addon", "preserved");
    s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(data));
    return s;
  }

  @Test
  void configuredFarmerKeepsDutyFenceThroughPausedDeliveryUntilResolved() {
    var o = order();o.addProperty("role", "farmer");
    for (String state : new String[]{"queued", "waiting", "working", "prepared", "paused", "completed", "cancelled"}) {
      o.addProperty("state", state);var frozen = o.deepCopy();
      assertEquals(!Set.of("completed", "cancelled").contains(state), ServiceOrders.blocksDuty(o, true), state);
      assertEquals(!ServiceOrders.TERMINAL.contains(state), ServiceOrders.blocksDuty(o, false), "Unconfigured/other role: " + state);
      assertEquals(frozen, o, "Duty observation never rewrites saved service state");
    }
  }

  private static void assertMalformedPreserved(JsonObject malformed) {
    var before = malformed.deepCopy();
    var from = new SimpleInventory(1);
    var to = new SimpleInventory(1);
    var original = personal();
    from.setStack(0, original);
    var calls = new AtomicInteger();
    assertFalse(ServiceEngine.supported(malformed));
    assertThrows(
        IllegalArgumentException.class,
        () -> ServiceOrders.cancel(malformed, next -> calls.incrementAndGet()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            ServiceOrders.step(
                malformed,
                calls::incrementAndGet,
                o -> {
                  calls.incrementAndGet();
                  return new ServiceOrders.Plan(0, () -> ServiceEngine.handoff(from, to, 0, 0));
                },
                next -> calls.incrementAndGet()));
    assertEquals(
        0, calls.get(), "Malformed records cannot reach staff, custody or persistence adapters");
    assertEquals(before, malformed, "Unsupported JSON must remain unchanged");
    assertSame(original, from.getStack(0));
    assertTrue(to.isEmpty());
  }

  @Test
  void malformedJournalNumbersAndTypesCannotSelectAnotherSlotOrAddress() {
    for (String field :
        new String[] {
          "version", "slot", "progress", "definition", "source", "destination", "outputSlot"
        }) {
      for (String fixture :
          new String[] {
            "0.5",
            "1.5",
            "\"1\"",
            "true",
            "null",
            "[]",
            "{}",
            "9223372036854775808",
            "-9223372036854775809",
            "1e10000"
          }) {
        var malformed = order();
        malformed.add(field, JsonParser.parseString(fixture));
        assertMalformedPreserved(malformed);
      }
      for (double fixture :
          new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
        var malformed = order();
        malformed.addProperty(field, fixture);
        assertMalformedPreserved(malformed);
      }
    }
    for (String[] fixture :
        new String[][] {
          {"version", "0"},
          {"version", "3"},
          {"version", "4294967297"},
          {"slot", "-1"},
          {"slot", "54"},
          {"slot", "4294967296"},
          {"progress", "-1"},
          {"progress", "3"},
          {"definition", "0"},
          {"definition", "9007199254740992"},
          {"outputSlot", "-1"},
          {"outputSlot", "54"},
          {"source", "9223372036854775807.5"},
          {"destination", "-9223372036854775808.5"}
        }) {
      var malformed = order();
      malformed.add(fixture[0], JsonParser.parseString(fixture[1]));
      assertMalformedPreserved(malformed);
    }
    for (String field :
        new String[] {
          "version",
          "id",
          "village",
          "staff",
          "role",
          "service",
          "reason",
          "state",
          "slot",
          "progress",
          "definition",
          "source",
          "destination"
        }) {
      var missing = order();
      missing.remove(field);
      assertMalformedPreserved(missing);
    }
    for (String field :
        new String[] {"id", "village", "staff", "role", "service", "reason", "state"}) {
      var malformed = order();
      malformed.addProperty(field, 1);
      assertMalformedPreserved(malformed);
    }
  }

  @Test
  void validVersionTwoJsonRequiresLiveCheckedIssuanceAuthority(
      @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
    var journal = new CustodyJournal(directory.resolve("issuance.nbt"));
    var issued = order();
    issued.addProperty("version", 2);
    issued.addProperty("id", journal.issue());
    var original = issued.deepCopy();
    assertSame(issued, ServiceOrders.validate(issued));
    assertTrue(ServiceEngine.supported(issued));
    assertTrue(ServiceCustody.issued(journal, issued));

    var legacy = issued.deepCopy();
    legacy.addProperty("version", 1);
    assertSame(legacy, ServiceOrders.validate(legacy));
    assertFalse(ServiceCustody.issued(journal, legacy), "Legacy JSON cannot consume new issuance");
    var unissued = issued.deepCopy();
    unissued.addProperty("id", "never-issued-v2");
    assertSame(unissued, ServiceOrders.validate(unissued));
    assertFalse(ServiceCustody.issued(journal, unissued), "Valid JSON alone grants no debit authority");

    journal.retire(issued.get("id").getAsString());
    var restarted = new CustodyJournal(journal.path());
    assertFalse(ServiceCustody.issued(restarted, issued), "Restored retired JSON cannot regain authority");
    assertNotEquals(issued.get("id").getAsString(), restarted.issue());
    assertEquals(original, issued, "Authority checks preserve the original JSON");
  }

  @Test
  void exactIntegralRepresentationsAndPackedLongExtremesRetainTheirOriginalJson() {
    var exact = order();
    exact.add("version", JsonParser.parseString("1.0"));
    exact.add("slot", JsonParser.parseString("0e0"));
    exact.add("progress", JsonParser.parseString("0.000"));
    exact.add("definition", JsonParser.parseString("1e0"));
    exact.addProperty("source", Long.MIN_VALUE);
    exact.addProperty("destination", Long.MAX_VALUE);
    exact.addProperty("outputSlot", 53);
    var before = exact.deepCopy();
    String originalJson = exact.toString();
    assertSame(exact, ServiceOrders.validate(exact));
    assertEquals(before, exact);
    assertEquals(originalJson, exact.toString());
    assertEquals(Long.MIN_VALUE, exact.get("source").getAsLong());
    assertEquals(Long.MAX_VALUE, exact.get("destination").getAsLong());
  }

  @Test
  void futureDefinitionCannotWrapIntoImplementedVersionOrReachCustody() {
    for (long version : new long[] {4294967297L, 9_007_199_254_740_991L}) {
      var future = order();
      future.addProperty("definition", version);
      var before = future.deepCopy();
      var saved = new AtomicReference<JsonObject>();
      ServiceOrders.step(
          future,
          () -> fail("Future definition must not reach staff"),
          o -> {
            throw new AssertionError("Future definition must not reach custody");
          },
          saved::set);
      assertEquals("paused", saved.get().get("state").getAsString());
      assertEquals(before, future);
    }
  }

  @Test
  void everyJournalBoundaryPreservesOneNativeOwnerAndNeverReplays() {
    for (String stop : new String[] {"working:1", "working:2", "prepared", "completed"})
      for (boolean after : new boolean[] {false, true}) {
        var from = new SimpleInventory(1);
        var to = new SimpleInventory(1);
        var item = personal();
        from.setStack(0, item);
        var durable = new AtomicReference<>(order());
        var fired = new AtomicBoolean();
        java.util.function.Consumer<JsonObject> writer =
            next -> {
              String stage = next.get("state").getAsString();
              if (stage.equals("working")) stage += ":" + next.get("progress").getAsInt();
              boolean fail = stage.equals(stop) && fired.compareAndSet(false, true);
              if (fail && !after) throw new IllegalStateException("power loss");
              durable.set(next.deepCopy());
              if (fail) throw new IllegalStateException("power loss");
            };
        var moves = new AtomicInteger();
        ServiceOrders.Adapter adapter =
            o ->
                new ServiceOrders.Plan(
                    0,
                    () -> {
                      ServiceEngine.handoff(from, to, 0, 0);
                      moves.incrementAndGet();
                    });
        try {
          for (int n = 0; n < 4; n++) ServiceOrders.step(durable.get(), () -> {}, adapter, writer);
        } catch (IllegalStateException expected) {
          assertEquals("power loss", expected.getMessage());
        }
        assertTrue(fired.get());
        for (int n = 0; n < 10; n++)
          ServiceOrders.step(
              durable.get(), () -> {}, adapter, next -> durable.set(next.deepCopy()));
        assertTrue(moves.get() <= 1);
        assertEquals(1, (from.getStack(0).isEmpty() ? 0 : 1) + (to.getStack(0).isEmpty() ? 0 : 1));
        assertSame(item, from.getStack(0).isEmpty() ? to.getStack(0) : from.getStack(0));
      }
  }

  @Test
  void cancellationAndAbsentStaffKeepOriginalNativeStack() {
    var o = new AtomicReference<>(order());
    var from = new SimpleInventory(1);
    var to = new SimpleInventory(1);
    from.setStack(0, personal());
    ServiceOrders.Adapter adapter =
        ignored -> new ServiceOrders.Plan(0, () -> ServiceEngine.handoff(from, to, 0, 0));
    for (int n = 0; n < 4; n++)
      ServiceOrders.step(
          o.get(),
          () -> {
            throw new IllegalArgumentException("Staff dead or unloaded");
          },
          adapter,
          o::set);
    assertEquals("waiting", o.get().get("state").getAsString());
    assertFalse(from.getStack(0).isEmpty());
    assertTrue(to.isEmpty());
    ServiceOrders.cancel(o.get(), o::set);
    ServiceOrders.step(o.get(), () -> {}, adapter, o::set);
    assertFalse(from.getStack(0).isEmpty());
    assertTrue(to.isEmpty());
    var prepared = order();
    prepared.addProperty("state", "prepared");
    ServiceOrders.cancel(prepared, o::set);
    assertEquals("paused", o.get().get("state").getAsString());
  }

  @Test
  void fullOutputAndInterferenceCannotOverwritePlayerItems() {
    var from = new SimpleInventory(1);
    var to = new SimpleInventory(1);
    var item = personal();
    from.setStack(0, item);
    to.setStack(0, new ItemStack(Items.DIAMOND, 64));
    assertThrows(IllegalArgumentException.class, () -> ServiceEngine.handoff(from, to, 0, 0));
    assertSame(item, from.getStack(0));
    assertEquals(64, to.getStack(0).getCount());
    assertThrows(IllegalArgumentException.class, () -> ServiceEngine.handoff(from, from, 0, 0));
  }

  @Test
  void nativeSetFailurePreservesOriginalCustodyBeforeOrAfterDestinationWrite() {
    for (boolean after : new boolean[] {false, true}) {
      var from = new SimpleInventory(1);
      var to =
          new SimpleInventory(1) {
            @Override
            public void setStack(int slot, ItemStack stack) {
              if (after) super.setStack(slot, stack);
              throw new IllegalStateException("native failure");
            }
          };
      var original = personal();
      from.setStack(0, original);
      assertThrows(IllegalStateException.class, () -> ServiceEngine.handoff(from, to, 0, 0));
      assertSame(original, after ? to.getStack(0) : from.getStack(0));
      assertEquals(1, (from.isEmpty() ? 0 : 1) + (to.isEmpty() ? 0 : 1));
    }
  }

  @Test
  void nativeNbtKeepsServiceHistoryAlongsideOldConstructionCreditsAndJournals() {
    var state = new SettlementState();
    var town = new JsonObject();
    town.addProperty("journal", "pending-construction");
    town.add("residents", new JsonArray());
    var credit = new JsonObject();
    credit.addProperty("minecraft:oak_log", 12);
    town.add("credit", credit);
    state.towns.add(town);
    state.serviceOrders.add(order());
    var encoded = state.writeNbt(new NbtCompound(), null);
    var restored = SettlementState.read(encoded, null);
    assertEquals(state.towns, restored.towns);
    assertEquals(state.serviceOrders, restored.serviceOrders);
    var root =
        JsonParser.parseString(
                new String(
                    encoded.getByteArray("townsData"), java.nio.charset.StandardCharsets.UTF_8))
            .getAsJsonObject();
    root.remove("serviceOrders");
    encoded.putByteArray(
        "townsData", root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    assertTrue(SettlementState.read(encoded, null).serviceOrders.isEmpty());
    var unknown = order();
    unknown.addProperty("version", 3);
    assertFalse(ServiceEngine.supported(unknown));
  }
}

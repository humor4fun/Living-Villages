package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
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
    unknown.addProperty("version", 2);
    assertFalse(ServiceEngine.supported(unknown));
  }
}

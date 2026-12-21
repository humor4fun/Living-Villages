package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

/** Test-only observations. All progress still goes through the world-wide production scheduler. */
final class NativeFixtureSupport {
  // Three ordinary custody phases, reservation retirement and terminal maintenance compete
  // for the same global budget. Bound work by the WAL capacity, not a guessed target call count.
  // This is synchronous: no new producer/tick is introduced and no GameTest timeout is extended.
  static final int MAX_RECONCILES = 8 * (CustodyJournal.LIMIT + 1);

  static JsonObject order(ServerWorld w, String id) {
    return SettlementState.get(w).serviceOrders.asList().stream()
        .filter(ServiceEngine::supported).map(e -> e.getAsJsonObject())
        .filter(o -> o.get("id").getAsString().equals(id)).findFirst().orElseThrow();
  }

  static void until(ServerWorld w, String id, String observation, BooleanSupplier reached) {
    for (int calls = 0; calls <= MAX_RECONCILES; calls++) {
      if (reached.getAsBoolean()) return;
      if (calls == MAX_RECONCILES) break;
      ServiceCustody.reconcile(w);
    }
    throw new AssertionError("Target " + id + " did not reach " + observation
        + " within " + MAX_RECONCILES + " production reconciliations; " + custody(w, id));
  }

  static void state(ServerWorld w, String id, String expected) {
    until(w, id, expected, () -> order(w, id).get("state").getAsString().equals(expected));
  }

  private static String bounded(Object value) {
    String text = String.valueOf(value);
    return text.length() <= 512 ? text : text.substring(0, 512) + "…";
  }

  private static String custody(ServerWorld w, String id) {
    var journal = ServiceCustody.journal(w);
    var record = journal.get(id);
    var out = new StringBuilder("ids=").append(journal.ids().size())
        .append(" sample=").append(journal.ids().stream().sorted().limit(12).toList())
        .append(" reservations=").append(journal.reservations().size())
        .append(" sample=").append(journal.reservations().stream().sorted().limit(12).toList());
    if (record == null) return out.append(" targetRecord=absent").toString();
    for (String key : new String[] {"phase", "returning", "source", "destination", "sortBase", "admission"})
      out.append(' ').append(key).append('=').append(bounded(record.get(key)));
    return out.toString();
  }

  /** Read only loaded participants; do not load chunks, create identities or touch receipts. */
  static String participant(ServerWorld w, BlockPos at) {
    var chunk = new ChunkPos(at);
    var out = new StringBuilder("pos=").append(at).append(" chunk=").append(chunk)
        .append(" forced=").append(w.getForcedChunks().contains(chunk.toLong()))
        .append(" loaded=").append(w.isChunkLoaded(at));
    if (!w.isChunkLoaded(at)) return out.toString();
    out.append(" block=").append(w.getBlockState(at));
    var entity = w.getBlockEntity(at);
    if (entity instanceof AttachmentTarget target)
      out.append(" identity=").append(bounded(target.getAttached(NativeStoreCustody.IDENTITY)));
    var inventory = NativeInventories.at(w, at);
    if (inventory != null)
      for (int n = 0; n < Math.min(27, inventory.size()); n++) {
        var stack = inventory.getStack(n);
        if (!stack.isEmpty()) out.append(" slot").append(n).append('=').append(stack.getCount())
            .append('x').append(bounded(stack)).append(" components=").append(bounded(stack.getComponents()));
      }
    return out.toString();
  }

  static void failure(Throwable failure, ServerWorld w, String id, WorkerEntity staff, BlockPos... stores) {
    failure(failure, w, id, staff, 12000, stores);
  }

  private static void failure(Throwable failure, ServerWorld w, String id, WorkerEntity staff,
      int characters, BlockPos... stores) {
    try {
      var out = new StringBuilder("Native fixture failure BEFORE cleanup: target=").append(id);
      if (id != null) {
        var order = order(w, id);
        out.append(" state=").append(order.get("state"))
            .append(" reason=").append(bounded(order.get("reason"))).append(' ').append(custody(w, id));
      }
      if (staff != null) out.append(" staff=").append(staff.getUuidAsString())
          .append(" resolved=").append(w.getEntity(staff.getUuid()) == staff)
          .append(" alive=").append(staff.isAlive()).append(" pos=").append(staff.getPos());
      for (var at : stores) out.append('\n').append(participant(w, at));
      // Bound each failure to <64KiB even with maximum UTF-8 expansion.
      String text = out.substring(0, Math.min(out.length(), characters));
      System.err.println(text);
      failure.addSuppressed(new AssertionError(text));
    } catch (RuntimeException | Error diagnosticFailure) {
      failure.addSuppressed(diagnosticFailure); // Never replace the original physical failure.
    }
  }

  static void graveFailure(Throwable failure, ServerWorld w, String token, BlockPos first, BlockPos second) {
    try {
      var record = GraveService.record(w, token);
      String text = "Grave fixture failure BEFORE cleanup: token=" + token
          + " phase=" + (record == null ? "absent/retired" : record.getString("phase"))
          + " marker=" + w.getBlockEntity(first)
          + " drops=" + w.getEntitiesByClass(net.minecraft.entity.ItemEntity.class,
              new net.minecraft.util.math.Box(first).expand(3), e -> true).stream()
              .limit(8).map(e -> e.getUuidAsString() + ":" + bounded(e.getStack())).toList()
          + " first=" + participant(w, first) + " second=" + participant(w, second);
      text = text.substring(0, Math.min(text.length(), 12000));
      System.err.println(text);
      failure.addSuppressed(new AssertionError(text));
    } catch (java.io.IOException | RuntimeException | Error diagnosticFailure) {
      failure.addSuppressed(diagnosticFailure);
    }
  }

  /** Real native delivery participants for the retained-history regression, never fake WAL rows. */
  static final class Delivery {
    final ServerWorld world;
    final BlockPos source, destination;
    final WorkerEntity staff;
    final JsonObject town = new JsonObject();
    final ItemStack expected;
    String id;

    Delivery(ServerWorld w, BlockPos at, int count) {
      world = w;
      source = at;
      destination = at.east(4);
      for (int x = -1; x <= 5; x++)
        for (int z = -1; z <= 1; z++) {
          w.setBlockState(at.add(x, -1, z), Blocks.STONE.getDefaultState());
          w.setBlockState(at.add(x, 0, z), Blocks.AIR.getDefaultState());
          w.setBlockState(at.add(x, 1, z), Blocks.AIR.getDefaultState());
        }
      w.setBlockState(source, Blocks.BARREL.getDefaultState());
      w.setBlockState(destination, Blocks.BARREL.getDefaultState());
      expected = new ItemStack(Items.WHEAT, count);
      expected.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
          net.minecraft.text.Text.literal("Retained fixture " + java.util.UUID.randomUUID()));
      NativeInventories.at(w, source).setStack(0, expected.copy());
      staff = VillageEntities.WORKER.create(w);
      staff.role("storekeeper");
      staff.work.putLong("store", source.asLong());
      staff.refreshPositionAndAngles(at.getX() + 2.5, at.getY(), at.getZ() + .5, 0, 0);
      if (!w.spawnEntity(staff)) throw new AssertionError("History fixture staff spawn rejected");
      town.addProperty("id", java.util.UUID.randomUUID().toString());
      var residents = new com.google.gson.JsonArray();
      var resident = new JsonObject();
      resident.addProperty("uuid", staff.getUuidAsString());
      residents.add(resident);
      town.add("residents", residents);
      var stores = new com.google.gson.JsonArray();
      stores.add(destination.asLong());
      town.add("stores", stores);
      SettlementState.get(w).towns.add(town);
    }

    void start() {
      var current = ServiceEngine.enqueue(world, town, staff, 0);
      id = current.get("id").getAsString();
      for (int step = 0; step < 3; step++) {
        var observed = current;
        current = ServiceOrders.step(observed, () -> ServiceEngine.ready(world, observed),
            o -> ServiceEngine.prepare(world, o), o -> ServiceEngine.save(world, o));
      }
      if (ServiceCustody.journal(world).get(id) == null
          || !NativeInventories.at(world, source).isEmpty())
        throw new AssertionError("History fixture must start with real checked native extraction");
    }

    void diagnose(Throwable failure) {
      // At most ten participants per case: aggregate text stays below 64KiB.
      NativeFixtureSupport.failure(failure, world, id, staff, 1200, source, destination);
    }

    void cleanupTerminal() {
      // Only successful fixture-owned terminal JSON projections; never clear WAL/receipts.
      if (id == null || !ServiceOrders.TERMINAL.contains(order(world, id).get("state").getAsString()))
        throw new AssertionError("Do not discard recoverable fixture history");
      SettlementState.get(world).serviceOrders.asList().removeIf(e ->
          ServiceEngine.supported(e) && e.getAsJsonObject().get("id").getAsString().equals(id));
      SettlementState.get(world).towns.remove(town);
      staff.discard();
    }
  }

  private NativeFixtureSupport() {}
}

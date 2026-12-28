package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.io.IOException;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** Voluntary, player-present source return. No persistent liveness exemption or replacement item. */
final class TailorReturn {
  static void reclaim(ServerPlayerEntity player, String id) {
    try {
      reclaim(player, id, ServiceCustody.journal(player.getServerWorld()), (name, after) -> {});
    } catch (IOException ex) {
      throw ServiceCustody.fail(player.getServerWorld(), ex);
    }
  }

  // The same entry/adapter is used by native fault-injection tests with a checked reread WAL.
  static void reclaim(ServerPlayerEntity player, String id, CustodyJournal journal,
      CustodyJournal.IOHook hook) throws IOException {
    var record = journal.get(id);
    if (record == null) throw new IllegalArgumentException("No checked Tailor custody for this order; no goods issued");
    var authority = new Authority(player, id, journal, record);
    authority.location(record);
    var adapter = new NativeStoreCustody(player.getServerWorld(), id, journal, hook, authority);
    // Bounded synchronous phases, rereading the checked WAL each time. In particular an existing
    // admission receipt wins BEFORE cancellation can select source capacity or publish a refund.
    for (int turn = 0; turn < 4; turn++) {
      record = journal.get(id);
      if (NativeCustody.terminal(record)) break;
      authority.location(record);
      NativeStoreCustody.payload(player.getServerWorld(), record);
      NativeCustody.recover(id, record, true, journal::put, adapter);
    }
    record = journal.get(id);
    var next = authority.order().deepCopy();
    next.addProperty("cancelRequested", true);
    if (NativeCustody.terminal(record)) {
      boolean returned = record.getString("phase").equals("aborted") || record.getBoolean("returning");
      next.addProperty("state", returned ? "cancelled" : "completed");
      next.addProperty("reason", record.getString("phase").equals("aborted")
          ? "Source debit did not persist; inspect original input. No goods reissued."
          : returned
          ? "Checked original-source return settled; collect original carrier from input. No second refund."
          : "Existing native delivery receipt settled; no source refund or replay.");
    } else {
      next.addProperty("state", "prepared");
      next.addProperty("reason", "Checked return pending; remain at original input and request reclaim again");
    }
    ServiceEngine.save(player.getServerWorld(), next);
  }

  /** Only this entry can construct one. Revalidated at BOTH checked admission boundaries. */
  static final class Authority {
    private final ServerPlayerEntity player;
    private final net.minecraft.server.world.ServerWorld world;
    private final String id;
    private final CustodyJournal journal;
    private final NbtCompound original;

    private Authority(ServerPlayerEntity player, String id, CustodyJournal journal, NbtCompound record) {
      this.player = player; this.world = player.getServerWorld();
      this.id = id; this.journal = journal; this.original = record.copy();
    }

    private JsonObject order() {
      var world = player.getServerWorld();
      var town = SettlementRuntime.nearest(world, player.getBlockPos(), 128);
      if (town == null) throw new IllegalArgumentException("Stand in the original friendly settlement");
      NativeFactions.requireFriendly(town);
      var delivery = original.getCompound("tailorDelivery");
      if (!town.get("id").getAsString().equals(delivery.getString("village")))
        throw new IllegalArgumentException("This is not the original Tailor settlement");
      var matches = ServiceEngine.orders(world, town).stream()
          .filter(o -> o.get("id").getAsString().equals(id)).toList();
      if (matches.size() != 1)
        throw new IllegalArgumentException("Original Tailor order missing or ambiguous; preserve custody");
      var order = matches.get(0);
      if (order.get("version").getAsInt() != 2 || !order.get("role").getAsString().equals("tailor")
          || !order.get("service").getAsString().equals(TailorRecipe.ID)
          || !order.get("staff").getAsString().equals(delivery.getUuid("staff").toString())
          || order.get("destination").getAsLong() != delivery.getLong("at")
          || !TailorRecipe.design(order).equals(TailorRecipe.design(original)))
        throw new IllegalArgumentException("Original Tailor order authority changed; preserve custody");
      var expected = order.getAsJsonObject("delivery");
      TailorDelivery.require(expected);
      if (!expected.get("kind").getAsString().equals(delivery.getString("kind"))
          || !expected.get("building").getAsString().equals(delivery.getString("building"))
          || expected.get("origin").getAsLong() != delivery.getLong("origin")
          || expected.get("index").getAsInt() != delivery.getInt("index")
          || expected.get("at").getAsLong() != delivery.getLong("at"))
        throw new IllegalArgumentException("Immutable Tailor destination changed; preserve custody");
      return order;
    }

    private void location(NbtCompound record) {
      var world = player.getServerWorld();
      if (world != this.world || !world.getServer().isOnThread() || !player.isAlive() || player.isRemoved()
          || !TailorCustodyProtocol.present(record) || !record.contains("tailorDelivery"))
        throw new IllegalArgumentException("A real nearby player and checked routed Tailor order are required");
      NativeCustody.require(record);
      if (!record.equals(journal.get(id))) throw new IllegalArgumentException("Checked custody changed; request again");
      var source = BlockPos.fromLong(original.getCompound("source").getLong("pos"));
      if (!source.isWithinDistance(player.getPos(), 4))
        throw new IllegalArgumentException("Stand within four blocks of the original input container");
      var order = order();
      var adapter = new NativeStoreCustody(world, id, journal);
      var pinned = adapter.slot(original.getCompound("source"));
      var parts = NativeStoreCustody.slots(world, BlockPos.fromLong(order.get("source").getAsLong()));
      int input = order.get("slot").getAsInt();
      if (input >= parts.size() || parts.get(input).entity() != pinned.entity()
          || parts.get(input).index() != original.getCompound("source").getInt("slot"))
        throw new IllegalArgumentException("Original input participant changed; preserve custody");
      if (!pinned.inventory().canPlayerUse(player))
        throw new IllegalArgumentException("Original input is not accessible to this player");
      for (var part : parts.stream().map(NativeStoreCustody.Slot::entity).distinct().toList()) {
        if (!(part instanceof net.minecraft.block.entity.LockableContainerBlockEntity container)
            || !container.checkUnlocked(player))
          throw new IllegalArgumentException("Unlock the original native input container");
        var state = world.getBlockState(part.getPos());
        if (state.getBlock() instanceof net.minecraft.block.ChestBlock chest
            && net.minecraft.block.ChestBlock.getInventory(chest, state, world, part.getPos(), false) == null)
          throw new IllegalArgumentException("Original chest is blocked; clear native access");
      }
      boolean access = false;
      for (var side : Direction.Type.HORIZONTAL) {
        var stand = source.offset(side);
        if (world.isChunkLoaded(stand) && world.getBlockState(stand).isAir()
            && world.getBlockState(stand.up()).isAir()
            && world.getBlockState(stand.down()).isSolidBlock(world, stand.down())) access = true;
      }
      if (!access) throw new IllegalArgumentException("Original input needs a loaded clear standing space");
    }

    void require(String operation, NbtCompound record, boolean returning) {
      if (!id.equals(operation) || !returning
          || !java.util.Set.of("owned", "admit").contains(record.getString("phase")))
        throw new IllegalArgumentException("Player authority permits only this original-source return");
      var before = original.copy(); var after = record.copy();
      for (String key : new String[] {"phase", "returning", "admission"}) {
        before.remove(key); after.remove(key);
      }
      if (!before.equals(after)) throw new IllegalArgumentException("Immutable Tailor custody changed");
      location(record);
      // NativeCustody has already verified the source debit receipt. admission()/admitStack()
      // independently enforce original attachment identity, real capacity and faction reservations.
    }
  }

  private TailorReturn() {}
}

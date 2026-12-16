package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.*;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;
import net.minecraft.world.GameRules;

/** A durable outbox owns copied native stacks until the grave chunk is flushed. */
public final class GraveService {
  public static void initialize() {
    net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register(
        (oldPlayer, newPlayer, alive) -> {
          ((GraveOwner) newPlayer)
              .livingVillages$deathToken(((GraveOwner) oldPlayer).livingVillages$deathToken());
          if (!alive) ((GraveOwner) oldPlayer).livingVillages$restoreExperience(newPlayer);
        });
    PlayerBlockBreakEvents.BEFORE.register(
        (w, p, at, s, be) -> {
          if (!(be instanceof GraveBlockEntity g)) return true;
          if (w instanceof ServerWorld sw && g.ready && !release(sw, g))
            p.sendMessage(
                Text.literal("Build a dry platform beside this grave before releasing its items."),
                false);
          return false;
        });
    ServerTickEvents.END_WORLD_TICK.register(
        w -> {
          if (w.getTime() % 20 == 0) recover(w);
        });
  }

  public static boolean capture(ServerPlayerEntity player) {
    ServerWorld w = player.getServerWorld();
    if (w.getGameRules().getBoolean(GameRules.KEEP_INVENTORY) || player.getInventory().isEmpty())
      return false;
    if (player.getInventory().size() > 54) return false;
    var items = DefaultedList.ofSize(54, ItemStack.EMPTY);
    for (int i = 0; i < player.getInventory().size(); i++)
      items.set(i, player.getInventory().getStack(i).copy());
    NbtCompound record = new NbtCompound();
    record.putUuid("owner", player.getUuid());
    record.putString("name", player.getName().getString());
    record.putString("token", UUID.randomUUID().toString());
    record.putLong("death", player.getBlockPos().asLong());
    record.putString("phase", "reserved");
    NbtCompound payload = new NbtCompound();
    Inventories.writeNbt(payload, items, w.getRegistryManager());
    record.put("payload", payload);
    SettlementState state = SettlementState.get(w);
    state.pendingGraves.add(record);
    state.checkpoint(w);
    finishCapture(w, player, record);
    materialize(w, record, player);
    return true;
  }

  private static void finishCapture(ServerWorld w, ServerPlayerEntity player, NbtCompound record) {
    player.getInventory().clear();
    ((GraveOwner) player).livingVillages$deathToken(record.getString("token"));
    player.getInventory().markDirty();
    w.getServer().getPlayerManager().saveAllPlayerData();
    record.putString("phase", "captured");
    SettlementState.get(w).checkpoint(w);
  }

  static void recover(ServerWorld w) {
    SettlementState state = SettlementState.get(w);
    for (int i = state.pendingGraves.size() - 1; i >= 0; i--) {
      NbtCompound record = state.pendingGraves.getCompound(i);
      if (record.getString("phase").equals("releasing")) {
        BlockPos target = BlockPos.fromLong(record.getLong("target"));
        if (w.isChunkLoaded(target)
            && w.getBlockEntity(target) instanceof GraveBlockEntity g
            && g.token.equals(record.getString("token"))) release(w, g);
        continue;
      }
      ServerPlayerEntity player =
          record.containsUuid("owner")
              ? w.getServer().getPlayerManager().getPlayer(record.getUuid("owner"))
              : null;
      if (record.getString("phase").equals("reserved")) {
        if (player == null) continue;
        if (((GraveOwner) player).livingVillages$deathToken().equals(record.getString("token"))) {
          record.putString("phase", "captured");
          state.checkpoint(w);
        } else {
          var before = payload(w, record);
          boolean exact = true;
          for (int slot = 0; slot < player.getInventory().size(); slot++)
            if (!ItemStack.areEqual(player.getInventory().getStack(slot), before.get(slot))) {
              exact = false;
              break;
            }
          if (!exact) continue;
          finishCapture(w, player, record);
        }
      }
      materialize(w, record, player);
    }
  }

  private static DefaultedList<ItemStack> payload(ServerWorld w, NbtCompound record) {
    var items = DefaultedList.ofSize(54, ItemStack.EMPTY);
    Inventories.readNbt(record.getCompound("payload"), items, w.getRegistryManager());
    return items;
  }

  private static BlockPos safe(ServerWorld w, BlockPos center) {
    if (!w.isInBuildLimit(center)) return null;
    for (int radius = 0; radius <= 4; radius++)
      for (int dy = 0; dy <= 3; dy++)
        for (int x = -radius; x <= radius; x++)
          for (int z = -radius; z <= radius; z++) {
            if (radius > 0 && Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
            BlockPos p = center.add(x, dy, z);
            if (!w.isChunkLoaded(p) || !w.isInBuildLimit(p)) continue;
            BlockState b = w.getBlockState(p);
            if (b.isAir() && b.getFluidState().isEmpty() && w.getBlockEntity(p) == null) return p;
          }
    return null;
  }

  private static boolean materialize(ServerWorld source, NbtCompound r, ServerPlayerEntity player) {
    if (!r.getString("phase").equals("captured")) return false;
    ServerWorld w = source;
    BlockPos at = null;
    if (r.contains("target")) {
      at = BlockPos.fromLong(r.getLong("target"));
      String dimension = r.getString("dimension");
      boolean found = false;
      for (ServerWorld candidate : source.getServer().getWorlds())
        if (candidate.getRegistryKey().getValue().toString().equals(dimension)) {
          w = candidate;
          found = true;
        }
      if (!found || !w.isChunkLoaded(at)) return false;
    } else {
      BlockPos death = BlockPos.fromLong(r.getLong("death"));
      at =
          w.isChunkLoaded(death)
                  && w.getBlockEntity(death) instanceof GraveBlockEntity old
                  && old.token.equals(r.getString("token"))
              ? death
              : safe(w, death);
      if (at == null && player != null && player.isAlive()) {
        w = player.getServerWorld();
        at = safe(w, player.getBlockPos());
      }
      if (at == null) return false;
      r.putLong("target", at.asLong());
      r.putString("dimension", w.getRegistryKey().getValue().toString());
      SettlementState.get(source).checkpoint(source);
    }
    if (!w.getBlockState(at).isAir() && !(w.getBlockEntity(at) instanceof GraveBlockEntity)) {
      r.remove("target");
      r.remove("dimension");
      SettlementState.get(source).checkpoint(source);
      return false;
    }
    if (w.getBlockState(at).isAir())
      w.setBlockState(at, VillageBlocks.GRAVE.getDefaultState(), Block.NOTIFY_ALL);
    if (!(w.getBlockEntity(at) instanceof GraveBlockEntity grave)) return false;
    if (!grave.token.isEmpty() && !grave.token.equals(r.getString("token"))) {
      r.remove("target");
      r.remove("dimension");
      SettlementState.get(source).checkpoint(source);
      return false;
    }
    var items = payload(source, r);
    if (!grave.isEmpty() && !grave.token.equals(r.getString("token"))) return false;
    grave.token = r.getString("token");
    grave.owner = r.getString("name");
    grave.death =
        r.contains("labelDeath")
            ? r.getString("labelDeath")
            : "Original death: "
                + source.getRegistryKey().getValue()
                + " "
                + BlockPos.fromLong(r.getLong("death")).toShortString();
    grave.markDirty();
    w.getChunkManager().markForUpdate(at);
    if (!grave.ready) {
      for (int i = 0; i < items.size(); i++) grave.setStack(i, items.get(i).copy());
      grave.ready = true;
      if (r.contains("releasePlan")) {
        grave.releasePlan = r.getCompound("releasePlan").copy();
        for (var element : SettlementState.get(source).pendingGraves)
          if (element instanceof NbtCompound release
              && release.getString("phase").equals("releasing")
              && release.getString("token").equals(grave.token))
            release.putLong("target", at.asLong());
      }
      grave.markDirty();
      w.getChunkManager().save(true);
    }
    SettlementState state = SettlementState.get(source);
    state.pendingGraves.remove(r);
    state.checkpoint(source);
    if (player != null)
      player.sendMessage(
          Text.literal(
              "Your gravestone: " + w.getRegistryKey().getValue() + " " + at.toShortString()),
          false);
    return true;
  }

  static BlockPos releaseSpot(ServerWorld w, BlockPos center) {
    for (int dy : new int[] {0, -1, 1, -2, 2})
      for (int radius = 0; radius <= 4; radius++)
        for (int x = -radius; x <= radius; x++)
          for (int z = -radius; z <= radius; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
            BlockPos p = center.add(x, dy, z);
            if (!w.isInBuildLimit(p) || !w.isChunkLoaded(p) || !w.isChunkLoaded(p.down())) continue;
            var feet = w.getBlockState(p);
            var floor = w.getBlockState(p.down());
            if (!(feet.isAir() || feet.isOf(VillageBlocks.GRAVE))
                || !w.getBlockState(p.up()).isAir()
                || !floor.isSideSolidFullSquare(w, p.down(), Direction.UP)
                || !floor.getFluidState().isEmpty()
                || floor.isOf(VillageBlocks.GRAVE)
                || floor.isOf(Blocks.MAGMA_BLOCK)
                || floor.isOf(Blocks.CACTUS)
                || floor.isOf(Blocks.CAMPFIRE)
                || floor.isOf(Blocks.SOUL_CAMPFIRE)) continue;
            return p;
          }
    return null;
  }

  static boolean release(ServerWorld w, GraveBlockEntity grave) {
    if (!grave.ready) return false;
    var plan = grave.releasePlan;
    SettlementState state = SettlementState.get(w);
    if (!plan.contains("drop")) {
      BlockPos drop = releaseSpot(w, grave.getPos());
      if (drop == null) return false;
      if (grave.token.isEmpty()) grave.token = UUID.randomUUID().toString();
      plan.putLong("drop", drop.asLong());
      plan.putString("phase", "staging");
      for (int i = 0; i < grave.size(); i++)
        if (!grave.getStack(i).isEmpty()) plan.putUuid("item" + i, UUID.randomUUID());
      grave.markDirty();
      // Freeze both marker and release outbox before any native entity appears.
      w.save(null, true, false);
    }
    if (state.pendingGraves.stream()
        .noneMatch(
            r ->
                r instanceof NbtCompound receipt
                    && receipt.getString("phase").equals("releasing")
                    && receipt.getString("token").equals(grave.token))) {
      NbtCompound receipt = new NbtCompound();
      receipt.putString("phase", "releasing");
      receipt.putString("token", grave.token);
      receipt.putLong("target", grave.getPos().asLong());
      state.pendingGraves.add(receipt);
      state.checkpoint(w);
    }
    BlockPos drop = BlockPos.fromLong(plan.getLong("drop"));
    // Entity lookup is authoritative only after its chunk has entered ticking.
    if (!w.shouldTickEntity(drop)) return false;
    if (!plan.getString("phase").equals("committed")) {
      BlockPos safe = releaseSpot(w, drop);
      if (safe == null || !safe.equals(drop)) return false;
      for (int i = 0; i < grave.size(); i++) {
        if (!plan.containsUuid("item" + i)) continue;
        UUID id = plan.getUuid("item" + i);
        var existing = w.getEntity(id);
        if (existing != null) {
          if (!(existing instanceof net.minecraft.entity.ItemEntity item)
              || !item.cannotPickup()
              || !ItemStack.areEqual(item.getStack(), grave.getStack(i)))
            return false; // Interference is ambiguous: retain custody for inspection.
          continue;
        }
        var entity =
            new net.minecraft.entity.ItemEntity(
                w,
                drop.getX() + .5,
                drop.getY() + .2,
                drop.getZ() + .5,
                grave.getStack(i).copy(),
                0,
                0,
                0);
        entity.setUuid(id);
        entity.addCommandTag("living_villages:grave_staging");
        entity.setPickupDelayInfinite();
        entity.setNeverDespawn();
        entity.setInvulnerable(true);
        entity.setNoGravity(true);
        if (!w.spawnEntity(entity)) return false;
      }
      // Staged duplicates cannot merge, despawn or be picked up. Flush them
      // before retiring the native inventory; replay uses the same UUIDs.
      w.save(null, true, false);
      grave.clear();
      plan.putString("phase", "committed");
      grave.markDirty();
      w.save(null, true, false);
    }
    for (int i = 0; i < grave.size(); i++) {
      if (!plan.containsUuid("item" + i)) continue;
      if (w.getEntity(plan.getUuid("item" + i)) instanceof net.minecraft.entity.ItemEntity item) {
        item.removeCommandTag("living_villages:grave_staging");
        item.setInvulnerable(false);
        item.setNoGravity(false);
        // Reset the staging-only immortal age through the native entity codec.
        NbtCompound nativeData = new NbtCompound();
        item.writeCustomDataToNbt(nativeData);
        nativeData.putShort("Age", (short) 0);
        item.readCustomDataFromNbt(nativeData);
        item.setToDefaultPickupDelay();
      }
    }
    w.save(null, true, false);
    state.pendingGraves.removeIf(
        r ->
            r instanceof NbtCompound receipt
                && receipt.getString("phase").equals("releasing")
                && receipt.getString("token").equals(grave.token));
    state.checkpoint(w);
    grave.releasePlan = new NbtCompound();
    w.removeBlock(grave.getPos(), false);
    return true;
  }

  static void displaced(ServerWorld w, GraveBlockEntity grave) {
    if (!grave.ready || grave.isEmpty() && grave.releasePlan.isEmpty()) return;
    if (grave.token.isEmpty()) grave.token = UUID.randomUUID().toString();
    var record = new NbtCompound();
    record.putString("phase", "captured");
    record.putString("token", grave.token);
    record.putString("name", grave.owner);
    record.putString("labelDeath", grave.death);
    record.putLong("death", grave.getPos().asLong());
    var items = DefaultedList.ofSize(54, ItemStack.EMPTY);
    for (int i = 0; i < grave.size(); i++) items.set(i, grave.getStack(i).copy());
    var payload = new NbtCompound();
    Inventories.writeNbt(payload, items, w.getRegistryManager());
    record.put("payload", payload);
    record.put("releasePlan", grave.releasePlan.copy());
    SettlementState state = SettlementState.get(w);
    state.pendingGraves.add(record);
    state.checkpoint(w);
    grave.clear();
  }

  private GraveService() {}
}

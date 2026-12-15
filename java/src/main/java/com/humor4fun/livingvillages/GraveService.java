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
    PlayerBlockBreakEvents.BEFORE.register(
        (w, p, at, s, be) -> !(be instanceof GraveBlockEntity g) || g.ready);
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

  private static void recover(ServerWorld w) {
    SettlementState state = SettlementState.get(w);
    for (int i = state.pendingGraves.size() - 1; i >= 0; i--) {
      NbtCompound record = state.pendingGraves.getCompound(i);
      ServerPlayerEntity player =
          w.getServer().getPlayerManager().getPlayer(record.getUuid("owner"));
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
      for (ServerWorld candidate : source.getServer().getWorlds())
        if (candidate.getRegistryKey().getValue().toString().equals(dimension)) w = candidate;
      if (!w.isChunkLoaded(at)) return false;
    } else {
      at = safe(w, BlockPos.fromLong(r.getLong("death")));
      if (at == null && player != null && player.isAlive()) {
        w = player.getServerWorld();
        at = safe(w, player.getBlockPos());
      }
      if (at == null) return false;
      r.putLong("target", at.asLong());
      r.putString("dimension", w.getRegistryKey().getValue().toString());
      SettlementState.get(source).checkpoint(source);
    }
    if (w.getBlockState(at).isAir())
      w.setBlockState(at, VillageBlocks.GRAVE.getDefaultState(), Block.NOTIFY_ALL);
    if (!(w.getBlockEntity(at) instanceof GraveBlockEntity grave)) return false;
    if (!grave.token.isEmpty() && !grave.token.equals(r.getString("token"))) return false;
    var items = payload(source, r);
    if (!grave.isEmpty() && !grave.token.equals(r.getString("token"))) return false;
    grave.token = r.getString("token");
    grave.owner = r.getString("name");
    grave.death =
        "Original death: "
            + source.getRegistryKey().getValue()
            + " "
            + BlockPos.fromLong(r.getLong("death")).toShortString();
    grave.markDirty();
    w.getChunkManager().markForUpdate(at);
    if (!grave.ready) {
      for (int i = 0; i < items.size(); i++) grave.setStack(i, items.get(i).copy());
      grave.ready = true;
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

  private GraveService() {}
}

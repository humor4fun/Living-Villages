package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

public final class TreeFelling {
  private static final Map<BlockView, Set<Long>> PLACED =
      Collections.synchronizedMap(new WeakHashMap<>());
  private static final ThreadLocal<Boolean> FELLING = ThreadLocal.withInitial(() -> false);

  public static void placed(World w, BlockPos pos, PlayerEntity player, BlockState state) {
    if (state.isIn(BlockTags.LOGS)) {
      placedSet(w).add(pos.asLong());
      if (w instanceof ServerWorld sw) {
        SettlementState stateSave = SettlementState.get(sw);
        if (!stateSave.placedLogs.contains(new com.google.gson.JsonPrimitive(pos.asLong())))
          stateSave.placedLogs.add(pos.asLong());
        stateSave.markDirty();
      }
    }
  }

  private static Set<Long> placedSet(BlockView w) {
    return PLACED.computeIfAbsent(
        w,
        key -> {
          Set<Long> values = new HashSet<>();
          if (key instanceof ServerWorld sw)
            for (var e : SettlementState.get(sw).placedLogs) values.add(e.getAsLong());
          return values;
        });
  }

  private static boolean owned(BlockView w, BlockPos p) {
    return placedSet(w).contains(p.asLong())
        || w instanceof ServerWorld sw && SettlementRuntime.protectedAt(sw, p);
  }

  public static boolean natural(BlockView w, BlockPos p) {
    if (!w.getBlockState(p).isIn(BlockTags.LOGS) || owned(w, p)) return false;
    for (int dy = -1; dy <= 5; dy++)
      for (int dx = -2; dx <= 2; dx++)
        for (int dz = -2; dz <= 2; dz++) {
          BlockPos at = p.add(dx, dy, dz);
          if (w instanceof World level && !level.isChunkLoaded(at)) return false;
          BlockState b = w.getBlockState(at);
          if (b.isIn(BlockTags.LEAVES)
              && (!b.contains(LeavesBlock.PERSISTENT) || !b.get(LeavesBlock.PERSISTENT)))
            return true;
        }
    return false;
  }

  public static void initialize() {
    PlayerBlockBreakEvents.BEFORE.register(
        (w, player, pos, state, be) -> {
          if (!(w instanceof ServerWorld)
              || FELLING.get()
              || player.isCreative()
              || !(player.getMainHandStack().getItem() instanceof AxeItem)
              || !natural(w, pos)) return true;
          List<BlockPos> logs = logs((ServerWorld) w, pos);
          if (logs.isEmpty()) return true;
          Set<BlockPos> set = new HashSet<>(logs);
          List<BlockPos> roots =
              logs.stream()
                  .filter(
                      p ->
                          !set.contains(p.down())
                              && w.getBlockState(p.down()).isSolidBlock(w, p.down()))
                  .toList();
          if (roots.isEmpty()) return true;
          for (BlockPos p : roots)
            if (!VillageBlocks.STUMPS.containsKey(wood(w.getBlockState(p)))) return true;
          FELLING.set(true);
          try {
            ItemStack axe = player.getMainHandStack();
            Set<BlockPos> leaves = new HashSet<>();
            for (BlockPos log : logs)
              for (int dx = -3; dx <= 3; dx++)
                for (int dy = -2; dy <= 3; dy++)
                  for (int dz = -3; dz <= 3; dz++) {
                    BlockPos p = log.add(dx, dy, dz);
                    if (!w.isChunkLoaded(p)) continue;
                    BlockState b = w.getBlockState(p);
                    if (b.isIn(BlockTags.LEAVES)
                        && (!b.contains(LeavesBlock.PERSISTENT) || !b.get(LeavesBlock.PERSISTENT))
                        && !owned(w, p)) leaves.add(p);
                  }
            for (BlockPos p : logs) {
              BlockState b = w.getBlockState(p);
              if (roots.contains(p)) {
                w.setBlockState(
                    p, VillageBlocks.STUMPS.get(wood(b)).getDefaultState(), Block.NOTIFY_ALL);
                continue;
              }
              Block.dropStacks(b, w, p, null, player, axe);
              w.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
            }
            for (BlockPos p : leaves) {
              BlockState b = w.getBlockState(p);
              Block.dropStacks(b, w, p, null, player, axe);
              w.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
            }
            axe.damage(
                Math.max(1, logs.size() - roots.size()),
                player,
                net.minecraft.entity.EquipmentSlot.MAINHAND);
            player.addExhaustion(.005F * logs.size());
            return false;
          } finally {
            FELLING.set(false);
          }
        });
  }

  private static String wood(BlockState b) {
    return Registries.BLOCK
        .getId(b.getBlock())
        .getPath()
        .replace("stripped_", "")
        .replace("_log", "")
        .replace("_wood", "");
  }

  static List<BlockPos> logs(ServerWorld w, BlockPos start) {
    Set<BlockPos> seen = new HashSet<>();
    ArrayDeque<BlockPos> queue = new ArrayDeque<>();
    queue.add(start);
    String kind = wood(w.getBlockState(start));
    while (!queue.isEmpty()) {
      BlockPos p = queue.removeFirst();
      if (seen.contains(p)
          || Math.abs(p.getX() - start.getX()) > 10
          || Math.abs(p.getZ() - start.getZ()) > 10
          || Math.abs(p.getY() - start.getY()) > 32) continue;
      if (!w.isChunkLoaded(p)) return List.of();
      BlockState b = w.getBlockState(p);
      if (!b.isIn(BlockTags.LOGS) || !wood(b).equals(kind)) continue;
      if (owned(w, p)) return List.of();
      seen.add(p.toImmutable());
      if (seen.size() > 256) return List.of();
      for (Direction d : Direction.values()) queue.add(p.offset(d));
    }
    return seen.stream().sorted(Comparator.comparingInt(BlockPos::getY).reversed()).toList();
  }

  private TreeFelling() {}
}

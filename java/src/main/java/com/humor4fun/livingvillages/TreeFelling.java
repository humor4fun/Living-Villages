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
    if (state.isIn(BlockTags.LOGS) || state.getBlock() instanceof SaplingBlock || WorkerMining.natural(state)) {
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

  private record Probe(BlockPos pos, BlockState state, long tick, boolean natural) {}

  private static final Map<BlockView, Probe> PROBES = new WeakHashMap<>();

  public static boolean natural(BlockView w, BlockPos p) {
    if (wood(w.getBlockState(p)).isEmpty() || owned(w, p)) return false;
    long tick = w instanceof World level ? level.getTime() : Long.MIN_VALUE;
    Probe probe = PROBES.get(w);
    if (probe != null
        && probe.pos().equals(p)
        && probe.state().equals(w.getBlockState(p))
        && tick != Long.MIN_VALUE
        && tick >= probe.tick()
        && tick - probe.tick() < 20) return probe.natural();
    boolean result = survey(w, p) != null;
    PROBES.put(w, new Probe(p.toImmutable(), w.getBlockState(p), tick, result));
    return result;
  }

  record Tree(
      String wood,
      List<BlockPos> logs,
      List<BlockPos> roots,
      List<BlockPos> leaves,
      List<BlockPos> attachments) {}

  private static final Set<String> SOIL =
      Set.of(
          "grass_block",
          "dirt",
          "coarse_dirt",
          "podzol",
          "rooted_dirt",
          "mud",
          "moss_block",
          "mycelium");

  static String wood(BlockState b) {
    var id = Registries.BLOCK.getId(b.getBlock());
    if (!id.getNamespace().equals("minecraft") || !id.getPath().endsWith("_log")) return "";
    String kind = id.getPath().substring(0, id.getPath().length() - 4);
    return VillageBlocks.STUMPS.containsKey(kind) ? kind : "";
  }

  static boolean owned(BlockView w, BlockPos p) {
    return placedSet(w).contains(p.asLong())
        || w instanceof ServerWorld sw && SettlementRuntime.protectedAt(sw, p);
  }

  // Shared Bedrock limits and conservative ownership rules. Unknown/custom/stripped
  // woods remain ordinary native blocks, never silently mapped to another tree.
  static Tree survey(BlockView w, BlockPos start) {
    return survey(w, start, p -> owned(w, p));
  }

  static Tree survey(BlockView w, BlockPos start, java.util.function.Predicate<BlockPos> protectedAt) {
    if (w instanceof World level && !level.getRegistryKey().equals(World.OVERWORLD)) return null;
    String kind = wood(w.getBlockState(start));
    if (kind.isEmpty() || protectedAt.test(start)) return null;
    Set<BlockPos> seen = new HashSet<>(), logs = new HashSet<>();
    List<BlockPos> roots = new ArrayList<>();
    ArrayDeque<BlockPos> queue = new ArrayDeque<>();
    queue.add(start);
    while (!queue.isEmpty()) {
      BlockPos p = queue.removeFirst().toImmutable();
      if (!seen.add(p)) continue;
      if (seen.size() > 65536 || !loaded(w, p)) return null;
      BlockState b = w.getBlockState(p);
      boolean root =
          kind.equals("mangrove")
              && (b.isOf(Blocks.MANGROVE_ROOTS) || b.isOf(Blocks.MUDDY_MANGROVE_ROOTS));
      if (!wood(b).equals(kind) && !root) continue;
      if (protectedAt.test(p)
          || Math.abs(p.getX() - start.getX()) > 24
          || Math.abs(p.getZ() - start.getZ()) > 24
          || Math.abs(p.getY() - start.getY()) > 48) return null;
      logs.add(p);
      if (logs.size() > 512) return null;
      if (SOIL.contains(Registries.BLOCK.getId(w.getBlockState(p.down()).getBlock()).getPath()))
        roots.add(p);
      for (Direction d : Direction.values()) {
        BlockPos at = p.offset(d);
        if (!loaded(w, at)) return null;
        String id = Registries.BLOCK.getId(w.getBlockState(at).getBlock()).getPath();
        if (id.matches(".*_(planks|door|fence|stairs|slab|trapdoor)")
            || Set.of(
                    "cobblestone",
                    "stone_bricks",
                    "glass",
                    "barrel",
                    "chest",
                    "bee_nest",
                    "beehive",
                    "creaking_heart",
                    "ladder")
                .contains(id)) return null;
      }
      for (int x = -1; x <= 1; x++)
        for (int y = -1; y <= 1; y++)
          for (int z = -1; z <= 1; z++) if (x != 0 || y != 0 || z != 0) queue.add(p.add(x, y, z));
    }
    if (roots.isEmpty()) return null;
    int span =
        kind.equals("mangrove") ? 8 : Set.of("spruce", "jungle", "dark_oak").contains(kind) ? 1 : 0;
    if (roots.stream().mapToInt(BlockPos::getX).max().orElseThrow()
                - roots.stream().mapToInt(BlockPos::getX).min().orElseThrow()
            > span
        || roots.stream().mapToInt(BlockPos::getZ).max().orElseThrow()
                - roots.stream().mapToInt(BlockPos::getZ).min().orElseThrow()
            > span) return null;
    int minX = logs.stream().mapToInt(BlockPos::getX).min().orElseThrow() - 12;
    int maxX = logs.stream().mapToInt(BlockPos::getX).max().orElseThrow() + 12;
    int minZ = logs.stream().mapToInt(BlockPos::getZ).min().orElseThrow() - 12;
    int maxZ = logs.stream().mapToInt(BlockPos::getZ).max().orElseThrow() + 12;
    int minY =
        Math.max(w.getBottomY(), logs.stream().mapToInt(BlockPos::getY).min().orElseThrow() - 12);
    int maxY =
        Math.min(w.getTopY() - 1, logs.stream().mapToInt(BlockPos::getY).max().orElseThrow() + 12);
    if ((long) (maxX - minX + 1) * (maxZ - minZ + 1) * (maxY - minY + 1) > 65536) return null;
    List<BlockPos> foliage = new ArrayList<>(),
        foreign = new ArrayList<>(),
        attachments = new ArrayList<>();
    for (BlockPos at : BlockPos.iterate(minX, minY, minZ, maxX, maxY, maxZ)) {
      if (!loaded(w, at)) return null;
      var b = w.getBlockState(at);
      String id = Registries.BLOCK.getId(b.getBlock()).toString();
      if (!wood(b).isEmpty() && !logs.contains(at)) foreign.add(at.toImmutable());
      if ((id.equals("minecraft:" + kind + "_leaves")
              || kind.equals("oak")
                  && (b.isOf(Blocks.AZALEA_LEAVES) || b.isOf(Blocks.FLOWERING_AZALEA_LEAVES)))
          && !b.get(LeavesBlock.PERSISTENT)
          && !protectedAt.test(at)) foliage.add(at.toImmutable());
      if ((b.isOf(Blocks.COCOA)
              || b.isOf(Blocks.VINE)
              || b.isOf(Blocks.MANGROVE_PROPAGULE) && b.get(PropaguleBlock.HANGING))
          && !protectedAt.test(at)) attachments.add(at.toImmutable());
    }
    foliage.removeIf(p -> nearest(p, logs) > 6 || nearest(p, logs) >= nearest(p, foreign));
    if (foliage.size() < 4 || foliage.size() > 2048) return null;
    Set<BlockPos> tree = new HashSet<>(logs);
    tree.addAll(foliage);
    List<BlockPos> extras = new ArrayList<>();
    boolean changed = true;
    while (changed) {
      changed = false;
      for (BlockPos at : attachments) {
        if (tree.contains(at) || nearest(at, logs) > 9 || nearest(at, logs) >= nearest(at, foreign))
          continue;
        for (Direction d : Direction.values())
          if (tree.contains(at.offset(d))) {
            tree.add(at);
            extras.add(at);
            changed = true;
            break;
          }
        if (extras.size() > 256) return null;
      }
    }
    return new Tree(
        kind,
        logs.stream().sorted(Comparator.comparingInt(BlockPos::getY).reversed()).toList(),
        roots,
        foliage,
        extras);
  }

  private static int nearest(BlockPos p, Collection<BlockPos> positions) {
    return positions.stream().mapToInt(p::getManhattanDistance).min().orElse(Integer.MAX_VALUE);
  }

  private static boolean loaded(BlockView w, BlockPos p) {
    return !(w instanceof World level) || level.isChunkLoaded(p);
  }

  public static void initialize() {
    PlayerBlockBreakEvents.BEFORE.register(
        (w, player, pos, state, be) -> {
          if (!(w instanceof ServerWorld)
              || FELLING.get()
              || player.isCreative()
              || player.isSpectator()) return true;
          Tree tree = survey(w, pos);
          if (tree == null) return true;
          List<BlockPos> logs = tree.logs(), roots = tree.roots();
          FELLING.set(true);
          try {
            ItemStack axe = player.getMainHandStack();
            List<BlockPos> leaves = tree.leaves();
            for (BlockPos p : logs) {
              BlockState b = w.getBlockState(p);
              if (roots.contains(p)) {
                w.setBlockState(
                    p, VillageBlocks.STUMPS.get(tree.wood()).getDefaultState(), Block.NOTIFY_ALL);
                continue;
              }
              Block.dropStacks(b, w, p, null, player, ItemStack.EMPTY);
              w.setBlockState(p, b.getFluidState().getBlockState(), Block.NOTIFY_ALL);
            }
            for (BlockPos p : leaves) {
              BlockState b = w.getBlockState(p);
              if (w.getGameRules().getBoolean(GameRules.DO_TILE_DROPS))
                Block.dropStack(w, p, new ItemStack(b.getBlock()));
              Block.dropStacks(b, w, p, null, player, ItemStack.EMPTY);
              w.setBlockState(p, b.getFluidState().getBlockState(), Block.NOTIFY_ALL);
            }
            for (BlockPos p : tree.attachments()) {
              BlockState b = w.getBlockState(p);
              Block.dropStacks(b, w, p, null, player, ItemStack.EMPTY);
              w.setBlockState(p, b.getFluidState().getBlockState(), Block.NOTIFY_ALL);
            }
            axe.postMine(w, state, pos, player);
            player.addExhaustion(.005F * logs.size());
            return false;
          } finally {
            FELLING.set(false);
          }
        });
  }

  static List<BlockPos> logs(ServerWorld w, BlockPos start) {
    Tree tree = survey(w, start);
    return tree == null ? List.of() : tree.logs();
  }

  private TreeFelling() {}
}

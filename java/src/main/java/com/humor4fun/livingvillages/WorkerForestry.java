package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

public final class WorkerForestry {
  public static void plant(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (renew(w, town, worker)) return;
    int search = worker.work.getInt("search");
    BlockPos center = SettlementRuntime.pos(town);
    for (int n = 0; n < 8; n++) {
      double angle = (search + n) * 2.39996;
      int radius = 24 + (search + n) % 9 * 4;
      BlockPos p =
          WorkerEngine.surface(
              w, center.add((int) (Math.cos(angle) * radius), 0, (int) (Math.sin(angle) * radius)));
      if (p == null || WorkerEngine.blocked(w, p, worker) || !w.getBlockState(p).isAir()) continue;
      for (int slot = 0; slot < worker.pack().size(); slot++) {
        var seed = worker.pack().getStack(slot);
        if (!NativeInventories.ordinary(seed)
            || !(seed.getItem() instanceof BlockItem item)
            || !(item.getBlock() instanceof SaplingBlock) && !seed.isOf(Items.MANGROVE_PROPAGULE))
          continue;
        var sapling = item.getBlock().getDefaultState();
        if (!sapling.canPlaceAt(w, p)) continue;
        if (!WorkerEngine.go(worker, p)) return;
        seed.decrement(1);
        w.setBlockState(p, sapling, Block.NOTIFY_ALL);
        worker.work.putInt("search", search + n + 1);
        WorkerEngine.status(worker, "Planting new woodland");
        return;
      }
    }
    worker.work.putInt("search", search + 8);
    throw new IllegalArgumentException("Needs a sapling and clear supported planting space");
  }

  // A renewable order covers one exact tree. A commissioned build owns its
  // entire survey separately, including outlying foliage and construction tools.
  private static void available(JsonObject town) {
    if (town.has("job")) throw new IllegalArgumentException("Finish settlement construction before forestry");
    if (town.has("clearing")
        && !Set.of("clear", "cancelled").contains(town.getAsJsonObject("clearing").get("state").getAsString()))
      throw new IllegalArgumentException("Finish or cancel the Builder's clearing order first");
  }

  private static void requireStaff(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (!worker.role().equals("lumberjack") || !worker.isAlive() || !FarmerOrders.housed(w, town, worker))
      throw new IllegalArgumentException("Choose a living Lumberjack with a loaded assigned bed");
    if (!worker.work.contains("store"))
      throw new IllegalArgumentException("Link a personal timber chest or barrel with storage first");
  }

  private static net.minecraft.inventory.Inventory depot(ServerWorld w, WorkerEntity worker) {
    var p = BlockPos.fromLong(worker.work.getLong("store"));
    var inv = NativeInventories.at(w, p);
    if (inv == null || HouseholdPantries.isPantry(w, p))
      throw new IllegalArgumentException("Load a separate accessible timber chest or barrel");
    if (w.getBlockState(p).getBlock() instanceof ChestBlock && !w.getBlockState(p.up()).isAir())
      throw new IllegalArgumentException("Clear the lid of the linked timber chest");
    for (var d : Direction.Type.HORIZONTAL) {
      var at = p.offset(d);
      if (w.isChunkLoaded(at) && w.getBlockState(at).isAir() && w.getBlockState(at.up()).isAir()
          && w.getBlockState(at.down()).isSolidBlock(w, at.down())
          && w.getFluidState(at.down()).isEmpty())
        return inv;
    }
    throw new IllegalArgumentException("Clear a supported standing position beside linked storage");
  }

  private record Stand(String species, List<BlockPos> faces, List<String> states) {}

  private static Stand survey(ServerWorld w, JsonObject town, WorkerEntity worker, BlockPos root) {
    available(town);
    if (!w.getRegistryKey().equals(World.OVERWORLD)
        || !root.isWithinDistance(SettlementRuntime.pos(town), 96)
        || !w.isChunkLoaded(root)
        || TreeFelling.owned(w, root.down())
        || !w.getBlockState(root.down()).isIn(BlockTags.DIRT)
        || !w.getFluidState(root.down()).isEmpty()
        || WorkerEngine.blocked(w, root.down(), worker))
      throw new IllegalArgumentException("Mark the lowest natural log on dry soil within 96 blocks");
    String wood = TreeFelling.wood(w.getBlockState(root));
    if (!Set.of("oak", "birch", "spruce", "jungle", "acacia", "cherry").contains(wood))
      throw new IllegalArgumentException("Choose a compact single-trunk tree");
    var logs = new ArrayList<BlockPos>();
    var crown = new ArrayList<BlockPos>();
    for (int y = 0; y <= 9; y++)
      for (int x = -3; x <= 3; x++)
        for (int z = -3; z <= 3; z++) {
          var p = root.add(x, y, z);
          if (!w.isChunkLoaded(p)) throw new IllegalArgumentException("Load the entire marked tree");
          var state = w.getBlockState(p);
          if (state.isAir()) continue;
          if (TreeFelling.owned(w, p) || WorkerEngine.blocked(w, p, worker)
              || !state.getFluidState().isEmpty() || w.getBlockEntity(p) != null)
            throw new IllegalArgumentException("Protected, built or wet tree; check the plot and player timber");
          if (x == 0 && z == 0 && y == logs.size() && y < 9
              && wood.equals(TreeFelling.wood(state)) && state.get(PillarBlock.AXIS) == Direction.Axis.Y)
            logs.add(p);
          else if (y > 0 && y < 9 && Math.abs(x) < 3 && Math.abs(z) < 3
              && state.getBlock() instanceof LeavesBlock && !state.get(LeavesBlock.PERSISTENT)
              && Registries.BLOCK.getId(state.getBlock()).toString().equals("minecraft:" + wood + "_leaves"))
            crown.add(p);
          else throw new IllegalArgumentException("Preserving attachment, neighbouring build or oversized canopy");
        }
    if (logs.size() < 2 || crown.size() < 4 || logs.size() + crown.size() > 80
        || crown.stream().anyMatch(p -> p.getY() > root.getY() + logs.size() + 1))
      throw new IllegalArgumentException("Choose an isolated, compact natural tree with a complete crown");
    var linked = new HashSet<>(logs);
    for (int depth = 0; depth < 6; depth++) {
      var ring = new ArrayList<BlockPos>();
      for (var leaf : crown)
        if (!linked.contains(leaf))
          for (var dir : Direction.values())
            if (linked.contains(leaf.offset(dir))) {
              ring.add(leaf);
              break;
            }
      if (ring.isEmpty()) break;
      linked.addAll(ring);
    }
    if (!linked.containsAll(crown))
      throw new IllegalArgumentException("Preserving detached or adjacent foliage");
    var stand = root.west();
    if (!w.getBlockState(stand).isAir() || !w.getBlockState(stand.up()).isAir()
        || !w.getBlockState(stand.down()).isIn(BlockTags.DIRT))
      throw new IllegalArgumentException("Leave a supported clear approach west of the trunk");
    Collections.reverse(logs);
    crown.addAll(logs);
    var states = new ArrayList<String>();
    states.add(w.getBlockState(root.down()).toString());
    for (var p : crown) states.add(w.getBlockState(p).toString());
    return new Stand(wood, crown, states);
  }

  public static void assign(ServerWorld w, JsonObject town, WorkerEntity worker, BlockPos root) {
    FactionCustody.requireIdle(worker);
    requireStaff(w, town, worker);
    if (worker.work.contains("tree") || worker.work.contains("timberOrder")
        || worker.work.contains("renewRoot") || worker.work.getBoolean("timberDelivery"))
      throw new IllegalArgumentException("Clear the old order or finish timber delivery and Arborist renewal first");
    for (var resident : town.getAsJsonArray("residents")) {
      var id = UUID.fromString(resident.getAsJsonObject().get("uuid").getAsString());
      if (w.getEntity(id) instanceof WorkerEntity other && other.work.contains("timberOrder")
          && other.work.getLong("timberOrder") == root.asLong())
        throw new IllegalArgumentException("Another crew already marked this tree");
    }
    depot(w, worker);
    var tree = survey(w, town, worker, root);
    var signatures = new net.minecraft.nbt.NbtList();
    for (String state : tree.states()) signatures.add(net.minecraft.nbt.NbtString.of(state));
    worker.work.put("timberStates", signatures);
    worker.work.putLongArray("timberCells", tree.faces().stream().mapToLong(BlockPos::asLong).toArray());
    worker.work.putLong("timberOrder", root.asLong());
    WorkerEngine.status(worker, "One tree assigned at " + root.toShortString());
  }

  static boolean deliver(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (!worker.role().equals("lumberjack") || !worker.work.getBoolean("timberDelivery")) return false;
    requireStaff(w, town, worker);
    var target = depot(w, worker);
    for (int slot = 0; slot < worker.pack().size(); slot++) {
      var cargo = worker.pack().getStack(slot);
      if (cargo.isEmpty() || !worker.work.getCompound("timberTypes").contains(Registries.ITEM.getId(cargo.getItem()).toString())
          || FactionCustody.reserved(worker.pack(), slot)) continue;
      if (!NativeInventories.fits(target, List.of(cargo)))
        throw new IllegalArgumentException("Empty the timber store; native cargo stays in the pack");
      if (!WorkerEngine.go(worker, BlockPos.fromLong(worker.work.getLong("store")), 2.5)) return true;
      NativeInventories.move(worker.pack(), target, slot, cargo.getCount());
      WorkerEngine.status(worker, "Delivering wood and forest drops to linked storage");
      return true;
    }
    worker.work.remove("timberDelivery");
    worker.work.remove("timberTypes");
    return true;
  }

  public static void cut(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (deliver(w, town, worker)) return;
    requireStaff(w, town, worker);
    if (!worker.work.contains("timberOrder"))
      throw new IllegalArgumentException(worker.work.contains("renewRoot")
          ? "Remove the stump for the Arborist and supply " + worker.work.getString("renewWood") + " saplings"
          : "Clear any old survey, then use timber while looking at a tree base");
    BlockPos root = BlockPos.fromLong(worker.work.getLong("timberOrder"));
    if (!WorkerEngine.go(worker, root.west(), 1.8)) return;
    var tree = survey(w, town, worker, root);
    var expected = worker.work.getList("timberStates", 8);
    var cells = worker.work.getLongArray("timberCells");
    if (expected.size() != tree.states().size() || cells.length != tree.faces().size())
      throw new IllegalArgumentException("Marked tree changed; review it again");
    for (int i = 0; i < expected.size(); i++)
      if (!tree.states().get(i).equals(expected.getString(i))
          || i < cells.length && cells[i] != tree.faces().get(i).asLong())
        throw new IllegalArgumentException("Marked tree changed; player edits preserved");
    var axe = WorkerEngine.tool(worker, AxeItem.class, w.getBlockState(root));
    if (axe.isEmpty() || !axe.isDamageable()) throw new IllegalArgumentException("Supply an ordinary usable axe");
    var batches = new LinkedHashMap<BlockPos, List<ItemStack>>();
    var cargo = new ArrayList<ItemStack>();
    for (var p : tree.faces()) {
      if (p.equals(root)) continue;
      var state = w.getBlockState(p);
      var drops = new ArrayList<>(Block.getDroppedStacks(state, w, p, null, worker, axe));
      if (state.isIn(BlockTags.LEAVES)) {
        drops.removeIf(i -> i.isOf(state.getBlock().asItem()));
        drops.add(new ItemStack(state.getBlock()));
      } else if (drops.stream().noneMatch(i -> i.isOf(state.getBlock().asItem())))
        throw new IllegalArgumentException("Native timber loot missing; tree preserved");
      cargo.addAll(drops);
      batches.put(p, drops);
    }
    if (!NativeInventories.fits(worker.pack(), cargo) || !NativeInventories.fits(depot(w, worker), cargo))
      throw new IllegalArgumentException("Free pack and linked storage space for all native tree drops");

    // One bounded server action. Leaves precede descending logs, so removing
    // supports cannot first detach an unpaid crown. Never credit a failed edit.
    var types = new net.minecraft.nbt.NbtCompound();
    for (var item : cargo) types.putBoolean(Registries.ITEM.getId(item.getItem()).toString(), true);
    for (int i = 0; i < worker.pack().size(); i++) {
      var item = worker.pack().getStack(i);
      if (!item.isEmpty() && types.contains(Registries.ITEM.getId(item.getItem()).toString()))
        throw new IllegalArgumentException("Unload the previous timber and leaf stacks first");
    }
    boolean started = false;
    int index = 0;
    for (var p : tree.faces()) {
      var before = w.getBlockState(p);
      if (!before.toString().equals(expected.getString(++index)) || TreeFelling.owned(w,p)
          || WorkerEngine.blocked(w,p,worker))
        throw new IllegalArgumentException("Tree changed while cutting; paid drops retained");
      var after = p.equals(root) ? VillageBlocks.STUMPS.get(tree.species()).getDefaultState() : Blocks.AIR.getDefaultState();
      if (!w.setBlockState(p, after, Block.NOTIFY_ALL))
        throw new IllegalArgumentException("Tree resisted cutting; retained timber stays in the pack");
      if (!started) {
        worker.work.remove("timberOrder");
        worker.work.remove("timberStates");
        worker.work.remove("timberCells");
        worker.work.put("timberTypes", types);
        worker.work.putBoolean("timberDelivery", true);
        axe.damage(1, worker, net.minecraft.entity.EquipmentSlot.MAINHAND);
        started = true;
      }
      if (!p.equals(root)) NativeInventories.add(worker.pack(), batches.get(p));
    }
    worker.work.putLong("renewRoot", root.asLong());
    worker.work.putString("renewWood", tree.species());
    WorkerEngine.status(worker, "Tree felled; carrying timber. Remove stump and supply Arborist stock");
  }

  private static boolean renew(ServerWorld w, JsonObject town, WorkerEntity planter) {
    for (var row : town.getAsJsonArray("residents")) {
      var id = UUID.fromString(row.getAsJsonObject().get("uuid").getAsString());
      if (!(w.getEntity(id) instanceof WorkerEntity owner) || !owner.role().equals("lumberjack")
          || !owner.work.contains("renewRoot")) continue;
      var root = BlockPos.fromLong(owner.work.getLong("renewRoot"));
      var kind = owner.work.getString("renewWood");
      var seed = Registries.ITEM.get(Identifier.ofVanilla(kind + "_sapling"));
      if (!(seed instanceof BlockItem item) || !(item.getBlock() instanceof SaplingBlock))
        throw new IllegalArgumentException("Unknown planting stock; keep the renewal request");
      var sapling = item.getBlock().getDefaultState();
      if (!w.isChunkLoaded(root)) throw new IllegalArgumentException("Load the original stump");
      if (!w.getBlockState(root).isOf(item.getBlock())) {
        available(town);
        if (!FarmerOrders.housed(w, town, planter))
          throw new IllegalArgumentException("Restore the Arborist's assigned bed");
        if (!w.getBlockState(root).isAir())
          throw new IllegalArgumentException("Remove the stump and leave the original planting spot empty");
        if (WorkerEngine.blocked(w, root, planter) || TreeFelling.owned(w, root)
            || !sapling.canPlaceAt(w, root))
          throw new IllegalArgumentException("Replanting site protected or soil missing");
        for (int y=1; y<=4; y++)
          if (!w.getBlockState(root.up(y)).isAir())
            throw new IllegalArgumentException("Replanting needs clear growing space");
        int slot = NativeInventories.slot(planter.pack(), seed);
        if (slot < 0) throw new IllegalArgumentException("Supply the Arborist with a " + kind + " sapling");
        if (!WorkerEngine.go(planter, root.west(), 1.8)) return true;
        if (!w.setBlockState(root, sapling, Block.NOTIFY_ALL))
          throw new IllegalArgumentException("Soil resisted planting; sapling retained");
        planter.pack().getStack(slot).decrement(1);
        planter.pack().markDirty();
      }
      owner.work.remove("renewRoot");
      owner.work.remove("renewWood");
      WorkerEngine.status(planter, "Renewed the marked " + kind + " stand");
      return true;
    }
    return false;
  }

  private WorkerForestry() {}
}

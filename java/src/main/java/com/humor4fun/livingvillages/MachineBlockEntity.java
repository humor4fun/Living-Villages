package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.screen.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

public final class MachineBlockEntity extends BlockEntity
    implements Inventory, NamedScreenHandlerFactory {
  private final DefaultedList<ItemStack> fuel = DefaultedList.ofSize(9, ItemStack.EMPTY);
  public boolean pumpPaused;
  // Presentation only: never serialized into inventory NBT or the packet WAL.
  boolean freshExtraction;
  private long strokeUntil;
  private int stroke;

  void pumpStroke(ServerWorld w, int pose) {
    stroke = pose;
    strokeUntil = w.getTime() + 10;
    updatePumpPose(w);
  }

  static int pumpPose(long now, long until, int pulse, boolean paused) {
    return now < until ? pulse : paused ? 0 : 3;
  }

  void updatePumpPose(ServerWorld w) {
    var state = w.getBlockState(pos);
    if (!state.isOf(VillageBlocks.PUMP)) return;
    int pose = pumpPose(w.getTime(), strokeUntil, stroke, pumpPaused);
    if (state.get(MachineBlock.STROKE) != pose)
      w.setBlockState(pos, state.with(MachineBlock.STROKE, pose), Block.NOTIFY_LISTENERS);
  }
  public int energy = 0, cursor = 0;
  public String status = "Provide a complete frame, fuel and adjacent output storage";
  private NbtCompound bounds = new NbtCompound();

  public MachineBlockEntity(BlockPos p, BlockState s) {
    super(VillageBlocks.MACHINE_ENTITY, p, s);
  }

  @Override
  protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    super.writeNbt(nbt, lookup);
    Inventories.writeNbt(nbt, fuel, lookup);
    nbt.putBoolean("pumpPaused", pumpPaused);
    nbt.putInt("energy", energy);
    nbt.putInt("cursor", cursor);
    nbt.put("bounds", bounds.copy());
    nbt.putString("status", status);
  }

  @Override
  protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    super.readNbt(nbt, lookup);
    Inventories.readNbt(nbt, fuel, lookup);
    freshExtraction = false;
    strokeUntil = 0;
    pumpPaused = nbt.getBoolean("pumpPaused");
    energy = nbt.getInt("energy");
    cursor = nbt.getInt("cursor");
    bounds = nbt.getCompound("bounds");
    status = nbt.getString("status");
  }

  public static void tick(World world, BlockPos pos, BlockState state, MachineBlockEntity machine) {
    if (world instanceof ServerWorld sw) machine.updatePumpPose(sw);
    if (world instanceof ServerWorld w && world.getTime() % 20 == 0) {
      try {
        machine.cycle(w);
      } catch (Exception ex) {
        machine.status = "Waiting: " + ex.getMessage();
      }
      machine.markDirty();
    }
  }

  void cycle(ServerWorld w) {
    if (getCachedState().isOf(VillageBlocks.PUMP))
      pump(w, getCachedState().get(MachineBlock.FACING));
    else mine(w);
  }

  private boolean loadedFrame(ServerWorld w, int x0, int x1, int z0, int z1) {
    for (int x = x0; x <= x1; x++)
      for (int z = z0; z <= z1; z++)
        if (x == x0 || x == x1 || z == z0 || z == z1) {
          BlockPos p = new BlockPos(x, pos.getY(), z);
          if (!w.isChunkLoaded(p)
              || !p.equals(pos) && !w.getBlockState(p).isOf(VillageBlocks.FRAME)) return false;
        }
    return true;
  }

  private boolean survey(ServerWorld w) {
    for (int dx : new int[] {1, -1})
      for (int dz : new int[] {1, -1}) {
        int width = 1, depth = 1;
        while (width < 32) {
          BlockPos at = pos.add(dx * width, 0, 0);
          if (!w.isChunkLoaded(at)) break;
          if (!w.getBlockState(at).isOf(VillageBlocks.FRAME)) break;
          width++;
        }
        while (depth < 32) {
          BlockPos at = pos.add(0, 0, dz * depth);
          if (!w.isChunkLoaded(at)) break;
          if (!w.getBlockState(at).isOf(VillageBlocks.FRAME)) break;
          depth++;
        }
        if (width < 5 || depth < 5) continue;
        int x0 = Math.min(pos.getX(), pos.getX() + dx * (width - 1)),
            x1 = Math.max(pos.getX(), pos.getX() + dx * (width - 1)),
            z0 = Math.min(pos.getZ(), pos.getZ() + dz * (depth - 1)),
            z1 = Math.max(pos.getZ(), pos.getZ() + dz * (depth - 1));
        if (!loadedFrame(w, x0, x1, z0, z1)) continue;
        NbtList zones = SettlementState.get(w).machineZones;
        if (zones.size() >= 128) throw new IllegalArgumentException("World quarry limit reached");
        bounds.putInt("x0", x0);
        bounds.putInt("x1", x1);
        bounds.putInt("z0", z0);
        bounds.putInt("z1", z1);
        NbtCompound zone = bounds.copy();
        zone.putLong("controller", pos.asLong());
        zone.putInt("y", pos.getY());
        zones.add(zone);
        SettlementState.get(w).checkpoint(w);
        return true;
      }
    return false;
  }

  private void mine(ServerWorld w) {
    if (bounds.isEmpty() && !survey(w)) {
      status = "Needs a closed 5–32 block frame at controller height";
      return;
    }
    int x0 = bounds.getInt("x0"),
        x1 = bounds.getInt("x1"),
        z0 = bounds.getInt("z0"),
        z1 = bounds.getInt("z1");
    if (!loadedFrame(w, x0, x1, z0, z1)) {
      status = "Frame is incomplete or unloaded";
      return;
    }
    int width = x1 - x0 - 1, depth = z1 - z0 - 1, area = width * depth;
    for (int skip = 0; skip < 32; skip++) {
      int y = pos.getY() - 1 - cursor / area;
      if (y <= w.getBottomY()) {
        status = "Excavation complete";
        return;
      }
      int i = cursor % area;
      BlockPos target = new BlockPos(x0 + 1 + i % width, y, z0 + 1 + i / width);
      if (!w.isChunkLoaded(target)) {
        status = "Digging area unloaded";
        return;
      }
      BlockState block = w.getBlockState(target);
      if (block.isAir() || block.isOf(Blocks.BEDROCK)) {
        cursor++;
        continue;
      }
      if (w.getBlockEntity(target) != null || SettlementRuntime.protectedAt(w, target)) {
        status = "Preserving an inventory or settlement structure";
        return;
      }
      if (!block.getFluidState().isEmpty()) {
        status = "Liquid encountered; drain the excavation first";
        return;
      }
      for (Direction d : Direction.values()) {
        BlockPos adjacent = target.offset(d);
        if (!w.isChunkLoaded(adjacent)) {
          status = "Digging neighbors unloaded";
          return;
        }
        if (!w.getBlockState(adjacent).getFluidState().isEmpty()) {
          status = "Liquid beside the work face";
          return;
        }
      }
      ItemStack drill = new ItemStack(Items.DIAMOND_PICKAXE);
      if (block.getHardness(w, target) < 0
          || block.isToolRequired() && !drill.isSuitableFor(block)) {
        status = "Block needs a different drill; nothing is destroyed";
        return;
      }
      var drops = Block.getDroppedStacks(block, w, target, null, null, drill);
      Inventory output = null;
      for (Direction d : Direction.values()) {
        var candidate = NativeInventories.at(w, pos.offset(d));
        if (candidate != null && NativeInventories.fits(candidate, drops)) {
          output = candidate;
          break;
        }
      }
      if (output == null) {
        status = "Output storage is missing or full";
        return;
      }
      int energyBefore = energy;
      var fuelBefore = new ArrayList<ItemStack>();
      for (ItemStack stack : fuel) fuelBefore.add(stack.copy());
      if (energy < 200) {
        int slot = -1, value = 0;
        var fuels = AbstractFurnaceBlockEntity.createFuelTimeMap();
        for (int s = 0; s < fuel.size(); s++)
          if (NativeInventories.ordinary(fuel.get(s))
              && (value = fuels.getOrDefault(fuel.get(s).getItem(), 0)) > 0) {
            slot = s;
            break;
          }
        if (slot < 0) {
          status = "Supply furnace fuel";
          return;
        }
        Item item = fuel.get(slot).getItem();
        fuel.get(slot).decrement(1);
        if (item.hasRecipeRemainder())
          NativeInventories.add(this, List.of(new ItemStack(item.getRecipeRemainder())));
        energy += value;
      }
      if (!w.setBlockState(target, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL)) {
        energy = energyBefore;
        for (int f = 0; f < fuel.size(); f++) fuel.set(f, fuelBefore.get(f));
        status = "The block resisted excavation";
        return;
      }
      if (!NativeInventories.add(output, drops)) {
        Block.dropStacks(block, w, target, null, null, drill);
        status = "Output changed during excavation; drops left at work face";
      }
      energy -= 200;
      cursor++;
      status = "Mining layer Y " + y + " · fuel " + (energy / 200) + " blocks";
      return;
    }
    status = "Advancing over empty cells";
  }

  private void pump(ServerWorld w, Direction facing) {
    var activePacket = PumpPackets.describe(w, pos);
    if (activePacket != null) {
      status = activePacket;
      return;
    }
    if (pumpPaused) {
      status = "Paused after return; use pump to resume";
      return;
    }
    BlockPos sourcePos = pos.offset(facing.getOpposite()), front = pos.offset(facing);
    Inventory source = NativeInventories.at(w, sourcePos);
    if (source == null) {
      status = "Place source chest/barrel behind the output arrow";
      return;
    }
    Set<BlockPos> sourceCells = new HashSet<>();
    sourceCells.add(sourcePos);
    var sourceState = w.getBlockState(sourcePos);
    if (sourceState.getBlock() instanceof ChestBlock)
      for (Direction d : Direction.Type.HORIZONTAL) {
        var q = sourcePos.offset(d);
        if (w.isChunkLoaded(q)
            && w.getBlockState(q).getBlock() == sourceState.getBlock()
            && w.getBlockState(q).get(ChestBlock.CHEST_TYPE)
                != net.minecraft.block.enums.ChestType.SINGLE) sourceCells.add(q);
      }
    final BlockPos destinationPos;
    try {
      destinationPos =
          PipeRoutes.destination(
              p -> {
                if (!w.isChunkLoaded(p)) return null;
                BlockState block = w.getBlockState(p);
                if (block.isOf(VillageBlocks.PIPE))
                  return new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, block.get(PipeBlock.AXIS));
                return new PipeRoutes.Cell(
                    NativeInventories.at(w, p) != null
                        ? PipeRoutes.Kind.INVENTORY
                        : PipeRoutes.Kind.BLOCKED,
                    null);
              },
              front,
              facing);
    } catch (IllegalStateException ex) {
      status = ex.getMessage();
      return;
    }
    if (sourceCells.contains(destinationPos) || destinationPos.equals(pos)) {
      status = "Source and output must be separate inventories";
      return;
    }
    Inventory destination = NativeInventories.at(w, destinationPos);
    if (destination == null || destination == source) {
      status = "Destination storage unavailable";
      return;
    }
    PumpPackets.inject(w, pos, facing, source, destination, destinationPos);
    status = PumpPackets.describe(w, pos);
  }

  public static boolean protectedAt(ServerWorld w, BlockPos p) {
    for (NbtElement e : SettlementState.get(w).machineZones) {
      var z = (NbtCompound) e;
      if (p.getX() >= z.getInt("x0")
          && p.getX() <= z.getInt("x1")
          && p.getZ() >= z.getInt("z0")
          && p.getZ() <= z.getInt("z1")
          && p.getY() <= z.getInt("y") + 2) return true;
    }
    return false;
  }

  public static void removeZone(ServerWorld w, BlockPos p) {
    var state = SettlementState.get(w);
    state.machineZones.removeIf(e -> ((NbtCompound) e).getLong("controller") == p.asLong());
    state.markDirty();
  }

  public int size() {
    return getCachedState().isOf(VillageBlocks.PUMP) ? 0 : fuel.size();
  }

  public boolean isEmpty() {
    return fuel.stream().allMatch(ItemStack::isEmpty);
  }

  public ItemStack getStack(int i) {
    return fuel.get(i);
  }

  public ItemStack removeStack(int i, int n) {
    var s = Inventories.splitStack(fuel, i, n);
    markDirty();
    return s;
  }

  public ItemStack removeStack(int i) {
    var s = Inventories.removeStack(fuel, i);
    markDirty();
    return s;
  }

  public void setStack(int i, ItemStack s) {
    fuel.set(i, s);
    markDirty();
  }

  public boolean canPlayerUse(PlayerEntity p) {
    return Inventory.canPlayerUse(this, p);
  }

  public void clear() {
    fuel.clear();
    markDirty();
  }

  public Text getDisplayName() {
    return Text.literal("Quarry fuel · " + status);
  }

  public ScreenHandler createMenu(
      int sync, net.minecraft.entity.player.PlayerInventory inv, PlayerEntity player) {
    return new GenericContainerScreenHandler(ScreenHandlerType.GENERIC_9X1, sync, inv, this, 1);
  }
}

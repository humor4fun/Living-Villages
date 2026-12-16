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
  private final DefaultedList<ItemStack> fuel = DefaultedList.ofSize(18, ItemStack.EMPTY);
  // Existing fuel slots 0–8 retain their saved indices. Slot 9 alone is the
  // reusable upgrade slot; the remaining UI cells are disabled.
  private final DefaultedList<ItemStack> harvest = DefaultedList.ofSize(54, ItemStack.EMPTY);
  private BlockPos outputAt;
  public BlockPos drillAt, previousDrill;
  public BlockState harvestedBlock = Blocks.STONE.getDefaultState();
  public int liftTicks = -1;
  private int workTicks;
  private String workSignature = "";
  public boolean pumpPaused, quarryPaused;
  public static int excavationTicks(int bits) { return 40 - 5 * Math.min(6, Math.max(0, bits)); }
  public int drillBits() { return fuel.get(9).isOf(VillageBlocks.DRILL_BIT) ? fuel.get(9).getCount() : 0; }
  public NbtCompound frameBounds() { return bounds.copy(); }
  @Override public boolean isValid(int slot, ItemStack stack) {
    return slot == 9 ? stack.isOf(VillageBlocks.DRILL_BIT) : slot < 9;
  }
  @Override public net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket toUpdatePacket() {
    return net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket.create(this);
  }
  @Override public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup lookup) { return createNbt(lookup); }
  private void sync(ServerWorld w) { markDirty(); w.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS); }
  public void scatterHarvest(World w) {
    for (ItemStack stack : harvest) if (!stack.isEmpty()) Block.dropStack(w, pos, stack);
    harvest.clear();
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
    nbt.putBoolean("quarryPaused",quarryPaused);
    nbt.putInt("energy", energy);
    nbt.putInt("cursor", cursor);
    nbt.put("bounds", bounds.copy());
    nbt.putString("status", status);
    var cargo = new NbtCompound(); Inventories.writeNbt(cargo, harvest, lookup); nbt.put("quarryHarvest", cargo);
    nbt.putInt("liftTicks", liftTicks);
    if (outputAt != null) nbt.putLong("harvestOutput", outputAt.asLong());
    if (drillAt != null) nbt.putLong("drillAt", drillAt.asLong());
    nbt.put("harvestedBlock", NbtHelper.fromBlockState(harvestedBlock));
  }

  @Override
  protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    super.readNbt(nbt, lookup);
    fuel.clear(); Inventories.readNbt(nbt, fuel, lookup);
    freshExtraction = false;
    strokeUntil = 0;
    pumpPaused = nbt.getBoolean("pumpPaused");
    quarryPaused = nbt.getBoolean("quarryPaused");
    energy = nbt.getInt("energy");
    cursor = nbt.getInt("cursor");
    bounds = nbt.getCompound("bounds");
    status = nbt.getString("status");
    harvest.clear(); Inventories.readNbt(nbt.getCompound("quarryHarvest"), harvest, lookup);
    liftTicks = nbt.contains("liftTicks") ? nbt.getInt("liftTicks") : -1;
    outputAt = nbt.contains("harvestOutput") ? BlockPos.fromLong(nbt.getLong("harvestOutput")) : null;
    previousDrill = drillAt;
    drillAt = nbt.contains("drillAt") ? BlockPos.fromLong(nbt.getLong("drillAt")) : null;
    if (nbt.contains("harvestedBlock")) harvestedBlock = NbtHelper.toBlockState(lookup.getWrapperOrThrow(net.minecraft.registry.RegistryKeys.BLOCK), nbt.getCompound("harvestedBlock"));
    workTicks = 0; workSignature = ""; // Restart never catches up offline work.
  }

  public static void tick(World world, BlockPos pos, BlockState state, MachineBlockEntity machine) {
    if (world instanceof ServerWorld sw) machine.updatePumpPose(sw);
    if (world instanceof ServerWorld w && world.getTime() % 5 == 0 && (!state.isOf(VillageBlocks.PUMP) || world.getTime()%20==0)) {
      try {
        machine.cycle(w);
      } catch (Exception ex) {
        machine.workTicks = 0;
        machine.status = "Waiting: " + ex.getMessage();
      }
      machine.sync(w);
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
    // Harvest custody is native BE inventory, never a visual entity or a second
    // drop roll. On reload deliver only these exact retained ItemStacks.
    if (liftTicks >= 0) {
      if(bounds.isEmpty() || !loadedFrame(w,bounds.getInt("x0"),bounds.getInt("x1"),bounds.getInt("z0"),bounds.getInt("z1"))) { status="Repair and load the saved frame to resume harvest"; return; }
      if (drillAt == null || outputAt == null || !w.isChunkLoaded(drillAt) || !w.isChunkLoaded(outputAt)) { status="Load the work face and pinned output to resume harvest"; return; }
      if (!w.getBlockState(drillAt).isAir()) { status="Work face changed; preserve player edits and retained harvest"; return; }
      liftTicks = Math.min(5, liftTicks + 5);
      var output = NativeInventories.at(w, outputAt);
      if(output == null || !NativeInventories.fits(output, harvest)) { status="Harvest retained: restore pinned output and free capacity"; return; }
      if (!NativeInventories.add(output, harvest)) { status="Harvest retained: output changed"; return; }
      harvest.clear(); liftTicks=-1; outputAt=null; workTicks=0;
      status="Harvest delivered once; bits remain reusable"; return;
    }
    int previousWork = workTicks; workTicks = 0;
    if(quarryPaused) { status="Paused by player; sneak-use empty hand to resume"; return; }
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
      if(drops.size()>harvest.size()) { status="Harvest exceeds native custody capacity"; return; }
      Inventory output = null;
      BlockPos destination = null;
      for (Direction d : Direction.values()) {
        var candidate = NativeInventories.at(w, pos.offset(d));
        if (candidate != null && NativeInventories.fits(candidate, drops)) {
          output = candidate;
          destination = pos.offset(d);
          break;
        }
      }
      if (output == null) {
        status = "Output storage is missing or full";
        return;
      }
      previousDrill = drillAt; drillAt = target;
      String signature = target.asLong()+":"+block.toString()+":"+drillBits();
      int readyTicks = signature.equals(workSignature) ? previousWork + 5 : 5;
      workSignature = signature;
      // Check actual fuel every update, but debit only at a successful harvest.
      var fuelTimes = AbstractFurnaceBlockEntity.createFuelTimeMap();
      boolean supplied = energy >= 200;
      for (int s=0;s<9;s++) if(NativeInventories.ordinary(fuel.get(s)) && fuelTimes.getOrDefault(fuel.get(s).getItem(),0)>0) supplied=true;
      if(!supplied) { status="Supply real furnace fuel in the first row"; return; }
      if(readyTicks < excavationTicks(drillBits()) - 5) {
        workTicks=readyTicks;
        status="Drilling · "+(excavationTicks(drillBits())/20.0)+"s · "+Math.min(6,drillBits())+"/6 effective bits ("+drillBits()+" stored)";
        return;
      }
      int energyBefore = energy;
      var fuelBefore = new ArrayList<ItemStack>();
      for (ItemStack stack : fuel) fuelBefore.add(stack.copy());
      if (energy < 200) {
        int slot = -1, value = 0;
        var fuels = AbstractFurnaceBlockEntity.createFuelTimeMap();
        for (int s = 0; s < 9; s++)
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
        if(item.hasRecipeRemainder() && fuel.get(slot).getCount()!=1) { status="Unstack remainder-bearing fuel before use"; return; }
        fuel.get(slot).decrement(1);
        if (item.hasRecipeRemainder()) {
          if (!fuel.get(slot).isEmpty()) throw new IllegalStateException("Fuel remainder needs its original empty slot");
          fuel.set(slot,new ItemStack(item.getRecipeRemainder()));
        }
        energy += value;
      }
      if (!w.setBlockState(target, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL)) {
        energy = energyBefore;
        for (int f = 0; f < fuel.size(); f++) fuel.set(f, fuelBefore.get(f));
        status = "The block resisted excavation";
        return;
      }
      // The one native loot roll enters controller custody after the successful
      // removal. Delivery occurs after the cosmetic lift, with no world drops.
      harvest.clear();
      for(int n=0;n<drops.size();n++) harvest.set(n,drops.get(n).copy());
      harvestedBlock=block; outputAt=destination; liftTicks=0;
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

  public BlockPos harvestOutput() { return outputAt; }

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
    return Text.literal("Quarry · Drill Bits ≤6");
  }

  public ScreenHandler createMenu(
      int sync, net.minecraft.entity.player.PlayerInventory inv, PlayerEntity player) {
    return new QuarryScreenHandler(sync, inv, this);
  }
}

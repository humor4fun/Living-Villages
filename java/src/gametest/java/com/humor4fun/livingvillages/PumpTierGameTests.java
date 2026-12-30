package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.*;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

public class PumpTierGameTests implements FabricGameTest {
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pump_tiers")
  public void allEightRecipesCraftExactlyOneTierWithNoFreePriorPumpRemainders(TestContext c) {
    var w=c.getWorld();
    Item[] materials={Items.IRON_INGOT,Items.IRON_INGOT,Items.IRON_BLOCK,Items.GOLD_INGOT,Items.GOLD_BLOCK,Items.DIAMOND,Items.DIAMOND_BLOCK};
    for(int tier=1;tier<=8;tier++) {
      var grid=new ArrayList<ItemStack>(); for(int i=0;i<9;i++)grid.add(ItemStack.EMPTY);
      if(tier==1) {
        for(int slot:new int[]{0,2,3,5,6,8})grid.set(slot,new ItemStack(Items.IRON_INGOT));
        grid.set(1,new ItemStack(Items.REDSTONE)); grid.set(7,new ItemStack(Items.REDSTONE));grid.set(4,new ItemStack(Items.PISTON));
      } else if(tier==8) {
        for(int slot:new int[]{0,1,3,4})grid.set(slot,new ItemStack(VillageBlocks.PUMPS[6]));
      } else {
        for(int slot=0;slot<9;slot++)grid.set(slot,new ItemStack(slot==4?VillageBlocks.PUMPS[tier-2].asItem():tier%2==0&&slot%2==1?Items.REDSTONE:materials[tier-1]));
      }
      var input=CraftingRecipeInput.create(3,3,grid);
      var recipe=w.getRecipeManager().getFirstMatch(RecipeType.CRAFTING,input,w).orElseThrow();
      var result=recipe.value().craft(input,w.getRegistryManager());
      c.assertTrue(result.isOf(VillageBlocks.PUMPS[tier-1].asItem())&&result.getCount()==1,"Exact tier "+tier+" output");
      c.assertTrue(recipe.value().getRemainder(input).stream().allMatch(ItemStack::isEmpty),"No prior pumps refunded");
      // Omitting any occupied slot must refuse the upgrade (especially each of four tier7s).
      for(int slot=0;slot<9;slot++)if(!grid.get(slot).isEmpty()) {
        var incomplete=new ArrayList<>(grid);incomplete.set(slot,ItemStack.EMPTY);
        c.assertTrue(!recipe.value().matches(CraftingRecipeInput.create(3,3,incomplete),w),"No missing ingredient accepted at tier "+tier+" slot "+slot);
      }
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pump_tiers")
  public void nativeTickTravelPinnedTierReloadWaitMergeAndReturnConserveComponents(TestContext c) {
    var w=c.getWorld();var pump=c.getAbsolutePos(new BlockPos(3,4,3));var source=pump.west();var end=pump.east(4);
    int[] speeds={1,2,3,5,6,8,10,15};
    for(int tier=1;tier<=8;tier++) {
      w.setBlockState(source,Blocks.BARREL.getDefaultState());w.setBlockState(end,Blocks.BARREL.getDefaultState());
      for(int i=1;i<4;i++)w.setBlockState(pump.east(i),VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS,Direction.Axis.X));
      w.setBlockState(pump,VillageBlocks.PUMPS[tier-1].getDefaultState().with(MachineBlock.FACING,Direction.EAST));
      var from=NativeInventories.at(w,source);var to=NativeInventories.at(w,end);from.clear();to.clear();
      var item=new ItemStack(Items.GOLD_INGOT,4);item.set(DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Tier heirloom"));
      var opaque=new NbtCompound();opaque.putIntArray("foreign",new int[]{4,8,15});item.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));item.set(DataComponentTypes.MAX_STACK_SIZE,16);
      from.setStack(0,item.copy());to.setStack(7,item.copyWithCount(15));
      ((MachineBlockEntity)w.getBlockEntity(pump)).cycle(w);PumpPackets.flushCompleted(w);
      var p=PumpPackets.carrier(w,pump);c.assertEquals(from.getStack(0).getCount(),3,"Always exactly one native item extracted");
      p.tick();c.assertEquals(p.distanceUnits,speeds[tier-1],"One production entity tick uses tier speed");
      var r=record(w,pump);
      c.assertEquals(r.getInt("pumpTier"),tier,"Captured tier saved in authoritative WAL");
      // Force a journal checkpoint/load and a replacement projection from exact retained authority.
      PacketJournal.checkpoint(w);p.discard();var reloaded=PumpPackets.carrier(w,pump);
      c.assertEquals(reloaded.distanceUnits,speeds[tier-1],"Fractional progress survives projection reload");
      c.assertTrue(ItemStack.areEqual(reloaded.item,item.copyWithCount(1)),"Opaque native payload survives");
      w.setBlockState(pump.east(2),Blocks.AIR.getDefaultState());
      for(int tick=0;tick<20;tick++)reloaded.tick();
      c.assertEquals(reloaded.distanceUnits,speeds[tier-1],"Broken route waits without accruing distance");
      w.setBlockState(pump.east(2),VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS,Direction.Axis.X));
      int newTier=tier==8?1:8;
      w.setBlockState(pump,VillageBlocks.PUMPS[newTier-1].getDefaultState().with(MachineBlock.FACING,Direction.NORTH));
      reloaded.tick();c.assertEquals(reloaded.distanceUnits,speeds[tier-1],"Saved arrow required after controller change");
      w.setBlockState(pump,w.getBlockState(pump).with(MachineBlock.FACING,Direction.EAST));
      for(int tick=2;tick<=Math.min(20,80/speeds[tier-1]);tick++) {
        reloaded.tick();c.assertEquals(reloaded.distanceUnits,tick*speeds[tier-1],"Every native tick retains original speed");
        c.assertTrue(Math.abs(reloaded.getX()-(pump.getX()+.5+tick*speeds[tier-1]/20.0))<.000001,"Measured native carrier position");
        c.assertEquals(reloaded.item.getCount(),1,"Speed never batches items");
      }
      for(int tick=0;tick<100&&PumpPackets.describe(w,pump)!=null;tick++){reloaded.tick();PumpPackets.flushCompleted(w);}
      c.assertTrue(PumpPackets.describe(w,pump)==null,"Native delivery completes");
      c.assertTrue(ItemStack.areEqual(to.getStack(7),item.copyWithCount(16)),"Compatible native destination merges before empty slots");c.assertTrue(to.getStack(0).isEmpty(),"Empty slot not preferred");
      to.clear();((MachineBlockEntity)w.getBlockEntity(pump)).cycle(w);PumpPackets.flushCompleted(w);var returning=PumpPackets.carrier(w,pump);
      c.assertEquals(returning.tier,newTier,"Next item adopts new tier");returning.tick();PumpPackets.requestReturn(w,pump);
      for(int tick=0;tick<100&&PumpPackets.describe(w,pump)!=null;tick++){returning.tick();PumpPackets.flushCompleted(w);}
      c.assertTrue(ItemStack.areEqual(from.getStack(0),item.copyWithCount(3)),"Return conserves all source items and metadata");c.assertTrue(to.isEmpty(),"Return never credits output");
      c.assertTrue(((MachineBlockEntity)w.getBlockEntity(pump)).pumpPaused,"Return pauses before another extraction");
      w.setBlockState(pump,Blocks.AIR.getDefaultState());
    }
    // Exercise a vertical S with the same native inventory and durable receipt path.
    var offset = pump.east(2).up(2);
    var bridge = pump.east().up();
    var pipe = VillageBlocks.PIPE.getDefaultState();
    var lower = pipe.with(PipeBlock.BEND, PipeBlock.ELBOWS.indexOf(
        java.util.List.of(Direction.UP, Direction.WEST)) + 1);
    var upper = pipe.with(PipeBlock.BEND, PipeBlock.ELBOWS.indexOf(
        java.util.List.of(Direction.DOWN, Direction.EAST)) + 1);
    c.assertTrue(PipeBlock.ports(lower).containsAll(java.util.List.of(Direction.WEST, Direction.UP))
        && PipeBlock.ports(upper).containsAll(java.util.List.of(Direction.DOWN, Direction.EAST)),
        "Offset accepts the eastbound item, lifts it, and exits east");
    w.setBlockState(pump.east(), lower);
    w.setBlockState(bridge, pipe.with(PipeBlock.AXIS, Direction.Axis.Y));
    w.setBlockState(pump.east().up(2), upper);
    w.setBlockState(offset, Blocks.BARREL.getDefaultState());
    var from = NativeInventories.at(w, source);
    var output = NativeInventories.at(w, offset);
    var blade = new ItemStack(Items.DIAMOND_SWORD);
    blade.setDamage(41);
    for (boolean back : new boolean[] {false, true}) {
      w.setBlockState(pump, VillageBlocks.PUMPS[3].getDefaultState().with(MachineBlock.FACING, Direction.EAST));
      from.clear(); output.clear(); from.setStack(0, blade.copy());
      var controller = (MachineBlockEntity) w.getBlockEntity(pump);
      for (int i = 0; i < output.size(); i++) output.setStack(i, new ItemStack(Items.DIRT, 64));
      // Direct cycles expose the refusal that the scheduled tick reports as waiting.
      VillageGameTests.expectEmptyOrFullInjectionRefusal(c, () -> controller.cycle(w));
      c.assertTrue(PumpPackets.describe(w, pump) == null, "Full storage creates no custody record");
      c.assertTrue(ItemStack.areEqual(from.getStack(0), blade), "Full storage prevents debit");
      output.clear();
      controller.cycle(w);
      PumpPackets.flushCompleted(w);
      var cargo = PumpPackets.carrier(w, pump);
      for (int n = 0; n < 5; n++) cargo.tick();
      c.assertEquals(cargo.distanceUnits, 25, "Five ticks reach the first turn");
      c.assertTrue(cargo.getPos().squaredDistanceTo(Vec3d.ofCenter(pump.east()).add(0,.25,0)) < .000001,
          "Projection follows the rising segment");
      PacketJournal.checkpoint(w);
      cargo.discard();
      var restored = PumpPackets.carrier(w, pump);
      c.assertEquals(restored.distanceUnits, 25, "Reload preserves the fractional turn");
      if (back) PumpPackets.requestReturn(w, pump);
      w.setBlockState(bridge, Blocks.AIR.getDefaultState());
      restored.tick();
      c.assertEquals(restored.distanceUnits, 25, "Broken bridge pauses both directions");
      w.setBlockState(pump.east(), lower);
      w.setBlockState(pump.east().up(2), upper);
      w.setBlockState(bridge, pipe.with(PipeBlock.AXIS, Direction.Axis.Y));
      for (int tick = 0; tick < 100 && PumpPackets.describe(w, pump) != null; tick++) {
        restored.tick();
        PumpPackets.flushCompleted(w);
      }
      c.assertTrue(ItemStack.areEqual((back ? from : output).getStack(0), blade)
          && (back ? output : from).isEmpty(), "One exact native owner after offset traversal");
      w.setBlockState(pump, Blocks.AIR.getDefaultState());
    }
    c.complete();
  }
  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "pump_tiers")
  public void freshLiveProjectionMatchesCapturedWalBeforeFirstTickAcrossTierSwitchAndReload(TestContext c) {
    var w = c.getWorld();
    var pump = c.getAbsolutePos(new BlockPos(3, 4, 3));
    var source = pump.west(); var end = pump.east(2);
    for (int tier = 1; tier <= 8; tier++) {
      w.setBlockState(source, Blocks.BARREL.getDefaultState());
      w.setBlockState(end, Blocks.BARREL.getDefaultState());
      w.setBlockState(pump.east(), VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
      w.setBlockState(pump, VillageBlocks.PUMPS[tier - 1].getDefaultState().with(MachineBlock.FACING, Direction.EAST));
      var from = NativeInventories.at(w, source); var to = NativeInventories.at(w, end);
      from.clear(); to.clear();
      var item = new ItemStack(Items.GOLD_INGOT, 3);
      item.set(DataComponentTypes.CUSTOM_NAME, net.minecraft.text.Text.literal("Fresh projection tier " + tier));
      var opaque = new NbtCompound(); opaque.putIntArray("foreign:projection", new int[] {tier, 4, 8, 15});
      item.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(opaque));
      item.set(DataComponentTypes.MAX_STACK_SIZE, 16);
      item.set(DataComponentTypes.LORE, new net.minecraft.component.type.LoreComponent(List.of(net.minecraft.text.Text.literal("Retain native custody"))));
      from.setStack(0, item.copy());
      ((MachineBlockEntity) w.getBlockEntity(pump)).cycle(w);
      // Inspect the actual spawned object immediately: no tick, receipt flush,
      // lookup hydration or caller-provided tier may repair this initial view.
      var p = assertFreshProjection(c, pump, item, tier);
      c.assertTrue(ItemStack.areEqual(from.getStack(0), item.copyWithCount(2)) && to.isEmpty(), "One native debit before any movement or public credit");
      var packetId = record(w, pump).getUuid("packet");
      int nextTier = tier == 8 ? 1 : tier + 1;
      w.setBlockState(pump, VillageBlocks.PUMPS[nextTier - 1].getDefaultState().with(MachineBlock.FACING, Direction.NORTH));
      c.assertTrue(PumpPackets.carrier(w, pump) == p && p.tier == tier && p.direction == Direction.EAST,
          "Existing live lookup retains captured tier/facing despite controller changes");
      // V2 entity NBT intentionally owns no payload; WAL remains authoritative.
      var saved = new NbtCompound(); p.writeCustomDataToNbt(saved);
      c.assertEquals(saved.getInt("pumpTier"), tier, "Immediate entity serialization has the captured tier");
      c.assertTrue(saved.getList("Items", 10).isEmpty(), "V2 entity serialization cannot create a second payload owner");
      p.discard();
      var reloaded = PumpPackets.carrier(w, pump);
      c.assertTrue(reloaded != p && reloaded.getUuid().equals(record(w, pump).getUuid("carrier")), "Reload replaces only the projection lease");
      c.assertTrue(packetId.equals(record(w, pump).getUuid("packet")), "Stable native packet identity survives projection reload");
      c.assertTrue(assertFreshProjection(c, pump, item, tier) == reloaded, "Reload immediately agrees with captured WAL, never the new controller tier");
      c.assertTrue(ItemStack.areEqual(from.getStack(0), item.copyWithCount(2)), "Reload never debits the source again");
      w.setBlockState(pump, w.getBlockState(pump).with(MachineBlock.FACING, Direction.EAST));
      PumpPackets.flushCompleted(w);
      for (int tick = 0; tick < 50 && !reloaded.phase.equals("arrival"); tick++) PumpPackets.step(w, reloaded);
      c.assertTrue(reloaded.phase.equals("arrival"), "First captured packet reaches private admission");
      PumpPackets.flushCompleted(w);
      c.assertTrue(PumpPackets.describe(w, pump) == null && ItemStack.areEqual(to.getStack(0), item.copyWithCount(1)), "First item delivers once with exact native components");
      var delivered = to.removeStack(0); to.markDirty();
      ((MachineBlockEntity) w.getBlockEntity(pump)).cycle(w);
      var next = assertFreshProjection(c, pump, item, nextTier);
      c.assertTrue(ItemStack.areEqual(from.getStack(0), item.copyWithCount(1)), "New capture consumes one more actual item");
      PumpPackets.flushCompleted(w); PumpPackets.step(w, next);
      PumpPackets.requestReturn(w, pump);
      for (int tick = 0; tick < 4 && !next.phase.equals("arrival"); tick++) PumpPackets.step(w, next);
      c.assertTrue(next.phase.equals("arrival"), "Fresh next-tier custody can return normally");
      PumpPackets.flushCompleted(w);
      c.assertTrue(PumpPackets.describe(w, pump) == null && ItemStack.areEqual(from.getStack(0), item.copyWithCount(2)) && ItemStack.areEqual(delivered, item.copyWithCount(1)) && from.getStack(0).getCount() + delivered.getCount() == 3 && to.isEmpty(),
          "Two retained source items plus one delivered item conserve original three; return does not credit output");
      c.assertTrue(((MachineBlockEntity) w.getBlockEntity(pump)).pumpPaused, "Return pauses before another extraction");
      w.setBlockState(pump, Blocks.AIR.getDefaultState());
    }
    c.complete();
  }

  private static PumpPacketEntity assertFreshProjection(TestContext c, BlockPos pump, ItemStack original, int tier) {
    var w = c.getWorld(); var r = record(w, pump);
    var entity = w.getEntity(r.getUuid("carrier"));
    c.assertTrue(entity instanceof PumpPacketEntity, "Fresh projection must already be spawned, not manufactured by a read");
    var p = (PumpPacketEntity) entity;
    c.assertEquals(r.getInt("pumpTier"), tier, "Expected tier is captured authoritatively");
    c.assertEquals(p.tier, r.getInt("pumpTier"), "Live fresh tier matches WAL before first tick");
    c.assertTrue(p.journalVersion == 2 && p.phase.equals(r.getString("phase")) && p.phase.equals("extract") && p.status.equals(r.getString("status")),
        "Fresh phase/status agree with unproved extraction, without early transit");
    c.assertTrue(p.progress == r.getInt("progress") && p.distanceUnits == r.getInt("distanceUnits") && p.distanceUnits == 0,
        "Fresh progress stands at the captured WAL origin");
    c.assertTrue(p.controller.equals(pump) && p.destination.equals(pump.east(2)) && p.direction == Direction.EAST && !p.returning,
        "Fresh pinned route/facing and return state match capture");
    c.assertTrue(p.getPos().squaredDistanceTo(Vec3d.ofCenter(pump)) < 1e-12 && p.item.getCount() == 1 && ItemStack.areEqual(p.item, original.copyWithCount(1)),
        "Fresh native position and exact one-item named/opaque payload are initialized before exposure");
    return p;
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "pump_tiers_elapsed", tickLimit = 600)
  public void automaticProductionTravelMeasuresAllEightRatesAcrossElapsedWorldTicks(TestContext c) {
    var w = c.getWorld();
    var origin = c.getAbsolutePos(new BlockPos(3, 5, 3)).east(130000);
    int[] expectedSpeeds = {1, 2, 3, 5, 6, 8, 10, 15};
    var lanes = new ArrayList<ElapsedLane>();
    var forcedBefore = new LinkedHashMap<ChunkPos, Boolean>();
    // A 64-block route leaves even tier 8 in transit after 40 measured ticks,
    // a 20-tick route wait and another 20 measured ticks (at most 46 blocks).
    for (int tier = 1; tier <= 8; tier++) {
      var pump = origin.south((tier - 1) * 3);
      lanes.add(new ElapsedLane(pump, tier, expectedSpeeds[tier - 1]));
      for (int cell = -1; cell <= 64; cell++) {
        var center = new ChunkPos(pump.east(cell));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
          var chunk = new ChunkPos(center.x + dx, center.z + dz);
          forcedBefore.putIfAbsent(chunk, w.getForcedChunks().contains(chunk.toLong()));
        }
      }
    }
    boolean[] finished = {false}, supplied = {false};
    long[] lastWorldTick = {Long.MIN_VALUE};
    var acquired = new LinkedHashSet<ChunkPos>();
    Runnable releaseTickets = () -> acquired.forEach(pos -> w.setChunkForced(pos.x, pos.z, false));
    try {
      NativeTestChunkBootstrap.acquireRoots(w, forcedBefore, acquired);
      NativeTestChunkBootstrap.settleSupport(c, forcedBefore.keySet());
      for (var lane : lanes) {
        w.getChunk(lane.pump); w.getChunk(lane.pump.east(64));
        w.setBlockState(lane.pump.west(), Blocks.BARREL.getDefaultState());
        w.setBlockState(lane.pump.east(64), Blocks.BARREL.getDefaultState());
        for (int cell = 1; cell < 64; cell++)
          w.setBlockState(lane.pump.east(cell), VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
        w.setBlockState(lane.pump, VillageBlocks.PUMPS[lane.tier - 1].getDefaultState().with(MachineBlock.FACING, Direction.EAST));
        lane.input = new ItemStack(Items.GOLD_INGOT, 2);
        lane.input.set(DataComponentTypes.CUSTOM_NAME, net.minecraft.text.Text.literal("Elapsed tier " + lane.tier));
        var data = new NbtCompound(); data.putIntArray("foreign:elapsed", new int[] {lane.tier, 4, 8, 15});
        lane.input.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(data));
        lane.input.set(DataComponentTypes.MAX_STACK_SIZE, 16);
        lane.expected = lane.input.copyWithCount(1);
        lane.from = NativeInventories.at(w, lane.pump.west());
        lane.to = NativeInventories.at(w, lane.pump.east(64));
        lane.from.clear(); lane.to.clear();
        lane.to.setStack(7, lane.input.copyWithCount(15));
      }
      // Register the entire callback map at entry. Observers never register more
      // callbacks, manually tick anything, move a carrier, or flush its receipt.
      for (int sample = 1; sample <= 560; sample++) {
        final int deadline = sample;
        c.runAtTick(sample, () -> {
          if (finished[0]) return;
          try {
            long now = w.getTime();
            if (lastWorldTick[0] != Long.MIN_VALUE)
              c.assertTrue(now - lastWorldTick[0] == 1, "Observers must run once per elapsed world tick");
            lastWorldTick[0] = now;
            if (!supplied[0]) {
              boolean ticking = forcedBefore.keySet().stream().allMatch(pos ->
                  w.shouldTickEntity(pos.getStartPos()) && w.getChunkManager().isTickingFutureReady(pos.toLong()));
              c.assertTrue(deadline < 120, "Forced route chunks must become entity-ticking before the bounded startup deadline");
              if (!ticking) return;
              // Only real supplies are placed here. The normal block-entity
              // ticker must discover them, extract, spawn and prove its receipt.
              for (var lane : lanes) { lane.from.setStack(0, lane.input); lane.from.markDirty(); }
              supplied[0] = true;
              return;
            }
            for (var lane : lanes) lane.observe(c, now);
            if (lanes.stream().allMatch(lane -> lane.done)) {
              finished[0] = true; releaseTickets.run(); c.complete();
            } else c.assertTrue(deadline < 560, "Automatic travel/return timed out: " + lanes.stream().map(ElapsedLane::diagnostic).toList());
          } catch (RuntimeException | Error failure) {
            finished[0] = true; releaseTickets.run(); throw failure;
          }
        });
      }
    } catch (RuntimeException | Error failure) {
      finished[0] = true; releaseTickets.run(); throw failure;
    }
  }

  private static final class ElapsedLane {
    final BlockPos pump;
    final int tier, speed;
    net.minecraft.inventory.Inventory from, to;
    ItemStack input, expected;
    PumpPacketEntity carrier;
    String phase = "awaiting automatic extraction";
    long started, boundary;
    int startUnits, boundaryUnits;
    Vec3d startPosition, boundaryPosition;
    boolean done;

    ElapsedLane(BlockPos pump, int tier, int speed) { this.pump = pump; this.tier = tier; this.speed = speed; }

    void observe(TestContext c, long now) {
      if (done) return;
      var w = c.getWorld();
      NbtCompound r = null;
      for (var value : SettlementState.get(w).pumpPackets) {
        var candidate = PumpPackets.requireRecord(w, value);
        if (candidate.getLong("controller") == pump.asLong()) r = candidate;
      }
      c.assertTrue(NativeInventories.at(w, pump.west()) == from && NativeInventories.at(w, pump.east(64)) == to,
          "Observe the same real native endpoint inventories, tier " + tier);
      c.assertTrue(ItemStack.areEqual(to.getStack(7), expected.copyWithCount(15)) && to.getStack(0).isEmpty(),
          "Travel and return never credit the distant output, tier " + tier);
      if (r == null) {
        if (phase.equals("returning")) {
          c.assertTrue(ItemStack.areEqual(from.getStack(0), expected.copyWithCount(2)), "Automatic return conserves named opaque native supplies");
          c.assertTrue(carrier.isRemoved() && w.getBlockEntity(pump) instanceof MachineBlockEntity machine && machine.pumpPaused,
              "Normal receipt retirement removes the carrier and pauses before reinjection");
          done = true; return;
        }
        c.assertTrue(carrier == null && from.getStack(0) == input && input.getCount() == 2,
            "Before automatic extraction, the original native source object still owns both items");
        return;
      }
      c.assertTrue(r.getInt("pumpTier") == tier, "Automatic injection captures the installed tier");
      var tracked = w.getEntity(r.getUuid("carrier"));
      if (!(tracked instanceof PumpPacketEntity)) {
        c.assertTrue(carrier == null && r.getInt("distanceUnits") == 0, "Only initial native registration may still be standing");
        return;
      }
      var p = (PumpPacketEntity) tracked;
      c.assertTrue(w.shouldTickEntity(p.getBlockPos()), "Measured native carrier must actually be entity-ticking");
      if (carrier != null) c.assertTrue(p == carrier, "Same live native entity object/UUID throughout elapsed travel");
      c.assertTrue(p.item.getCount() == 1 && ItemStack.areEqual(p.item, expected), "Every observed native packet retains exactly one named component-identical item");
      c.assertTrue(from.getStack(0) == input && input.getCount() == 1, "One automatic debit leaves the original native source object and one item");
      if (carrier == null) {
        // Extraction and receipt proof may share an end-world tick. Do not
        // assume a callback can see that transient phase, or time travel from it.
        if (r.getString("phase").equals("extract")) {
          c.assertTrue(r.getInt("distanceUnits") == 0 && p.distanceUnits == 0,
              "Unproved extraction stands still; receipt delay is not transit time");
          return;
        }
        if (!p.phase.equals("transit") || p.distanceUnits == 0) return;
        c.assertTrue(r.getString("phase").equals("transit") && r.getString("intent").isEmpty(), "Begin only at proved, automatically ticking transit");
        c.assertTrue(p.distanceUnits <= speed * 2, "Observe transit promptly, before a quantized cell jump could masquerade as tick movement");
        carrier = p; started = now; startUnits = p.distanceUnits; startPosition = p.getPos(); phase = "measuring";
      }
      c.assertTrue(p.distanceUnits == r.getInt("distanceUnits"), "Live progress agrees with authoritative native WAL");
      if (phase.equals("measuring")) {
        long elapsed = now - started;
        assertDisplacement(c, p, startUnits, startPosition, elapsed, false);
        if (elapsed == 40) {
          LivingVillages.LOGGER.info("Pump tier {} elapsed measurement: world ticks {}..{} ({} ticks), units {}..{}, x {}..{}, measured {} blocks/s, count {}, carrier {}",
              tier, started, now, elapsed, startUnits, p.distanceUnits, startPosition.x, p.getX(),
              (p.getX() - startPosition.x) * 20.0 / elapsed, p.item.getCount(), p.getUuid());
          boundary = now; boundaryUnits = p.distanceUnits; boundaryPosition = p.getPos(); phase = "waiting";
          w.setBlockState(pump.east(2), Blocks.AIR.getDefaultState());
        }
      } else if (phase.equals("waiting")) {
        c.assertTrue(p.status.startsWith("Waiting:"), "Normal production route guard reports the broken pipe");
        c.assertTrue(p.distanceUnits == boundaryUnits && p.getPos().squaredDistanceTo(boundaryPosition) < 1e-12,
            "Twenty actual blocked world ticks retain standing position without catch-up");
        if (now - boundary == 20) {
          w.setBlockState(pump.east(2), VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
          boundary = now; phase = "resumed";
        }
      } else if (phase.equals("resumed")) {
        long elapsed = now - boundary;
        assertDisplacement(c, p, boundaryUnits, boundaryPosition, elapsed, false);
        if (elapsed == 20) {
          c.assertTrue(p.phase.equals("transit"), "Return control acts on ordinary live transit");
          PumpPackets.requestReturn(w, pump); // Player control, never a movement/tick bypass.
          c.assertTrue(record(w, pump).getBoolean("returning"), "Production return request accepted");
          boundary = now; boundaryUnits = p.distanceUnits; boundaryPosition = p.getPos(); phase = "returning";
        }
      } else if (phase.equals("returning")) {
        assertDisplacement(c, p, boundaryUnits, boundaryPosition, now - boundary, true);
      }
    }

    void assertDisplacement(TestContext c, PumpPacketEntity p, int units, Vec3d position, long elapsed, boolean returning) {
      long expectedUnits = returning ? Math.max(0, units - elapsed * speed) : units + elapsed * speed;
      double displacement = (expectedUnits - units) / 20.0;
      c.assertTrue(p.distanceUnits == expectedUnits, "Tier " + tier + " actual world delta " + elapsed + " requires " + speed + " blocks/second; got " + p.distanceUnits + " expected " + expectedUnits);
      c.assertTrue(Math.abs(p.getX() - position.x - displacement) < 1e-6 && Math.abs(p.getY() - position.y) < 1e-6 && Math.abs(p.getZ() - position.z) < 1e-6,
          "Measure native world position on every elapsed tick, including fractional/quantized movement");
    }

    String diagnostic() { return "tier=" + tier + " phase=" + phase + " done=" + done; }
  }
  private static NbtCompound record(net.minecraft.server.world.ServerWorld w,BlockPos pump) {
    for(var e:SettlementState.get(w).pumpPackets)if(((NbtCompound)e).getLong("controller")==pump.asLong())return (NbtCompound)e;
    throw new AssertionError("Missing native tier packet record");
  }
}

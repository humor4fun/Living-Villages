package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

public class LumberjackGameTests implements FabricGameTest {
  private record Crew(WorkerEntity worker, JsonObject town, BlockPos base, BlockPos barrel) {}

  private static BlockPos site(TestContext context, int offset) {
    // The planting fixture must see native UUID lookup, not just synchronous
    // access to a FULL chunk. Compute the remote address before requesting it.
    var anchor = context.getAbsolutePos(new BlockPos(1, 3, 1)).east(70000 + (460 + offset) * 64);
    return new ChunkPos(anchor).getStartPos().withY(anchor.getY()).add(6, 0, 6);
  }

  private static Crew grove(TestContext context, int offset) {
    var w = context.getWorld();
    var base = FarmerGameTests.site(context, 460 + offset);
    if (!base.equals(site(context, offset)))
      throw new AssertionError("The prepared timber stand must match the acquired chunk");
    var barrel = base.east(4);
    for (int x = -3; x <= 3; x++)
      for (int z = -3; z <= 3; z++) {
        var p = base.add(x, 0, z);
        w.setBlockState(p.down(), Blocks.DIRT.getDefaultState());
        for (int y = 0; y < 10; y++) w.setBlockState(p.up(y), Blocks.AIR.getDefaultState());
        if (Math.abs(x) <= 2 && Math.abs(z) <= 2)
          for (int y = 2; y <= 4; y++)
            w.setBlockState(p.up(y), Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, false));
      }
    for (int y = 0; y < 4; y++) w.setBlockState(base.up(y), Blocks.OAK_LOG.getDefaultState());
    w.setBlockState(barrel.down(), Blocks.DIRT.getDefaultState());
    w.setBlockState(barrel, Blocks.BARREL.getDefaultState());
    var bed = base.east(5);
    w.setBlockState(bed.down(), Blocks.DIRT.getDefaultState());
    w.setBlockState(bed, Blocks.BLUE_BED.getDefaultState());
    var worker = VillageEntities.WORKER.create(w);
    worker.role("lumberjack");
    worker.refreshPositionAndAngles(base.getX() - .5, base.getY(), base.getZ() + .5, 0, 0);
    context.assertTrue(w.spawnEntity(worker), "Native Lumberjack spawn refused");
    worker.work.putLong("store", barrel.asLong());
    var town = new JsonObject();
    town.addProperty("id", UUID.randomUUID().toString());
    town.addProperty("x", base.getX());
    town.addProperty("y", base.getY());
    town.addProperty("z", base.getZ());
    town.add("completed", new JsonArray());
    var residents = new JsonArray();
    var member = new JsonObject();
    member.addProperty("uuid", worker.getUuidAsString());
    member.addProperty("bed", bed.asLong());
    residents.add(member);
    town.add("residents", residents);
    return new Crew(worker, town, base, barrel);
  }

  private static void refuses(Runnable action) {
    try {
      action.run();
      throw new AssertionError("Expected timber hold");
    } catch (IllegalArgumentException expected) {
      // Verify both sides of the failed action in the calling test.
    }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="timber-production",tickLimit=200)
  public void timberNativeLootWearOverlapDeliveryAndReplant(TestContext c) {
    var world = c.getWorld();
    var chunk = new ChunkPos(site(c, 0));
    var prior = Map.of(chunk, world.getForcedChunks().contains(chunk.toLong()));
    var acquired = new HashSet<ChunkPos>();
    var callback = new AtomicReference<Runnable>();
    c.runAtEveryTick(() -> {
      var step = callback.get();
      if (step != null) step.run();
    });
    var crew = new AtomicReference<Crew>();
    Runnable release = () -> {
      callback.set(null);
      try {
        if (crew.get() != null) crew.get().worker().discard();
      } finally {
        acquired.forEach(pos -> world.setChunkForced(pos.x, pos.z, false));
        acquired.clear();
      }
    };
    try {
      NativeTestChunkBootstrap.acquireRoots(world, prior, acquired);
      NativeTestChunkBootstrap.settleSupport(c, prior.keySet());
      callback.set(() -> {
        try {
          c.assertTrue(c.getTick() < 160, "Timed out waiting for the tracked Lumberjack UUID");
          if (!world.shouldTickEntity(chunk.getStartPos())
              || !world.getChunkManager().isTickingFutureReady(chunk.toLong())) return;
          if (crew.get() == null) {
            crew.set(grove(c, 0));
            return;
          }
          var staff = crew.get().worker();
          if (world.getEntity(staff.getUuid()) != staff) return;
          c.assertTrue(staff.isAlive(), "The registered Lumberjack must be alive");
          exerciseTimber(c, crew.get());
          release.run();
          c.complete();
        } catch (RuntimeException | Error failure) {
          release.run();
          throw failure;
        }
      });
    } catch (RuntimeException | Error failure) {
      release.run();
      throw failure;
    }
  }

  private static void exerciseTimber(TestContext c, Crew g) {
    var w = c.getWorld();
    var staff = g.worker();
    staff.refreshPositionAndAngles(g.base().getX()-.5, g.base().getY(), g.base().getZ()+.5, 0, 0);
    var target = NativeInventories.at(w, g.barrel());
    WorkerForestry.assign(w, g.town(), staff, g.base());
    var order = staff.work.copy();
    if (staff.work.getLongArray("timberCells").length != 77)
      throw new AssertionError("Whole native survey required");
    refuses(() -> WorkerForestry.cut(w, g.town(), staff));
    var axe = new ItemStack(Items.IRON_AXE);
    staff.pack().setStack(0, axe);
    for (int i=0; i<target.size(); i++) target.setStack(i, new ItemStack(Items.STONE, 64));
    refuses(() -> WorkerForestry.cut(w, g.town(), staff));
    if (!w.getBlockState(g.base().up()).isOf(Blocks.OAK_LOG) || axe.getDamage()!=0)
      throw new AssertionError("Capacity hold consumed tree or tool");
    target.clear();
    for (int i=1; i<staff.pack().size(); i++) staff.pack().setStack(i,new ItemStack(Items.DIRT,64));
    refuses(() -> WorkerForestry.cut(w, g.town(), staff));
    if (staff.pack().getStack(0).getDamage()!=0 || !w.getBlockState(g.base()).isOf(Blocks.OAK_LOG))
      throw new AssertionError("Full pack must hold before the first cut");
    for (int i=1; i<staff.pack().size(); i++) staff.pack().setStack(i, ItemStack.EMPTY);
    staff.work = order.copy();
    WorkerForestry.cut(w, g.town(), staff);
    if (!w.getBlockState(g.base()).isOf(VillageBlocks.STUMPS.get("oak"))
        || NativeInventories.count(staff.pack(), Items.OAK_LOG)!=3
        || staff.pack().getStack(0).getDamage()!=1 || NativeInventories.count(target, Items.OAK_LOG)!=0)
      throw new AssertionError("Tree needs three native logs, one use and a separate haul");
    var overlap = VillageEntities.WORKER.create(w);
    overlap.role("lumberjack");
    overlap.work = order;
    overlap.refreshPositionAndAngles(staff.getX(), staff.getY(), staff.getZ(), 0, 0);
    overlap.pack().setStack(0, new ItemStack(Items.IRON_AXE));
    var other = new JsonObject();
    other.addProperty("uuid", overlap.getUuidAsString());
    other.addProperty("bed", g.base().east(5).asLong());
    g.town().getAsJsonArray("residents").add(other);
    refuses(() -> WorkerForestry.cut(w, g.town(), overlap));
    staff.refreshPositionAndAngles(g.barrel().getX()-.5,g.barrel().getY(),g.barrel().getZ()+.5,0,0);
    for(int n=0;n<=staff.pack().size();n++)WorkerForestry.deliver(w,g.town(),staff);
    if(NativeInventories.count(target,Items.OAK_LOG)!=3 || NativeInventories.count(staff.pack(),Items.OAK_LOG)!=0)
      throw new AssertionError("Carried logs must arrive exactly once");
    if (w.getEntity(staff.getUuid()) != staff || !staff.work.contains("renewRoot")
        || staff.work.getLong("renewRoot") != g.base().asLong()
        || !"oak".equals(staff.work.getString("renewWood")))
      throw new AssertionError("Linked Lumberjack must retain the exact paid oak renewal request");

    // Keep the overlap probe independent. A real housed Arborist obtains
    // one ordinary seed through the same store logistics as a scheduled turn.
    var planter = VillageEntities.WORKER.create(w);
    planter.role("arborist");
    var supply = g.barrel().south(2);
    var bed = supply.east();
    w.setBlockState(supply.west().down(), Blocks.DIRT.getDefaultState());
    w.setBlockState(supply.west(), Blocks.AIR.getDefaultState());
    w.setBlockState(supply.west().up(), Blocks.AIR.getDefaultState());
    w.setBlockState(bed.down(), Blocks.DIRT.getDefaultState());
    w.setBlockState(bed, Blocks.BLUE_BED.getDefaultState());
    w.setBlockState(supply.down(), Blocks.DIRT.getDefaultState());
    w.setBlockState(supply, Blocks.BARREL.getDefaultState());
    planter.work.putLong("store", supply.asLong());
    planter.refreshPositionAndAngles(supply.getX()-.5, supply.getY(), supply.getZ()+.5, 0, 0);
    var member = new JsonObject();
    member.addProperty("uuid", planter.getUuidAsString());
    member.addProperty("bed", bed.asLong());
    g.town().getAsJsonArray("residents").add(member);
    try {
      c.assertTrue(w.spawnEntity(planter) && w.getEntity(planter.getUuid()) == planter,
          "Native Arborist must join the tracked roster");
      var stock = NativeInventories.at(w, supply);
      stock.setStack(0, new ItemStack(Items.OAK_SAPLING, 1));
      if (!WorkerEngine.logistics(w, g.town(), planter)
          || NativeInventories.count(stock, Items.OAK_SAPLING) != 0
          || NativeInventories.count(planter.pack(), Items.OAK_SAPLING) != 1)
        throw new AssertionError("Linked store must supply exactly one real oak sapling");
      var root = g.base();
      planter.refreshPositionAndAngles(root.getX()-.5,root.getY(),root.getZ()+.5,0,0);
      refuses(() -> WorkerForestry.plant(w, g.town(), planter));
      if (!w.getBlockState(root).isOf(VillageBlocks.STUMPS.get("oak"))
          || NativeInventories.count(planter.pack(), Items.OAK_SAPLING) != 1
          || !staff.work.contains("renewRoot"))
        throw new AssertionError("Stump hold lost request or planting stock");
      w.setBlockState(root, Blocks.AIR.getDefaultState());
      var review = new JsonObject();
      review.addProperty("state", "review");
      g.town().add("clearing", review);
      refuses(() -> WorkerForestry.plant(w, g.town(), planter));
      g.town().remove("clearing");
      if (!w.getBlockState(root).isAir() || !staff.work.contains("renewRoot")
          || NativeInventories.count(planter.pack(), Items.OAK_SAPLING) != 1)
        throw new AssertionError("Protected root consumed planting stock or request");
      // A clear site alone must never mint stock or spend another species.
      var slot = NativeInventories.slot(planter.pack(), Items.OAK_SAPLING);
      if (slot < 0) throw new AssertionError("Native oak stack disappeared before planting");
      var paid = planter.pack().removeStack(slot);
      planter.pack().setStack(slot, new ItemStack(Items.BIRCH_SAPLING));
      refuses(() -> WorkerForestry.plant(w, g.town(), planter));
      if (!w.getBlockState(root).isAir() || !staff.work.contains("renewRoot")
          || NativeInventories.count(planter.pack(), Items.BIRCH_SAPLING) != 1)
        throw new AssertionError("Different wood must preserve the exact unpaid oak request");
      planter.pack().setStack(slot, paid);
      WorkerForestry.plant(w, g.town(), planter);
      if (!w.getBlockState(root).isOf(Blocks.OAK_SAPLING) || staff.work.contains("renewRoot")
          || NativeInventories.count(planter.pack(), Items.OAK_SAPLING) != 0
          || NativeInventories.count(stock, Items.OAK_SAPLING) != 0)
        throw new AssertionError("Arborist must spend matching planting stock at the original root");
    } finally {
      planter.discard();
    }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="timber-preservation",tickLimit=200)
  public void timberRejectsChangedFacesPlayerTimberSurveyAndAttachments(TestContext c) {
    var g = grove(c, 1);
    var w = c.getWorld();
    var staff = g.worker();
    staff.pack().setStack(0,new ItemStack(Items.IRON_AXE));
    WorkerForestry.assign(w,g.town(),staff,g.base());
    var side=g.base().east();
    for(var block:new Block[]{Blocks.BARREL,Blocks.BEE_NEST,Blocks.LADDER,Blocks.OAK_PLANKS}){
      w.setBlockState(side,block.getDefaultState());
      refuses(() -> WorkerForestry.cut(w,g.town(),staff));
      if(!w.getBlockState(side).isOf(block)) throw new AssertionError("Lost attachment");
    }
    w.setBlockState(side,Blocks.AIR.getDefaultState());
    var review=new JsonObject();
    review.addProperty("state","review");
    g.town().add("clearing",review);
    refuses(() -> WorkerForestry.cut(w,g.town(),staff));
    g.town().remove("clearing");
    TreeFelling.placed(w,g.base(),null,w.getBlockState(g.base()));
    refuses(() -> WorkerForestry.cut(w,g.town(),staff));
    if(!w.getBlockState(g.base()).isOf(Blocks.OAK_LOG)||staff.pack().getStack(0).getDamage()!=0
        ||NativeInventories.count(staff.pack(),Items.OAK_LOG)!=0)
      throw new AssertionError("Protected tree was edited or credited");
    c.complete();
  }
}

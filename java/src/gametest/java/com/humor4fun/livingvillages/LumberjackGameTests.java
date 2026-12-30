package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.math.BlockPos;

public class LumberjackGameTests implements FabricGameTest {
  private record Crew(WorkerEntity worker, JsonObject town, BlockPos base, BlockPos barrel) {}

  private static Crew grove(TestContext context, int offset) {
    var w = context.getWorld();
    var base = FarmerGameTests.site(context, 460 + offset);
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
    w.setBlockState(bed, Blocks.BLUE_BED.getDefaultState());
    var worker = VillageEntities.WORKER.create(w);
    worker.role("lumberjack");
    worker.refreshPositionAndAngles(base.getX() - .5, base.getY(), base.getZ() + .5, 0, 0);
    w.spawnEntity(worker);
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
    var g = grove(c, 0);
    var w = c.getWorld();
    var staff = g.worker();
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
    overlap.role("arborist");
    overlap.pack().setStack(1,new ItemStack(Items.OAK_SAPLING,1));
    w.setBlockState(g.base(),Blocks.AIR.getDefaultState());
    WorkerForestry.plant(w,g.town(),overlap);
    if(!w.getBlockState(g.base()).isOf(Blocks.OAK_SAPLING)||staff.work.contains("renewRoot")
        ||NativeInventories.count(overlap.pack(),Items.OAK_SAPLING)!=0)
      throw new AssertionError("Arborist must spend matching planting stock at the original root");
    c.complete();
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

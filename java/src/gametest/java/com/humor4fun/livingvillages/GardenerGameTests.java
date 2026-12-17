package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

/** Actual native production, loot, inventories, independently restored chunk receipts. */
public class GardenerGameTests implements FabricGameTest {
  record Garden(WorkerEntity staff,JsonObject town,BlockPos site,BlockPos store){}
  static Garden garden(TestContext c,int offset){
    var w=c.getWorld();var site=FarmerGameTests.site(c,300+offset);var store=site.east(4);
    for(int x=-1;x<=5;x++)for(int z=-1;z<=3;z++){var p=site.add(x,0,z);w.setBlockState(p.down(),Blocks.DIRT.getDefaultState());w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p.up(),Blocks.AIR.getDefaultState());}
    w.setBlockState(store,Blocks.BARREL.getDefaultState());
    var staff=VillageEntities.WORKER.create(w);staff.role("gardener");staff.refreshPositionAndAngles(site.getX()+.5,site.getY(),site.getZ()+.5,0,0);w.spawnEntity(staff);staff.work.putLong("store",store.asLong());
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());var residents=new JsonArray();var r=new JsonObject();r.addProperty("uuid",staff.getUuidAsString());var bed=site.east(6);w.setBlockState(bed,Blocks.RED_BED.getDefaultState());r.addProperty("bed",bed.asLong());
    // Use a real catalog building identity and an explicit saved station slot;
    // no generated geometry is changed by this test or feature.
    var row=NativeCatalog.find("greenhouse","glasshouse");String file=row.get("file").getAsString();r.addProperty("slot",file+":0");residents.add(r);town.add("residents",residents);var completed=new JsonArray();var b=new JsonObject();b.addProperty("file",file);b.addProperty("x",site.getX()-4);b.addProperty("y",site.getY());b.addProperty("z",site.getZ());
    var slots=new JsonArray();var slot=new JsonObject();slot.addProperty("role","gardener");slot.addProperty("slot",0);slot.addProperty("stationType","minecraft:composter");var a=new JsonObject();a.addProperty("x",0);a.addProperty("y",0);a.addProperty("z",0);slot.add("station",a);slots.add(slot);b.add("workplaces",slots);completed.add(b);town.add("completed",completed);w.setBlockState(site.west(4),Blocks.COMPOSTER.getDefaultState());staff.membership(town);
    var inv=NativeInventories.at(w,store);inv.setStack(0,new ItemStack(Items.IRON_HOE));inv.setStack(1,new ItemStack(Items.SWEET_BERRIES,16));
    GardenerOrders.register(w,town,staff,site,"berries",8);return new Garden(staff,town,site,store);
  }
  static void cursor(TestContext c,Garden g){var e=FarmerFieldCustody.get(c.getWorld(),g.site(),g.staff().getUuidAsString());var p=GardenerOrders.plan(e);p.addProperty("cursor",0);e.putString("plan",p.toString());FarmerFieldCustody.save(c.getWorld(),g.site(),g.staff().getUuidAsString(),e);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="gardener-production",tickLimit=200)
  public void gardenerActualNativePlantGrowthHarvestReplantReserveAndPlayerEdit(TestContext c){
    var w=c.getWorld();var g=garden(c,0);var inv=NativeInventories.at(w,g.store());
    g.staff().refreshPositionAndAngles(g.site().getX()-10,g.site().getY(),g.site().getZ(),0,0);GardenerOrders.step(w,g.town(),g.staff());
    if(NativeInventories.count(inv,Items.SWEET_BERRIES)!=16||!w.getBlockState(g.site()).isAir())throw new AssertionError("Remote Gardener debited before reaching the store");
    g.staff().refreshPositionAndAngles(g.site().getX()+.5,g.site().getY(),g.site().getZ()+.5,0,0);
    GardenerOrders.step(w,g.town(),g.staff());if(NativeInventories.count(inv,Items.SWEET_BERRIES)!=15||!w.getBlockState(g.site()).isOf(Blocks.SWEET_BERRY_BUSH))throw new AssertionError("Planting did not pay native stock");
    cursor(c,g);GardenerOrders.step(w,g.town(),g.staff());if(NativeInventories.count(inv,Items.SWEET_BERRIES)!=15)throw new AssertionError("Unripe plant paid output");
    w.setBlockState(g.site(),Blocks.SWEET_BERRY_BUSH.getDefaultState().with(SweetBerryBushBlock.AGE,3));cursor(c,g);GardenerOrders.step(w,g.town(),g.staff());int count=NativeInventories.count(inv,Items.SWEET_BERRIES);if(count<17||!w.getBlockState(g.site()).isAir())throw new AssertionError("Native mature loot missing");
    cursor(c,g);GardenerOrders.step(w,g.town(),g.staff());if(NativeInventories.count(inv,Items.SWEET_BERRIES)!=count-1||w.getBlockState(g.site()).get(SweetBerryBushBlock.AGE)!=0)throw new AssertionError("Real replanting cost missing");
    try{GardenerOrders.delivery(w,g.staff(),inv,new ItemStack(Items.SWEET_BERRIES,count-1));throw new AssertionError("Reserve exported");}catch(IllegalArgumentException expected){}
    var second=VillageEntities.WORKER.create(w);second.role("gardener");second.work.putLong("store",g.store().asLong());
    if(!WorkerEngine.blocked(w,g.site(),second))throw new AssertionError("Concurrent claim accepted");
    inv.setStack(0,ItemStack.EMPTY);cursor(c,g);try{GardenerOrders.step(w,g.town(),g.staff());throw new AssertionError("Missing hoe accepted");}catch(IllegalArgumentException expected){}inv.setStack(0,new ItemStack(Items.IRON_HOE));
    w.setBlockState(g.site(),Blocks.POPPY.getDefaultState());GardenerOrders.edited(w,g.site());cursor(c,g);try{GardenerOrders.step(w,g.town(),g.staff());throw new AssertionError("Edited plant reclaimed");}catch(IllegalArgumentException expected){}if(!w.getBlockState(g.site()).isOf(Blocks.POPPY))throw new AssertionError("Player plant lost");
    // A broken assigned station cannot consume new stock or mature output.
    var unchanged=FactionCustody.inventoryNbt(inv,w.getRegistryManager());w.setBlockState(g.site().west(4),Blocks.AIR.getDefaultState());cursor(c,g);
    try{GardenerOrders.step(w,g.town(),g.staff());throw new AssertionError("Broken station accepted");}catch(IllegalArgumentException expected){}
    if(!unchanged.equals(FactionCustody.inventoryNbt(inv,w.getRegistryManager())))throw new AssertionError("Broken station spent inventory");
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="gardener-reload",tickLimit=400)
  public void gardenerNativeChunkFaultsReloadAndStaleHarvestCannotCreditTwice(TestContext c)throws Exception{
    int ordinal=1;for(String boundary:List.of("write","sync","directory-force","read"))for(boolean post:List.of(false,true)){
      var w=c.getWorld();var g=garden(c,ordinal++);var owner=g.staff().getUuidAsString();GardenerOrders.step(w,g.town(),g.staff());cursor(c,g);w.setBlockState(g.site(),Blocks.SWEET_BERRY_BUSH.getDefaultState().with(SweetBerryBushBlock.AGE,3));NativeStoreCustody.persist(w,g.site());
      var e=FarmerFieldCustody.get(w,g.site(),owner);var inv=FarmerFieldCustody.store(w,e);var before=FarmerFieldCustody.copy(inv);var planned=FarmerFieldCustody.copy(inv);var drops=Block.getDroppedStacks(w.getBlockState(g.site()),w,g.site(),null,g.staff(),ItemStack.EMPTY);int amount=drops.stream().mapToInt(ItemStack::getCount).sum();NativeInventories.add(planned,drops);
      var next=e.copy();var p=GardenerOrders.plan(next);p.getAsJsonArray("cells").get(0).getAsJsonObject().addProperty("phase","replant");next.putString("plan",p.toString());boolean[] fired={false};
      try{FarmerFieldCustody.begin(w,g.site(),owner,e,g.site(),w.getBlockState(g.site()),Blocks.AIR.getDefaultState(),before,planned,true,next,(name,after)->{if(!fired[0]&&name.equals(boundary)&&after==post){fired[0]=true;throw new IOException("Injected garden boundary");}});throw new AssertionError("Fault not reached");}catch(IOException expected){}
      var pending=FarmerFieldCustody.get(w,g.site(),owner);var saved=FarmerGameTests.disk(c,g.site());FarmerGameTests.reload(c,g.site(),g.site(),saved);var canonical=FarmerFieldCustody.get(w,g.site(),owner);
      if(canonical.contains("pending"))FarmerFieldCustody.recover(w,g.site(),owner,canonical,(name,after)->{});
      var output=FarmerFieldCustody.store(w,FarmerFieldCustody.get(w,g.site(),owner));int count=NativeInventories.count(output,Items.SWEET_BERRIES);boolean paid=w.getBlockState(g.site()).isAir();if(count!=(paid?15+amount:15))throw new AssertionError("Harvest has zero or duplicate owners");
      for(int n=0;n<output.size();n++)if(output.getStack(n).isOf(Items.SWEET_BERRIES))output.setStack(n,ItemStack.EMPTY);NativeStoreCustody.persist(w,g.site());
      try{FarmerFieldCustody.recover(w,g.site(),owner,pending,(name,after)->{});}catch(IllegalArgumentException expected){}
      if(NativeInventories.count(output,Items.SWEET_BERRIES)!=0)throw new AssertionError("Stale harvest replayed after pickup");
      if(!FarmerFieldCustody.get(w,g.site(),owner).contains("pending")){g.staff().work=new NbtCompound();FarmerFieldIndex.forget(w);if(!GardenerOrders.assigned(w,g.staff())||g.staff().work.getLong("site")!=g.site().asLong())throw new AssertionError("Stale entity lost pinned garden");}
    }c.complete();
  }
}

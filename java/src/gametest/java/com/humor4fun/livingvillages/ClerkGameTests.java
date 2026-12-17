package com.humor4fun.livingvillages;

import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Real vanilla storage + checked WAL/chunk reload, separate from mock and device evidence. */
public class ClerkGameTests implements FabricGameTest {
  private static ItemStack supplies(){var bag=new ItemStack(Items.BUNDLE);var keepsake=new ItemStack(Items.PAPER);var unknown=new NbtCompound();unknown.putString("addon:unknown","preserve");keepsake.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(unknown));keepsake.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Keep native data"));bag.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Writing supplies"));bag.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(new ItemStack(Items.PAPER),new ItemStack(Items.BOOK),new ItemStack(Items.INK_SAC),keepsake)));return bag;}
  private static void reset(TestContext c,BlockPos a,BlockPos b){var w=c.getWorld();for(var p:List.of(a,b)){w.getChunk(p);w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p,Blocks.BARREL.getDefaultState());((AttachmentTarget)w.getWorldChunk(p)).setAttached(NativeStoreCustody.RECEIPTS,new NbtCompound());}NativeInventories.at(w,a).setStack(0,supplies());}
  private static void reload(TestContext c,BlockPos a,BlockPos b)throws Exception{var w=c.getWorld();var sa=NativeStoreCustody.persist(w,a);var sb=NativeStoreCustody.persist(w,b);CustodyGameTests.reloadParticipant(w,a,sa);CustodyGameTests.reloadParticipant(w,b,sb);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-wal",tickLimit=400)
  public void clerkNativeCopyReloadsEveryOwnershipPhaseWithoutDuplicateOrMetadataLoss(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(94000);var b=a.east(32);
    for(boolean cancel:List.of(false,true)){
      reset(c,a,b);var j=new CustodyJournal(Files.createTempDirectory("lv-clerk-").resolve("journal.nbt"));String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var r=adapter.prepare(a,0,b,0);ClerkRecipe.prepare(w,r,id,"issued:9:committed\nnative_delivery: Committed delivery");NativeCustody.begin(id,r,j::put,adapter);
      for(int n=0;n<7;n++){reload(c,a,b);j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),cancel,j::put,new NativeStoreCustody(w,id,j));}
      var from=NativeInventories.at(w,a);var to=NativeInventories.at(w,b);var bag=cancel?from.getStack(0):to.getStack(0);c.assertTrue(bag.isOf(Items.BUNDLE),"Original real bundle returns or paid bundle delivers");c.assertTrue((cancel?to:from).getStack(0).isEmpty(),"No second native bundle");
      int paper=0,books=0,ink=0,copies=0,keepsakes=0;
      for(var s:bag.get(DataComponentTypes.BUNDLE_CONTENTS).iterate()){if(s.contains(DataComponentTypes.CUSTOM_DATA)){keepsakes++;c.assertEquals(s.get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("addon:unknown"),"preserve","Unknown native data retained");c.assertTrue(s.get(DataComponentTypes.CUSTOM_NAME).getString().equals("Keep native data"),"Native custom name retained");}else if(s.get(DataComponentTypes.CUSTOM_NAME)!=null)copies+=s.getCount();else if(s.isOf(Items.PAPER))paper+=s.getCount();else if(s.isOf(Items.BOOK))books+=s.getCount();else if(s.isOf(Items.INK_SAC))ink+=s.getCount();}
      c.assertEquals(keepsakes,1,"Untouched opaque native item remains once");c.assertEquals(copies,cancel?0:1,"Exactly one paid ledger copy, or original unpaid supplies");c.assertEquals(paper,cancel?1:0,"Real paper payment");c.assertEquals(books,cancel?1:0,"Real book payment");c.assertEquals(ink,cancel?1:0,"Real ink payment");
      // A player collecting the admitted bundle cannot make recovery recreate it.
      (cancel?from:to).setStack(0,ItemStack.EMPTY);for(int n=0;n<3;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));c.assertTrue(from.getStack(0).isEmpty()&&to.getStack(0).isEmpty(),"Collected copy is never replaced");
    }
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-wal",tickLimit=400)
  public void clerkFullOutputRetainsRealSuppliesAndImmutableDocumentAuthority(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(95000);var b=a.east(32);reset(c,a,b);var j=new CustodyJournal(Files.createTempDirectory("lv-clerk-full-").resolve("journal.nbt"));String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var r=adapter.prepare(a,0,b,0);ClerkRecipe.prepare(w,r,id,"Pending order; no promised delivery");NativeCustody.begin(id,r,j::put,adapter);NativeCustody.recover(id,j.get(id),false,j::put,adapter);
    var to=NativeInventories.at(w,b);for(int i=0;i<to.size();i++)to.setStack(i,new ItemStack(Items.STONE,64));
    try{NativeCustody.recover(id,j.get(id),false,j::put,adapter);throw new AssertionError("Full output admitted a copy");}catch(IllegalArgumentException expected){}
    c.assertEquals(j.get(id).getString("phase"),"owned","Exact original bundle remains owned");
    var changed=j.get(id);changed.getCompound("clerk").putString("text","Forged delivery");try{j.put(id,changed);throw new AssertionError("Changed document authority accepted");}catch(java.io.IOException expected){}
    to.setStack(0,ItemStack.EMPTY);for(int n=0;n<5;n++)NativeCustody.recover(id,j.get(id),false,j::put,adapter);c.assertTrue(to.getStack(0).isOf(Items.BUNDLE),"Paid copy delivered once output room restored");c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-desk",tickLimit=100)
  public void clerkNativeDeskRequiresLivingHousedAssignedStaffAndAccessibleLectern(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1));var station=a.east(2).south();var stand=a.east(2);var bed=a.west();
    for(int x=-2;x<=4;x++)for(int z=-1;z<=2;z++){w.setBlockState(a.add(x,-1,z),Blocks.STONE.getDefaultState());w.setBlockState(a.add(x,0,z),Blocks.AIR.getDefaultState());w.setBlockState(a.add(x,1,z),Blocks.AIR.getDefaultState());}
    w.setBlockState(station,Blocks.LECTERN.getDefaultState());w.setBlockState(bed,Blocks.RED_BED.getDefaultState());
    var town=com.google.gson.JsonParser.parseString("{\"id\":\"clerk-desk-test\",\"residents\":[],\"completed\":[]}").getAsJsonObject();
    var staff=VillageEntities.WORKER.create(w);staff.role("clerk");staff.membership(town);staff.refreshPositionAndAngles(stand.getX()+.5,stand.getY(),stand.getZ()+.5,0,0);staff.work.putLong("station",station.asLong());w.spawnEntity(staff);
    try{
      var resident=new com.google.gson.JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","clerk");resident.addProperty("slot","town_hall--council_hall:0");resident.addProperty("bed",bed.asLong());town.getAsJsonArray("residents").add(resident);
      var building=com.google.gson.JsonParser.parseString("{\"file\":\"town_hall--council_hall\",\"x\":0,\"y\":0,\"z\":0,\"workplaces\":[{\"role\":\"clerk\",\"slot\":0,\"station\":{\"x\":2,\"y\":0,\"z\":1},\"x\":2,\"y\":0,\"z\":0}]}").getAsJsonObject();building.addProperty("x",a.getX());building.addProperty("y",a.getY());building.addProperty("z",a.getZ());town.getAsJsonArray("completed").add(building);
      ClerkService.ready(w,town,staff);
      w.setBlockState(station,Blocks.AIR.getDefaultState());try{ClerkService.ready(w,town,staff);throw new AssertionError("Broken lectern accepted");}catch(IllegalArgumentException expected){}w.setBlockState(station,Blocks.LECTERN.getDefaultState());
      w.setBlockState(stand.up(),Blocks.STONE.getDefaultState());try{ClerkService.ready(w,town,staff);throw new AssertionError("Blocked civic desk accepted");}catch(IllegalArgumentException expected){}w.setBlockState(stand.up(),Blocks.AIR.getDefaultState());
      resident.remove("bed");try{ClerkService.ready(w,town,staff);throw new AssertionError("Unhoused Clerk accepted");}catch(IllegalArgumentException expected){}resident.addProperty("bed",bed.asLong());
      staff.role("baker");try{ClerkService.ready(w,town,staff);throw new AssertionError("Reassigned Clerk accepted");}catch(IllegalArgumentException expected){}staff.role("clerk");staff.discard();try{ClerkService.ready(w,town,staff);throw new AssertionError("Unavailable Clerk accepted");}catch(IllegalArgumentException expected){}
    }finally{staff.discard();}
    c.complete();
  }

}

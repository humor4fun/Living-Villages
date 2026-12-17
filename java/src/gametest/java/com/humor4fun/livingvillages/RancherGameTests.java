package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.*;
import net.minecraft.entity.passive.*;
import net.minecraft.entity.vehicle.ChestMinecartEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

/** Real production actions and physical recipients. Requires explicit manager admission.
 * The natural-egg case is intentionally a real 300–600 second native laying
 * window; do not run it under a short capability/smoke grant.
 */
public class RancherGameTests implements FabricGameTest {
  record Fixture(TestContext c,WorkerEntity worker,ChestMinecartEntity cart,
      JsonObject town,List<AnimalEntity> animals,BlockPos min,BlockPos max,Runnable[] later) {
    void order(String action,int count){RancherService.order(c.getWorld(),town,worker,action,count);}
    void step(){RancherService.step(c.getWorld(),town,worker);}
    int count(Item item){return RancherService.inside(()->NativeInventories.count(cart,item));}
    void eachTick(Runnable task){later[0]=task;}
    void complete(){var chunk=new ChunkPos(min);c.getWorld().setChunkForced(chunk.x,chunk.z,false);c.complete();}
  }
  private static int nextFixture;
  static void await(Fixture f,Runnable initial){
    boolean[] initialized={false};f.c.runAtEveryTick(()->{
      if(!initialized[0]){try{RouteEntityIO.validate(f.c.getWorld(),f.cart);}catch(IOException loading){return;}initialized[0]=true;initial.run();return;}
      if(f.later[0]!=null)f.later[0].run();
    });
  }
  static Fixture fixture(TestContext c,String species,int number){
    var w=c.getWorld();var chunk=new ChunkPos(c.getAbsolutePos(new BlockPos(1,2,1)).east(160000+(nextFixture++)*64));
    w.setChunkForced(chunk.x,chunk.z,true);w.getChunk(chunk.x,chunk.z);
    var min=chunk.getStartPos().withY(c.getAbsolutePos(new BlockPos(1,2,1)).getY()).add(2,0,2);var max=min.add(7,0,7);
    for(int x=-1;x<=8;x++)for(int z=-1;z<=8;z++){
      var p=min.add(x,0,z);w.setBlockState(p.down(),Blocks.GRASS_BLOCK.getDefaultState());w.setBlockState(p.up(),Blocks.AIR.getDefaultState());
      w.setBlockState(p,x==-1||x==8||z==-1||z==8?Blocks.OAK_FENCE.getDefaultState():Blocks.AIR.getDefaultState());
    }
    var cart=EntityType.CHEST_MINECART.create(w);cart.refreshPositionAndAngles(min.getX()+2.5,min.getY(),min.getZ()+2.5,0,0);cart.setNoGravity(true);w.spawnEntity(cart);
    var worker=VillageEntities.WORKER.create(w);worker.role("rancher");worker.refreshPositionAndAngles(min.getX()+3.5,min.getY(),min.getZ()+3.5,0,0);worker.setAiDisabled(true);w.spawnEntity(worker);
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());var residents=new JsonArray();var resident=new JsonObject();resident.addProperty("uuid",worker.getUuidAsString());var bed=min.add(0,0,10);w.setBlockState(bed,Blocks.RED_BED.getDefaultState());resident.addProperty("bed",bed.asLong());residents.add(resident);town.add("residents",residents);worker.membership(town);
    var station=min.add(1,0,10);w.setBlockState(station,Blocks.HAY_BLOCK.getDefaultState());worker.work.putLong("station",station.asLong());worker.work.putString("stationType","minecraft:hay_block");
    var animals=new ArrayList<AnimalEntity>();var ids=new NbtCompound();
    for(int i=0;i<number;i++){
      AnimalEntity a=switch(species){case "sheep"->EntityType.SHEEP.create(w);case "chicken"->EntityType.CHICKEN.create(w);case "pig"->EntityType.PIG.create(w);default->EntityType.COW.create(w);};
      a.refreshPositionAndAngles(min.getX()+3+i,min.getY(),min.getZ()+3,0,0);a.setBreedingAge(0);a.setPersistent();w.spawnEntity(a);animals.add(a);ids.putBoolean(a.getUuidAsString(),true);
    }
    var n=new NbtCompound();n.putInt("version",1);n.putUuid("staff",worker.getUuid());n.putUuid("authorizedBy",UUID.randomUUID());n.putString("village",town.get("id").getAsString());n.putLong("min",min.asLong());n.putLong("max",max.asLong());n.putString("species",species);n.putInt("limit",species.equals("chicken")?16:12);n.putInt("stockReserve",2);n.putInt("feedReserve",2);n.putString("state","ready");n.putBoolean("actionComplete",true);n.putInt("remaining",0);n.putString("action","none");n.put("animals",ids);n.put("births",new NbtCompound());
    ((AttachmentTarget)cart).setAttached(RancherService.HERD,n);RancherIndex.open(w).register(worker.getUuidAsString(),cart.getUuid(),min.asLong(),ids.getKeys());worker.work.putUuid("ranchCart",cart.getUuid());
    return new Fixture(c,worker,cart,town,animals,min,max,new Runnable[1]);
  }
  static void refuses(Runnable action,String text){try{action.run();throw new AssertionError("Expected native refusal: "+text);}catch(IllegalArgumentException expected){if(!expected.getMessage().contains(text))throw expected;}}
  static NbtCompound image(Fixture f){var n=new NbtCompound();f.cart.writeNbt(n);return n;}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native",tickLimit=400)
  public void rancherNativeCowTransformsActualBucketsWithoutAnInventedCooldown(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{f.cart.setStack(0,new ItemStack(Items.BUCKET,3));
    var keepsake=new ItemStack(Items.DIAMOND);var opaque=new NbtCompound();opaque.putString("foreign:receipt","unchanged");keepsake.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));f.cart.setStack(20,keepsake.copy());
    f.order("milk",2);f.step();f.step();
    if(f.count(Items.BUCKET)!=1||f.count(Items.MILK_BUCKET)!=2||RancherService.record(f.cart).getInt("remaining")!=0||!ItemStack.areEqual(keepsake,f.cart.getStack(20)))throw new AssertionError("Native milk/bucket conservation or opaque metadata failed");
    var saved=image(f);f.cart.removeStack(NativeInventories.slot(f.cart,Items.MILK_BUCKET));RancherService.checkpoint(c.getWorld(),f.cart,RancherService.record(f.cart));
    f.step();if(f.count(Items.MILK_BUCKET)!=1)throw new AssertionError("A completed order re-created milk after recipient pickup");
    if(!saved.containsUuid("UUID"))throw new AssertionError("Native recipient identity absent");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native",tickLimit=400)
  public void rancherShearsNativeColoredWoolAndActualDurabilityBreaksOnce(TestContext c){
    var f=fixture(c,"sheep",2);
    await(f,()->{var sheep=(SheepEntity)f.animals.getFirst();sheep.setColor(net.minecraft.util.DyeColor.RED);((SheepEntity)f.animals.get(1)).setSheared(true);
    var shears=new ItemStack(Items.SHEARS);shears.setDamage(shears.getMaxDamage()-1);f.cart.setStack(0,shears);
    f.order("wool",1);f.step();int wool=f.count(Items.RED_WOOL);
    if(!sheep.isSheared()||wool<1||wool>3||f.count(Items.SHEARS)!=0||f.count(Items.WHITE_WOOL)!=0)throw new AssertionError("Native shearing, fleece color or real shears break failed");
    f.order("wool",1);refuses(f::step,"eligible authorized");if(f.count(Items.RED_WOOL)!=wool)throw new AssertionError("Wool appeared without native fleece regrowth");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native",tickLimit=400)
  public void rancherRejectsNamedStockMissingHomeStationAndCapacityBeforeAnimalMutation(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{f.cart.setStack(0,new ItemStack(Items.BUCKET));f.order("milk",1);
    for(var a:f.animals)a.setCustomName(Text.literal("Player herd"));refuses(f::step,"eligible authorized");
    if(f.count(Items.BUCKET)!=1||f.count(Items.MILK_BUCKET)!=0)throw new AssertionError("Protected stock consumed a container");
    for(var a:f.animals)a.setCustomName(null);var original=f.worker.work.copy();f.worker.work.remove("station");refuses(f::step,"station");f.worker.work=original;
    var resident=f.town.getAsJsonArray("residents").get(0).getAsJsonObject();var bed=BlockPos.fromLong(resident.get("bed").getAsLong());c.getWorld().setBlockState(bed,Blocks.AIR.getDefaultState());refuses(f::step,"home bed");c.getWorld().setBlockState(bed,Blocks.RED_BED.getDefaultState());
    for(int i=1;i<f.cart.size();i++)f.cart.setStack(i,new ItemStack(Items.STONE,64));var before=image(f);refuses(f::step,"slot available");if(!before.equals(image(f)))throw new AssertionError("Capacity refusal changed the physical store");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native",tickLimit=400)
  public void rancherNativePopulationIncludesUnregisteredBabiesAndFeedReserveIsReal(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{f.cart.setStack(0,new ItemStack(Items.WHEAT,4));
    var n=RancherService.record(f.cart);n.putInt("limit",3);((AttachmentTarget)f.cart).setAttached(RancherService.HERD,n);f.order("breed",1);
    var calf=EntityType.COW.create(c.getWorld());calf.setBreedingAge(-24000);calf.refreshPositionAndAngles(f.min.getX()+5.5,f.min.getY(),f.min.getZ()+5.5,0,0);c.getWorld().spawnEntity(calf);
    refuses(f::step,"population limit");if(f.count(Items.WHEAT)!=4||f.animals.stream().anyMatch(AnimalEntity::isInLove))throw new AssertionError("Local baby cap spent feed");
    calf.discard();f.cart.setStack(0,new ItemStack(Items.WHEAT,3));refuses(f::step,"feed reserve");if(f.count(Items.WHEAT)!=3)throw new AssertionError("Feed reserve was not physical");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-birth",tickLimit=800)
  public void rancherPaysNativeSpeciesFeedThenWaitsForRealAiOffspringAndCooldown(TestContext c){
    var f=fixture(c,"pig",2);
    await(f,()->{f.cart.setStack(0,new ItemStack(Items.POTATO,4));f.order("breed",1);f.step();
    if(f.count(Items.POTATO)!=2||f.animals.stream().anyMatch(a->!a.isInLove())||RancherService.record(f.cart).getCompound("births").isEmpty())throw new AssertionError("Native species feed/love proof failed");
    f.eachTick(()->{
      var n=RancherService.record(f.cart);if(!n.getCompound("births").isEmpty())return;
      var receipt=n.getCompound("lastAction");if(!receipt.getString("action").equals("birth"))throw new AssertionError("A paid attempt was mistaken for a birth");
      var child=c.getWorld().getEntity(receipt.getUuid("child"));if(!(child instanceof PigEntity pig)||!pig.isBaby()||f.animals.stream().anyMatch(a->a.getBreedingAge()<=0)||f.count(Items.POTATO)!=2||n.getInt("remaining")!=0)throw new AssertionError("Native child/cooldown/stock conservation failed");
      f.order("breed",1);refuses(f::step,"eligible adult");f.complete();
    });
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-natural-egg-long-grant",tickLimit=12400)
  public void rancherCollectsANaturallyLaidEggWithoutResettingTheNativeLayTimer(TestContext c){
    var f=fixture(c,"chicken",2);
    await(f,()->{f.order("eggs",1);var start=image(f);
    // Do not set eggLayTime, call tickMovement manually, spawn an egg, or
    // replace the native laying event. This intentionally waits for vanilla.
    f.eachTick(()->{
      if(f.count(Items.EGG)>0){var receipt=RancherService.record(f.cart).getCompound("lastAction");if(!receipt.getString("action").equals("eggs")||!receipt.containsUuid("chicken")||!receipt.containsUuid("egg"))throw new AssertionError("Missing actual laying/item identity proof");f.complete();return;}
      try{f.step();}catch(IllegalArgumentException waiting){if(!waiting.getMessage().contains("Waiting for a real"))throw waiting;}
    });
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-recovery",tickLimit=400)
  public void rancherProvenActionRecoversAfterNativeEntityIoFailureWithoutReMilking(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{f.cart.setStack(0,new ItemStack(Items.BUCKET,3));f.order("milk",1);
    boolean[] fired={false};RancherService.ioHook=(name,after)->{if(!fired[0]&&name.equals("entity-read")&&after){fired[0]=true;throw new IOException("Injected after native complete image");}};
    try{refuses(f::step,"Checked Rancher");}finally{RancherService.ioHook=(name,after)->{};}
    if(!fired[0]||!RancherService.locked(f.cart)||!RancherService.record(f.cart).getBoolean("actionComplete"))throw new AssertionError("Unknown IO result was exposed or action proof lost");
    f.worker.discard();RancherService.recover(c.getWorld(),f.cart);RancherService.recover(c.getWorld(),f.cart);
    if(f.count(Items.BUCKET)!=2||f.count(Items.MILK_BUCKET)!=1||RancherService.locked(f.cart))throw new AssertionError("Recovery repeated a native action or lost a retained recipient");
    var slot=NativeInventories.slot(f.cart,Items.MILK_BUCKET);f.cart.removeStack(slot);var saved=RancherService.checkpoint(c.getWorld(),f.cart,RancherService.record(f.cart));
    var original=f.cart.getUuid();f.cart.discard();var fresh=EntityType.CHEST_MINECART.create(c.getWorld());fresh.readNbt(saved);c.getWorld().spawnEntity(fresh);RancherService.recover(c.getWorld(),fresh);
    if(!fresh.getUuid().equals(original)||NativeInventories.count(fresh,Items.MILK_BUCKET)!=0||NativeInventories.count(fresh,Items.BUCKET)!=2)throw new AssertionError("Fresh native recipient reconstruction replayed collected produce");f.complete();
    });
  }
}

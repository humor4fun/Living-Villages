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
import com.humor4fun.livingvillages.mixin.*;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

/** Real production actions and physical recipients. Requires explicit manager admission.
 * The natural-egg case is intentionally a real 300–600 second native laying
 * window; do not run it under a short capability/smoke grant.
 */
public class RancherGameTests implements FabricGameTest {
  record Fixture(TestContext c,WorkerEntity worker,ChestMinecartEntity cart,
      JsonObject town,List<AnimalEntity> animals,BlockPos min,BlockPos max,Runnable[] later,
      Set<ChunkPos> acquired,Set<UUID> nativeIds,boolean[] published,boolean[] cleaned) {
    void order(String action,int count){RancherService.order(c.getWorld(),town,worker,action,count);}
    void step(){RancherService.step(c.getWorld(),town,worker);}
    RancherCustodyEntity authority(){var owner=RancherService.custody(c.getWorld(),worker);nativeIds.add(owner.getUuid());return owner;}
    int count(Item item){return RancherService.inside(()->NativeInventories.count(cart,item));}
    void eachTick(Runnable task){later[0]=task;}
    void spawn(Entity entity){c.assertTrue(c.getWorld().spawnEntity(entity),"Native world accepts fixture entity");nativeIds.add(entity.getUuid());}
    void cleanup(){
      if(cleaned[0])return;cleaned[0]=true;var world=c.getWorld();var state=SettlementState.get(world);
      // Retain checked journals/disk images for failure inspection. Remove only
      // this fixture's live town, known spawned/registered entities and tickets.
      var pointer=((AttachmentTarget)cart).getAttached(RancherService.HERD);
      if(pointer!=null&&pointer.containsUuid("custody"))nativeIds.add(pointer.getUuid("custody"));
      for(var id:new ArrayList<>(nativeIds))if(world.getEntity(id) instanceof RancherCustodyEntity owner)
        for(var animal:owner.journal.getCompound("animals").getKeys())nativeIds.add(UUID.fromString(animal));
      try{state.towns.remove(town);state.markDirty();}
      finally{try{for(var id:nativeIds){var entity=world.getEntity(id);if(entity!=null)entity.discard();}}
        finally{for(var chunk:acquired)world.setChunkForced(chunk.x,chunk.z,false);}}
    }
    void complete(){cleanup();c.complete();}
  }
  private static int nextFixture;
  static void await(Fixture f,Runnable initial){
    boolean[] initialized={false};f.c.runAtEveryTick(()->{
      if(f.cleaned[0])return;
      try{
        if(!initialized[0]){
          f.c.assertTrue(f.c.getTick()<160,"Actual Rancher fixture entity-ticking readiness timed out");
          var world=f.c.getWorld();var chunk=new ChunkPos(f.min);
          if(!world.shouldTickEntity(chunk.getStartPos())||!world.getChunkManager().isTickingFutureReady(chunk.toLong())||
              world.getEntity(f.cart.getUuid())!=f.cart||world.getEntity(f.worker.getUuid())!=f.worker||
              f.animals.stream().anyMatch(a->world.getEntity(a.getUuid())!=a))return;
          try{RouteEntityIO.validate(world,f.cart);}catch(IOException loading){return;}
          SettlementState.get(world).towns.add(f.town);f.published[0]=true;initialized[0]=true;initial.run();return;
        }
        if(f.later[0]!=null)f.later[0].run();
      }catch(RuntimeException|Error failure){try{f.cleanup();}catch(RuntimeException|Error cleanupFailure){failure.addSuppressed(cleanupFailure);}throw failure;}
    });
  }
  static Fixture fixture(TestContext c,String species,int number){
    var w=c.getWorld();var chunk=new ChunkPos(c.getAbsolutePos(new BlockPos(1,2,1)).east(160000+(nextFixture++)*64));
    var prior=Map.of(chunk,w.getForcedChunks().contains(chunk.toLong()));var acquired=new LinkedHashSet<ChunkPos>();var nativeIds=new LinkedHashSet<UUID>();
    try{
    NativeTestChunkBootstrap.acquireRoots(w,prior,acquired);NativeTestChunkBootstrap.settleSupport(c,prior.keySet());
    var min=chunk.getStartPos().withY(c.getAbsolutePos(new BlockPos(1,2,1)).getY()).add(2,0,2);var max=min.add(7,0,7);
    for(int x=-1;x<=8;x++)for(int z=-1;z<=8;z++){
      var p=min.add(x,0,z);w.setBlockState(p.down(),Blocks.GRASS_BLOCK.getDefaultState());w.setBlockState(p.up(),Blocks.AIR.getDefaultState());
      w.setBlockState(p,x==-1||x==8||z==-1||z==8?Blocks.OAK_FENCE.getDefaultState():Blocks.AIR.getDefaultState());
    }
    var exact=RancherService.bounds(min,max.add(1,2,1));
    if(exact.minX!=min.getX()||exact.minY!=min.getY()||exact.minZ!=min.getZ()||exact.maxX!=max.getX()+1||exact.maxY!=max.getY()+2||exact.maxZ!=max.getZ()+1)throw new AssertionError("Supported Box form widened exact registered enclosure bounds");
    var cart=EntityType.CHEST_MINECART.create(w);cart.refreshPositionAndAngles(min.getX()+2.5,min.getY(),min.getZ()+2.5,0,0);cart.setNoGravity(true);c.assertTrue(w.spawnEntity(cart),"Native world accepts original Rancher cart");nativeIds.add(cart.getUuid());
    var worker=VillageEntities.WORKER.create(w);worker.role("rancher");worker.refreshPositionAndAngles(min.getX()+3.5,min.getY(),min.getZ()+3.5,0,0);worker.setAiDisabled(true);c.assertTrue(w.spawnEntity(worker),"Native world accepts original Rancher worker");nativeIds.add(worker.getUuid());
    var town=JsonParser.parseString("{\"residents\":[],\"completed\":[],\"stores\":[],\"paused\":true,\"blocked\":true,\"workersPaused\":true,\"bank\":0,\"age\":0,\"builder\":\"\",\"credit\":{}}").getAsJsonObject();
    town.addProperty("id",UUID.randomUUID().toString());town.addProperty("name","Native Rancher fixture");town.addProperty("x",min.getX());town.addProperty("y",min.getY());town.addProperty("z",min.getZ());town.addProperty("last",w.getTime());town.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());
    var resident=new JsonObject();resident.addProperty("uuid",worker.getUuidAsString());resident.addProperty("role","rancher");var bed=min.add(0,0,10);w.setBlockState(bed,Blocks.RED_BED.getDefaultState());resident.addProperty("bed",bed.asLong());town.getAsJsonArray("residents").add(resident);worker.membership(town);
    var station=min.add(1,0,10);w.setBlockState(station,Blocks.HAY_BLOCK.getDefaultState());worker.work.putLong("station",station.asLong());worker.work.putString("stationType","minecraft:hay_block");
    var animals=new ArrayList<AnimalEntity>();var ids=new NbtCompound();
    for(int i=0;i<number;i++){
      AnimalEntity a=switch(species){case "sheep"->EntityType.SHEEP.create(w);case "chicken"->EntityType.CHICKEN.create(w);case "pig"->EntityType.PIG.create(w);default->EntityType.COW.create(w);};
      a.refreshPositionAndAngles(min.getX()+3+i,min.getY(),min.getZ()+3,0,0);a.setBreedingAge(0);a.setPersistent();c.assertTrue(w.spawnEntity(a),"Native world accepts original livestock");nativeIds.add(a.getUuid());animals.add(a);ids.putBoolean(a.getUuidAsString(),true);
    }
    var n=new NbtCompound();n.putInt("version",1);n.putUuid("staff",worker.getUuid());n.putUuid("authorizedBy",UUID.randomUUID());n.putString("village",town.get("id").getAsString());n.putLong("min",min.asLong());n.putLong("max",max.asLong());n.putString("species",species);n.putInt("limit",species.equals("chicken")?16:12);n.putInt("stockReserve",2);n.putInt("feedReserve",2);n.putString("state","ready");n.putBoolean("actionComplete",true);n.putInt("remaining",0);n.putString("action","none");n.put("animals",ids);n.put("births",new NbtCompound());
    ((AttachmentTarget)cart).setAttached(RancherService.HERD,n);RancherIndex.open(w).register(worker.getUuidAsString(),cart.getUuid(),min.asLong(),ids.getKeys());worker.work.putUuid("ranchCart",cart.getUuid());
    return new Fixture(c,worker,cart,town,animals,min,max,new Runnable[1],acquired,nativeIds,new boolean[1],new boolean[1]);
    }catch(RuntimeException|Error failure){try{for(var id:nativeIds){var entity=w.getEntity(id);if(entity!=null)entity.discard();}}finally{for(var owned:acquired)w.setChunkForced(owned.x,owned.z,false);}throw failure;}
  }
  static void refuses(Runnable action,String text){try{action.run();throw new AssertionError("Expected native refusal: "+text);}catch(IllegalArgumentException expected){if(!expected.getMessage().contains(text))throw expected;}}
  static NbtCompound image(Fixture f){var n=new NbtCompound();f.cart.writeNbt(n);return n;}
  static boolean movingOriginalRecipient(Fixture f){
    // This is only a transient native-motion pause. Escaped, replaced, mounted
    // or unloaded recipients must still fail the long-running acceptance case.
    var cart=f.cart;
    return f.c.getWorld().getEntity(cart.getUuid())==cart&&cart.isAlive()&&
        new ChunkPos(cart.getBlockPos()).equals(new ChunkPos(f.min))&&
        cart.getX()>=f.min.getX()&&cart.getX()<f.max.getX()+1&&
        cart.getY()>=f.min.getY()&&cart.getY()<f.min.getY()+2&&
        cart.getZ()>=f.min.getZ()&&cart.getZ()<f.max.getZ()+1&&
        !cart.hasVehicle()&&!cart.hasPassengers()&&cart.getVelocity().lengthSquared()>.001;
  }
  static int privateCount(RancherCustodyEntity c,Item item){
    int count=0;var inv=c.actor().getInventory();for(int i=0;i<inv.size();i++)if(inv.getStack(i).isOf(item))count+=inv.getStack(i).getCount();
    if(c.transit.isOf(item))count+=c.transit.getCount();if(c.bridge.isOf(item))count+=c.bridge.getCount();return count;
  }
  static NbtCompound disk(Fixture f){
    var manager=((RouteWorldEntityAccessor)f.c.getWorld()).livingVillages$routeEntityManager();
    var access=((RouteEntityManagerAccessor)manager).livingVillages$routeDataAccess();
    return ((RouteEntityStorageAccessor)access).livingVillages$routeEntityStorage().read(new ChunkPos(f.min)).join().orElseThrow();
  }
  static NbtCompound diskEntity(Fixture f,UUID id){
    for(var raw:disk(f).getList("Entities",10)){var n=(NbtCompound)raw;if(n.containsUuid("UUID")&&n.getUuid("UUID").equals(id))return n.copy();}
    throw new AssertionError("Actual stored native participant is missing: "+id);
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-fixture",tickLimit=400)
  public void rancherFixtureSurvivesActualSettlementTickAndCleansOnlyOwnedLiveState(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      var world=c.getWorld();var state=SettlementState.get(world);long boundary=(Math.floorDiv(world.getTime(),100)+1)*100;
      var unrelated=f.town.deepCopy();unrelated.addProperty("id",UUID.randomUUID().toString());unrelated.getAsJsonArray("residents").asList().clear();state.towns.add(unrelated);
      var witness=EntityType.ARMOR_STAND.create(world);witness.refreshPositionAndAngles(f.min.getX()+.5,f.min.getY(),f.min.getZ()+.5,0,0);
      c.assertTrue(world.spawnEntity(witness),"Native world accepts unrelated cleanup witness");
      f.eachTick(()->{
        if(world.getTime()<boundary)return;
        try{
          c.assertTrue(f.published[0]&&state.towns.asList().contains(f.town),"Complete fixture stays published across actual 100-tick settlement/public-space callbacks");
          c.assertTrue(f.town.get("last").getAsLong()>=boundary,"Actual settlement callback observed the complete fixture schema");
          f.cleanup();f.cleanup();
          c.assertTrue(!state.towns.asList().contains(f.town)&&state.towns.asList().contains(unrelated),"Idempotent cleanup removes only this fixture town");
          c.assertTrue(world.getEntity(witness.getUuid())==witness,"Cleanup never removes an unrelated nearby native entity");
          c.assertTrue(f.nativeIds.stream().noneMatch(id->world.getEntity(id)!=null),"Every known fixture-owned live actor was removed");
          c.assertTrue(f.acquired.stream().noneMatch(pos->world.getForcedChunks().contains(pos.toLong())),"Only newly acquired fixture tickets are released");
        }finally{state.towns.remove(unrelated);witness.discard();state.markDirty();}
        c.complete();
      });
    });
  }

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
    var calf=EntityType.COW.create(c.getWorld());calf.setBreedingAge(-24000);calf.refreshPositionAndAngles(f.min.getX()+5.5,f.min.getY(),f.min.getZ()+5.5,0,0);f.spawn(calf);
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
    await(f,()->{boolean[] ordered={false};
    // Other custody fixtures deliberately keep the worker stationary. This
    // acceptance case must actually walk to whichever egg vanilla produces.
    f.worker.setAiDisabled(false);
    // Do not set eggLayTime, call tickMovement manually, spawn an egg, or
    // replace the native laying event. This intentionally waits for vanilla.
    f.eachTick(()->{
      if(!ordered[0]){
        try{f.order("eggs",1);ordered[0]=true;}
        catch(IllegalArgumentException waiting){
          if(waiting.getMessage().equals("Keep the registered recipient stopped inside its original paddock")&&movingOriginalRecipient(f))return;
          throw waiting;
        }
      }
      if(f.count(Items.EGG)>0){var receipt=RancherService.record(f.cart).getCompound("lastAction");if(!receipt.getString("action").equals("eggs")||!receipt.containsUuid("chicken")||!receipt.containsUuid("egg"))throw new AssertionError("Missing actual laying/item identity proof");f.complete();return;}
      try{f.step();}catch(IllegalArgumentException waiting){
        if(waiting.getMessage().contains("Waiting for a real"))return;
        // Livestock can nudge a physical minecart during the vanilla laying
        // window. Production must refuse it while moving; retry on later real
        // ticks without stopping/teleporting the cart or resetting the hen.
        if(waiting.getMessage().equals("Keep the registered recipient stopped inside its original paddock")&&movingOriginalRecipient(f))return;
        throw waiting;
      }
    });
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-navigation",tickLimit=400)
  public void rancherWalksToDistantPaddockWorkWithActualNativeNavigation(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      var original=f.worker.getPos();var target=f.min.add(7,0,7);
      f.worker.setAiDisabled(false);
      c.assertTrue(!WorkerEngine.go(f.worker,target),"Distant original work target requires walking");
      f.eachTick(()->{
        if(!WorkerEngine.go(f.worker,target))return;
        c.assertTrue(f.worker.getPos().squaredDistanceTo(original)>1,"Native entity ticks physically moved the original worker");
        c.assertTrue(c.getWorld().getEntity(f.worker.getUuid())==f.worker,"Original worker reached work without replacement");
        f.complete();
      });
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-recipient-rest",tickLimit=400)
  public void rancherMovingRecipientRefusesBeforePaymentThenResumesAfterNativeFriction(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.BUCKET));Vec3d[] start={null};
      f.eachTick(()->{
        if(start[0]==null){
          try{f.order("milk",1);}catch(IllegalArgumentException waiting){
            if(waiting.getMessage().equals("Keep the registered recipient stopped inside its original paddock")&&movingOriginalRecipient(f))return;
            throw waiting;
          }
          start[0]=f.cart.getPos();
          // One deliberate invalid condition after admission, never a per-tick repair.
          f.cart.setVelocity(.08,0,0);
          c.assertTrue(movingOriginalRecipient(f),"Original recipient is genuinely moving inside its paddock");
          refuses(()->f.order("milk",2),"Keep the registered recipient stopped");
          refuses(f::step,"Keep the registered recipient stopped");
          if(f.count(Items.BUCKET)!=1||f.count(Items.MILK_BUCKET)!=0||RancherService.record(f.cart).getInt("remaining")!=1)throw new AssertionError("Moving-recipient refusal spent supplies or replaced the admitted order");
          return;
        }
        if(movingOriginalRecipient(f)){
          refuses(f::step,"Keep the registered recipient stopped");
          if(f.count(Items.BUCKET)!=1||f.count(Items.MILK_BUCKET)!=0||RancherService.record(f.cart).getInt("remaining")!=1)throw new AssertionError("Waiting for native rest changed physical supplies or the admitted order");
          return;
        }
        c.assertTrue(f.cart.getPos().squaredDistanceTo(start[0])>1e-6,"Actual native ticks moved the cart before it stopped");
        // The production checks still reject every other invalid condition.
        f.step();
        if(f.count(Items.BUCKET)!=0||f.count(Items.MILK_BUCKET)!=1||RancherService.record(f.cart).getInt("remaining")!=0)throw new AssertionError("Naturally stopped recipient did not receive exactly one native paid milk action");
        f.complete();
      });
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-recovery",tickLimit=400)
  public void rancherProvenActionRecoversAfterNativeEntityIoFailureWithoutReMilking(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.BUCKET,3));f.order("milk",1);var holder=f.authority();
      boolean[] fired={false};int[] nativeCalls={0};
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("native")&&after)nativeCalls[0]++;};
      RancherService.ioHook=(name,after)->{var op=holder.journal.getCompound("operation");if(!fired[0]&&name.equals("entity-read")&&after&&!op.isEmpty()&&op.getList("participants",10).getCompound(0).getString("stage").equals("applied")){fired[0]=true;throw new IOException("Injected after physical native action image");}};
      try{refuses(f::step,"Checked Rancher");}finally{RancherService.ioHook=(name,after)->{};RancherService.actionHook=(phase,animal,after)->{};}
      if(!fired[0]||!RancherService.locked(f.cart)||nativeCalls[0]!=1||privateCount(holder,Items.MILK_BUCKET)!=1)throw new AssertionError("Actual native milk lacks its saved private owner");
      f.worker.discard();RancherService.recover(c.getWorld(),holder);RancherService.recover(c.getWorld(),holder);
      if(f.count(Items.BUCKET)!=2||f.count(Items.MILK_BUCKET)!=1||RancherService.locked(f.cart))throw new AssertionError("Recovery repeated an action or lost retained cargo");
      f.cart.removeStack(NativeInventories.slot(f.cart,Items.MILK_BUCKET));RancherService.checkpoint(c.getWorld(),holder,RancherService.record(holder));
      var savedCart=diskEntity(f,f.cart.getUuid());var original=f.cart.getUuid();f.cart.discard();var fresh=EntityType.CHEST_MINECART.create(c.getWorld());fresh.readNbt(savedCart);f.spawn(fresh);RancherService.recover(c.getWorld(),holder);
      if(!fresh.getUuid().equals(original)||NativeInventories.count(fresh,Items.MILK_BUCKET)!=0||NativeInventories.count(fresh,Items.BUCKET)!=2)throw new AssertionError("Fresh recipient reconstruction replayed picked-up milk");f.complete();
    });
  }
  static final class NullDropActor extends RancherActor {
    int drops;
    NullDropActor(ServerWorld w,BlockPos at){super(w,at);}
    @Override public ItemEntity dropItem(ItemStack stack,boolean scatter,boolean retainOwnership){drops++;return null;}
  }
  static RancherCustodyEntity reloadHolder(Fixture f,RancherCustodyEntity original){
    var saved=diskEntity(f,original.getUuid());original.discard();
    RancherService.forgetRuntimeForRestart(f.c.getWorld());
    if(!RancherService.locked(f.animals.getFirst())||!RancherService.locked(f.cart))throw new AssertionError("Participants exposed before original saved holder loads");
    var fresh=VillageEntities.RANCHER_CUSTODY.create(f.c.getWorld());fresh.readNbt(saved);f.spawn(fresh);
    if(fresh.validated||!RancherService.locked(f.animals.getFirst()))throw new AssertionError("Loaded holder exposed unvalidated cargo");return fresh;
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-recovery",tickLimit=400)
  public void rancherFullRecipientRetainsNativeToolAndWoolWithoutADropFallback(TestContext c){
    var f=fixture(c,"sheep",2);
    await(f,()->{
      ((SheepEntity)f.animals.get(1)).setSheared(true);
      var shears=new ItemStack(Items.SHEARS);shears.setDamage(17);var opaque=new NbtCompound();opaque.putString("foreign:tool","retain");shears.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));f.cart.setStack(0,shears);
      f.order("wool",1);var holder=f.authority();var actor=new NullDropActor(c.getWorld(),holder.getBlockPos());holder.actor=actor;
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("native")&&after)for(int i=0;i<f.cart.size();i++)if(f.cart.getStack(i).isEmpty())f.cart.setStack(i,new ItemStack(Items.STONE,64));};
      try{f.step();}finally{RancherService.actionHook=(phase,animal,after)->{};}
      if(actor.drops!=0||privateCount(holder,Items.SHEARS)!=1||holder.transit.getDamage()!=18||!opaque.equals(holder.transit.get(DataComponentTypes.CUSTOM_DATA).copyNbt()))throw new AssertionError("Native tool lost through overflow, fallback or opaque metadata rewrite");
      var n=RancherService.record(holder);int wool=n.getCompound("lastAction").getInt("actualProduce");if(wool<1||wool>3)throw new AssertionError("No actual native wool receipt");
      // Save native owners, clear runtime caches, and load the public recipient
      // before reconstructing the real holder from its actual region image.
      var fresh=reloadHolder(f,holder);if(privateCount(fresh,Items.SHEARS)!=1)throw new AssertionError("Actual saved cargo missing after reload");
      f.cart.setStack(0,ItemStack.EMPTY);f.cart.setStack(1,ItemStack.EMPTY);f.cart.setStack(2,ItemStack.EMPTY);f.cart.setStack(3,ItemStack.EMPTY);
      RancherService.recover(c.getWorld(),fresh);RancherService.recover(c.getWorld(),fresh);
      int total=0;for(var item:Registries.ITEM)if(Registries.ITEM.getId(item).getPath().endsWith("_wool"))total+=f.count(item)+privateCount(fresh,item);
      if(f.count(Items.SHEARS)!=1||total!=wool||!fresh.cargoEmpty()||RancherService.locked(f.cart))throw new AssertionError("Overflow reload duplicated or lost physical delivery");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-recovery",tickLimit=800)
  public void rancherFirstParentOnlyRecoversSpentFeedWithoutReplayOrInventedBirth(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.WHEAT,6));f.order("breed",1);var holder=f.authority();int[] entered={0};
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("native")&&!after&&++entered[0]==2)throw new IllegalArgumentException("Injected before second native parent");};
      try{refuses(f::step,"Injected before second");}finally{RancherService.actionHook=(phase,animal,after)->{};}
      RancherService.recover(c.getWorld(),holder);RancherService.recover(c.getWorld(),holder);
      var n=RancherService.record(holder);var pair=n.getCompound("births").getCompound("pair");
      if(!pair.getBoolean("partial")||pair.getCompound("fed").getSize()!=1||n.getInt("remaining")!=0||f.count(Items.WHEAT)!=5||f.animals.stream().filter(AnimalEntity::isInLove).count()!=1||!holder.cargoEmpty())throw new AssertionError("Partial attempt replayed, refunded or lost unused native feed");
      var first=(AnimalEntity)c.getWorld().getEntity(pair.getUuid("first"));var second=(AnimalEntity)c.getWorld().getEntity(pair.getUuid("second"));
      if(RancherService.permitBirth(first,second)||RancherService.permitBirth(second,first)||holder.journal.contains("nativeBirth"))throw new AssertionError("Partial native pair bypassed cancellation when caller order reversed");
      refuses(()->f.order("breed",1),"paid native attempt");
      f.eachTick(()->{
        if(f.animals.stream().anyMatch(AnimalEntity::isInLove))return;
        RancherService.recover(c.getWorld(),holder);var settled=RancherService.record(holder);
        if(!settled.getCompound("births").isEmpty()||RancherService.population(c.getWorld(),settled).size()!=2||f.count(Items.WHEAT)!=5)throw new AssertionError("Native love expiry invented a child/refund");
        // During the native love timer a cow can nudge the chest cart.
        // Park the same cart before placing a new order, after checking recovery.
        f.cart.setVelocity(Vec3d.ZERO);
        f.order("breed",1);f.complete();
      });
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-recovery",tickLimit=400)
  public void rancherMissingRecipientAndStaffCannotLoseMilkOrAuthorizeReplacementReplay(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.BUCKET,2));f.order("milk",1);var holder=f.authority();var authorizer=holder.journal.getUuid("authorizedBy");
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("native")&&after)f.cart.discard();};
      try{f.step();}finally{RancherService.actionHook=(phase,animal,after)->{};}
      // An absent recipient never becomes a new empty cart with replay rights.
      f.worker.kill();RancherService.recover(c.getWorld(),holder);
      if(privateCount(holder,Items.MILK_BUCKET)!=1||privateCount(holder,Items.BUCKET)!=1)throw new AssertionError("Missing staff/cart lost actual native inventory");
      var replacement=EntityType.CHEST_MINECART.create(c.getWorld());replacement.refreshPositionAndAngles(f.min.getX()+2.5,f.min.getY(),f.min.getZ()+2.5,0,0);replacement.setNoGravity(true);f.spawn(replacement);
      refuses(()->RancherService.bindRecipient(c.getWorld(),holder,replacement,UUID.randomUUID()),"authorizing player");
      RancherService.bindRecipient(c.getWorld(),holder,replacement,authorizer);RancherService.recover(c.getWorld(),holder);
      if(NativeInventories.count(replacement,Items.MILK_BUCKET)!=1||NativeInventories.count(replacement,Items.BUCKET)!=1||!holder.cargoEmpty())throw new AssertionError("Explicit recipient transfer repeated/lost output");
      var successor=VillageEntities.WORKER.create(c.getWorld());successor.role("rancher");successor.refreshPositionAndAngles(f.worker.getX(),f.worker.getY(),f.worker.getZ(),0,0);successor.setAiDisabled(true);f.spawn(successor);
      var resident=new JsonObject();resident.addProperty("uuid",successor.getUuidAsString());var bed=f.min.add(2,0,10);c.getWorld().setBlockState(bed,Blocks.RED_BED.getDefaultState());resident.addProperty("bed",bed.asLong());f.town.getAsJsonArray("residents").add(resident);successor.membership(f.town);
      refuses(()->RancherService.reassign(c.getWorld(),f.town,successor,holder,authorizer),"station");
      successor.work.putLong("station",f.worker.work.getLong("station"));successor.work.putString("stationType","minecraft:hay_block");
      RancherService.reassign(c.getWorld(),f.town,successor,holder,authorizer);
      if(RancherService.assigned(c.getWorld(),f.worker)||!RancherService.assigned(c.getWorld(),successor)||!RancherService.record(holder).getUuid("staff").equals(successor.getUuid()))throw new AssertionError("Housed staff transfer lost original custody identity");
      RancherService.retire(c.getWorld(),holder,authorizer);
      if(RancherService.assigned(c.getWorld(),successor)||!RancherService.record(holder).getString("state").equals("retired"))throw new AssertionError("Settled retirement did not tombstone authority");
      var index=RancherIndex.open(c.getWorld());index.register(successor.getUuidAsString(),replacement.getUuid(),f.min.asLong(),f.animals.stream().map(Entity::getUuidAsString).toList());
      RancherService.recover(c.getWorld(),holder);
      if(index.get(successor.getUuidAsString()).containsUuid("custody")||NativeInventories.count(replacement,Items.MILK_BUCKET)!=1)throw new AssertionError("Old retired generation overwrote reauthorization");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-recovery",tickLimit=400)
  public void rancherKnownNativeDeathsAreNotUnloadedStockOrReusableIdentities(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.order("milk",1);var holder=f.authority();var dead=f.animals.getFirst();dead.kill();RancherService.recover(c.getWorld(),holder);
      var index=RancherIndex.open(c.getWorld());if(!index.knownDead(dead.getUuid())||RancherService.record(holder).getCompound("animals").contains(dead.getUuidAsString()))throw new AssertionError("Actual native death did not retire stock identity");
      RancherService.retire(c.getWorld(),holder,holder.journal.getUuid("authorizedBy"));
      NbtCompound nativeBefore;try{nativeBefore=CustodyJournal.read(index.path);}catch(IOException failure){throw new AssertionError("Cannot read original checked index",failure);}
      refuses(()->index.register(f.worker.getUuidAsString(),f.cart.getUuid(),f.min.asLong(),List.of(dead.getUuidAsString())),"Checked Rancher registration");
      try{if(RancherIndex.open(c.getWorld())!=index||!nativeBefore.equals(CustodyJournal.read(index.path))||!index.knownDead(dead.getUuid())||!index.get(f.worker.getUuidAsString()).isEmpty())throw new AssertionError("Rejected dead identity poisoned or changed the original checked native index");}catch(IOException failure){throw new AssertionError("Cannot reread original checked index",failure);}f.complete();
    });
  }

  static void milkBoundaryReload(TestContext c,String boundary,boolean afterBoundary){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.BUCKET,2));f.order("milk",1);var holder=f.authority();var holderId=holder.getUuid();var cartId=f.cart.getUuid();
      boolean[] armed={false},fired={false};
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("native")&&after)armed[0]=true;};
      RancherService.ioHook=(name,after)->{if(armed[0]&&name.equals(boundary)&&after==afterBoundary){fired[0]=true;throw new IOException("Persistent native boundary failure");}};
      try{refuses(f::step,"Checked Rancher");}finally{RancherService.ioHook=(name,after)->{};RancherService.actionHook=(phase,animal,after)->{};}
      if(!fired[0])throw new AssertionError("Requested native boundary did not fire");
      // Discard ALL in-memory participants. Reconstruct ONLY actual stored
      // region entities, including original animal state, cargo and UUIDs.
      var stored=disk(f).getList("Entities",10).copy();
      for(var entity:c.getWorld().getEntitiesByClass(Entity.class,RancherService.chunkBox(holder),Entity::isAlive))entity.discard();
      RancherService.forgetRuntimeForRestart(c.getWorld());RancherCustodyEntity fresh=null;ChestMinecartEntity recipient=null;var animals=new ArrayList<AnimalEntity>();NbtCompound savedHolder=null;
      for(var raw:stored){var n=(NbtCompound)raw;if(n.getUuid("UUID").equals(holderId)){savedHolder=n;continue;}var entity=Registries.ENTITY_TYPE.get(Identifier.of(n.getString("id"))).create(c.getWorld());entity.readNbt(n);f.spawn(entity);if(entity.getUuid().equals(cartId))recipient=(ChestMinecartEntity)entity;if(entity instanceof AnimalEntity a)animals.add(a);}
      if(savedHolder==null||recipient==null||animals.size()!=2||!RancherService.locked(recipient)||animals.stream().anyMatch(a->!RancherService.locked(a)))throw new AssertionError("Reload ordering lost persisted hold or physical participants");
      fresh=VillageEntities.RANCHER_CUSTODY.create(c.getWorld());fresh.readNbt(savedHolder);f.spawn(fresh);
      RancherService.recover(c.getWorld(),fresh);RancherService.recover(c.getWorld(),fresh);
      int buckets=NativeInventories.count(recipient,Items.BUCKET)+privateCount(fresh,Items.BUCKET),milk=NativeInventories.count(recipient,Items.MILK_BUCKET)+privateCount(fresh,Items.MILK_BUCKET);
      if(buckets+milk!=2||milk>1||RancherService.locked(recipient)||fresh.journal.contains("operation"))throw new AssertionError("Whole-region recovery duplicated/lost actual buckets or replayed milk");
      // The first failed image may precede the native call. Recovery cancels
      // rather than replaying that call; a new order is an explicit later act.
      f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-boundaries",tickLimit=400)
  public void rancherWholeRegionEntityWriteBefore(TestContext c){milkBoundaryReload(c,"entity-write",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-boundaries",tickLimit=400)
  public void rancherWholeRegionEntityWriteAfter(TestContext c){milkBoundaryReload(c,"entity-write",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-boundaries",tickLimit=400)
  public void rancherWholeRegionEntitySyncBefore(TestContext c){milkBoundaryReload(c,"entity-sync",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-boundaries",tickLimit=400)
  public void rancherWholeRegionEntitySyncAfter(TestContext c){milkBoundaryReload(c,"entity-sync",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-boundaries",tickLimit=400)
  public void rancherWholeRegionEntityDirectoryForceBefore(TestContext c){milkBoundaryReload(c,"entity-directory-force",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-boundaries",tickLimit=400)
  public void rancherWholeRegionEntityDirectoryForceAfter(TestContext c){milkBoundaryReload(c,"entity-directory-force",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-boundaries",tickLimit=400)
  public void rancherWholeRegionEntityReadBefore(TestContext c){milkBoundaryReload(c,"entity-read",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-boundaries",tickLimit=400)
  public void rancherWholeRegionEntityReadAfter(TestContext c){milkBoundaryReload(c,"entity-read",true);}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-recovery-birth",tickLimit=800)
  public void rancherSecondParentPostActionFailureKeepsBothPaidNativeActionsWithoutRefeeding(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.WHEAT,6));f.order("breed",1);var holder=f.authority();int[] completed={0};
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("native")&&after&&++completed[0]==2)throw new IllegalArgumentException("Injected after second native parent");};
      try{refuses(f::step,"Injected after second");}finally{RancherService.actionHook=(phase,animal,after)->{};}
      RancherService.recover(c.getWorld(),holder);RancherService.recover(c.getWorld(),holder);
      var pair=holder.journal.getCompound("births").getCompound("pair");
      if(pair.getBoolean("partial")||pair.getCompound("fed").getSize()!=2||f.count(Items.WHEAT)!=4||f.animals.stream().anyMatch(a->!a.isInLove()))throw new AssertionError("Second-parent completion was replayed/refunded or discarded");
      f.eachTick(()->{
        var receipt=holder.journal.getCompound("lastAction");if(!receipt.getString("action").equals("birth"))return;
        var child=c.getWorld().getEntity(receipt.getUuid("child"));
        if(!(child instanceof CowEntity cow)||!cow.isBaby()||f.count(Items.WHEAT)!=4||f.animals.stream().anyMatch(a->a.getBreedingAge()<=0)||holder.journal.getInt("remaining")!=0)throw new AssertionError("Recovered paid native mating did not preserve actual offspring/cooldowns/feed");f.complete();
      });
    });
  }

  static void assertRefusedBothOrders(AnimalEntity first,AnimalEntity second,RancherCustodyEntity holder,String reason){
    var before=holder.journal.copy();
    if(RancherService.permitBirth(first,second)||RancherService.permitBirth(second,first)||!before.equals(holder.journal))throw new AssertionError("Native caller order bypassed "+reason);
  }
  static void realFixtureFeed(ServerWorld w,AnimalEntity animal,BlockPos at){
    var actor=new RancherActor(w,at);actor.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,new ItemStack(Items.WHEAT));animal.interactMob(actor,net.minecraft.util.Hand.MAIN_HAND);
    if(!actor.getMainHandStack().isEmpty()||!animal.isInLove())throw new AssertionError("Fixture player feed did not perform the real native action");
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-pair-guards",tickLimit=400)
  public void rancherReversedUnmanagedAndForeignParentsCannotBypassCustody(TestContext c){
    var f=fixture(c,"cow",2);var foreign=fixture(c,"cow",2);boolean[] checked={false};
    await(f,()->f.eachTick(()->{
      if(checked[0])return;try{RouteEntityIO.validate(c.getWorld(),foreign.cart);}catch(IOException loading){return;}checked[0]=true;
      f.cart.setStack(0,new ItemStack(Items.WHEAT,6));foreign.cart.setStack(0,new ItemStack(Items.WHEAT,6));f.order("breed",1);foreign.order("breed",1);f.step();foreign.step();
      var holder=f.authority();var other=foreign.authority();var original=f.animals.getFirst();var outside=EntityType.COW.create(c.getWorld());outside.setBreedingAge(0);outside.refreshPositionAndAngles(original.getX(),original.getY(),original.getZ()+1,0,0);f.spawn(outside);realFixtureFeed(c.getWorld(),outside,f.min);
      assertRefusedBothOrders(outside,original,holder,"unmanaged player-fed first/second parent");
      var foreignParent=foreign.animals.getFirst();foreignParent.refreshPositionAndAngles(original.getX(),original.getY(),original.getZ()+1,0,0);
      assertRefusedBothOrders(foreignParent,original,holder,"foreign managed first/second parent");
      if(other.journal.contains("nativeBirth")||f.count(Items.WHEAT)!=4||foreign.count(Items.WHEAT)!=4)throw new AssertionError("Rejected cross-custody mating changed real feed or foreign receipt");
      // A missing loaded holder is still managed according to the checked
      // index. Neither caller direction may treat it as an unmanaged pair.
      other.discard();assertRefusedBothOrders(foreignParent,foreign.animals.get(1),holder,"missing original managed holder");
      foreign.cleanup();f.complete();
    }));
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-pair-guards",tickLimit=400)
  public void rancherReversedWrongPairProtectionAndHeadroomKeepNativeGuards(TestContext c){
    var f=fixture(c,"cow",3);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.WHEAT,6));f.order("breed",1);f.step();var holder=f.authority();var pair=holder.journal.getCompound("births").getCompound("pair");
      var first=(AnimalEntity)c.getWorld().getEntity(pair.getUuid("first"));var second=(AnimalEntity)c.getWorld().getEntity(pair.getUuid("second"));var third=f.animals.stream().filter(a->a!=first&&a!=second).findFirst().orElseThrow();realFixtureFeed(c.getWorld(),third,f.min);
      assertRefusedBothOrders(third,second,holder,"wrong pair in the same custody");
      first.setCustomName(Text.literal("Player protected parent"));assertRefusedBothOrders(second,first,holder,"newly protected paid parent");first.setCustomName(null);
      var n=RancherService.record(holder);n.putInt("limit",3);RancherService.checkpoint(c.getWorld(),holder,n);assertRefusedBothOrders(second,first,holder,"actual local population headroom");
      if(f.count(Items.WHEAT)!=4||RancherService.population(c.getWorld(),holder.journal).size()!=3)throw new AssertionError("Rejected native mating created offspring or re-fed stock");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-reversed-ai",tickLimit=800)
  public void rancherReversedNativeAiCallerRecordsActualChildAndCooldowns(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.WHEAT,6));f.order("breed",1);f.step();var holder=f.authority();var pair=holder.journal.getCompound("births").getCompound("pair");var paidFirst=pair.getUuid("first");var paidSecond=pair.getUuid("second");
      // Only the second paid parent's native mating AI runs. Do not call
      // breed(), force-spawn a child, or edit native love/cooldown timers.
      ((AnimalEntity)c.getWorld().getEntity(paidFirst)).setAiDisabled(true);
      f.eachTick(()->{
        var receipt=holder.journal.getCompound("lastAction");if(!receipt.getString("action").equals("birth"))return;
        var child=c.getWorld().getEntity(receipt.getUuid("child"));
        if(!receipt.getUuid("first").equals(paidSecond)||!receipt.getUuid("second").equals(paidFirst)||!(child instanceof CowEntity cow)||!cow.isBaby()||!holder.journal.getCompound("animals").contains(child.getUuidAsString())||holder.journal.getInt("remaining")!=0||f.count(Items.WHEAT)!=4||f.animals.stream().anyMatch(a->a.getBreedingAge()<=0))throw new AssertionError("Reversed real native AI birth lost original custody/receipt/feed/cooldowns");f.complete();
      });
    });
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-birth",tickLimit=800)
  public void rancherMixedNativeFoodsKeepCombinedReserveAndRealAiBirth(TestContext c){
    var f=fixture(c,"pig",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.CARROT));f.cart.setStack(1,new ItemStack(Items.POTATO,3));f.order("breed",1);f.step();
      if(f.count(Items.CARROT)!=0||f.count(Items.POTATO)!=2||f.animals.stream().anyMatch(a->!a.isInLove()))throw new AssertionError("Mixed actual species foods were not consumed once above the combined reserve");
      f.eachTick(()->{var n=RancherService.record(f.cart);if(!n.getCompound("births").isEmpty())return;
        var receipt=n.getCompound("lastAction");if(!receipt.getString("action").equals("birth")||!(c.getWorld().getEntity(receipt.getUuid("child")) instanceof PigEntity child)||!child.isBaby()||f.count(Items.POTATO)!=2||f.animals.stream().anyMatch(a->a.getBreedingAge()<=0))throw new AssertionError("Mixed feed lost real offspring, native cooldowns or reserved supplies");f.complete();});
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native",tickLimit=400)
  public void rancherReserveInterferenceBeforeSecondFeedSettlesOnlyPaidParent(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.WHEAT,6));f.order("breed",1);var holder=f.authority();int[] inputs={0};ItemStack[] removed={ItemStack.EMPTY};
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("input")&&!after&&++inputs[0]==2)removed[0]=f.cart.removeStack(NativeInventories.slot(f.cart,Items.WHEAT),3);};
      try{refuses(f::step,"feed reserve");}finally{RancherService.actionHook=(phase,animal,after)->{};}
      RancherService.recover(c.getWorld(),holder);var n=RancherService.record(holder);
      if(removed[0].getCount()!=3||f.count(Items.WHEAT)!=2||f.animals.stream().filter(AnimalEntity::isInLove).count()!=1||!n.getCompound("births").getCompound("pair").getBoolean("partial")||n.getInt("remaining")!=0)throw new AssertionError("Changed reserve paid the second input or repeated/refunded the first");
      assertRefusedBothOrders(f.animals.get(0),f.animals.get(1),holder,"partial reserve cancellation");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native",tickLimit=400)
  public void rancherNewlyNamedCowRefusesBeforeBucketDebitAndNativeMilk(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.BUCKET));f.order("milk",1);var holder=f.authority();
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("input")&&!after)animal.setCustomName(Text.literal("Player protected cow"));};
      try{refuses(f::step,"Named");}finally{RancherService.actionHook=(phase,animal,after)->{};}
      RancherService.recover(c.getWorld(),holder);
      if(f.count(Items.BUCKET)!=1||f.count(Items.MILK_BUCKET)!=0||privateCount(holder,Items.MILK_BUCKET)!=0||f.animals.stream().noneMatch(Entity::hasCustomName))throw new AssertionError("New animal protection consumed bucket or performed native milk action");f.complete();
    });
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native",tickLimit=400)
  public void rancherProtectionAfterPrivateBucketDebitRetainsActualInputWithoutMilk(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      var bucket=new ItemStack(Items.BUCKET);var opaque=new NbtCompound();opaque.putString("foreign:input","original bucket");bucket.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));f.cart.setStack(0,bucket.copy());f.order("milk",1);var holder=f.authority();
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("native")&&!after)animal.setCustomName(Text.literal("Protected after debit"));};
      try{refuses(f::step,"Named");}finally{RancherService.actionHook=(phase,animal,after)->{};}
      RancherService.recover(c.getWorld(),holder);RancherService.recover(c.getWorld(),holder);
      int slot=NativeInventories.slot(f.cart,Items.BUCKET);
      if(slot<0||!ItemStack.areEqual(bucket,f.cart.getStack(slot))||f.count(Items.MILK_BUCKET)!=0||!holder.cargoEmpty()||holder.journal.contains("operation"))throw new AssertionError("Post-debit protection lost metadata/input, milked, or repeated recovery");f.complete();
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native",tickLimit=400)
  public void rancherStationLossAfterPrivateFeedDebitDoesNotApplyNativeLove(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.WHEAT,4));f.order("breed",1);var holder=f.authority();
      RancherService.actionHook=(phase,animal,after)->{if(phase.equals("native")&&!after)c.getWorld().setBlockState(BlockPos.fromLong(f.worker.work.getLong("station")),Blocks.AIR.getDefaultState());};
      try{refuses(f::step,"station");}finally{RancherService.actionHook=(phase,animal,after)->{};}
      RancherService.recover(c.getWorld(),holder);RancherService.recover(c.getWorld(),holder);
      if(f.count(Items.WHEAT)!=4||f.animals.stream().anyMatch(AnimalEntity::isInLove)||!holder.cargoEmpty()||holder.journal.contains("operation"))throw new AssertionError("Post-debit station loss fed stock, lost actual input or replayed recovery");f.complete();
    });
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="rancher-native-pair-guards",tickLimit=400)
  public void rancherPaidParentsCannotMateAfterStaffSiteOrRecipientLoss(TestContext c){
    var f=fixture(c,"cow",2);
    await(f,()->{
      f.cart.setStack(0,new ItemStack(Items.WHEAT,4));f.order("breed",1);f.step();var holder=f.authority();var first=f.animals.get(0);var second=f.animals.get(1);
      var station=BlockPos.fromLong(f.worker.work.getLong("station"));c.getWorld().setBlockState(station,Blocks.AIR.getDefaultState());assertRefusedBothOrders(first,second,holder,"lost station after native payment");c.getWorld().setBlockState(station,Blocks.HAY_BLOCK.getDefaultState());
      var resident=f.town.getAsJsonArray("residents").get(0).getAsJsonObject();var bed=BlockPos.fromLong(resident.get("bed").getAsLong());c.getWorld().setBlockState(bed,Blocks.AIR.getDefaultState());assertRefusedBothOrders(first,second,holder,"lost home after native payment");c.getWorld().setBlockState(bed,Blocks.RED_BED.getDefaultState());
      var wall=f.min.add(-1,0,2);c.getWorld().setBlockState(wall,Blocks.AIR.getDefaultState());assertRefusedBothOrders(first,second,holder,"open enclosure after native payment");c.getWorld().setBlockState(wall,Blocks.OAK_FENCE.getDefaultState());
      refuses(()->f.worker.role("farmer"),"Retire or explicitly reassign");
      if(!f.worker.role().equals("rancher"))throw new AssertionError("Public reassignment guard changed active custody staff");
      var savedStaff=new NbtCompound();f.worker.writeNbt(savedStaff);var staleStaff=savedStaff.copy();staleStaff.putString("living_villages:role","farmer");
      // Native saved-data loading deliberately bypasses the public setter. Keep
      // both guards: normal reassignment refuses, and stale native staff cannot mate.
      try{f.worker.readNbt(staleStaff);if(!f.worker.role().equals("farmer"))throw new AssertionError("Native stale-role setup did not apply");assertRefusedBothOrders(first,second,holder,"stale native staff assignment after payment");}
      finally{f.worker.readNbt(savedStaff);}
      f.cart.discard();assertRefusedBothOrders(first,second,holder,"missing recipient after native payment");
      if(holder.journal.contains("nativeBirth")||f.animals.stream().anyMatch(a->!a.isInLove())||privateCount(holder,Items.WHEAT)!=0)throw new AssertionError("Mating refusal replayed native inputs or changed love state");f.complete();
    });
  }

}

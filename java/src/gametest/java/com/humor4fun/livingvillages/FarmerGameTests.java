package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import net.minecraft.world.chunk.PalettedContainer;

/** Real world, inventory, loot, chunk IO and fresh native participant reconstruction. */
public class FarmerGameTests implements FabricGameTest {
  static BlockPos site(TestContext c, int offset) {
    var anchor=c.getAbsolutePos(new BlockPos(1,3,1)).east(70000+offset*64);
    var site=new ChunkPos(anchor).getStartPos().withY(anchor.getY()).add(6,0,6);
    c.getWorld().getChunk(site);
    for(var p:FarmerOrders.cells(site)){c.getWorld().setBlockState(p.down(),Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE,7));c.getWorld().setBlockState(p,Blocks.AIR.getDefaultState());}
    c.getWorld().setBlockState(site.down(),Blocks.WATER.getDefaultState());
    return site;
  }
  static NbtCompound entry(TestContext c, BlockPos site, String owner) {
    var w=c.getWorld();var at=site.east(4);w.setBlockState(at,Blocks.BARREL.getDefaultState());
    var e=FarmerFieldCustody.create(w,site,at);e.putString("plan",FarmerPlan.create("wheat",2,24,false).toString());e.putString("crop","wheat");
    FarmerFieldCustody.save(w,site,owner,e);return e;
  }
  static NbtCompound disk(TestContext c, BlockPos site) {
    return ((net.minecraft.world.storage.StorageIoWorker)c.getWorld().getChunkManager().getChunkIoWorker()).readChunkData(new ChunkPos(site)).join().orElseThrow();
  }
  static void reloadStore(TestContext c, BlockPos store, NbtCompound saved) {
    var w=c.getWorld();boolean found=false;
    for(var raw:saved.getList("block_entities",10)){
      var n=(NbtCompound)raw;
      if(n.getInt("x")==store.getX()&&n.getInt("y")==store.getY()&&n.getInt("z")==store.getZ()){
        var fresh=BlockEntity.createFromNbt(store,w.getBlockState(store),n,w.getRegistryManager());
        if(fresh==null)throw new AssertionError("Native stored participant missing");
        w.removeBlockEntity(store);w.addBlockEntity(fresh);found=true;
      }
    }
    if(!found)throw new AssertionError("Independent native store image absent");
    ((AttachmentTarget)w.getWorldChunk(store)).setAttached(NativeStoreCustody.RECEIPTS,saved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(NativeStoreCustody.RECEIPTS_ID).copy());
  }
  static void reload(TestContext c, BlockPos site, BlockPos target, NbtCompound saved) {
    var w=c.getWorld();var store=site.east(4);
    reloadStore(c,store,saved);
    var codec=PalettedContainer.createPalettedContainerCodec(Block.STATE_IDS,BlockState.CODEC,PalettedContainer.PaletteProvider.BLOCK_STATE,Blocks.AIR.getDefaultState());
    for(var raw:saved.getList("sections",10)){var n=(NbtCompound)raw;if(n.getByte("Y")==Math.floorDiv(target.getY(),16)){
      var palette=codec.parse(NbtOps.INSTANCE,n.get("block_states")).getOrThrow();w.setBlockState(target,palette.get(target.getX()&15,target.getY()&15,target.getZ()&15));
    }}
    ((AttachmentTarget)w.getWorldChunk(site)).setAttached(FarmerFieldCustody.FIELDS,saved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(FarmerFieldCustody.ID).copy());
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="farmer-proof",tickLimit=400)
  public void farmerEveryNativeChunkBoundaryRetainsOneHarvestAndNeverReplaysAfterThirdRecipient(TestContext c) throws Exception {
    var w=c.getWorld();int ordinal=0;
    for(int write=1;write<=3;write++)for(String boundary:List.of("write","sync","directory-force","read"))for(boolean post:List.of(false,true)){
      var site=site(c,ordinal++);String owner=UUID.randomUUID().toString();var e=entry(c,site,owner);var at=site.west(2).north(2);var inv=FarmerFieldCustody.store(w,e);
      inv.setStack(0,new ItemStack(Items.WHEAT_SEEDS,24));
      var keepsake=new ItemStack(Items.DIAMOND_HOE);keepsake.setDamage(71);keepsake.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Farmer's heirloom"));
      var custom=new NbtCompound();custom.putString("foreign:addon","opaque field inventory");keepsake.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(custom));inv.setStack(20,keepsake.copy());
      w.setBlockState(at,Blocks.WHEAT.getDefaultState().with(CropBlock.AGE,7));NativeStoreCustody.persist(w,site);
      var planned=FarmerFieldCustody.copy(inv);var drops=Block.getDroppedStacks(w.getBlockState(at),w,at,null,null,ItemStack.EMPTY);
      if(!NativeInventories.add(planned,drops))throw new AssertionError();
      var next=e.copy();var p=FarmerOrders.plan(e);p.addProperty("progress",1);next.putString("plan",p.toString());
      int targetWrite=write;int[] writes={0};
      CustodyJournal.IOHook hook=(name,after)->{if(name.equals("write")&&!after)writes[0]++;if(writes[0]==targetWrite&&name.equals(boundary)&&after==post)throw new IOException("Injected field "+name);};
      try{FarmerFieldCustody.begin(w,site,owner,e,at,w.getBlockState(at),Blocks.AIR.getDefaultState(),FarmerFieldCustody.copy(inv),planned,true,next,hook);throw new AssertionError("Fault not reached");}catch(IOException expected){}
      if(NativeInventories.count(inv,Items.WHEAT)!=0)throw new AssertionError("Unproven public harvest escaped");
      if(!ItemStack.areEqual(inv.getStack(20),keepsake))throw new AssertionError("Unrelated native metadata changed");
      // Reconstruct fresh inventories, block palette and receipt from actual saved chunk NBT.
      var saved=disk(c,site);reload(c,site,at,saved);var canonical=FarmerFieldCustody.get(w,site,owner);
      if(canonical.contains("pending"))FarmerFieldCustody.recover(w,site,owner,canonical,(name,after)->{});
      var output=FarmerFieldCustody.store(w,FarmerFieldCustody.get(w,site,owner));
      int wheat=NativeInventories.count(output,Items.WHEAT);
      // A write-before-debit fault may restore the unharvested crop. It has no output.
      if(w.getBlockState(at).isOf(Blocks.WHEAT)&&wheat!=0)throw new AssertionError("Crop and output both owned");
      // Real production depot custody, then actual native third-recipient
      // pickup BEFORE the depot WAL reaches done. Each participant has a
      // separate chunk and independently restored checked native NBT file.
      FarmerFieldIndex.open(w).register(owner,site.asLong());
      var depotAt=site.south(36);var recipientAt=site.south(68);
      for(var store:List.of(depotAt,recipientAt)){w.getChunk(store);w.setBlockState(store,Blocks.BARREL.getDefaultState());}
      var directory=Files.createTempDirectory("lv-farmer-third-recipient-");
      var walFile=directory.resolve("depot-wal.nbt");var journal=new CustodyJournal(walFile);String delivery=null;
      if(wheat>0){
        delivery=journal.issue();var adapter=new NativeStoreCustody(w,delivery,journal);
        var transfer=adapter.prepare(site.east(4),NativeInventories.slot(output,Items.WHEAT),depotAt,0);
        NativeCustody.begin(delivery,transfer,journal::put,adapter);
        NativeCustody.recover(delivery,journal.get(delivery),false,journal::put,adapter); // extract -> owned
        NativeCustody.recover(delivery,journal.get(delivery),false,journal::put,adapter); // private proof -> public credit; WAL still admit
        if(!journal.get(delivery).getString("phase").equals("admit"))throw new AssertionError("Pickup must precede WAL terminal commit");
        NativeInventories.move(NativeInventories.at(w,depotAt),NativeInventories.at(w,recipientAt),0,64);
      }
      // Recipient can save first; source and depot can save in either order.
      var recipientFile=directory.resolve("recipient.nbt");var fieldFile=directory.resolve("field.nbt");var depotFile=directory.resolve("depot.nbt");
      CustodyJournal.write(recipientFile,NativeStoreCustody.persist(w,recipientAt));
      if(ordinal%2==0){CustodyJournal.write(fieldFile,NativeStoreCustody.persist(w,site));CustodyJournal.write(depotFile,NativeStoreCustody.persist(w,depotAt));}
      else {CustodyJournal.write(depotFile,NativeStoreCustody.persist(w,depotAt));CustodyJournal.write(fieldFile,NativeStoreCustody.persist(w,site));}
      for(int restart=0;restart<6;restart++){
        // Every read below creates NEW native NBT and block entities. Never use
        // the previous RAM recipient or restore a shared checkpoint projection.
        reload(c,site,at,CustodyJournal.read(fieldFile));
        reloadStore(c,depotAt,CustodyJournal.read(depotFile));reloadStore(c,recipientAt,CustodyJournal.read(recipientFile));
        FarmerFieldIndex.forget(w);var reopenedIndex=FarmerFieldIndex.open(w);
        if(reopenedIndex.site(owner)==null||reopenedIndex.site(owner)!=site.asLong())throw new AssertionError("Reopened native field index lost owner");
        var reopenedWal=new CustodyJournal(walFile);
        if(delivery!=null)NativeCustody.recover(delivery,reopenedWal.get(delivery),false,reopenedWal::put,new NativeStoreCustody(w,delivery,reopenedWal));
        FarmerFieldCustody.recover(w,site,owner,FarmerFieldCustody.get(w,site,owner),(name,after)->{});
        if(canonical.contains("pending"))try{FarmerFieldCustody.recover(w,site,owner,canonical,(name,after)->{});throw new AssertionError("Stale field pending accepted after pickup/restart");}catch(IllegalArgumentException expected){}
        if(NativeInventories.count(NativeInventories.at(w,site.east(4)),Items.WHEAT)!=0||NativeInventories.count(NativeInventories.at(w,depotAt),Items.WHEAT)!=0||NativeInventories.count(NativeInventories.at(w,recipientAt),Items.WHEAT)!=wheat)throw new AssertionError("Independent recipient/field/depot/WAL restart lost or replayed native harvest");
        if(!ItemStack.areEqual(NativeInventories.at(w,site.east(4)).getStack(20),keepsake))throw new AssertionError("Native metadata changed across independent restart");
      }
    }
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="farmer-equipment",tickLimit=400)
  public void farmerConfiguredEngineConsumesNativeWaterHoeSeedsAndRotatesOnlyAfterMatureHarvest(TestContext c) {
    var w=c.getWorld();var site=site(c,100);var store=site.east(4);w.setBlockState(store,Blocks.BARREL.getDefaultState());
    var worker=VillageEntities.WORKER.create(w);worker.role("farmer");var at=site.west(2).north(2);worker.refreshPositionAndAngles(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);w.spawnEntity(worker);
    worker.work.putLong("site",site.asLong());worker.work.putLong("store",store.asLong());
    var town=new JsonObject();var residents=new JsonArray();var resident=new JsonObject();resident.addProperty("uuid",worker.getUuidAsString());var bed=site.east(6);w.setBlockState(bed,Blocks.RED_BED.getDefaultState());resident.addProperty("bed",bed.asLong());residents.add(resident);town.add("residents",residents);town.addProperty("id",UUID.randomUUID().toString());worker.membership(town);
    var foreignHome=town.deepCopy();foreignHome.addProperty("id",UUID.randomUUID().toString());
    if(!FarmerOrders.housed(w,town,worker)||FarmerOrders.housed(w,foreignHome,worker))throw new AssertionError("Farmer borrowed another native settlement's home provenance");
    var inv=NativeInventories.at(w,store);inv.setStack(0,new ItemStack(Items.WATER_BUCKET));inv.setStack(1,new ItemStack(Items.IRON_HOE));inv.setStack(2,new ItemStack(Items.WHEAT_SEEDS,32));inv.setStack(3,new ItemStack(Items.CARROT,32));
    w.setBlockState(site.down(),Blocks.DIRT.getDefaultState());w.setBlockState(at.down(),Blocks.DIRT.getDefaultState());
    FarmerOrders.configure(w,town,worker,FarmerPlan.create("wheat,carrot",1,24,false));
    // Loading a remote field chunk does not create safe public store access.
    // Exercise the actual production refusal before supplying real footing.
    var untouched=FactionCustody.inventoryNbt(inv,w.getRegistryManager());
    try{FarmerOrders.step(w,town,worker);throw new AssertionError("Unsupported standing space accepted");}
    catch(IllegalArgumentException expected){if(!expected.getMessage().equals("Store needs a clear standing space"))throw expected;}
    if(!untouched.equals(FactionCustody.inventoryNbt(inv,w.getRegistryManager()))||!w.getBlockState(site.down()).isOf(Blocks.DIRT)||FarmerFieldCustody.get(w,site,worker.getUuidAsString()).contains("pending"))throw new AssertionError("Unsafe access spent native supplies or began field custody");
    var standing=store.west();w.setBlockState(standing.down(),Blocks.STONE.getDefaultState());w.setBlockState(standing,Blocks.AIR.getDefaultState());w.setBlockState(standing.up(),Blocks.STONE.getDefaultState());
    try{ServiceEngine.store(w,store,worker);throw new AssertionError("Blocked headroom accepted");}
    catch(IllegalArgumentException expected){if(!expected.getMessage().equals("Store needs a clear standing space"))throw expected;}
    w.setBlockState(standing.up(),Blocks.AIR.getDefaultState());
    if(ServiceEngine.store(w,store,worker)!=inv)throw new AssertionError("Safe physical store access missing");
    FarmerOrders.step(w,town,worker);FarmerOrders.step(w,town,worker);
    if(!w.getBlockState(site.down()).isOf(Blocks.WATER)||NativeInventories.count(inv,Items.BUCKET)!=1||NativeInventories.count(inv,Items.WATER_BUCKET)!=0)throw new AssertionError("Real irrigation supplies not consumed");
    // The irrigation operation advances the cursor; explicitly return to the cell under test.
    var e=FarmerFieldCustody.get(w,site,worker.getUuidAsString());e.putInt("cursor",0);FarmerFieldCustody.save(w,site,worker.getUuidAsString(),e);
    FarmerOrders.step(w,town,worker);if(!w.getBlockState(at.down()).isOf(Blocks.FARMLAND)||inv.getStack(1).getDamage()!=1)throw new AssertionError("Native hoe did not till with wear");
    e=FarmerFieldCustody.get(w,site,worker.getUuidAsString());e.putInt("cursor",0);FarmerFieldCustody.save(w,site,worker.getUuidAsString(),e);FarmerOrders.step(w,town,worker);
    if(!w.getBlockState(at).isOf(Blocks.WHEAT)||NativeInventories.count(inv,Items.WHEAT_SEEDS)!=31)throw new AssertionError("Native seed not planted");
    // Keep an immature crop and a player crop while the first mature harvest reaches quota.
    var immature=at.south();w.setBlockState(immature,Blocks.WHEAT.getDefaultState());var foreign=at.south(2);w.setBlockState(foreign,Blocks.POTATOES.getDefaultState().with(CropBlock.AGE,7));
    w.setBlockState(at,Blocks.WHEAT.getDefaultState().with(CropBlock.AGE,7));e=FarmerFieldCustody.get(w,site,worker.getUuidAsString());e.putInt("cursor",0);FarmerFieldCustody.save(w,site,worker.getUuidAsString(),e);FarmerOrders.step(w,town,worker);
    e=FarmerFieldCustody.get(w,site,worker.getUuidAsString());if(!FarmerOrders.plan(e).get("draining").getAsBoolean()||NativeInventories.count(inv,Items.WHEAT)<1)throw new AssertionError("Native harvest not credited");
    FarmerOrders.step(w,town,worker);if(!FarmerFieldCustody.get(w,site,worker.getUuidAsString()).getString("crop").equals("wheat")||!w.getBlockState(immature).isOf(Blocks.WHEAT))throw new AssertionError("Immature crop erased during rotation");
    w.setBlockState(immature,Blocks.WHEAT.getDefaultState().with(CropBlock.AGE,7));e=FarmerFieldCustody.get(w,site,worker.getUuidAsString());e.putInt("cursor",1);FarmerFieldCustody.save(w,site,worker.getUuidAsString(),e);FarmerOrders.step(w,town,worker);FarmerOrders.step(w,town,worker);
    if(!FarmerFieldCustody.get(w,site,worker.getUuidAsString()).getString("crop").equals("carrot")||!w.getBlockState(foreign).isOf(Blocks.POTATOES))throw new AssertionError("Rotation or player crop preservation failed");
    // Entity saves can lag independently of chunk custody. A fresh index reader
    // restores the original site without replaying seed or harvest debits.
    int before=NativeInventories.count(inv,Items.WHEAT);worker.work=new NbtCompound();FarmerFieldIndex.forget(w);
    if(!FarmerOrders.assigned(w,worker)||worker.work.getLong("site")!=site.asLong()||worker.work.getLong("store")!=store.asLong()||NativeInventories.count(inv,Items.WHEAT)!=before)throw new AssertionError("Stale entity save lost field identity");
    worker.discard();c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="farmer-interference",tickLimit=400)
  public void farmerEditedFieldReplacedStoreFullOutputAndOverlappingUnloadedOwnerRetainCustody(TestContext c) throws Exception {
    var w=c.getWorld();var site=site(c,200);String owner=UUID.randomUUID().toString();var e=entry(c,site,owner);var at=site.west(2).north(2);var inv=FarmerFieldCustody.store(w,e);
    var planned=FarmerFieldCustody.copy(inv);planned.setStack(0,new ItemStack(Items.WHEAT,2));w.setBlockState(at,Blocks.WHEAT.getDefaultState().with(CropBlock.AGE,7));
    // Stop after the first durable debit, before private admission.
    int[] writes={0};try{FarmerFieldCustody.begin(w,site,owner,e,at,w.getBlockState(at),Blocks.AIR.getDefaultState(),FarmerFieldCustody.copy(inv),planned,true,e,(name,after)->{if(name.equals("write")&&!after&&++writes[0]==2)throw new IOException("stop after debit");});}catch(IOException expected){}
    var pending=FarmerFieldCustody.get(w,site,owner);w.setBlockState(at,Blocks.STONE.getDefaultState());
    try{FarmerFieldCustody.recover(w,site,owner,pending,(name,post)->{});throw new AssertionError("Player edit overwritten");}catch(IllegalArgumentException expected){}
    if(!w.getBlockState(at).isOf(Blocks.STONE)||!FarmerFieldCustody.get(w,site,owner).contains("pending"))throw new AssertionError();
    w.setBlockState(at,Blocks.AIR.getDefaultState());for(int n=0;n<inv.size();n++)inv.setStack(n,new ItemStack(Items.COBBLESTONE,64));
    try{FarmerFieldCustody.recover(w,site,owner,pending,(name,post)->{});throw new AssertionError("Full store ignored");}catch(IllegalArgumentException expected){}
    inv.clear();var store=site.east(4);w.setBlockState(store,Blocks.AIR.getDefaultState());w.setBlockState(store,Blocks.BARREL.getDefaultState());
    try{FarmerFieldCustody.recover(w,site,owner,pending,(name,post)->{});throw new AssertionError("Replacement store adopted");}catch(IllegalArgumentException expected){}
    if(!FarmerFieldCustody.protectedAt(w,at,UUID.randomUUID().toString()))throw new AssertionError("Absent/dead field owner lost durable overlap reservation");c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="farmer-owner",tickLimit=400)
  public void farmerRetainedHarvestCompletesWithoutResidentEntityAndRejectsChangedInputBeforeDebit(TestContext c) throws Exception {
    var w=c.getWorld();var site=site(c,300);var worker=VillageEntities.WORKER.create(w);w.spawnEntity(worker);String owner=worker.getUuidAsString();
    var e=entry(c,site,owner);FarmerFieldIndex.open(w).register(owner,site.asLong());var at=site.west(2).north(2);var inv=FarmerFieldCustody.store(w,e);
    inv.setStack(0,new ItemStack(Items.WHEAT_SEEDS,24));var before=FarmerFieldCustody.copy(inv);var planned=FarmerFieldCustody.copy(inv);NativeInventories.add(planned,List.of(new ItemStack(Items.WHEAT,2)));
    w.setBlockState(at,Blocks.WHEAT.getDefaultState().with(CropBlock.AGE,7));var crop=w.getBlockState(at);
    inv.setStack(0,new ItemStack(Items.DIAMOND,5));
    try{FarmerFieldCustody.begin(w,site,owner,e,at,crop,Blocks.AIR.getDefaultState(),before,planned,true,e,(name,post)->{});throw new AssertionError("Changed source accepted");}catch(IllegalArgumentException expected){}
    if(!inv.getStack(0).isOf(Items.DIAMOND)||!w.getBlockState(at).isOf(Blocks.WHEAT)||FarmerFieldCustody.get(w,site,owner).contains("pending"))throw new AssertionError("Changed input was overwritten");
    inv.setStack(0,new ItemStack(Items.WHEAT_SEEDS,24));int[] writes={0};
    try{FarmerFieldCustody.begin(w,site,owner,e,at,crop,Blocks.AIR.getDefaultState(),before,planned,true,e,(name,post)->{if(name.equals("write")&&!post&&++writes[0]==2)throw new IOException("interrupt after native debit");});}catch(IOException expected){}
    worker.discard();if(w.getEntity(UUID.fromString(owner))!=null)throw new AssertionError("Resident still loaded");
    FarmerFieldIndex.forget(w);FarmerOrders.recoverOwned(w,owner,BlockPos.fromLong(FarmerFieldIndex.open(w).site(owner)));
    if(NativeInventories.count(inv,Items.WHEAT)!=2||FarmerFieldCustody.get(w,site,owner).contains("pending"))throw new AssertionError("Absent staff lost retained output");
    FarmerOrders.recoverOwned(w,owner,site);if(NativeInventories.count(inv,Items.WHEAT)!=2)throw new AssertionError("Recovery replayed");factionSlotCoexistence(c);c.complete();
  }

  private static void factionSlotCoexistence(TestContext c) throws Exception {
    var w=c.getWorld();var site=site(c,400);String owner=UUID.randomUUID().toString();var field=entry(c,site,owner);var store=site.east(4);var inv=FarmerFieldCustody.store(w,field);
    // Keep the entity source in the test's actively tracked chunk, as in
    // FactionCustodyGameTests. getChunk(remoteSite) alone cannot establish a
    // durable entity-source baseline; never mistake that refusal for output IO.
    var carrierAt=c.getAbsolutePos(new BlockPos(1,2,1));
    var carrier=VillageEntities.WORKER.create(w);carrier.role("trader");carrier.refreshPositionAndAngles(carrierAt.getX()+.5,carrierAt.getY(),carrierAt.getZ()+.5,0,0);carrier.setPersistent();w.spawnEntity(carrier);carrier.pack().setStack(0,new ItemStack(Items.COAL));
    boolean[] outputFault={false};
    try(var fixture=FactionCustody.adapterFailureFixture(w,(boundary,key,kind)->{
      if(boundary.equals("before-flush")&&key.endsWith("/1")&&kind.equals("inventory")){outputFault[0]=true;throw new IOException("Retain native faction output reservation");}
    })) {
      try{NativeTransport.handoff(w,carrier,carrier.pack(),null,inv,store,0,false);throw new AssertionError("Expected faction output proof failure");}
      catch(IllegalStateException expected){if(!outputFault[0])throw new AssertionError("Faction transfer failed before the actual output adapter boundary",expected);}
      var wal=FactionCustody.decode(Files.readAllBytes(FactionCustody.path(w)));boolean debitProved=false;
      for(var raw:wal.getList("operations",10)){var op=(NbtCompound)raw;if(op.getUuid("actor").equals(carrier.getUuid()))debitProved=op.getBoolean("baseline")&&op.getInt("next")==1;}
      if(!debitProved||!carrier.pack().getStack(0).isEmpty())throw new AssertionError("Actual native pack debit was not durable before output fault");
      if(!FactionCustody.busy(carrier)||!FactionCustody.reserved(inv,0)||!inv.getStack(0).isOf(Items.COAL)||!WorkerEngine.pauseForFactionCustody(carrier))throw new AssertionError("Native faction duty/private-slot guard was lost");
      var protectedStack=inv.getStack(0).copy();var factionWal=Files.readAllBytes(FactionCustody.path(w));
      inv.setStack(1,new ItemStack(Items.WHEAT_SEEDS,24));inv.setStack(2,new ItemStack(Items.IRON_HOE));
      var at=site.west(2).north(2);w.setBlockState(at,Blocks.WHEAT.getDefaultState().with(CropBlock.AGE,7));
      var before=FarmerFieldCustody.copy(inv);var forbidden=FarmerFieldCustody.copy(inv);forbidden.setStack(0,new ItemStack(Items.WHEAT));
      try{FarmerFieldCustody.begin(w,site,owner,field,at,w.getBlockState(at),Blocks.AIR.getDefaultState(),before,forbidden,true,field,(name,after)->{});throw new AssertionError("Faction-reserved input accepted by Farmer");}catch(IllegalArgumentException expected){}
      if(!w.getBlockState(at).isOf(Blocks.WHEAT)||FarmerFieldCustody.get(w,site,owner).contains("pending"))throw new AssertionError("Reserved-slot refusal mutated field custody");
      var available=FarmerFieldCustody.available(inv);if(available.inventory().size()!=26)throw new AssertionError("Unrelated public capacity must remain usable");
      var drops=Block.getDroppedStacks(w.getBlockState(at),w,at,null,null,ItemStack.EMPTY);
      int wheat=drops.stream().filter(item->item.isOf(Items.WHEAT)).mapToInt(ItemStack::getCount).sum();
      int seeds=drops.stream().filter(item->item.isOf(Items.WHEAT_SEEDS)).mapToInt(ItemStack::getCount).sum();
      if(!NativeInventories.add(available.inventory(),drops)||!FarmerOrders.take(available.inventory(),Items.WHEAT_SEEDS,1))throw new AssertionError("Free native Farmer stock was incorrectly locked");
      FarmerFieldCustody.begin(w,site,owner,field,at,w.getBlockState(at),Blocks.WHEAT.getDefaultState(),available.baseline(),available.physical(),true,field,(name,after)->{});
      if(!w.getBlockState(at).isOf(Blocks.WHEAT)||w.getBlockState(at).get(CropBlock.AGE)!=0||!ItemStack.areEqual(inv.getStack(0),protectedStack)||!FactionCustody.reserved(inv,0)||NativeInventories.count(inv,Items.WHEAT)!=wheat||NativeInventories.count(inv,Items.WHEAT_SEEDS)!=23+seeds)throw new AssertionError("Farmer credit touched faction-private capacity or lost native output");
      if(!Arrays.equals(factionWal,Files.readAllBytes(FactionCustody.path(w))))throw new AssertionError("Farmer mutated the independent faction WAL");
    }finally{carrier.discard();}
  }

}

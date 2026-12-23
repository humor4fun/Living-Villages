package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

public class QuarryGameTests implements FabricGameTest {
  private static final ThreadLocal<Map<BlockPos,Set<UUID>>> FIXTURE = new ThreadLocal<>();

  @Override
  public void invokeTestMethod(TestContext c, java.lang.reflect.Method method) {
    FIXTURE.set(new LinkedHashMap<>());
    try {
      FabricGameTest.super.invokeTestMethod(c,method);
    } catch (RuntimeException | Error failure) {
      LivingVillages.LOGGER.error("Quarry test {} failed; retain owned controllers {} and all custody evidence",
          method.getName(),FIXTURE.get(),failure);
      throw failure;
    } finally {
      FIXTURE.remove();
    }
  }

  // Called only after a synchronous scenario's assertions pass. Never retire an
  // unknown replacement or clear global registrations, receipts, or journal data.
  static void retireFixtureController(TestContext c,BlockPos at,Set<UUID> identities) {
    var w=c.getWorld();
    c.assertTrue(w.isChunkLoaded(at),"Owned quarry must remain loaded for checked fixture cleanup");
    var entity=w.getBlockEntity(at);
    if(entity!=null) {
      c.assertTrue(entity instanceof MachineBlockEntity&&w.getBlockState(at).isOf(VillageBlocks.QUARRY),
          "Fixture cleanup cannot remove a replaced controller");
      var identity=((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget)entity).getAttached(QuarryCustody.IDENTITY);
      c.assertTrue(identity!=null&&identity.containsUuid("id")&&identities.contains(identity.getUuid("id")),
          "Only an explicitly captured native quarry identity may be retired");
      w.setBlockState(at,Blocks.AIR.getDefaultState()); // Normal removal preserves custody/legacy payloads.
    } else {
      c.assertTrue(w.getBlockState(at).isAir(),"Missing fixture entity cannot authorize removing another block");
    }
    for(var row:SettlementState.get(w).machineZones)
      c.assertTrue(((NbtCompound)row).getLong("controller")!=at.asLong(),
          "Normal controller removal must retire its own registered zone");
  }

  private void complete(TestContext c) {
    var owned=Objects.requireNonNull(FIXTURE.get(),"Missing quarry fixture scope");
    for(var entry:owned.entrySet())retireFixtureController(c,entry.getKey(),entry.getValue());
    SettlementState.get(c.getWorld()).checkpoint(c.getWorld());
    c.complete();
  }

  private MachineBlockEntity site(TestContext c,BlockPos corner) {
    var w=c.getWorld();
    for(int x=0;x<5;x++)for(int z=0;z<5;z++)
      if(x==0||x==4||z==0||z==4) w.setBlockState(corner.add(x,0,z),VillageBlocks.FRAME.getDefaultState());
    w.setBlockState(corner,VillageBlocks.QUARRY.getDefaultState());
    w.setBlockState(corner.west(),Blocks.BARREL.getDefaultState());
    for(int x=1;x<4;x++)for(int z=1;z<4;z++)for(int y=-2;y<=-1;y++)w.setBlockState(corner.add(x,y,z),Blocks.STONE.getDefaultState());
    var machine=(MachineBlockEntity)w.getBlockEntity(corner);
    FIXTURE.get().computeIfAbsent(corner.toImmutable(),ignored->new HashSet<>()).add(QuarryCustody.identity(machine));
    machine.setStack(0,new ItemStack(Items.COAL,2));return machine;
  }
  private ItemStack bits(int n) {
    var s=new ItemStack(VillageBlocks.DRILL_BIT,n);
    s.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Reusable family bits"));
    var opaque=new NbtCompound();opaque.putString("othermod:payload","preserved exactly");
    s.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));return s;
  }
  private MachineBlockEntity reload(TestContext c,MachineBlockEntity old) {
    var w=c.getWorld();var at=old.getPos();var saved=old.createNbtWithIdentifyingData(w.getRegistryManager());
    var fresh=(MachineBlockEntity)BlockEntity.createFromNbt(at,w.getBlockState(at),saved,w.getRegistryManager());
    w.removeBlockEntity(at);w.addBlockEntity(fresh);return fresh;
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry")
  public void nativeRecipeAlternatesFourPipesAndRedstoneAroundDiamondBlock(TestContext c) {
    var grid=new ArrayList<ItemStack>();
    for(int i=0;i<9;i++)grid.add(new ItemStack(i==4?Items.DIAMOND_BLOCK:i%2==0?VillageBlocks.PIPE.asItem():Items.REDSTONE));
    var input=CraftingRecipeInput.create(3,3,grid);
    var recipe=c.getWorld().getRecipeManager().getFirstMatch(RecipeType.CRAFTING,input,c.getWorld());
    c.assertTrue(recipe.isPresent(),"Native alternating recipe loads");
    var result=recipe.orElseThrow().value().craft(input,c.getWorld().getRegistryManager());
    c.assertTrue(result.isOf(VillageBlocks.DRILL_BIT)&&result.getCount()==1,"Exactly one reusable bit");
    grid.set(0,new ItemStack(Items.REDSTONE));
    c.assertTrue(c.getWorld().getRecipeManager().getFirstMatch(RecipeType.CRAFTING,CraftingRecipeInput.create(3,3,grid),c.getWorld()).isEmpty(),"Incorrect alternating pattern rejected");
    complete(c);
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry")
  public void nativeTimingZeroThroughSixExcessAndRemovalReusePreserveMetadata(TestContext c) {
    var w=c.getWorld();var corner=c.getAbsolutePos(new BlockPos(1,3,1));
    for(int n=0;n<=8;n++) {
      var m=site(c,corner);var value=bits(Math.max(1,n));if(n>0)m.setStack(9,value.copy());
      int duration=MachineBlockEntity.excavationTicks(n);
      c.assertEquals(duration,Math.max(10,40-n*5),"2s base, quarter-second reductions, six-bit cap");
      var output=NativeInventories.at(w,corner.west());var target=corner.add(1,-1,1);
      for(int t=5;t<duration;t+=5) {m.cycle(w);c.assertTrue(output.isEmpty(),"No early public credit");}
      c.assertTrue(w.getBlockState(target).isAir()&&m.drillAt.equals(target),"Visual drill points at actually removed block");
      m.cycle(w);c.assertEquals(NativeInventories.count(output,Items.COBBLESTONE),1,"One native harvest after full cycle");
      if(n>0) {
        c.assertTrue(ItemStack.areEqual(m.getStack(9),value),"No bit consumption or metadata reconstruction");
        m=reload(c,m);c.assertTrue(ItemStack.areEqual(m.getStack(9),value),"Native NBT retains all excess and opaque metadata");
        var removed=m.removeStack(9);c.assertEquals(m.drillBits(),0,"Normal inventory removal disables bits");
        m.setStack(9,removed);c.assertEquals(m.drillBits(),n,"Same bits reusable");
      }
      w.setBlockState(corner,Blocks.AIR.getDefaultState());
      w.setBlockState(corner.west(),Blocks.AIR.getDefaultState());
    }
    complete(c);
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry")
  public void harvestReloadFullOutputPlayerEditsFuelAndBrokenEquipmentPauseSafely(TestContext c) {
    var w=c.getWorld();var corner=c.getAbsolutePos(new BlockPos(1,3,1));var m=site(c,corner);
    m.setStack(9,bits(64));m.cycle(w);
    var target=corner.add(1,-1,1);c.assertTrue(w.getBlockState(target).isAir(),"Native extraction succeeded");
    var output=NativeInventories.at(w,corner.west());
    for(int i=0;i<output.size();i++)output.setStack(i,new ItemStack(Items.DIRT,64));
    m=reload(c,m);m.cycle(w);c.assertTrue(m.liftTicks>=0,"Full output holds checked native harvest in WAL");
    c.assertEquals(m.getStack(9).getCount(),64,"Excess bits preserved");
    w.setBlockState(target,Blocks.GLASS.getDefaultState());m.cycle(w);
    c.assertTrue(w.getBlockState(target).isOf(Blocks.GLASS),"Player replacement preserved; checked original harvest not rerolled");
    w.setBlockState(target,Blocks.AIR.getDefaultState());
    w.setBlockState(corner.east(),Blocks.AIR.getDefaultState());output.clear();m.cycle(w);c.assertTrue(output.isEmpty(),"Broken frame pauses retained work");
    w.setBlockState(corner.east(),VillageBlocks.FRAME.getDefaultState());m.cycle(w);
    c.assertEquals(NativeInventories.count(output,Items.COBBLESTONE),1,"Saved harvest delivered exactly once");
    m.quarryPaused=true;m=reload(c,m);int pausedCursor=m.cursor;m.cycle(w);
    c.assertTrue(m.quarryPaused&&m.cursor==pausedCursor,"Player pause survives native reload");m.quarryPaused=false;
    m.setStack(9,ItemStack.EMPTY);m.setStack(0,ItemStack.EMPTY);m.energy=0;
    int cursor=m.cursor;m.cycle(w);c.assertEquals(m.cursor,cursor,"Fuel exhaustion pauses without extraction");
    // Historical saves have exactly nine fuel cells. They must retain slot 8.
    m.setStack(8,new ItemStack(Items.CHARCOAL,3));var nbt=m.createNbtWithIdentifyingData(w.getRegistryManager());
    nbt.remove("quarryHarvest");nbt.remove("liftTicks");nbt.remove("harvestOutput");nbt.remove("drillAt");
    var legacy=(MachineBlockEntity)BlockEntity.createFromNbt(corner,w.getBlockState(corner),nbt,w.getRegistryManager());
    c.assertEquals(legacy.getStack(8).getCount(),3,"All historical fuel indices preserved");
    c.assertEquals(legacy.drillBits(),0,"Legacy default is zero bits");
    complete(c);
  }
  private record DiskSite(BlockPos corner, BlockPos face, BlockPos out, BlockPos third, BlockPos hopper) {}
  private DiskSite diskSite(TestContext c,int index) {
    var w=c.getWorld();var anchor=c.getAbsolutePos(new BlockPos(1,3,1)).east(80000+index*80);
    var at=new BlockPos(anchor.getX()&~15,anchor.getY(),(anchor.getZ()&~15)+15);
    for(var p:List.of(at,at.add(1,-1,1),at.west(),at.west(32)))w.getChunk(p);
    site(c,at);w.setBlockState(at.west(32),Blocks.BARREL.getDefaultState());w.setBlockState(at.west().down(),Blocks.HOPPER.getDefaultState());
    c.assertTrue(!new net.minecraft.util.math.ChunkPos(at).equals(new net.minecraft.util.math.ChunkPos(at.add(1,-1,1)))&&!new net.minecraft.util.math.ChunkPos(at).equals(new net.minecraft.util.math.ChunkPos(at.west())),"Controller, work face and output really occupy three independent native chunks");
    return new DiskSite(at,at.add(1,-1,1),at.west(),at.west(32),at.west().down());
  }
  // Direct adapter fault tests still need the production controller survey. A
  // built physical frame alone leaves bounds empty, so resume correctly pauses
  // before any admission IO; that cannot exercise a private-proof fault.
  private void surveyBeforeDirectHarvest(TestContext c,DiskSite site,MachineBlockEntity m) {
    var w=c.getWorld();
    c.assertTrue(m.frameBounds().isEmpty(),"Fresh direct-harvest fixture starts unsurveyed");
    var before=m.createNbtWithIdentifyingData(w.getRegistryManager());
    m.cycle(w); // Zero bits: first real 5-tick drilling update, never an extraction.
    c.assertTrue(m.quarryFrameReady(w)&&!m.frameBounds().isEmpty(),"Production survey pins the complete loaded physical frame before adapter begin");
    c.assertTrue(w.getBlockState(site.face()).isOf(Blocks.STONE),"Survey update cannot remove the work face");
    c.assertEquals(m.cursor,before.getInt("cursor"),"Survey update cannot advance cursor");
    c.assertEquals(m.energy,before.getInt("energy"),"Survey update cannot spend fuel credit");
    c.assertTrue(m.createNbtWithIdentifyingData(w.getRegistryManager()).getList("Items",10).equals(before.getList("Items",10)),"Survey update preserves every real fuel/bit slot and native component");
    c.assertTrue(NativeInventories.at(w,site.out()).isEmpty(),"Survey update publishes no native output");
  }
  private int exactPayloadCount(net.minecraft.inventory.Inventory inventory,ItemStack expected) {
    int count=0;
    for(int i=0;i<inventory.size();i++) {
      var item=inventory.getStack(i);
      if(!item.isEmpty()&&ItemStack.areItemsAndComponentsEqual(item,expected))count+=item.getCount();
    }
    return count;
  }
  private NbtCompound disk(TestContext c,BlockPos at) {
    var worker=(net.minecraft.world.storage.StorageIoWorker)c.getWorld().getChunkManager().getChunkIoWorker();worker.completeAll(true).join();return worker.readChunkData(new net.minecraft.util.math.ChunkPos(at)).join().orElseThrow();
  }
  private void restore(TestContext c,BlockPos at,NbtCompound snapshot,boolean terrain) {
    var w=c.getWorld();
    var restored=net.minecraft.world.ChunkSerializer.deserialize(w,w.getPointOfInterestStorage(),new net.minecraft.world.storage.StorageKey("quarry-independent-restart",w.getRegistryKey(),"chunk"),new net.minecraft.util.math.ChunkPos(at),snapshot.copy());
    if(terrain)w.setBlockState(at,restored.getBlockState(at),Block.FORCE_STATE);
    else {
      NbtCompound nativeEntity=null;
      for(var e:snapshot.getList("block_entities",10)){var n=(NbtCompound)e;if(n.getInt("x")==at.getX()&&n.getInt("y")==at.getY()&&n.getInt("z")==at.getZ())nativeEntity=n;}
      c.assertTrue(nativeEntity!=null,"Independently saved native entity exists");
      var fresh=BlockEntity.createFromNbt(at,w.getBlockState(at),nativeEntity.copy(),w.getRegistryManager());w.removeBlockEntity(at);w.addBlockEntity(fresh);
    }
    var receipts=snapshot.getCompound(net.fabricmc.fabric.api.attachment.v1.AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(QuarryCustody.RECEIPTS_ID).copy();
    ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget)w.getWorldChunk(at)).setAttached(QuarryCustody.RECEIPTS,receipts);
  }
  private void settle(TestContext c,DiskSite site,java.nio.file.Path path) throws Exception {
    for(int restart=0;restart<6;restart++) {
      var m=(MachineBlockEntity)c.getWorld().getBlockEntity(site.corner());
      var q=new QuarryCustody(c.getWorld(),new CustodyJournal(path),(name,after)->{});
      QuarryCustody.installForTest(c.getWorld(),site.corner(),q);q.resume(m);
    }
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry-disk",tickLimit=1200)
  public void quarryActualSourceControllerAndWalFaultsConserveIndependentChunks(TestContext c) throws Exception {
    var w=c.getWorld();var boundaries=new ArrayList<String>();
    for(String side:List.of("source","controller"))for(String step:List.of("write","sync","directory-force","read"))boundaries.add(side+"/"+step);
    for(String step:List.of("pending-write","pending-read","file-force","rename","directory-force"))boundaries.add("wal/"+step);
    int index=0;
    for(String boundary:boundaries)for(boolean after:List.of(false,true)) {
      var site=diskSite(c,index++);var m=(MachineBlockEntity)w.getBlockEntity(site.corner());m.setStack(9,bits(6));
      var path=java.nio.file.Files.createTempDirectory("quarry-debit-proof-").resolve("wal.nbt");
      var armed=new java.util.concurrent.atomic.AtomicBoolean();var fired=new java.util.concurrent.atomic.AtomicBoolean();var commits=new java.util.concurrent.atomic.AtomicInteger();
      CustodyJournal.IOHook fault=(name,post)->{
        if(!armed.get())return;
        if(name.equals("wal/pending-write")&&!post)commits.incrementAndGet();
        if(name.equals(boundary)&&post==after&&(!name.startsWith("wal/")||commits.get()==2)&&fired.compareAndSet(false,true))throw new java.io.IOException("Injected quarry production IO "+name);
      };
      var j=new CustodyJournal(path,(name,post)->fault.boundary("wal/"+name,post));var q=new QuarryCustody(w,j,fault);QuarryCustody.installForTest(w,site.corner(),q);
      armed.set(true);boolean failed=false;try{m.cycle(w);}catch(RuntimeException expected){failed=true;}
      c.assertTrue(fired.get()&&failed,"Requested actual production IO failure reached");
      c.assertTrue(NativeInventories.at(w,site.out()).isEmpty(),"No public loot before checked debits");
      // Read actual independently persisted native files: never save uncertain RAM over them.
      var face=disk(c,site.face());var controller=disk(c,site.corner());var output=disk(c,site.out());
      if(after){restore(c,site.out(),output,false);restore(c,site.corner(),controller,false);restore(c,site.face(),face,true);}
      else{restore(c,site.face(),face,true);restore(c,site.corner(),controller,false);restore(c,site.out(),output,false);}
      boolean removed=w.getBlockState(site.face()).isAir();
      if(removed){w.setBlockState(site.face(),Blocks.STONE.getDefaultState());NativeStoreCustody.persist(w,site.face());}
      settle(c,site,path);
      var fresh=(MachineBlockEntity)w.getBlockEntity(site.corner());
      c.assertTrue(w.getBlockState(site.face()).isOf(Blocks.STONE),"Identical player replacement/original survives every recovery");
      c.assertEquals(NativeInventories.count(NativeInventories.at(w,site.out()),Items.COBBLESTONE),removed?1:0,"One harvest only if actual terrain debit co-saved");
      c.assertEquals(fresh.getStack(0).getCount(),removed?1:2,"One real coal debit or untouched original fuel");
      c.assertEquals(fresh.energy,removed?1400:0,"Fuel credit conserved across independent saves");
      c.assertEquals(fresh.cursor,removed?1:0,"One cursor advance with proven harvest only");
      c.assertEquals(fresh.getStack(9).getCount(),6,"Reusable bit custody untouched");
    }
    complete(c);
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry-disk",tickLimit=1200)
  public void quarryPrivateAdmissionProofAndSavedThirdRecipientNeverReplayOldController(TestContext c) throws Exception {
    var w=c.getWorld();int index=100;
    for(String boundary:List.of("admission/write","admission/sync","admission/directory-force","admission/read","wal/rename","success"))for(boolean after:List.of(false,true)) {
      var site=diskSite(c,index++);var m=(MachineBlockEntity)w.getBlockEntity(site.corner());surveyBeforeDirectHarvest(c,site,m);m.setStack(9,bits(6));
      var path=java.nio.file.Files.createTempDirectory("quarry-output-proof-").resolve("wal.nbt");var j=new CustodyJournal(path);var normal=new QuarryCustody(w,j,(name,post)->{});QuarryCustody.installForTest(w,site.corner(),normal);
      // Native custom metadata from the actual block loot, retained by production custody.
      var expected=Block.getDroppedStacks(w.getBlockState(site.face()),w,site.face(),null,null,new ItemStack(Items.DIAMOND_PICKAXE)).getFirst();
      expected.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Opaque quarry harvest"));var custom=new NbtCompound();custom.putString("foreign:payload","keep exact");expected.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(custom));
      var fuel=net.minecraft.util.collection.DefaultedList.ofSize(9,ItemStack.EMPTY);fuel.set(0,new ItemStack(Items.COAL));var plannedFuel=new NbtCompound();net.minecraft.inventory.Inventories.writeNbt(plannedFuel,fuel,w.getRegistryManager());
      normal.begin(m,site.face(),w.getBlockState(site.face()),List.of(expected),site.out(),plannedFuel,1400);
      var oldController=NativeStoreCustody.persist(w,site.corner()); // Independently retained projection; WAL is sole loot authority.
      var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();
      var thirdFile=java.nio.file.Files.createTempDirectory("quarry-third-recipient-").resolve("player.nbt");
      var cachedOutput=NativeInventories.at(w,site.out());
      var armed=new java.util.concurrent.atomic.AtomicBoolean();var fired=new java.util.concurrent.atomic.AtomicBoolean();var published=new java.util.concurrent.atomic.AtomicBoolean();
      CustodyJournal.IOHook fault=(name,post)->{
        if(!armed.get())return;
        var output=NativeInventories.at(w,site.out());var hopper=(net.minecraft.block.entity.HopperBlockEntity)w.getBlockEntity(site.hopper());
        c.assertTrue(output==cachedOutput,"Production IO must retain the same public inventory object, including cached player/hopper references");
        if(name.startsWith("admission/"))c.assertEquals(exactPayloadCount(cachedOutput,expected),0,"Cached native output cannot expose any named opaque harvest before positive proof");
        player.getInventory().insertStack(output.removeStack(0));net.minecraft.block.entity.HopperBlockEntity.extract(w,hopper);
        var third=NativeInventories.at(w,site.third());for(int n=0;n<hopper.size();n++){var taken=hopper.removeStack(n);if(!taken.isEmpty())NativeInventories.add(third,List.of(taken));}
        if(name.startsWith("admission/"))c.assertTrue(player.getInventory().isEmpty()&&third.isEmpty()&&output.isEmpty(),"Player/hopper cannot escape private unproved credit at any IO boundary");
        else if(!player.getInventory().isEmpty()||!third.isEmpty()) {
          published.set(true);NativeStoreCustody.persist(w,site.out());
        }
        var savedPlayer=new NbtCompound();savedPlayer.put("Inventory",player.getInventory().writeNbt(new NbtList()));CustodyJournal.write(thirdFile,savedPlayer);NativeStoreCustody.persist(w,site.third());
        if(name.equals(boundary)&&post==after&&(!name.startsWith("wal/")||published.get())&&fired.compareAndSet(false,true))throw new java.io.IOException("Injected native quarry admission "+name);
      };
      var guardedJournal=new CustodyJournal(path,(name,post)->fault.boundary("wal/"+name,post));var guarded=new QuarryCustody(w,guardedJournal,fault);QuarryCustody.installForTest(w,site.corner(),guarded);armed.set(true);
      boolean failed=false;try{guarded.resume(m);}catch(java.io.IOException expectedFailure){failed=true;}
      c.assertEquals(failed,!boundary.equals("success"),"Requested production proof/WAL outcome exercised: "+boundary+"/after="+after+" status="+m.status);
      c.assertEquals(fired.get(),!boundary.equals("success"),"Actual requested production IO boundary fired exactly once for each fault case");
      if(boundary.equals("success")) {
        var output=NativeInventories.at(w,site.out());var hopper=(net.minecraft.block.entity.HopperBlockEntity)w.getBlockEntity(site.hopper());
        net.minecraft.block.entity.HopperBlockEntity.extract(w,hopper);NativeInventories.add(NativeInventories.at(w,site.third()),List.of(hopper.removeStack(0)));
        NativeStoreCustody.persist(w,site.out());NativeStoreCustody.persist(w,site.third());
      }
      var faceDisk=disk(c,site.face());var outputDisk=disk(c,site.out());var thirdDisk=NativeStoreCustody.persist(w,site.third());
      restore(c,site.face(),faceDisk,true);restore(c,site.corner(),oldController,false);restore(c,site.out(),outputDisk,false);restore(c,site.third(),thirdDisk,false);
      var freshPlayer=c.createMockCreativeServerPlayerInWorld();freshPlayer.getInventory().clear();freshPlayer.getInventory().readNbt(CustodyJournal.read(thirdFile).getList("Inventory",10));
      settle(c,site,path);
      int count=0;for(var inv:List.of(NativeInventories.at(w,site.out()),NativeInventories.at(w,site.third()),freshPlayer.getInventory()))for(int n=0;n<inv.size();n++){var item=inv.getStack(n);if(!item.isEmpty()){c.assertTrue(ItemStack.areEqual(item,expected),"All opaque native payload components exact after independent reconstruction");count+=item.getCount();}}
      c.assertEquals(count,1,"Work face/controller/output/saved third recipient plus repeated recovery conserve exactly one native harvest");
      var fresh=(MachineBlockEntity)w.getBlockEntity(site.corner());c.assertEquals(fresh.getStack(0).getCount(),1,"Saved old controller does not repeat fuel debit");c.assertEquals(fresh.energy,1400,"Fuel credit preserved");c.assertEquals(fresh.cursor,1,"Cursor advanced once");
      freshPlayer.discard();player.discard();
    }
    complete(c);
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry")
  public void quarryUnknownLegacyPayloadRemainsReadableAndNeverAdmitted(TestContext c) {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(1,3,1));var m=site(c,at);
    var saved=m.createNbtWithIdentifyingData(w.getRegistryManager());var raw=new NbtCompound();var items=new NbtList();
    var stack=(NbtCompound)new ItemStack(Items.COBBLESTONE).encode(w.getRegistryManager());stack.putByte("Slot",(byte)0);items.add(stack);raw.put("Items",items);raw.putByteArray("unknown:future_bytes",new byte[]{3,1,4,1,5});saved.put("quarryHarvest",raw.copy());
    var fresh=(MachineBlockEntity)BlockEntity.createFromNbt(at,w.getBlockState(at),saved,w.getRegistryManager());w.removeBlockEntity(at);w.addBlockEntity(fresh);
    boolean paused=false;try{fresh.cycle(w);}catch(IllegalStateException expected){paused=true;}
    c.assertTrue(paused,"Unproven legacy bytes cannot authorize native output");
    c.assertTrue(NativeInventories.at(w,at.west()).isEmpty(),"No guessed legacy replay/refund");
    c.assertEquals(fresh.getStack(0).getCount(),2,"Native public inventory reads remain usable");
    c.assertTrue(fresh.createNbtWithIdentifyingData(w.getRegistryManager()).getCompound("quarryHarvest").equals(raw),"Every unknown legacy byte preserved");
    w.setBlockState(at,Blocks.AIR.getDefaultState());
    var list=new NbtList();list.add(net.minecraft.nbt.NbtString.of("future-list-payload"));var nested=new NbtCompound();nested.put("Items",list.copy());
    for(net.minecraft.nbt.NbtElement wrong:List.of(net.minecraft.nbt.NbtString.of("future-string-payload"),list,new NbtList(),new net.minecraft.nbt.NbtByteArray(new byte[]{9,2,6,5}),net.minecraft.nbt.NbtInt.of(314),nested)) {
      var original=site(c,at);var input=original.createNbtWithIdentifyingData(w.getRegistryManager());input.put("quarryHarvest",wrong.copy());
      var unsupported=(MachineBlockEntity)BlockEntity.createFromNbt(at,w.getBlockState(at),input,w.getRegistryManager());w.removeBlockEntity(at);w.addBlockEntity(unsupported);
      boolean stopped=false;try{unsupported.cycle(w);}catch(IllegalStateException expected){stopped=true;}
      c.assertTrue(stopped,"Every present unsupported legacy tag fails closed, including an empty list and unknown nested list type");
      var output=unsupported.createNbtWithIdentifyingData(w.getRegistryManager());
      c.assertTrue(output.get("quarryHarvest").getType()==wrong.getType()&&output.get("quarryHarvest").equals(wrong),"Ordinary native serialization preserves the exact unknown raw tag/type");
      c.assertTrue(w.getBlockState(at.add(1,-1,1)).isOf(Blocks.STONE)&&NativeInventories.at(w,at.west()).isEmpty(),"Unsupported legacy type cannot mine or credit loot");
      c.assertEquals(unsupported.getStack(0).getCount(),2,"Fuel remains usable and unchanged while mining is paused");
      var archive=w.getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("living_villages/quarry-legacy").resolve(QuarryCustody.identity(unsupported)+".nbt");
      w.setBlockState(at,Blocks.AIR.getDefaultState()); // Actual production removal path preserves raw reconciliation bytes.
      try {var retained=CustodyJournal.read(archive).get("quarryHarvest");c.assertTrue(retained.getType()==wrong.getType()&&retained.equals(wrong),"Actual removal preserves the unknown tag/type without native replay");}
      catch(java.io.IOException failure){throw new AssertionError(failure);}
      c.assertTrue(NativeInventories.at(w,at.west()).isEmpty(),"Removal never guesses legacy output");
    }
    complete(c);
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry-disk",tickLimit=1200)
  public void quarryRetirementFaultsAfterSavedPickupNeverReplayAndRenewIssuance(TestContext c) throws Exception {
    var w=c.getWorld();int index=200;
    for(String step:List.of("write","sync","directory-force","read"))for(boolean after:List.of(false,true)) {
      var site=diskSite(c,index++);var m=(MachineBlockEntity)w.getBlockEntity(site.corner());m.setStack(9,bits(6));
      var path=java.nio.file.Files.createTempDirectory("quarry-retirement-proof-").resolve("wal.nbt");var journal=new CustodyJournal(path);var normal=new QuarryCustody(w,journal,(name,post)->{});QuarryCustody.installForTest(w,site.corner(),normal);m.cycle(w);
      String id=normal.active(m);var stale=journal.get(id);stale.putString("phase","extract");
      var fired=new java.util.concurrent.atomic.AtomicBoolean();var collected=new java.util.concurrent.atomic.AtomicBoolean();
      CustodyJournal.IOHook fault=(name,post)->{
        if(!name.startsWith("retire/"))return;
        if(collected.compareAndSet(false,true)) {
          var hopper=(net.minecraft.block.entity.HopperBlockEntity)w.getBlockEntity(site.hopper());
          c.assertTrue(net.minecraft.block.entity.HopperBlockEntity.extract(w,hopper),"Normal native pickup allowed after durable output proof");
          NativeInventories.add(NativeInventories.at(w,site.third()),List.of(hopper.removeStack(0)));
          NativeStoreCustody.persist(w,site.out());NativeStoreCustody.persist(w,site.third());
        }
        if(name.equals("retire/"+step)&&post==after&&fired.compareAndSet(false,true))throw new java.io.IOException("Injected native quarry retirement "+name);
      };
      var guarded=new QuarryCustody(w,journal,fault);boolean failed=false;try{guarded.resume(m);}catch(java.io.IOException expected){failed=true;}
      c.assertTrue(failed&&fired.get()&&collected.get(),"Actual retirement IO fault follows proved pickup and independently saved third recipient");
      var face=disk(c,site.face());var controller=disk(c,site.corner());var output=disk(c,site.out());var third=disk(c,site.third());
      restore(c,site.face(),face,true);restore(c,site.corner(),controller,false);restore(c,site.out(),output,false);restore(c,site.third(),third,false);settle(c,site,path);
      c.assertTrue(NativeInventories.at(w,site.out()).isEmpty(),"No replay into public output after picked-up harvest");
      c.assertEquals(NativeInventories.count(NativeInventories.at(w,site.third()),Items.COBBLESTONE),1,"Exactly one independently saved native recipient harvest");
      var fresh=(MachineBlockEntity)w.getBlockEntity(site.corner());c.assertEquals(fresh.getStack(0).getCount(),1,"One native coal paid");c.assertEquals(fresh.cursor,1,"Cursor conserved");
      var reopened=new CustodyJournal(path);c.assertTrue(reopened.ids().isEmpty(),"Checked receipt cleanup retires terminal history after fault repair");
      boolean rejected=false;try{reopened.put(id,stale);}catch(java.io.IOException expected){rejected=true;}
      c.assertTrue(rejected,"Retired stale extraction ID cannot debit/admit again");c.assertTrue(!reopened.issue().equals(id),"Issuance renewed without identity reuse");
    }
    complete(c);
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry-disk",tickLimit=1200)
  public void quarryDoubleChestCombinedCapacityKeepsNativePartialStacksAndReceipts(TestContext c) throws Exception {
    var w=c.getWorld();var site=diskSite(c,300);var m=(MachineBlockEntity)w.getBlockEntity(site.corner());
    surveyBeforeDirectHarvest(c,site,m);
    var out=site.out();var other=out.west();w.getChunk(other);
    w.setBlockState(out,Blocks.CHEST.getDefaultState().with(net.minecraft.block.ChestBlock.FACING,net.minecraft.util.math.Direction.NORTH).with(net.minecraft.block.ChestBlock.CHEST_TYPE,net.minecraft.block.enums.ChestType.RIGHT));
    w.setBlockState(other,Blocks.CHEST.getDefaultState().with(net.minecraft.block.ChestBlock.FACING,net.minecraft.util.math.Direction.NORTH).with(net.minecraft.block.ChestBlock.CHEST_TYPE,net.minecraft.block.enums.ChestType.LEFT));
    var combined=NativeInventories.at(w,out);c.assertEquals(combined.size(),54,"Actual native double-chest wrapper");
    for(var slot:NativeStoreCustody.slots(w,out))slot.inventory().setStack(slot.index(),new ItemStack(Items.DIRT,64));
    for(var slot:NativeStoreCustody.slots(w,out))if(slot.index()==0)slot.inventory().setStack(0,new ItemStack(Items.COBBLESTONE,63));
    var drops=List.of(new ItemStack(Items.COBBLESTONE,2));c.assertTrue(NativeInventories.fits(combined,drops),"Original combined storage capacity is sufficient");
    var path=java.nio.file.Files.createTempDirectory("quarry-double-capacity-").resolve("wal.nbt");var journal=new CustodyJournal(path);var initialPartials=new ArrayList<ItemStack>();
    for(int i=0;i<combined.size();i++)if(combined.getStack(i).isOf(Items.COBBLESTONE))initialPartials.add(combined.getStack(i));
    c.assertEquals(initialPartials.size(),2,"Two native partial stack references retained before admission");
    var admissionHooks=new java.util.concurrent.atomic.AtomicInteger();
    var q=new QuarryCustody(w,journal,(name,post)->{
      if(name.startsWith("admission/")) {
        admissionHooks.incrementAndGet();
        c.assertEquals(NativeInventories.count(combined,Items.COBBLESTONE),126,"Cached double-chest wrapper has no private credit at any admission IO boundary");
        for(var partial:initialPartials)c.assertEquals(partial.getCount(),63,"Even cached native stack references remain unmodified before positive proof");
      }
    });QuarryCustody.installForTest(w,site.corner(),q);
    var fuel=net.minecraft.util.collection.DefaultedList.ofSize(9,ItemStack.EMPTY);fuel.set(0,new ItemStack(Items.COAL));var planned=new NbtCompound();net.minecraft.inventory.Inventories.writeNbt(planned,fuel,w.getRegistryManager());
    q.begin(m,site.face(),w.getBlockState(site.face()),drops,out,planned,1400);q.resume(m);
    c.assertEquals(admissionHooks.get(),8,"One same-chunk group exercises all four real private IO boundaries before/after");
    c.assertEquals(NativeInventories.count(combined,Items.COBBLESTONE),128,"Same cached native double-chest wrapper receives the complete harvest after proof");
    c.assertEquals(NativeInventories.count(NativeInventories.at(w,out),Items.COBBLESTONE),128,"Both partial native stacks merge, preserving aggregate double-chest capacity");
    c.assertEquals(m.getStack(0).getCount(),1,"Only one block fuel debit for split output");
    var disk=disk(c,out);restore(c,out,disk,false);restore(c,other,disk,false);settle(c,site,path);
    c.assertEquals(NativeInventories.count(NativeInventories.at(w,out),Items.COBBLESTONE),128,"Co-saved receipt group never replays either half");complete(c);
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry-disk",tickLimit=1200)
  public void quarrySameLiveRetryAfterDetachedCommitPreservesPublicEditsAndOneHarvest(TestContext c) throws Exception {
    var w=c.getWorld();var site=diskSite(c,400);var m=(MachineBlockEntity)w.getBlockEntity(site.corner());surveyBeforeDirectHarvest(c,site,m);m.setStack(9,bits(6));
    var path=java.nio.file.Files.createTempDirectory("quarry-same-live-proof-").resolve("wal.nbt");var journal=new CustodyJournal(path);
    var normal=new QuarryCustody(w,journal,(name,post)->{});QuarryCustody.installForTest(w,site.corner(),normal);
    var expected=Block.getDroppedStacks(w.getBlockState(site.face()),w,site.face(),null,null,new ItemStack(Items.DIAMOND_PICKAXE)).getFirst();
    expected.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Same-live retained harvest"));var opaque=new NbtCompound();opaque.putByteArray("foreign:payload",new byte[]{7,1,8,2});expected.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));
    var fuel=net.minecraft.util.collection.DefaultedList.ofSize(9,ItemStack.EMPTY);fuel.set(0,new ItemStack(Items.COAL));var planned=new NbtCompound();net.minecraft.inventory.Inventories.writeNbt(planned,fuel,w.getRegistryManager());
    normal.begin(m,site.face(),w.getBlockState(site.face()),List.of(expected),site.out(),planned,1400);var oldController=NativeStoreCustody.persist(w,site.corner());
    var liveOutput=NativeInventories.at(w,site.out());var fired=new java.util.concurrent.atomic.AtomicBoolean();
    var guarded=new QuarryCustody(w,journal,(name,post)->{
      if(name.startsWith("admission/"))c.assertEquals(exactPayloadCount(liveOutput,expected),0,"No unproved harvest in live output at any detached-proof boundary");
      if(name.equals("admission/read")&&post&&fired.compareAndSet(false,true))throw new java.io.IOException("After detached disk commit/readback, before publication");
    });QuarryCustody.installForTest(w,site.corner(),guarded);String id=guarded.active(m);
    boolean failed=false;try{guarded.resume(m);}catch(java.io.IOException expectedFailure){failed=true;}
    c.assertTrue(failed&&fired.get()&&liveOutput.isEmpty(),"Actual commit-before-publication failure leaves the same live inventory empty");
    c.assertEquals(journal.get(id).getString("phase"),"admit","Failed detached proof retains actual admission intent");
    var foreign=new ItemStack(Items.EMERALD,2);foreign.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Player store edit"));foreign.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque.copy()));liveOutput.setStack(3,foreign.copy());
    var hopper=(net.minecraft.block.entity.HopperBlockEntity)w.getBlockEntity(site.hopper());c.assertTrue(net.minecraft.block.entity.HopperBlockEntity.extract(w,hopper),"Public native stores/hoppers remain usable after failed proof");
    NativeInventories.add(NativeInventories.at(w,site.third()),List.of(hopper.removeStack(0)));
    // Ordinary native queued chunk save, without custody sync/readback proof, erases
    // the unpublished disk-only credit. No participant, journal or adapter is replaced.
    var worker=(net.minecraft.world.storage.StorageIoWorker)w.getChunkManager().getChunkIoWorker();worker.setResult(new net.minecraft.util.math.ChunkPos(site.out()),net.minecraft.world.ChunkSerializer.serialize(w,w.getWorldChunk(site.out()))).join();
    guarded.resume(m);
    c.assertTrue(w.getBlockEntity(site.corner())==m&&NativeInventories.at(w,site.out())==liveOutput,"First retry really uses the same live controller and native store objects");
    c.assertEquals(journal.get(id).getString("phase"),"owned","Disk-only admission is not live authority; exact WAL custody resumes");
    c.assertEquals(exactPayloadCount(liveOutput,expected),0,"Retry phase transition itself publishes no harvest");
    guarded.resume(m);guarded.resume(m);guarded.resume(m);
    c.assertTrue(w.getBlockEntity(site.corner())==m&&NativeInventories.at(w,site.out())==liveOutput,"Successful retries still use the original live objects");
    c.assertTrue(ItemStack.areEqual(liveOutput.getStack(0),expected),"Same-live retry publishes exactly one unchanged native harvest");
    c.assertTrue(ItemStack.areEqual(liveOutput.getStack(3),foreign.copyWithCount(1)),"Intervening public-store edit and all native components survive retry");
    c.assertTrue(ItemStack.areEqual(NativeInventories.at(w,site.third()).getStack(0),foreign.copyWithCount(1)),"The independently collected public item remains intact");
    c.assertEquals(m.getStack(0).getCount(),1,"Same-live retries never debit coal again");c.assertEquals(m.energy,1400,"Same-live fuel credit conserved");c.assertEquals(m.cursor,1,"Same-live cursor advances once");c.assertEquals(m.getStack(9).getCount(),6,"Same live bit stack stays reusable");
    c.assertTrue(net.minecraft.block.entity.HopperBlockEntity.extract(w,hopper),"Proved harvest can be collected normally after retry");NativeInventories.add(NativeInventories.at(w,site.third()),List.of(hopper.removeStack(0)));
    var outputDisk=NativeStoreCustody.persist(w,site.out());var thirdDisk=NativeStoreCustody.persist(w,site.third());var faceDisk=disk(c,site.face());
    restore(c,site.face(),faceDisk,true);restore(c,site.corner(),oldController,false);restore(c,site.out(),outputDisk,false);restore(c,site.third(),thirdDisk,false);settle(c,site,path);
    int count=0,foreignCount=0;for(var inventory:List.of(NativeInventories.at(w,site.out()),NativeInventories.at(w,site.third())))for(int slot=0;slot<inventory.size();slot++){
      var item=inventory.getStack(slot);if(item.isEmpty())continue;
      if(item.isOf(expected.getItem())){c.assertTrue(ItemStack.areEqual(item,expected),"Exact native harvest components survive later restart");count+=item.getCount();}
      else {c.assertTrue(ItemStack.areEqual(item,foreign.copyWithCount(item.getCount())),"Every intervening public item preserves native metadata");foreignCount+=item.getCount();}
    }
    c.assertEquals(count,1,"Same-live retry then independent restart conserves exactly one harvest without replay");c.assertEquals(foreignCount,2,"Intervening public items are neither lost nor duplicated");complete(c);
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry")
  public void fixtureRetirementPreservesOtherZonesAcrossRepeatedControllerUse(TestContext c) {
    var w=c.getWorld();
    var foreign=c.getAbsolutePos(new BlockPos(1,3,1));
    var own=foreign.east(16);w.getChunk(own);
    var sentinel=site(c,foreign);sentinel.cycle(w);
    c.assertTrue(!sentinel.frameBounds().isEmpty(),"Foreign-to-cleanup sentinel uses production registration");
    var retained=SettlementState.get(w).machineZones.copy();
    int count=retained.size();
    for(int round=0;round<2;round++) {
      var machine=site(c,own);machine.cycle(w);
      c.assertTrue(!machine.frameBounds().isEmpty(),"Repeated owned fixture uses production registration");
      c.assertEquals(SettlementState.get(w).machineZones.size(),count+1,"Exactly one owned registration added");
      retireFixtureController(c,own,Set.of(QuarryCustody.identity(machine)));
      c.assertTrue(SettlementState.get(w).machineZones.equals(retained),
          "Owned retirement preserves every unrelated registration and its metadata exactly");
      c.assertTrue(w.getBlockEntity(foreign)==sentinel&&!sentinel.frameBounds().isEmpty(),
          "Unrelated native controller remains intact");
    }
    complete(c);
  }
}

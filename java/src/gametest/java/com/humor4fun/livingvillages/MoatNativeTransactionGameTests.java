package com.humor4fun.livingvillages;

import java.nio.file.Files;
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
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.chunk.WrapperProtoChunk;
import net.minecraft.world.storage.StorageKey;

/** Authored actual native IO tests. Must run in fresh server world after manager admission. */
public class MoatNativeTransactionGameTests implements FabricGameTest {
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,tickLimit=300,batchId="moat-native")
  public void moatPaletteResizeSixteenToThirtyTwoAndThirtyTwoToSixtyFourFailedIoNeverMutatesLiveSection(TestContext c)throws Exception{
    var states=List.of(Blocks.AIR,Blocks.STONE_BRICKS,Blocks.STONE,Blocks.DIRT,Blocks.GRANITE,
      Blocks.DIORITE,Blocks.ANDESITE,Blocks.COBBLESTONE,Blocks.MOSSY_COBBLESTONE,Blocks.BRICKS,
      Blocks.SANDSTONE,Blocks.RED_SANDSTONE,Blocks.END_STONE,Blocks.END_STONE_BRICKS,
      Blocks.OBSIDIAN,Blocks.CRYING_OBSIDIAN,Blocks.OAK_PLANKS,Blocks.SPRUCE_PLANKS,
      Blocks.BIRCH_PLANKS,Blocks.JUNGLE_PLANKS,Blocks.ACACIA_PLANKS,Blocks.DARK_OAK_PLANKS,
      Blocks.MANGROVE_PLANKS,Blocks.CHERRY_PLANKS,Blocks.BAMBOO_PLANKS,Blocks.CRIMSON_PLANKS,
      Blocks.WARPED_PLANKS,Blocks.NETHERRACK,Blocks.NETHER_BRICKS,Blocks.RED_NETHER_BRICKS,
      Blocks.BLACKSTONE,Blocks.POLISHED_BLACKSTONE);
    var codec=net.minecraft.world.chunk.PalettedContainer.createPalettedContainerCodec(
      Block.STATE_IDS,BlockState.CODEC,net.minecraft.world.chunk.PalettedContainer.PaletteProvider.BLOCK_STATE,Blocks.AIR.getDefaultState());
    var w=c.getWorld();int offset=280000;
    for(int initial:List.of(16,32))for(boolean failAfterWrite:List.of(false,true)){
      var seed=c.getAbsolutePos(new BlockPos(1,20,1)).east(offset);offset+=64;w.getChunk(seed);
      var chunk=w.getWorldChunk(seed);int index=chunk.getSectionIndex(seed.getY());
      var old=chunk.getSection(index);
      var live=new net.minecraft.world.chunk.PalettedContainer<>(Block.STATE_IDS,Blocks.AIR.getDefaultState(),net.minecraft.world.chunk.PalettedContainer.PaletteProvider.BLOCK_STATE);
      for(int i=0;i<4096;i++)live.set(i&15,(i>>8)&15,(i>>4)&15,states.get(i%initial).getDefaultState());
      var anchor=new BlockPos((seed.getX()&~15)+8,(seed.getY()&~15)+8,(seed.getZ()&~15)+8);
      live.set(8,8,8,Blocks.AIR.getDefaultState());
      for(var d:List.of(Direction.DOWN,Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)){
        var p=anchor.offset(d);live.set(p.getX()&15,p.getY()&15,p.getZ()&15,Blocks.STONE_BRICKS.getDefaultState());
      }
      var section=new net.minecraft.world.chunk.ChunkSection(live,old.getBiomeContainer());section.calculateCounts();
      chunk.getSectionArray()[index]=section;
      var before=(NbtCompound)codec.encodeStart(NbtOps.INSTANCE,live).getOrThrow().copy();
      c.assertEquals(before.getList("palette",10).size(),initial,"Fixture must begin exactly at the resize threshold");
      var expected=new BlockState[4096];for(int i=0;i<4096;i++)expected[i]=live.get(i&15,(i>>8)&15,(i>>4)&15);
      var priorLedger=((AttachmentTarget)chunk).getAttached(MoatWorld.LEDGER);
      var claim=new MoatClaims.Claim("moat:palette:"+initial,anchor.down(),List.of(anchor),"commissioned-dry",0);
      var fired=new java.util.concurrent.atomic.AtomicBoolean();
      try{
        try{
          MoatWorld.apply(w,"moat:palette",claim,MoatClaims.Mode.LAVA,false,(name,after)->{
            c.assertEquals(codec.encodeStart(NbtOps.INSTANCE,live).getOrThrow(),before,"No live palette/storage/listener mutation at any proof boundary");
            for(int i=0;i<4096;i++)c.assertEquals(live.get(i&15,(i>>8)&15,(i>>4)&15),expected[i],"Every live cell remains unchanged before proof");
            if(name.equals("write")&&after==failAfterWrite&&fired.compareAndSet(false,true))throw new java.io.IOException("palette growth proof fault");
          });throw new AssertionError("Expected forced world write failure");
        }catch(java.io.IOException expectedFault){c.assertTrue(fired.get(),"Failed before/after actual native world write");}
        c.assertEquals(codec.encodeStart(NbtOps.INSTANCE,live).getOrThrow(),before,"Failed proof retains exact live native palette");
        c.assertTrue(Objects.equals(((AttachmentTarget)chunk).getAttached(MoatWorld.LEDGER),priorLedger),"Failed proof publishes no ownership receipt");
        for(int i=0;i<4096;i++){
          var p=new BlockPos((seed.getX()&~15)+(i&15),(seed.getY()&~15)+((i>>8)&15),(seed.getZ()&~15)+((i>>4)&15));
          c.assertEquals(w.getBlockState(p),expected[i],"All 4096 actual live-world cells unchanged after palette resize and failed IO");
        }
      }finally{
        chunk.getSectionArray()[index]=old;
        NativeStoreCustody.persist(w,seed); // retire any private staged test snapshot
      }
    }
    c.complete();
  }
  record Fixture(ServerWorld world,MoatClaims.Claim claim,BlockPos source,BlockPos collector) {}
  private static Fixture fixture(TestContext c,int offset){
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(1,20,1)).east(offset);
    var cells=new ArrayList<BlockPos>();
    for(int i=0;i<40;i++){
      var p=at.east(i);cells.add(p);w.getChunk(p);w.getChunk(p.north());w.getChunk(p.south());
      w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p.down(),Blocks.STONE_BRICKS.getDefaultState());
      w.setBlockState(p.north(),Blocks.STONE_BRICKS.getDefaultState());w.setBlockState(p.south(),Blocks.STONE_BRICKS.getDefaultState());
    }
    w.getChunk(at.west());w.setBlockState(at.west(),Blocks.STONE_BRICKS.getDefaultState());
    w.setBlockState(at.east(40),Blocks.STONE_BRICKS.getDefaultState());
    var source=at.west(64);var collector=at.east(96);
    for(var p:List.of(source,collector)){w.getChunk(p);w.setBlockState(p,Blocks.BARREL.getDefaultState());}
    for(int i=0;i<2;i++){
      var bucket=new ItemStack(Items.LAVA_BUCKET);bucket.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Original vessel "+i));
      var custom=new NbtCompound();custom.putInt("foreign:opaque",100+i);
      bucket.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(custom));NativeInventories.at(w,source).setStack(i,bucket);
    }
    return new Fixture(w,new MoatClaims.Claim("moat:native:"+offset,at.down(),cells,"legacy-uncredited",0),source,collector);
  }
  private static Inventory inventory(ServerWorld w,BlockPos p,NbtCompound saved){
    for(var e:saved.getList("block_entities",10)){
      var n=(NbtCompound)e;
      if(n.getInt("x")==p.getX()&&n.getInt("y")==p.getY()&&n.getInt("z")==p.getZ())
        return (Inventory)BlockEntity.createFromNbt(p,w.getBlockState(p),n,w.getRegistryManager());
    }
    throw new AssertionError("Native inventory missing from saved participant");
  }
  private static void reloadWorld(ServerWorld w,BlockPos p,NbtCompound saved){
    var parsed=ChunkSerializer.deserialize(w,w.getPointOfInterestStorage(),
        new StorageKey("moat-test",w.getRegistryKey(),"chunk"),new ChunkPos(p),saved);
    if(!(parsed instanceof WrapperProtoChunk wrapper))throw new AssertionError("Expected native full chunk reconstruction");
    var fresh=wrapper.getWrappedChunk();var live=w.getWorldChunk(p);
    var savedAttachments=saved.get(AttachmentTarget.NBT_ATTACHMENT_KEY);
    if(savedAttachments!=null&&!(savedAttachments instanceof NbtCompound))
      throw new AssertionError("Malformed saved native attachments must not become absent ownership");
    var savedLedger=savedAttachments instanceof NbtCompound attachments?attachments.get(MoatWorld.LEDGER_ID):null;
    var restoredLedger=((AttachmentTarget)fresh).getAttached(MoatWorld.LEDGER);
    if(savedLedger!=null&&(!(savedLedger instanceof NbtCompound)||!savedLedger.equals(restoredLedger))
        ||savedLedger==null&&restoredLedger!=null)
      throw new AssertionError("Native reconstruction must preserve exact present ownership or saved absence");
    System.arraycopy(fresh.getSectionArray(),0,live.getSectionArray(),0,fresh.getSectionArray().length);
    // Reconstruct native persisted ownership separately from the process map.
    ((AttachmentTarget)live).setAttached(MoatWorld.LEDGER,restoredLedger==null?null:restoredLedger.copy());
  }
  private static void reloadStore(ServerWorld w,BlockPos p,NbtCompound saved){
    var fresh=(BlockEntity)inventory(w,p,saved);w.removeBlockEntity(p);w.addBlockEntity(fresh);
    ((AttachmentTarget)w.getWorldChunk(p)).setAttached(NativeStoreCustody.MOAT_RECEIPTS,
      saved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(NativeStoreCustody.MOAT_RECEIPTS_ID).copy());
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,tickLimit=300,batchId="moat-native")
  public void moatNativeOneTwentyTwentyOneFortyCellPricesRetainAndRefundOnlyExactRequiredFilledVessels(TestContext c)throws Exception{
    int offset=300000;
    for(var mode:List.of(MoatClaims.Mode.WATER,MoatClaims.Mode.LAVA))for(int cells:List.of(1,20,21,40)){
      var f=fixture(c,offset);offset+=160;var w=f.world();
      for(int i=0;i<2;i++){
        var vessel=new ItemStack(mode==MoatClaims.Mode.WATER?Items.WATER_BUCKET:Items.LAVA_BUCKET);
        vessel.set(DataComponentTypes.CUSTOM_NAME,Text.literal(mode+" original "+cells+":"+i));
        var data=new NbtCompound();data.putInt("foreign:opaque",cells*100+i);
        vessel.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));NativeInventories.at(w,f.source()).setStack(i,vessel);
      }
      var original=inventory(w,f.source(),NativeStoreCustody.persist(w,f.source()));
      var journal=new CustodyJournal(Files.createTempDirectory("moat-price-boundary-").resolve("buckets.nbt"));
      var custody=new MoatBucketCustody(w,journal);
      int expected=mode==MoatClaims.Mode.WATER?2:cells<=20?1:2;
      var escrow=custody.prepare(f.source(),f.collector(),mode,cells);
      c.assertEquals(escrow.size(),expected,"Real native extraction uses the exact boundary cost");
      custody.begin(escrow);c.assertTrue(custody.owned(escrow),"Actual native debit receipts proved");
      var supply=inventory(w,f.source(),NativeStoreCustody.persist(w,f.source()));
      for(int i=0;i<expected;i++)c.assertTrue(supply.getStack(i).isEmpty(),"Charged filled vessels leave no empty-bucket duplicates");
      for(int i=expected;i<2;i++)c.assertTrue(ItemStack.areEqual(supply.getStack(i),original.getStack(i)),"Uncharged exact source items remain freely accessible");
      for(int n=0;n<8&&!custody.refund(escrow,false);n++){}
      var output=inventory(w,f.collector(),NativeStoreCustody.persist(w,f.collector()));
      for(int i=0;i<expected;i++)c.assertTrue(ItemStack.areEqual(output.getStack(i),original.getStack(i)),"Each refund is its original native metadata-bearing filled vessel");
      for(int i=expected;i<output.size();i++)c.assertTrue(output.getStack(i).isEmpty(),"No extra filled or empty vessels admitted");
      custody.retire(escrow);
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,tickLimit=300,batchId="moat-native")
  public void moatNativeFortyLavaCellsEscrowTwoMetadataVesselsContainFlowPreserveAbaAndNeverRepeatRefund(TestContext c)throws Exception{
    var f=fixture(c,220000);var w=f.world();var at=f.claim().cells().getFirst();
    var path=Files.createTempDirectory("moat-bucket-native-").resolve("buckets.nbt");
    var journal=new CustodyJournal(path);var custody=new MoatBucketCustody(w,journal);
    var before=NativeStoreCustody.persist(w,f.source());var original=inventory(w,f.source(),before);
    MoatWorld.inspect(w,f.claim());var buckets=custody.prepare(f.source(),f.collector(),MoatClaims.Mode.LAVA,40);
    c.assertEquals(buckets.size(),2,"Forty cells retain exactly two whole filled lava vessels");
    custody.begin(buckets);c.assertTrue(custody.owned(buckets),"Each source debit is checked independently before fluid");
    var sourceSaved=NativeStoreCustody.persist(w,f.source());
    c.assertTrue(inventory(w,f.source(),sourceSaved).isEmpty(),"Native saved source has no filled OR empty duplicate buckets");
    // Each world chunk is privately saved before its first live fluid publication.
    for(int n=0;n<10&&!MoatWorld.apply(w,"moat:1",f.claim(),MoatClaims.Mode.LAVA,false,(name,after)->{});n++){}
    for(var p:f.claim().cells())c.assertTrue(w.getBlockState(p).isOf(Blocks.LAVA),"Native lava source admitted");
    var worldSnapshots=new LinkedHashMap<BlockPos,NbtCompound>();
    for(var row:MoatWorld.chunks(f.claim()).values())worldSnapshots.put(row.getFirst(),NativeStoreCustody.persist(w,row.getFirst()));
    worldSnapshots.forEach((p,s)->reloadWorld(w,p,s));
    // A player opens the lining. Actual native flow must still not escape claim.
    w.setBlockState(at.south(),Blocks.AIR.getDefaultState());
    w.getFluidState(at).onScheduledTick(w,at);
    c.assertTrue(w.getBlockState(at.south()).isAir(),"Native flow into exterior blocked without locking player edits");
    // Lava's override can convert water to stone BEFORE super.flow. Exercise
    // that actual native override as well as the generic scheduled flow path.
    w.setBlockState(at.down(),Blocks.WATER.getDefaultState(),Block.NOTIFY_LISTENERS);
    var lavaFlow=net.minecraft.fluid.LavaFluid.class.getDeclaredMethod("flow",net.minecraft.world.WorldAccess.class,
      BlockPos.class,BlockState.class,Direction.class,net.minecraft.fluid.FluidState.class);
    lavaFlow.setAccessible(true);
    lavaFlow.invoke(net.minecraft.fluid.Fluids.LAVA,w,at.down(),w.getBlockState(at.down()),Direction.DOWN,net.minecraft.fluid.Fluids.LAVA.getDefaultState());
    c.assertTrue(w.getBlockState(at.down()).isOf(Blocks.WATER),"Lava override cannot convert exterior player water to stone");
    // A->B->A edits must lose ownership even though fluid states are identical.
    var aba=at.east();w.setBlockState(aba,Blocks.AIR.getDefaultState());w.setBlockState(aba,Blocks.LAVA.getDefaultState());
    var playerBlock=at.east(2);w.setBlockState(playerBlock,Blocks.DIAMOND_BLOCK.getDefaultState());
    var outside=at.north(3);w.setBlockState(outside,Blocks.LAVA.getDefaultState());
    for(int n=0;n<10&&!MoatWorld.apply(w,"moat:1",f.claim(),MoatClaims.Mode.LAVA,true,(name,after)->{});n++){}
    c.assertTrue(w.getBlockState(aba).isOf(Blocks.LAVA),"Player ABA lava is not cleared");
    c.assertTrue(w.getBlockState(playerBlock).isOf(Blocks.DIAMOND_BLOCK),"Player block preserved");
    c.assertTrue(w.getBlockState(outside).isOf(Blocks.LAVA),"Exterior fluid preserved");
    for(int n=0;n<8&&!custody.refund(buckets,false);n++){}
    var savedCollector=NativeStoreCustody.persist(w,f.collector());var refunded=inventory(w,f.collector(),savedCollector);
    for(int i=0;i<2;i++)c.assertTrue(ItemStack.areEqual(refunded.getStack(i),original.getStack(i)),"Exact original bucket components refunded");
    var third=f.collector().east(32);w.getChunk(third);w.setBlockState(third,Blocks.BARREL.getDefaultState());
    var collected=NativeInventories.at(w,third);var output=NativeInventories.at(w,f.collector());
    for(int i=0;i<2;i++)collected.setStack(i,output.removeStack(i));
    var thirdSaved=NativeStoreCustody.persist(w,third);NativeStoreCustody.persist(w,f.collector());
    var restarted=new MoatBucketCustody(w,new CustodyJournal(path));
    for(int i=0;i<5;i++)restarted.refund(buckets,false);
    c.assertTrue(NativeInventories.at(w,f.collector()).isEmpty(),"Collected refund never replays after WAL reopen");
    c.assertTrue(ItemStack.areEqual(inventory(w,third,thirdSaved).getStack(0),original.getStack(0)),"Independent third collector save retains exact native vessel");
    restarted.retire(buckets);MoatWorld.retire(w,"moat:1",f.claim());c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,tickLimit=300,batchId="moat-native")
  public void moatPrivateWorldAdmissionEveryProofFailureExposesNoUnprovenFluidAndSavedReceiptResumes(TestContext c)throws Exception{
    int offset=230000;
    for(String boundary:List.of("write","sync","directory-force","read"))for(boolean after:List.of(false,true)){
      var f=fixture(c,offset);offset+=160;var w=f.world();var at=f.claim().cells().getFirst();
      var fired=new java.util.concurrent.atomic.AtomicBoolean();
      try{
        MoatWorld.apply(w,"moat:2",f.claim(),MoatClaims.Mode.LAVA,false,(name,post)->{
          if(name.equals(boundary)&&post==after&&fired.compareAndSet(false,true)){
            for(var p:f.claim().cells())c.assertTrue(w.getBlockState(p).isAir(),"No fluid visible to collector at proof fault");
            throw new java.io.IOException("injected "+boundary);
          }
        });throw new AssertionError("Proof fault not reached");
      }catch(java.io.IOException expected){c.assertTrue(fired.get(),"Requested native proof boundary reached");}
      for(var p:f.claim().cells())c.assertTrue(w.getBlockState(p).isAir(),"Failed native proof published no fluid");
      // Saved stage may exist or be replaced by an ordinary save of still-empty
      // live cells. Both restart prefixes are safe; exercise the latter here.
      var emptySaved=NativeStoreCustody.persist(w,at);reloadWorld(w,at,emptySaved);
      c.assertTrue(!emptySaved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).contains(MoatWorld.LEDGER_ID)
          &&((AttachmentTarget)w.getWorldChunk(at)).getAttached(MoatWorld.LEDGER)==null,
          "Clean absent ownership stays absent after actual native reconstruction; no empty tag is fabricated");
      for(int n=0;n<10&&!MoatWorld.apply(w,"moat:2",f.claim(),MoatClaims.Mode.LAVA,false,(name,post)->{});n++){}
      c.assertTrue(w.getBlockState(at).isOf(Blocks.LAVA),"Fresh checked admission resumes after absent receipt prefix");
      var staged=NativeStoreCustody.persist(w,at);reloadWorld(w,at,staged);
      c.assertEquals(((AttachmentTarget)w.getWorldChunk(at)).getAttached(MoatWorld.LEDGER),
          staged.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(MoatWorld.LEDGER_ID),
          "Existing native ownership is restored byte-exact without replacing its version or receipts");
      w.setBlockState(at,Blocks.DIAMOND_BLOCK.getDefaultState());
      MoatWorld.apply(w,"moat:2",f.claim(),MoatClaims.Mode.LAVA,false,(name,post)->{});
      c.assertTrue(w.getBlockState(at).isOf(Blocks.DIAMOND_BLOCK),"Saved fill receipt prevents re-admission over player pickup/edit");
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,tickLimit=300,batchId="moat-native")
  public void moatInterruptedPaymentOldAndNewIndependentSourcePrefixesReturnExactOriginalVesselsWithoutFill(TestContext c)throws Exception{
    int offset=240000;
    for(boolean savedDebit:List.of(false,true))for(String boundary:List.of("write","sync","directory-force","read")){
      var f=fixture(c,offset);offset+=160;var w=f.world();
      var path=Files.createTempDirectory("moat-source-prefix-").resolve("buckets.nbt");
      var journal=new CustodyJournal(path);var custody=new MoatBucketCustody(w,journal);
      var buckets=custody.prepare(f.source(),f.collector(),MoatClaims.Mode.LAVA,40);
      var oldSource=NativeStoreCustody.persist(w,f.source());var original=inventory(w,f.source(),oldSource);
      custody.begin(buckets);var fired=new java.util.concurrent.atomic.AtomicBoolean();
      var faulted=new MoatBucketCustody(w,journal,(name,after)->{
        if(name.equals(boundary)&&!after&&fired.compareAndSet(false,true))throw new java.io.IOException("source proof interruption");
      });
      try{faulted.owned(buckets);throw new AssertionError("Source fault not reached");}
      catch(java.io.IOException expected){c.assertTrue(fired.get(),"Native source proof fault reached");}
      var newSource=NativeStoreCustody.persist(w,f.source());
      reloadStore(w,f.source(),savedDebit?newSource:oldSource);
      var restarted=new MoatBucketCustody(w,new CustodyJournal(path));
      for(int n=0;n<8&&!restarted.refund(buckets,true);n++){}
      var saved=NativeStoreCustody.persist(w,f.source());var restored=inventory(w,f.source(),saved);
      for(int i=0;i<2;i++)c.assertTrue(ItemStack.areEqual(restored.getStack(i),original.getStack(i)),"Old/new source prefix conserves each exact original native vessel");
      c.assertTrue(NativeInventories.at(w,f.collector()).isEmpty(),"Cancellation creates no external refund or empty-vessel duplicates");
      for(var p:f.claim().cells())c.assertTrue(w.getBlockState(p).isAir(),"No source proof admitted public uncharged fluid");
      for(int n=0;n<4;n++)restarted.refund(buckets,true);
      c.assertTrue(ItemStack.areEqual(NativeInventories.at(w,f.source()).getStack(0),original.getStack(0)),"Repeated recovery does not refund again");
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,tickLimit=300,batchId="moat-native")
  public void moatMultiplayerSinglePaymentAndDeadBuilderBrokenStoreRecoverToExplicitNewNativeStore(TestContext c){
    var origin=c.getAbsolutePos(new BlockPos(1,20,1)).east(260000);
    var scenario=new MoatFixtureBootstrap.Step[1];
    var dispose=new java.util.concurrent.atomic.AtomicReference<Runnable>(()->{});
    MoatFixtureBootstrap.tickingSteps(c,List.of(origin.west(64),origin,origin.east(96),origin.east(80),origin.north(16)),()->{
      if(scenario[0]==null){scenario[0]=multiplayerRecovery(c,dispose::set);return false;}
      return scenario[0].run();
    },()->dispose.getAndSet(()->{}).run());
  }

  private static MoatFixtureBootstrap.Step multiplayerRecovery(TestContext c,java.util.function.Consumer<Runnable> dispose)throws Exception{
    var f=fixture(c,260000);var w=f.world();var at=f.claim().cells().getFirst();
    var collector=at.east(80);var recovery=at.north(16);
    for(var p:List.of(f.source(),collector,recovery)){
      w.getChunk(p);w.setBlockState(p,Blocks.BARREL.getDefaultState());
      w.setBlockState(p.north(),Blocks.AIR.getDefaultState());w.setBlockState(p.north().up(),Blocks.AIR.getDefaultState());
      w.setBlockState(p.north().down(),Blocks.STONE_BRICKS.getDefaultState());
    }
    // Refill after fixture source barrel replacement, using real opaque native data.
    for(int i=0;i<2;i++){
      var vessel=new ItemStack(Items.LAVA_BUCKET);vessel.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Concurrent original "+i));
      var n=new NbtCompound();n.putInt("foreign",200+i);vessel.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(n));
      NativeInventories.at(w,f.source()).setStack(i,vessel);
    }
    var original=inventory(w,f.source(),NativeStoreCustody.persist(w,f.source()));
    var builder=net.minecraft.entity.EntityType.VILLAGER.create(w);
    if(builder==null)throw new AssertionError("Native builder unavailable");
    dispose.accept(builder::discard);
    builder.refreshPositionAndAngles(at.getX(),at.getY()+1,at.getZ()+4,0,0);c.assertTrue(w.spawnEntity(builder),"Actual native builder spawn accepted");
    var town=new com.google.gson.JsonObject();town.addProperty("id","moat-multiplayer-native");town.addProperty("faction","friendly");
    town.addProperty("builder",builder.getUuidAsString());var buildings=new com.google.gson.JsonArray();var b=new com.google.gson.JsonObject();
    var origin=f.claim().origin();b.addProperty("x",origin.getX());b.addProperty("y",origin.getY());b.addProperty("z",origin.getZ());
    var basin=new com.google.gson.JsonObject();basin.addProperty("version",1);basin.addProperty("migration","commissioned-dry");basin.addProperty("fillableCount",40);
    var cells=new com.google.gson.JsonArray();for(var p:f.claim().cells()){
      var row=new com.google.gson.JsonArray();row.add(p.getX()-origin.getX());row.add(p.getY()-origin.getY());row.add(p.getZ()-origin.getZ());cells.add(row);
    }basin.add("cells",cells);b.add("moatBasin",basin);buildings.add(b);town.add("completed",buildings);
    SettlementState.get(w).towns.add(town);
    Runnable removeTown=()->SettlementState.get(w).towns.remove(town);
    dispose.accept(()->MoatFixtureBootstrap.cleanup(removeTown,builder::discard));
    var first=c.createMockCreativeServerPlayerInWorld();
    dispose.accept(()->MoatFixtureBootstrap.cleanup(removeTown,first::discard,builder::discard));
    var second=c.createMockCreativeServerPlayerInWorld();
    dispose.accept(()->MoatFixtureBootstrap.cleanup(removeTown,first::discard,second::discard,builder::discard));
    first.refreshPositionAndAngles(at.getX(),at.getY()+1,at.getZ()+4,0,0);
    second.refreshPositionAndAngles(at.getX(),at.getY()+1,at.getZ()+4,0,0);
    return ()->{
    if(w.getEntity(builder.getUuid())!=builder)return false; // Actual UUID publication, no guessed fixed wait.
    try{
      NativeMoats.request(first,town,1,MoatClaims.Mode.LAVA,f.source(),collector);
      boolean refused=false;try{NativeMoats.request(second,town,1,MoatClaims.Mode.LAVA,f.source(),collector);}
      catch(IllegalArgumentException expected){refused=true;}
      c.assertTrue(refused,"Second native player request cannot double-charge same claim");
      c.assertTrue(NativeInventories.at(w,f.source()).isEmpty(),"Only two actual filled vessels debited; no empty vessels issued");
      builder.discard();w.setBlockState(f.source(),Blocks.AIR.getDefaultState());
      NativeMoats.request(second,town,1,MoatClaims.Mode.DRY,BlockPos.ORIGIN,BlockPos.ORIGIN);
      NativeMoats.recoveryStore(second,town,1,recovery);
      var s=NativeMoats.state(w);var claim=MoatControls.fromBuilding(b);
      for(int i=0;i<10;i++){
        var o=NativeMoats.current(s,claim.id());
        if(o!=null)NativeMoats.advance(w,s,o);
      }
      for(var key:new ArrayList<>(s.root.getCompound("operations").getKeys())){
        var terminal=s.root.getCompound("operations").getCompound(key);
        if(terminal.getString("phase").equals("done")&&MoatClaims.decode(terminal.getCompound("claim")).id().equals(claim.id()))NativeMoats.advance(w,s,terminal.copy());
      }
      var saved=inventory(w,recovery,NativeStoreCustody.persist(w,recovery));
      for(int i=0;i<2;i++)c.assertTrue(ItemStack.areEqual(saved.getStack(i),original.getStack(i)),"Dead builder/broken source recovers exact original vessel into chosen physical store");
      c.assertTrue(w.getBlockState(f.source()).isAir(),"Missing source equipment is not rebuilt or locked");
      for(var p:f.claim().cells())c.assertTrue(w.getBlockState(p).isAir(),"Cancelled payment admits no uncharged fill");
      c.assertTrue(NativeInventories.at(w,collector).isEmpty(),"Unadmitted original collector receives no duplicate refund");
    }finally{
      MoatFixtureBootstrap.cleanup(removeTown,first::discard,second::discard,builder::discard);
      dispose.accept(()->{});
    }
    return true;
    };
  }
}

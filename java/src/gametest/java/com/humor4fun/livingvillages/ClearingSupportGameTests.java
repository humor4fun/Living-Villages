package com.humor4fun.livingvillages;

import java.util.*;
import com.google.gson.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.*;

/** Actual Orders -> native walking -> producer fixtures; authored, not an observed old-head failure. */
public class ClearingSupportGameTests implements FabricGameTest {
  @GameTest(templateName="living_villages:clearing_support",batchId="clearing-sole-support",tickLimit=3000)
  public void actualDispatchRetainsSoleBridgeUntilFarSideWorkThenClearsItsCommissionedFloor(TestContext c)throws Exception{run(c,"sole");}
  @GameTest(templateName="living_villages:clearing_support",batchId="clearing-alternate-support",tickLimit=3000)
  public void actualDispatchCanClearBridgeFirstWhenNativeWalkingUsesAnAlternateReturnRoute(TestContext c)throws Exception{run(c,"alternate");}
  @GameTest(templateName="living_villages:clearing_support",batchId="clearing-full-floor",tickLimit=3000)
  public void actualDispatchCompletesEveryCommissionedCorridorFloorWithoutBanningSupportHarvest(TestContext c)throws Exception{run(c,"floor");}
  @GameTest(templateName="living_villages:clearing_support",batchId="clearing-blocked-support",tickLimit=1200)
  public void actualDispatchWithNoSupportedRemainingAccessWaitsWithoutToolOrTerrainDebit(TestContext c)throws Exception{run(c,"blocked");}

  private static JsonObject at(BlockPos at){var p=new JsonObject();p.addProperty("x",at.getX());p.addProperty("y",at.getY());p.addProperty("z",at.getZ());return p;}
  private static Inventory inventory(ServerWorld w,BlockPos at,NbtCompound image){for(var raw:image.getList("block_entities",10)){var n=(NbtCompound)raw;if(n.getInt("x")==at.getX()&&n.getInt("y")==at.getY()&&n.getInt("z")==at.getZ())return (Inventory)BlockEntity.createFromNbt(at,Blocks.BARREL.getDefaultState(),n,w.getRegistryManager());}throw new AssertionError("Actual native store absent");}
  private static void run(TestContext c,String scenario)throws Exception {
    var w=c.getWorld();c.assertTrue(w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_TILE_DROPS),"Native loot fixture requires the declared default tile-drops game rule");var origin=c.getAbsolutePos(new BlockPos(12,8,8));var start=origin.up();var bridge=origin.east(2);var far=origin.east(9).up();var output=start.north();boolean floors=scenario.equals("floor"),blocked=scenario.equals("blocked"),alternate=scenario.equals("alternate");
    var forced=new HashSet<Long>();
    for(int x=(origin.getX()-9)>>4;x<=((origin.getX()+13)>>4);x++)for(int z=(origin.getZ()-4)>>4;z<=((origin.getZ()+4)>>4);z++){long key=ChunkPos.toLong(x,z);if(!w.getForcedChunks().contains(key)){forced.add(key);w.setChunkForced(x,z,true);}w.getChunk(new BlockPos(x<<4,origin.getY(),z<<4));}
    // The declared 32x16x32 template contains the entire moat, house and
    // 14x21 project bounds. The old 8-cube template placed cases only 13 blocks
    // apart while these 23-wide edits overlapped retained prior participants.
    // A >1-block void moat makes the sole/alternate path a real native fixture
    // property; neighboring test structures cannot secretly supply a stepping stone.
    for(int x=-9;x<=13;x++)for(int z=-4;z<=4;z++)for(int y=-4;y<=5;y++)w.setBlockState(origin.add(x,y,z),Blocks.AIR.getDefaultState());
    for(int x=-7;x<=10;x++)w.setBlockState(origin.east(x),Blocks.STONE.getDefaultState());
    if(alternate){for(int x=0;x<=10;x++)w.setBlockState(origin.add(x,0,2),Blocks.STONE.getDefaultState());for(int x:new int[]{0,10})w.setBlockState(origin.add(x,0,1),Blocks.STONE.getDefaultState());}
    if(blocked)for(int y=1;y<=3;y++)w.setBlockState(origin.add(4,y,0),Blocks.BEDROCK.getDefaultState());
    // Real home, intact native bed, membership/roster and actual tool/store.
    for(int x=-7;x<=-3;x++)for(int z=-2;z<=2;z++){w.setBlockState(origin.add(x,0,z),Blocks.OAK_PLANKS.getDefaultState());w.setBlockState(origin.add(x,3,z),Blocks.OAK_PLANKS.getDefaultState());if(x==-7||x==-3||z==-2||z==2)for(int y=1;y<=2;y++)if(!(x==-3&&z==0))w.setBlockState(origin.add(x,y,z),Blocks.OAK_PLANKS.getDefaultState());}
    var bed=origin.add(-6,1,0);var bedState=Blocks.RED_BED.getDefaultState().with(BedBlock.FACING,Direction.EAST);w.setBlockState(bed,bedState.with(BedBlock.PART,BedPart.FOOT),Block.NOTIFY_LISTENERS);w.setBlockState(bed.east(),bedState.with(BedBlock.PART,BedPart.HEAD),Block.NOTIFY_LISTENERS);w.setBlockState(output,Blocks.BARREL.getDefaultState());((Inventory)w.getBlockEntity(output)).clear();
    var positions=new ArrayList<BlockPos>();if(floors){for(int x=1;x<=7;x++)positions.add(origin.east(x));}else{positions.add(bridge);positions.add(far);w.setBlockState(far,Blocks.DIAMOND_ORE.getDefaultState());}
    for(var p:positions)ClearingSourceGameTests.fixtureNatural(w,p); // Controlled source preconditions, not natural-generation proof.
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("faction","friendly");town.addProperty("populationLimit",16);town.addProperty("x",start.getX());town.addProperty("y",start.getY());town.addProperty("z",start.getZ());town.addProperty("name","Native support "+scenario);town.addProperty("builder","");town.addProperty("paused",true);town.addProperty("project",NativeCatalog.find("cottage","parlor").get("file").getAsString());for(String key:List.of("completed","residents","stores"))town.add(key,new JsonArray());town.getAsJsonArray("stores").add(output.asLong());town.add("credit",new JsonObject());
    // Match SettlementRuntime.discover's required clocks and saved plan seed.
    // Even paused towns run the real 100-tick settlement clock callback.
    town.addProperty("last",w.getTime());town.addProperty("bank",0L);town.addProperty("age",0L);town.addProperty("layoutSeed",240L);
    c.assertTrue(town.get("last").getAsLong()==w.getTime()&&town.get("bank").getAsLong()==0L&&town.get("age").getAsLong()==0L&&town.get("layoutSeed").getAsLong()==240L,"Support fixture starts with the required native settlement clock and saved plan defaults");
    var designLayout=NativeCatalog.byFile(town.get("project").getAsString());
    c.assertTrue(12+designLayout.get("width").getAsInt()<=32&&8+designLayout.get("depth").getAsInt()<=32,"Declared native fixture region contains the full project protection bounds");
    var house=at(origin.add(-7,0,-2));house.addProperty("file",town.get("project").getAsString());house.addProperty("w",5);house.addProperty("h",4);house.addProperty("d",5);house.add("beds",JsonParser.parseString("[{\"x\":1,\"y\":1,\"z\":2}]"));town.getAsJsonArray("completed").add(house);
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(start.getX()+.5,start.getY(),start.getZ()+.5,0,0);worker.role("miner");worker.membership(town);worker.getBrain().remember(MemoryModuleType.HOME,GlobalPos.create(w.getRegistryKey(),bed));w.spawnEntity(worker);var tool=new ItemStack(Items.DIAMOND_PICKAXE);tool.setDamage(17);tool.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Support-route exact tool "+town.get("id").getAsString()));worker.pack().setStack(0,tool.copy());var resident=new JsonObject();resident.addProperty("uuid",worker.getUuidAsString());resident.addProperty("bed",bed.asLong());resident.addProperty("role","miner");town.getAsJsonArray("residents").add(resident);SettlementPopulation.validate(town);
    c.assertTrue(w.getBlockState(bed).get(BedBlock.PART)==BedPart.FOOT&&w.getBlockState(bed.east()).get(BedBlock.PART)==BedPart.HEAD,"Real housed native crew has an intact bed and registered home");
    var job=new JsonObject();job.addProperty("phase","funding");job.addProperty("x",origin.getX());job.addProperty("y",origin.getY()-1);job.addProperty("z",origin.getZ());job.addProperty("layoutSeed",240);job.addProperty("clearingRequired",true);job.add("palette",new JsonObject());var template=new JsonObject();var blocks=new JsonArray();var before=new JsonArray();var palette=new JsonArray();var frozen=new JsonArray();
    for(var p:positions){var b=new JsonArray();b.add(p.getX()-origin.getX());b.add(p.getY()-origin.getY()+1);b.add(p.getZ()-origin.getZ());b.add(0);blocks.add(b);before.add(palette.size());palette.add(NativeCatalog.encode(w.getBlockState(p)));var cell=new JsonObject();cell.add("at",at(p));cell.addProperty("before",NativeCatalog.encode(w.getBlockState(p)));cell.addProperty("kind","terrain");cell.addProperty("tool","pickaxe");frozen.add(cell);NativeStoreCustody.persist(w,p);}
    for(String dimension:List.of("width","height","depth"))template.add(dimension,designLayout.get(dimension).deepCopy());
    template.add("blocks",blocks);job.add("template",template);job.add("before",before);job.add("beforePalette",palette);town.add("job",job);var design=template.deepCopy();var o=new JsonObject();var order=UUID.randomUUID();o.addProperty("schema",1);o.addProperty("id",order.toString());o.addProperty("binding",ClearingOrders.binding(town));o.addProperty("reviewComplete",true);o.addProperty("surveyCursor",positions.size());o.addProperty("cursor",0);o.addProperty("state","approved");o.addProperty("reason","Actual native dispatch support fixture");o.addProperty("cancel",false);o.add("operation",JsonNull.INSTANCE);if(scenario.equals("sole")||blocked){var first=new JsonArray();first.add(frozen.get(0));var later=new JsonArray();later.add(frozen.get(1));var batches=new JsonArray();batches.add(later);o.add("cells",first);o.add("batches",batches);}else{o.add("cells",frozen);o.add("batches",new JsonArray());}o.add("origin",at(origin.down()));var crew=new JsonObject();crew.addProperty("miner",worker.getUuidAsString());o.add("crew",crew);town.add("clearing",o);try{ClearingFixtureJobs.publish(c,town,worker);}catch(RuntimeException|Error failure){for(long packed:forced){var cp=new ChunkPos(packed);w.setChunkForced(cp.x,cp.z,false);}throw failure;}try{NativeStoreCustody.persist(w,output);
    // A real ordinary serializer/forced-region round trip must retain Fabric's
    // pre-existing native provenance attachment before any tool/source debit.
    // This detects an early-return callback which bypasses Fabric serialization.
    var provenance=((AttachmentTarget)w.getWorldChunk(output)).getAttached(ClearingProtection.ORIGIN).copy();
    var ordinary=NativeStoreCustody.persist(w,output);
    c.assertTrue(ordinary.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound("living_villages:clearing_generated").equals(provenance),"Ordinary serialization retains the actual Fabric attachment before dispatch");
    c.assertTrue(GraveDisk.chunk(w,new ChunkPos(output),false).getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound("living_villages:clearing_generated").equals(provenance),"Forced native region retains the same independently read Fabric attachment");
    c.assertTrue(template.get("width").getAsInt()>7&&template.get("height").getAsInt()>1&&template.get("depth").getAsInt()>0,"Real commissioned template includes the dimensions required by shared plot protection");
    boolean[] done={false},baseline={false},deferredBridge={false};int[] ticks={0};long[] firstProposal={Long.MIN_VALUE},firstIssued={Long.MIN_VALUE};double[] maxZ={worker.getZ()};var sourceProofs=new NbtCompound();var creditProofs=new NbtCompound();var toolProofs=new NbtCompound();var trace=new NbtList();var sourceIds=new HashMap<String,Long>();
    c.runAtEveryTick(()->{if(done[0])return;try {
      c.assertTrue(++ticks[0]<(blocked?1100:2800),"Bounded actual support-dispatch fixture");maxZ[0]=Math.max(maxZ[0],worker.getZ());
      if(!baseline[0]){try{RouteEntityIO.persistPhysical(w,worker,(a,b)->{},null);}catch(java.io.IOException loading){return;}baseline[0]=true;}
      var j=ClearingOrders.journal(w);
      for(String id:j.ids()) {
        var r=j.get(id);if(!r.getUuid("order").equals(order))continue;long p=r.getLong("source");sourceIds.put(id,p);if(firstIssued[0]==Long.MIN_VALUE)firstIssued[0]=p;
        if(r.getBoolean("harvested")){var location=BlockPos.fromLong(p);var image=ClearingRecovery.disk(w,location);c.assertTrue(ClearingAfterimage.escrow(image).getCompound(id).equals(ClearingRecovery.sourceReceipt(location,NativeCatalog.state(r.getString("before")),r.getCompound("rewards"))),"Actual cold source receipt and opaque escrow precede proof cursor");ClearingAfterimage.remove(image,location,NbtHelper.fromBlockState(Blocks.AIR.getDefaultState()));sourceProofs.put(id,image);
          var imageOut=ClearingRecovery.disk(w,output);if(imageOut.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).contains(id+":0"))creditProofs.put(id,imageOut);
          if(r.getBoolean("toolReturned")){var physical=ClearingToolIssue.participant(ClearingToolIssue.saved(w,worker.getChunkPos()),worker.getUuid());c.assertTrue(physical.getCompound(ClearingToolIssue.KEY).getCompound(id+"/return").equals(r.getCompound("returnTool")),"Real independent native entity-region return receipt");toolProofs.put(id,physical);}
        }
      }
      ClearingOrders.stepNative(w,town,o,true);
      var docks=j.plan(order).getCompound("returnStands");
      if(docks.contains(Long.toString(output.asLong()),4))c.assertEquals(docks.getLong(Long.toString(output.asLong())),start.asLong(),"Native store previsit remains the same walking return anchor even when another isolated support has a mining-range ray to output");
      var proposal=ClearingAccess.proposal(w,worker.getUuid());
      if(proposal!=null){if(firstProposal[0]==Long.MIN_VALUE)firstProposal[0]=proposal.source().asLong();if(proposal.source().equals(bridge)&&proposal.status()==ClearingAccess.Status.DEFERRED)deferredBridge[0]=true;
        var event=new NbtCompound();event.putInt("tick",ticks[0]);event.putLong("proposed",proposal.source().asLong());event.putString("status",proposal.status().name());event.putLong("worker",worker.getBlockPos().asLong());event.putInt("cursor",o.get("cursor").getAsInt());if(trace.size()<2800)trace.add(event);
      }
      c.assertTrue(job.get("template").equals(design)&&job.get("layoutSeed").getAsInt()==240,"Commissioned design and saved seed never reorder with support dependencies");
      if(!floors&&!alternate&&!w.getBlockState(far).isAir())c.assertTrue(w.getBlockState(bridge).isOf(Blocks.STONE),"Sole support stays until far-side commissioned cell is physically harvested");
      if(blocked) {
        if(ticks[0]<350)return;c.assertTrue(deferredBridge[0]&&sourceIds.isEmpty()&&j.ids().stream().noneMatch(id->j.get(id).getUuid("order").equals(order)),"Actual pipeline has no issued tool/source operation for the no-access fixture, independently of other retained orders");c.assertTrue(ItemStack.areEqual(worker.pack().getStack(0),tool)&&w.getBlockState(bridge).isOf(Blocks.STONE)&&w.getBlockState(far).isOf(Blocks.DIAMOND_ORE),"Physical original tool and both original source faces remain intact");c.assertTrue(o.get("reason").getAsString().contains("support")||o.get("reason").getAsString().contains("access"),"Actionable support/access wait");o.addProperty("cancel",true);ClearingOrders.stepNative(w,town,o,true);
      }else {
        if(!o.get("state").getAsString().equals("clear"))return;
        if(!floors){c.assertEquals(firstProposal[0],bridge.asLong(),"Actual store-previsit/frontier pipeline proposed the bridge before the far cell; this is not a direct begin shortcut");if(alternate){c.assertEquals(firstIssued[0],bridge.asLong(),"An actual alternate route permits the commissioned bridge first");c.assertTrue(maxZ[0]>origin.getZ()+1.8,"Actual native navigation used the alternate walkway");}else{c.assertTrue(deferredBridge[0],"Raw proposed support was deferred before tool debit");c.assertEquals(firstIssued[0],far.asLong(),"Actual native dispatch selected reachable far-side work first");}}
        c.assertEquals(sourceProofs.getSize(),positions.size(),"Every commissioned cell has retained raw physical source proof");c.assertEquals(creditProofs.getSize(),positions.size(),"Every actual loot credit has retained raw native recipient proof");c.assertEquals(toolProofs.getSize(),positions.size(),"Each exact tool return has independent physical native proof");for(var p:positions)c.assertTrue(w.getBlockState(p).isAir(),"No commissioned floor/cell was skipped");var expected=tool.copy();expected.setDamage(17+positions.size());c.assertTrue(ItemStack.areEqual(worker.pack().getStack(0),expected),"Original actual tool, metadata and exact native wear conserved");
        var physical=inventory(w,output,ClearingRecovery.disk(w,output));int count=0;for(int slot=0;slot<physical.size();slot++)if(physical.getStack(slot).isOf(Items.COBBLESTONE)||physical.getStack(slot).isOf(Items.DIAMOND))count+=physical.getStack(slot).getCount();c.assertEquals(count,positions.size(),"Actual physical output in addition to native receipts");c.assertFalse(job.has("clearingRequired"),"Only full clearance releases construction");
      }
      var proof=new NbtCompound();proof.putString("case",scenario);proof.put("trace",trace);proof.put("sources",sourceProofs);proof.put("credits",creditProofs);proof.put("tools",toolProofs);proof.put("output",ClearingRecovery.disk(w,output));proof.putLong("firstProposal",firstProposal[0]);proof.putLong("firstIssued",firstIssued[0]);var file=w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/access-fixtures/"+order+".nbt");
      // CustodyJournal.write requires its parent to exist. This is a fresh
      // fixture-only directory, not the production clearing authority directory.
      java.nio.file.Files.createDirectories(file.getParent());
      CustodyJournal.forceDirectory(file.getParent().getParent());
      CustodyJournal.write(file,proof);
      c.assertTrue(CustodyJournal.read(file).equals(proof),"Retained raw support fixture proof survives actual file round trip before native success");
      LivingVillages.LOGGER.info("LV_CLEARING_SUPPORT_NATIVE case={} proposal={} firstIssued={} proof={}",scenario,firstProposal[0],firstIssued[0],file);done[0]=true;ClearingFixtureJobs.cleanup(w,town,worker);for(long packed:forced){var cp=new ChunkPos(packed);w.setChunkForced(cp.x,cp.z,false);}c.complete();
    }catch(ClearingHarvest.Wait pendingAccess){}catch(Exception|Error ex){
      LivingVillages.LOGGER.error("LV_CLEARING_SUPPORT_FAILURE case={} worker={} order={} proposal={} sourceProofs={} creditProofs={} toolProofs={}",scenario,worker.getPos(),o,ClearingAccess.proposal(w,worker.getUuid()),sourceProofs.getKeys(),creditProofs.getKeys(),toolProofs.getKeys(),ex);
      // A failed async case must retain its raw files/receipts but cannot leave
      // a live settlement/worker to contaminate later unrelated server cases.
      done[0]=true;var failure=ClearingFixtureJobs.failed(w,town,ex,worker);
      for(long packed:forced){var cp=new ChunkPos(packed);w.setChunkForced(cp.x,cp.z,false);}
      throw failure;
    }});
    }catch(Exception|Error setupFailure){
      var failure=ClearingFixtureJobs.failed(w,town,setupFailure,worker);
      for(long packed:forced){var cp=new ChunkPos(packed);w.setChunkForced(cp.x,cp.z,false);}
      throw failure;
    }
  }
}

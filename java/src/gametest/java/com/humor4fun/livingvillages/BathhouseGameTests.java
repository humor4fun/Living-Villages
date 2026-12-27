package com.humor4fun.livingvillages;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;

/** Exercises the live player, blocks, inventory and production session tick. No receipt substitutes. */
public class BathhouseGameTests implements FabricGameTest {
  private record Guest(ServerPlayerEntity player, EmbeddedChannel channel) {}
  private record Fixture(TestContext context, List<Guest> guests, ServerPlayerEntity player,WorkerEntity attendant,JsonObject town,BlockPos bath,BlockPos changing,BlockPos station) implements AutoCloseable {
    @Override public void close() { cleanup(context,this); }
  }
  private static Guest survivalGuest(TestContext c) {
    var w=c.getWorld();var id=UUID.randomUUID();
    var profile=new GameProfile(id,"bath-"+id.toString().substring(0,8));
    var data=ConnectedClientData.createDefault(profile,false);
    var player=new ServerPlayerEntity(w.getServer(),w,profile,data.syncedOptions());
    var connection=new ClientConnection(NetworkSide.SERVERBOUND);
    var channel=new EmbeddedChannel(connection);
    try {
      w.getServer().getPlayerManager().onPlayerConnect(connection,player,data);
      player.changeGameMode(GameMode.SURVIVAL);
      c.assertTrue(!player.isCreative()&&!player.isSpectator()&&player.interactionManager.getGameMode()==GameMode.SURVIVAL,"Native guest actually uses Survival semantics");
      return new Guest(player,channel);
    } catch(RuntimeException|Error ex) {
      if(w.getServer().getPlayerManager().getPlayer(id)==player)w.getServer().getPlayerManager().remove(player);
      player.discard();channel.finishAndReleaseAll();throw ex;
    }
  }
  private static Fixture fixture(TestContext c) {
    var w=c.getWorld();var bath=c.getAbsolutePos(new BlockPos(3,3,3));
    var changing=bath.east().up();var station=changing.east();var bed=bath.add(0,0,5);
    for(int x=-1;x<=3;x++)for(int z=-1;z<=1;z++)for(int y=-1;y<=2;y++)
      w.setBlockState(bath.add(x,y,z),y==-1?Blocks.STONE.getDefaultState():Blocks.AIR.getDefaultState());
    // Full native rim at water level retains the basin. The dry changing feet
    // stand one block above it; a level air-only exit would flood on fluid ticks.
    for(var side:new BlockPos[]{bath.north(),bath.south(),bath.west(),bath.east()})w.setBlockState(side,Blocks.STONE.getDefaultState());
    w.setBlockState(bath,Blocks.WATER.getDefaultState());w.setBlockState(station,Blocks.BARREL.getDefaultState());
    w.setBlockState(bed.down(),Blocks.STONE.getDefaultState());w.setBlockState(bed.south().down(),Blocks.STONE.getDefaultState());
    w.setBlockState(bed,Blocks.WHITE_BED.getDefaultState().with(BedBlock.FACING,Direction.SOUTH));
    w.setBlockState(bed.south(),Blocks.WHITE_BED.getDefaultState().with(BedBlock.FACING,Direction.SOUTH).with(BedBlock.PART,net.minecraft.block.enums.BedPart.HEAD));
    var worker=VillageEntities.WORKER.create(w);c.assertTrue(worker!=null,"Create native Bath Attendant");worker.role("bath_attendant");worker.setAiDisabled(true);
    worker.refreshPositionAndAngles(changing.getX()+.5,changing.getY(),changing.getZ()+.5,0,0);w.spawnEntity(worker);
    var guest=survivalGuest(c);var p=guest.player;
    p.refreshPositionAndAngles(bath.getX()+.5,bath.getY(),bath.getZ()+.5,0,0);p.setNoGravity(true);p.setHealth(10);p.getHungerManager().setFoodLevel(10);
    worker.setCustomer(p); // Keep ambient trading/navigation out of this native service fixture.
    p.getInventory().setStack(0,new ItemStack(Items.WATER_BUCKET));p.getInventory().setStack(1,new ItemStack(Items.WHITE_WOOL));
    var keepsake=new ItemStack(Items.DIAMOND_PICKAXE);keepsake.setDamage(37);keepsake.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Do not wash"));p.getInventory().setStack(2,keepsake);
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("name","Bath fixture");
    // This fixture remains alive across real settlement ticks. Supply the saved-town
    // schema and block unrelated project starts; growth pause alone is insufficient.
    town.addProperty("x",bath.getX());town.addProperty("y",bath.getY());town.addProperty("z",bath.getZ());town.addProperty("builder","");
    town.addProperty("last",w.getTime());town.addProperty("age",0L);town.addProperty("bank",0L);town.addProperty("paused",true);town.addProperty("blocked",true);town.addProperty("workersPaused",false);
    town.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());town.add("credit",new JsonObject());town.add("completed",new JsonArray());town.add("residents",new JsonArray());worker.membership(town);
    // Full saved station snapshot: compatibility must not require a new layout file.
    String file="bathhouse--retired_full_snapshot.json.gz";
    var origin=bath.add(-1,-1,-1);
    var b=new JsonObject();b.addProperty("file",file);b.addProperty("name","Bath fixture");b.addProperty("x",origin.getX());b.addProperty("y",origin.getY());b.addProperty("z",origin.getZ());
    b.addProperty("w",5);b.addProperty("h",5);b.addProperty("d",8);b.add("stocked",new JsonArray());b.add("beds",new JsonArray());b.add("workplaces",new JsonArray());
    var palette=new JsonObject();palette.addProperty("wood","oak");palette.addProperty("stone","minecraft:stone");palette.addProperty("grass","minecraft:grass_block");palette.addProperty("leaves","minecraft:oak_leaves");b.add("palette",palette);
    var savedBed=new JsonObject();savedBed.addProperty("x",bed.getX()-origin.getX());savedBed.addProperty("y",bed.getY()-origin.getY());savedBed.addProperty("z",bed.getZ()-origin.getZ());b.getAsJsonArray("beds").add(savedBed);
    var slot=new JsonObject();slot.addProperty("role","bath_attendant");slot.addProperty("slot",0);slot.addProperty("stationType","minecraft:barrel");slot.addProperty("x",changing.getX()-origin.getX());slot.addProperty("y",changing.getY()-origin.getY());slot.addProperty("z",changing.getZ()-origin.getZ());
    var local=new JsonObject();local.addProperty("x",station.getX()-origin.getX());local.addProperty("y",station.getY()-origin.getY());local.addProperty("z",station.getZ()-origin.getZ());slot.add("station",local);b.getAsJsonArray("workplaces").add(slot);town.getAsJsonArray("completed").add(b);
    var r=new JsonObject();r.addProperty("uuid",worker.getUuidAsString());r.addProperty("role","bath_attendant");r.addProperty("slot",file+":0");r.addProperty("bed",bed.asLong());town.getAsJsonArray("residents").add(r);SettlementState.get(w).towns.add(town);
    var f=new Fixture(c,new ArrayList<>(List.of(guest)),p,worker,town,bath,changing,station);
    checked(f,()->{SettlementPopulation.validate(town);c.assertTrue(SettlementRuntime.protectedAt(w,station),"Complete saved footprint participates in native protection");});
    return f;
  }
  private static void cleanup(TestContext c,Fixture f) {
    var guests=List.copyOf(f.guests);f.guests.clear();
    BathhouseService.stop(f.attendant);f.attendant.discard();SettlementState.get(c.getWorld()).towns.remove(f.town);
    for(var guest:guests) {
      var p=guest.player;BathhouseService.stop(p);
      try { if(c.getWorld().getServer().getPlayerManager().getPlayer(p.getUuid())==p)c.getWorld().getServer().getPlayerManager().remove(p); }
      finally {p.discard();guest.channel.finishAndReleaseAll();}
    }
  }
  private static void checked(Fixture f,Runnable action) {
    try {action.run();} catch(RuntimeException|Error ex) {
      try {f.close();}catch(RuntimeException|Error cleanup){ex.addSuppressed(cleanup);}
      throw new IllegalArgumentException("Native Bath fixture failed",ex);
    }
  }
  private static void refused(TestContext c,Runnable action) {boolean rejected=false;try{action.run();}catch(IllegalArgumentException ex){rejected=true;}c.assertTrue(rejected,"Unsafe/unsupplied session must be rejected");}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="bathhouse",tickLimit=260)
  public void suppliedAttendedNativeSessionHealsOnceAndPersistsCompletion(TestContext c) {
    var f=fixture(c);var w=c.getWorld();var before=f.player.getInventory().getStack(2).copy();
    checked(f,()->BathhouseService.request(f.player,f.attendant));
    c.runAtTick(100,()->checked(f,()->{c.assertFalse(f.town.has("job"),"Bath-only fixture cannot start unrelated construction");c.assertTrue(w.getBlockState(f.changing).isAir()&&w.getBlockState(f.bath).isOf(Blocks.WATER)&&w.getFluidState(f.bath).isStill(),"Actual fluid ticks retain source water and the dry raised changing feet cell");c.assertEquals(f.player.getHealth(),10F,"No early benefit");c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.WATER_BUCKET),"Unused supply remains native until attended use ends");}));
    c.runAtTick(210,()->checked(f,()->{
      c.assertEquals(f.player.getHealth(),14F,"Actual production ticks restore exactly two hearts");
      c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.BUCKET),"Real water spent; reusable bucket returned");
      c.assertEquals(f.player.getInventory().getStack(1).getCount(),1,"Real towel retained after rinsing");c.assertTrue(ItemStack.areEqual(before,f.player.getInventory().getStack(2)),"Native keepsake components preserved");
      refused(c,()->BathhouseService.request(f.player,f.attendant));BathhouseService.tick(w);c.assertEquals(f.player.getHealth(),14F,"No replay");
      var state=SettlementState.get(w);var decoded=SettlementState.read(state.writeNbt(new net.minecraft.nbt.NbtCompound(),w.getRegistryManager()),w.getRegistryManager());
      c.assertEquals(decoded.bathReceipts.getAsJsonObject(f.player.getUuidAsString()).get("state").getAsString(),"completed","Native saved completion retained");
      c.assertEquals(decoded.clinicCooldowns,state.clinicCooldowns,"Free clinic state preserved");cleanup(c,f);c.complete();
    }));
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="bathhouse")
  public void nativeMissingAndNamedSuppliesCannotChargeOrHeal(TestContext c) {
    try(var f=fixture(c)) {f.player.getInventory().setStack(1,ItemStack.EMPTY);refused(c,()->BathhouseService.request(f.player,f.attendant));
    f.player.getInventory().setStack(1,new ItemStack(Items.WHITE_WOOL));var water=f.player.getInventory().getStack(0);water.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Do not pour"));var before=water.copy();
    refused(c,()->BathhouseService.request(f.player,f.attendant));c.assertTrue(ItemStack.areEqual(before,f.player.getInventory().getStack(0)),"Named native water untouched");
    c.assertEquals(f.player.getHealth(),10F,"No phantom benefit");cleanup(c,f);c.complete();
    }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="bathhouse")
  public void nativeConcurrentRequestAndChangedSupplyNeverDoubleAllocate(TestContext c) {
    try(var f=fixture(c)) {BathhouseService.request(f.player,f.attendant);refused(c,()->BathhouseService.request(f.player,f.attendant));
    var otherGuest=survivalGuest(c);f.guests.add(otherGuest);var other=otherGuest.player;other.setHealth(10);
    other.refreshPositionAndAngles(f.bath.getX()+.5,f.bath.getY(),f.bath.getZ()+.5,0,0);
    other.getInventory().setStack(0,new ItemStack(Items.WATER_BUCKET));other.getInventory().setStack(1,new ItemStack(Items.WHITE_WOOL));
    c.assertFalse(other.getUuid().equals(f.player.getUuid()),"Competing request uses a distinct native guest");
    refused(c,()->BathhouseService.request(other,f.attendant));c.assertTrue(other.getInventory().getStack(0).isOf(Items.WATER_BUCKET),"Competing guest keeps water");other.discard();
    var water=f.player.getInventory().getStack(0).copy();f.player.getInventory().setStack(0,new ItemStack(Items.DIAMOND));BathhouseService.tick(c.getWorld());
    c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.DIAMOND),"Interfering native item preserved");c.assertEquals(f.player.getHealth(),10F,"No benefit after changed supply");
    f.player.getInventory().setStack(0,water);BathhouseService.request(f.player,f.attendant);BathhouseService.stop(f.attendant);BathhouseService.tick(c.getWorld());c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.WATER_BUCKET),"Cancelled water remains refundable/unspent");cleanup(c,f);c.complete();
    }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="bathhouse")
  public void nativeLavaChangesAndAbsentAttendantStopBeforeSpending(TestContext c) {
    try(var f=fixture(c)) {var w=c.getWorld();BathhouseService.request(f.player,f.attendant);w.setBlockState(f.bath,Blocks.LAVA.getDefaultState());BathhouseService.tick(w);
    c.assertEquals(f.player.getHealth(),10F,"Lava change gives no benefit");c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.WATER_BUCKET),"Unsafe session retains native unused water");
    w.setBlockState(f.bath,Blocks.WATER.getDefaultState());BathhouseService.request(f.player,f.attendant);f.attendant.discard();BathhouseService.tick(w);
    c.assertEquals(f.player.getHealth(),10F,"Absent attendant gives no benefit");c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.WATER_BUCKET),"Absent attendant leaves supply unspent");cleanup(c,f);c.complete();
    }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="bathhouse-unload")
  public void nativeWorldUnloadHandlerAndDeathDiscardOnlyUnusedReservations(TestContext c) {
    try(var f=fixture(c)) {var w=c.getWorld();BathhouseService.request(f.player,f.attendant);
    BathhouseService.unload(w);BathhouseService.tick(w);
    c.assertEquals(f.player.getHealth(),10F,"World-unload handler cannot complete or replay a session");
    c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.WATER_BUCKET),"Handler never extracts unused native water");
    BathhouseService.request(f.player,f.attendant);f.attendant.setHealth(0);BathhouseService.tick(w);
    c.assertEquals(f.player.getHealth(),10F,"Dead attendant cannot provide benefit");c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.WATER_BUCKET),"Death leaves unused supply native");cleanup(c,f);c.complete();
    }
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="bathhouse")
  public void nativeLevelChangingFloorIsRejectedBeforeAnyCharge(TestContext c) {
    try(var f=fixture(c)) {
      var w=c.getWorld();var flat=f.changing.down();w.setBlockState(flat,Blocks.AIR.getDefaultState());
      refused(c,()->BathhouseService.safeBath(w,f.bath,flat));
      c.assertTrue(f.player.getInventory().getStack(0).isOf(Items.WATER_BUCKET),"Refused level exit cannot spend native water");
      c.assertEquals(f.player.getHealth(),10F,"Refused level exit cannot grant recovery");
      w.setBlockState(flat,Blocks.STONE.getDefaultState());BathhouseService.safeBath(w,f.bath,f.changing);
      c.assertTrue(w.getBlockState(f.changing).isAir(),"Raised native rim leaves a real dry changing cell");c.complete();
    }
  }

}

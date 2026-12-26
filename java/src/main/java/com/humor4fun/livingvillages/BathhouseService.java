package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Requested, continuously loaded use. Supplies stay native and public until use ends. */
final class BathhouseService {
  static final int DURATION = 200, COOLDOWN = 6000;
  static final float HEALING = 4;
  private static final Map<ServerWorld, Map<UUID, Session>> ACTIVE = new WeakHashMap<>();
  private static final class Session {
    final ServerPlayerEntity guest;
    final UUID staff;
    final BlockPos bath, changing;
    final int water, towel, towelCount;
    final long started;
    long last;
    Session(ServerPlayerEntity p, WorkerEntity worker, BlockPos changing, int water, int towel) {
      guest=p;staff=worker.getUuid();bath=p.getBlockPos().toImmutable();
      this.changing=changing;this.water=water;this.towel=towel;this.towelCount=p.getInventory().getStack(towel).getCount();started=p.getServerWorld().getTime();last=started;
    }
  }
  static boolean plain(ItemStack stack, Item item) {
    return stack.isOf(item) && stack.getCount()>0
        && ItemStack.areItemsAndComponentsEqual(stack,new ItemStack(item));
  }
  private static void health(ServerPlayerEntity p) {
    if(!p.isAlive() || p.getHealth()>=p.getMaxHealth())
      throw new IllegalArgumentException("A living injured guest is needed");
  }
  private static boolean floor(ServerWorld w, BlockPos p) {
    String id=Registries.BLOCK.getId(w.getBlockState(p).getBlock()).toString();
    return id.matches("minecraft:(stone|cobblestone|smooth_stone|stone_bricks|bricks|sandstone|deepslate_tiles|.*_planks)");
  }
  static void safeBath(ServerWorld w, BlockPos bath, BlockPos changing) {
    for(int x=-1;x<=1;x++)for(int y=-1;y<=2;y++)for(int z=-1;z<=1;z++) {
      var p=bath.add(x,y,z);
      if(!w.isChunkLoaded(p))throw new IllegalArgumentException("Load the bath and changing area");
      var state=w.getBlockState(p);
      String id=Registries.BLOCK.getId(state.getBlock()).toString();
      if(id.matches(".*(lava|fire|campfire|magma|cactus|berry_bush|wither_rose|powder_snow|portal|cobweb).*"))
        throw new IllegalArgumentException("Clear hazardous/lava bathing cells");
    }
    if(!w.getBlockState(bath).isOf(Blocks.WATER) || !w.getFluidState(bath).isStill()
        || !w.getBlockState(bath.up()).isAir() || !floor(w,bath.down()))
      throw new IllegalArgumentException("Use a shallow source-water bath, safe floor and headroom");
    if(bath.getY()+1!=changing.getY() || Math.abs(bath.getX()-changing.getX())+Math.abs(bath.getZ()-changing.getZ())!=1
        || !w.getBlockState(changing).isAir() || !w.getBlockState(changing.up()).isAir() || !floor(w,changing.down()))
      throw new IllegalArgumentException("Restore the adjacent dry changing floor one block above the water cell, with headroom");
  }
  private static boolean home(ServerWorld w, BlockPos bed) {
    if(!w.isChunkLoaded(bed))return false;
    var foot=w.getBlockState(bed);
    if(!(foot.getBlock() instanceof BedBlock)||foot.get(BedBlock.PART)!=net.minecraft.block.enums.BedPart.FOOT)return false;
    var headAt=bed.offset(foot.get(BedBlock.FACING));
    if(!w.isChunkLoaded(headAt))return false;
    var head=w.getBlockState(headAt);
    return head.getBlock()==foot.getBlock()&&head.get(BedBlock.PART)==net.minecraft.block.enums.BedPart.HEAD&&head.get(BedBlock.FACING)==foot.get(BedBlock.FACING);
  }
  static BlockPos context(ServerPlayerEntity p, WorkerEntity worker, BlockPos bath) {
    health(p);
    var w=p.getServerWorld();
    if(!w.getRegistryKey().equals(net.minecraft.world.World.OVERWORLD) || p.isCreative() || p.isSpectator()
        || !worker.isAlive() || worker.hostile() || !worker.role().equals("bath_attendant")
        || worker.getWorld()!=w || !p.getBlockPos().equals(bath) || p.squaredDistanceTo(worker)>16)
      throw new IllegalArgumentException("Remain in the bath near a living friendly Bath Attendant in Survival/Adventure");
    for(var element:SettlementState.get(w).towns) {
      var town=element.getAsJsonObject();
      var resident=town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject)
          .filter(r->r.get("uuid").getAsString().equals(worker.getUuidAsString())).findFirst().orElse(null);
      if(resident==null)continue;
      if(NativeFactions.hostile(town) || NativeFactions.defeated(town) || town.has("workersPaused")&&town.get("workersPaused").getAsBoolean()
          || !resident.has("bed") || !resident.has("slot") || !resident.has("role") || !resident.get("role").getAsString().equals("bath_attendant"))break;
      var bed=BlockPos.fromLong(resident.get("bed").getAsLong());
      if(!home(w,bed))break;
      for(var e:town.getAsJsonArray("completed")) {
        var b=e.getAsJsonObject();String file=b.get("file").getAsString();
        if(!file.startsWith("bathhouse--"))continue;
        var slots=b.has("workplaces")?b.getAsJsonArray("workplaces"):NativeCatalog.template(NativeCatalog.byFile(file)).getAsJsonArray("workplaces");
        for(var value:slots) {
          var slot=value.getAsJsonObject();
          if(!slot.get("role").getAsString().equals("bath_attendant") || !resident.get("slot").getAsString().equals(file+":"+slot.get("slot")))continue;
          var local=slot.getAsJsonObject("station");
          var at=new BlockPos(b.get("x").getAsInt()+local.get("x").getAsInt(),b.get("y").getAsInt()+local.get("y").getAsInt(),b.get("z").getAsInt()+local.get("z").getAsInt());
          var changing=new BlockPos(b.get("x").getAsInt()+slot.get("x").getAsInt(),b.get("y").getAsInt()+slot.get("y").getAsInt(),b.get("z").getAsInt()+slot.get("z").getAsInt());
          if(!w.isChunkLoaded(at)||!changing.isWithinDistance(worker.getPos(),3))break;
          String stationId=Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString();
          String expected=slot.get("stationType").getAsString();
          boolean intact=stationId.equals(expected)||expected.equals("minecraft:cauldron")&&stationId.equals("minecraft:water_cauldron");
          if(!intact||stationId.contains("lava"))break;
          safeBath(w,bath,changing);return changing;
        }
      }
    }
    throw new IllegalArgumentException("Restore/load the housed attendant's assigned bathhouse changing fixture");
  }
  static void request(ServerPlayerEntity p, WorkerEntity worker) {
    var w=p.getServerWorld();var changing=context(p,worker,p.getBlockPos());
    var receipts=SettlementState.get(w).bathReceipts;
    if(receipts.has(p.getUuidAsString()) && receipts.getAsJsonObject(p.getUuidAsString()).get("until").getAsLong()>w.getTime())
      throw new IllegalArgumentException("Bath cooldown: rest five minutes between completed sessions");
    var sessions=ACTIVE.computeIfAbsent(w,k->new HashMap<>());
    if(sessions.size()>=128)throw new IllegalArgumentException("Bath session capacity busy; wait for a guest to finish");
    if(sessions.values().stream().anyMatch(s->s.guest.getUuid().equals(p.getUuid())||s.staff.equals(worker.getUuid())||s.bath.equals(p.getBlockPos())||s.changing.equals(changing)))
      throw new IllegalArgumentException("Guest, attendant or bath already reserved; empty-hand sneak to cancel");
    int water=-1,towel=-1;
    for(int n=0;n<p.getInventory().size();n++) {
      var item=p.getInventory().getStack(n);
      if(water<0&&plain(item,Items.WATER_BUCKET)&&item.getCount()==1)water=n;
      if(towel<0&&plain(item,Items.WHITE_WOOL))towel=n;
    }
    if(water<0)throw new IllegalArgumentException("Refill request: carry one plain water bucket; empty bucket returned");
    if(towel<0)throw new IllegalArgumentException("Laundry request: carry plain white wool as reusable towel; bath water includes rinsing");
    if(receipts.size()>=256&&!receipts.has(p.getUuidAsString())&&receipts.entrySet().stream().noneMatch(e->e.getValue().getAsJsonObject().get("until").getAsLong()<=w.getTime()))
      throw new IllegalArgumentException("Bath recovery history busy; wait five minutes");
    sessions.put(p.getUuid(),new Session(p,worker,changing,water,towel));
    message(p,"Bath reserved: stay in shallow water for 10 seconds. Up to two hearts; five-minute cooldown. One water bucket covers bathing and towel rinsing; empty bucket and white-wool towel retained.");
  }
  static boolean operational(ServerWorld w, WorkerEntity worker) {
    var sessions=ACTIVE.get(w);if(sessions==null)return false;
    for(var s:sessions.values())if(s.staff.equals(worker.getUuid()))try {
      context(s.guest,worker,s.bath);
      if(plain(s.guest.getInventory().getStack(s.water),Items.WATER_BUCKET)
          && s.guest.getInventory().getStack(s.water).getCount()==1
          && plain(s.guest.getInventory().getStack(s.towel),Items.WHITE_WOOL)
          && s.guest.getInventory().getStack(s.towel).getCount()==s.towelCount)return true;
    }catch(RuntimeException ex){ /* Read-only observation never resumes a session. */ }
    return false;
  }
  static void unload(ServerWorld w) { ACTIVE.remove(w); }
  static void stop(Entity entity) {
    if(!(entity.getWorld() instanceof ServerWorld w))return;
    var sessions=ACTIVE.get(w);if(sessions!=null)sessions.values().removeIf(s->s.guest==entity||s.staff.equals(entity.getUuid()));
  }
  static void tick(ServerWorld w) {
    var sessions=ACTIVE.get(w);if(sessions==null)return;
    for(var s:new ArrayList<>(sessions.values()))try {
      long now=w.getTime();
      if(now<s.last||now-s.last>1||s.guest.isDisconnected()||!w.getPlayers().contains(s.guest))
        throw new IllegalArgumentException("Attendance interrupted; unused supplies retained");
      s.last=now;
      var entity=w.getEntity(s.staff);
      if(!(entity instanceof WorkerEntity worker))throw new IllegalArgumentException("Attendant unloaded; unused supplies retained");
      if(!context(s.guest,worker,s.bath).equals(s.changing))throw new IllegalArgumentException("Changing assignment changed; request again");
      var inv=s.guest.getInventory();
      if(!plain(inv.getStack(s.water),Items.WATER_BUCKET)||inv.getStack(s.water).getCount()!=1||!plain(inv.getStack(s.towel),Items.WHITE_WOOL)||inv.getStack(s.towel).getCount()!=s.towelCount)
        throw new IllegalArgumentException("Reserved supplies moved/changed; request a new bath");
      if(now-s.started<DURATION)continue;
      sessions.remove(s.guest.getUuid());
      var state=SettlementState.get(w);var receipt=new JsonObject();
      receipt.addProperty("until",now+COOLDOWN);receipt.addProperty("state","committing");receipt.addProperty("time",now);receipt.addProperty("bath",s.bath.asLong());
      state.bathReceipts.entrySet().removeIf(e->e.getValue().getAsJsonObject().get("until").getAsLong()<=now);
      if(state.bathReceipts.size()>=256&&!state.bathReceipts.has(s.guest.getUuidAsString()))throw new IllegalArgumentException("Bath history busy; unused supplies retained");
      state.bathReceipts.add(s.guest.getUuidAsString(),receipt);
      // Durable non-replay fence before pouring water or applying any benefit.
      // No item snapshots in JSON, no recovery manufacture, no deferred healing.
      checkpoint(w);
      inv.setStack(s.water,new ItemStack(Items.BUCKET));inv.markDirty();
      float before=s.guest.getHealth();s.guest.setHealth(Math.min(s.guest.getMaxHealth(),before+HEALING));
      receipt.addProperty("state","completed");receipt.addProperty("health",s.guest.getHealth()-before);checkpoint(w);
      message(s.guest,"Bath complete: up to two hearts. Refill the returned bucket; retained white-wool towel rinsed. Rest five minutes. Free basic clinic care remains available.");
    }catch(java.io.IOException | RuntimeException ex){sessions.remove(s.guest.getUuid());message(s.guest,"Bath stopped: "+ex.getMessage());}
  }
  private static void checkpoint(ServerWorld w) throws java.io.IOException {
    var file=GraveDisk.dimension(w).resolve("data/living_villages.dat");
    var state=SettlementState.get(w);state.markDirty();state.saveChecked(file.toFile(),w.getRegistryManager());
    try(var out=java.nio.channels.FileChannel.open(file,java.nio.file.StandardOpenOption.WRITE)){out.force(true);}
    GraveJournal.forceDirectory(file.getParent());
  }
  private static void message(ServerPlayerEntity p,String text){p.sendMessage(Text.literal(text),false);}
  private BathhouseService() {}
}

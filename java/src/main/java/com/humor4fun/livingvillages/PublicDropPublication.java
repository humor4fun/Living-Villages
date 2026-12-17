package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Positive native publication receipts for the queued normal-drop channel only. */
public final class PublicDropPublication {
  static final String LEASE="living_villages:public_drop/",GUARD="living_villages:public_drop_private",
      RELEASED="living_villages:public_drop_released";
  static CustodyFile.Fault fault=CustodyFile.NONE;
  static CustodyJournal.IOHook ioFault=(name,after)->{};
  @FunctionalInterface interface Checkpoint { void save() throws IOException; }

  static String lease(UUID authority,String decision,int index,UUID entity) {
    return LEASE+authority+"/"+decision+"/"+index+"/"+entity;
  }
  static ItemStack payload(ServerWorld w,NbtCompound drop) throws IOException {
    var raw=drop.getCompound("stack");
    var stack=ItemStack.fromNbt(w.getRegistryManager(),raw).orElseThrow(()->new IOException("Invalid queued native drop payload"));
    if(stack.isEmpty()||!stack.encode(w.getRegistryManager()).equals(raw))throw new IOException("Native queued drop components changed");
    return stack;
  }
  static void validate(NbtCompound publication,UUID authority,String decision,int index,NbtCompound drop) throws IOException {
    if(publication.getInt("version")!=1||!publication.containsUuid("entity")
        ||!publication.containsUuid("authority")||!publication.getUuid("authority").equals(authority)
        ||!publication.getString("decision").equals(decision)||publication.getInt("index")!=index
        ||publication.getLong("at")!=drop.getLong("at")||!publication.getCompound("payload").equals(drop.getCompound("stack"))
        ||!Set.of("intent","released").contains(publication.getString("phase")))
      throw new IOException("Queued drop publication binding changed; preserve native intent");
    if(publication.getString("phase").equals("released")&&!publication.getString("nativeProof").matches("[0-9a-f]{64}"))
      throw new IOException("Queued drop has no positive native publication receipt");
  }
  static boolean matches(ServerWorld w,NbtCompound entity,NbtCompound publication,NbtCompound drop) throws IOException {
    var at=BlockPos.fromLong(drop.getLong("at"));
    var tag=lease(publication.getUuid("authority"),publication.getString("decision"),publication.getInt("index"),publication.getUuid("entity"));
    return entity.getString("id").equals("minecraft:item")&&entity.containsUuid("UUID")
        &&entity.getUuid("UUID").equals(publication.getUuid("entity"))
        &&entity.getList("Tags",8).contains(NbtString.of(tag))&&entity.getList("Tags",8).contains(NbtString.of(RELEASED))
        &&!entity.getList("Tags",8).contains(NbtString.of(GUARD))&&!entity.getBoolean("Invulnerable")&&!entity.getBoolean("NoGravity")
        &&entity.getShort("PickupDelay")==10&&entity.getShort("Age")==0&&entity.getList("Pos",6).size()==3
        &&entity.getList("Pos",6).getDouble(0)==at.getX()+.5&&entity.getList("Pos",6).getDouble(1)==at.getY()+.2
        &&entity.getList("Pos",6).getDouble(2)==at.getZ()+.5
        &&entity.getCompound("Item").equals(drop.getCompound("stack"))
        &&ItemStack.areEqual(payload(w,drop),ItemStack.fromNbt(w.getRegistryManager(),entity.getCompound("Item")).orElse(ItemStack.EMPTY));
  }
  private static NbtCompound publicImage(ItemEntity item) {
    var nbt=new NbtCompound();if(!item.saveNbt(nbt))throw new IllegalStateException("Native item cannot serialize");
    nbt.putBoolean("Invulnerable",false);nbt.putBoolean("NoGravity",false);nbt.putShort("PickupDelay",(short)10);nbt.putShort("Age",(short)0);
    var tags=nbt.getList("Tags",8).copy();tags.removeIf(tag->tag.asString().equals(GUARD));
    if(!tags.contains(NbtString.of(RELEASED)))tags.add(NbtString.of(RELEASED));nbt.put("Tags",tags);return nbt;
  }
  private static void lock(ItemEntity item) {
    item.addCommandTag(GUARD);item.setPickupDelayInfinite();item.setNeverDespawn();item.setInvulnerable(true);item.setNoGravity(true);item.setVelocity(0,0,0);
  }
  private static void unlock(ItemEntity item) {
    item.removeCommandTag(GUARD);item.removeCommandTag(RELEASED);
    item.getCommandTags().stream().filter(tag->tag.startsWith(LEASE)).toList().forEach(item::removeCommandTag);
    item.setInvulnerable(false);item.setNoGravity(false);
    var data=new NbtCompound();item.writeCustomDataToNbt(data);data.putShort("Age",(short)0);item.readCustomDataFromNbt(data);item.setToDefaultPickupDelay();
  }

  static void publish(ServerWorld w,UUID authority,String decision,int index,NbtCompound drop,Checkpoint checkpoint) throws IOException {
    var stack=payload(w,drop);var at=BlockPos.fromLong(drop.getLong("at"));
    if(!drop.contains("publication")) {
      var publication=new NbtCompound();publication.putInt("version",1);publication.putUuid("authority",authority);
      publication.putString("decision",decision);publication.putInt("index",index);publication.putUuid("entity",UUID.randomUUID());
      publication.putLong("at",at.asLong());publication.put("payload",drop.getCompound("stack").copy());publication.putString("phase","intent");
      drop.put("publication",publication);checkpoint.save();
    }
    var publication=drop.getCompound("publication");validate(publication,authority,decision,index,drop);
    if(publication.getString("phase").equals("released")) {
      // A positive receipt, never absence of an entity, transfers ownership to native play.
      if(!PublicBlastRecovery.publicationCommitted(w,authority,decision,index,drop))
        throw new IOException("Queued publication receipt has not committed");
      if(w.getEntity(publication.getUuid("entity")) instanceof ItemEntity item)guard(item);
      return;
    }
    if(!w.shouldTickEntity(at)||!((com.humor4fun.livingvillages.mixin.RouteWorldEntityAccessor)w)
        .livingVillages$routeEntityManager().isLoaded(new ChunkPos(at).toLong()))
      throw new IOException("Load the original queued drop entity chunk before candidate lookup");
    fault.at("before-item-spawn");
    var tag=lease(authority,decision,index,publication.getUuid("entity"));var existing=w.getEntity(publication.getUuid("entity"));
    ItemEntity item;
    if(existing==null) {
      item=new ItemEntity(w,at.getX()+.5,at.getY()+.2,at.getZ()+.5,stack.copy(),0,0,0);
      item.setUuid(publication.getUuid("entity"));item.addCommandTag(tag);lock(item);
      if(!w.spawnEntity(item))throw new IOException("Native queued item spawn did not register; intent retained");
    } else {
      if(existing.getClass()!=ItemEntity.class||!(existing instanceof ItemEntity candidate)
          ||!candidate.getCommandTags().contains(tag)||!ItemStack.areEqual(candidate.getStack(),stack))
        throw new IOException("Foreign entity at queued publication UUID; original payload retained");
      item=candidate;lock(item);item.refreshPositionAndAngles(at.getX()+.5,at.getY()+.2,at.getZ()+.5,0,0);
    }
    fault.at("after-private-spawn");
    var after=publicImage(item);RouteEntityIO.admitItem(w,item,after,ioFault);
    // Read forced physical native region bytes, not the IO worker cache or spawn return value.
    var nativeChunk=GraveDisk.chunk(w,new ChunkPos(at),true);var pos=nativeChunk.getIntArray("Position");
    if(pos.length!=2||pos[0]!=(at.getX()>>4)||pos[1]!=(at.getZ()>>4))throw new IOException("Queued item native region position mismatch");
    NbtCompound saved=null;
    for(var raw:nativeChunk.getList("Entities",10)) {
      var entity=(NbtCompound)raw;
      if(entity.containsUuid("UUID")&&entity.getUuid("UUID").equals(item.getUuid())) {
        if(saved!=null)throw new IOException("Duplicate queued item UUID in native receipt");saved=entity;
      }
    }
    if(saved==null||!matches(w,saved,publication,drop))throw new IOException("No typed positive native queued item receipt");
    fault.at("after-native-proof");
    fault.at("before-receipt-save");
    item.addCommandTag(RELEASED); // Remains private until the checked queue receipt commits.
    publication.putString("nativeProof",GraveService.proof(saved));publication.putString("phase","released");checkpoint.save();
    fault.at("after-receipt-save");
    guard(item); // Reads the committed queue image, never an attempted in-memory phase.
    if(!mayCollect(item))throw new IOException("Native item receipt not committed; private candidate retained");
    fault.at("after-publication");
  }

  public static boolean mayCollect(ItemEntity item) { return reconcile(item); }
  public static void guard(ItemEntity item) { reconcile(item); }
  private static boolean reconcile(ItemEntity item) {
    var marker=item.getCommandTags().stream().filter(tag->tag.startsWith(LEASE)).findFirst().orElse(null);
    if(marker==null)return !item.getCommandTags().contains(GUARD);
    if(!(item.getWorld() instanceof ServerWorld w)) {lock(item);return false;}
    try {
      var fields=marker.substring(LEASE.length()).split("/");
      if(fields.length!=4||!UUID.fromString(fields[3]).equals(item.getUuid()))throw new IOException("Invalid queued item identity");
      UUID authority=UUID.fromString(fields[0]);String decision=fields[1];UUID.fromString(decision);int index=Integer.parseInt(fields[2]);
      if(PublicBlastRecovery.dropReleased(w,authority,decision,index,item,marker)) {
        unlock(item); // Remove the lease once; native pickup/ticks then run without source locks.
        return true;
      }
      lock(item);return false;
    }catch(IOException|RuntimeException ex){lock(item);LivingVillages.LOGGER.debug("Queued native item remains private until receipt repair",ex);return false;}
  }
  static void initialize() {
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity,w)->{
      if(entity instanceof ItemEntity item)guard(item);
    });
  }
  private PublicDropPublication() {}
}

package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.entity.passive.*;
import net.minecraft.entity.vehicle.ChestMinecartEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;

/** Native actor inventory, journal, animals and recipient are saved in one complete entity region. */
public final class RancherService {
  public static final AttachmentType<NbtCompound> HERD=AttachmentRegistry.createPersistent(Identifier.of("living_villages:rancher_herd"),NbtCompound.CODEC);
  public static final AttachmentType<NbtCompound> EGG=AttachmentRegistry.createPersistent(Identifier.of("living_villages:rancher_egg"),NbtCompound.CODEC);
  public static final AttachmentType<NbtCompound> OWNED=AttachmentRegistry.createPersistent(Identifier.of("living_villages:rancher_animal_owner"),NbtCompound.CODEC);
  private static final Map<ServerWorld,Set<Long>> HELD=new WeakHashMap<>();
  private static final Map<ServerWorld,Integer> CURSOR=new WeakHashMap<>();
  private static final ThreadLocal<Integer> INTERNAL=ThreadLocal.withInitial(()->0);
  private static final ThreadLocal<RancherCustodyEntity> ACTIVE_ACTION=new ThreadLocal<>();
  static CustodyJournal.IOHook ioHook=(name,after)->{};
  interface ActionHook {void at(String phase,AnimalEntity animal,boolean after);}
  static ActionHook actionHook=(phase,animal,after)->{};
  private RancherService(){}
  static <T>T inside(Supplier<T> task){INTERNAL.set(INTERNAL.get()+1);try{return task.get();}finally{INTERNAL.set(INTERNAL.get()-1);}}
  public static boolean privateAccess(){return INTERNAL.get()>0;}
  static Box bounds(BlockPos min,BlockPos max){return new Box(min.getX(),min.getY(),min.getZ(),max.getX(),max.getY(),max.getZ());}
  static Box chunkBox(Entity anchor){var start=new ChunkPos(anchor.getBlockPos()).getStartPos();return bounds(start.withY(-64),start.add(16,1024,16));}
  private static void hold(ServerWorld w,BlockPos at){HELD.computeIfAbsent(w,k->new HashSet<>()).add(new ChunkPos(at).toLong());}
  public static boolean locked(Entity e){
    if(!(e instanceof AnimalEntity||e instanceof ItemEntity||e instanceof ChestMinecartEntity||e instanceof ExperienceOrbEntity)||!(e.getWorld() instanceof ServerWorld w))return false;
    // The checked index is consulted BEFORE any carrier/cart is loaded. Entity
    // load order cannot let a paid parent or retained item tick ahead of custody.
    if(HELD.getOrDefault(w,Set.of()).contains(new ChunkPos(e.getBlockPos()).toLong()))return true;
    try{
      var index=RancherIndex.open(w);if(index.held(e.getBlockPos()))return true;
      UUID authority=null;
      if(e instanceof AnimalEntity){if(index.knownDead(e.getUuid()))return true;authority=index.owner(e.getUuid());}
      else if(e instanceof ChestMinecartEntity&&index.cartClaimed(e.getUuid())){var n=((AttachmentTarget)e).getAttached(HERD);if(n!=null&&n.containsUuid("custody"))authority=n.getUuid("custody");}
      else if(e instanceof ItemEntity){var proof=((AttachmentTarget)e).getAttached(EGG);if(proof!=null&&proof.containsUuid("custody"))authority=proof.getUuid("custody");}
      return authority!=null&&index.staffOwner(authority)!=null&&(!(w.getEntity(authority) instanceof RancherCustodyEntity c)||!c.validated);
    }catch(IllegalArgumentException damagedIndex){return ((AttachmentTarget)e).getAttached(OWNED)!=null||((AttachmentTarget)e).getAttached(HERD)!=null||((AttachmentTarget)e).getAttached(EGG)!=null;}
  }
  public static void hookFailure(Entity source,RuntimeException error){if(source.getWorld() instanceof ServerWorld w)hold(w,source.getBlockPos());LivingVillages.LOGGER.error("Rancher native custody paused; preserve original entity-region data",error);}
  public static void initialize(){
    ServerEntityEvents.ENTITY_LOAD.register((e,w)->{
      if(e instanceof RancherCustodyEntity c&&!c.journal.isEmpty()&&(c.journal.contains("operation")||c.journal.getString("state").equals("uncertain")))hold(w,c.getBlockPos());
    });
    ServerLivingEntityEvents.ALLOW_DAMAGE.register((e,source,amount)->!locked(e));
    ServerLivingEntityEvents.AFTER_DEATH.register((e,source)->{
      if(!(e.getWorld() instanceof ServerWorld w))return;
      try{if(e instanceof AnimalEntity animal)stockDied(w,animal);else if(e instanceof WorkerEntity worker)staffDied(w,worker);}catch(RuntimeException ex){hookFailure(e,ex);}
    });
    ServerTickEvents.END_WORLD_TICK.register(w->{
      if(w.getTime()%20!=0)return;
      try{
        var rows=new ArrayList<>(RancherIndex.open(w).entries().values());if(rows.isEmpty())return;
        int cursor=CURSOR.getOrDefault(w,0);
        for(int i=0;i<Math.min(4,rows.size());i++){
          var row=rows.get((cursor+i)%rows.size());
          if(row.containsUuid("custody")&&w.getEntity(row.getUuid("custody")) instanceof RancherCustodyEntity c)
            try{if(!c.validated||row.getBoolean("hold")||c.journal.contains("operation")||c.journal.contains("nativeBirth")||!c.journal.getCompound("births").isEmpty()||!c.cargoEmpty()||!c.journal.getCompound("groundCargo").isEmpty())recover(w,c);}catch(IllegalArgumentException ex){LivingVillages.LOGGER.debug("Rancher recovery waits for original participants/capacity",ex);}
        }
        CURSOR.put(w,(cursor+4)%rows.size());
      }catch(IllegalArgumentException ex){LivingVillages.LOGGER.debug("Rancher index requires repair",ex);}
    });
    UseEntityCallback.EVENT.register((player,world,hand,target,hit)->{
      if(!world.isClient&&locked(target)){player.sendMessage(Text.literal("This native Rancher operation is being recovered. Its original items and animal state remain owned once."),false);return ActionResult.FAIL;}return ActionResult.PASS;
    });
  }
  private static NbtCompound checked(NbtCompound source){
    if(source.getInt("version")!=1||!source.containsUuid("staff")||!source.containsUuid("authorizedBy")||!source.contains("min",4)||!source.contains("max",4)||!source.contains("animals",10)||!source.contains("remaining",3)||source.getInt("remaining")<0||source.getInt("remaining")>4096||!Set.of("ready","uncertain","retired").contains(source.getString("state")))throw new IllegalArgumentException("Unsupported Rancher record; preserve raw native data");
    if(source.contains("operation")){
      var op=source.getCompound("operation");String action=op.getString("action");var parts=op.getList("participants",10);
      if(!Set.of("breed","milk","wool").contains(action)||parts.size()!=(action.equals("breed")?2:1)||!op.contains("sequence",4)||!op.contains("beforeDrops",10))throw new IllegalArgumentException("Unsupported native Rancher operation; preserve raw participants");
      for(var raw:parts){var part=(NbtCompound)raw;String stage=part.getString("stage");if(!part.containsUuid("animal")||!Set.of("unprepared","reserving","prepared","entered","applied","not_applied","spent","ambiguous").contains(stage))throw new IllegalArgumentException("Unsupported native participant progress");if(Set.of("prepared","entered","applied","spent").contains(stage)&&(!part.contains("inputWitness",10)||!part.contains("damageBefore",3)))throw new IllegalArgumentException("Native input witness is missing; no reconstruction/replay authorized");}
    }
    return source.copy();
  }
  static void forgetRuntimeForRestart(ServerWorld w){HELD.remove(w);CURSOR.remove(w);RancherIndex.forget(w);}
  static NbtCompound record(RancherCustodyEntity c){var n=checked(c.journal);if(!n.containsUuid("custody")||!n.getUuid("custody").equals(c.getUuid())||!n.containsUuid("cart"))throw new IllegalArgumentException("Native Rancher authority identity differs");policy(c,n);return n;}
  static NbtCompound record(ChestMinecartEntity cart){
    var raw=((AttachmentTarget)cart).getAttached(HERD);if(raw==null)throw new IllegalArgumentException("Load the original registered Rancher recipient");
    if(raw.containsUuid("custody")){
      if(!(cart.getWorld() instanceof ServerWorld w)||!(w.getEntity(raw.getUuid("custody")) instanceof RancherCustodyEntity c))throw new IllegalArgumentException("Load the original saved Rancher custody entity; no empty replacement is authorized");
      var n=record(c);if(!n.getUuid("cart").equals(cart.getUuid()))throw new IllegalArgumentException("This old recipient was explicitly released; it cannot replay old orders");return n;
    }
    return checked(raw); // Read-only legacy projection until an explicit safe adoption.
  }
  static RancherPolicy.Herd policy(Entity anchor,NbtCompound n){
    var min=BlockPos.fromLong(n.getLong("min"));var max=BlockPos.fromLong(n.getLong("max"));String dimension=anchor.getWorld().getRegistryKey().getValue().toString();
    return new RancherPolicy.Herd(1,n.containsUuid("custody")?n.getUuid("custody").toString():anchor.getUuidAsString(),dimension,dimension,n.getString("village"),n.getUuid("staff").toString(),n.getUuid("authorizedBy").toString(),n.getString("species"),new RancherPolicy.Point(min.getX(),min.getY(),min.getZ()),new RancherPolicy.Point(max.getX(),max.getY(),max.getZ()),new ArrayList<>(n.getCompound("animals").getKeys()),n.getInt("limit"),n.getInt("stockReserve"),n.getInt("feedReserve"));
  }
  static RancherCustodyEntity attach(ServerWorld w,ChestMinecartEntity cart,NbtCompound original){
    if(original.containsUuid("custody")){
      if(w.getEntity(original.getUuid("custody")) instanceof RancherCustodyEntity c)return c;
      throw new IllegalArgumentException("Original native custody is missing/unloaded; do not create replacement cargo");
    }
    if(!original.getString("state").equals("ready")||!original.getBoolean("actionComplete"))throw new IllegalArgumentException("Legacy uncertain actor has no saved physical owner; preserve original raw records for repair");
    if(!new ChunkPos(cart.getBlockPos()).equals(new ChunkPos(BlockPos.fromLong(original.getLong("min")))))throw new IllegalArgumentException("Restore original recipient to its registered chunk before legacy adoption");
    var c=VillageEntities.RANCHER_CUSTODY.create(w);c.refreshPositionAndAngles(cart.getX(),cart.getY(),cart.getZ(),0,0);
    var n=original.copy();n.putUuid("custody",c.getUuid());n.putUuid("cart",cart.getUuid());c.journal=n;
    for(var a:population(w,n))if(n.getCompound("animals").contains(a.getUuidAsString())){var owned=new NbtCompound();owned.putUuid("custody",c.getUuid());((AttachmentTarget)a).setAttached(OWNED,owned);}
    if(!w.spawnEntity(c))throw new IllegalArgumentException("Native custody entity admission failed; no supplies were consumed");
    var index=RancherIndex.open(w);index.bindCarrier(n.getUuid("staff").toString(),cart.getUuid(),c.getUuid());index.hold(n.getUuid("staff").toString(),c.getUuid(),true);syncIndex(w,c,n);checkpoint(w,c,n);release(w,c,n);return c;
  }
  static RancherCustodyEntity custody(ServerWorld w,WorkerEntity worker){
    var row=RancherIndex.open(w).get(worker.getUuidAsString());if(row.isEmpty())throw new IllegalArgumentException("Register an explicitly authorized existing herd first");
    if(!w.isChunkLoaded(BlockPos.fromLong(row.getLong("site"))))throw new IllegalArgumentException("Load the original Rancher custody chunk");
    if(row.containsUuid("custody")){
      if(!(w.getEntity(row.getUuid("custody")) instanceof RancherCustodyEntity c))throw new IllegalArgumentException("Original Rancher custody is absent/unloaded; restore its native region, never an empty replacement");
      var n=record(c);syncIndex(w,c,n);if(!n.getUuid("staff").equals(worker.getUuid()))throw new IllegalArgumentException("This staff assignment was explicitly retired/reassigned");return c;
    }
    if(!(w.getEntity(row.getUuid("cart")) instanceof ChestMinecartEntity cart))throw new IllegalArgumentException("Load original legacy Rancher cart for safe adoption");return attach(w,cart,record(cart));
  }
  private static ChestMinecartEntity recipient(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    if(!(w.getEntity(n.getUuid("cart")) instanceof ChestMinecartEntity cart)||!cart.isAlive())return null;
    if(!new ChunkPos(cart.getBlockPos()).equals(new ChunkPos(c.getBlockPos())))return null;return cart;
  }
  static ChestMinecartEntity cart(ServerWorld w,WorkerEntity worker){var c=custody(w,worker);var n=record(c);var cart=recipient(w,c,n);if(cart==null)throw new IllegalArgumentException("Original recipient is dead/unloaded/outside its chunk; actual cargo remains in native custody. Owner may explicitly bind a new recipient with ranchrecipient");if(locked(cart)||n.contains("operation"))throw new IllegalArgumentException("Original native action is still recovering");worker.work.putUuid("ranchCart",cart.getUuid());return cart;}
  static boolean assigned(ServerWorld w,WorkerEntity worker){return !RancherIndex.open(w).get(worker.getUuidAsString()).isEmpty();}
  private static void begin(ServerWorld w,RancherCustodyEntity c,NbtCompound n){RancherIndex.open(w).hold(n.getUuid("staff").toString(),c.getUuid(),true);c.validated=false;hold(w,c.getBlockPos());}
  static NbtCompound checkpoint(ServerWorld w,ChestMinecartEntity cart,NbtCompound n){var c=attach(w,cart,n);return checkpoint(w,c,n);}
  static NbtCompound checkpoint(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    c.journal=n.copy();var cart=recipient(w,c,n);if(cart!=null)((AttachmentTarget)cart).setAttached(HERD,n.copy());
    try{return inside(()->{try{return RouteEntityIO.persist(w,(Entity)c,ioHook);}catch(IOException ex){throw new IllegalArgumentException("Checked Rancher entity-region write failed",ex);}});}
    catch(RuntimeException ex){c.journal.putString("state","uncertain");c.journal.putString("shortage","Native save/readback failed; original cargo/participants remain held for checked recovery");hold(w,c.getBlockPos());throw ex;}
  }
  private static void release(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    if(n.contains("operation")||n.contains("nativeBirth")||!n.getCompound("laying").isEmpty()||n.getString("state").equals("uncertain"))return;
    c.actor(); // Validate native cargo codecs before any participant can tick or expose output.
    if(!n.getString("state").equals("retired"))RancherIndex.open(w).hold(n.getUuid("staff").toString(),c.getUuid(),false);
    c.validated=true;
    if(!RancherIndex.open(w).held(c.getBlockPos()))HELD.getOrDefault(w,new HashSet<>()).remove(new ChunkPos(c.getBlockPos()).toLong());
  }
  private static void syncIndex(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    var index=RancherIndex.open(w);String staff=n.getUuid("staff").toString();var transfer=n.getCompound("staffTransfer");
    if(n.getString("state").equals("retired")&&index.retiredBinding(staff,c.getUuid()))return;
    if(!transfer.isEmpty())index.reassign(transfer.getUuid("previous").toString(),staff,c.getUuid());
    if(n.getString("state").equals("retired")){index.retire(staff,c.getUuid(),n.getLong("sequence"));return;}
    index.recipient(staff,c.getUuid(),n.getUuid("cart"));
    if(index.get(staff).getBoolean("staffDead")){n.putBoolean("staffDead",true);n.putInt("remaining",0);c.journal=n.copy();}
    var known=index.deathsFor(c.getUuid());if(!known.isEmpty()){var deaths=n.getCompound("deaths").copy();for(var id:known.getKeys()){n.getCompound("animals").remove(id);deaths.put(id,known.getCompound(id).copy());}n.put("deaths",deaths);c.journal=n.copy();}
    for(var id:n.getCompound("deaths").getKeys())index.dead(staff,c.getUuid(),UUID.fromString(id),n.getCompound("deaths").getCompound(id));
    var row=index.get(staff);for(var id:n.getCompound("animals").getKeys())if(!row.getCompound("animals").contains(id))index.child(staff,UUID.fromString(id));
  }
  static void recover(ServerWorld w,ChestMinecartEntity cart){var c=attach(w,cart,record(cart));recover(w,c);}
  static void recover(ServerWorld w,RancherCustodyEntity c){
    var n=record(c);syncIndex(w,c,n);
    if(n.getString("state").equals("retired")){release(w,c,n);return;}
    begin(w,c,n);
    if(n.contains("operation"))settleOperation(w,c,n,true);
    n=record(c);if(n.contains("nativeBirth"))settleBirth(w,c,n);
    n=record(c);settleLaying(w,c,n);
    n=record(c);expire(w,c,n);n=record(c);
    returnActor(w,c,n);n=record(c);collectOwnedDrops(w,c,n);n=record(c);n.putString("state","ready");checkpoint(w,c,n);syncIndex(w,c,n);release(w,c,n);
  }
  private static String species(AnimalEntity a){var id=Registries.ENTITY_TYPE.getId(a.getType());return id.getNamespace().equals("minecraft")?id.getPath():"";}
  private static RancherPolicy.Animal facts(ServerWorld w,AnimalEntity a){var raw=new NbtCompound();a.writeNbt(raw);boolean owned=raw.contains("Owner")||raw.contains("OwnerUUID")||raw.getBoolean("Tame")||a instanceof TameableEntity;String dim=w.getRegistryKey().getValue().toString();return new RancherPolicy.Animal(a.getUuidAsString(),dim,dim,species(a),a.getX(),a.getY(),a.getZ(),a.isAlive(),w.isChunkLoaded(a.getBlockPos()),a.hasCustomName()?a.getCustomName().getString():"",true,false,owned,a.isLeashed(),!a.isBaby(),a.getBreedingAge()==0&&a.canEat(),a.isInLove());}
  private static void staff(ServerWorld w,JsonObject town,WorkerEntity worker){
    if(!worker.isAlive()||!worker.role().equals("rancher")||!FarmerOrders.housed(w,town,worker))throw new IllegalArgumentException("Rancher needs a living resident and loaded intact assigned home bed");
    if(!worker.work.contains("station"))throw new IllegalArgumentException("Assign a real hay block, cauldron or barrel station");var at=BlockPos.fromLong(worker.work.getLong("station"));
    if(!w.isChunkLoaded(at)||!(w.getBlockState(at).isOf(Blocks.HAY_BLOCK)||w.getBlockState(at).getBlock() instanceof AbstractCauldronBlock||w.getBlockState(at).isOf(Blocks.BARREL)))throw new IllegalArgumentException("Restore the loaded Rancher hay block, cauldron or barrel station");FactionCustody.requireIdle(worker);
  }
  static void paddock(ServerWorld w,ChestMinecartEntity cart,NbtCompound n){
    var h=policy(cart,n);RancherPolicy.inspect(h,p->{var at=new BlockPos(p.x(),p.y(),p.z());if(!w.isChunkLoaded(at))return null;var s=w.getBlockState(at);boolean barrier=s.getBlock() instanceof FenceBlock||s.getBlock() instanceof WallBlock||s.getBlock() instanceof FenceGateBlock&&!s.get(FenceGateBlock.OPEN);return new RancherPolicy.Block(true,s.isSolidBlock(w,at),!s.getFluidState().isEmpty(),s.isAir(),barrier);});
    if(!new ChunkPos(cart.getBlockPos()).equals(new ChunkPos(BlockPos.fromLong(n.getLong("min"))))||!h.inside(cart.getX(),cart.getY(),cart.getZ())||cart.hasVehicle()||cart.hasPassengers()||cart.getVelocity().lengthSquared()>.001)throw new IllegalArgumentException("Keep the registered recipient stopped inside its original paddock");
  }
  private static Box area(NbtCompound n){return bounds(BlockPos.fromLong(n.getLong("min")),BlockPos.fromLong(n.getLong("max")).add(1,2,1));}
  static List<AnimalEntity> population(ServerWorld w,NbtCompound n){return w.getEntitiesByClass(AnimalEntity.class,area(n),Entity::isAlive);}
  private static List<ItemEntity> items(ServerWorld w,Entity anchor){return w.getEntitiesByClass(ItemEntity.class,chunkBox(anchor),Entity::isAlive);}
  private static boolean availableCart(ServerWorld w,ChestMinecartEntity cart,UUID player){
    if(RancherIndex.open(w).cartClaimed(cart.getUuid()))return false;var old=((AttachmentTarget)cart).getAttached(HERD);return old==null||old.containsUuid("authorizedBy")&&old.getUuid("authorizedBy").equals(player);
  }
  public static void configure(ServerPlayerEntity player,JsonObject town,WorkerEntity worker,BlockPos min,BlockPos max,String species,int limit,int stock,int feed){
    var w=player.getServerWorld();staff(w,town,worker);if(assigned(w,worker))throw new IllegalArgumentException("Retire the original settled herd before reauthorization");
    var carts=w.getEntitiesByClass(ChestMinecartEntity.class,new Box(player.getBlockPos()).expand(4),e->e.isAlive()&&availableCart(w,e,player.getUuid()));
    if(carts.size()!=1)throw new IllegalArgumentException("Stand within four blocks of exactly one unassigned/released chest minecart");var cart=carts.getFirst();
    var n=new NbtCompound();n.putInt("version",1);n.putUuid("staff",worker.getUuid());n.putUuid("authorizedBy",player.getUuid());n.putString("village",town.get("id").getAsString());n.putLong("min",min.asLong());n.putLong("max",max.asLong());n.putString("species",species);n.putInt("limit",limit);n.putInt("stockReserve",stock);n.putInt("feedReserve",feed);n.putString("state","ready");n.putBoolean("actionComplete",true);n.putInt("remaining",0);n.putString("action","none");n.put("births",new NbtCompound());
    var animals=new NbtCompound();for(var a:population(w,n))if(species(a).equals(species)&&!facts(w,a).protectedAnimal())animals.putBoolean(a.getUuidAsString(),true);n.put("animals",animals);var h=policy(cart,n);paddock(w,cart,n);
    var neighbors=new ArrayList<RancherPolicy.Herd>();for(var row:RancherIndex.open(w).entries().values())if(new ChunkPos(BlockPos.fromLong(row.getLong("site"))).equals(new ChunkPos(min))){
      if(row.containsUuid("custody")&&w.getEntity(row.getUuid("custody")) instanceof RancherCustodyEntity c)neighbors.add(policy(c,record(c)));
      else if(w.getEntity(row.getUuid("cart")) instanceof ChestMinecartEntity existing)neighbors.add(policy(existing,record(existing)));
      else throw new IllegalArgumentException("Load every original registered authority in this chunk before another authorization");
    }
    RancherPolicy.propose(h,population(w,n).stream().map(a->facts(w,a)).toList(),neighbors);
    if(!new ChunkPos(worker.getBlockPos()).equals(new ChunkPos(cart.getBlockPos())))throw new IllegalArgumentException("Bring the Rancher into the paddock chunk before registration");
    RancherIndex.open(w).register(worker.getUuidAsString(),cart.getUuid(),min.asLong(),animals.getKeys());((AttachmentTarget)cart).setAttached(HERD,n.copy());var c=attach(w,cart,n);worker.work.putUuid("ranchCart",cart.getUuid());
    player.sendMessage(Text.literal("Registered "+animals.getSize()+" existing identities. Native custody "+c.getUuid()+" survives staff/recipient loss. Stores stay freely accessible outside a checked write."),false);
  }
  public static void order(ServerWorld w,JsonObject town,WorkerEntity worker,String action,int count){
    staff(w,town,worker);var c=custody(w,worker);recover(w,c);var n=record(c);var cart=recipient(w,c,n);if(cart==null)throw new IllegalArgumentException("Owner must bind a loaded recipient with ranchrecipient");paddock(w,cart,n);
    if(!Set.of("wool","milk","eggs","breed").contains(action)||count<1||count>4096)throw new IllegalArgumentException("Choose wool, milk, eggs or breed; quantity 1–4096");
    if(action.equals("wool")&&!n.getString("species").equals("sheep")||action.equals("milk")&&!n.getString("species").equals("cow")||action.equals("eggs")&&!n.getString("species").equals("chicken"))throw new IllegalArgumentException("Choose the produce of the registered native species");
    if(!n.getCompound("births").isEmpty()||n.contains("operation")||!c.cargoEmpty())throw new IllegalArgumentException("Settle the paid native attempt and deliver retained cargo before changing orders");
    begin(w,c,n);n.putString("action",action);n.putInt("remaining",count);n.putString("shortage","");checkpoint(w,c,n);release(w,c,n);
  }
  public static void cancel(ServerWorld w,WorkerEntity worker){
    var c=custody(w,worker);recover(w,c);var n=record(c);begin(w,c,n);n.putInt("remaining",0);n.putString("action","none");n.putString("shortage",n.getCompound("births").isEmpty()?"Order cancelled; original real cargo remains available":"Order cancelled; already consumed native feed is not refunded. Waiting for original love/birth state to settle.");checkpoint(w,c,n);release(w,c,n);
  }
  public static String summary(ServerWorld w,WorkerEntity worker){var c=custody(w,worker);var n=record(c);return "Custody "+c.getUuid()+"; registered "+n.getString("species")+" "+n.getCompound("animals").getSize()+" living-authorized identities; "+n.getString("action")+" remaining "+n.getInt("remaining")+". "+n.getString("shortage")+" "+worker.work.getString("status");}
  private static NbtCompound owner(UUID player,RancherCustodyEntity c){var n=record(c);if(!n.getUuid("authorizedBy").equals(player))throw new IllegalArgumentException("Only the recorded authorizing player may release, repair or reassign this herd");return n;}
  private static NbtCompound owner(ServerPlayerEntity player,RancherCustodyEntity c){return owner(player.getUuid(),c);}
  public static RancherCustodyEntity authority(ServerPlayerEntity player,String id){
    UUID uuid;try{uuid=UUID.fromString(id);}catch(IllegalArgumentException ex){throw new IllegalArgumentException("Use the original native custody UUID shown by ranchstatus");}
    if(!(player.getServerWorld().getEntity(uuid) instanceof RancherCustodyEntity c))throw new IllegalArgumentException("Load the original custody entity; absence never authorizes reconstruction");owner(player,c);return c;
  }
  public static void repair(ServerPlayerEntity player,String id){var c=authority(player,id);recover(player.getServerWorld(),c);player.sendMessage(Text.literal("Native partial operation settled without replay/refund. "+record(c).getString("shortage")),false);}
  public static void retire(ServerPlayerEntity player,String id){
    var c=authority(player,id);retire(player.getServerWorld(),c,player.getUuid());
    player.sendMessage(Text.literal("Herd retired. Original items remain in their actual recipients; identities may be explicitly reauthorized. The tombstoned custody record is retained."),false);
  }
  static void retire(ServerWorld w,RancherCustodyEntity c,UUID authorizer){
    owner(authorizer,c);recover(w,c);var n=record(c);
    if(!c.cargoEmpty()||n.contains("operation")||n.contains("nativeBirth")||!n.getCompound("laying").isEmpty()||!n.getCompound("groundCargo").isEmpty()||!n.getCompound("births").isEmpty())throw new IllegalArgumentException("Deliver actual retained cargo and let paid native love/birth state settle before retirement");
    begin(w,c,n);n.putInt("remaining",0);n.putString("action","none");n.putString("state","retired");n.putLong("sequence",n.getLong("sequence")+1);n.putString("shortage","Explicitly retired by original authorizer; old native authority cannot replay orders");checkpoint(w,c,n);syncIndex(w,c,n);release(w,c,n);
  }
  public static void bindRecipient(ServerPlayerEntity player,String id){
    var c=authority(player,id);var w=player.getServerWorld();var n=record(c);if(n.getString("state").equals("retired"))throw new IllegalArgumentException("Retired authority cannot accept a new recipient");
    var carts=w.getEntitiesByClass(ChestMinecartEntity.class,new Box(player.getBlockPos()).expand(4),e->e.isAlive()&&availableCart(w,e,player.getUuid()));if(carts.size()!=1)throw new IllegalArgumentException("Stand near exactly one existing unassigned/released recipient cart");
    bindRecipient(w,c,carts.getFirst(),player.getUuid());
  }
  static void bindRecipient(ServerWorld w,RancherCustodyEntity c,ChestMinecartEntity target,UUID authorizer){
    var n=owner(authorizer,c);if(n.getString("state").equals("retired")||!availableCart(w,target,authorizer))throw new IllegalArgumentException("Recipient is retired or already assigned");
    paddock(w,target,n);begin(w,c,n);var proof=new NbtCompound();proof.putUuid("previous",n.getUuid("cart"));proof.putUuid("recipient",target.getUuid());proof.putUuid("authorizedBy",authorizer);n.put("recipientTransfer",proof);n.putUuid("cart",target.getUuid());n.putString("shortage","Explicit new recipient binding; previously delivered produce is never recreated");checkpoint(w,c,n);syncIndex(w,c,n);recover(w,c);
  }
  public static void reassign(ServerPlayerEntity player,JsonObject town,WorkerEntity worker,String id){
    var c=authority(player,id);reassign(player.getServerWorld(),town,worker,c,player.getUuid());
  }
  static void reassign(ServerWorld w,JsonObject town,WorkerEntity worker,RancherCustodyEntity c,UUID authorizer){
    owner(authorizer,c);staff(w,town,worker);recover(w,c);var n=record(c);
    if(!n.getString("village").equals(town.get("id").getAsString()))throw new IllegalArgumentException("Replacement staff must belong to this original settlement");
    if(n.getString("state").equals("retired")||!n.getCompound("births").isEmpty()||n.contains("operation")||n.contains("nativeBirth")||!n.getCompound("laying").isEmpty()||!n.getCompound("groundCargo").isEmpty()||!c.cargoEmpty())throw new IllegalArgumentException("Settle original native custody and paid breeding before changing staff");
    if(assigned(w,worker))throw new IllegalArgumentException("Replacement Rancher already owns a herd");
    begin(w,c,n);var transfer=new NbtCompound();transfer.putUuid("previous",n.getUuid("staff"));transfer.putUuid("successor",worker.getUuid());transfer.putUuid("authorizedBy",authorizer);n.put("staffTransfer",transfer);n.putUuid("staff",worker.getUuid());n.remove("staffDead");n.putInt("remaining",0);n.putString("action","none");checkpoint(w,c,n);syncIndex(w,c,n);release(w,c,n);worker.work.putUuid("ranchCart",n.getUuid("cart"));
  }
  public static void step(ServerWorld w,JsonObject town,WorkerEntity worker){
    staff(w,town,worker);var c=custody(w,worker);recover(w,c);var n=record(c);var cart=recipient(w,c,n);if(cart==null)throw new IllegalArgumentException("Original recipient is missing/unloaded; real cargo remains in custody. Authorizer may use ranchrecipient");paddock(w,cart,n);
    if(!new ChunkPos(worker.getBlockPos()).equals(new ChunkPos(c.getBlockPos()))){WorkerEngine.go(worker,cart.getBlockPos());return;}
    if(!c.cargoEmpty())throw new IllegalArgumentException("Make recipient capacity for actual retained native cargo; no action is repeated");
    if(n.getInt("remaining")==0){WorkerEngine.status(worker,"Rancher order complete/cancelled; choose ranchorder");return;}
    var h=policy(c,n);var all=population(w,n);var eligible=all.stream().filter(a->h.animals().contains(a.getUuidAsString())&&!facts(w,a).protectedAnimal()&&species(a).equals(h.species())).sorted(Comparator.comparing(Entity::getUuidAsString)).toList();
    if(n.getString("action").equals("eggs")){collectEgg(w,c,cart,n,h,worker);return;}
    if(n.getString("action").equals("breed")){
      if(!n.getCompound("births").isEmpty())throw new IllegalArgumentException("Waiting for original native love/birth state; feed was already paid");
      var pair=RancherPolicy.pair(h,all.stream().map(a->facts(w,a)).toList(),0);var a=(AnimalEntity)w.getEntity(UUID.fromString(pair.get(0)));var b=(AnimalEntity)w.getEntity(UUID.fromString(pair.get(1)));
      var plan=RancherPolicy.feedPlan(h.species(),feedCounts(cart,h.species()),h.feedReserve(),2);
      var supplied=plan.stream().map(id->Registries.ITEM.get(Identifier.ofVanilla(id))).toList();
      if(!a.isBreedingItem(new ItemStack(supplied.get(0)))||!b.isBreedingItem(new ItemStack(supplied.get(1))))throw new IllegalArgumentException("Native species rejects selected feed");
      interact(w,c,cart,n,List.of(a,b),supplied,"breed",worker,town);return;
    }
    for(var animal:eligible){RancherPolicy.authorized(h,facts(w,animal));if(animal.isBaby())continue;
      if(n.getString("action").equals("wool")&&animal instanceof SheepEntity sheep&&sheep.isShearable()){
        var wool=Registries.ITEM.get(Identifier.ofVanilla(sheep.getColor().getName()+"_wool"));if(!NativeInventories.fits(cart,List.of(new ItemStack(wool,3))))throw new IllegalArgumentException("Make room for native wool and returning shears");interact(w,c,cart,n,List.of(sheep),Items.SHEARS,"wool",worker,town);return;
      }
      if(n.getString("action").equals("milk")&&animal.getType()==EntityType.COW){if(!NativeInventories.fits(cart,List.of(new ItemStack(Items.MILK_BUCKET))))throw new IllegalArgumentException("Make one native milk-container slot available");interact(w,c,cart,n,List.of(animal),Items.BUCKET,"milk",worker,town);return;}
    }
    throw new IllegalArgumentException("Load eligible authorized adults, reauthorize existing replacement stock after known deaths, or let sheep regrow fleece naturally");
  }
  /** No drop fallback. A full/broken recipient leaves the actual object in a
   * saved private inventory/transit slot of the custody entity. */
  private static void returnActor(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    c.actor();var cart=recipient(w,c,n);if(cart==null){n.putString("shortage","Recipient missing/unloaded; actual native cargo remains in custody. Use ranchrecipient.");c.journal=n.copy();return;}
    inside(()->{
      // bridge is an actual native stack retained during a hand transfer, never
      // decoded from the before-snapshot witness.
      if(!c.bridge.isEmpty()&&c.transit.isEmpty()){c.transit=c.bridge;c.bridge=ItemStack.EMPTY;}
      while(true){
        if(c.transit.isEmpty()&&!c.bridge.isEmpty()){c.transit=c.bridge;c.bridge=ItemStack.EMPTY;}
        if(c.transit.isEmpty()){
          int slot=-1;var inv=c.actor().getInventory();for(int i=0;i<inv.size();i++)if(!inv.getStack(i).isEmpty()){slot=i;break;}
          if(slot<0)break;
          c.transit=inv.getStack(slot);try{inv.setStack(slot,ItemStack.EMPTY);}catch(RuntimeException ex){if(!inv.getStack(slot).isEmpty())c.transit=ItemStack.EMPTY;throw ex;}
        }
        int free=-1;for(int i=0;i<cart.size();i++)if(!FactionCustody.reserved(cart,i)&&cart.getStack(i).isEmpty()){free=i;break;}
        if(free<0){n.putString("shortage","Make one empty native slot in the original recipient for retained whole-stack cargo");break;}
        var moving=c.transit;int destination=free;
        try{cart.setStack(destination,moving);}finally{
          // Only this held, initially-empty destination participates. No public
          // after/before equality is used as a receipt after player access.
          if(cart.getStack(destination)==moving||ItemStack.areEqual(cart.getStack(destination),moving))c.transit=ItemStack.EMPTY;
        }
      }
      c.journal=n.copy();return null;
    });
  }
  private static void takeInput(ServerWorld w,RancherCustodyEntity c,ChestMinecartEntity cart,NbtCompound n,NbtCompound part,Item item){
    if(!c.cargoEmpty())throw new IllegalArgumentException("Deliver retained native cargo before extracting another input");int slot=NativeInventories.slot(cart,item);if(slot<0)throw new IllegalArgumentException("Real native input changed before debit");
    part.putInt("sourceSlot",slot);part.putString("stage","reserving");checkpoint(w,c,n);
    c.transit=cart.getStack(slot);
    try{cart.setStack(slot,ItemStack.EMPTY);}catch(RuntimeException ex){if(!cart.getStack(slot).isEmpty())c.transit=ItemStack.EMPTY;throw ex;}
    if(!cart.getStack(slot).isEmpty())throw new IllegalArgumentException("Native source debit did not transfer ownership");
    checkpoint(w,c,n); // Entire original native stack now belongs to transit.
    c.bridge=c.transit.split(1);var actor=c.actor();
    try{actor.setStackInHand(Hand.MAIN_HAND,c.bridge);}finally{if(actor.getMainHandStack()==c.bridge||ItemStack.areEqual(actor.getMainHandStack(),c.bridge))c.bridge=ItemStack.EMPTY;}
    part.put("inputWitness",actor.getMainHandStack().encode(w.getRegistryManager()));part.putInt("damageBefore",actor.getMainHandStack().getDamage());part.putString("stage","prepared");
    checkpoint(w,c,n); // Real one-item input + remainder are saved private owners.
  }
  private static boolean unchangedInput(ServerWorld w,RancherCustodyEntity c,NbtCompound part){var hand=c.actor().getMainHandStack();return !hand.isEmpty()&&part.contains("inputWitness",10)&&hand.encode(w.getRegistryManager()).equals(part.getCompound("inputWitness"));}
  private static String classify(ServerWorld w,RancherCustodyEntity c,NbtCompound operation,NbtCompound part){
    String stage=part.getString("stage");if(Set.of("applied","not_applied","spent","ambiguous").contains(stage))return stage;
    if(stage.equals("unprepared")||stage.equals("reserving"))return "not_applied";
    var entity=w.getEntity(part.getUuid("animal"));
    if(!(entity instanceof AnimalEntity a))return "ambiguous";String kind=operation.getString("action");
    if(kind.equals("breed")){
      if(c.actor().getMainHandStack().isEmpty())return a.isInLove()||a.getBreedingAge()>0?"applied":"spent";
      return unchangedInput(w,c,part)&&a.getBreedingAge()==part.getInt("ageBefore")&&a.isInLove()==part.getBoolean("loveBefore")?"not_applied":"ambiguous";
    }
    if(kind.equals("milk")){
      if(c.actor().getMainHandStack().isOf(Items.MILK_BUCKET))return "applied";
      return unchangedInput(w,c,part)?"not_applied":"ambiguous";
    }
    if(kind.equals("wool")&&a instanceof SheepEntity sheep){
      if(sheep.isSheared()&&!part.getBoolean("shearedBefore")){
        var shears=c.actor().getMainHandStack();
        // If vanilla's call threw after fleece/loot but before its durability
        // line, complete ONLY that real tool operation. A saved damage/break
        // result prevents applying it twice; no wool or fleece is fabricated.
        if(shears.isOf(Items.SHEARS)&&shears.getDamage()==part.getInt("damageBefore"))shears.damage(1,c.actor(),EquipmentSlot.MAINHAND);
        return "applied";
      }
      return unchangedInput(w,c,part)&&!sheep.isSheared()?"not_applied":"ambiguous";
    }
    return "ambiguous";
  }
  private static Map<String,Integer> feedCounts(Inventory inventory,String species){
    var counts=new LinkedHashMap<String,Integer>();for(var id:RancherPolicy.FEED.get(species))counts.put(id,NativeInventories.count(inventory,Registries.ITEM.get(Identifier.ofVanilla(id))));return counts;
  }
  private static void beforeNativeInput(ServerWorld w,RancherCustodyEntity c,ChestMinecartEntity cart,NbtCompound n,List<AnimalEntity> animals,int unpaidIndex,Item supplied,String action,WorkerEntity worker,JsonObject town){
    staff(w,town,worker);
    var h=policy(c,n);paddock(w,cart,n);
    for(var original:animals){RancherPolicy.authorized(h,facts(w,original));if(original.isBaby()||!new ChunkPos(original.getBlockPos()).equals(new ChunkPos(c.getBlockPos()))||worker.squaredDistanceTo(original)>10.24)throw new IllegalArgumentException("Restore both original eligible adult participants within native working reach");}
    var animal=animals.get(unpaidIndex);
    if(action.equals("breed")){
      var local=population(w,n);if(local.size()+1>h.limit())throw new IllegalArgumentException("Local population limit changed before native feed debit");
      long stock=local.stream().filter(a->h.animals().contains(a.getUuidAsString())&&!facts(w,a).protectedAnimal()&&!a.isBaby()).count();if(stock<h.breedingReserve())throw new IllegalArgumentException("Restore the configured living adult breeding stock");
      RancherPolicy.feedPlan(h.species(),feedCounts(cart,h.species()),h.feedReserve(),animals.size()-unpaidIndex);
      if(animal.getBreedingAge()!=0||!animal.canEat()||animal.isInLove()||!animal.isBreedingItem(new ItemStack(supplied)))throw new IllegalArgumentException("Original unpaid parent no longer accepts native species food or is on native cooldown");
      for(int i=0;i<unpaidIndex;i++)if(!animals.get(i).isInLove()||animals.get(i).getBreedingAge()!=0)throw new IllegalArgumentException("Already paid parent lost its original native love state; do not feed the second parent");
    }else if(action.equals("milk")&&animal.getType()!=EntityType.COW)throw new IllegalArgumentException("Original animal is not eligible for native cow milk");
    else if(action.equals("wool")&&(!(animal instanceof SheepEntity sheep)||!sheep.isShearable()))throw new IllegalArgumentException("Original sheep no longer has eligible native fleece");
  }
  /** Input is already privately owned here. Refusal preserves it; no new debit,
   * refund, native state edit or second interaction is allowed by this guard. */
  private static void beforeNativeAction(ServerWorld w,RancherCustodyEntity c,ChestMinecartEntity cart,NbtCompound n,List<AnimalEntity> animals,int participant,Item supplied,String action,WorkerEntity worker,JsonObject town){
    staff(w,town,worker);paddock(w,cart,n);var h=policy(c,n);
    for(var original:animals){RancherPolicy.authorized(h,facts(w,original));if(original.isBaby()||!new ChunkPos(original.getBlockPos()).equals(new ChunkPos(c.getBlockPos()))||worker.squaredDistanceTo(original)>10.24)throw new IllegalArgumentException("Restore both original eligible adult participants within native working reach");}
    var animal=animals.get(participant);
    if(action.equals("breed")){
      var local=population(w,n);if(local.size()+1>h.limit())throw new IllegalArgumentException("Local population limit changed before native interaction");
      long stock=local.stream().filter(a->h.animals().contains(a.getUuidAsString())&&!facts(w,a).protectedAnimal()&&!a.isBaby()).count();if(stock<h.breedingReserve())throw new IllegalArgumentException("Restore the configured living adult breeding stock");
      // The current one-item input is already in the saved actor hand. Only
      // later parents remain unpaid; do not count/debit this input a second time.
      var reserved=feedCounts(cart,h.species());
      // takeInput holds the original stack remainder in transit until the
      // native call returns. It is real reserved supply, not consumed hand feed.
      if(!c.transit.isEmpty()){String id=Registries.ITEM.getId(c.transit.getItem()).getPath();if(reserved.containsKey(id))reserved.put(id,reserved.get(id)+c.transit.getCount());}
      if(animals.size()-participant-1>0)RancherPolicy.feedPlan(h.species(),reserved,h.feedReserve(),animals.size()-participant-1);
      else if(reserved.values().stream().mapToInt(Integer::intValue).sum()<h.feedReserve())throw new IllegalArgumentException("Restore the physical feed reserve before native interaction");
      if(animal.getBreedingAge()!=0||!animal.canEat()||animal.isInLove()||!animal.isBreedingItem(c.actor().getMainHandStack()))throw new IllegalArgumentException("Original unpaid parent no longer accepts native species food or is on native cooldown");
      for(int i=0;i<participant;i++)if(!animals.get(i).isInLove()||animals.get(i).getBreedingAge()!=0)throw new IllegalArgumentException("Already paid parent lost its original native love state");
    }else if(action.equals("milk")&&animal.getType()!=EntityType.COW)throw new IllegalArgumentException("Original animal is not eligible for native cow milk");
    else if(action.equals("wool")&&(!(animal instanceof SheepEntity sheep)||!sheep.isShearable()))throw new IllegalArgumentException("Original sheep no longer has eligible native fleece");
    if(!c.actor().getMainHandStack().isOf(supplied))throw new IllegalArgumentException("Original private native input changed; preserve custody without interaction");
  }
  private static void interact(ServerWorld w,RancherCustodyEntity c,ChestMinecartEntity cart,NbtCompound n,List<AnimalEntity> animals,Item supplied,String kind,WorkerEntity worker,JsonObject town){
    interact(w,c,cart,n,animals,Collections.nCopies(animals.size(),supplied),kind,worker,town);
  }
  private static void interact(ServerWorld w,RancherCustodyEntity c,ChestMinecartEntity cart,NbtCompound n,List<AnimalEntity> animals,List<Item> supplied,String kind,WorkerEntity worker,JsonObject town){
    if(supplied.size()!=animals.size())throw new IllegalArgumentException("Bind one actual input for each original participant");
    var at=animals.getFirst().getBlockPos();if(animals.size()==2)at=BlockPos.ofFloored(animals.stream().mapToDouble(Entity::getX).average().orElseThrow(),animals.getFirst().getY(),animals.stream().mapToDouble(Entity::getZ).average().orElseThrow());
    if(!WorkerEngine.go(worker,at))return;if(animals.stream().anyMatch(a->worker.squaredDistanceTo(a)>10.24))throw new IllegalArgumentException("Bring both original animals within safe working reach");
    for(var item:new HashSet<>(supplied))if(NativeInventories.count(cart,item)<Collections.frequency(supplied,item))throw new IllegalArgumentException("Supply actual usable ordinary "+item.getName().getString()+" in the original recipient");
    var stack=cart.getStack(NativeInventories.slot(cart,supplied.getFirst()));if(kind.equals("wool")&&(!stack.isDamageable()||stack.getDamage()>=stack.getMaxDamage()))throw new IllegalArgumentException("Supply intact native shears");
    begin(w,c,n);var operation=new NbtCompound();operation.putString("action",kind);operation.putLong("sequence",n.getLong("sequence")+1);var parts=new NbtList();for(var animal:animals){var part=new NbtCompound();part.putUuid("animal",animal.getUuid());part.putString("stage","unprepared");part.putInt("ageBefore",animal.getBreedingAge());part.putBoolean("loveBefore",animal.isInLove());part.putBoolean("shearedBefore",animal instanceof SheepEntity sheep&&sheep.isSheared());parts.add(part);}operation.put("participants",parts);var oldDrops=new NbtCompound();for(var drop:items(w,c))oldDrops.putBoolean(drop.getUuidAsString(),true);operation.put("beforeDrops",oldDrops);n.put("operation",operation);n.putBoolean("actionComplete",false);checkpoint(w,c,n);
    inside(()->{
      try{
        c.actor().refreshPositionAndAngles(worker.getX(),worker.getY(),worker.getZ(),worker.getYaw(),0);
        for(int i=0;i<animals.size();i++){
          var animal=animals.get(i);var part=parts.getCompound(i);actionHook.at("input",animal,false);beforeNativeInput(w,c,cart,n,animals,i,supplied.get(i),kind,worker,town);takeInput(w,c,cart,n,part,supplied.get(i));actionHook.at("input",animal,true);
          part.putString("stage","entered");c.journal=n.copy();checkpoint(w,c,n);actionHook.at("native",animal,false);
          beforeNativeAction(w,c,cart,n,animals,i,supplied.get(i),kind,worker,town);
          ACTIVE_ACTION.set(c);try{animal.interactMob(c.actor(),Hand.MAIN_HAND);}finally{ACTIVE_ACTION.remove();}actionHook.at("native",animal,true);
          part.putString("stage",classify(w,c,operation,part));checkpoint(w,c,n);returnActor(w,c,n);checkpoint(w,c,n);
          if(!part.getString("stage").equals("applied"))throw new IllegalArgumentException("Native action did not complete; settle original physical inputs without replay");
        }
        settleOperation(w,c,n,false);var finished=record(c);returnActor(w,c,finished);finished=record(c);collectOwnedDrops(w,c,finished);finished=record(c);finished.putString("state","ready");checkpoint(w,c,finished);release(w,c,finished);return null;
      }catch(RuntimeException ex){
        c.journal=n.copy();c.journal.putString("state","uncertain");hold(w,c.getBlockPos());
        // actor/transit/bridge are ALL native fields of c, even if every public
        // insertion and drop route is unavailable. Never suppress owner loss.
        try{checkpoint(w,c,c.journal);}catch(RuntimeException save){ex.addSuppressed(save);}throw ex;
      }
    });
  }
  private static void settleOperation(ServerWorld w,RancherCustodyEntity c,NbtCompound n,boolean interrupted){
    var operation=n.getCompound("operation");if(operation.isEmpty())return;var parts=operation.getList("participants",10);String kind=operation.getString("action");boolean all=true;var fed=new NbtCompound();
    for(var raw:parts){var part=(NbtCompound)raw;String outcome=classify(w,c,operation,part);part.putString("stage",outcome);all&=outcome.equals("applied");if(kind.equals("breed")&&(outcome.equals("applied")||outcome.equals("spent")))fed.putString(part.getUuid("animal").toString(),outcome);}
    int produced=0;
    if(kind.equals("wool")){
      // Native drops remain real item entities if no cart capacity exists. The
      // durable operation ID binds them before releasing its whole-chunk hold.
      for(var drop:items(w,c)){
        var proof=((AttachmentTarget)drop).getAttached(EGG);
        if(proof==null||!proof.containsUuid("custody")||!proof.getUuid("custody").equals(c.getUuid())||proof.getLong("sequence")!=operation.getLong("sequence")||!proof.getString("action").equals("wool")||!proof.containsUuid("sheep")||!proof.getUuid("sheep").equals(parts.getCompound(0).getUuid("animal")))continue;
        var ground=n.getCompound("groundCargo").copy();ground.put(drop.getUuidAsString(),proof.copy());n.put("groundCargo",ground);produced+=drop.getStack().getCount();
      }
    }else if(kind.equals("milk")&&all)produced=1;
    if(kind.equals("breed")){
      var pending=new NbtCompound();pending.putUuid("first",parts.getCompound(0).getUuid("animal"));pending.putUuid("second",parts.getCompound(1).getUuid("animal"));pending.putBoolean("partial",!all);pending.put("fed",fed);n.getCompound("births").put("pair",pending);
      if(!all)n.putInt("remaining",0); // Explicit partial cancellation, never a fabricated birth/refund.
    }else n.putInt("remaining",all?Math.max(0,n.getInt("remaining")-produced):0);
    var receipt=operation.copy();receipt.putBoolean("interrupted",interrupted);receipt.putBoolean("complete",all);receipt.putInt("actualProduce",produced);receipt.putUuid("recipient",n.getUuid("cart"));n.put("lastAction",receipt);n.putLong("sequence",operation.getLong("sequence"));n.remove("operation");n.putBoolean("actionComplete",true);n.putString("state","ready");n.putString("shortage",all?"":"Partial native action settled: consumed inputs stay spent, actual unused inputs/returns remain owned; submit a fresh order after native love state settles");checkpoint(w,c,n);
  }
  private static void expire(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    var pair=n.getCompound("births").getCompound("pair");if(pair.isEmpty())return;
    boolean waiting=false;
    for(String key:List.of("first","second")){
      UUID id=pair.getUuid(key);var entity=w.getEntity(id);
      if(entity==null){if(n.getCompound("deaths").contains(id.toString()))continue;waiting=true;n.putString("shortage","Load original breeding parents; missing/unloaded parents never authorize refund, replay or replacement offspring");continue;}
      if(!(entity instanceof AnimalEntity animal))throw new IllegalArgumentException("Original breeding identity changed");
      if(animal.isAlive()&&animal.isInLove())waiting=true;
    }
    if(!waiting){n.put("births",new NbtCompound());n.putString("shortage","Original native love/birth window settled; spent feed was not refunded and no offspring was invented");checkpoint(w,c,n);}
  }
  private static void collectOwnedDrops(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    var ground=n.getCompound("groundCargo").copy();
    for(var id:new ArrayList<>(ground.getKeys())){
      var entity=w.getEntity(UUID.fromString(id));if(!(entity instanceof ItemEntity drop))continue;
      var proof=((AttachmentTarget)drop).getAttached(EGG);
      if(proof==null||!proof.containsUuid("custody")||!proof.getUuid("custody").equals(c.getUuid())||!new ChunkPos(drop.getBlockPos()).equals(new ChunkPos(c.getBlockPos())))continue;
      returnActor(w,c,n);if(!c.transit.isEmpty())break;
      c.transit=drop.getStack();try{drop.discard();}catch(RuntimeException ex){if(!drop.isRemoved())c.transit=ItemStack.EMPTY;throw ex;}
      ground.remove(id);n.put("groundCargo",ground.copy());c.journal=n.copy();returnActor(w,c,n);
    }
    if(!ground.isEmpty())n.putString("shortage","Retained native drops are missing/unloaded/outside this chunk. Load them, or the original authorizer may explicitly settle their delivery claims; no item will be recreated.");
    c.journal=n.copy();
  }
  private static void collectEgg(ServerWorld w,RancherCustodyEntity c,ChestMinecartEntity cart,NbtCompound n,RancherPolicy.Herd h,WorkerEntity worker){
    for(var egg:items(w,c)){
      var proof=((AttachmentTarget)egg).getAttached(EGG);
      if(proof==null||!proof.containsUuid("chicken")||!h.animals().contains(proof.getUuid("chicken").toString())||!egg.getStack().isOf(Items.EGG)||!h.inside(egg.getX(),egg.getY(),egg.getZ()))continue;
      boolean own=proof.containsUuid("custody")&&proof.getUuid("custody").equals(c.getUuid());
      boolean legacy=!proof.containsUuid("custody")&&proof.containsUuid("cart")&&proof.getUuid("cart").equals(n.getUuid("cart"));if(!own&&!legacy)continue;
      if(!WorkerEngine.go(worker,egg.getBlockPos()))return;if(!NativeInventories.fits(cart,List.of(egg.getStack())))throw new IllegalArgumentException("Make native recipient capacity for actual naturally laid eggs");
      begin(w,c,n);if(!c.transit.isEmpty())throw new IllegalArgumentException("Deliver prior retained cargo first");int amount=egg.getStack().getCount();c.transit=egg.getStack();try{egg.discard();}catch(RuntimeException ex){if(!egg.isRemoved())c.transit=ItemStack.EMPTY;throw ex;}
      var receipt=proof.copy();receipt.putUuid("egg",egg.getUuid());receipt.putUuid("recipient",cart.getUuid());receipt.putString("action","eggs");n.put("lastAction",receipt);n.putLong("sequence",n.getLong("sequence")+1);n.putInt("remaining",Math.max(0,n.getInt("remaining")-amount));checkpoint(w,c,n);returnActor(w,c,n);n=record(c);checkpoint(w,c,n);release(w,c,n);return;
    }
    throw new IllegalArgumentException("Waiting for a real naturally laid registered chicken egg; the worker creates none");
  }
  private static RancherCustodyEntity ownerCustody(ServerWorld w,UUID animal){
    UUID id=RancherIndex.open(w).owner(animal);if(id==null)return null;var entity=w.getEntity(id);
    if(entity instanceof RancherCustodyEntity c)return c;
    if(entity instanceof ChestMinecartEntity legacy)return attach(w,legacy,record(legacy));return null;
  }
  public static void naturalWool(SheepEntity sheep,ItemEntity drop){
    var c=ACTIVE_ACTION.get();if(c==null||drop==null||!drop.getStack().isIn(net.minecraft.registry.tag.ItemTags.WOOL))return;
    var op=c.journal.getCompound("operation");var parts=op.getList("participants",10);
    if(!op.getString("action").equals("wool")||parts.size()!=1||!parts.getCompound(0).getUuid("animal").equals(sheep.getUuid()))return;
    var proof=new NbtCompound();proof.putUuid("custody",c.getUuid());proof.putUuid("sheep",sheep.getUuid());proof.putLong("sequence",op.getLong("sequence"));proof.putString("action","wool");((AttachmentTarget)drop).setAttached(EGG,proof);
  }
  static ChestMinecartEntity owner(ServerWorld w,UUID animal){var c=ownerCustody(w,animal);return c==null?null:recipient(w,c,record(c));}
  public static void naturalEgg(ChickenEntity chicken,ItemEntity egg){
    if(egg==null||!egg.getStack().isOf(Items.EGG)||!(chicken.getWorld() instanceof ServerWorld w))return;var c=ownerCustody(w,chicken.getUuid());if(c==null)return;var n=record(c);if(n.getString("state").equals("retired"))return;
    var h=policy(c,n);if(facts(w,chicken).protectedAnimal()||!h.inside(chicken.getX(),chicken.getY(),chicken.getZ())||!new ChunkPos(egg.getBlockPos()).equals(new ChunkPos(c.getBlockPos())))return;
    begin(w,c,n);var proof=new NbtCompound();proof.putUuid("chicken",chicken.getUuid());proof.putUuid("custody",c.getUuid());proof.putUuid("cart",n.getUuid("cart"));((AttachmentTarget)egg).setAttached(EGG,proof);var pending=n.getCompound("laying").copy();pending.putUuid(chicken.getUuidAsString(),egg.getUuid());n.put("laying",pending);c.journal=n.copy();
  }
  public static void eggTickFinished(ChickenEntity chicken){
    if(!(chicken.getWorld() instanceof ServerWorld w))return;var c=ownerCustody(w,chicken.getUuid());if(c==null)return;var n=record(c);var laying=n.getCompound("laying").copy();if(!laying.containsUuid(chicken.getUuidAsString()))return;
    // The pinned native timer-reset line has run before this RETURN hook. Both
    // the native egg and timer now enter the same full entity-region image.
    laying.remove(chicken.getUuidAsString());n.put("laying",laying);checkpoint(w,c,n);release(w,c,n);
  }
  /** null means BOTH parents are unmanaged, never a missing managed holder. */
  private static RancherCustodyEntity birthCustody(ServerWorld w,AnimalEntity first,AnimalEntity second){
    if(first.getWorld()!=w||second.getWorld()!=w||first.getUuid().equals(second.getUuid()))throw new IllegalArgumentException("Resolve two distinct original parents in the same world");
    var index=RancherIndex.open(w);UUID firstOwner=index.owner(first.getUuid()),secondOwner=index.owner(second.getUuid());
    if(firstOwner==null&&secondOwner==null)return null;
    if(firstOwner==null||secondOwner==null||!firstOwner.equals(secondOwner))throw new IllegalArgumentException("Both native parents must belong to the same original Rancher custody");
    var c=ownerCustody(w,first.getUuid());
    if(c==null)throw new IllegalArgumentException("Load the original managed parents' custody; absence cannot authorize mating");
    return c;
  }
  private static boolean matchesPaidPair(ServerWorld w,RancherCustodyEntity c,AnimalEntity first,AnimalEntity second,NbtCompound pair){
    if(!pair.containsUuid("first")||!pair.containsUuid("second"))return false;
    var index=RancherIndex.open(w);var firstOwner=index.owner(first.getUuid());var secondOwner=index.owner(second.getUuid());
    return RancherPolicy.paidPair(first.getUuidAsString(),second.getUuidAsString(),firstOwner==null?null:firstOwner.toString(),secondOwner==null?null:secondOwner.toString(),c.getUuidAsString(),pair.getUuid("first").toString(),pair.getUuid("second").toString(),pair.getBoolean("partial"));
  }
  private static void birthSite(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    if(n.getBoolean("staffDead")||!(w.getEntity(n.getUuid("staff")) instanceof WorkerEntity worker))throw new IllegalArgumentException("Load the original living housed Rancher before native mating");
    JsonObject town=null;
    for(var raw:SettlementState.get(w).towns){var candidate=raw.getAsJsonObject();if(candidate.has("id")&&candidate.get("id").getAsString().equals(n.getString("village"))){if(town!=null)throw new IllegalArgumentException("Original settlement identity is ambiguous");town=candidate;}}
    if(town==null)throw new IllegalArgumentException("Load the original Rancher settlement before native mating");
    staff(w,town,worker);var cart=recipient(w,c,n);if(cart==null)throw new IllegalArgumentException("Restore the original native recipient before mating");paddock(w,cart,n);
    var h=policy(c,n);long stock=population(w,n).stream().filter(a->h.animals().contains(a.getUuidAsString())&&!facts(w,a).protectedAnimal()&&!a.isBaby()).count();
    if(stock<h.breedingReserve())throw new IllegalArgumentException("Restore the configured living adult breeding stock before native mating");
  }
  public static boolean permitBirth(AnimalEntity first,AnimalEntity second){
    if(!(first.getWorld() instanceof ServerWorld w))return true;
    try{
      var c=birthCustody(w,first,second);if(c==null)return true;
      var n=record(c);var pair=n.getCompound("births").getCompound("pair");
      if(n.contains("operation")||n.contains("nativeBirth")||n.getString("state").equals("retired")||!matchesPaidPair(w,c,first,second,pair))return false;
      birthSite(w,c,n);var h=policy(c,n);RancherPolicy.authorized(h,facts(w,first));RancherPolicy.authorized(h,facts(w,second));
      if(first.isBaby()||second.isBaby()||first.getBreedingAge()!=0||second.getBreedingAge()!=0||!first.canBreedWith(second)||!second.canBreedWith(first))return false;
      if(!new ChunkPos(first.getBlockPos()).equals(new ChunkPos(c.getBlockPos()))||!new ChunkPos(second.getBlockPos()).equals(new ChunkPos(c.getBlockPos()))||population(w,n).size()+1>h.limit()||!first.getBlockPos().isWithinDistance(second.getBlockPos(),3))return false;
      begin(w,c,n);var birth=new NbtCompound();birth.putUuid("first",first.getUuid());birth.putUuid("second",second.getUuid());birth.putString("stage","entered");n.put("nativeBirth",birth);checkpoint(w,c,n);return true;
    }catch(IllegalArgumentException ex){return false;}
  }
  public static void born(ServerWorld w,AnimalEntity first,AnimalEntity second,Entity child){
    var c=birthCustody(w,first,second);if(c==null)return;var n=record(c);var birth=n.getCompound("nativeBirth");
    if(n.contains("operation")||n.getString("state").equals("retired")||!birth.getString("stage").equals("entered")||!matchesPaidPair(w,c,first,second,n.getCompound("births").getCompound("pair"))||!matchesPaidPair(w,c,first,second,birth)||child.getWorld()!=w)throw new IllegalArgumentException("Native offspring does not match both original paid parents and custody reservation");
    var owned=new NbtCompound();owned.putUuid("custody",c.getUuid());((AttachmentTarget)child).setAttached(OWNED,owned);
    birth.putUuid("child",child.getUuid());c.journal=n.copy();settleBirth(w,c,n);n=record(c);checkpoint(w,c,n);syncIndex(w,c,n);release(w,c,n);
  }
  private static void settleBirth(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    var birth=n.getCompound("nativeBirth");if(birth.isEmpty())return;
    if(birth.containsUuid("child")){
      var child=w.getEntity(birth.getUuid("child"));
      if(child==null)throw new IllegalArgumentException("Load the actual native offspring; its saved identity cannot be replaced");
      if(!new ChunkPos(child.getBlockPos()).equals(new ChunkPos(c.getBlockPos())))throw new IllegalArgumentException("Restore the actual offspring to its original native custody chunk");
      n.getCompound("animals").putBoolean(child.getUuidAsString(),true);var proof=birth.copy();proof.putString("action","birth");proof.putUuid("recipient",n.getUuid("cart"));var offspring=n.getCompound("offspring").copy();offspring.put(child.getUuidAsString(),proof.copy());n.put("offspring",offspring);n.put("lastAction",proof);n.putInt("remaining",Math.max(0,n.getInt("remaining")-1));n.putLong("sequence",n.getLong("sequence")+1);n.put("births",new NbtCompound());
    }else{
      // Native createChild may decline, or its body may stop before admission.
      // Preserve the actual age/love/feed effects and cancel; never re-spawn.
      n.putInt("remaining",0);n.putString("shortage","Native mating did not leave an admitted child receipt; no child or refund was invented");
    }
    n.remove("nativeBirth");checkpoint(w,c,n);
  }
  private static void settleLaying(ServerWorld w,RancherCustodyEntity c,NbtCompound n){
    var laying=n.getCompound("laying").copy();if(laying.isEmpty())return;
    for(var id:new ArrayList<>(laying.getKeys())){
      var entity=w.getEntity(UUID.fromString(id));
      if(n.getCompound("deaths").contains(id)){laying.remove(id);continue;}
      if(entity instanceof ChickenEntity chicken&&((com.humor4fun.livingvillages.mixin.RancherChickenStateAccessor)chicken).livingVillages$rancherEggLayTime()>0)laying.remove(id);
    }
    n.put("laying",laying);if(!laying.isEmpty())n.putString("shortage","Load the original laying chicken and its native timer-reset proof; no timer or egg is fabricated");c.journal=n.copy();
  }
  private static void stockDied(ServerWorld w,AnimalEntity animal){
    var index=RancherIndex.open(w);UUID binding=index.owner(animal.getUuid());if(binding==null)return;String staff=index.staffOwner(binding);if(staff==null)return;
    var proof=new NbtCompound();proof.putUuid("animal",animal.getUuid());proof.putUuid("custody",binding);proof.putString("nativeEvidence","ServerLivingEntityEvents.AFTER_DEATH");proof.putString("species",species(animal));index.dead(staff,binding,animal.getUuid(),proof);
    if(w.getEntity(binding) instanceof RancherCustodyEntity c){var n=record(c);begin(w,c,n);n.getCompound("animals").remove(animal.getUuidAsString());var deaths=n.getCompound("deaths").copy();deaths.put(animal.getUuidAsString(),proof.copy());n.put("deaths",deaths);checkpoint(w,c,n);recover(w,c);}
  }
  private static void staffDied(ServerWorld w,WorkerEntity worker){
    var row=RancherIndex.open(w).get(worker.getUuidAsString());if(row.isEmpty()||!row.containsUuid("custody"))return;
    RancherIndex.open(w).staffDied(worker.getUuidAsString(),row.getUuid("custody"));
    if(w.getEntity(row.getUuid("custody")) instanceof RancherCustodyEntity c){var n=record(c);begin(w,c,n);n.putBoolean("staffDead",true);n.putInt("remaining",0);n.putString("shortage","Staff died. Original cargo remains owned; authorizer may use ranchstaff after paid native state settles");checkpoint(w,c,n);recover(w,c);}
  }
  public static void settleDeliveryClaims(ServerPlayerEntity player,String id){
    var c=authority(player,id);var w=player.getServerWorld();recover(w,c);var n=record(c);begin(w,c,n);
    if(!n.getCompound("laying").isEmpty())throw new IllegalArgumentException("Original native laying has not completed its own timer-reset proof; restore/load that original chicken");
    var released=n.getCompound("releasedDeliveries").copy();for(var key:n.getCompound("groundCargo").getKeys())released.put(key,n.getCompound("groundCargo").getCompound(key).copy());n.put("releasedDeliveries",released);n.remove("groundCargo");n.putInt("remaining",0);n.putString("shortage","Original authorizer explicitly settled external/missing delivery identities; no output was recreated");checkpoint(w,c,n);release(w,c,n);
  }
}

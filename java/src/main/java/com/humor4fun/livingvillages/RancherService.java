package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.entity.passive.*;
import net.minecraft.entity.vehicle.ChestMinecartEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;

/** Native Rancher action domain: one original cart + complete entity chunk.
 * No inventory codec, fabricated loot, worker cooldown or scripted offspring.
 */
public final class RancherService {
  public static final AttachmentType<NbtCompound> HERD=AttachmentRegistry.createPersistent(Identifier.of("living_villages:rancher_herd"),NbtCompound.CODEC);
  public static final AttachmentType<NbtCompound> EGG=AttachmentRegistry.createPersistent(Identifier.of("living_villages:rancher_egg"),NbtCompound.CODEC);
  private static final Map<ServerWorld,Set<Long>> HELD=new WeakHashMap<>();
  private static final ThreadLocal<Integer> INTERNAL=ThreadLocal.withInitial(()->0);
  static CustodyJournal.IOHook ioHook=(name,after)->{};
  private RancherService(){}
  static <T>T inside(Supplier<T> task){INTERNAL.set(INTERNAL.get()+1);try{return task.get();}finally{INTERNAL.set(INTERNAL.get()-1);}}
  public static boolean privateAccess(){return INTERNAL.get()>0;}
  public static boolean locked(Entity e){
    if(!(e instanceof AnimalEntity||e instanceof ItemEntity||e instanceof ChestMinecartEntity||e instanceof ExperienceOrbEntity))return false;
    if(!(e.getWorld() instanceof ServerWorld w))return false;
    if(HELD.getOrDefault(w,Set.of()).contains(new ChunkPos(e.getBlockPos()).toLong()))return true;
    var raw=((AttachmentTarget)e).getAttached(HERD);return raw!=null&&raw.getString("state").equals("uncertain");
  }
  public static void initialize(){
    ServerEntityEvents.ENTITY_LOAD.register((e,w)->{var n=((AttachmentTarget)e).getAttached(HERD);if(n!=null&&n.getString("state").equals("uncertain"))hold(w,e.getBlockPos());});
    ServerLivingEntityEvents.ALLOW_DAMAGE.register((e,source,amount)->!locked(e));
    ServerTickEvents.END_WORLD_TICK.register(w->{
      if(w.getTime()%20!=0)return;
      int budget=4;
      try{for(var row:RancherIndex.open(w).entries().values()){
        if(budget<=0)break;
        if(w.getEntity(row.getUuid("cart")) instanceof ChestMinecartEntity cart){var n=record(cart);if(n.getString("state").equals("uncertain")&&n.getBoolean("actionComplete")){budget--;try{recover(w,cart);}catch(IllegalArgumentException ex){/* native owners remain private */}}}
      }}catch(IllegalArgumentException ex){LivingVillages.LOGGER.debug("Rancher reconciliation waits for original native records",ex);}
    });
    UseEntityCallback.EVENT.register((player,world,hand,target,hit)->{
      if(!world.isClient&&locked(target)){player.sendMessage(Text.literal("Rancher native action is quarantined after storage failure; preserve its cart/animals and restore coherent backups."),false);return ActionResult.FAIL;}return ActionResult.PASS;
    });
  }
  private static void hold(ServerWorld w,BlockPos p){HELD.computeIfAbsent(w,k->new HashSet<>()).add(new ChunkPos(p).toLong());}
  public static void hookFailure(Entity source,RuntimeException error){
    if(source.getWorld() instanceof ServerWorld w)hold(w,source.getBlockPos());
    LivingVillages.LOGGER.error("Rancher native hook paused its physical entity chunk; preserve native backups",error);
  }
  static NbtCompound record(ChestMinecartEntity cart){
    var n=((AttachmentTarget)cart).getAttached(HERD);if(n==null)throw new IllegalArgumentException("Load the original registered Rancher cart");
    if(n.getInt("version")!=1||!n.containsUuid("staff")||!n.containsUuid("authorizedBy")||!n.contains("min",4)||!n.contains("max",4)||!n.contains("animals",10)||!n.contains("remaining",3)||n.getInt("remaining")<0||n.getInt("remaining")>4096||!Set.of("ready","uncertain").contains(n.getString("state")))throw new IllegalArgumentException("Unsupported Rancher record; preserve original native data");
    policy(cart,n);return n.copy();
  }
  static RancherPolicy.Herd policy(ChestMinecartEntity cart,NbtCompound n){
    var a=BlockPos.fromLong(n.getLong("min"));var b=BlockPos.fromLong(n.getLong("max"));
    return new RancherPolicy.Herd(1,cart.getUuidAsString(),cart.getWorld().getRegistryKey().getValue().toString(),cart.getWorld().getRegistryKey().getValue().toString(),n.getString("village"),n.getUuid("staff").toString(),n.getUuid("authorizedBy").toString(),n.getString("species"),new RancherPolicy.Point(a.getX(),a.getY(),a.getZ()),new RancherPolicy.Point(b.getX(),b.getY(),b.getZ()),new ArrayList<>(n.getCompound("animals").getKeys()),n.getInt("limit"),n.getInt("stockReserve"),n.getInt("feedReserve"));
  }
  private static void live(ChestMinecartEntity cart,NbtCompound n){((AttachmentTarget)cart).setAttached(HERD,n.copy());}
  static NbtCompound checkpoint(ServerWorld w,ChestMinecartEntity cart,NbtCompound n) {
    live(cart,n);
    try{return inside(()->{try{return RouteEntityIO.persist(w,(Entity)cart,ioHook);}catch(IOException ex){throw new IllegalArgumentException("Checked Rancher entity-region write failed",ex);}});}
    catch(RuntimeException ex){var quarantine=n.copy();quarantine.putString("state","uncertain");quarantine.putString("shortage","Storage/action failure: preserve original cart, animals and complete entity-region backups; do not replay");live(cart,quarantine);hold(w,cart.getBlockPos());throw ex;}
  }
  static void recover(ServerWorld w,ChestMinecartEntity cart){
    var n=record(cart);if(!n.getString("state").equals("uncertain"))return;
    if(!n.getBoolean("actionComplete"))throw new IllegalArgumentException("Interrupted animal call has no complete physical action proof; preserve actual native owners for repair");
    n.putString("state","ready");checkpoint(w,cart,n);
    var chunk=new ChunkPos(cart.getBlockPos());
    boolean other=w.getEntitiesByClass(ChestMinecartEntity.class,new Box(chunk.getStartPos().withY(-64),chunk.getStartPos().add(16,1024,16)),e->{var r=((AttachmentTarget)e).getAttached(HERD);return r!=null&&r.getString("state").equals("uncertain");}).size()>0;
    if(!other)HELD.getOrDefault(w,new HashSet<>()).remove(chunk.toLong());
  }
  static ChestMinecartEntity cart(ServerWorld w,WorkerEntity worker){
    var pointer=RancherIndex.open(w).get(worker.getUuidAsString());
    if(pointer.isEmpty())throw new IllegalArgumentException("Register an existing herd/paddock with ranchherd; nearby animals are not authorized");
    if(!w.isChunkLoaded(BlockPos.fromLong(pointer.getLong("site"))))throw new IllegalArgumentException("Load the original Rancher paddock and cart");
    if(!(w.getEntity(pointer.getUuid("cart")) instanceof ChestMinecartEntity cart)||!cart.isAlive())throw new IllegalArgumentException("Original Rancher cart is absent; no replacement or replay is authorized");
    var n=record(cart);if(!n.getUuid("staff").equals(worker.getUuid()))throw new IllegalArgumentException("Rancher staff identity changed");
    for(var id:n.getCompound("offspring").getKeys())if(!pointer.getCompound("animals").contains(id))RancherIndex.open(w).child(worker.getUuidAsString(),UUID.fromString(id));
    if(locked(cart))throw new IllegalArgumentException("Rancher action quarantined; preserve native backups and repair storage");
    worker.work.putUuid("ranchCart",cart.getUuid());return cart;
  }
  static boolean assigned(ServerWorld w,WorkerEntity worker){return !RancherIndex.open(w).get(worker.getUuidAsString()).isEmpty();}
  private static String species(AnimalEntity a){return Registries.ENTITY_TYPE.getId(a.getType()).getNamespace().equals("minecraft")?Registries.ENTITY_TYPE.getId(a.getType()).getPath():"";}
  private static RancherPolicy.Animal facts(ServerWorld w,AnimalEntity a){
    var raw=new NbtCompound();a.writeNbt(raw);
    boolean owned=raw.contains("Owner")||raw.contains("OwnerUUID")||raw.getBoolean("Tame")||a instanceof TameableEntity;
    return new RancherPolicy.Animal(a.getUuidAsString(),w.getRegistryKey().getValue().toString(),w.getRegistryKey().getValue().toString(),species(a),a.getX(),a.getY(),a.getZ(),a.isAlive(),w.isChunkLoaded(a.getBlockPos()),a.hasCustomName()?a.getCustomName().getString():"",true,false,owned,a.isLeashed(),!a.isBaby(),a.getBreedingAge()==0&&a.canEat(),a.isInLove());
  }
  static void paddock(ServerWorld w,ChestMinecartEntity cart,NbtCompound n){
    var h=policy(cart,n);
    RancherPolicy.inspect(h,p->{var at=new BlockPos(p.x(),p.y(),p.z());if(!w.isChunkLoaded(at))return null;var s=w.getBlockState(at);boolean barrier=s.getBlock() instanceof FenceBlock||s.getBlock() instanceof WallBlock||s.getBlock() instanceof FenceGateBlock&&!s.get(FenceGateBlock.OPEN);return new RancherPolicy.Block(true,s.isSolidBlock(w,at),s.getFluidState().isEmpty()?false:true,s.isAir(),barrier);});
    if(!new ChunkPos(cart.getBlockPos()).equals(new ChunkPos(BlockPos.fromLong(n.getLong("min"))))||!h.inside(cart.getX(),cart.getY(),cart.getZ())||cart.hasVehicle()||cart.hasPassengers()||cart.getVelocity().lengthSquared()>.001)throw new IllegalArgumentException("Keep the original unmounted supply cart stopped inside its registered paddock");
  }
  private static void staff(ServerWorld w,JsonObject town,WorkerEntity worker){
    if(!worker.isAlive()||!worker.role().equals("rancher")||!FarmerOrders.housed(w,town,worker))throw new IllegalArgumentException("Rancher needs a living resident and loaded intact assigned home bed");
    if(!worker.work.contains("station"))throw new IllegalArgumentException("Assign a real hay block, cauldron or barrel workstation with station <worker>");
    var at=BlockPos.fromLong(worker.work.getLong("station"));
    if(!w.isChunkLoaded(at)||!(w.getBlockState(at).isOf(Blocks.HAY_BLOCK)||w.getBlockState(at).getBlock() instanceof AbstractCauldronBlock||w.getBlockState(at).isOf(Blocks.BARREL)))throw new IllegalArgumentException("Restore the Rancher's loaded hay block, cauldron or barrel station");
    FactionCustody.requireIdle(worker);
  }
  private static Box area(NbtCompound n){return new Box(BlockPos.fromLong(n.getLong("min")),BlockPos.fromLong(n.getLong("max")).add(1,2,1));}
  static List<AnimalEntity> population(ServerWorld w,NbtCompound n){return w.getEntitiesByClass(AnimalEntity.class,area(n),Entity::isAlive);}
  public static void configure(ServerPlayerEntity player,JsonObject town,WorkerEntity worker,BlockPos min,BlockPos max,String species,int limit,int stock,int feed){
    var w=player.getServerWorld();staff(w,town,worker);
    if(assigned(w,worker))throw new IllegalArgumentException("This Rancher already has a pinned herd; use ranchorder or ranchcancel");
    var carts=w.getEntitiesByClass(ChestMinecartEntity.class,new Box(player.getBlockPos()).expand(4),e->e.isAlive()&&((AttachmentTarget)e).getAttached(HERD)==null);
    if(carts.size()!=1)throw new IllegalArgumentException("Stand within four blocks of exactly one existing unassigned chest minecart");
    var cart=carts.getFirst();var n=new NbtCompound();n.putInt("version",1);n.putUuid("staff",worker.getUuid());n.putUuid("authorizedBy",player.getUuid());n.putString("village",town.get("id").getAsString());n.putLong("min",min.asLong());n.putLong("max",max.asLong());n.putString("species",species);n.putInt("limit",limit);n.putInt("stockReserve",stock);n.putInt("feedReserve",feed);n.putString("state","ready");n.putBoolean("actionComplete",true);n.putInt("remaining",0);n.putString("action","none");n.put("births",new NbtCompound());
    var animals=new NbtCompound();for(var a:population(w,n))if(species(a).equals(species)&&!facts(w,a).protectedAnimal())animals.putBoolean(a.getUuidAsString(),true);n.put("animals",animals);
    var h=policy(cart,n);paddock(w,cart,n);for(var a:population(w,n))if(animals.contains(a.getUuidAsString()))RancherPolicy.authorized(h,facts(w,a));
    var neighbors=new ArrayList<RancherPolicy.Herd>();
    for(var row:RancherIndex.open(w).entries().values())if(new ChunkPos(BlockPos.fromLong(row.getLong("site"))).equals(new ChunkPos(min))){
      if(!(w.getEntity(row.getUuid("cart")) instanceof ChestMinecartEntity existing))throw new IllegalArgumentException("Load every original registered cart in this chunk before authorizing another paddock");
      neighbors.add(policy(existing,record(existing)));
    }
    RancherPolicy.propose(h,population(w,n).stream().map(a->facts(w,a)).toList(),neighbors);
    if(!new ChunkPos(worker.getBlockPos()).equals(new ChunkPos(cart.getBlockPos())))throw new IllegalArgumentException("Bring the assigned Rancher into the paddock chunk before registration");
    RancherIndex.open(w).register(worker.getUuidAsString(),cart.getUuid(),min.asLong(),animals.getKeys());worker.work.putUuid("ranchCart",cart.getUuid());checkpoint(w,cart,n);
    player.sendMessage(Text.literal("Registered "+animals.getSize()+" existing "+species+" identities. Named, owned and leashed animals were excluded. Cart contents remain freely accessible."),false);
  }
  public static void order(ServerWorld w,JsonObject town,WorkerEntity worker,String action,int count){
    staff(w,town,worker);var cart=cart(w,worker);var n=record(cart);paddock(w,cart,n);
    if(!Set.of("wool","milk","eggs","breed").contains(action)||count<1||count>4096)throw new IllegalArgumentException("Choose wool, milk, eggs or breed; quantity 1–4096");
    if(!action.equals("breed")&&!RancherPolicy.FEED.containsKey(n.getString("species")))throw new IllegalArgumentException("Unsupported livestock species");
    if(action.equals("wool")&&!n.getString("species").equals("sheep")||action.equals("milk")&&!n.getString("species").equals("cow")||action.equals("eggs")&&!n.getString("species").equals("chicken"))throw new IllegalArgumentException("Choose the produce of the registered native species");
    if(!n.getCompound("births").isEmpty())throw new IllegalArgumentException("Wait for the paid native breeding attempt to finish or expire before changing orders");
    n.putString("action",action);n.putInt("remaining",count);n.putString("shortage","");checkpoint(w,cart,n);
  }
  public static void cancel(ServerWorld w,WorkerEntity worker){var cart=cart(w,worker);var n=record(cart);if(!n.getCompound("births").isEmpty())throw new IllegalArgumentException("Paid breeding is still pending; wait for native birth or love expiry");n.putInt("remaining",0);n.putString("action","none");checkpoint(w,cart,n);}
  public static String summary(ServerWorld w,WorkerEntity worker){var cart=cart(w,worker);var n=record(cart);return "Registered "+n.getString("species")+"; "+n.getString("action")+" remaining "+n.getInt("remaining")+"; "+n.getCompound("births").getSize()+" pending native births. "+n.getString("shortage")+" "+worker.work.getString("status");}

  public static void step(ServerWorld w,JsonObject town,WorkerEntity worker){
    staff(w,town,worker);var cart=cart(w,worker);var n=record(cart);paddock(w,cart,n);
    if(!new ChunkPos(worker.getBlockPos()).equals(new ChunkPos(cart.getBlockPos()))){WorkerEngine.go(worker,cart.getBlockPos());return;}
    expire(w,cart,n);n=record(cart);
    if(n.getInt("remaining")==0){WorkerEngine.status(worker,"Rancher order complete; choose ranchorder");return;}
    var h=policy(cart,n);var all=population(w,n);var eligible=all.stream().filter(a->h.animals().contains(a.getUuidAsString())&&!facts(w,a).protectedAnimal()&&species(a).equals(h.species())).sorted(Comparator.comparing(Entity::getUuidAsString)).toList();
    if(n.getString("action").equals("eggs")){collectEgg(w,cart,n,h,worker);return;}
    if(n.getString("action").equals("breed")){
      if(!n.getCompound("births").isEmpty())throw new IllegalArgumentException("Waiting for native mating/birth or native love expiry; feed is already paid");
      var pair=RancherPolicy.pair(h,all.stream().map(a->facts(w,a)).toList(),0);var a=(AnimalEntity)w.getEntity(UUID.fromString(pair.get(0)));var b=(AnimalEntity)w.getEntity(UUID.fromString(pair.get(1)));
      var counts=new LinkedHashMap<String,Integer>();for(var id:RancherPolicy.FEED.get(h.species()))counts.put(id,NativeInventories.count(cart,Registries.ITEM.get(Identifier.ofVanilla(id))));
      var feed=RancherPolicy.feed(h.species(),counts,h.feedReserve());var item=Registries.ITEM.get(Identifier.ofVanilla(feed));
      if(!a.isBreedingItem(new ItemStack(item))||!b.isBreedingItem(new ItemStack(item)))throw new IllegalArgumentException("Native species rejects the selected real feed");
      interact(w,cart,n,List.of(a,b),item,"breed",worker);return;
    }
    for(var animal:eligible){
      RancherPolicy.authorized(h,facts(w,animal));if(animal.isBaby())continue;
      if(n.getString("action").equals("wool")&&animal instanceof SheepEntity sheep&&sheep.isShearable()){
        var wool=Registries.ITEM.get(Identifier.ofVanilla(sheep.getColor().getName()+"_wool"));
        if(!NativeInventories.fits(cart,List.of(new ItemStack(wool,3))))throw new IllegalArgumentException("Make room in the original Rancher cart for native wool and the returning shears");
        interact(w,cart,n,List.of(sheep),Items.SHEARS,"wool",worker);return;
      }
      if(n.getString("action").equals("milk")&&animal.getType()==EntityType.COW){
        if(!NativeInventories.fits(cart,List.of(new ItemStack(Items.MILK_BUCKET))))throw new IllegalArgumentException("Make one native milk-container slot available in the original cart");
        interact(w,cart,n,List.of(animal),Items.BUCKET,"milk",worker);return;
      }
    }
    throw new IllegalArgumentException("Load eligible authorized adults; sheep must regrow wool naturally before another shearing");
  }
  private static List<ItemEntity> items(ServerWorld w,ChestMinecartEntity cart){return w.getEntitiesByClass(ItemEntity.class,new Box(new ChunkPos(cart.getBlockPos()).getStartPos().withY(-64),new ChunkPos(cart.getBlockPos()).getStartPos().add(16,1024,16)),Entity::isAlive);}
  private static void returnActor(ChestMinecartEntity cart,RancherActor actor){
    for(int slot=0;slot<actor.getInventory().size();slot++){
      var stack=actor.getInventory().getStack(slot);if(stack.isEmpty())continue;
      if(!NativeInventories.add(cart,List.of(stack))){
        // A native/custom interaction returned more than preflight capacity.
        // Move that ACTUAL returned stack to a native item owner before the
        // ephemeral interaction context ends. It stays in the held chunk.
        var retained=actor.dropItem(stack,false);if(retained==null)throw new IllegalArgumentException("Native return could not acquire a physical owner; retain live context for repair");
      }
      actor.getInventory().setStack(slot,ItemStack.EMPTY);
    }
  }
  private static void interact(ServerWorld w,ChestMinecartEntity cart,NbtCompound n,List<AnimalEntity> animals,Item supplied,String action,WorkerEntity worker){
    var at=animals.getFirst().getBlockPos();if(animals.size()==2)at=BlockPos.ofFloored(animals.stream().mapToDouble(Entity::getX).average().orElseThrow(),animals.getFirst().getY(),animals.stream().mapToDouble(Entity::getZ).average().orElseThrow());
    if(!WorkerEngine.go(worker,at))return;
    if(animals.stream().anyMatch(a->worker.squaredDistanceTo(a)>10.24))throw new IllegalArgumentException("Bring both authorized animals within safe native working reach");
    int needed=animals.size();if(NativeInventories.count(cart,supplied)<needed)throw new IllegalArgumentException("Supply "+needed+" usable ordinary "+supplied.getName().getString()+" in the original cart");
    var toolSlot=NativeInventories.slot(cart,supplied);var candidate=cart.getStack(toolSlot);
    if(supplied==Items.SHEARS&&(!candidate.isDamageable()||candidate.getDamage()>=candidate.getMaxDamage()))throw new IllegalArgumentException("Supply intact usable native shears");
    var actor=new RancherActor(w,worker.getBlockPos());var oldItems=new HashSet<UUID>();for(var item:items(w,cart))oldItems.add(item.getUuid());
    inside(()->{
      try{
        n.putBoolean("actionComplete",false);
        for(var animal:animals){
          var slot=NativeInventories.slot(cart,supplied);var input=cart.removeStack(slot,1);actor.setStackInHand(Hand.MAIN_HAND,input);
          var result=animal.interactMob(actor,Hand.MAIN_HAND);
          if(!result.isAccepted()||action.equals("milk")&&!actor.getMainHandStack().isOf(Items.MILK_BUCKET)||action.equals("wool")&&!((SheepEntity)animal).isSheared()||action.equals("breed")&&!animal.isInLove())throw new IllegalArgumentException("Native animal action did not prove success; preserve supplies and animal state");
          returnActor(cart,actor);
        }
        int produced=action.equals("milk")?1:0;
        if(action.equals("wool"))for(var drop:items(w,cart))if(!oldItems.contains(drop.getUuid())){
          if(!drop.getStack().isIn(net.minecraft.registry.tag.ItemTags.WOOL))throw new IllegalArgumentException("Unexpected native drop; preserve Rancher action for review");
          if(!NativeInventories.add(cart,List.of(drop.getStack())))throw new IllegalArgumentException("Native wool remains retained in its physical item entity");produced+=drop.getStack().getCount();drop.discard();
        }
        var receipt=new NbtCompound();receipt.putString("action",action);receipt.putUuid("animal",animals.getFirst().getUuid());receipt.putLong("sequence",n.getLong("sequence")+1);receipt.putUuid("recipient",cart.getUuid());n.put("lastAction",receipt);n.putLong("sequence",receipt.getLong("sequence"));
        if(action.equals("breed")){var paid=new NbtCompound();paid.putUuid("first",animals.get(0).getUuid());paid.putUuid("second",animals.get(1).getUuid());n.getCompound("births").put("pair",paid);}else n.putInt("remaining",Math.max(0,n.getInt("remaining")-produced));
        n.putString("shortage","");n.putBoolean("actionComplete",true);checkpoint(w,cart,n);return null;
      }catch(RuntimeException ex){
        // Never refund a copy or repeat an unknown action. Retain actual actor
        // stacks in native cart capacity where possible, and freeze this domain.
        try{returnActor(cart,actor);}catch(RuntimeException secondary){ex.addSuppressed(secondary);}
        n.putString("state","uncertain");n.putString("shortage","Interrupted native action; preserve native cart/animals and restore coherent backups");live(cart,n);hold(w,cart.getBlockPos());
        try{checkpoint(w,cart,n);}catch(RuntimeException secondary){ex.addSuppressed(secondary);}throw ex;
      }
    });
  }
  private static void expire(ServerWorld w,ChestMinecartEntity cart,NbtCompound n){
    var pair=n.getCompound("births").getCompound("pair");if(pair.isEmpty())return;
    var a=w.getEntity(pair.getUuid("first"));var b=w.getEntity(pair.getUuid("second"));
    if(a==null||b==null)throw new IllegalArgumentException("Load both original breeding parents; no replacement or feed refund");
    if(!(a instanceof AnimalEntity first)||!(b instanceof AnimalEntity second))throw new IllegalArgumentException("Original breeding identities changed");
    if(!first.isAlive()||!second.isAlive()||!first.isInLove()&&!second.isInLove()){
      n.put("births",new NbtCompound());n.putString("shortage","Native mating ended without a recorded birth; consumed feed is not refunded");checkpoint(w,cart,n);
    }
  }
  private static void collectEgg(ServerWorld w,ChestMinecartEntity cart,NbtCompound n,RancherPolicy.Herd h,WorkerEntity worker){
    for(var egg:items(w,cart)){
      var proof=((AttachmentTarget)egg).getAttached(EGG);if(proof==null||!proof.containsUuid("cart")||!proof.getUuid("cart").equals(cart.getUuid())||!proof.containsUuid("chicken")||!h.animals().contains(proof.getUuid("chicken").toString())||!egg.getStack().isOf(Items.EGG)||!h.inside(egg.getX(),egg.getY(),egg.getZ()))continue;
      if(!WorkerEngine.go(worker,egg.getBlockPos()))return;
      if(!NativeInventories.fits(cart,List.of(egg.getStack())))throw new IllegalArgumentException("Make room for actual naturally laid eggs in the original Rancher cart");
      inside(()->{if(!NativeInventories.add(cart,List.of(egg.getStack())))throw new IllegalArgumentException("Rancher egg recipient became full");egg.discard();var receipt=proof.copy();receipt.putUuid("egg",egg.getUuid());receipt.putUuid("recipient",cart.getUuid());receipt.putString("action","eggs");n.put("lastAction",receipt);n.putInt("remaining",Math.max(0,n.getInt("remaining")-egg.getStack().getCount()));n.putLong("sequence",n.getLong("sequence")+1);n.putBoolean("actionComplete",true);checkpoint(w,cart,n);return null;});return;
    }
    throw new IllegalArgumentException("Waiting for a real naturally laid registered chicken egg; no eggs are created by the worker");
  }

  static ChestMinecartEntity owner(ServerWorld w,UUID animal){
    var id=RancherIndex.open(w).owner(animal);return id!=null&&w.getEntity(id) instanceof ChestMinecartEntity cart?cart:null;
  }
  public static void naturalEgg(ChickenEntity chicken,ItemEntity egg){
    if(egg==null||!egg.getStack().isOf(Items.EGG)||!(chicken.getWorld() instanceof ServerWorld w))return;
    var cart=owner(w,chicken.getUuid());if(cart==null||locked(cart))return;var n=record(cart);var h=policy(cart,n);
    if(facts(w,chicken).protectedAnimal()||!h.inside(chicken.getX(),chicken.getY(),chicken.getZ())||!new ChunkPos(egg.getBlockPos()).equals(new ChunkPos(cart.getBlockPos())))return;
    var proof=new NbtCompound();proof.putUuid("chicken",chicken.getUuid());proof.putUuid("cart",cart.getUuid());((AttachmentTarget)egg).setAttached(EGG,proof);
  }
  public static void eggTickFinished(ChickenEntity chicken){
    if(!(chicken.getWorld() instanceof ServerWorld w))return;var cart=owner(w,chicken.getUuid());if(cart==null||locked(cart))return;
    boolean laid=items(w,cart).stream().anyMatch(e->{var p=((AttachmentTarget)e).getAttached(EGG);return p!=null&&p.containsUuid("chicken")&&p.getUuid("chicken").equals(chicken.getUuid())&&!p.getBoolean("saved");});
    if(!laid)return;
    inside(()->{for(var egg:items(w,cart)){var p=((AttachmentTarget)egg).getAttached(EGG);if(p!=null&&p.containsUuid("chicken")&&p.getUuid("chicken").equals(chicken.getUuid())){var saved=p.copy();saved.putBoolean("saved",true);((AttachmentTarget)egg).setAttached(EGG,saved);}}checkpoint(w,cart,record(cart));return null;});
  }
  public static boolean permitBirth(AnimalEntity first,AnimalEntity second){
    if(!(first.getWorld() instanceof ServerWorld w))return true;var cart=owner(w,first.getUuid());if(cart==null)return true;var n=record(cart);var pair=n.getCompound("births").getCompound("pair");if(pair.isEmpty())return true;
    if(!pair.getUuid("first").equals(first.getUuid())&&!pair.getUuid("second").equals(first.getUuid())||!pair.getUuid("first").equals(second.getUuid())&&!pair.getUuid("second").equals(second.getUuid()))return false;
    try{if(locked(cart))return false;paddock(w,cart,n);var h=policy(cart,n);RancherPolicy.authorized(h,facts(w,first));RancherPolicy.authorized(h,facts(w,second));return population(w,n).size()+1<=h.limit()&&first.getBlockPos().isWithinDistance(second.getBlockPos(),3);}catch(IllegalArgumentException ex){return false;}
  }
  public static void born(ServerWorld w,AnimalEntity first,AnimalEntity second,Entity child){
    var cart=owner(w,first.getUuid());if(cart==null)return;var n=record(cart);if(n.getCompound("births").isEmpty())return;
    if(!new ChunkPos(child.getBlockPos()).equals(new ChunkPos(cart.getBlockPos()))||w.getEntity(child.getUuid())!=child)throw new IllegalArgumentException("Native offspring was not admitted in its original paddock chunk");
    n.getCompound("animals").putBoolean(child.getUuidAsString(),true);n.put("births",new NbtCompound());n.putInt("remaining",Math.max(0,n.getInt("remaining")-1));var receipt=new NbtCompound();receipt.putString("action","birth");receipt.putUuid("first",first.getUuid());receipt.putUuid("second",second.getUuid());receipt.putUuid("child",child.getUuid());receipt.putUuid("recipient",cart.getUuid());n.put("lastAction",receipt);var offspring=n.getCompound("offspring").copy();offspring.put(child.getUuidAsString(),receipt.copy());n.put("offspring",offspring);n.putLong("sequence",n.getLong("sequence")+1);checkpoint(w,cart,n);
    // Only a pointer follows the already-proven native birth. An interrupted
    // pointer update is repaired from the cart's native child receipt, not by spawning.
    RancherIndex.open(w).child(n.getUuid("staff").toString(),child.getUuid());
  }
}

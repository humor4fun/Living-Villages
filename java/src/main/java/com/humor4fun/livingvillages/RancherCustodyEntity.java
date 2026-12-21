package com.humor4fun.livingvillages;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.nbt.*;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;

/** A real saved entity owns the native interaction inventory and authoritative journal.
 * Its inventory is the actual PlayerInventory used by native interactions, not
 * a copy/refund description. Native hand replacement and durability therefore
 * change an inventory serialized in the same entity-region as the animals.
 */
public final class RancherCustodyEntity extends Entity {
  NbtCompound journal=new NbtCompound();
  private NbtCompound rawCargo=new NbtCompound();
  private NbtCompound rawMoving=new NbtCompound();
  private boolean movingDecoded=true;
  RancherActor actor;
  boolean validated;
  ItemStack transit=ItemStack.EMPTY,bridge=ItemStack.EMPTY;

  public RancherCustodyEntity(EntityType<? extends RancherCustodyEntity> type,World world){
    super(type,world);setNoGravity(true);setInvulnerable(true);noClip=true;
  }
  @Override protected void initDataTracker(DataTracker.Builder builder){}
  @Override public boolean damage(DamageSource source,float amount){return false;}
  @Override public boolean isAttackable(){return false;}
  @Override public boolean canHit(){return false;}
  @Override public void kill(){ /* Retirement records are retained, never destroyed by a kill command. */ }
  @Override public void tick(){ /* Fixed physical custody site; no AI, gravity or despawn. */ }

  RancherActor actor(){
    moving();
    if(!(getWorld() instanceof ServerWorld world))throw new IllegalArgumentException("Native Rancher cargo is server-owned");
    if(actor==null){
      var fresh=new RancherActor(world,getBlockPos(),UUID.nameUUIDFromBytes(("living_villages:rancher:"+getUuid()).getBytes(StandardCharsets.UTF_8)));
      if(!rawCargo.isEmpty()){
        if(rawCargo.getInt("version")!=1||!rawCargo.contains("Inventory",9))throw new IllegalArgumentException("Unsupported Rancher native inventory; raw data retained");
        var original=rawCargo.getList("Inventory",10);fresh.getInventory().readNbt(original.copy());
        if(!fresh.getInventory().writeNbt(new NbtList()).equals(original))throw new IllegalArgumentException("Rancher native inventory round-trip differs; raw components retained");
      }
      actor=fresh;
    }
    return actor;
  }
  private void moving(){
    if(movingDecoded)return;
    var slots=DefaultedList.ofSize(2,ItemStack.EMPTY);Inventories.readNbt(rawMoving,slots,getRegistryManager());var check=new NbtCompound();Inventories.writeNbt(check,slots,getRegistryManager());
    if(!rawMoving.isEmpty()&&!check.equals(rawMoving))throw new IllegalArgumentException("Native moving cargo codec differs; original opaque raw data retained");
    transit=slots.get(0);bridge=slots.get(1);movingDecoded=true;
  }
  boolean cargoEmpty(){return actor().getInventory().isEmpty()&&transit.isEmpty()&&bridge.isEmpty();}
  NbtCompound cargoNbt(){
    if(actor==null)return rawCargo.copy();
    var n=new NbtCompound();n.putInt("version",1);n.put("Inventory",actor.getInventory().writeNbt(new NbtList()));return n;
  }
  @Override protected void writeCustomDataToNbt(NbtCompound nbt){
    nbt.put("journal",journal.copy());nbt.put("nativeCargo",cargoNbt());
    if(!movingDecoded)nbt.put("nativeMoving",rawMoving.copy());
    else{var moving=DefaultedList.ofSize(2,ItemStack.EMPTY);moving.set(0,transit);moving.set(1,bridge);var raw=new NbtCompound();Inventories.writeNbt(raw,moving,getRegistryManager());nbt.put("nativeMoving",raw);}
  }
  @Override protected void readCustomDataFromNbt(NbtCompound nbt){
    journal=nbt.getCompound("journal").copy();rawCargo=nbt.getCompound("nativeCargo").copy();actor=null;
    validated=false;
    rawMoving=nbt.getCompound("nativeMoving").copy();movingDecoded=false;transit=ItemStack.EMPTY;bridge=ItemStack.EMPTY;
  }
}

package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.*;

/** Checked pointers, durable holds and lifecycle tombstones; NEVER owns or reconstructs items. */
final class RancherIndex {
  private static final Map<ServerWorld,RancherIndex> OPEN=new WeakHashMap<>();
  final Path path;
  private NbtCompound root;
  private final Map<UUID,UUID> animalOwners=new HashMap<>();
  private final Set<Long> heldChunks=new HashSet<>();
  private final Set<UUID> activeCarts=new HashSet<>();
  private boolean failed;
  RancherIndex(Path path) throws IOException {
    this.path=path;var marker=path.resolveSibling(path.getFileName()+".initialized");
    if(!Files.exists(path)){
      if(Files.exists(marker))throw new IOException("Rancher index missing; restore matching backup");
      CustodyJournal.createDirectoriesChecked(path.getParent());
      try(var ch=FileChannel.open(marker,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){ch.force(true);}
      CustodyJournal.forceDirectory(path.getParent());var empty=new NbtCompound();empty.putInt("version",2);empty.put("herds",new NbtCompound());empty.put("history",new NbtCompound());empty.put("deaths",new NbtCompound());CustodyJournal.write(path,empty);
    }else if(!Files.exists(marker))throw new IOException("Rancher index marker missing");
    root=CustodyJournal.read(path);validate(root);rebuild();
  }
  static void validate(NbtCompound root) throws IOException {
    if(!Set.of(1,2).contains(root.getInt("version"))||!root.contains("herds",10)||root.getCompound("herds").getSize()>4096||root.getCompound("history").getSize()>8192)throw new IOException("Unsupported Rancher index");
    var animals=new HashSet<String>();var carts=new HashSet<UUID>();var carriers=new HashSet<UUID>();
    for(var staff:root.getCompound("herds").getKeys()){
      try{UUID.fromString(staff);}catch(IllegalArgumentException ex){throw new IOException("Invalid Rancher identity",ex);}
      var row=root.getCompound("herds").getCompound(staff);
      if(!row.containsUuid("cart")||!row.contains("site",4)||!row.contains("animals",10)||row.getCompound("animals").getSize()>128)throw new IOException("Invalid Rancher pointer");
      if(row.contains("state")&&!Set.of("active","retired").contains(row.getString("state")))throw new IOException("Unknown Rancher lifecycle state");
      if(retired(row)){if(row.getBoolean("hold"))throw new IOException("Retired Rancher still holds native custody");continue;}
      if(!carts.add(row.getUuid("cart"))||row.containsUuid("custody")&&!carriers.add(row.getUuid("custody")))throw new IOException("Duplicate physical Rancher owner");
      for(var animal:row.getCompound("animals").getKeys()){
        try{UUID.fromString(animal);}catch(IllegalArgumentException ex){throw new IOException("Invalid livestock identity",ex);}
        if(!animals.add(animal)||root.getCompound("deaths").contains(animal))throw new IOException("Livestock assigned twice or identity was recorded dead");
      }
    }
  }
  static RancherIndex open(ServerWorld w){
    try{
      if(!OPEN.containsKey(w)){var key=w.getRegistryKey().getValue();OPEN.put(w,new RancherIndex(w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/ranchers").resolve(key.getNamespace()).resolve(key.getPath()+".nbt")));}
      var index=OPEN.get(w);if(index.failed)throw new IOException("Rancher index failed; repair/restart");return index;
    }catch(IOException ex){throw new IllegalArgumentException("Rancher index unavailable; preserve matching backups",ex);}
  }
  private static boolean retired(NbtCompound row){return row.getString("state").equals("retired");}
  NbtCompound raw(String staff){return root.getCompound("herds").getCompound(staff).copy();}
  boolean retiredBinding(String staff,UUID custody){var row=raw(staff);if(retired(row)&&row.containsUuid("custody")&&row.getUuid("custody").equals(custody))return true;var old=root.getCompound("history").getCompound(staff+"/"+custody);return retired(old)&&old.containsUuid("custody")&&old.getUuid("custody").equals(custody);}
  NbtCompound get(String staff){var row=raw(staff);return retired(row)?new NbtCompound():row;}
  UUID owner(UUID animal){return animalOwners.get(animal);}
  boolean knownDead(UUID animal){return root.getCompound("deaths").contains(animal.toString());}
  String staffOwner(UUID binding){for(var e:entries().entrySet()){var r=e.getValue();if((r.containsUuid("custody")?r.getUuid("custody"):r.getUuid("cart")).equals(binding))return e.getKey();}return null;}
  NbtCompound deathsFor(UUID binding){var out=new NbtCompound();for(var id:root.getCompound("deaths").getKeys()){var proof=root.getCompound("deaths").getCompound(id);if(proof.containsUuid("custody")&&proof.getUuid("custody").equals(binding))out.put(id,proof.copy());}return out;}
  boolean held(BlockPos at){return heldChunks.contains(new ChunkPos(at).toLong());}
  boolean cartClaimed(UUID cart){return activeCarts.contains(cart);}
  private void rebuild(){animalOwners.clear();heldChunks.clear();activeCarts.clear();for(var row:entries().values()){
    activeCarts.add(row.getUuid("cart"));
    if(row.getBoolean("hold"))heldChunks.add(new ChunkPos(BlockPos.fromLong(row.getLong("site"))).toLong());
    for(var id:row.getCompound("animals").getKeys())animalOwners.put(UUID.fromString(id),row.containsUuid("custody")?row.getUuid("custody"):row.getUuid("cart"));
  }}
  Map<String,NbtCompound> entries(){var out=new TreeMap<String,NbtCompound>();for(var id:root.getCompound("herds").getKeys()){var row=get(id);if(!row.isEmpty())out.put(id,row);}return Collections.unmodifiableMap(out);}
  private NbtCompound active(String staff,UUID custody){var row=get(staff);if(row.isEmpty()||!row.containsUuid("custody")||!row.getUuid("custody").equals(custody))throw new IllegalArgumentException("Original Rancher custody identity differs");return row;}
  void register(String staff,UUID cart,long site,Collection<String> animals){
    var old=get(staff);if(!old.isEmpty()){
      var ids=new HashSet<>(old.getCompound("animals").getKeys());if(!old.getUuid("cart").equals(cart)||old.getLong("site")!=site||!ids.equals(new HashSet<>(animals)))throw new IllegalArgumentException("Retire the original settled herd before reauthorization");return;
    }
    var row=new NbtCompound();row.putUuid("cart",cart);row.putLong("site",site);row.putString("state","active");var ids=new NbtCompound();for(var id:animals)ids.putBoolean(id,true);row.put("animals",ids);
    var next=root.copy();var prior=raw(staff);if(!prior.isEmpty())archive(next,staff,prior);next.getCompound("herds").put(staff,row);write(next);
  }
  void bindCarrier(String staff,UUID cart,UUID custody){
    var row=get(staff);if(row.isEmpty()||!row.getUuid("cart").equals(cart)||row.containsUuid("custody")&&!row.getUuid("custody").equals(custody))throw new IllegalArgumentException("Original Rancher carrier binding differs");
    if(row.containsUuid("custody"))return;row.putUuid("custody",custody);
    var next=root.copy();next.getCompound("herds").put(staff,row);
    // A v1 AFTER_DEATH receipt used the original cart as authority. Preserve
    // that proof while binding its pointer to the explicitly adopted holder.
    var deaths=next.getCompound("deaths").copy();for(var id:deaths.getKeys()){
      var proof=deaths.getCompound(id);if(proof.containsUuid("custody")&&proof.getUuid("custody").equals(cart)){proof.putUuid("legacyAuthority",cart);proof.putUuid("custody",custody);}
    }next.put("deaths",deaths);write(next);
  }
  void hold(String staff,UUID custody,boolean held){var row=active(staff,custody);if(row.getBoolean("hold")==held)return;row.putBoolean("hold",held);put(staff,row);}
  void staffDied(String staff,UUID custody){var row=active(staff,custody);if(row.getBoolean("staffDead"))return;row.putBoolean("staffDead",true);put(staff,row);}
  void child(String staff,UUID id){var row=get(staff);if(row.isEmpty())throw new IllegalArgumentException("Missing original herd registration");if(row.getCompound("animals").contains(id.toString()))return;row.getCompound("animals").putBoolean(id.toString(),true);put(staff,row);}
  void dead(String staff,UUID custody,UUID id,NbtCompound proof){
    var row=get(staff);if(row.isEmpty()||!(row.containsUuid("custody")?row.getUuid("custody"):row.getUuid("cart")).equals(custody))throw new IllegalArgumentException("Original death authority differs");
    if(!row.getCompound("animals").contains(id.toString())&&root.getCompound("deaths").getCompound(id.toString()).equals(proof))return;
    var next=root.copy();row.getCompound("animals").remove(id.toString());next.getCompound("herds").put(staff,row);var deaths=next.getCompound("deaths").copy();deaths.put(id.toString(),proof.copy());next.put("deaths",deaths);write(next);
  }
  void recipient(String staff,UUID custody,UUID cart){var row=active(staff,custody);if(row.getUuid("cart").equals(cart))return;row.putUuid("cart",cart);put(staff,row);}
  void retire(String staff,UUID custody,long sequence){
    var old=raw(staff);if(retired(old)&&old.containsUuid("custody")&&old.getUuid("custody").equals(custody))return;
    var row=active(staff,custody);row.putString("state","retired");row.putBoolean("hold",false);row.putLong("retiredSequence",sequence);put(staff,row);
  }
  void reassign(String previous,String staff,UUID custody){
    var current=get(staff);var old=raw(previous);
    if(!current.isEmpty()&&current.containsUuid("custody")&&current.getUuid("custody").equals(custody))return;
    if(!current.isEmpty())throw new IllegalArgumentException("Replacement staff already owns a herd");
    var row=active(previous,custody);var next=root.copy();var tombstone=row.copy();tombstone.putString("state","retired");tombstone.putBoolean("hold",false);tombstone.putString("successor",staff);next.getCompound("herds").put(previous,tombstone);archive(next,previous,tombstone);
    row.remove("staffDead");
    row.putBoolean("hold",true);next.getCompound("herds").put(staff,row);write(next);
  }
  private static void archive(NbtCompound next,String staff,NbtCompound row){var history=next.getCompound("history").copy();String key=staff+"/"+(row.containsUuid("custody")?row.getUuid("custody"):row.getUuid("cart"));history.put(key,row.copy());next.put("history",history);}
  private void put(String staff,NbtCompound row){var next=root.copy();next.getCompound("herds").put(staff,row.copy());write(next);}
  private void write(NbtCompound next){
    if(failed)throw new IllegalArgumentException("Rancher index requires repair/restart");next.putInt("version",2);if(!next.contains("history",10))next.put("history",new NbtCompound());if(!next.contains("deaths",10))next.put("deaths",new NbtCompound());
    // Reject an invalid proposed transition before any durable mutation. A
    // healthy unchanged index remains usable by every other registered herd.
    try{validate(next);}catch(IOException invalid){throw new IllegalArgumentException("Checked Rancher registration rejected; original native index unchanged",invalid);}
    try{CustodyJournal.write(path,next);if(!CustodyJournal.read(path).equals(next))throw new IOException("Rancher index readback differs");root=next;rebuild();}
    catch(IOException ex){failed=true;throw new IllegalArgumentException("Checked Rancher registration failed; preserve native data",ex);}
  }
  static void forget(ServerWorld w){OPEN.remove(w);}
}

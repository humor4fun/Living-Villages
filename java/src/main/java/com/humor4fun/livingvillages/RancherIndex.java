package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;

/** Checked pointers only; native supplies, animals and action receipts live in entity regions. */
final class RancherIndex {
  private static final Map<ServerWorld,RancherIndex> OPEN = new WeakHashMap<>();
  final Path path;
  private NbtCompound root;
  private final Map<UUID,UUID> animalOwners=new HashMap<>();
  private boolean failed;
  RancherIndex(Path path) throws IOException {
    this.path=path;var marker=path.resolveSibling(path.getFileName()+".initialized");
    if(!Files.exists(path)) {
      if(Files.exists(marker))throw new IOException("Rancher index missing; restore matching backup");
      CustodyJournal.createDirectoriesChecked(path.getParent());
      try(var ch=FileChannel.open(marker,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){ch.force(true);}
      CustodyJournal.forceDirectory(path.getParent());
      var empty=new NbtCompound();empty.putInt("version",1);empty.put("herds",new NbtCompound());CustodyJournal.write(path,empty);
    } else if(!Files.exists(marker))throw new IOException("Rancher index marker missing");
    root=CustodyJournal.read(path);validate(root);rebuild();
  }
  static void validate(NbtCompound root) throws IOException {
    if(root.getInt("version")!=1||!root.contains("herds",10)||root.getCompound("herds").getSize()>4096)throw new IOException("Unsupported Rancher index");
    var animals=new HashSet<String>();var carts=new HashSet<UUID>();
    for(var id:root.getCompound("herds").getKeys()) {
      try{UUID.fromString(id);}catch(IllegalArgumentException ex){throw new IOException("Invalid Rancher identity",ex);}
      var row=root.getCompound("herds").getCompound(id);
      if(!row.containsUuid("cart")||!row.contains("site",4)||!row.contains("animals",10)||!carts.add(row.getUuid("cart")))throw new IOException("Invalid Rancher pointer");
      for(var animal:row.getCompound("animals").getKeys()) {
        try{UUID.fromString(animal);}catch(IllegalArgumentException ex){throw new IOException("Invalid livestock identity",ex);}
        if(!animals.add(animal))throw new IOException("Livestock assigned twice");
      }
    }
  }
  static RancherIndex open(ServerWorld w) {
    try {
      if(!OPEN.containsKey(w)) {
        var key=w.getRegistryKey().getValue();
        OPEN.put(w,new RancherIndex(w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/ranchers").resolve(key.getNamespace()).resolve(key.getPath()+".nbt")));
      }
      var index=OPEN.get(w);if(index.failed)throw new IOException("Rancher index failed; repair/restart");return index;
    }catch(IOException ex){throw new IllegalArgumentException("Rancher index unavailable; preserve matching backups",ex);}
  }
  NbtCompound get(String staff){return root.getCompound("herds").getCompound(staff).copy();}
  UUID owner(UUID animal){return animalOwners.get(animal);}
  private void rebuild(){animalOwners.clear();for(var staff:root.getCompound("herds").getKeys()){var row=root.getCompound("herds").getCompound(staff);for(var animal:row.getCompound("animals").getKeys())animalOwners.put(UUID.fromString(animal),row.getUuid("cart"));}}
  Map<String,NbtCompound> entries(){var out=new TreeMap<String,NbtCompound>();for(var id:root.getCompound("herds").getKeys())out.put(id,get(id));return Collections.unmodifiableMap(out);}
  void register(String staff,UUID cart,long site,Collection<String> animals) {
    var row=new NbtCompound();row.putUuid("cart",cart);row.putLong("site",site);var ids=new NbtCompound();for(var id:animals)ids.putBoolean(id,true);row.put("animals",ids);
    var old=get(staff);if(!old.isEmpty()&&!old.equals(row))throw new IllegalArgumentException("Restore the original Rancher herd and cart; registration is pinned");
    if(old.equals(row))return;
    var next=root.copy();next.getCompound("herds").put(staff,row);write(next);
  }
  void child(String staff,UUID id) {
    var next=root.copy();var row=next.getCompound("herds").getCompound(staff);if(row.isEmpty())throw new IllegalArgumentException("Missing original herd registration");row.getCompound("animals").putBoolean(id.toString(),true);write(next);
  }
  private void write(NbtCompound next) {
    if(failed)throw new IllegalArgumentException("Rancher index requires repair/restart");
    try{validate(next);CustodyJournal.write(path,next);if(!CustodyJournal.read(path).equals(next))throw new IOException("Rancher index readback differs");root=next;rebuild();}
    catch(IOException ex){failed=true;throw new IllegalArgumentException("Checked Rancher registration failed; preserve native data",ex);}
  }
  static void forget(ServerWorld w){OPEN.remove(w);}
}

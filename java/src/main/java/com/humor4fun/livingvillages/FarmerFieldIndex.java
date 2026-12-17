package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;

/** Checked native pointers only. Items/progress belong exclusively to the field chunk.
 * The index prevents stale or missing entity NBT from falling back to ambient farming.
 */
final class FarmerFieldIndex {
  private static final Map<ServerWorld,FarmerFieldIndex> OPEN=new WeakHashMap<>();
  private final Path path;
  private NbtCompound root;
  private boolean failed;
  FarmerFieldIndex(Path path) throws IOException {
    this.path=path;var marker=path.resolveSibling(path.getFileName()+".initialized");
    if(!Files.exists(path)){
      if(Files.exists(marker))throw new IOException("Field index missing; restore matching native index and chunks");
      CustodyJournal.createDirectoriesChecked(path.getParent());
      try(var ch=FileChannel.open(marker,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){ch.force(true);}
      CustodyJournal.forceDirectory(path.getParent());
      var empty=new NbtCompound();empty.putInt("version",1);empty.put("fields",new NbtCompound());CustodyJournal.write(path,empty);
    }else if(!Files.exists(marker))throw new IOException("Field index marker missing; preserve native data");
    root=CustodyJournal.read(path);validate(root);
  }
  static void validate(NbtCompound root) throws IOException {
    if(root.getInt("version")!=1||!root.contains("fields",10)||root.getCompound("fields").getSize()>4096)throw new IOException("Unsupported field index");
    for(var id:root.getCompound("fields").getKeys()){
      try{UUID.fromString(id);}catch(IllegalArgumentException ex){throw new IOException("Invalid field owner",ex);}
      if(!root.getCompound("fields").contains(id,4))throw new IOException("Invalid native field pointer");
    }
  }
  static FarmerFieldIndex open(ServerWorld w) {
    try{
      if(!OPEN.containsKey(w)){
        var d=w.getRegistryKey().getValue();var path=w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/farmer-fields").resolve(d.getNamespace()).resolve(d.getPath()+".nbt");
        OPEN.put(w,new FarmerFieldIndex(path));
      }
      var index=OPEN.get(w);if(index.failed)throw new IOException("Field index failed; repair storage and restart");return index;
    }catch(IOException ex){throw new IllegalArgumentException("Native field index unavailable; preserve matching index and chunks",ex);}
  }
  Long site(String owner){return root.getCompound("fields").contains(owner,4)?root.getCompound("fields").getLong(owner):null;}
  Map<String,Long> entries(){var out=new TreeMap<String,Long>();for(var id:root.getCompound("fields").getKeys())out.put(id,root.getCompound("fields").getLong(id));return Collections.unmodifiableMap(out);}
  void register(String owner,long site) {
    if(failed)throw new IllegalArgumentException("Native field index requires repair/restart");
    var old=site(owner);if(old!=null){if(old!=site)throw new IllegalArgumentException("This Farmer already owns a pinned field; restore its original site");return;}
    if(root.getCompound("fields").getSize()>=4096)throw new IllegalArgumentException("Native field index capacity reached; preserve existing custody");
    var next=root.copy();next.getCompound("fields").putLong(owner,site);
    try{validate(next);CustodyJournal.write(path,next);if(!CustodyJournal.read(path).equals(next))throw new IOException("Field index readback differs");root=next;}
    catch(IOException ex){failed=true;throw new IllegalArgumentException("Checked field registration failed; preserve index and chunks",ex);}
  }
  static void forget(ServerWorld w){OPEN.remove(w);} // Restart test uses a NEW checked reader.
}

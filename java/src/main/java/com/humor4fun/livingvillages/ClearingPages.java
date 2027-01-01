package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Checked immutable NBT pages. The six-level index covers every nonnegative Java array index. */
final class ClearingPages {
  private final Path directory;
  private final CustodyJournal.IOHook hook;
  ClearingPages(Path journal, CustodyJournal.IOHook hook) {
    directory=journal.resolveSibling(journal.getFileName()+".pages");this.hook=hook;
  }
  private static String hash(Path path) throws IOException {
    try {
      var digest=MessageDigest.getInstance("SHA-256");
      try(var input=Files.newInputStream(path)){byte[] buffer=new byte[65536];int n;while((n=input.read(buffer))!=-1)digest.update(buffer,0,n);}
      return HexFormat.of().formatHex(digest.digest());
    }catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
  }
  private Path file(String hash) throws IOException {
    if(!hash.matches("[0-9a-f]{64}"))throw new IOException("Invalid clearing page identity");
    return directory.resolve(hash.substring(0,2)).resolve(hash+".nbt");
  }
  String put(NbtCompound value) throws IOException {
    CustodyJournal.createDirectoriesChecked(directory);
    var pending=directory.resolve("new-"+UUID.randomUUID()+".nbt");
    CustodyJournal.write(pending,value,(name,after)->hook.boundary("page-"+name,after));
    String digest=hash(pending);var target=file(digest);CustodyJournal.createDirectoriesChecked(target.getParent());
    hook.boundary("page-publish",false);
    if(Files.exists(target)) {
      if(!read(digest).equals(value))throw new IOException("Immutable clearing page differs");
      Files.delete(pending);
    }else Files.move(pending,target,StandardCopyOption.ATOMIC_MOVE);
    CustodyJournal.forceDirectory(directory);CustodyJournal.forceDirectory(target.getParent());
    hook.boundary("page-publish",true);
    if(!read(digest).equals(value))throw new IOException("Published clearing page readback differs");
    return digest;
  }
  NbtCompound read(String digest) throws IOException {
    var target=file(digest);
    if(!hash(target).equals(digest))throw new IOException("Clearing page bytes changed");
    var result=CustodyJournal.read(target);
    if(!hash(target).equals(digest))throw new IOException("Clearing page changed during read");
    return result;
  }
  /** Native opaque records are compressed into 64 KiB byte pages, not one 16 MiB WAL value. */
  String putOperation(String id,NbtCompound value) throws IOException {
    var chunks=new NbtList();
    class Sink extends java.io.OutputStream {
      final byte[] bytes=new byte[65536];int count;long total;boolean closed;
      void page() throws IOException {if(count==0)return;var n=new NbtCompound();n.putString("id",id);if(value.containsUuid("order"))n.putUuid("order",value.getUuid("order"));n.putInt("index",chunks.size());n.putByteArray("bytes",Arrays.copyOf(bytes,count));chunks.add(NbtString.of(put(n)));total+=count;count=0;}
      @Override public void write(int b)throws IOException{bytes[count++]=(byte)b;if(count==bytes.length)page();}
      @Override public void write(byte[] b,int offset,int length)throws IOException{while(length>0){int n=Math.min(length,bytes.length-count);System.arraycopy(b,offset,bytes,count,n);offset+=n;length-=n;count+=n;if(count==bytes.length)page();}}
      @Override public void close()throws IOException{if(!closed){page();closed=true;}}
    }
    var sink=new Sink();NbtIo.writeCompressed(value,sink);sink.close();
    var manifest=new NbtCompound();manifest.putInt("format",2);manifest.putString("id",id);if(value.containsUuid("order"))manifest.putUuid("order",value.getUuid("order"));manifest.putLong("bytes",sink.total);manifest.put("chunks",chunks);return put(manifest);
  }
  NbtCompound operation(String digest) throws IOException {
    var manifest=read(digest);if(manifest.getInt("format")!=2)return manifest;
    var chunks=manifest.getList("chunks",8);String id=manifest.getString("id");
    class Source extends java.io.InputStream {
      java.io.ByteArrayInputStream current=new java.io.ByteArrayInputStream(new byte[0]);int index;long total;
      boolean next()throws IOException {
        while(current.available()==0&&index<chunks.size()){
          var page=ClearingPages.this.read(chunks.getString(index));if(!page.getString("id").equals(id)||page.getInt("index")!=index)throw new IOException("Opaque native byte page identity differs");
          var bytes=page.getByteArray("bytes");if(bytes.length==0||bytes.length>65536)throw new IOException("Invalid bounded native byte page");current=new java.io.ByteArrayInputStream(bytes);total+=bytes.length;index++;
        }
        if(current.available()==0&&total!=manifest.getLong("bytes"))throw new IOException("Opaque native record length differs");return current.available()>0;
      }
      @Override public int read()throws IOException{return next()?current.read():-1;}
      @Override public int read(byte[] b,int offset,int length)throws IOException{return length==0?0:next()?current.read(b,offset,length):-1;}
    }
    try(var input=new Source()) {var result=NbtIo.readCompressed(input,NbtSizeTracker.ofUnlimitedBytes());if(input.index!=chunks.size()||input.total!=manifest.getLong("bytes"))throw new IOException("Opaque native stream did not consume its exact page closure");return result;}
  }
  List<String> operationRefs(String digest) throws IOException {
    var manifest=read(digest);var refs=new ArrayList<String>();if(manifest.getInt("format")==2)for(var hash:manifest.getList("chunks",8))refs.add(hash.asString());refs.add(digest);return refs;
  }
  String get(String root,int index) throws IOException {
    if(index<0)throw new IOException("Negative clearing page index");
    String current=root;
    for(int depth=5;depth>=0;depth--) {
      if(current.isEmpty())return "";
      var node=read(current);if(node.getInt("depth")!=depth)throw new IOException("Invalid clearing page index level");
      current=node.getCompound("children").getString(Integer.toString((int)(((long)index>>>(depth*6))&63)));
    }
    return current;
  }
  String set(String root,int index,String value,UUID order) throws IOException {
    if(index<0)throw new IOException("Negative clearing page index");
    return set(root,index,value,5,order);
  }
  private String set(String root,int index,String value,int depth,UUID order) throws IOException {
    var node=root.isEmpty()?new NbtCompound():read(root);var children=node.getCompound("children").copy();
    String key=Integer.toString((int)(((long)index>>>(depth*6))&63));
    children.putString(key,depth==0?value:set(children.getString(key),index,value,depth-1,order));
    node.putUuid("order",order);node.putInt("depth",depth);node.put("children",children);return put(node);
  }
  List<String> indexPath(String root,int index) throws IOException {
    var result=new ArrayList<String>();String current=root;
    for(int depth=5;depth>=0&&!current.isEmpty();depth--){result.add(current);var node=read(current);current=node.getCompound("children").getString(Integer.toString((int)(((long)index>>>(depth*6))&63)));}
    return result;
  }
  void forgetSurvey(String digest,UUID owner) throws IOException {
    if(Files.exists(file(digest))) {
      var page=read(digest);if(!page.containsUuid("order")||!page.getUuid("order").equals(owner))throw new IOException("GC page belongs to a different native order");
    }
    forget(digest);
  }
  void forget(String digest) throws IOException { if(!digest.isEmpty()){var target=file(digest);Files.deleteIfExists(target);CustodyJournal.forceDirectory(target.getParent());} }
  Path terminal(UUID order) { return directory.resolve("finished").resolve(order.toString().substring(0,2)).resolve(order+".nbt"); }
  NbtCompound terminalReceipt(UUID order) throws IOException {
    var target=terminal(order);if(!Files.exists(target))return new NbtCompound();
    var n=CustodyJournal.read(target);
    if(n.getInt("version")!=1||!n.containsUuid("order")||!n.getUuid("order").equals(order)||!Set.of("clear","cancelled").contains(n.getString("state")))throw new IOException("Unsupported terminal clearing receipt");
    return n;
  }
  void finish(UUID order,NbtCompound receipt) throws IOException {
    var target=terminal(order);CustodyJournal.createDirectoriesChecked(target.getParent());
    if(Files.exists(target)){if(!terminalReceipt(order).equals(receipt))throw new IOException("Terminal clearing receipt differs");return;}
    CustodyJournal.write(target,receipt,(name,after)->hook.boundary("terminal-"+name,after));
  }
}

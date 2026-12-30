package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.inventory.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.chunk.PalettedContainer;

/**
 * A field journal lives WITH its single physical store and field in one chunk.
 * Debit + receipt use that chunk's native atomic save. Output is serialized in
 * private NBT, forced and read back before publishing to the public inventory.
 * No worker/entity JSON, reconstructive item codec, or cross-chunk compensation.
 */
final class FarmerFieldCustody {
  static final String ID = "living_villages:farmer_fields";
  static final AttachmentType<NbtCompound> FIELDS = AttachmentRegistry.createPersistent(Identifier.of(ID), NbtCompound.CODEC);
  private static final Set<ServerWorld> FAILED = Collections.newSetFromMap(new WeakHashMap<>());
  static void initialize() {}
  static void validatePlan(NbtCompound e){var p=com.google.gson.JsonParser.parseString(e.getString("plan")).getAsJsonObject();if(p.has("kind")&&p.get("kind").getAsString().equals("garden"))GardenPlan.validate(p);else FarmerPlan.validate(p);}
  static NbtCompound fields(ServerWorld w, BlockPos site) {
    if (!w.isChunkLoaded(site)) throw new IllegalArgumentException("Load the whole field and its original store");
    var all = ((AttachmentTarget)w.getWorldChunk(site)).getAttached(FIELDS);
    if(all==null)return new NbtCompound();
    if(all.getSize()>64)throw new IllegalArgumentException("Unsupported field journal capacity; preserve chunk");
    for(var owner:all.getKeys()){
      var entry=all.getCompound(owner);
      if(!all.contains(owner,10)||entry.getInt("version")!=1||!entry.contains("site",4)||!entry.contains("store",4)||!entry.containsUuid("identity")||!entry.contains("plan",8))throw new IllegalArgumentException("Unsupported field journal; preserve raw chunk");
      validatePlan(entry);
      if(entry.contains("pending")){
        var pending=entry.getCompound("pending");var next=pending.getCompound("next");
        if(!entry.contains("pending",10)||!pending.contains("outputs",9)||pending.getList("outputs",10).size()>27||!pending.contains("slots",9)||pending.getList("slots",10).size()>27||!pending.contains("at",4)||!pending.contains("expected",10)||!pending.getCompound("expected").contains("Name",8)||!pending.contains("after",10)||!pending.getCompound("after").contains("Name",8)||next.contains("pending")||next.getInt("version")!=1||next.getLong("site")!=entry.getLong("site")||next.getLong("store")!=entry.getLong("store")||!next.containsUuid("identity")||!next.getUuid("identity").equals(entry.getUuid("identity")))throw new IllegalArgumentException("Unsupported pending field custody; preserve raw chunk");
        validatePlan(next);
        var slots=new HashSet<Integer>();for(var raw:pending.getList("slots",10)){var slot=(NbtCompound)raw;if(!slot.contains("slot",3)||slot.getInt("slot")<0||slot.getInt("slot")>=27||!slots.add(slot.getInt("slot")))throw new IllegalArgumentException("Unsupported field slot receipt");}
      }
    }
    return all.copy();
  }
  static NbtCompound get(ServerWorld w, BlockPos site, String owner) {
    return fields(w,site).getCompound(owner).copy();
  }
  static void live(ServerWorld w, BlockPos site, String owner, NbtCompound entry) {
    var all=fields(w,site); all.put(owner,entry.copy());
    ((AttachmentTarget)w.getWorldChunk(site)).setAttached(FIELDS,all);
    w.getWorldChunk(site).setNeedsSaving(true);
  }
  static void check(ServerWorld w) {
    if (!w.getServer().isOnThread() || FAILED.contains(w))
      throw new IllegalArgumentException("Field custody paused after storage failure; preserve chunks and restart after repair");
  }
  static void save(ServerWorld w, BlockPos site, String owner, NbtCompound entry) {
    check(w);try{if(!entry.contains("clerkTown")){String town=ClerkSources.ownerTown(w,owner);if(!town.equals(ClerkSources.UNATTRIBUTED))entry.putString("clerkTown",town);}}catch(RuntimeException ignored){}live(w,site,owner,entry);
    try { NativeStoreCustody.persist(w,site); }
    catch (IOException ex) { FAILED.add(w); throw new IllegalArgumentException("Checked field save failed; native custody retained",ex); }
    ClerkSources.field(w,owner,entry);
  }
  static Inventory store(ServerWorld w, NbtCompound e) {
    var at=BlockPos.fromLong(e.getLong("store"));
    if (!w.isChunkLoaded(at)) throw new IllegalArgumentException("Load original field store");
    var be=w.getBlockEntity(at);
    if (!(be instanceof BarrelBlockEntity || be instanceof ChestBlockEntity) || !(be instanceof Inventory inv) || inv.size()!=27)
      throw new IllegalArgumentException("Restore the original single field chest/barrel");
    // Double chests are deliberately excluded: one native physical participant.
    if (NativeInventories.at(w,at)==null || NativeInventories.at(w,at).size()!=27)
      throw new IllegalArgumentException("Separate the field chest from adjacent chest halves");
    var identity=((AttachmentTarget)be).getAttached(NativeStoreCustody.IDENTITY);
    if (identity==null || !identity.containsUuid("id") || !identity.getUuid("id").equals(e.getUuid("identity")))
      throw new IllegalArgumentException("Field store replaced; retain pending native custody and restore original");
    return inv;
  }
  static NbtCompound create(ServerWorld w, BlockPos site, BlockPos at) {
    check(w);
    if (!new ChunkPos(site).equals(new ChunkPos(at))) throw new IllegalArgumentException("Field store must share the plot's chunk");
    var be=w.getBlockEntity(at);
    if (!(be instanceof BarrelBlockEntity || be instanceof ChestBlockEntity)) throw new IllegalArgumentException("Link a single chest/barrel beside this field");
    var target=(AttachmentTarget)be;
    var identity=target.getAttached(NativeStoreCustody.IDENTITY);
    if(identity==null){identity=new NbtCompound();identity.putUuid("id",UUID.randomUUID());target.setAttached(NativeStoreCustody.IDENTITY,identity);}
    var entry=new NbtCompound();entry.putInt("version",1);entry.putLong("site",site.asLong());entry.putLong("store",at.asLong());entry.putUuid("identity",identity.getUuid("id"));
    store(w,entry);
    return entry;
  }
  static boolean protectedAt(ServerWorld w, BlockPos at, String except) {
    if(!w.isChunkLoaded(at))return false;
    var all=fields(w,at);
    for(var owner:all.getKeys())if(!owner.equals(except)) {
      var e=all.getCompound(owner);var site=BlockPos.fromLong(e.getLong("site"));
      if(Math.abs(at.getX()-site.getX())<=2&&Math.abs(at.getZ()-site.getZ())<=2&&at.getY()>=site.getY()-12&&at.getY()<=site.getY()+3)return true;
    }return false;
  }
  static ItemStack stack(ServerWorld w, NbtCompound raw) {
    var item=ItemStack.fromNbt(w.getRegistryManager(),raw).orElseThrow(()->new IllegalArgumentException("Invalid native field payload"));
    if(item.isEmpty()||!item.encode(w.getRegistryManager()).equals(raw))throw new IllegalArgumentException("Unsupported field payload; preserve journal");
    return item;
  }
  /** Plan on native copies; never expose output before checking all capacity. */
  static SimpleInventory copy(Inventory inv) {
    var copy=new SimpleInventory(inv.size());for(int n=0;n<inv.size();n++)copy.setStack(n,inv.getStack(n).copy());return copy;
  }
  /** Logical plan contains only free physical slots; reserved faction deltas
   * remain byte-for-byte in the full private chunk image and are never spent.
   */
  record Available(SimpleInventory inventory, List<Integer> indexes, SimpleInventory baseline) {
    SimpleInventory physical() {
      var result=copy(baseline);
      for(int n=0;n<indexes.size();n++)result.setStack(indexes.get(n),inventory.getStack(n).copy());
      return result;
    }
  }
  static Available available(Inventory actual) {
    var indexes=new ArrayList<Integer>();
    for(int n=0;n<actual.size();n++)if(!FactionCustody.reserved(actual,n))indexes.add(n);
    var plan=new SimpleInventory(indexes.size());
    for(int n=0;n<indexes.size();n++)plan.setStack(n,actual.getStack(indexes.get(n)).copy());
    return new Available(plan,List.copyOf(indexes),copy(actual));
  }
  static void begin(ServerWorld w, BlockPos site, String owner, NbtCompound entry,
      BlockPos at, BlockState expectedBlock, BlockState after, SimpleInventory before, SimpleInventory planned, boolean harvest, NbtCompound next,
      CustodyJournal.IOHook hook) throws IOException {
    check(w);
    if(!get(w,site,owner).equals(entry))throw new IOException("Stale field operation; canonical chunk journal wins");
    if(entry.contains("pending"))throw new IllegalArgumentException("Finish pending field custody first");
    if(!new ChunkPos(site).equals(new ChunkPos(at)))throw new IllegalArgumentException("Field operation crossed its pinned chunk");
    var inv=store(w,entry);
    if(w.getBlockState(at)!=expectedBlock||w.getBlockEntity(at)!=null)throw new IllegalArgumentException("Field changed before debit; player edit preserved");
    if(before.size()!=inv.size()||planned.size()!=inv.size())throw new IllegalArgumentException("Field inventory size changed");
    for(int n=0;n<inv.size();n++)if(!ItemStack.areEqual(before.getStack(n),inv.getStack(n)))throw new IllegalArgumentException("Field inventory changed before debit; exact native items preserved");
    var pending=new NbtCompound();var outputs=new NbtList();var slots=new NbtList();
    for(int n=0;n<inv.size();n++)if(!ItemStack.areEqual(inv.getStack(n),planned.getStack(n))){
      if(FactionCustody.reserved(inv,n))throw new IllegalArgumentException("Field slot has pending faction custody; other slots remain usable");
      var slot=new NbtCompound();slot.putInt("slot",n);slots.add(slot);
      if(!planned.getStack(n).isEmpty())outputs.add(planned.getStack(n).encode(w.getRegistryManager()));
    }
    pending.put("outputs",outputs);pending.put("slots",slots);pending.putLong("at",at.asLong());
    pending.put("expected",NbtHelper.fromBlockState(harvest?Blocks.AIR.getDefaultState():w.getBlockState(at)));
    pending.put("after",NbtHelper.fromBlockState(after));var reportNext=next.copy();var staged=entry.copy();
    // Optional report identity never controls native custody or its input recipe.
    try{long serial=Math.addExact(entry.getLong("clerkOrdinal"),1);staged.putLong("clerkOrdinal",serial);staged.putBoolean("clerkCommitted",false);reportNext.putLong("clerkOrdinal",serial);reportNext.putBoolean("clerkCommitted",true);}catch(RuntimeException ignored){}
    pending.put("next",reportNext);
    staged.put("pending",pending);
    // One synchronous live debit+receipt. If any later IO fails no output has
    // become public. This native chunk remains the owner of exact leftovers.
    live(w,site,owner,staged);
    for(var s:slots)inv.setStack(((NbtCompound)s).getInt("slot"),ItemStack.EMPTY);
    inv.markDirty();
    if(harvest&&!w.setBlockState(at,Blocks.AIR.getDefaultState(),Block.NOTIFY_ALL))
      throw new IOException("Field harvest resisted mutation; preserve staged journal");
    var proof=NativeStoreCustody.persist(w,site,hook);
    if(!proof.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ID).getCompound(owner).equals(staged))throw new IOException("Field debit receipt missing");
    ClerkSources.field(w,owner,staged);
    recover(w,site,owner,staged,hook);
  }
  static void recover(ServerWorld w, BlockPos site, String owner, NbtCompound entry, CustodyJournal.IOHook hook) throws IOException {
    check(w);if(!get(w,site,owner).equals(entry))throw new IllegalArgumentException("Stale field recovery; canonical native journal prevents replay");if(!entry.contains("pending")){ClerkSources.field(w,owner,entry);return;}
    var p=entry.getCompound("pending");var inv=store(w,entry);var at=BlockPos.fromLong(p.getLong("at"));
    if(!new ChunkPos(site).equals(new ChunkPos(at)))throw new IOException("Invalid field receipt chunk");
    var lookup=w.getRegistryManager().getWrapperOrThrow(net.minecraft.registry.RegistryKeys.BLOCK);
    var expected=NbtHelper.toBlockState(lookup,p.getCompound("expected"));
    var after=NbtHelper.toBlockState(lookup,p.getCompound("after"));
    if(w.getBlockState(at)!=expected || w.getBlockEntity(at)!=null)throw new IllegalArgumentException("Field changed during custody; preserve player edits and pending output");
    // Prove the current debit before any native credit, also on restart.
    NativeStoreCustody.persist(w,site,hook);
    var available=available(inv);
    for(var raw:p.getList("outputs",10))if(!NativeInventories.add(available.inventory(),List.of(stack(w,(NbtCompound)raw))))throw new IllegalArgumentException("Field output full; exact native harvest remains in chunk custody");
    var planned=available.physical();
    var snapshot=ChunkSerializer.serialize(w,w.getWorldChunk(site));
    var storeAt=BlockPos.fromLong(entry.getLong("store"));NbtCompound physical=null;
    for(var raw:snapshot.getList("block_entities",10)) {var n=(NbtCompound)raw;if(n.getInt("x")==storeAt.getX()&&n.getInt("y")==storeAt.getY()&&n.getInt("z")==storeAt.getZ())physical=n;}
    if(physical==null||physical.contains("LootTable"))throw new IOException("Unsupported field store snapshot");
    var items=new NbtList();for(int n=0;n<planned.size();n++)if(!planned.getStack(n).isEmpty()){var item=(NbtCompound)planned.getStack(n).encode(w.getRegistryManager());item.putByte("Slot",(byte)n);items.add(item);}physical.put("Items",items);
    // Edit a detached native palette. No temporary live crop/output publication.
    var section=w.getWorldChunk(at).getSection(w.getSectionIndex(at.getY())).getBlockStateContainer().copy();
    section.set(at.getX()&15,at.getY()&15,at.getZ()&15,after);
    var codec=PalettedContainer.createPalettedContainerCodec(Block.STATE_IDS,BlockState.CODEC,PalettedContainer.PaletteProvider.BLOCK_STATE,Blocks.AIR.getDefaultState());
    boolean found=false;for(var raw:snapshot.getList("sections",10)){var n=(NbtCompound)raw;if(n.getByte("Y")==Math.floorDiv(at.getY(),16)){n.put("block_states",codec.encodeStart(NbtOps.INSTANCE,section).getOrThrow());found=true;}}
    if(!found)throw new IOException("Field section absent from snapshot");
    snapshot.remove("Heightmaps"); // Derived caches are recomputed from the saved palette on load.
    var completed=p.getCompound("next").copy();completed.remove("pending");
    var attachments=snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).copy();var all=attachments.getCompound(ID).copy();all.put(owner,completed);attachments.put(ID,all);snapshot.put(AttachmentTarget.NBT_ATTACHMENT_KEY,attachments);
    var saved=NativeStoreCustody.persistSnapshot(w,site,snapshot,hook);
    if(!saved.equals(snapshot))throw new IOException("Field private credit readback differs");
    // Only proven native output may become reachable by players/third parties.
    for(int n=0;n<inv.size();n++)if(!ItemStack.areEqual(inv.getStack(n),planned.getStack(n)))inv.setStack(n,planned.getStack(n));inv.markDirty();
    w.setBlockState(at,after,Block.NOTIFY_ALL);live(w,site,owner,completed);ClerkSources.field(w,owner,completed);
  }
  static void operation(ServerWorld w, BlockPos site, String owner, NbtCompound entry,
      BlockPos at, BlockState expectedBlock, BlockState after, SimpleInventory before, SimpleInventory planned, boolean harvest, NbtCompound next) {
    try {begin(w,site,owner,entry,at,expectedBlock,after,before,planned,harvest,next,(name,post)->{});}
    catch(IOException ex){FAILED.add(w);throw new IllegalArgumentException("Field storage failure; native custody retained. Preserve chunks and repair before restart",ex);}
  }
  private FarmerFieldCustody() {}
}

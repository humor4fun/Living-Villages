package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.*;
import net.minecraft.fluid.FluidState;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.chunk.*;

/** Checked private source/flow admission and edit-aware ownership in native chunk receipts. */
public final class MoatWorld {
  static final String LEDGER_ID = "living_villages:moat_cells";
  static final AttachmentType<NbtCompound> LEDGER = AttachmentRegistry.createPersistent(
      Identifier.of(LEDGER_ID), NbtCompound.CODEC);
  private static final ThreadLocal<Integer> INTERNAL = ThreadLocal.withInitial(() -> 0);
  private static final com.mojang.serialization.Codec<PalettedContainer<BlockState>> BLOCKS =
      MoatPaletteCopy.CODEC;

  static void initialize() {}
  private static String key(BlockPos p) { return Long.toString(p.asLong()); }
  private static NbtCompound ledger(ServerWorld w, BlockPos p) {
    if (!w.isChunkLoaded(p)) throw new IllegalArgumentException("Load moat chunk at " + p.toShortString());
    return ledger(w.getWorldChunk(p));
  }
  private static NbtCompound ledger(WorldChunk chunk) {
    var n = ((AttachmentTarget)chunk).getAttached(LEDGER);
    if (n != null && (!n.contains("version",3) || n.getInt("version") != 1))
      throw new IllegalStateException("Unsupported moat chunk ownership; preserve save");
    if (n != null) return n.copy();
    n = new NbtCompound();n.putInt("version",1);return n;
  }
  private static NbtCompound cell(ServerWorld w, BlockPos p) { return ledger(w,p).getCompound("cells").getCompound(key(p)); }
  static boolean active(NbtCompound n) { return n.getBoolean("active") && n.contains("owner",8); }

  // HEAD sees even no-op writes. Equality alone cannot see player/script ABA.
  // We revoke on every external write attempt, and never prevent player edits.
  public static void externalWrite(WorldChunk chunk, BlockPos at) {
    // CHUNK_LOAD listeners can edit before the chunk publication future resolves.
    // Reacquiring it through ServerWorld here waits on this very callback.
    if (INTERNAL.get() != 0 || !(chunk.getWorld() instanceof ServerWorld)) return;
    var all = ledger(chunk);var cells = all.getCompound("cells").copy();
    var old = cells.getCompound(key(at));if (!active(old)) return;
    old.putBoolean("active",false);old.putLong("revision",Math.addExact(old.getLong("revision"),1));
    cells.put(key(at),old);all.put("cells",cells);
    ((AttachmentTarget)chunk).setAttached(LEDGER,all);
  }

  public static boolean rejectFlow(WorldAccess access, BlockPos target, Direction direction) {
    if (!(access instanceof ServerWorld w)) return false;
    var source = target.offset(direction.getOpposite());
    if (!w.isChunkLoaded(source)) return false;
    var origin = cell(w,source);if (!active(origin)) return false;
    if (!w.isChunkLoaded(target)) return true;
    var destination = cell(w,target);
    // No propagation through an exterior cell or a player edit/tombstone. A
    // player may still place/break any block; this only constrains managed fluid.
    return !active(destination) || !origin.getString("owner").equals(destination.getString("owner"));
  }

  public static boolean flowWrite(WorldAccess access, BlockPos at, BlockState state, int flags,
      BlockPos source) {
    if (!(access instanceof ServerWorld w) || !w.isChunkLoaded(source))
      return access.setBlockState(at,state,flags);
    var from=cell(w,source);var to=cell(w,at);
    if (!active(from) || !active(to) || !from.getString("owner").equals(to.getString("owner")))
      return access.setBlockState(at,state,flags);
    INTERNAL.set(INTERNAL.get()+1);
    try {
      boolean changed=access.setBlockState(at,state,flags);
      var all=ledger(w,at);var cells=all.getCompound("cells").copy();
      to.put("expected",NbtHelper.fromBlockState(state));
      to.putBoolean("flow",!state.getFluidState().isStill());
      to.putLong("revision",Math.addExact(to.getLong("revision"),1));
      cells.put(key(at),to);all.put("cells",cells);
      ((AttachmentTarget)w.getWorldChunk(at)).setAttached(LEDGER,all);
      return changed;
    } finally { INTERNAL.set(INTERNAL.get()-1); }
  }

  static void inspect(ServerWorld w, MoatClaims.Claim claim) {
    inspectForFill(w,claim,"");
  }
  private static void inspectForFill(ServerWorld w,MoatClaims.Claim claim,String owner){
    var membership=new HashSet<>(claim.cells());
    for(var at:claim.cells()) {
      if(!w.isChunkLoaded(at))throw new IllegalArgumentException("Load entire basin at "+at.toShortString());
      var existing=cell(w,at);
      if(!w.getBlockState(at).isAir()&&!(active(existing)&&existing.getString("owner").equals(owner)
          &&NbtHelper.fromBlockState(w.getBlockState(at)).equals(existing.getCompound("expected"))))
        throw new IllegalArgumentException("Clear foreign blocks or uncredited fluid at "+at.toShortString());
      // Closed native collision basin, including cells immediately underneath.
      for(var d:List.of(Direction.DOWN,Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)){
        var boundary=at.offset(d);if(membership.contains(boundary))continue;
        if(!w.isChunkLoaded(boundary))throw new IllegalArgumentException("Load basin lining at "+boundary.toShortString());
        if(!w.getBlockState(boundary).isSideSolidFullSquare(w,boundary,d.getOpposite()))
          throw new IllegalArgumentException("Repair solid basin lining at "+boundary.toShortString());
      }
    }
  }

  static List<MoatClaims.CellProblem> problems(ServerWorld w,MoatClaims.Claim claim,String owner){
    var result=new ArrayList<MoatClaims.CellProblem>();
    for(var at:claim.cells()){
      if(!w.isChunkLoaded(at)){result.add(new MoatClaims.CellProblem(at,MoatClaims.Problem.UNLOADED));continue;}
      var live=w.getBlockState(at);var n=cell(w,at);
      if(live.isAir()||active(n)&&n.getString("owner").equals(owner)&&NbtHelper.fromBlockState(live).equals(n.getCompound("expected")))continue;
      result.add(new MoatClaims.CellProblem(at,live.isOf(Blocks.WATER)||live.isOf(Blocks.LAVA)?MoatClaims.Problem.FOREIGN_FLUID:MoatClaims.Problem.BLOCKED));
    }
    return List.copyOf(result);
  }

  static Map<ChunkPos,List<BlockPos>> chunks(MoatClaims.Claim claim) {
    var result=new LinkedHashMap<ChunkPos,List<BlockPos>>();
    for(var p:claim.cells())result.computeIfAbsent(new ChunkPos(p),k->new ArrayList<>()).add(p);
    return result;
  }

  // One bounded chunk participant per step. All cells are admitted privately in
  // detached palettes and co-saved with receipts BEFORE any live fluid appears.
  static boolean apply(ServerWorld w,String id,MoatClaims.Claim claim,MoatClaims.Mode mode,
      boolean draining,CustodyJournal.IOHook hook) throws IOException {
    for(var entry:chunks(claim).entrySet()){
      var positions=entry.getValue();var anchor=positions.getFirst();
      var all=ledger(w,anchor);var receipts=all.getCompound("receipts").copy();
      String receipt=id+(draining?"/drain":"/fill");
      if(receipts.getBoolean(receipt))continue;
      if(!draining)inspectForFill(w,claim,id);
      var changes=new LinkedHashMap<BlockPos,BlockState>();
      var cells=all.getCompound("cells").copy();
      for(var at:positions){
        var old=cells.getCompound(key(at));var live=w.getBlockState(at);
        if(draining){
          if(active(old)&&old.getString("owner").equals(id)
              &&NbtHelper.fromBlockState(live).equals(old.getCompound("expected"))
              &&(live.isOf(Blocks.WATER)||live.isOf(Blocks.LAVA))){
            var before=NbtHelper.toBlockState(w.getRegistryManager().getWrapperOrThrow(net.minecraft.registry.RegistryKeys.BLOCK),old.getCompound("prior"));
            if(!before.isAir()||!NbtHelper.fromBlockState(before).equals(old.getCompound("prior")))
              throw new IOException("Unsupported original moat state; preserve native ownership record");
            changes.put(at,before);
          }
          if(old.getString("owner").equals(id)){old.putBoolean("active",false);cells.put(key(at),old);}
        }else{
          if(!live.isAir())throw new IllegalArgumentException("Basin edited; clear cell or choose dry: "+at.toShortString());
          var after=(mode==MoatClaims.Mode.WATER?Blocks.WATER:Blocks.LAVA).getDefaultState();
          var owned=new NbtCompound();owned.putString("owner",id);owned.putBoolean("active",true);
          owned.putLong("revision",0);owned.putBoolean("flow",false);
          owned.put("prior",NbtHelper.fromBlockState(live));owned.put("expected",NbtHelper.fromBlockState(after));
          cells.put(key(at),owned);changes.put(at,after);
        }
      }
      receipts.putBoolean(receipt,true);all.put("cells",cells);all.put("receipts",receipts);
      var chunk=w.getWorldChunk(anchor);
      var snapshot=ChunkSerializer.serialize(w,chunk);
      var sections=snapshot.getList("sections",10);
      var palettes=new HashMap<Integer,PalettedContainer<BlockState>>();
      for(var change:changes.entrySet()){
        var p=change.getKey();int section=ChunkSectionPos.getSectionCoord(p.getY());
        var palette=palettes.computeIfAbsent(section,y->MoatPaletteCopy.independent(chunk.getSection(chunk.getSectionIndex(p.getY())).getBlockStateContainer()));
        palette.set(p.getX()&15,p.getY()&15,p.getZ()&15,change.getValue());
      }
      for(var palette:palettes.entrySet()){
        NbtCompound section=null;
        for(var e:sections){var n=(NbtCompound)e;if(n.getByte("Y")==palette.getKey())section=n;}
        if(section==null)throw new IOException("Native serialized section missing; no public fluid admitted");
        section.put("block_states",BLOCKS.encodeStart(NbtOps.INSTANCE,palette.getValue()).getOrThrow());
      }
      snapshot.remove("Heightmaps");snapshot.putBoolean("isLightOn",false);
      var attachments=snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).copy();
      attachments.put(LEDGER_ID,all.copy());snapshot.put(AttachmentTarget.NBT_ATTACHMENT_KEY,attachments);
      var saved=NativeStoreCustody.persistSnapshot(w,anchor,snapshot,hook);
      if(!saved.equals(snapshot))throw new IOException("Moat world admission readback differs; no public fluid admitted");
      // No game tick, callback to user code or IO boundary after proof and before
      // publication. Ordinary edits subsequently revoke ownership via the mixin.
      INTERNAL.set(INTERNAL.get()+1);
      try {
        for(var change:changes.entrySet())w.setBlockState(change.getKey(),change.getValue(),Block.NOTIFY_LISTENERS);
        ((AttachmentTarget)chunk).setAttached(LEDGER,all);
      }finally{INTERNAL.set(INTERNAL.get()-1);}
      return false;
    }
    return true;
  }

  static void maintain(ServerWorld w,MoatClaims.Claim claim){
    for(var at:claim.cells())if(w.isChunkLoaded(at)&&active(cell(w,at))){
      var fluid=w.getFluidState(at);
      if(!fluid.isEmpty())w.scheduleFluidTick(at,fluid.getFluid(),fluid.getFluid().getTickRate(w));
    }
  }

  static void retire(ServerWorld w,String id,MoatClaims.Claim claim)throws IOException{
    for(var entry:chunks(claim).entrySet()){
      var anchor=entry.getValue().getFirst();var all=ledger(w,anchor);
      var cells=all.getCompound("cells").copy();var receipts=all.getCompound("receipts").copy();
      for(var at:entry.getValue())if(cells.getCompound(key(at)).getString("owner").equals(id)){
        if(active(cells.getCompound(key(at))))throw new IOException("Cannot retire active moat ownership");
        cells.remove(key(at));
      }
      receipts.remove(id+"/fill");receipts.remove(id+"/drain");
      all.put("cells",cells);all.put("receipts",receipts);
      ((AttachmentTarget)w.getWorldChunk(anchor)).setAttached(LEDGER,all);
      var snapshot=ChunkSerializer.serialize(w,w.getWorldChunk(anchor));
      if(!NativeStoreCustody.persistSnapshot(w,anchor,snapshot,(n,a)->{}).equals(snapshot))
        throw new IOException("Moat receipt cleanup proof differs; preserve terminal WAL");
    }
  }
  private MoatWorld() {}
}

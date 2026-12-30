package com.humor4fun.livingvillages;

import com.humor4fun.livingvillages.mixin.DoubleInventoryAccessor;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.entity.*;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.ChunkSerializer;

/** Vanilla chest/barrel adapter. Chunk receipts persist even after a store is broken. */
public final class NativeStoreCustody implements NativeCustody.Adapter {
  // Source plus either Storekeeper base or Baker remainder, then final admission: three receipts.
  static final int RECEIPT_LIMIT = 3 * CustodyJournal.LIMIT;
  static final String RECEIPTS_ID = "living_villages:custody_receipts";
  static final AttachmentType<NbtCompound> RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(RECEIPTS_ID), NbtCompound.CODEC);
  static final String MOAT_RECEIPTS_ID = "living_villages:moat_custody_receipts";
  static final AttachmentType<NbtCompound> MOAT_RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(MOAT_RECEIPTS_ID), NbtCompound.CODEC);
  private final AttachmentType<NbtCompound> receiptType;
  private final String receiptId;
  private BlockPos moatRecoveryStore;
  static final AttachmentType<NbtCompound> IDENTITY =
      AttachmentRegistry.createPersistent(
          Identifier.of("living_villages:custody_store"), NbtCompound.CODEC);
  private final ServerWorld world;
  private final String id;
  private final CustodyJournal journal;
  private final CustodyJournal.IOHook hook;
  private final TailorReturn.Authority playerReturn;

  public NativeStoreCustody(ServerWorld world, String id, CustodyJournal journal) {
    this(world, id, journal, (name, after) -> {});
  }

  NativeStoreCustody(
      ServerWorld world, String id, CustodyJournal journal, CustodyJournal.IOHook hook) {
    this(world, id, journal, hook, false, null);
  }

  NativeStoreCustody(ServerWorld world, String id, CustodyJournal journal,
      CustodyJournal.IOHook hook, boolean moat) {
    this(world, id, journal, hook, moat, null);
  }

  NativeStoreCustody(ServerWorld world, String id, CustodyJournal journal,
      CustodyJournal.IOHook hook, TailorReturn.Authority playerReturn) {
    this(world, id, journal, hook, false, playerReturn);
  }

  private NativeStoreCustody(ServerWorld world, String id, CustodyJournal journal,
      CustodyJournal.IOHook hook, boolean moat, TailorReturn.Authority playerReturn) {
    receiptType = moat ? MOAT_RECEIPTS : RECEIPTS;
    receiptId = moat ? MOAT_RECEIPTS_ID : RECEIPTS_ID;
    this.hook = hook;
    this.world = world;
    this.id = id;
    this.journal = journal;
    this.playerReturn = playerReturn;
  }

  public static void initialize() {
    /* Eager attachment registration before world deserialization. */
  }

  NativeStoreCustody moatRecoveryStore(BlockPos at) {
    if (receiptType != MOAT_RECEIPTS) throw new IllegalStateException("Only moat escrow can redirect recovery");
    moatRecoveryStore = at == null ? null : at.toImmutable();
    return this;
  }

  record Slot(Inventory inventory, BlockEntity entity, int index) {}

  static List<Slot> slots(ServerWorld w, BlockPos at) {
    var inventory = NativeInventories.at(w, at);
    if (inventory == null)
      throw new IllegalArgumentException("Load both original chest halves or barrel");
    List<Inventory> parts =
        inventory instanceof DoubleInventory
            ? List.of(
                ((DoubleInventoryAccessor) inventory).livingVillages$first(),
                ((DoubleInventoryAccessor) inventory).livingVillages$second())
            : List.of(inventory);
    var slots = new ArrayList<Slot>();
    for (var part : parts) {
      if (!(part instanceof ChestBlockEntity || part instanceof BarrelBlockEntity)
          || !(part instanceof BlockEntity entity)
          || !w.isChunkLoaded(entity.getPos())
          || w.getBlockEntity(entity.getPos()) != entity
          || part.size() != 27)
        throw new IllegalArgumentException(
            "Only loaded vanilla physical chest/barrel participants are supported");
      for (int n = 0; n < part.size(); n++) slots.add(new Slot(part, entity, n));
    }
    if (slots.size() != inventory.size())
      throw new IllegalArgumentException("Unsupported double chest wrapper");
    return slots;
  }

  private void noOrphans(BlockPos at) {
    var receipts = ((AttachmentTarget) world.getWorldChunk(at)).getAttached(receiptType);
    if (receipts == null) return;
    if (receipts.getSize() > RECEIPT_LIMIT)
      throw new IllegalStateException("Custody chunk receipts exceed limit; preserve metadata");
    for (var key : receipts.getKeys()) {
      int slash = key.lastIndexOf('/');
      if (slash < 1 || journal.get(key.substring(0, slash)) == null)
        throw new IllegalStateException(
            "Orphan custody receipt; restore matching journal before using store");
    }
  }

  NbtCompound address(Slot slot) {
    noOrphans(slot.entity().getPos());
    var target = (AttachmentTarget) slot.entity();
    var identity = target.getAttached(IDENTITY);
    if (identity == null) {
      identity = new NbtCompound();
      identity.putUuid("id", UUID.randomUUID());
      target.setAttached(IDENTITY, identity);
    }
    if (!identity.containsUuid("id"))
      throw new IllegalStateException("Unsupported store identity; preserve metadata");
    var result = new NbtCompound();
    result.putLong("pos", slot.entity().getPos().asLong());
    result.putInt("slot", slot.index());
    result.putUuid("store", identity.getUuid("id"));
    return result;
  }

  Slot slot(NbtCompound address) {
    NativeCustody.requireAddress(address);
    var at = BlockPos.fromLong(address.getLong("pos"));
    if (!world.isChunkLoaded(at))
      throw new IllegalArgumentException("Load original custody store at " + at.toShortString());
    var entity = world.getBlockEntity(at);
    if (!(entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
        || !(entity instanceof Inventory inventory))
      throw new IllegalArgumentException(
          "Restore original custody store; equipment missing or replaced");
    var identity = ((AttachmentTarget) entity).getAttached(IDENTITY);
    if (identity == null
        || !identity.containsUuid("id")
        || !identity.getUuid("id").equals(address.getUuid("store")))
      throw new IllegalArgumentException(
          "Custody store replaced; retained native payload awaits original store");
    return new Slot(inventory, entity, address.getInt("slot"));
  }

  static ItemStack payload(ServerWorld world, NbtCompound r) {
    BakerRecipe.validate(world, r);
    ClerkRecipe.validate(world, r);
    var raw = r.getCompound("payload");
    var stack =
        ItemStack.fromNbt(world.getRegistryManager(), raw)
            .orElseThrow(
                () -> new IllegalStateException("Invalid native custody payload; preserve WAL"));
    if (stack.isEmpty()
        || stack.getCount() > stack.getMaxCount()
        || !stack.encode(world.getRegistryManager()).equals(raw))
      throw new IllegalStateException("Unsupported native custody components/count; preserve WAL");
    return stack;
  }

  private String key(String side) {
    return id + "/" + (side.equals("source") ? "debit" : side.equals("remainder") ? "remainder" : side.equals("sortBase") ? "base" : side.equals(PantryRecovery.RETURN) ? "pantry-return" : "credit");
  }

  private NbtCompound receipts(BlockPos at) {
    if (!world.isChunkLoaded(at))
      throw new IllegalArgumentException("Load custody receipt chunk " + at.toShortString());
    var r = ((AttachmentTarget) world.getWorldChunk(at)).getAttached(receiptType);
    return r == null ? new NbtCompound() : r;
  }

  @Override
  public boolean receipt(NbtCompound r, String side) {
    var address = r.getCompound(side);
    var all = receipts(BlockPos.fromLong(address.getLong("pos")));
    if (!all.contains(key(side))) return false;
    if (!all.getCompound(key(side)).equals(address))
      throw new IllegalStateException("Custody receipt mismatch; preserve journal/chunk");
    return true;
  }

  private void receipt(NbtCompound r, String side, Slot slot) {
    var chunk = (AttachmentTarget) world.getWorldChunk(slot.entity().getPos());
    var next = receipts(slot.entity().getPos()).copy();
    next.put(key(side), r.getCompound(side).copy());
    if (next.getSize() > RECEIPT_LIMIT)
      throw new IllegalStateException("Custody receipt limit reached");
    chunk.setAttached(receiptType, next);
    slot.inventory().markDirty();
  }

  @Override
  public void debit(NbtCompound r) {
    var source = slot(r.getCompound("source"));
    if (FactionCustody.reserved(source.inventory(), source.index()))
      throw new IllegalArgumentException(
          "Source slot has pending faction custody; other slots remain usable");
    var old = source.inventory().getStack(source.index());
    var item = StorekeeperMerge.source(world, r);
    StorekeeperMerge.validate(world, this, r);
    if (!ItemStack.areEqual(old, item))
      throw new IllegalArgumentException(
          "Source components/count changed; original supplies untouched");
    if (receipts(source.entity().getPos()).getSize() >= 3 * CustodyJournal.LIMIT)
      throw new IllegalStateException("Custody receipt limit reached");
    source.inventory().setStack(source.index(), ItemStack.EMPTY);
    StorekeeperMerge.debit(this, r);
    receipt(r, "source", source);
  }

  @Override
  public boolean beforeAdmission(String operation, NbtCompound r, boolean cancel, NativeCustody.Journal writer)
      throws IOException {
    if(TailorCustodyProtocol.present(r)&&r.contains("tailorDelivery")) {
      if(playerReturn!=null)playerReturn.require(id, r, cancel);
      else TailorDelivery.arrival(world,r,cancel);
    }
    if (TailorCustodyProtocol.present(r) || HerbalRecipe.supports(r.getString("recipe"))) {
      BakerRecipe.validate(world, r); // Whole-kit recipes have no legacy stack remainder.
      return false;
    }
    return r.contains("recipe") && BakerStoreCustody.advance(world, operation, r, cancel, writer, this);
  }

  @Override
  public void own(NbtCompound r, boolean cancel) throws IOException {
    prove(r, "source");
    StorekeeperMerge.own(world, this, r, cancel);
  }

  void extractBase(NbtCompound r, Slot base) {
    if (!world.getServer().isOnThread())
      throw new IllegalStateException("Native base extraction requires server-thread ownership");
    // Capacity and all addresses validated BEFORE either mutation; vanilla slots are synchronous.
    noOrphans(base.entity().getPos());
    var next = receipts(base.entity().getPos()).copy();
    next.put(key("sortBase"), r.getCompound("sortBase").copy());
    if (next.getSize() > 3 * CustodyJournal.LIMIT)
      throw new IllegalStateException("Custody receipt limit reached");
    base.inventory().setStack(base.index(), ItemStack.EMPTY);
    ((AttachmentTarget) world.getWorldChunk(base.entity().getPos())).setAttached(RECEIPTS, next);
    base.inventory().markDirty();
  }

  @Override
  public void admit(NbtCompound r) throws IOException {
    if(TailorCustodyProtocol.present(r)&&r.contains("tailorDelivery")) {
      if(playerReturn!=null)playerReturn.require(id, r, r.getBoolean("returning"));
      else TailorDelivery.arrival(world,r,r.getBoolean("returning"));
    }
    admitStack(r, "admission", credit(r));
  }

  private ItemStack credit(NbtCompound r) {
    if(r.contains("clerk"))return ClerkRecipe.credit(world,r);
    return r.contains("recipe") ? BakerRecipe.credit(world, r) : StorekeeperMerge.cargo(world, this, r);
  }

  /** Shared private-before-proof native snapshot writer; producer selects only its exact paid item. */
  void admitStack(NbtCompound r, String side, ItemStack item) throws IOException {
    if (!world.getServer().isOnThread())
      throw new IOException("Native credit requires synchronous server-thread ownership");
    var output = slot(r.getCompound(side));
    if (FactionCustody.reserved(output.inventory(), output.index()))
      throw new IllegalArgumentException(
          "Admission slot has pending faction custody; retained stack awaits free capacity");
    if (!output.inventory().getStack(output.index()).isEmpty()
        || item.getCount() > output.inventory().getMaxCount(item))
      throw new IllegalArgumentException("Output changed or full; exact native custody retained");
    var at = output.entity().getPos();
    // Never put an unproven item in a live inventory, even temporarily. The checked
    // serializer snapshot is private; all existing block/entity/component NBT stays intact.
    var snapshot = ChunkSerializer.serialize(world, world.getWorldChunk(at));
    snapshot = creditImage(world, at, snapshot, output.index(), item,
        receiptId, key(side), r.getCompound(side));
    var saved = persistSnapshot(world, at, snapshot, hook);
    if (!saved.equals(snapshot))
      throw new IOException("Physical credit snapshot readback differs; retain private custody");
    // IO/proof hooks have all completed. No game tick, player/hopper callback or IO
    // boundary exists between durable proof and this synchronous native publication.
    output.inventory().setStack(output.index(), item);
    receipt(r, side, output);
  }

  /** Same private image builder used by checked service and clearing admissions. */
  static NbtCompound creditImage(ServerWorld world, BlockPos at, NbtCompound original,
      int slot, ItemStack item, String attachment, String key, NbtCompound proof) throws IOException {
    if (slot < 0 || slot >= 27 || item.isEmpty()) throw new IOException("Invalid private admission");
    var snapshot = original.copy();
    NbtCompound physical = null;
    for (var e : snapshot.getList("block_entities", 10)) {
      var n = (NbtCompound) e;
      if (n.getInt("x") == at.getX() && n.getInt("y") == at.getY() && n.getInt("z") == at.getZ()) {
        if (physical != null)
          throw new IOException("Duplicate physical output NBT; retain private custody");
        physical = n;
      }
    }
    if (physical == null || physical.contains("LootTable"))
      throw new IOException("Unsupported physical output snapshot; retain private custody");
    var items = physical.getList("Items", 10).copy();
    for (var e : items)
      if (((NbtCompound) e).getByte("Slot") == slot)
        throw new IOException("Output snapshot slot occupied; retain private custody");
    var encoded = (NbtCompound) item.encode(world.getRegistryManager());
    encoded.putByte("Slot", (byte) slot);
    items.add(encoded);
    physical.put("Items", items);
    var attachments = snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).copy();
    if (attachments.contains(attachment) && !attachments.contains(attachment, 10))
      throw new IOException("Unsupported native receipt namespace; preserve foreign metadata");
    var credits = attachments.getCompound(attachment).copy();
    credits.put(key, proof.copy());
    if (credits.getSize() > RECEIPT_LIMIT)
      throw new IOException("Custody receipt limit reached");
    attachments.put(attachment, credits);
    snapshot.put(AttachmentTarget.NBT_ATTACHMENT_KEY, attachments);
    return snapshot;
  }

  @Override
  public NbtCompound admission(NbtCompound r, boolean returning) throws IOException {
    if (moatRecoveryStore != null) {
      // The caller checked-saves this explicit player destination before using
      // it. This runs ONLY from owned, after any previous admission was reconciled
      // against its original chunk receipt. It never replays a committed credit.
      for (var candidate : slots(world, moatRecoveryStore)) {
        var item = payload(world, r);
        if (!FactionCustody.reserved(candidate.inventory(), candidate.index())
            && candidate.inventory().getStack(candidate.index()).isEmpty()
            && item.getCount() <= candidate.inventory().getMaxCount(item)) {
          var target = address(candidate);
          persist(world, candidate.entity().getPos()); // pin new physical incarnation
          return target;
        }
      }
      throw new IllegalArgumentException("Recovery store full; clear capacity for retained original vessels");
    }
    var original = r.getCompound(returning ? "source" : "destination");
    var pinned = slot(original);
    var item = credit(r);
    // Stay in the originally pinned physical half; do not redirect into a replacement half.
    for (int i = 0; i < pinned.inventory().size(); i++)
      if (!FactionCustody.reserved(pinned.inventory(), i)
          && pinned.inventory().getStack(i).isEmpty()
          && item.getCount() <= pinned.inventory().getMaxCount(item)) {
        var result = original.copy();
        result.putInt("slot", i);
        return result;
      }
    throw new IllegalArgumentException(
        "Original output half full; clear an empty slot for retained native stack");
  }

  /**
   * Actual checked chunk IO; unchecked PersistentState/world/chunk-manager saves are NOT barriers.
   */
  static NbtCompound persist(ServerWorld world, BlockPos at) throws IOException {
    return persist(world, at, (name, after) -> {});
  }

  static NbtCompound persist(ServerWorld world, BlockPos at, CustodyJournal.IOHook hook)
      throws IOException {
    if (!world.isChunkLoaded(at)) throw new IOException("Custody chunk unloaded");
    return persistSnapshot(
        world, at, ChunkSerializer.serialize(world, world.getWorldChunk(at)), hook);
  }

  static NbtCompound persistSnapshot(
      ServerWorld world, BlockPos at, NbtCompound snapshot, CustodyJournal.IOHook hook)
      throws IOException {
    if (!world.isChunkLoaded(at)) throw new IOException("Custody chunk unloaded");
    var rawWorker = world.getChunkManager().getChunkIoWorker();
    if (!(rawWorker instanceof net.minecraft.world.storage.StorageIoWorker worker))
      throw new IOException("Unsupported native chunk IO worker");
    var pos = new ChunkPos(at);
    try {
      hook.boundary("write", false);
      worker.setResult(pos, snapshot).join();
      hook.boundary("write", true);
      hook.boundary("sync", false);
      worker
          .completeAll(true)
          .join(); // Includes RegionBasedStorage.sync; exceptional future fails closed.
      hook.boundary("sync", true);
      hook.boundary("directory-force", false);
      var dimensionDirectory =
          net.minecraft.world.dimension.DimensionType.getSaveDirectory(
              world.getRegistryKey(), world.getServer().getSavePath(WorldSavePath.ROOT));
      var regionDirectory = dimensionDirectory.resolve("region");
      // Vanilla can use an external .mcc payload for a large chunk. Force that file too.
      var external = regionDirectory.resolve("c." + pos.x + "." + pos.z + ".mcc");
      if (java.nio.file.Files.exists(external))
        try (var channel =
            java.nio.channels.FileChannel.open(external, java.nio.file.StandardOpenOption.WRITE)) {
          channel.force(true);
        }
      for (var directory = regionDirectory; directory != null; directory = directory.getParent()) {
        CustodyJournal.forceDirectory(directory);
        if (directory.equals(world.getServer().getSavePath(WorldSavePath.ROOT))) break;
      }
      hook.boundary("directory-force", true);
      hook.boundary("read", false);
      var saved =
          worker
              .readChunkData(pos)
              .join()
              .orElseThrow(() -> new IOException("Saved custody chunk missing"));
      hook.boundary("read", true);
      return saved;
    } catch (java.util.concurrent.CompletionException ex) {
      throw new IOException("Checked custody chunk write/sync/read failed", ex);
    }
  }

  /**
   * Terminal WAL remains authoritative until ALL receipt removals have checked chunk proof. A
   * crash between chunks is safe: cleanup is idempotent and never moves an item. Unloaded chunks
   * retain their bounded record; no chunk is force-loaded or guessed absent.
   */
  public void retire(NbtCompound record) throws IOException {
    NativeCustody.require(record);
    if (!record.equals(journal.get(id)) || !NativeCustody.terminal(record))
      throw new IOException("Only the exact checked terminal record can retire");
    var positions = new LinkedHashSet<BlockPos>();
    positions.add(BlockPos.fromLong(record.getCompound("source").getLong("pos")));
    for (String side : new String[] {"admission", "remainder", "sortBase"})
      if (record.contains(side, 10)) positions.add(BlockPos.fromLong(record.getCompound(side).getLong("pos")));
    for (var at : positions)
      if (!world.isChunkLoaded(at))
        throw new IllegalArgumentException(
            "Retained history: load receipt chunk " + at.toShortString());
    for (var at : positions) {
      var next = receipts(at).copy();
      // Validate every present receipt before deleting; unknown/native metadata stays intact.
      for (String side : new String[] {"source", "sortBase", "admission", "remainder"}) {
        if (!next.contains(key(side))) continue;
        if (!record.contains(side, 10)
            || !next.getCompound(key(side)).equals(record.getCompound(side)))
          throw new IOException("Terminal receipt mismatch; preserve chunk and WAL");
        next.remove(key(side));
      }
      ((AttachmentTarget) world.getWorldChunk(at)).setAttached(receiptType, next);
      var snapshot = net.minecraft.world.ChunkSerializer.serialize(world, world.getWorldChunk(at));
      var saved = persistSnapshot(world, at, snapshot, hook);
      if (!saved.equals(snapshot)) throw new IOException("Receipt cleanup readback differs");
    }
    journal.retire(id);
  }

  @Override
  public void prove(NbtCompound r, String side) throws IOException {
    var address = r.getCompound(side);
    var at = BlockPos.fromLong(address.getLong("pos"));
    if (!receipt(r, side)) throw new IOException("Custody receipt absent; retain journal");
    var saved = persist(world, at, hook);
    if (!saved
        .getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY)
        .getCompound(receiptId)
        .getCompound(key(side))
        .equals(address))
      throw new IOException("Saved physical custody receipt not confirmed; retain journal");
  }

  NbtCompound prepare(BlockPos source, int input, BlockPos destination, int output)
      throws IOException {
    return prepare(source, input, destination, output, false);
  }

  NbtCompound prepare(BlockPos source, int input, BlockPos destination, int output, boolean merge)
      throws IOException {
    var from = slots(world, source).get(input);
    var to = slots(world, destination).get(output);
    if (FactionCustody.reserved(from.inventory(), from.index())
        || FactionCustody.reserved(to.inventory(), to.index()))
      throw new IllegalArgumentException(
          "Selected slot has pending faction custody; no debit started");
    if (slots(world, source).stream()
        .anyMatch(a -> slots(world, destination).stream().anyMatch(b -> a.entity() == b.entity())))
      throw new IllegalArgumentException(
          "Double chest halves share one store; choose separate stores");
    var a = address(from);
    var b = address(to);
    var stack = from.inventory().getStack(from.index());
    if (stack.isEmpty()
        || !to.inventory().getStack(to.index()).isEmpty() && !merge
        || stack.getCount() > to.inventory().getMaxCount(stack))
      throw new IllegalArgumentException("Reserved storage changed; supplies untouched");
    var record = StorekeeperMerge.prepare(world, from, to, a, b, merge);
    // Pin durable store incarnations before intent; no item mutation yet.
    persist(world, from.entity().getPos());
    persist(world, to.entity().getPos());
    return record;
  }
}

package com.humor4fun.livingvillages;

import java.io.IOException;
import java.security.*;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.entity.*;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Whole original stacks, checked native participants, and private WAL ownership between them. This
 * adapter has its own namespace and must pass its native IO tests before readiness.
 */
final class CaravanCustody {
  static final String RECEIPTS_ID = "living_villages:caravan_store_receipts";
  static final AttachmentType<NbtCompound> RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(RECEIPTS_ID), NbtCompound.CODEC);
  static final CustodyJournal.IOHook NONE = (name, after) -> {};
  final ServerWorld w;
  final CaravanJournal journal;
  final String convoy;
  final CustodyJournal.IOHook hook;

  CaravanCustody(ServerWorld w, CaravanJournal journal) throws IOException {
    this(w, journal, NONE);
  }

  CaravanCustody(ServerWorld w, CaravanJournal journal, CustodyJournal.IOHook hook)
      throws IOException {
    this.w = w;
    this.journal = journal;
    this.hook = hook;
    convoy = journal.read().getUuid("id").toString();
  }

  static void initialize() {}

  NbtCompound blockAddress(NativeStoreCustody.Slot s) throws IOException {
    if (FactionCustody.reserved(s.inventory(), s.index()))
      throw new IOException("Store slot has pending faction custody");
    var target = (AttachmentTarget) s.entity();
    var identity = target.getAttached(NativeStoreCustody.IDENTITY);
    if (identity == null) {
      identity = new NbtCompound();
      identity.putUuid("id", UUID.randomUUID());
      target.setAttached(NativeStoreCustody.IDENTITY, identity);
    }
    if (!identity.containsUuid("id")) throw new IOException("Unsupported store incarnation");
    var a = new NbtCompound();
    a.putString("kind", "store");
    a.putLong("pos", s.entity().getPos().asLong());
    a.putInt("slot", s.index());
    a.putUuid("store", identity.getUuid("id"));
    NativeStoreCustody.persist(w, s.entity().getPos(), hook);
    return a;
  }

  static NbtCompound packAddress(CaravanPackEntity pack, int slot) {
    if (slot < 0 || slot >= pack.cargo.size())
      throw new IllegalArgumentException("Invalid native cargo slot");
    var a = new NbtCompound();
    a.putString("kind", "pack");
    a.putUuid("store", pack.getUuid());
    a.putLong("pos", pack.getBlockPos().asLong());
    a.putInt("slot", slot);
    return a;
  }

  static NbtCompound terminal() {
    var a = new NbtCompound();
    a.putString("kind", "terminal");
    return a;
  }

  CaravanPackEntity pack(NbtCompound a) throws IOException {
    var entity = w.getEntity(a.getUuid("store"));
    if (!(entity instanceof CaravanPackEntity pack) || !pack.convoy.equals(convoy))
      throw new IOException("Load original pack animal; missing/unloaded IDs are never replaced");
    RouteEntityIO.validate(w, pack);
    return pack;
  }

  NativeStoreCustody.Slot block(NbtCompound a) throws IOException {
    var at = BlockPos.fromLong(a.getLong("pos"));
    if (!w.isChunkLoaded(at))
      throw new IOException("Load original store/receipt chunk " + at.toShortString());
    var e = w.getBlockEntity(at);
    if (!(e instanceof ChestBlockEntity || e instanceof BarrelBlockEntity)
        || !(e instanceof Inventory inv)
        || inv.size() != 27)
      throw new IOException(
          "Restore original chest/barrel; exact native cargo remains privately retained");
    var identity = ((AttachmentTarget) e).getAttached(NativeStoreCustody.IDENTITY);
    int slot = a.getInt("slot");
    if (identity == null
        || !identity.containsUuid("id")
        || !identity.getUuid("id").equals(a.getUuid("store"))
        || slot < 0
        || slot >= 27)
      throw new IOException("Physical store incarnation/slot changed; preserve original cargo");
    return new NativeStoreCustody.Slot(inv, e, slot);
  }

  ItemStack stack(NbtCompound a) throws IOException {
    return a.getString("kind").equals("pack")
        ? pack(a).cargo.getStack(a.getInt("slot"))
        : block(a).inventory().getStack(a.getInt("slot"));
  }

  static ItemStack decode(ServerWorld w, NbtCompound raw) throws IOException {
    var item =
        ItemStack.fromNbt(w.getRegistryManager(), raw)
            .orElseThrow(
                () -> new IOException("Unknown native item components; preserve raw convoy WAL"));
    if (item.isEmpty()
        || item.getCount() > item.getMaxCount()
        || !item.encode(w.getRegistryManager()).equals(raw))
      throw new IOException("Native item codec mismatch; preserve opaque original components");
    return item;
  }

  String key(String id, boolean debit) {
    return convoy + "/" + id + (debit ? "/debit" : "/credit");
  }

  NbtCompound chunkReceipts(BlockPos at) throws IOException {
    if (!w.isChunkLoaded(at))
      throw new IOException("Load original physical receipt chunk " + at.toShortString());
    var r = ((AttachmentTarget) w.getWorldChunk(at)).getAttached(RECEIPTS);
    return r == null ? new NbtCompound() : r;
  }

  NbtCompound receipts(NbtCompound a) throws IOException {
    return a.getString("kind").equals("pack")
        ? pack(a).receipts
        : chunkReceipts(BlockPos.fromLong(a.getLong("pos")));
  }

  boolean receipt(String id, NbtCompound a, boolean debit) throws IOException {
    if (a.getString("kind").equals("builder")) {
      String receipt = builderReceipt(id, a);
      if (receipt.isEmpty()) return false;
      if (!receipt.equals(builderToken(id, a))) throw new IOException("Builder receipt changed");
      return true;
    }
    var all = receipts(a);
    String key = key(id, debit);
    if (!all.contains(key)) return false;
    if (!all.getCompound(key).equals(a)) throw new IOException("Convoy receipt address mismatch");
    return true;
  }

  void mark(String id, NbtCompound a, boolean debit) throws IOException {
    var next = receipts(a).copy();
    if (next.getSize() >= 32768)
      throw new IOException("Convoy chunk receipt budget reached; preserve history");
    next.put(key(id, debit), a.copy());
    if (a.getString("kind").equals("pack")) pack(a).receipts = next;
    else
      ((AttachmentTarget) w.getWorldChunk(BlockPos.fromLong(a.getLong("pos"))))
          .setAttached(RECEIPTS, next);
  }

  NbtCompound prove(String id, NbtCompound a, boolean debit) throws IOException {
    if (!receipt(id, a, debit)) throw new IOException("Original physical receipt is absent");
    NbtCompound saved;
    NbtCompound all;
    if (a.getString("kind").equals("builder")) {
      saved = persistBuilder();
      var text = new String(saved.getCompound("data").getByteArray("townsData"), java.nio.charset.StandardCharsets.UTF_8);
      var towns = com.google.gson.JsonParser.parseString(text).getAsJsonObject().getAsJsonArray("towns");
      var target = WorkerRoutes.find(towns, a.getString("town"));
      if (target == null || !target.getAsJsonObject("caravanConsumed").get(key(id, false)).getAsString().equals(builderToken(id, a)))
        throw new IOException("Saved builder consumption receipt missing");
      var proof = new NbtCompound(); proof.put("address", a.copy()); proof.putString("sha256", hash(saved));
      return proof;
    }
    if (a.getString("kind").equals("pack")) {
      saved = RouteEntityIO.persist(w, pack(a), hook, null);
      all = saved.getCompound(CaravanPackEntity.RECEIPTS);
    } else {
      saved = NativeStoreCustody.persist(w, BlockPos.fromLong(a.getLong("pos")), hook);
      all = saved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(RECEIPTS_ID);
    }
    if (!all.getCompound(key(id, debit)).equals(a))
      throw new IOException("Saved physical convoy proof differs");
    var proof = new NbtCompound();
    proof.put("address", a.copy());
    try {
      proof.putString(
          "sha256",
          HexFormat.of()
              .formatHex(
                  MessageDigest.getInstance("SHA-256").digest(FactionCustody.encode(saved))));
    } catch (NoSuchAlgorithmException ex) {
      throw new IOException(ex);
    }
    return proof;
  }

  NbtCompound op(String id) throws IOException {
    return journal.read().getCompound("operations").getCompound(id).copy();
  }

  void put(String id, NbtCompound op) throws IOException {
    var root = journal.read();
    root.getCompound("operations").put(id, op.copy());
    journal.write(root);
  }

  /** Initial issuance is owned once by the immutable declared production, not a guessed refund. */
  void issue(String id, int index, NbtCompound destination) throws IOException {
    if (journal.read().getCompound("operations").contains(id)) return;
    var m = Caravans.manifest(journal);
    var declaration = m.getCompound("issuance");
    if (declaration.getInt("version") != 1 || index < 0 || index >= m.getInt("chests") * 27
        || !id.equals("load-" + index))
      throw new IOException("Unsupported or duplicate production slot identity; no cargo issued");
    if (destination.getString("kind").equals("terminal")) {
      if (!m.getString("owner").equals("recovery"))
        throw new IOException("Unissued initial cargo may only go directly to recovery");
    } else {
      var member = m.getList("members", 10).getCompound(8 + (index / 27) % 2);
      if (!m.getString("phase").equals("forming") || !m.getString("owner").isEmpty()
          || !destination.getString("kind").equals("pack")
          || !destination.getUuid("store").equals(member.getUuid("uuid"))
          || destination.getInt("slot") != (index / 54) * 27 + index % 27)
        throw new IOException("Initial production requires its original forming animal slot");
    }
    var pool = com.google.gson.JsonParser.parseString(declaration.getString("pool")).getAsJsonArray();
    var spec = CaravanEconomy.slot(declaration.getLong("seed"), pool, index / 27, index % 27);
    var type = net.minecraft.registry.Registries.ITEM.get(Identifier.of(spec.get("type").getAsString()));
    var item = new ItemStack(type, spec.get("amount").getAsInt());
    var payload = (NbtCompound) item.encode(w.getRegistryManager());
    decode(w, payload);
    var source = declaration.copy();
    source.putString("kind", "production");
    source.putInt("slot", index);
    var proof = new NbtCompound();
    proof.put("address", source.copy());
    proof.putString("sha256", hash(source));
    var op = new NbtCompound();
    op.putString("phase", "owned");
    op.put("source", source);
    op.put("sourceProof", proof);
    op.put("destination", destination.copy());
    op.put("payload", payload);
    put(id, op); // Checked private intent before any creation; existing admit is the ONLY publisher.
  }

  static String hash(NbtCompound value) throws IOException {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      hashValue(digest, value);
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException ex) { throw new IOException(ex); }
  }

  static void hashValue(MessageDigest digest, NbtElement value) {
    digest.update(value.getType());
    if (value instanceof NbtCompound compound) {
      hashText(digest, Integer.toString(compound.getSize()));
      for (String key : new TreeSet<>(compound.getKeys())) {
        hashText(digest, key); hashValue(digest, compound.get(key));
      }
    } else if (value instanceof NbtList list) {
      hashText(digest, Integer.toString(list.size()));
      for (var entry : list) hashValue(digest, entry);
    } else hashText(digest, value.asString());
  }

  static void hashText(MessageDigest digest, String text) {
    var bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
    digest.update(bytes);
  }

  com.google.gson.JsonObject builder(NbtCompound a) throws IOException {
    var town = Caravans.town(w, a.getString("town"));
    if (town == null || !CaravanProduction.active(town))
      throw new IOException("Original active recipient required for builder delivery");
    if (!town.has("caravanConsumed")) town.add("caravanConsumed", new com.google.gson.JsonObject());
    return town;
  }

  String builderReceipt(String id, NbtCompound a) throws IOException {
    var receipts = builder(a).getAsJsonObject("caravanConsumed");
    return receipts.has(key(id, false)) ? receipts.get(key(id, false)).getAsString() : "";
  }

  String builderToken(String id, NbtCompound a) throws IOException {
    var token = a.copy(); token.put("payload", op(id).getCompound("payload"));
    return hash(token);
  }

  NbtCompound persistBuilder() throws IOException {
    hook.boundary("builder-write", false);
    var saved = CaravanEconomy.persistCredit(w);
    hook.boundary("builder-write", true);
    return saved;
  }

  void consume(String id, NbtCompound a) throws IOException {
    var town = builder(a);
    if (!builderReceipt(id, a).isEmpty()) return;
    var op = op(id);
    if (!op.contains("sourceProof", 10)
        || !op.getCompound("source").getString("kind").equals("pack")
        || !Caravans.manifest(journal).getString("owner").equals("delivery"))
      throw new IOException("Original physical consumption and delivery ownership required");
    var item = decode(w, op.getCompound("payload"));
    String resource = a.getString("resource");
    var credit = town.getAsJsonObject("credit");
    long before = credit.has(resource) ? credit.get(resource).getAsLong() : 0;
    if (before < 0 || before + item.getCount() > Integer.MAX_VALUE)
      throw new IOException("Builder resource credit full; original consumed cargo retained privately");
    var nextCredit = credit.deepCopy();
    var nextReceipts = town.getAsJsonObject("caravanConsumed").deepCopy();
    nextCredit.addProperty(resource, before + item.getCount());
    nextReceipts.addProperty(key(id, false), builderToken(id, a));
    // Do not expose pending value after a failed write. Native credit and receipt are in one
    // detached image, checked by the SAME settlement writer before either becomes live. A crash
    // after that write loads both; a failed in-process attempt leaves the original WAL owned.
    hook.boundary("builder-write", false);
    CaravanEconomy.creditImage(w, a.getString("town"), nextCredit, nextReceipts);
    hook.boundary("builder-write", true);
    town.add("credit", nextCredit);
    town.add("caravanConsumed", nextReceipts);
    SettlementState.get(w).markDirty();
  }

  void begin(String id, NbtCompound source, NbtCompound destination) throws IOException {
    if (journal.read().getCompound("operations").contains(id)) return;
    var item = stack(source);
    if (item.isEmpty()) throw new IOException("Original source stack is missing; no cargo minted");
    var raw = (NbtCompound) item.encode(w.getRegistryManager());
    decode(w, raw);
    var op = new NbtCompound();
    op.putString("phase", "extract");
    op.put("source", source.copy());
    op.put("destination", destination.copy());
    op.put("payload", raw.copy());
    put(id, op);
    // Initial extraction occurs once. Recovery of an unreceipted intent aborts, never re-debits.
    if (!ItemStack.areEqual(stack(source), item))
      throw new IOException("Source changed before extraction");
    if (source.getString("kind").equals("pack"))
      pack(source).cargo.setStack(source.getInt("slot"), ItemStack.EMPTY);
    else {
      var s = block(source);
      if (FactionCustody.reserved(s.inventory(), s.index()))
        throw new IOException("Source slot reserved");
      s.inventory().setStack(s.index(), ItemStack.EMPTY);
      s.inventory().markDirty();
    }
    mark(id, source, true);
    var proof = prove(id, source, true);
    op.put("sourceProof", proof);
    op.putString("phase", "owned");
    put(id, op);
  }

  /**
   * Recovery advances one phase. Checked sourceProof is retained even after entity/store removal.
   */
  void recover(String id) throws IOException {
    var op = op(id);
    String phase = op.getString("phase");
    if (phase.equals("extract")) {
      if (!receipt(id, op.getCompound("source"), true)) {
        op.putString("phase", "aborted");
        put(id, op);
        return;
      }
      op.put("sourceProof", prove(id, op.getCompound("source"), true));
      op.putString("phase", "owned");
      put(id, op);
      return;
    }
    if (phase.equals("owned")) {
      var destination = op.getCompound("destination");
      if (destination.getString("kind").equals("terminal"))
        destination = Caravans.output(w, journal, decode(w, op.getCompound("payload")), this);
      else if (destination.getString("kind").equals("pack")) {
        if (!stack(destination).isEmpty())
          throw new IOException(
              "Original pack slot is occupied; clear foreign cargo through inspection before"
                  + " retry");
      }
      op.put("admission", destination.copy());
      op.putString("phase", "admit");
      put(id, op);
      admit(id, op);
      return;
    }
    if (phase.equals("admit")) {
      var a = op.getCompound("admission");
      if (receipt(id, a, false)) {
        op.put("creditProof", prove(id, a, false));
        op.putString("phase", "done");
      } else op.putString("phase", "owned");
      put(id, op);
    }
  }

  void admit(String id, NbtCompound op) throws IOException {
    if (!w.getServer().isOnThread())
      throw new IOException("Convoy publication requires server-thread ownership");
    var a = op.getCompound("admission");
    if (receipt(id, a, false)) return;
    if (a.getString("kind").equals("builder")) { consume(id, a); return; }
    var item = decode(w, op.getCompound("payload"));
    if (!stack(a).isEmpty())
      throw new IOException("Cargo output changed/full; original stack retained in WAL");
    if (a.getString("kind").equals("pack")) {
      var pack = pack(a);
      var cargo = CaravanPackEntity.encode(w, pack.cargo);
      var entries = cargo.getList("Items", 10).copy();
      var encoded = (NbtCompound) item.encode(w.getRegistryManager());
      encoded.putByte("Slot", (byte) a.getInt("slot"));
      entries.add(encoded);
      cargo.put("Items", entries);
      var next = pack.receipts.copy();
      next.put(key(id, false), a.copy());
      var saved =
          RouteEntityIO.persist(
              w,
              pack,
              hook,
              n -> {
                n.put(CaravanPackEntity.CARGO, cargo);
                n.put(CaravanPackEntity.RECEIPTS, next);
              });
      if (!saved.getCompound(CaravanPackEntity.RECEIPTS).getCompound(key(id, false)).equals(a))
        throw new IOException("Detached animal credit proof missing");
      // All checked IO completed before publishing original private stack on the server thread.
      pack.cargo.setStack(a.getInt("slot"), item);
      pack.receipts = next;
    } else {
      var s = block(a);
      if (FactionCustody.reserved(s.inventory(), s.index()))
        throw new IOException("Output is in faction custody; free another slot");
      var at = s.entity().getPos();
      var snapshot = net.minecraft.world.ChunkSerializer.serialize(w, w.getWorldChunk(at));
      NbtCompound physical = null;
      for (var entry : snapshot.getList("block_entities", 10)) {
        var n = (NbtCompound) entry;
        if (n.getInt("x") == at.getX()
            && n.getInt("y") == at.getY()
            && n.getInt("z") == at.getZ()) {
          if (physical != null) throw new IOException("Duplicate physical cargo output NBT");
          physical = n;
        }
      }
      if (physical == null || physical.contains("LootTable"))
        throw new IOException("Unsupported cargo output snapshot");
      var entries = physical.getList("Items", 10).copy();
      for (var e : entries)
        if (((NbtCompound) e).getByte("Slot") == s.index())
          throw new IOException("Detached output changed");
      var encoded = (NbtCompound) item.encode(w.getRegistryManager());
      encoded.putByte("Slot", (byte) s.index());
      entries.add(encoded);
      physical.put("Items", entries);
      var attachments = snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).copy();
      var next = chunkReceipts(at).copy();
      next.put(key(id, false), a.copy());
      attachments.put(RECEIPTS_ID, next);
      snapshot.put(AttachmentTarget.NBT_ATTACHMENT_KEY, attachments);
      var saved = NativeStoreCustody.persistSnapshot(w, at, snapshot, hook);
      if (!saved.equals(snapshot))
        throw new IOException("Detached physical cargo credit readback differs");
      s.inventory().setStack(s.index(), item);
      ((AttachmentTarget) w.getWorldChunk(at)).setAttached(RECEIPTS, next);
      s.inventory().markDirty();
    }
  }
}

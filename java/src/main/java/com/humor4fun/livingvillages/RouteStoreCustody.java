package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.entity.*;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Route-only receipt namespace; never mistakes service-journal receipts for route orphans. */
final class RouteStoreCustody {
  static final String ID = "living_villages:route_depot_receipts";
  static final AttachmentType<NbtCompound> RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(ID), NbtCompound.CODEC);
  final ServerWorld w;
  final String id;
  final CustodyJournal.IOHook hook;

  RouteStoreCustody(ServerWorld w, String id, CustodyJournal.IOHook hook) {
    this.w = w;
    this.id = id;
    this.hook = hook;
  }

  static void initialize() {}

  NbtCompound address(NativeStoreCustody.Slot slot) throws IOException {
    var target = (AttachmentTarget) slot.entity();
    var identity = target.getAttached(NativeStoreCustody.IDENTITY);
    if (identity == null) {
      identity = new NbtCompound();
      identity.putUuid("id", UUID.randomUUID());
      target.setAttached(NativeStoreCustody.IDENTITY, identity);
    }
    if (!identity.containsUuid("id")) throw new IOException("Unknown native depot incarnation");
    var all = receipts(slot.entity().getPos());
    for (var key : all.getKeys()) {
      var token = key.substring(0, key.lastIndexOf('/'));
      if (RouteCustodyIdentity.lookup(RouteNativeCustody.path(w, token), token) == null)
        throw new IOException("Orphan route depot receipt; restore matching WAL");
    }
    var address = new NbtCompound();
    address.putLong("pos", slot.entity().getPos().asLong());
    address.putInt("slot", slot.index());
    address.putUuid("store", identity.getUuid("id"));
    return address;
  }

  NativeStoreCustody.Slot slot(NbtCompound address) throws IOException {
    NativeCustody.requireAddress(address);
    var p = BlockPos.fromLong(address.getLong("pos"));
    if (!w.isChunkLoaded(p)) throw new IOException("Load original starter-store chunk");
    var entity = w.getBlockEntity(p);
    if (!(entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
        || !(entity instanceof Inventory inventory)
        || inventory.size() != 27)
      throw new IOException(
          "Restore the original physical starter chest/barrel; kit is retained in WAL");
    var identity = ((AttachmentTarget) entity).getAttached(NativeStoreCustody.IDENTITY);
    if (identity == null
        || !identity.containsUuid("id")
        || !identity.getUuid("id").equals(address.getUuid("store")))
      throw new IOException(
          "Starter store was replaced; preserve original native kit and restore its incarnation");
    return new NativeStoreCustody.Slot(inventory, entity, address.getInt("slot"));
  }

  NbtCompound receipts(BlockPos p) throws IOException {
    if (!w.isChunkLoaded(p)) throw new IOException("Starter receipt chunk unloaded");
    var receipts = ((AttachmentTarget) w.getWorldChunk(p)).getAttached(RECEIPTS);
    return receipts == null ? new NbtCompound() : receipts;
  }

  ItemStack payload(NbtCompound r) throws IOException {
    var raw = r.getCompound("payload").getCompound("moving");
    var item =
        ItemStack.fromNbt(w.getRegistryManager(), raw)
            .orElseThrow(() -> new IOException("Unknown native kit components"));
    if (item.isEmpty()
        || item.getCount() > item.getMaxCount()
        || !item.encode(w.getRegistryManager()).equals(raw))
      throw new IOException("Native kit codec mismatch; preserve raw payload");
    return item;
  }

  boolean receipt(NbtCompound r, String side) throws IOException {
    var address = r.getCompound(side);
    var all = receipts(BlockPos.fromLong(address.getLong("pos")));
    String key = id + "/credit";
    if (!all.contains(key)) return false;
    if (!all.getCompound(key).equals(address)) throw new IOException("Starter receipt mismatch");
    return true;
  }

  NbtCompound admission(NbtCompound r) throws IOException {
    var original = r.getCompound("destination");
    var pinned = slot(original);
    var item = payload(r);
    for (int i = 0; i < pinned.inventory().size(); i++)
      if (!FactionCustody.reserved(pinned.inventory(), i)
          && pinned.inventory().getStack(i).isEmpty()
          && item.getCount() <= pinned.inventory().getMaxCount(item)) {
        var at = original.copy();
        at.putInt("slot", i);
        return at;
      }
    throw new IOException(
        "Starter store physical half is full; make one empty slot for retained native kit");
  }

  void admit(NbtCompound r) throws IOException {
    if (!w.getServer().isOnThread())
      throw new IOException("Starter admission requires synchronous server thread");
    if (receipt(r, "admission")) return;
    var out = slot(r.getCompound("admission"));
    var item = payload(r);
    var at = out.entity().getPos();
    if (FactionCustody.reserved(out.inventory(), out.index())
        || !out.inventory().getStack(out.index()).isEmpty()
        || item.getCount() > out.inventory().getMaxCount(item))
      throw new IOException("Starter output changed; native kit remains in WAL");
    var next = receipts(at).copy();
    if (next.getSize() >= 4096) throw new IOException("Starter chunk receipt budget reached");
    next.put(id + "/credit", r.getCompound("admission").copy());
    var snapshot = net.minecraft.world.ChunkSerializer.serialize(w, w.getWorldChunk(at));
    NbtCompound physical = null;
    for (var e : snapshot.getList("block_entities", 10)) {
      var n = (NbtCompound) e;
      if (n.getInt("x") == at.getX() && n.getInt("y") == at.getY() && n.getInt("z") == at.getZ()) {
        if (physical != null) throw new IOException("Duplicate physical starter NBT");
        physical = n;
      }
    }
    if (physical == null || physical.contains("LootTable"))
      throw new IOException("Unsupported starter snapshot");
    var items = physical.getList("Items", 10).copy();
    for (var e : items)
      if (((NbtCompound) e).getByte("Slot") == out.index())
        throw new IOException("Detached starter slot changed");
    var encoded = (NbtCompound) item.encode(w.getRegistryManager());
    encoded.putByte("Slot", (byte) out.index());
    items.add(encoded);
    physical.put("Items", items);
    var attachments = snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).copy();
    attachments.put(ID, next.copy());
    snapshot.put(AttachmentTarget.NBT_ATTACHMENT_KEY, attachments);
    var saved = NativeStoreCustody.persistSnapshot(w, at, snapshot, hook);
    if (!saved.equals(snapshot))
      throw new IOException("Detached native starter credit readback differs");
    // No IO, hooks or yielding between checked proof and publishing this previously private stack.
    out.inventory().setStack(out.index(), item);
    ((AttachmentTarget) w.getWorldChunk(at)).setAttached(RECEIPTS, next);
    out.inventory().markDirty();
  }

  void prove(NbtCompound r, String side) throws IOException {
    if (!receipt(r, side)) throw new IOException("Starter credit receipt absent; retain kit");
    var saved =
        NativeStoreCustody.persist(w, BlockPos.fromLong(r.getCompound(side).getLong("pos")), hook);
    if (!saved
        .getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY)
        .getCompound(ID)
        .getCompound(id + "/credit")
        .equals(r.getCompound(side)))
      throw new IOException("Checked starter credit readback missing; retain kit WAL");
  }
}

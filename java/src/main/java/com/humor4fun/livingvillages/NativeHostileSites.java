package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.storage.StorageIoWorker;

/** Dedicated hostile lifecycle. No item snapshots, pack access or custody receipt collection. */
public final class NativeHostileSites {
  static final String ATTACHMENT_ID = "living_villages:hostile_sites";
  static final AttachmentType<NbtCompound> RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(ATTACHMENT_ID), NbtCompound.CODEC);
  static final long INTERVAL = 400;
  private static final Map<ServerWorld, Set<String>> durable = new WeakHashMap<>();
  @FunctionalInterface interface Fault { void at(String boundary) throws IOException; }
  static final ThreadLocal<Fault> FAULT = ThreadLocal.withInitial(() -> boundary -> {});

  public static void initialize() {
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, w) -> {
      for (var e : SettlementState.get(w).towns) {
        var t = e.getAsJsonObject(); if (!t.has("hostileSites")) continue;
        var j = journal(t);
        if (j.has("dead") && j.getAsJsonArray("dead").contains(new JsonPrimitive(entity.getUuidAsString()))) { entity.discard(); return; }
        if (entity instanceof WorkerEntity actor && NativeFactions.hostile(t) && members(t).contains(entity.getUuidAsString())
            && (!j.has("spawn") || !j.getAsJsonObject("spawn").get("uuid").getAsString().equals(entity.getUuidAsString()))) { actor.work.remove("hostileSpawnAnchor"); actor.setAiDisabled(false); }
      }
    });
    PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> {
      if (world instanceof ServerWorld w) broken(w, pos, player instanceof ServerPlayerEntity p ? p : null);
    });
  }

  static JsonObject journal(JsonObject t) { return t.getAsJsonObject("hostileSites"); }
  static JsonArray sites(JsonObject t) { return journal(t).getAsJsonArray("sites"); }

  static Set<String> members(JsonObject t) {
    Set<String> result = new HashSet<>();
    if (t.has("builder") && !t.get("builder").getAsString().isEmpty()) result.add(t.get("builder").getAsString());
    if (t.has("founders")) for (var f : t.getAsJsonArray("founders")) result.add(f.getAsString());
    if (t.has("residents")) for (var r : t.getAsJsonArray("residents")) result.add(r.getAsJsonObject().get("uuid").getAsString());
    return result;
  }

  static void validate(JsonObject t) {
    if (!t.has("hostileSites")) return;
    var j = journal(t);
    if (!NativeFactions.hostile(t) || j.get("version").getAsInt() != 1 || sites(t).size() > 128)
      throw new IllegalArgumentException("Invalid hostile lifecycle journal");
    Set<String> ids = new HashSet<>();
    for (var e : sites(t)) {
      var s = e.getAsJsonObject();
      if (!ids.add(s.get("id").getAsString())
          || !Set.of("planned", "intact", "destroyed").contains(s.get("phase").getAsString()))
        throw new IllegalArgumentException("Invalid hostile spawn site");
      BlockPos.fromLong(s.get("pos").getAsLong());
    }
    if (j.has("reward") && !Set.of("pending", "placing", "placed").contains(j.getAsJsonObject("reward").get("phase").getAsString()))
      throw new IllegalArgumentException("Invalid hostile reward");
  }

  /** A checked settlement file is a barrier; PersistentState.save() alone swallows errors. */
  static void checkpoint(ServerWorld w) throws IOException {
    var file = GraveDisk.dimension(w).resolve("data/living_villages.dat");
    var state = SettlementState.get(w);
    state.markDirty();
    FAULT.get().at("before-state-write");
    state.saveChecked(file.toFile(), w.getRegistryManager());
    try (var out = FileChannel.open(file, StandardOpenOption.WRITE)) { out.force(true); }
    GraveJournal.forceDirectory(file.getParent());
    FAULT.get().at("after-state-write");
  }

  static boolean safe(ServerWorld w, BlockPos at) {
    for (var p : List.of(at, at.up(), at.down()))
      if (SettlementRuntime.protectedAt(w,p) || MachineBlockEntity.protectedAt(w,p) || FactionCustody.removalPending(w,p)) return false;
    if (!w.isChunkLoaded(at) || !w.isChunkLoaded(at.up()) || !w.isChunkLoaded(at.down())
        || !w.getBlockState(at).isAir() || !w.getBlockState(at.up()).isAir()
        || w.getBlockEntity(at) != null || w.getBlockEntity(at.down()) != null || !w.getFluidState(at.down()).isEmpty()) return false;
    var ground = w.getBlockState(at.down());
    if (!ground.isSolidBlock(w, at.down()) || ground.isOf(Blocks.MAGMA_BLOCK)
        || ground.isOf(Blocks.CACTUS) || ground.isOf(Blocks.CAMPFIRE)
        || ground.isOf(Blocks.SOUL_CAMPFIRE)) return false;
    return w.getOtherEntities(null, new Box(at).stretch(0, 1, 0), Entity::isAlive).isEmpty();
  }

  static JsonObject init(ServerWorld w, JsonObject t) throws IOException {
    if (!NativeFactions.hostile(t) || NativeFactions.defeated(t)) return null;
    if (!t.has("hostileSites")) {
      var j = new JsonObject(); j.addProperty("version", 1); j.addProperty("nextSpawn", 0L);
      j.add("sites", new JsonArray()); j.add("dead", new JsonArray()); j.add("vacancies", new JsonArray()); t.add("hostileSites", j); checkpoint(w);
    }
    if (sites(t).isEmpty()) {
      var center = SettlementRuntime.pos(t);
      search: for (int radius = 3; radius <= 10; radius++)
        for (var at : List.of(center.east(radius), center.west(radius), center.north(radius), center.south(radius))) {
          if (!safe(w, at)) continue;
          var s = new JsonObject(); s.addProperty("id", t.get("id").getAsString() + ":camp");
          s.addProperty("pos", at.asLong()); s.addProperty("phase", "planned");
          sites(t).add(s); checkpoint(w); break search;
        }
    }
    return journal(t);
  }

  static NbtCompound receipts(ServerWorld w, BlockPos at) {
    var r = ((AttachmentTarget) w.getWorldChunk(at)).getAttached(RECEIPTS);
    return r == null ? new NbtCompound() : r.copy();
  }
  private static final ThreadLocal<Boolean> internal = ThreadLocal.withInitial(() -> false);
  static boolean place(ServerWorld w, BlockPos at, net.minecraft.block.Block block) {
    internal.set(true);
    try { return w.setBlockState(at,block.getDefaultState(),Block.NOTIFY_LISTENERS|Block.FORCE_STATE); }
    finally { internal.set(false); }
  }
  static boolean owns(ServerWorld w, BlockPos at, String key) {
    return w.getBlockEntity(at) instanceof HostileMarkerBlockEntity be && be.key.equals(key)
        && be.generation.equals(key) && be.dimension.equals(w.getRegistryKey().getValue().toString());
  }
  static void receipt(ServerWorld w, BlockPos at, String key) {
    if (!(w.getBlockEntity(at) instanceof HostileMarkerBlockEntity be) || !owns(w,at,key))
      throw new IllegalStateException("Missing physical hostile marker identity");
    var chunk=w.getWorldChunk(at);var root=receipts(w,at);var r=new NbtCompound();
    r.putInt("version",1);r.putString("key",key);r.putLong("pos",at.asLong());r.putString("dimension",be.dimension);
    r.putString("generation",be.generation);r.putString("owner",be.owner);r.putString("inscription",be.inscription);
    r.putString("block",net.minecraft.registry.Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString());r.putString("phase","issued");
    root.put(key,r);((AttachmentTarget)chunk).setAttached(RECEIPTS,root);chunk.setNeedsSaving(true);
  }
  /** Called after actual native replacement; historical identity never gets pruned. */
  public static void removed(net.minecraft.world.chunk.WorldChunk chunk, BlockPos at) {
    if (!(chunk.getWorld() instanceof ServerWorld w) || internal.get()) return;
    // Mutation callbacks may run inside CHUNK_LOAD before publication resolves.
    var attached=((AttachmentTarget)chunk).getAttached(RECEIPTS);
    if(attached==null)return;
    var root=attached.copy();boolean changed=false;
    for(var key:root.getKeys())if(root.contains(key,10)){
      var r=root.getCompound(key);
      if(r.getLong("pos")==at.asLong()&&r.getString("phase").equals("issued")&&!(chunk.getBlockEntity(at) instanceof HostileMarkerBlockEntity be && be.key.equals(key)
          && be.generation.equals(key) && be.dimension.equals(w.getRegistryKey().getValue().toString()))){r.putString("phase","retired");changed=true;}
    }
    if(changed){((AttachmentTarget)chunk).setAttached(RECEIPTS,root);chunk.setNeedsSaving(true);}
  }
  static String savedBlock(NbtCompound chunk, BlockPos at) {
    for(var e:chunk.getList("sections",10)){
      var section=(NbtCompound)e;if(section.getByte("Y")!=(at.getY()>>4))continue;
      var states=section.getCompound("block_states");var palette=states.getList("palette",10);if(palette.isEmpty())return "";
      int index=((at.getY()&15)<<8)|((at.getZ()&15)<<4)|(at.getX()&15),entry=0;
      if(palette.size()>1){int bits=Math.max(4,32-Integer.numberOfLeadingZeros(palette.size()-1)),per=64/bits;
        var words=states.getLongArray("data");if(index/per>=words.length)return "";
        entry=(int)((words[index/per]>>>((index%per)*bits))&((1L<<bits)-1));}
      return entry<palette.size()?palette.getCompound(entry).getString("Name"):"";
    }return "";
  }
  static boolean diskReceipt(ServerWorld w, BlockPos at, String key) throws IOException {
    var saved=GraveDisk.chunk(w,new ChunkPos(at),false);
    var r=saved.getCompound("fabric:attachments").getCompound(ATTACHMENT_ID).getCompound(key);
    if(r.getInt("version")!=1||!r.getString("key").equals(key)||r.getLong("pos")!=at.asLong()
        ||!r.getString("dimension").equals(w.getRegistryKey().getValue().toString())||!r.getString("generation").equals(key))return false;
    if(r.getString("phase").equals("retired"))return true;
    if(!r.getString("phase").equals("issued")||!savedBlock(saved,at).equals(r.getString("block")))return false;
    for(var e:saved.getList("block_entities",10)){
      var be=(NbtCompound)e;if(be.getInt("x")!=at.getX()||be.getInt("y")!=at.getY()||be.getInt("z")!=at.getZ())continue;
      if(!be.getString("id").equals("living_villages:hostile_marker"))return false;
      for(var field:List.of("key","dimension","generation","owner","inscription"))if(!be.getString(field).equals(r.getString(field)))return false;
      return true;
    }return false;
  }
  static void flushReceipt(ServerWorld w, BlockPos at, String key) throws IOException {
    FAULT.get().at("before-marker-flush");
    w.getChunkManager().save(true);
    var io = w.getChunkManager().getChunkIoWorker();
    if (!(io instanceof StorageIoWorker storage)) throw new IOException("Unsupported native chunk storage");
    storage.completeAll(true).join();
    if (!diskReceipt(w, at, key)) throw new IOException("Hostile marker receipt not persisted; retry retained journal");
    durable.computeIfAbsent(w, keyWorld -> new HashSet<>()).add(key);
    if(key.startsWith("reward:")&&owns(w,at,key)){
      var marker=(HostileMarkerBlockEntity)w.getBlockEntity(at);
      if(!marker.shown){marker.shown=true;marker.markDirty();w.updateListeners(at,w.getBlockState(at),w.getBlockState(at),Block.NOTIFY_LISTENERS);}
    }
    FAULT.get().at("after-marker-flush");
  }

  /** Prevent collection of provisional output until independent region readback proves it. */
  public static boolean removalPending(net.minecraft.world.World world, BlockPos at) {
    if (!(world instanceof ServerWorld w) || internal.get()) return false;
    for (var e : SettlementState.get(w).towns) {
      var t = e.getAsJsonObject(); if (!t.has("hostileSites") || !journal(t).has("reward")) continue;
      var r = journal(t).getAsJsonObject("reward");
      if (!r.get("phase").getAsString().equals("placing") || !r.has("pos") || r.get("pos").getAsLong() != at.asLong()) continue;
      String key = "reward:" + r.get("id").getAsString();
      // The checked reservation protects its footprint even before native placement.
      if (!durable.getOrDefault(w, Set.of()).contains(key)) return true;
    }
    return false;
  }

  static void inspect(ServerWorld w, JsonObject t) throws IOException {
    var j = init(w, t); if (j == null) return;
    for (var entry : sites(t)) {
      var s = entry.getAsJsonObject(); String phase = s.get("phase").getAsString();
      if (phase.equals("destroyed")) continue;
      var at = BlockPos.fromLong(s.get("pos").getAsLong()); if (!w.isChunkLoaded(at)) continue;
      String key = "site:" + s.get("id").getAsString();
      if (phase.equals("planned")) {
        checkpoint(w); // retry a failed reservation write before native mutation
        if (!receipts(w, at).contains(key,10)) {
          if (!safe(w, at)) { s.addProperty("phase", "destroyed"); checkpoint(w); continue; }
          if (!place(w,at,VillageBlocks.SPAWN_SITE)) continue;
          var marker=(HostileMarkerBlockEntity)w.getBlockEntity(at);
          marker.identity(key,w.getRegistryKey().getValue().toString(),"","Hostile Spawn Site\n"+t.get("name").getAsString());marker.shown=true;
          receipt(w, at, key);
        }
        flushReceipt(w, at, key); s.addProperty("phase", "intact"); checkpoint(w);
      }
      if (!w.getBlockState(at).isOf(VillageBlocks.SPAWN_SITE) || !owns(w,at,key)) {
        s.addProperty("phase", "destroyed"); checkpoint(w);
      }
    }
    transition(w, t);
  }

  static BlockPos point(ServerWorld w, JsonObject t, long now) throws IOException {
    inspect(w, t);
    if (NativeFactions.defeated(t) || !t.has("hostileSites") || now < journal(t).get("nextSpawn").getAsLong()) return null;
    for (var e : sites(t)) {
      var s = e.getAsJsonObject(); if (!s.get("phase").getAsString().equals("intact")) continue;
      var at = BlockPos.fromLong(s.get("pos").getAsLong());
      if (!w.isChunkLoaded(at) || !w.getBlockState(at).isOf(VillageBlocks.SPAWN_SITE)) continue;
      for (var p : List.of(at.east(), at.west(), at.north(), at.south())) if (safe(w, p)) return p;
    }
    return null;
  }

  static void credit(JsonObject t, ServerPlayerEntity p) {
    if (p == null || !t.has("hostileSites")) return;
    var c = new JsonObject(); c.addProperty("id", p.getUuidAsString());
    c.addProperty("name", p.getName().getString()); journal(t).add("credit", c);
  }
  static boolean transition(ServerWorld w, JsonObject t) throws IOException {
    if (!NativeFactions.hostile(t) || NativeFactions.defeated(t) || !t.has("hostileSites")
        || !members(t).isEmpty()
        || sites(t).asList().stream().anyMatch(s -> !s.getAsJsonObject().get("phase").getAsString().equals("destroyed"))) return false;
    t.addProperty("defeated", true);
    var r = new JsonObject(); r.addProperty("id", t.get("id").getAsString()); r.addProperty("phase", "pending");
    r.addProperty("message", false);
    if (journal(t).has("credit")) r.add("credit", journal(t).get("credit").deepCopy());
    journal(t).add("reward", r); checkpoint(w); return true;
  }
  static void broken(ServerWorld w, BlockPos at, ServerPlayerEntity p) {
    for (var e : SettlementState.get(w).towns) {
      var t = e.getAsJsonObject(); if (!t.has("hostileSites") || NativeFactions.defeated(t)) continue;
      for (var se : sites(t)) {
        var s = se.getAsJsonObject();
        if (s.get("pos").getAsLong() != at.asLong() || s.get("phase").getAsString().equals("destroyed")) continue;
        s.addProperty("phase", "destroyed"); credit(t, p);
        try { checkpoint(w); transition(w, t); } catch (IOException ex) { status(t, ex); }
      }
    }
  }

  static String notice(JsonObject t) {
    if (!t.has("hostileSites") || !journal(t).has("reward")) return null;
    var r = journal(t).getAsJsonObject("reward");
    String owner = r.has("credit") ? r.getAsJsonObject("credit").get("name").getAsString() : "unclaimed — explicitly claim this victory";
    return "Permanent victory! " + t.get("name").getAsString() + " · record " + r.get("id").getAsString()
        + " · credited player: " + owner + (r.has("pos") ? " · monument " + BlockPos.fromLong(r.get("pos").getAsLong()).toShortString() : " · waiting for clear loaded ground in front of the credited player");
  }

  static void claim(ServerPlayerEntity p, String townId) {
    var w = p.getServerWorld();
    var t = SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject)
        .filter(town -> town.get("id").getAsString().equals(townId)).findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown settlement"));
    if (!NativeFactions.defeated(t) || !t.has("hostileSites") || !journal(t).has("reward") || !p.getBlockPos().isWithinDistance(SettlementRuntime.pos(t), 128))
      throw new IllegalArgumentException("Visit this permanently defeated settlement to claim its unclaimed victory.");
    var r = journal(t).getAsJsonObject("reward");
    if (r.has("credit") && !r.getAsJsonObject("credit").get("id").getAsString().equals(p.getUuidAsString()))
      throw new IllegalArgumentException("This victory already belongs to its recorded player.");
    if (!r.has("credit")) {
      var owner = new JsonObject(); owner.addProperty("id", p.getUuidAsString()); owner.addProperty("name", p.getName().getString()); r.add("credit", owner);
    }
    try { checkpoint(w); } catch (IOException ex) { status(t, ex); throw new IllegalArgumentException("Victory claim awaits a checked save; retry the same claim.", ex); }
    p.sendMessage(Text.literal(notice(t)), false);
  }

  /** Resume the same reserved physical footprint. Receipts survive block collection/removal. */
  static void reward(ServerWorld w, JsonObject t) throws IOException {
    if (!t.has("hostileSites") || !journal(t).has("reward")) return;
    var r = journal(t).getAsJsonObject("reward");
    ServerPlayerEntity p = r.has("credit") ? w.getServer().getPlayerManager().getPlayer(UUID.fromString(r.getAsJsonObject("credit").get("id").getAsString())) : null;
    if (p == null && r.has("credit")) {
      var owner = UUID.fromString(r.getAsJsonObject("credit").get("id").getAsString());
      var loaded = w.getEntity(owner); if (loaded instanceof ServerPlayerEntity present) p = present;
    }
    String key = "reward:" + r.get("id").getAsString();
    if (r.get("phase").getAsString().equals("pending") && p != null && p.getServerWorld() == w) {
      Vec3d facing = p.getRotationVec(1); double length = Math.hypot(facing.x, facing.z);
      if (length < .01) return;
      for (int distance = 3; distance <= 8; distance++) {
        var at = BlockPos.ofFloored(p.getX() + facing.x / length * distance, p.getY(), p.getZ() + facing.z / length * distance);
        if (!safe(w, at)) continue;
        r.addProperty("pos", at.asLong()); r.addProperty("phase", "placing"); checkpoint(w); break;
      }
    }
    if (r.get("phase").getAsString().equals("placing")) {
      checkpoint(w); // reservation must be durable even after a previous write failure
      var at = BlockPos.fromLong(r.get("pos").getAsLong()); if (!w.isChunkLoaded(at)) return;
      if (!receipts(w, at).contains(key,10)) {
        if (!safe(w, at)) { r.remove("pos"); r.addProperty("phase", "pending"); checkpoint(w); return; }
        if (!place(w,at,VillageBlocks.VICTORY)) return;
        var marker=(HostileMarkerBlockEntity)w.getBlockEntity(at);
        marker.identity(key,w.getRegistryKey().getValue().toString(),r.getAsJsonObject("credit").get("id").getAsString(),
            "Permanent victory!\n"+t.get("name").getAsString()+"\n"+r.getAsJsonObject("credit").get("name").getAsString());
        receipt(w, at, key);
      }
      flushReceipt(w, at, key); r.addProperty("phase", "placed"); checkpoint(w);
    }
    if (r.get("phase").getAsString().equals("placed")) {
      var at=BlockPos.fromLong(r.get("pos").getAsLong());
      if(w.isChunkLoaded(at)&&owns(w,at,key)){
        var marker=(HostileMarkerBlockEntity)w.getBlockEntity(at);
        if(!marker.shown){marker.shown=true;marker.markDirty();w.updateListeners(at,w.getBlockState(at),w.getBlockState(at),Block.NOTIFY_LISTENERS);flushReceipt(w,at,key);}
      }
      if(!r.get("message").getAsBoolean()){r.addProperty("message",true);checkpoint(w);}
    }
  }

  static boolean staged(JsonObject t, String id) {
    return t.has("hostileSites") && journal(t).has("spawn") && journal(t).getAsJsonObject("spawn").get("uuid").getAsString().equals(id);
  }
  static WorkerEntity foreman(ServerWorld w, JsonObject t) {
    try { var actor = spawn(w, t, null, w.getTime()); return actor != null && actor.role().equals("builder") ? actor : null; } catch (IOException ex) { status(t, ex); return null; }
  }

  static JsonObject replacementRecord(JsonObject t, JsonObject supplied) {
    var record = supplied.deepCopy();
    if (!journal(t).has("vacancies")) return record;
    JsonObject vacancy = null;
    for (var e : journal(t).getAsJsonArray("vacancies")) {
      var candidate = e.getAsJsonObject();
      if (candidate.has("role") && candidate.get("role").getAsString().equals("builder")) continue;
      if (candidate.has("bed") && candidate.get("bed").equals(record.get("bed"))) { vacancy=candidate; break; }
      if (vacancy==null && !candidate.has("bed")) vacancy=candidate;
    }
    if (vacancy!=null) {
      // A new actor inherits the assignment, never the deceased worker's Route
      // migration/team receipts, carried pack or native transaction provenance.
      for (String key : List.of("role","manual","name")) if(vacancy.has(key))record.add(key,vacancy.get(key).deepCopy());
      record.remove("slot");record.addProperty("replacement",true);record.add("replacementOf",vacancy.get("uuid").deepCopy());
    }
    return record;
  }

  /** New native actors start empty. Existing packs are never reconstructed from JSON. */
  static WorkerEntity spawn(ServerWorld w, JsonObject t, JsonObject resident, long now) throws IOException {
    if (journal(t) != null && journal(t).has("spawn")) return recoverSpawn(w, t);
    var at = point(w, t, now); if (at == null) return null;
    var actor = (resident == null ? VillageEntities.PILLAGER_BUILDER : VillageEntities.PILLAGER_RESIDENT).create(w);
    if (actor == null) return null;
    if (resident != null) resident = replacementRecord(t, resident);
    actor.membership(t); actor.role(resident == null ? "builder" : resident.has("role") ? resident.get("role").getAsString() : "citizen"); actor.setPersistent(); actor.setAiDisabled(true);
    actor.work.putLong("hostileSpawnAnchor", at.asLong());
    actor.refreshPositionAndAngles(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
    actor.setCustomName(Text.literal(resident == null ? "Pillager Foreman" : "Pillager Settler"));
    var op = new JsonObject(); op.addProperty("uuid", actor.getUuidAsString()); op.addProperty("pos", at.asLong()); op.addProperty("builder", resident == null); op.addProperty("role", actor.role());
    journal(t).add("spawn", op); journal(t).addProperty("nextSpawn", now + INTERVAL);
    if (resident == null) { actor.addCommandTag("living_villages.builder"); t.addProperty("builder", actor.getUuidAsString()); }
    else { actor.addCommandTag("living_villages.resident");
      actor.getBrain().remember(net.minecraft.entity.ai.brain.MemoryModuleType.HOME, GlobalPos.create(w.getRegistryKey(), BlockPos.fromLong(resident.get("bed").getAsLong())));
      resident.addProperty("uuid", actor.getUuidAsString()); t.getAsJsonArray("residents").add(resident); t.addProperty("lastResidentArrival", now); }
    checkpoint(w); // reserve identity BEFORE it can exist in a separate native entity file
    if (!w.spawnEntity(actor)) return null;
    return recoverSpawn(w, t);
  }

  static WorkerEntity recoverSpawn(ServerWorld w, JsonObject t) throws IOException {
    var j = journal(t); if (j == null || !j.has("spawn")) return null;
    var op = j.getAsJsonObject("spawn"); var id = UUID.fromString(op.get("uuid").getAsString());
    var at = BlockPos.fromLong(op.get("pos").getAsLong()); if (!w.isChunkLoaded(at)) return null;
    var entity = w.getEntity(id);
    if (entity == null) {
      checkpoint(w); // do not act on an in-memory reservation whose first write failed
      // Independent disk evidence is consulted before retrying a prepared spawn.
      var disk = GraveDisk.chunk(w, new ChunkPos(at), true);
      for (var e : disk.getList("Entities", 10)) if (((NbtCompound)e).containsUuid("UUID") && ((NbtCompound)e).getUuid("UUID").equals(id)) return null;
      if (!safe(w, at)) return null;
      var actor = (op.get("builder").getAsBoolean() ? VillageEntities.PILLAGER_BUILDER : VillageEntities.PILLAGER_RESIDENT).create(w);
      if (actor == null) return null;
      actor.setUuid(id); actor.membership(t); actor.role(op.get("role").getAsString());
      actor.setPersistent(); actor.setAiDisabled(true); actor.work.putLong("hostileSpawnAnchor", at.asLong()); actor.refreshPositionAndAngles(at.getX()+.5, at.getY(), at.getZ()+.5, 0, 0);
      if (op.get("builder").getAsBoolean()) actor.addCommandTag("living_villages.builder");
      else {
        actor.addCommandTag("living_villages.resident");
        for (var e : t.getAsJsonArray("residents")) { var r = e.getAsJsonObject();
          if (r.get("uuid").getAsString().equals(id.toString())) actor.getBrain().remember(net.minecraft.entity.ai.brain.MemoryModuleType.HOME, GlobalPos.create(w.getRegistryKey(), BlockPos.fromLong(r.get("bed").getAsLong())));
        }
      }
      if (!w.spawnEntity(actor)) return null; entity = actor;
    }
    if (!(entity instanceof WorkerEntity actor) || !actor.hostile()
        || !actor.settlement().equals(t.get("id").getAsString())) throw new IOException("Foreign reserved spawn identity");
    // Flush physical entity, then independently read and force its region bytes.
    FAULT.get().at("before-entity-flush");
    w.save(null, true, false);
    var saved = GraveDisk.chunk(w, actor.getChunkPos(), true); boolean found = false;
    for (var e : saved.getList("Entities", 10)) {
      var image = (NbtCompound) e;
      if (image.containsUuid("UUID") && image.getUuid("UUID").equals(id)
          && image.getString("living_villages:settlement").equals(t.get("id").getAsString())
          && image.getString("living_villages:faction").equals("pillager")
          && image.getString("living_villages:role").equals(op.get("role").getAsString())
          && image.getCompound("living_villages:work").contains("hostileSpawnAnchor", 4)
          && image.getCompound("living_villages:work").getLong("hostileSpawnAnchor") == at.asLong()) found = true;
    }
    if (!found) throw new IOException("Spawn receipt not durable; retry same reserved actor");
    FAULT.get().at("after-entity-flush");
    if (j.has("vacancies")) {
      var record = t.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject).filter(r -> r.get("uuid").getAsString().equals(id.toString())).findFirst().orElse(null);
      if (record != null) j.getAsJsonArray("vacancies").asList().removeIf(r -> {
        var vacancy=r.getAsJsonObject();
        return record.has("replacementOf") ? record.get("replacementOf").equals(vacancy.get("uuid"))
            : vacancy.has("bed") && record.has("bed") && vacancy.get("bed").equals(record.get("bed"));
      });
    }
    // Entity-load recovery releases the persisted staging flag after this checked commit.
    j.remove("spawn");
    try { checkpoint(w); } catch (IOException ex) { j.add("spawn", op); throw ex; }
    actor.work.remove("hostileSpawnAnchor"); actor.setAiDisabled(false); return actor;
  }

  static void status(JsonObject t, Exception ex) { t.addProperty("hostileStatus", "Hostile lifecycle waiting: " + ex.getMessage()); }
  private NativeHostileSites() {}
}

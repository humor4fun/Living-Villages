package com.humor4fun.livingvillages;

import com.humor4fun.livingvillages.mixin.GravePlayerSaveInvoker;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.*;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;
import net.minecraft.world.GameRules;

/** Native payload WAL owns graves. Blocks and guarded items are revocable projections. */
public final class GraveService {
  static final String GUARD = "living_villages:grave_staging",
      LEASE = "living_villages:grave/",
      RELEASED = "living_villages:grave_release_candidate",
      GENERATION = "living_villages:grave_generation/";
  private static final ThreadLocal<Set<UUID>> CANDIDATES = ThreadLocal.withInitial(Set::of);

  @FunctionalInterface
  interface JournalOpener {
    GraveJournal open(java.nio.file.Path file) throws IOException;
  }

  static final ThreadLocal<JournalOpener> JOURNAL_OPENER =
      ThreadLocal.withInitial(() -> GraveJournal::new);
  private static final Map<MinecraftServer, GraveJournal> JOURNALS = new WeakHashMap<>();
  private static final Set<MinecraftServer> FAILED = Collections.newSetFromMap(new WeakHashMap<>());

  static GraveJournal journal(ServerWorld w) throws IOException {
    var server = w.getServer();
    if (FAILED.contains(server))
      throw new IOException("Grave storage paused; repair storage and restart");
    var journal = JOURNALS.get(server);
    if (journal == null) {
      journal =
          JOURNAL_OPENER
              .get()
              .open(server.getSavePath(WorldSavePath.ROOT).resolve("living_villages/graves.nbt"));
      JOURNALS.put(server, journal);
    }
    return journal;
  }

  private static void failed(ServerWorld w, Exception error) {
    if (error instanceof GraveJournal.CapacityException) return;
    FAILED.add(w.getServer());
    LivingVillages.LOGGER.error(
        "Grave custody paused; preserve graves.nbt and repair storage before restart", error);
  }

  static NbtCompound record(ServerWorld w, String token) throws IOException {
    return journal(w).record(token);
  }

  private static String dimension(ServerWorld w) {
    return w.getRegistryKey().getValue().toString();
  }

  private static ServerWorld world(ServerWorld w, String dimension) {
    for (var candidate : w.getServer().getWorlds())
      if (dimension(candidate).equals(dimension)) return candidate;
    return null;
  }

  private static DefaultedList<ItemStack> inventory(ServerWorld w, NbtCompound r) {
    var items = DefaultedList.ofSize(54, ItemStack.EMPTY);
    Inventories.readNbt(r.getCompound("payload"), items, w.getRegistryManager());
    var decoded = new NbtCompound();
    Inventories.writeNbt(decoded, items, w.getRegistryManager());
    if (!decoded.getList("Items", 10).equals(r.getCompound("payload").getList("Items", 10)))
      throw new IllegalStateException(
          "Native grave payload did not round-trip exactly; preserve WAL");
    return items;
  }

  static NbtCompound payload(ServerWorld w, List<ItemStack> items) {
    var stacks = DefaultedList.ofSize(54, ItemStack.EMPTY);
    for (int i = 0; i < items.size(); i++) stacks.set(i, items.get(i).copy());
    var payload = new NbtCompound();
    Inventories.writeNbt(payload, stacks, w.getRegistryManager());
    var decoded = DefaultedList.ofSize(54, ItemStack.EMPTY);
    Inventories.readNbt(payload, decoded, w.getRegistryManager());
    for (int i = 0; i < 54; i++)
      if (!ItemStack.areEqual(stacks.get(i), decoded.get(i)))
        throw new IllegalStateException(
            "Native grave encoding lost a component; keep source inventory");
    return payload;
  }

  private static NbtCompound base(
      ServerWorld w, String token, String name, BlockPos death, NbtCompound payload) {
    var r = new NbtCompound();
    r.putString("token", token);
    r.putString("name", name);
    r.putString("dimension", dimension(w));
    r.putLong("death", death.asLong());
    r.put("payload", payload);
    return r;
  }

  public static void initialize() {
    net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register(
        (oldPlayer, newPlayer, alive) -> {
          var old = (GraveOwner) oldPlayer;
          ((GraveOwner) newPlayer).livingVillages$deathToken(old.livingVillages$deathToken());
          if (!alive) {
            old.livingVillages$restoreExperience(newPlayer);
            if (old.livingVillages$keepGraveInventory())
              newPlayer.getInventory().clone(oldPlayer.getInventory());
          }
        });
    PlayerBlockBreakEvents.BEFORE.register(
        (w, p, at, s, be) -> {
          if (!(be instanceof GraveBlockEntity grave)) return true;
          if (w instanceof ServerWorld sw && !release(sw, grave))
            p.sendMessage(
                Text.literal(
                    "Grave retained. Build dry footing nearby and load its chunks. If storage is"
                        + " paused, repair disk storage and restart."),
                false);
          return false;
        });
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register(
        (entity, w) -> {
          if (entity instanceof ItemEntity item) guard(item);
        });
    ServerTickEvents.END_SERVER_TICK.register(
        server -> {
          if (server.getTicks() % 20 == 0) recover(server.getOverworld());
        });
  }

  public static boolean capture(ServerPlayerEntity player) {
    var w = player.getServerWorld();
    if (w.getGameRules().getBoolean(GameRules.KEEP_INVENTORY) || player.getInventory().isEmpty())
      return false;
    var owner = (GraveOwner) player;
    var before = new ArrayList<ItemStack>();
    for (int i = 0; i < player.getInventory().size(); i++)
      before.add(player.getInventory().getStack(i).copy());
    boolean debitStarted = false;
    try {
      importLegacy(w);
      if (before.size() > 54)
        throw new IOException("Unsupported player inventory size; retained with player");
      var r =
          base(
              w,
              UUID.randomUUID().toString(),
              player.getName().getString(),
              player.getBlockPos(),
              payload(w, before));
      r.putString("phase", "capture");
      r.putUuid("owner", player.getUuid());
      journal(w).put(r); // Checked WAL comes BEFORE the native source debit.
      // This is an interference check, never a disk-ownership proof. A changed
      // source is still public because this operation has not debited it.
      if (w.getGameRules().getBoolean(GameRules.KEEP_INVENTORY) || !sameInventory(player, before)) {
        journal(w).remove(r.getString("token")); // Checked abort BEFORE any debit/token assignment.
        owner.livingVillages$keepGraveInventory(true);
        player.sendMessage(
            Text.literal(
                "Grave capture cancelled before transfer because its source changed. Current"
                    + " belongings stay with you."),
            false);
        return true;
      }
      owner.livingVillages$keepGraveInventory(false);
      debitStarted =
          true; // From here, only WAL/private custody; failure is NOT permission to restore.
      player.getInventory().clear();
      owner.livingVillages$deathToken(r.getString("token"));
      ((GravePlayerSaveInvoker) w.getServer().getPlayerManager())
          .livingVillages$saveGraveSource(player);
      if (!sourceReceipt(GraveDisk.player(w, player.getUuid()), r.getString("token")))
        throw new IOException("Player debit receipt was not saved");
      r.putString("phase", "grave");
      journal(w).put(r);
      materialize(w, r, player);
    } catch (GraveJournal.CapacityException full) {
      owner.livingVillages$keepGraveInventory(true);
      player.sendMessage(
          Text.literal(
              "Grave capacity is full. Your belongings stay with you; recover older graves first."),
          false);
    } catch (IOException | RuntimeException ex) {
      if (!debitStarted) owner.livingVillages$keepGraveInventory(true);
      // A save may have persisted the debit even if its force/read failed. Keep
      // the empty live inventory and debit token after ANY attempted debit.
      // Restart resolves the independently saved player receipt against the WAL;
      // no captured copy can escape to another public inventory meanwhile.
      failed(w, ex);
      player.sendMessage(
          Text.literal(
              "Grave storage needs repair. Your belongings remain in player or journal custody;"
                  + " restart after repairing storage."),
          false);
    }
    return true; // Never fall through to vanilla drops after a failed custody operation.
  }

  private static boolean sameInventory(ServerPlayerEntity player, List<ItemStack> snapshot) {
    if (player.getInventory().size() != snapshot.size()) return false;
    for (int i = 0; i < snapshot.size(); i++)
      if (!ItemStack.areEqual(player.getInventory().getStack(i), snapshot.get(i))) return false;
    return true;
  }

  static boolean sourceReceipt(NbtCompound player, String token) {
    return token.equals(player.getString("living_villages:death_token"));
  }

  /** Compatibility import commits once, before any PersistentState mirror is ignored. */
  private static void importLegacy(ServerWorld w) throws IOException {
    var store = journal(w);
    var root = store.snapshot();
    var imports = root.getCompound("imports");
    if (imports.getBoolean(dimension(w))) return;
    var pending = SettlementState.get(w).pendingGraves;
    // Validate before importing any record. Keep legacy raw metadata untouched.
    for (var element : pending) {
      if (!(element instanceof NbtCompound old)
          || !Set.of("reserved", "captured").contains(old.getString("phase"))
          || !old.contains("payload", 10)
          || !old.containsUuid("owner")
          || old.getString("token").isEmpty())
        throw new IOException("Unsupported legacy grave outbox; preserve raw records");
    }
    String progressKey = dimension(w) + "/imported";
    var seen = imports.getCompound(progressKey);
    boolean changed = false, complete = true;
    for (var element : pending) {
      var old = (NbtCompound) element;
      String token = old.getString("token");
      if (seen.getBoolean(token)) continue;
      if (root.getCompound("records").getKeys().size() >= GraveJournal.LIMIT) {
        complete = false;
        continue;
      }
      if (root.getCompound("records").contains(token))
        throw new IOException("Conflicting legacy grave token; preserve both sources");
      var r = old.copy();
      r.putString("dimension", dimension(w));
      // The old captured phase was NOT a checked player save. Both legacy
      // phases require the actual co-saved player debit receipt before custody.
      r.putString("phase", "capture");
      r.putBoolean("legacy", true);
      root.getCompound("legacy").putBoolean(token, true);
      if (old.contains("target")) {
        r.putLong("marker", old.getLong("target"));
        r.putString(
            "markerDimension",
            old.getString("dimension").isEmpty() ? dimension(w) : old.getString("dimension"));
      }
      root.getCompound("records").put(token, r);
      seen.putBoolean(token, true);
      changed = true;
    }
    if (complete) {
      imports.putBoolean(dimension(w), true);
      imports.remove(progressKey);
      changed = true;
    } else if (changed) imports.put(progressKey, seen);
    if (changed) store.commit(root);
  }

  static void recover(ServerWorld source) {
    try {
      for (var w : source.getServer().getWorlds()) importLegacy(w);
      var records = journal(source).snapshot().getCompound("records");
      for (String token : records.getKeys()) {
        var r = records.getCompound(token);
        var w = world(source, r.getString("dimension"));
        if (w == null) continue;
        String phase = r.getString("phase");
        if (phase.equals("capture")) {
          // No guessing from counts or a live entity. Source debit and receipt
          // share one player.dat; only its forced, decoded bytes resolve it.
          var saved = GraveDisk.player(w, r.getUuid("owner"));
          if (saved.isEmpty()) continue;
          if (!sourceReceipt(saved, token)) {
            journal(w).remove(token);
            continue;
          }
          r.putString("phase", "grave");
          journal(w).put(r);
          phase = "grave";
        }
        if (phase.equals("legacy")) {
          var at = BlockPos.fromLong(r.getLong("marker"));
          if (markerReceipt(
              GraveDisk.chunk(w, new ChunkPos(at), false), at, token, r.getString("generation"))) {
            r.putString("phase", "grave");
            journal(w).put(r);
            materialize(w, r, null);
          } else if (w.isChunkLoaded(at) && w.getBlockEntity(at) instanceof GraveBlockEntity g)
            adopt(w, g);
          continue;
        }
        if (phase.equals("grave"))
          materialize(
              w,
              r,
              r.containsUuid("owner")
                  ? w.getServer().getPlayerManager().getPlayer(r.getUuid("owner"))
                  : null);
        else if (phase.equals("staging") || phase.equals("native")) releaseRecord(w, r);
      }
    } catch (IOException | RuntimeException ex) {
      failed(source, ex);
    }
  }

  /** Existing native stones are sources until their co-serialized adoption receipt is proved. */
  private static NbtCompound adopt(ServerWorld w, GraveBlockEntity g) throws IOException {
    importLegacy(w);
    var store = journal(w);
    var r = g.token.isEmpty() ? null : store.record(g.token);
    if (r == null
        && !g.token.isEmpty()
        && store.snapshot().getCompound("legacy").getBoolean(g.token)) return null;
    if (r == null && !g.token.isEmpty())
      for (var level : w.getServer().getWorlds())
        for (var element : SettlementState.get(level).pendingGraves)
          if (element instanceof NbtCompound old && g.token.equals(old.getString("token")))
            throw new GraveJournal.CapacityException();
    if (r != null && g.journalOwned && !g.journalGeneration.equals(r.getString("generation")))
      throw new IOException(
          "Grave belongs to another journal generation; preserve native metadata");
    if (r != null
        && g.journalOwned
        && (!r.contains("marker")
            || r.getLong("marker") != g.getPos().asLong()
            || !r.getString("markerDimension").equals(dimension(w)))) return null;
    if (r != null
        && !g.journalOwned
        && r.contains("marker")
        && (r.getLong("marker") != g.getPos().asLong()
            || !r.getString("markerDimension").equals(dimension(w))))
      throw new IOException("Conflicting legacy grave identity; preserve native source");
    if (r == null && g.journalOwned) {
      if (!g.journalGeneration.equals(store.generation()))
        throw new IOException(
            "Managed grave found without its original WAL; preserve marker for repair");
      return null;
    } // Retired/stale projection has no payload authority.
    if (r == null) {
      // A failed legacy adoption may restart from the old marker with no token.
      for (var element : store.snapshot().getCompound("records").getKeys()) {
        var candidate = store.record(element);
        if (candidate.getString("phase").equals("legacy")
            && candidate.getString("dimension").equals(dimension(w))
            && candidate.getLong("marker") == g.getPos().asLong()) {
          r = candidate;
          break;
        }
      }
    }
    if (r == null && !g.journalOwned && g.isEmpty()) return null;
    if (r == null) {
      String token = g.token.isEmpty() ? UUID.randomUUID().toString() : g.token;
      var items = new ArrayList<ItemStack>();
      for (int i = 0; i < g.size(); i++) items.add(g.getStack(i).copy());
      r = base(w, token, g.owner, g.getPos(), payload(w, items));
      r.putString("phase", "legacy");
      r.putBoolean("legacy", true);
      r.putLong("marker", g.getPos().asLong());
      r.putString("markerDimension", dimension(w));
      r.putString("labelDeath", g.death);
      store.put(r);
    }
    if (r.getString("phase").equals("legacy")) {
      g.token = r.getString("token");
      g.journalGeneration = r.getString("generation");
      g.adoptionReceipt = g.token;
      g.markDirty();
      w.getChunkManager().save(true); // A request, not evidence.
      var saved = GraveDisk.chunk(w, new ChunkPos(g.getPos()), false);
      if (!markerReceipt(saved, g.getPos(), g.token, g.journalGeneration))
        throw new IOException("Legacy adoption receipt not durable");
      r.putString("phase", "grave");
      store.put(r);
    }
    g.journalOwned = true;
    g.journalGeneration = r.getString("generation");
    g.ready = true;
    g.markDirty();
    return r;
  }

  static boolean markerReceipt(NbtCompound chunk, BlockPos pos, String token, String generation) {
    for (var element : chunk.getList("block_entities", 10)) {
      var be = (NbtCompound) element;
      if (be.getInt("x") == pos.getX()
          && be.getInt("y") == pos.getY()
          && be.getInt("z") == pos.getZ()
          && token.equals(be.getString("adoptionReceipt"))
          && generation.equals(be.getString("journalGeneration"))) return true;
    }
    return false;
  }

  /** Called BEFORE WorldChunk mutates/removes the old block. Failed legacy IO vetoes it. */
  public static boolean mayRemove(ServerWorld w, GraveBlockEntity g) {
    if (!g.ready && !g.journalOwned && g.isEmpty()) return true;
    try {
      adopt(w, g);
      return true;
    } catch (IOException | RuntimeException ex) {
      failed(w, ex);
      return false;
    }
  }

  private static boolean materialize(ServerWorld source, NbtCompound r, ServerPlayerEntity player)
      throws IOException {
    var w = r.contains("markerDimension") ? world(source, r.getString("markerDimension")) : source;
    if (w == null) return false;
    BlockPos at = r.contains("marker") ? BlockPos.fromLong(r.getLong("marker")) : null;
    if (at != null && !w.isChunkLoaded(at)) return false;
    if (at != null
        && !w.getBlockState(at).isAir()
        && (!(w.getBlockEntity(at) instanceof GraveBlockEntity g)
            || !g.token.equals(r.getString("token")))) at = null;
    if (at == null) {
      at = safe(w, BlockPos.fromLong(r.getLong("death")));
      if (at == null && player != null && player.isAlive()) {
        w = player.getServerWorld();
        at = safe(w, player.getBlockPos());
      }
      if (at == null) return false;
      r.putLong("marker", at.asLong());
      r.putString("markerDimension", dimension(w));
      journal(source).put(r);
    }
    if (w.getBlockState(at).isAir())
      w.setBlockState(at, VillageBlocks.GRAVE.getDefaultState(), Block.NOTIFY_ALL);
    if (!(w.getBlockEntity(at) instanceof GraveBlockEntity g)) return false;
    g.token = r.getString("token");
    g.journalGeneration = r.getString("generation");
    g.owner = r.getString("name");
    g.journalOwned = true;
    g.ready = true;
    g.death =
        r.contains("labelDeath")
            ? r.getString("labelDeath")
            : "Original death: "
                + r.getString("dimension")
                + " "
                + BlockPos.fromLong(r.getLong("death")).toShortString();
    g.clear();
    g.markDirty();
    w.getChunkManager().markForUpdate(at);
    return true; // WAL retained: a missing/unsaved projection never loses custody.
  }

  static ItemStack projectedStack(GraveBlockEntity g, int slot) {
    if (!(g.getWorld() instanceof ServerWorld w)) return ItemStack.EMPTY;
    try {
      var r = record(w, g.token);
      return r != null
              && r.getString("phase").equals("grave")
              && r.getLong("marker") == g.getPos().asLong()
              && r.getString("markerDimension").equals(dimension(w))
          ? inventory(w, r).get(slot).copy()
          : ItemStack.EMPTY;
    } catch (IOException | RuntimeException ex) {
      return ItemStack.EMPTY;
    }
  }

  private static BlockPos safe(ServerWorld w, BlockPos center) {
    if (!w.isInBuildLimit(center)) return null;
    for (int radius = 0; radius <= 4; radius++)
      for (int dy = 0; dy <= 3; dy++)
        for (int x = -radius; x <= radius; x++)
          for (int z = -radius; z <= radius; z++) {
            if (radius > 0 && Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
            BlockPos p = center.add(x, dy, z);
            if (w.isChunkLoaded(p)
                && w.isInBuildLimit(p)
                && w.getBlockState(p).isAir()
                && w.getBlockEntity(p) == null) return p;
          }
    return null;
  }

  static BlockPos releaseSpot(ServerWorld w, BlockPos center) {
    for (int dy : new int[] {0, -1, 1, -2, 2})
      for (int radius = 0; radius <= 4; radius++)
        for (int x = -radius; x <= radius; x++)
          for (int z = -radius; z <= radius; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
            var p = center.add(x, dy, z);
            if (!w.isInBuildLimit(p) || !w.isChunkLoaded(p) || !w.isChunkLoaded(p.down())) continue;
            var feet = w.getBlockState(p);
            var floor = w.getBlockState(p.down());
            if ((feet.isAir() || feet.isOf(VillageBlocks.GRAVE))
                && w.getBlockState(p.up()).isAir()
                && floor.isSideSolidFullSquare(w, p.down(), Direction.UP)
                && floor.getFluidState().isEmpty()
                && !floor.isOf(VillageBlocks.GRAVE)
                && !floor.isOf(Blocks.MAGMA_BLOCK)
                && !floor.isOf(Blocks.CACTUS)
                && !floor.isOf(Blocks.CAMPFIRE)
                && !floor.isOf(Blocks.SOUL_CAMPFIRE)) return p;
          }
    return null;
  }

  static boolean release(ServerWorld w, GraveBlockEntity grave) {
    try {
      var r = adopt(w, grave);
      if (r == null) {
        grave.clear();
        w.removeBlock(grave.getPos(), false);
        return true;
      }
      if (r.getString("phase").equals("grave")
          && inventory(w, r).stream().allMatch(ItemStack::isEmpty)) {
        journal(w).remove(r.getString("token"));
        w.removeBlock(grave.getPos(), false);
        return true;
      }
      if (r.getString("phase").equals("grave")) {
        var drop = releaseSpot(w, grave.getPos());
        if (drop == null) return false;
        r.putString("phase", "staging");
        r.putLong("drop", drop.asLong());
        r.putString("releaseDimension", dimension(w));
        var ids = new NbtCompound();
        var items = inventory(w, r);
        for (int i = 0; i < items.size(); i++)
          if (!items.get(i).isEmpty()) ids.putUuid("item" + i, UUID.randomUUID());
        r.put("entities", ids);
        journal(w).put(r);
      }
      return releaseRecord(w, r);
    } catch (IOException | RuntimeException ex) {
      failed(w, ex);
      return false;
    }
  }

  private static String lease(NbtCompound r, int slot) {
    return LEASE + r.getString("token") + "/" + slot;
  }

  static boolean persistedEntities(
      ServerWorld w, NbtCompound r, NbtCompound chunk, boolean guarded) {
    var items = inventory(w, r);
    var receipts = r.getCompound("entities");
    var entities = chunk.getList("Entities", 10);
    var drop = BlockPos.fromLong(r.getLong("drop"));
    var pos = new ChunkPos(drop);
    int[] savedPos = chunk.getIntArray("Position");
    if (savedPos.length != 2 || savedPos[0] != pos.x || savedPos[1] != pos.z) return false;
    var unique = new HashSet<UUID>();
    for (String key : receipts.getKeys()) {
      if (!key.matches("item([0-9]|[1-4][0-9]|5[0-3])")
          || !receipts.containsUuid(key)
          || !unique.add(receipts.getUuid(key))) return false;
    }
    for (int i = 0; i < 54; i++) {
      String key = "item" + i;
      if (items.get(i).isEmpty() != !receipts.containsUuid(key)) return false;
      if (!receipts.containsUuid(key)) continue;
      NbtCompound match = null;
      for (var element : entities) {
        var e = (NbtCompound) element;
        if (e.containsUuid("UUID") && e.getUuid("UUID").equals(receipts.getUuid(key))) {
          match = e;
          break;
        }
      }
      if (match == null
          || !match.getString("id").equals("minecraft:item")
          || match.getBoolean("Invulnerable") != guarded
          || match.getBoolean("NoGravity") != guarded
          || match.getShort("PickupDelay") != (guarded ? 32767 : 10)
          || match.getShort("Age") != (guarded ? -32768 : 0)
          || match.getList("Pos", 6).size() != 3
          || match.getList("Pos", 6).getDouble(0) != drop.getX() + .5
          || match.getList("Pos", 6).getDouble(1) != drop.getY() + .2
          || match.getList("Pos", 6).getDouble(2) != drop.getZ() + .5
          || match.getList("Tags", 8).contains(NbtString.of(GUARD)) != guarded
          || !guarded && !match.getList("Tags", 8).contains(NbtString.of(RELEASED))
          || !match.getList("Tags", 8).contains(NbtString.of(lease(r, i)))
          || !match
              .getList("Tags", 8)
              .contains(NbtString.of(GENERATION + r.getString("generation")))
          || !ItemStack.areEqual(
              items.get(i),
              ItemStack.fromNbt(w.getRegistryManager(), match.getCompound("Item"))
                  .orElse(ItemStack.EMPTY))) return false;
    }
    return true;
  }

  private static boolean releaseRecord(ServerWorld source, NbtCompound r) throws IOException {
    var w = world(source, r.getString("releaseDimension"));
    if (w == null) return false;
    var drop = BlockPos.fromLong(r.getLong("drop"));
    if (!w.shouldTickEntity(drop)) return false;
    var ids = r.getCompound("entities");
    var items = inventory(w, r);
    if (!drop.equals(releaseSpot(w, drop))) return false;
    for (int i = 0; i < 54; i++) {
      if (!ids.containsUuid("item" + i)) continue;
      var id = ids.getUuid("item" + i);
      var existing = w.getEntity(id);
      if (existing != null) {
        if (!(existing instanceof ItemEntity item)
            || !item.getCommandTags().contains(lease(r, i))
            || !item.getCommandTags().contains(GENERATION + r.getString("generation"))
            || !ItemStack.areEqual(items.get(i), item.getStack()))
          throw new IOException("Conflicting native grave projection; retain WAL");
        item.addCommandTag(GUARD);
        lock(item);
        continue;
      }
      var item =
          new ItemEntity(
              w,
              drop.getX() + .5,
              drop.getY() + .2,
              drop.getZ() + .5,
              items.get(i).copy(),
              0,
              0,
              0);
      item.setUuid(id);
      item.addCommandTag(GUARD);
      item.addCommandTag(lease(r, i));
      item.addCommandTag(GENERATION + r.getString("generation"));
      lock(item);
      if (!w.spawnEntity(item)) return false;
    }
    if (r.getString("phase").equals("staging")) {
      w.save(null, true, false); // Request native entity IO, then independently prove bytes.
      var saved = GraveDisk.chunk(w, new ChunkPos(drop), true);
      if (!persistedEntities(w, r, saved, true)) return false;
      r.putString("nativeProof", proof(saved));
      r.putString("phase", "native");
      journal(w).put(r);
    }
    if (!r.getString("phase").equals("native") || r.getString("nativeProof").length() != 64)
      throw new IOException("No checked native handoff proof");
    // Serialize public candidates WITHOUT unlocking live entities. A restarted
    // candidate is still private whenever its WAL record exists. The native
    // serializer runs synchronously before EntityChunkDataAccess queues IO.
    var candidates = new HashSet<UUID>();
    for (String key : ids.getKeys()) candidates.add(ids.getUuid(key));
    CANDIDATES.set(candidates);
    try {
      w.save(null, true, false);
    } finally {
      CANDIDATES.remove();
    }
    if (!persistedEntities(w, r, GraveDisk.chunk(w, new ChunkPos(drop), true), false)) return false;
    // Checked removal is the only native handoff commit. Before this succeeds,
    // every missing UUID is recreated from the WAL, in BOTH active phases.
    // Preserve the candidate stamp in subsequent autosaves even if retirement's
    // rename happened but its directory force failed. A fresh WAL read then
    // selects private ownership (record exists) or native ownership (absent).
    for (int i = 0; i < 54; i++)
      if (ids.containsUuid("item" + i)
          && w.getEntity(ids.getUuid("item" + i)) instanceof ItemEntity item)
        item.addCommandTag(RELEASED);
    journal(w).remove(r.getString("token"));
    for (int i = 0; i < 54; i++)
      if (ids.containsUuid("item" + i)
          && w.getEntity(ids.getUuid("item" + i)) instanceof ItemEntity item)
        if (item.getCommandTags().contains(lease(r, i))) unlock(item);
    var markerWorld = world(w, r.getString("markerDimension"));
    if (markerWorld != null && r.contains("marker")) {
      var at = BlockPos.fromLong(r.getLong("marker"));
      if (markerWorld.isChunkLoaded(at)
          && markerWorld.getBlockEntity(at) instanceof GraveBlockEntity g
          && g.token.equals(r.getString("token"))) markerWorld.removeBlock(at, false);
    }
    return true;
  }

  static String proof(NbtCompound saved) throws IOException {
    var bytes = new java.io.ByteArrayOutputStream();
    NbtIo.writeCompound(saved, new java.io.DataOutputStream(bytes));
    try {
      return java.util.HexFormat.of()
          .formatHex(
              java.security.MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
    } catch (java.security.NoSuchAlgorithmException ex) {
      throw new IOException(ex);
    }
  }

  private static void lock(ItemEntity item) {
    // GUARD is the consumer-visible authority barrier, including hoppers which
    // ignore pickup delay. Fail-closed must restore this tag on public candidates.
    item.addCommandTag(GUARD);
    item.setPickupDelayInfinite();
    item.setNeverDespawn();
    item.setInvulnerable(true);
    item.setNoGravity(true);
    item.setVelocity(0, 0, 0);
  }

  private static void unlock(ItemEntity item) {
    item.removeCommandTag(GUARD);
    item.removeCommandTag(RELEASED);
    item.getCommandTags().stream()
        .filter(t -> t.startsWith(LEASE) || t.startsWith(GENERATION))
        .toList()
        .forEach(item::removeCommandTag);
    item.setInvulnerable(false);
    item.setNoGravity(false);
    var nativeData = new NbtCompound();
    item.writeCustomDataToNbt(nativeData);
    nativeData.putShort("Age", (short) 0);
    item.readCustomDataFromNbt(nativeData);
    item.setToDefaultPickupDelay();
  }

  public static void serializeCandidate(ItemEntity item, NbtCompound data) {
    if (!CANDIDATES.get().contains(item.getUuid())) return;
    data.putBoolean("Invulnerable", false);
    data.putBoolean("NoGravity", false);
    data.putShort("Age", (short) 0);
    data.putShort("PickupDelay", (short) 10);
    var tags = data.getList("Tags", 8).copy();
    tags.removeIf(tag -> tag.asString().equals(GUARD));
    if (!tags.contains(NbtString.of(RELEASED))) tags.add(NbtString.of(RELEASED));
    data.put("Tags", tags);
  }

  public static boolean mayCollect(ItemEntity item) {
    guard(item);
    // A remaining lease is private even if a tag-cap/interference prevented
    // adding GUARD. Successful verification/unlock removes both markers.
    return !item.getCommandTags().contains(GUARD)
        && item.getCommandTags().stream().noneMatch(t -> t.startsWith(LEASE));
  }

  public static void guard(ItemEntity item) {
    if (!(item.getWorld() instanceof ServerWorld w)
        || !item.getCommandTags().contains(GUARD)
            && item.getCommandTags().stream().noneMatch(t -> t.startsWith(LEASE))) return;
    lock(item);
    try {
      String tag =
          item.getCommandTags().stream().filter(t -> t.startsWith(LEASE)).findFirst().orElse("");
      String[] fields = tag.substring(Math.min(tag.length(), LEASE.length())).split("/");
      if (fields.length != 2)
        throw new IOException("Unrecognized legacy staged grave; preserve entity");
      var store = journal(w);
      if (!item.getCommandTags().contains(GENERATION + store.generation()))
        throw new IOException(
            "Native projection belongs to missing/different WAL generation; preserve entity");
      var r = record(w, fields[0]);
      int slot = Integer.parseInt(fields[1]);
      if (r == null) {
        if (item.getCommandTags().contains(RELEASED)) unlock(item);
        else item.discard();
        return;
      }
      if (slot < 0
          || slot >= 54
          || !r.getCompound("entities").containsUuid("item" + slot)
          || !item.getUuid().equals(r.getCompound("entities").getUuid("item" + slot))) {
        item.discard();
        return;
      }
      if (!Set.of("staging", "native").contains(r.getString("phase")))
        throw new IOException("Projection has no release intent; preserve WAL");
      {
        item.addCommandTag(GUARD);
        lock(item);
        var p = BlockPos.fromLong(r.getLong("drop"));
        item.refreshPositionAndAngles(p.getX() + .5, p.getY() + .2, p.getZ() + .5, 0, 0);
      }
    } catch (IOException | RuntimeException ex) {
      lock(item);
      failed(w, ex);
    }
  }
}

package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.*;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.entity.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.*;

/** Existing company convoys, deliberately separate from Trader/CaravanCrew service contracts. */
public final class Caravans {
  private static final Map<ServerWorld, Map<String, CaravanJournal>> fleets = new WeakHashMap<>();
  private static final Map<ServerWorld, Map<String, String>> pauses = new WeakHashMap<>();

  static Path directory(ServerWorld w) {
    var dim = w.getRegistryKey().getValue();
    return w.getServer()
        .getSavePath(WorldSavePath.ROOT)
        .resolve("living_villages/caravans")
        .resolve(dim.getNamespace())
        .resolve(dim.getPath());
  }

  static Map<String, CaravanJournal> fleet(ServerWorld w) throws IOException {
    if (fleets.containsKey(w)) return fleets.get(w);
    var found = new LinkedHashMap<String, CaravanJournal>();
    var directory = directory(w);
    if (Files.exists(directory))
      try (var files = Files.list(directory)) {
        var names =
            files
                .filter(
                    f ->
                        f.getFileName().toString().endsWith(".nbt")
                            || f.getFileName().toString().endsWith(".nbt.initialized"))
                .map(f -> f.getFileName().toString().replace(".initialized", ""))
                .distinct()
                .sorted()
                .toList();
        if (names.size() > 100000)
          throw new IOException("Convoy archive maintenance needed; preserve all authority files");
        for (String name : names) {
          String id = name.substring(0, name.length() - 4);
          UUID.fromString(id);
          var j = CaravanJournal.open(directory.resolve(name), null);
          if (!j.read().getUuid("id").toString().equals(id))
            throw new IOException("Convoy filename/authority mismatch");
          found.put(id, j);
        }
      }
    fleets.put(w, found);
    return found;
  }

  static CaravanJournal journal(ServerWorld w, String id) throws IOException {
    var journal = fleet(w).get(id);
    if (journal == null) throw new IOException("Original convoy authority is missing");
    return journal;
  }

  static void manifest(CaravanJournal j, NbtCompound m) throws IOException {
    var r = j.read();
    r.put("manifest", m.copy());
    j.write(r);
  }

  static NbtCompound manifest(CaravanJournal j) throws IOException {
    return j.read().getCompound("manifest");
  }

  static JsonObject town(ServerWorld w, String id) {
    return WorkerRoutes.find(SettlementState.get(w).towns, id);
  }

  public static void initialize() {
    CaravanCustody.initialize();
    ServerTickEvents.END_WORLD_TICK.register(Caravans::tick);
    ServerLivingEntityEvents.AFTER_DEATH.register(
        (entity, source) -> {
          if (!(entity.getWorld() instanceof ServerWorld w)) return;
          String id =
              entity instanceof CaravanCrewEntity c
                  ? c.convoy
                  : entity instanceof CaravanPackEntity p ? p.convoy : "";
          if (id.isEmpty()) return;
          try {
            var j = journal(w, id);
            var m = manifest(j);
            for (var e : m.getList("members", 10)) {
              var member = (NbtCompound) e;
              if (member.getUuid("uuid").equals(entity.getUuid())) member.putBoolean("dead", true);
            }
            manifest(j, m);
          } catch (IOException | RuntimeException ex) {
            pause(w, id, ex);
          }
        });
  }

  static void pause(ServerWorld w, String id, Exception ex) {
    pauses
        .computeIfAbsent(w, k -> new HashMap<>())
        .put(id, ex.getMessage() == null ? ex.toString() : ex.getMessage());
  }

  public static String describe(ServerWorld w, String id) {
    try {
      var m = manifest(journal(w, id));
      return "Convoy "
          + id
          + " · "
          + m.getString("phase")
          + " · waypoint "
          + m.getInt("cursor")
          + "/"
          + m.getLongArray("points").length
          + " · cargo owner "
          + m.getString("owner")
          + " · "
          + pauses.getOrDefault(w, Map.of()).getOrDefault(id, "Following loaded verified roads");
    } catch (IOException | RuntimeException ex) {
      return "Convoy paused: " + ex.getMessage();
    }
  }

  public static List<String> descriptions(ServerWorld w) {
    try {
      return fleet(w).entrySet().stream()
          .filter(
              e -> {
                try {
                  return !manifest(e.getValue()).getBoolean("archived");
                } catch (IOException ex) {
                  return true;
                }
              })
          .map(e -> describe(w, e.getKey()))
          .toList();
    } catch (IOException | RuntimeException ex) {
      return List.of("Convoy authority paused: " + ex.getMessage());
    }
  }

  static boolean walkable(ServerWorld w, BlockPos at) {
    if (!w.isChunkLoaded(at) || at.getY() < w.getBottomY() + 1 || at.getY() >= w.getTopY() - 2)
      return false;
    var floor = w.getBlockState(at.down());
    return w.getBlockState(at).isAir()
        && w.getBlockState(at.up()).isAir()
        && floor.getFluidState().isEmpty()
        && (floor.isSolidBlock(w, at.down()) || floor.isOf(Blocks.DIRT_PATH))
        && !floor.isOf(Blocks.MAGMA_BLOCK)
        && !floor.isOf(Blocks.CAMPFIRE)
        && !floor.isOf(Blocks.SOUL_CAMPFIRE)
        && !FactionCustody.removalPending(w, at)
        && !FactionCustody.removalPending(w, at.down());
  }

  static Set<Integer> dead(NbtCompound m) {
    var result = new HashSet<Integer>();
    var members = m.getList("members", 10);
    for (int i = 0; i < members.size(); i++)
      if (members.getCompound(i).getBoolean("dead")) result.add(i);
    return result;
  }

  static List<MobEntity> actors(ServerWorld w, NbtCompound m) throws IOException {
    var result = new ArrayList<MobEntity>();
    for (var e : m.getList("members", 10)) {
      var member = (NbtCompound) e;
      if (member.getBoolean("dead")) continue;
      var entity = w.getEntity(member.getUuid("uuid"));
      if (!(entity instanceof CaravanCrewEntity || entity instanceof CaravanPackEntity)
          || !entity.isAlive())
        throw new IOException("Load original crew/pack IDs; unobserved absence is not a death");
      result.add((MobEntity) entity);
    }
    return result;
  }

  static void stop(ServerWorld w, NbtCompound m) {
    for (var e : m.getList("members", 10)) {
      var entity = w.getEntity(((NbtCompound) e).getUuid("uuid"));
      if (entity instanceof MobEntity mob) mob.getNavigation().stop();
    }
  }

  /** Explicit charter uses the existing versioned company production rule. */
  public static String dispatch(ServerWorld w, String origin, List<String> legs)
      throws IOException {
    return dispatch(w, origin, legs, UUID.randomUUID(), false, 0, true);
  }

  static String dispatch(
      ServerWorld w, String origin, List<String> legs, UUID uuid, boolean supply, int allowance)
      throws IOException {
    return dispatch(w, origin, legs, uuid, supply, allowance, false);
  }

  static String dispatch(
      ServerWorld w, String origin, List<String> legs, UUID uuid, boolean supply, int allowance,
      boolean production) throws IOException {
    if (fleet(w).containsKey(uuid.toString())) return uuid.toString();
    var f = fleet(w);
    if (f.values().stream()
            .filter(
                j -> {
                  try {
                    return !manifest(j).getBoolean("archived");
                  } catch (IOException ex) {
                    throw new IllegalStateException(ex);
                  }
                })
            .count()
        >= CaravanRules.RECORDS)
      throw new IOException(
          "Convoy retained record capacity reached; preserve checked receipt history");
    int active = 0;
    for (var j : f.values()) if (!manifest(j).getBoolean("cleaned")) active++;
    if (active >= CaravanRules.ACTIVE)
      throw new IOException("Four convoys are active; finish/recover one first");
    var path = CaravanItinerary.connect(WorkerRoutes.rows(w, "roads"), legs, origin);
    var from = town(w, origin);
    var to = town(w, path.target());
    if (!CaravanRules.eligible(from) || !CaravanProduction.active(from)
        || !CaravanProduction.active(to)
        || !supply && !CaravanRules.eligible(to))
      throw new IOException(
          "Both charter towns need four completed additions and an active recipient");
    for (var j : f.values()) {
      var old = manifest(j);
      boolean shares = old.getList("legs", 8).stream().anyMatch(e -> legs.contains(e.asString()));
      if (shares
          && (!old.getBoolean("cleaned")
              || w.getTime() - old.getLong("started") < CaravanRules.INTERVAL))
        throw new IOException("Route is occupied or waiting ten running-world minutes");
    }
    NbtCompound reservedProductionProof = null;
    if (production && supply) {
      var authority = CaravanProduction.read(w);
      if (!FactionCustody.decode(Files.readAllBytes(CaravanProduction.path(w))).equals(authority))
        throw new IOException("Original support authority externally changed; preserve reservation");
      var pending = authority.getCompound("sources").getCompound(origin).getCompound("pending");
      if (!pending.containsUuid("id") || !pending.getUuid("id").equals(uuid)
          || pending.getInt("issuanceVersion") != 1 || pending.getInt("amount") != allowance
          || allowance < CaravanProduction.MIN_SHIPMENT
          || !pending.getList("legs", 8).stream().map(NbtElement::asString).toList().equals(legs))
        throw new IOException("Support issuance requires its original checked production reservation");
      reservedProductionProof = pending.copy();
      reservedProductionProof.putString("sha256", CaravanCustody.hash(authority));
    }
    var start = path.points().getFirst();
    if (!walkable(w, start))
      throw new IOException("Load/clear supported origin road cells before chartering");
    var sources = new NbtList();
    var stacks = new ArrayList<NativeStoreCustody.Slot>();
    if (!production && from.has("stores"))
      for (var e : from.getAsJsonArray("stores")) {
        var at = BlockPos.fromLong(e.getAsLong());
        if (!w.isChunkLoaded(at)) continue;
        for (var s : NativeStoreCustody.slots(w, at))
          if (!s.inventory().getStack(s.index()).isEmpty()
              && !FactionCustody.reserved(s.inventory(), s.index())
              && stacks.stream()
                  .noneMatch(old -> old.entity() == s.entity() && old.index() == s.index()))
            stacks.add(s);
      }
    long recipeSeed = CaravanEconomy.seed(uuid.toString());
    var palette = production ? CaravanEconomy.palette(w, from) : null;
    int chests = production ? CaravanEconomy.bags(recipeSeed) : Math.min(5, stacks.size() / 27);
    if (chests == 0)
      throw new IOException(
          "Linked source stores need at least 27 real occupied cargo slots; source remains freely"
              + " accessible");
    var root = new NbtCompound();
    root.putInt("version", 1);
    root.putUuid("id", uuid);
    root.put("operations", new NbtCompound());
    var m = new NbtCompound();
    if (production) {
      var issue = new NbtCompound();
      issue.putInt("version", 1);
      issue.putString("funding", supply ? "support" : "merchant");
      issue.putUuid("id", uuid);
      issue.putLong("seed", recipeSeed);
      issue.putInt("allowance", allowance);
      if (reservedProductionProof != null) issue.put("reservationProof", reservedProductionProof);
      issue.putString("palette", NativeCatalog.JSON.toJson(palette));
      issue.putString("pool", NativeCatalog.JSON.toJson(CaravanEconomy.pool(palette)));
      m.put("issuance", issue);
    }
    m.putString("origin", origin);
    m.putString("target", path.target());
    m.putString("phase", "forming");
    m.putString("owner", "");
    m.putBoolean("supply", supply);
    m.putInt("reservedProduction", allowance);
    m.putInt("chests", chests);
    m.putLong("started", w.getTime());
    m.putInt("cursor", 0);
    m.putBoolean("charter", NativeFactions.hostile(from));
    var roadIds = new NbtList();
    legs.forEach(id -> roadIds.add(NbtString.of(id)));
    m.put("legs", roadIds);
    m.putLongArray("points", path.points().stream().mapToLong(BlockPos::asLong).toArray());
    var members = new NbtList();
    for (int i = 0; i < 10; i++) {
      var member = new NbtCompound();
      member.putUuid("uuid", UUID.randomUUID());
      member.putString("role", CaravanRules.ROSTER.get(i));
      member.putInt("cursor", 0);
      members.add(member);
    }
    m.put("members", members);
    m.put("sources", sources);
    root.put("manifest", m);
    var j = CaravanJournal.open(directory(w).resolve(uuid + ".nbt"), root);
    f.put(uuid.toString(), j);
    var custody = new CaravanCustody(w, j);
    if (!production)
      for (int i = 0; i < chests * 27; i++) sources.add(custody.blockAddress(stacks.get(i)));
    // Source identity pinning precedes publication of the manifest selection; no cargo moved yet.
    m.put("sources", sources);
    manifest(j, m);
    form(w, j);
    return uuid.toString();
  }

  static void form(ServerWorld w, CaravanJournal j) throws IOException {
    var m = manifest(j);
    var start = BlockPos.fromLong(m.getLongArray("points")[0]);
    if (!walkable(w, start))
      throw new IOException("Load/repair the supported origin road before forming");
    var members = m.getList("members", 10);
    String id = j.read().getUuid("id").toString();
    for (int i = 0; i < 10; i++) {
      var member = members.getCompound(i);
      var existing = w.getEntity(member.getUuid("uuid"));
      if (existing != null) continue;
      if (member.getBoolean("spawned"))
        throw new IOException("Load original assembly actor; never respawn an unloaded ID");
      // Commit the intended ID before spawn. Checked entity publication precedes spawned marker.
      MobEntity actor;
      if (i < 8) {
        var crew = VillageEntities.CARAVAN_CREW.create(w);
        crew.company(id, member.getString("role"), m.getBoolean("charter"));
        actor = crew;
      } else {
        var pack = VillageEntities.CARAVAN_PACK.create(w);
        pack.convoy = id;
        pack.bags((m.getInt("chests") + (i == 8 ? 1 : 0)) / 2);
        pack.setHasChest(false);
        pack.setVariant(
            m.getBoolean("charter")
                ? net.minecraft.entity.passive.LlamaEntity.Variant.GRAY
                : net.minecraft.entity.passive.LlamaEntity.Variant.CREAMY);
        actor = pack;
      }
      actor.setUuid(member.getUuid("uuid"));
      actor.refreshPositionAndAngles(start.getX() + .5, start.getY(), start.getZ() + .5, 0, 0);
      if (!w.spawnEntity(actor))
        throw new IOException("Native convoy spawn refused; retained manifest waits");
      RouteEntityIO.persist(w, actor, CaravanCustody.NONE, null);
      member.putBoolean("spawned", true);
      manifest(j, m);
    }
    var custody = new CaravanCustody(w, j);
    var sources = m.getList("sources", 10);
    if (!m.contains("issuance", 10) && sources.size() != m.getInt("chests") * 27)
      throw new IOException("Original source selection incomplete; cancel to recover assembly");
    int advanced = 0;
    for (int i = 0; i < m.getInt("chests") * 27; i++) {
      int bag = i / 27, slot = (bag / 2) * 27 + i % 27;
      var pack = (CaravanPackEntity) w.getEntity(members.getCompound(8 + bag % 2).getUuid("uuid"));
      String op = "load-" + i;
      if (!j.read().getCompound("operations").contains(op)) {
        if (advanced++ >= 1) return;
        if (m.contains("issuance", 10)) custody.issue(op, i, CaravanCustody.packAddress(pack, slot));
        else custody.begin(op, sources.getCompound(i), CaravanCustody.packAddress(pack, slot));
      }
      settle(custody, op, false);
      if (!custody.op(op).getString("phase").equals("done"))
        throw new IOException(
            "Cargo load paused; source changed before checked debit. Cancel for physical recovery");
    }
    m = manifest(j);
    m.putString("phase", "travelling");
    manifest(j, m);
  }

  static void settle(CaravanCustody custody, String op, boolean escrowOnly) throws IOException {
    for (int n = 0; n < 4; n++) {
      String phase = custody.op(op).getString("phase");
      if (Set.of("done", "aborted").contains(phase) || escrowOnly && phase.equals("owned")) return;
      custody.recover(op);
    }
  }

  static void choose(CaravanJournal j, boolean recovery) throws IOException {
    var m = manifest(j);
    m.putString("owner", CaravanRules.chooseOwner(m.getString("owner"), recovery));
    m.putString("phase", recovery ? "wreck" : "delivering");
    manifest(j, m);
  }

  public static void collector(ServerWorld w, String id, BlockPos at) throws IOException {
    var j = journal(w, id);
    var m = manifest(j);
    if (!m.getString("owner").equals("recovery"))
      throw new IOException("Only recovery-owned cargo can use a roadside collector");
    var points = m.getLongArray("points");
    var wreck = BlockPos.fromLong(points[Math.min(m.getInt("cursor"), points.length - 1)]);
    if (!at.isWithinDistance(wreck, 128) || !w.isChunkLoaded(at))
      throw new IOException("Load a roadside chest/barrel within 128 blocks of the wreck");
    var custody = new CaravanCustody(w, j);
    var slots = NativeStoreCustody.slots(w, at);
    var a = custody.blockAddress(slots.getFirst());
    var extras = new LinkedHashSet<Long>();
    for (long n : m.getLongArray("additionalRecoveryStores")) extras.add(n);
    if (extras.size() >= 128 && !extras.contains(at.asLong()))
      throw new IOException(
          "Collector history full; reuse an original surviving collector and free slots");
    extras.add(at.asLong());
    m.putLongArray(
        "additionalRecoveryStores", extras.stream().mapToLong(Long::longValue).toArray());
    m.putUuid("recovery-" + a.getLong("pos"), a.getUuid("store"));
    manifest(j, m);
  }

  public static void archive(ServerWorld w, String id) throws IOException {
    var j = journal(w, id);
    var m = manifest(j);
    if (!m.getBoolean("cleaned"))
      throw new IOException(
          "Only a cleaned convoy can be archived; finish delivery/recovery first");
    for (var e : j.read().getCompound("operations").getKeys())
      if (!Set.of("done", "aborted")
          .contains(j.read().getCompound("operations").getCompound(e).getString("phase")))
        throw new IOException("Unresolved native cargo remains; archival refused");
    // Archive only the roster listing. Preserve private physical proofs and receipt identities.
    m.putBoolean("archived", true);
    manifest(j, m);
  }

  public static void cancel(ServerWorld w, String id) throws IOException {
    var j = journal(w, id);
    choose(j, true);
    stop(w, manifest(j));
  }

  static void extractPack(
      ServerWorld w, CaravanJournal j, CaravanPackEntity pack, boolean escrowOnly)
      throws IOException {
    var custody = new CaravanCustody(w, j);
    // Resolve any incoming publication before reading physical cargo; never leave two owners.
    for (String id : j.read().getCompound("operations").getKeys()) {
      var op = custody.op(id);
      if (op.getCompound("destination").getString("kind").equals("pack")
          && op.getCompound("destination").getUuid("store").equals(pack.getUuid()))
        settle(custody, id, false);
    }
    for (int slot = 0; slot < pack.cargo.size(); slot++) {
      String op = "unload-" + pack.getUuid() + "-" + slot;
      if (!j.read().getCompound("operations").contains(op)) {
        if (pack.cargo.getStack(slot).isEmpty()) continue;
        custody.begin(op, CaravanCustody.packAddress(pack, slot), CaravanCustody.terminal());
      }
      settle(custody, op, escrowOnly);
    }
  }

  static void beforePackDeath(ServerWorld w, CaravanPackEntity pack) throws IOException {
    var j = journal(w, pack.convoy);
    var m = manifest(j);
    if (m.getString("owner").equals("delivery")) {
      // Delivery already owns these exact stacks. Death cannot create a second recovery owner.
      extractPack(w, j, pack, true);
    } else {
      choose(j, true);
      extractPack(w, j, pack, true);
    }
    if (!pack.cargo.isEmpty())
      throw new IOException("Complete original native cargo extraction before casualty removal");
  }

  static void travel(ServerWorld w, CaravanJournal j) throws IOException {
    var m = manifest(j);
    var ids = m.getList("legs", 8).stream().map(NbtElement::asString).toList();
    var path = CaravanItinerary.connect(WorkerRoutes.rows(w, "roads"), ids, m.getString("origin"));
    if (!m.getString("target").equals(path.target()))
      throw new IOException("Original route recipient changed; restore the original route before resuming");
    if (!Arrays.equals(
        m.getLongArray("points"), path.points().stream().mapToLong(BlockPos::asLong).toArray()))
      throw new IOException(
          "Original route geometry changed; repair original route before resuming");
    var actors = actors(w, m);
    var members = m.getList("members", 10);
    int min = Integer.MAX_VALUE;
    for (var e : members)
      if (!((NbtCompound) e).getBoolean("dead"))
        min = Math.min(min, ((NbtCompound) e).getInt("cursor"));
    if (min == Integer.MAX_VALUE) {
      choose(j, true);
      return;
    }
    boolean reached = true;
    int arrivalIndex = 0;
    for (var e : members) {
      int berth = arrivalIndex++;
      var member = (NbtCompound) e;
      if (member.getBoolean("dead")) continue;
      var actor = (MobEntity) w.getEntity(member.getUuid("uuid"));
      int cursor = member.getInt("cursor");
      if (actor instanceof CaravanCrewEntity crew && crew.getCustomer() != null) {
        actor.getNavigation().stop();
        reached = false;
        continue;
      }
      if (respond(w, j, actor, actors)) {
        reached = false;
        continue;
      }
      var target = path.points().get(cursor);
      if (!walkable(w, target))
        throw new IOException("Load/repair clear supported road at " + target.toShortString());
      var arrival = path.points().getLast();
      if (CaravanRules.arrivalZone(cursor, path.points().size(),
          actor.squaredDistanceTo(Vec3d.ofBottomCenter(arrival)))) {
        if (!walkable(w, arrival))
          throw new IOException("Load/repair clear supported recipient arrival area");
        // Clear the shared approach: ten bodies need separate native staging positions.
        var offset = CaravanRules.arrivalOffset(berth);
        var stage = arrival.add(offset[0], 0, offset[1]);
        boolean stageSupported = walkable(w, stage);
        boolean stageReached = stageSupported && CaravanRules.waypointReached(
            actor.squaredDistanceTo(Vec3d.ofBottomCenter(stage)));
        // Staging clears the approach while trailing members still walk; it is never an extra
        // arrival requirement. In particular, an accepted but collision-stalled berth path must
        // not withhold acknowledgment of an already supported terminal pose.
        if (!stageReached && stageSupported)
          actor.getNavigation().startMovingTo(stage.getX() + .5, stage.getY(), stage.getZ() + .5, .7);
        else actor.getNavigation().stop();
        if (stageReached || walkable(w, actor.getBlockPos()))
          member.putInt("cursor", path.points().size() - 1);
        else reached = false;
        continue;
      }
      if (CaravanRules.waypointReached(actor.squaredDistanceTo(Vec3d.ofBottomCenter(target)))) {
        if (cursor < path.points().size() - 1 && cursor < min + 2) {
          cursor++;
          member.putInt("cursor", cursor);
          target = path.points().get(cursor);
        }
      }
      if (cursor < path.points().size() - 1
          || actor.squaredDistanceTo(Vec3d.ofBottomCenter(path.points().getLast())) > 16)
        reached = false;
      if (!walkable(w, target))
        throw new IOException("Next route waypoint unloaded/obstructed at " + target.toShortString()
            + "; load/repair its clear headroom and supported footing, then retry");
      if (!actor
              .getNavigation()
              .startMovingTo(target.getX() + .5, target.getY(), target.getZ() + .5, .7)
          && actor.squaredDistanceTo(Vec3d.ofBottomCenter(target)) > 2.25)
        throw new IOException(
            "Native pathfinding cannot reach the next waypoint; clear route/stragglers");
    }
    var current = manifest(j);
    current.put("members", members);
    current.putInt("cursor", min);
    manifest(j, current);
    if (reached) {
      choose(j, false);
      deliver(w, j);
    }
  }

  static boolean respond(ServerWorld w, CaravanJournal j, MobEntity actor, List<MobEntity> actors)
      throws IOException {
    if (!(actor instanceof CaravanCrewEntity crew) || !crew.role().equals("guard")) return false;
    var m = manifest(j);
    for (var member : actors) {
      var attacker = member.getAttacker();
      String seen = "hurt-" + member.getUuid();
      if (attacker != null
          && attacker.isAlive()
          && member.age - member.getLastAttackedTime() <= 1200
          && (!m.contains(seen) || m.getInt(seen) != member.getLastAttackedTime())
          && !(attacker instanceof CaravanCrewEntity c && c.convoy.equals(crew.convoy))) {
        m.putInt(seen, member.getLastAttackedTime());
        m.putUuid("attacker", attacker.getUuid());
        m.putLong("defendUntil", w.getTime() + 1200);
        manifest(j, m);
        break;
      }
    }
    if (!m.containsUuid("attacker") || w.getTime() > m.getLong("defendUntil")) return false;
    var attacker = w.getEntity(m.getUuid("attacker"));
    if (!(attacker instanceof LivingEntity target)
        || !target.isAlive()
        || actor.squaredDistanceTo(target) > 48 * 48) return false;
    if (actor.squaredDistanceTo(target) <= 4) actor.tryAttack(target);
    else actor.getNavigation().startMovingTo(target, .9);
    return true;
  }

  static void deliver(ServerWorld w, CaravanJournal j) throws IOException {
    var m = manifest(j);
    if (m.getString("phase").equals("delivered") && m.getBoolean("cleaned")) return;
    stop(w, m);
    var members = m.getList("members", 10);
    if (m.contains("issuance", 10) && m.getString("owner").equals("recovery")) {
      // A declaration funds the entire original recipe even when assembly is interrupted. Initial
      // slots never issued to an animal can be published once to recovery through the SAME checked
      // publisher. Existing load receipts are never replaced, including missing/looted cargo.
      var custody = new CaravanCustody(w, j);
      for (int i = 0; i < m.getInt("chests") * 27; i++) {
        String id = "load-" + i;
        if (!j.read().getCompound("operations").contains(id))
          custody.issue(id, i, CaravanCustody.terminal());
        if (custody.op(id).getCompound("destination").getString("kind").equals("terminal"))
          settle(custody, id, false);
      }
    }
    for (int i = 8; i < 10; i++) {
      var member = members.getCompound(i);
      if (member.getBoolean("dead")) continue;
      var entity = w.getEntity(member.getUuid("uuid"));
      if (entity == null && m.contains("issuance", 10) && !member.getBoolean("spawned")) continue;
      if (!(entity instanceof CaravanPackEntity pack))
        throw new IOException("Load original cargo animal before unloading");
      extractPack(w, j, pack, false);
    }
    var custody = new CaravanCustody(w, j);
    for (String op : j.read().getCompound("operations").getKeys()) {
      if (op.startsWith("unload-")) settle(custody, op, false);
      if (!Set.of("done", "aborted").contains(custody.op(op).getString("phase")))
        throw new IOException(
            "Original cargo remains in checked custody; free/load recipient slots");
    }
    m = manifest(j);
    var accounting = new NbtCompound();
    for (String id : j.read().getCompound("operations").getKeys()) {
      var op = custody.op(id);
      if ((id.startsWith("unload-") || id.startsWith("load-")
              && op.getCompound("destination").getString("kind").equals("terminal"))
          && op.getString("phase").equals("done")) {
        var item = CaravanCustody.decode(w, op.getCompound("payload"));
        String key = net.minecraft.registry.Registries.ITEM.getId(item.getItem()).toString();
        accounting.putLong(key, Math.addExact(accounting.getLong(key), item.getCount()));
      }
    }
    m.put("physicalArrival", accounting);
    m.putString("phase", m.getString("owner").equals("recovery") ? "lost" : "delivered");
    manifest(j, m);
    cleanup(w, j);
  }

  static NbtCompound output(ServerWorld w, CaravanJournal j, ItemStack item, CaravanCustody custody)
      throws IOException {
    var m = manifest(j);
    var stores = new ArrayList<BlockPos>();
    if (m.getString("owner").equals("delivery") && m.contains("issuance", 10)) {
      var a = new NbtCompound();
      a.putString("kind", "builder");
      a.putString("town", m.getString("target"));
      var palette = JsonParser.parseString(m.getCompound("issuance").getString("palette")).getAsJsonObject();
      a.putString("resource", CaravanEconomy.resource(palette,
          net.minecraft.registry.Registries.ITEM.getId(item.getItem()).toString()));
      return a;
    }
    if (m.getString("owner").equals("delivery")) {
      var target = town(w, m.getString("target"));
      if (target == null || !target.has("stores"))
        throw new IOException("Recipient needs linked loaded physical chest/barrel storage");
      for (var e : target.getAsJsonArray("stores")) stores.add(BlockPos.fromLong(e.getAsLong()));
    } else if (m.getString("owner").equals("recovery")) {
      try {
        roadside(w, j);
      } catch (IOException waiting) {
        if (m.getLongArray("additionalRecoveryStores").length == 0) throw waiting;
      }
      m = manifest(j);
      for (long at : m.getLongArray("recoveryStores")) stores.add(BlockPos.fromLong(at));
      for (long at : m.getLongArray("additionalRecoveryStores")) stores.add(BlockPos.fromLong(at));
    } else throw new IOException("Choose delivery or recovery before cargo publication");
    for (var at : stores) {
      if (!w.isChunkLoaded(at)) continue;
      List<NativeStoreCustody.Slot> slots;
      try {
        slots = NativeStoreCustody.slots(w, at);
      } catch (IllegalArgumentException unavailable) {
        continue;
      }
      if (m.getString("owner").equals("recovery")) {
        var identity =
            ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) slots.getFirst().entity())
                .getAttached(NativeStoreCustody.IDENTITY);
        if (identity == null
            || !identity.containsUuid("id")
            || !m.containsUuid("recovery-" + at.asLong())
            || !identity.getUuid("id").equals(m.getUuid("recovery-" + at.asLong()))) continue;
      }
      for (var s : slots)
        if (s.inventory().getStack(s.index()).isEmpty()
            && !FactionCustody.reserved(s.inventory(), s.index())
            && item.getCount() <= s.inventory().getMaxCount(item)) return custody.blockAddress(s);
    }
    throw new IOException(
        "Cargo output full/unloaded; free a recipient slot, or look at a safe roadside chest and"
            + " use caravancollector <convoy-id> for remaining recovery cargo");
  }

  static boolean freeSite(ServerWorld w, BlockPos at, long[] points) {
    if (!walkable(w, at) || w.getBlockEntity(at.down()) != null) return false;
    for (long n : points) if (BlockPos.fromLong(n).getSquaredDistance(at) < 9) return false;
    for (Direction d : Direction.Type.HORIZONTAL) {
      var q = at.offset(d);
      if (!w.isChunkLoaded(q) || w.getBlockEntity(q) != null || !w.getBlockState(q).isAir())
        return false;
    }
    return true;
  }

  static void roadside(ServerWorld w, CaravanJournal j) throws IOException {
    var m = manifest(j);
    var points = m.getLongArray("points");
    var chosen = new ArrayList<BlockPos>();
    if (m.contains("recoveryStores")) {
      for (long n : m.getLongArray("recoveryStores")) chosen.add(BlockPos.fromLong(n));
    } else {
      int cursor = Math.min(m.getInt("cursor"), points.length - 1);
      for (int distance = 0; distance <= 64 && chosen.size() < m.getInt("chests"); distance++)
        for (int direction : new int[] {1, -1}) {
          int index = cursor + direction * distance;
          if (index < 0 || index >= points.length) continue;
          var p = BlockPos.fromLong(points[index]);
          for (Direction side : Direction.Type.HORIZONTAL) {
            var at = p.offset(side, 4);
            if (freeSite(w, at, points)
                && chosen.stream().allMatch(old -> old.getSquaredDistance(at) >= 9)) chosen.add(at);
            if (chosen.size() == m.getInt("chests")) break;
          }
          if (chosen.size() == m.getInt("chests")) break;
        }
      if (chosen.size() != m.getInt("chests"))
        throw new IOException(
            "Fallen caravan needs loaded dry road shoulders within 64 waypoints; build a safe"
                + " platform and retry");
      m.putLongArray("recoveryStores", chosen.stream().mapToLong(BlockPos::asLong).toArray());
      for (var at : chosen) m.putUuid("recovery-" + at.asLong(), UUID.randomUUID());
      manifest(j, m);
    }
    for (var at : chosen) {
      if (!w.isChunkLoaded(at)) throw new IOException("Load reserved roadside cargo site");
      // Once any recovery store is published, never replace a removed or looted store.
      String key = "placed-" + at.asLong();
      if (w.getBlockEntity(at) instanceof net.minecraft.block.entity.ChestBlockEntity original) {
        var identity =
            ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) original)
                .getAttached(NativeStoreCustody.IDENTITY);
        if (identity != null
            && identity.containsUuid("id")
            && identity.getUuid("id").equals(m.getUuid("recovery-" + at.asLong()))) {
          NativeStoreCustody.persist(w, at);
          m.putBoolean(key, true);
          manifest(j, m);
          continue;
        }
      }
      if (m.getBoolean(key))
        continue; // Published collectors can be mined/looted; never replace them.
      if (!freeSite(w, at, points))
        throw new IOException(
            "Roadside reservation changed; preserve foreign blocks and clear original reserved"
                + " site");
      w.setBlockState(at, Blocks.CHEST.getDefaultState(), 3);
      if (w.getBlockEntity(at) instanceof net.minecraft.block.entity.ChestBlockEntity chest) {
        var named = chest.createNbt(w.getRegistryManager());
        named.putString(
            "CustomName",
            Text.Serialization.toJsonString(
                Text.literal("Fallen caravan"), w.getRegistryManager()));
        chest.read(named, w.getRegistryManager());
        var identity = new NbtCompound();
        identity.putUuid("id", m.getUuid("recovery-" + at.asLong()));
        ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) chest)
            .setAttached(NativeStoreCustody.IDENTITY, identity);
      }
      NativeStoreCustody.persist(w, at);
      m.putBoolean(key, true);
      manifest(j, m);
      var sign = at.north();
      if (w.getBlockState(sign).isAir()
          && w.getBlockState(sign.down()).isSolidBlock(w, sign.down())) {
        w.setBlockState(sign, Blocks.OAK_SIGN.getDefaultState(), 3);
        if (w.getBlockEntity(sign) instanceof SignBlockEntity label)
          label.setText(label.getFrontText().withMessage(0, Text.literal("Fallen caravan")), true);
      }
    }
  }

  static void cleanup(ServerWorld w, CaravanJournal j) throws IOException {
    var m = manifest(j);
    for (var e : m.getList("members", 10)) {
      var member = (NbtCompound) e;
      if (member.getBoolean("dead") || member.getBoolean("retired")) continue;
      var actor = w.getEntity(member.getUuid("uuid"));
      if (actor == null && (member.getBoolean("retiring")
          || m.contains("issuance", 10) && !member.getBoolean("spawned"))) {
        member.putBoolean("retired", true);
        manifest(j, m);
        continue;
      }
      if (actor == null)
        throw new IOException(
            "Load original surviving crew for retirement; retained cargo proofs remain intact");
      if (actor instanceof CaravanPackEntity pack && !pack.cargo.isEmpty())
        throw new IOException("Native animal still owns cargo; retirement refused");
      member.putBoolean("retiring", true);
      manifest(j, m);
      RouteEntityIO.persist(
          w, actor, CaravanCustody.NONE, n -> n.putBoolean("living_villages:convoy_retired", true));
      member.putBoolean("retired", true);
      manifest(j, m);
      if (actor instanceof CaravanPackEntity pack) pack.retired = true;
      if (actor instanceof CaravanCrewEntity crew) crew.retired = true;
      actor.discard();
    }
    m.putBoolean("cleaned", true);
    manifest(j, m);
  }

  static void planRoads(ServerWorld w) {
    var towns = SettlementState.get(w).towns;
    for (var e : towns) {
      var source = e.getAsJsonObject();
      if (!CaravanRules.eligible(source)
          || NativeFactions.hostile(source)
          || !CaravanProduction.active(source)
          || source.has("workersPaused") && source.get("workersPaused").getAsBoolean()) continue;
      String from = source.get("id").getAsString();
      for (String faction : List.of("friendly", "pillager")) {
        var target =
            towns.asList().stream()
                .map(JsonElement::getAsJsonObject)
                .filter(
                    t ->
                        t != source
                            && CaravanRules.eligible(t)
                            && CaravanProduction.active(t)
                            && NativeFactions.faction(t).equals(faction)
                            && SettlementRuntime.pos(source)
                                .isWithinDistance(SettlementRuntime.pos(t), 8192))
                .min(
                    Comparator.comparingDouble(
                        t ->
                            SettlementRuntime.pos(source)
                                .getSquaredDistance(SettlementRuntime.pos(t))))
                .orElse(null);
        if (target == null) continue;
        String to = target.get("id").getAsString();
        boolean exists =
            WorkerRoutes.rows(w, "roads").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .anyMatch(
                    r ->
                        r.get("from").getAsString().equals(from)
                                && r.get("to").getAsString().equals(to)
                            || r.get("from").getAsString().equals(to)
                                && r.get("to").getAsString().equals(from));
        if (exists) continue;
        for (var row : source.getAsJsonArray("residents")) {
          String id = row.getAsJsonObject().get("uuid").getAsString();
          var entity = w.getEntity(UUID.fromString(id));
          if (!(entity instanceof WorkerEntity worker)
              || worker.hostile()
              || !worker.isAlive()
              || !worker.role().equals("road_builder")
              || FactionCustody.busy(worker)
              || !RouteNativeCustody.packAvailable(worker)
              || WorkerRoutes.reserved(w, id)
              || WorkerRoutes.rows(w, "roads").asList().stream()
                  .map(JsonElement::getAsJsonObject)
                  .anyMatch(r -> r.has("staff") && r.get("staff").getAsString().equals(id)))
            continue;
          try {
            WorkerRoutes.orderCommercialRoad(w, source, worker, to);
          } catch (IllegalArgumentException shortage) {
            pause(w, "commercial-" + from, shortage);
          }
          break;
        }
      }
    }
  }

  static void departures(ServerWorld w) throws IOException {
    planRoads(w);
    for (var e : WorkerRoutes.rows(w, "roads")) {
      var road = e.getAsJsonObject();
      if (!CaravanItinerary.verified(road)) continue;
      String id = road.get("id").getAsString(),
          from = road.get("from").getAsString(),
          to = road.get("to").getAsString();
      if (!CaravanRules.eligible(town(w, from)) || !CaravanRules.eligible(town(w, to))) continue;
      NbtCompound latest = null;
      boolean busy = false;
      for (var j : fleet(w).values()) {
        var m = manifest(j);
        if (m.getList("legs", 8).stream().noneMatch(leg -> leg.asString().equals(id))) continue;
        if (!m.getBoolean("cleaned")) {
          busy = true;
          break;
        }
        if (latest == null || m.getLong("started") > latest.getLong("started")) latest = m;
      }
      if (busy || latest != null && w.getTime() - latest.getLong("started") < CaravanRules.INTERVAL)
        continue;
      String origin = latest != null && latest.getString("origin").equals(from) ? to : from;
      // Ordinary company exports use the same declared production rule as explicit charters.
      try {
        dispatch(w, origin, List.of(id));
      } catch (IOException | IllegalArgumentException shortage) {
        pause(w, "route-" + id, shortage);
      }
    }
  }

  static boolean retirementMarked(ServerWorld w, String id, UUID actor) {
    try {
      var j = fleet(w).get(id);
      if (j == null) return false;
      var m = manifest(j);
      if (!Set.of("delivered", "lost").contains(m.getString("phase"))) return false;
      for (var e : m.getList("members", 10)) {
        var member = (NbtCompound) e;
        if (member.getUuid("uuid").equals(actor))
          return member.getBoolean("retiring") || member.getBoolean("retired");
      }
    } catch (IOException | RuntimeException unavailable) {
      return false;
    }
    return false;
  }

  private static void tick(ServerWorld w) {
    if (w.getTime() % 20 != 0) return;
    try {
      for (var entry : new ArrayList<>(fleet(w).entrySet())) {
        var j = entry.getValue();
        try {
          var m = manifest(j);
          if (m.getBoolean("cleaned")) continue;
          if (CaravanRules.disband(m.getString("phase"), dead(m))) {
            choose(j, true);
            m = manifest(j);
          }
          switch (m.getString("phase")) {
            case "forming" -> form(w, j);
            case "travelling" -> travel(w, j);
            case "delivering", "wreck" -> deliver(w, j);
            case "delivered", "lost" -> cleanup(w, j);
          }
          pauses.computeIfAbsent(w, k -> new HashMap<>()).remove(entry.getKey());
        } catch (IOException | RuntimeException ex) {
          try {
            stop(w, manifest(j));
          } catch (IOException ignored) {
          }
          pause(w, entry.getKey(), ex);
        }
      }
      if (w.getTime() % 200 == 0) {
        CaravanProduction.tick(w);
        departures(w);
      }
    } catch (IOException | RuntimeException ex) {
      pause(w, "fleet", ex);
    }
  }

  private Caravans() {}
}

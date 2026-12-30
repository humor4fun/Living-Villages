package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;

/**
 * Existing full-town support allowance. Reservation precedes physical convoy creation. Allowance
 * funds the existing versioned support production rule, never a new service order.
 */
final class CaravanProduction {
  static final int MAX_BANK = 576000, MIN_SHIPMENT = 6000, MAX_SHIPMENT = 24000;
  private static final Map<ServerWorld, NbtCompound> loaded = new WeakHashMap<>();
  private static final Set<ServerWorld> failed = Collections.newSetFromMap(new WeakHashMap<>());

  static Path path(ServerWorld w) {
    return Caravans.directory(w).resolve("production").resolve("allowance.nbt");
  }

  static NbtCompound read(ServerWorld w) throws IOException {
    if (failed.contains(w))
      throw new IOException("Production reservation IO uncertain; repair storage and restart");
    if (loaded.containsKey(w)) return loaded.get(w).copy();
    var file = path(w);
    var marker = file.resolveSibling("allowance.initialized");
    NbtCompound r;
    if (Files.exists(file)) {
      if (!Files.isRegularFile(marker))
        throw new IOException("Production authority marker missing");
      r = FactionCustody.decode(Files.readAllBytes(file));
    } else {
      if (Files.exists(marker))
        throw new IOException(
            "Original production allowance missing; restore matching native files");
      r = new NbtCompound();
      r.putInt("version", 1);
      r.put("sources", new NbtCompound());
      CustodyJournal.createDirectoriesChecked(file.getParent());
      CustodyFile.write(marker, new byte[] {1}, CustodyFile.NONE);
      CustodyFile.write(file, FactionCustody.encode(r), CustodyFile.NONE);
    }
    validate(r);
    loaded.put(w, r.copy());
    return r;
  }

  static void validate(NbtCompound r) throws IOException {
    if (r.getInt("version") != 1
        || !r.contains("sources", 10)
        || r.getCompound("sources").getSize() > 128)
      throw new IOException("Unsupported production allowance; preserve source reservations");
    for (String key : r.getCompound("sources").getKeys()) {
      UUID.fromString(key);
      var s = r.getCompound("sources").getCompound(key);
      if (s.getLong("bank") < 0
          || s.getLong("bank") > MAX_BANK
          || s.getLong("last") < 0
          || s.getInt("fraction") < 0
          || s.getInt("fraction") > 1) throw new IOException("Invalid saved production counter");
      if (s.contains("pending", 10)) {
        var pending = s.getCompound("pending");
        if (pending.contains("issuanceVersion") && pending.getInt("issuanceVersion") != 1)
          throw new IOException("Unknown support issuance version; preserve original pending cargo");
        if (!pending.containsUuid("id")
            || pending.getInt("amount") < MIN_SHIPMENT
            || pending.getInt("amount") > MAX_SHIPMENT
            || pending.getList("legs", 8).isEmpty()
            || pending.getList("legs", 8).size() > 24)
          throw new IOException("Invalid retained production shipment");
      }
    }
  }

  static void write(ServerWorld w, NbtCompound r) throws IOException {
    try {
      var old = read(w);
      validate(r);
      if (!FactionCustody.decode(Files.readAllBytes(path(w))).equals(old))
        throw new IOException("Production authority externally changed");
      CustodyFile.write(path(w), FactionCustody.encode(r), CustodyFile.NONE);
      loaded.put(w, r.copy());
    } catch (IOException | RuntimeException ex) {
      failed.add(w);
      throw ex;
    }
  }

  static boolean active(JsonObject t) {
    return t != null
        && !NativeFactions.defeated(t)
        && !(t.has("paused") && t.get("paused").getAsBoolean());
  }

  static boolean full(JsonObject t) {
    return t != null && t.getAsJsonArray("completed").size() >= 64;
  }

  static JsonObject road(ServerWorld w, String from, String to) {
    return road(WorkerRoutes.rows(w, "roads"), from, to);
  }

  static JsonObject road(JsonArray roads, String from, String to) {
    for (var e : roads) {
      var r = e.getAsJsonObject();
      if (CaravanItinerary.verified(r)
          && (r.get("from").getAsString().equals(from) && r.get("to").getAsString().equals(to)
              || r.get("to").getAsString().equals(from) && r.get("from").getAsString().equals(to)))
        return r;
    }
    return null;
  }

  record SupportPath(List<String> legs, List<String> towns) {}

  /**
   * Discover a reachable growing recipient without requiring any saved next links. Only full towns
   * relay. BFS visits each saved town once and never exceeds 24 legs. Like Bedrock's target
   * selection, prefer the nearest qualifying growing recipient; among paths to that recipient, use
   * a shortest, deterministically ordered verified path.
   */
  static SupportPath discover(JsonArray towns, JsonArray roads, JsonObject origin) {
    if (!active(origin) || !full(origin)) return null;
    record Visit(String town, List<String> legs, List<String> towns) {}
    String start = origin.get("id").getAsString();
    var byId = new HashMap<String, JsonObject>();
    for (var e : towns) {
      var t = e.getAsJsonObject();
      byId.put(t.get("id").getAsString(), t);
    }
    var orderedRoads =
        roads.asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(CaravanItinerary::verified)
            .sorted(Comparator.comparing(r -> r.get("id").getAsString()))
            .toList();
    var queue = new ArrayDeque<Visit>();
    var seen = new HashSet<String>();
    var recipients = new ArrayList<Visit>();
    queue.add(new Visit(start, List.of(), List.of(start)));
    seen.add(start);
    while (!queue.isEmpty()) {
      var visit = queue.removeFirst();
      if (visit.legs().size() >= 24) continue;
      for (var r : orderedRoads) {
        String from = r.get("from").getAsString(), to = r.get("to").getAsString();
        String next = visit.town().equals(from) ? to : visit.town().equals(to) ? from : null;
        var target = next == null ? null : byId.get(next);
        if (!active(target) || !NativeFactions.compatible(origin, target) || !seen.add(next))
          continue;
        var legs = new ArrayList<>(visit.legs());
        legs.add(r.get("id").getAsString());
        var path = new ArrayList<>(visit.towns());
        path.add(next);
        var reached = new Visit(next, List.copyOf(legs), List.copyOf(path));
        if (full(target)) queue.addLast(reached);
        else recipients.add(reached);
      }
    }
    return recipients.stream()
        .min(
            Comparator.comparingDouble(
                    (Visit v) ->
                        SettlementRuntime.pos(origin)
                            .getSquaredDistance(SettlementRuntime.pos(byId.get(v.town()))))
                .thenComparing(Visit::town))
        .map(v -> new SupportPath(v.legs(), v.towns()))
        .orElse(null);
  }

  /**
   * Keep an existing valid Bedrock-style onward chain; rediscover if it is stale/cyclic. A
   * discovered source itinerary stands on its own: two donors' different preferred recipients must
   * not turn individually cycle-free searches into a cyclic shared next-link chain.
   */
  static SupportPath route(
      JsonArray towns, JsonArray roads, NbtCompound sources, JsonObject origin) {
    if (!active(origin) || !full(origin)) return null;
    String at = origin.get("id").getAsString();
    var seen = new HashSet<String>();
    var legs = new ArrayList<String>();
    var path = new ArrayList<String>();
    path.add(at);
    while (seen.add(at) && legs.size() < 24) {
      var link = sources.getCompound(at);
      if (!link.contains("next")) break;
      String next = link.getString("next");
      var target = CaravanItinerary.find(towns, next);
      var r = road(roads, at, next);
      if (!active(target)
          || !NativeFactions.compatible(origin, target)
          || r == null
          || seen.contains(next)) break;
      legs.add(r.get("id").getAsString());
      path.add(next);
      if (!full(target)) return new SupportPath(List.copyOf(legs), List.copyOf(path));
      at = next;
    }
    return discover(towns, roads, origin);
  }

  static void tick(ServerWorld w) throws IOException {
    var r = read(w);
    var sources = r.getCompound("sources");
    long now = w.getTime();
    for (var e : SettlementState.get(w).towns) {
      var t = e.getAsJsonObject();
      if (!full(t)) continue;
      String id = t.get("id").getAsString();
      var s = sources.contains(id, 10) ? sources.getCompound(id) : new NbtCompound();
      long elapsed =
          s.contains("last") && now >= s.getLong("last")
              ? Math.min(MAX_BANK, now - s.getLong("last"))
              : 0;
      if (active(t)) {
        long amount = elapsed + s.getInt("fraction");
        s.putLong("bank", Math.min(MAX_BANK, s.getLong("bank") + amount / 2));
        s.putInt("fraction", (int) (amount % 2));
      }
      s.putLong("last", now);
      var target = s.contains("next") ? Caravans.town(w, s.getString("next")) : null;
      if (target == null || !active(target) || !NativeFactions.compatible(t, target)) {
        var discovered = discover(SettlementState.get(w).towns, WorkerRoutes.rows(w, "roads"), t);
        if (discovered != null) s.putString("next", discovered.towns().get(1));
        else s.remove("next");
      }
      sources.put(id, s);
    }
    write(w, r);
    for (String source : new TreeSet<>(sources.getKeys())) {
      r = read(w);
      var s = r.getCompound("sources").getCompound(source);
      var origin = Caravans.town(w, source);
      if (!active(origin)) continue;
      if (s.contains("pending", 10)) {
        var pending = s.getCompound("pending");
        String id = pending.getUuid("id").toString();
        var existing = Caravans.fleet(w).get(id);
        if (existing != null && Caravans.manifest(existing).getBoolean("cleaned")) {
          // Retire allowance ownership before archiving convoy roster; physical proofs are kept.
          s.putUuid("lastRetired", pending.getUuid("id"));
          s.remove("pending");
          write(w, r);
          Caravans.archive(w, id);
        } else if (existing == null) {
          Caravans.dispatch(
              w,
              source,
              pending.getList("legs", 8).stream().map(NbtElement::asString).toList(),
              pending.getUuid("id"),
              true,
              pending.getInt("amount"), pending.getInt("issuanceVersion") == 1);
        }
        continue;
      }
      if (!full(origin) || s.getLong("bank") < MIN_SHIPMENT) continue;
      var itinerary =
          route(
              SettlementState.get(w).towns,
              WorkerRoutes.rows(w, "roads"),
              r.getCompound("sources"),
              origin);
      if (itinerary == null) continue;
      var pending = new NbtCompound();
      pending.putUuid("id", UUID.randomUUID());
      pending.putInt("issuanceVersion", 1);
      int amount = (int) Math.min(MAX_SHIPMENT, s.getLong("bank"));
      pending.putInt("amount", amount);
      var legs = new NbtList();
      itinerary.legs().forEach(id -> legs.add(NbtString.of(id)));
      pending.put("legs", legs);
      s.putString("next", itinerary.towns().get(1));
      s.putLong("bank", s.getLong("bank") - amount);
      s.put("pending", pending);
      write(w, r);
      // Reserve once, including the complete discovered itinerary, before any physical dispatch.
      Caravans.dispatch(w, source, itinerary.legs(), pending.getUuid("id"), true, amount, true);
    }
  }

  private CaravanProduction() {}
}

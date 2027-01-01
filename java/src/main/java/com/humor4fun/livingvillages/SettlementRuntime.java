package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.WalkTarget;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.*;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.Heightmap;

/**
 * Server-authoritative settlement loop. No chunk tickets, client-owned state or teleport
 * construction.
 */
public final class SettlementRuntime {
  private static final String BUILDER = "living_villages.builder";
  private static final int MAX_TOWNS = 128, MAX_ADDITIONS = 64, CELLS_PER_TICK = 256;

  public static void initialize() {
    ServerTickEvents.END_WORLD_TICK.register(SettlementRuntime::tick);
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(
        server -> NativeBlueprints.initialize());
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(
        server -> NativeBlueprints.shutdown());
    UseEntityCallback.EVENT.register(
        (player, world, hand, entity, hit) -> {
          if (!world.isClient && player instanceof ServerPlayerEntity p)
            return SettlementControls.interact(p, entity, hand);
          return ActionResult.PASS;
        });
  }

  public static JsonObject nearest(ServerWorld world, BlockPos pos, int radius) {
    JsonObject best = null;
    double distance = radius * radius;
    for (JsonElement e : SettlementState.get(world).towns) {
      JsonObject t = e.getAsJsonObject();
      double d = pos(t).getSquaredDistance(pos);
      if (d < distance) {
        best = t;
        distance = d;
      }
    }
    return best;
  }

  public static JsonObject discover(ServerWorld world, BlockPos at) {
    JsonObject existing = nearest(world, at, 96);
    if (existing != null) return existing;
    JsonObject hostile = NativeFactions.discover(world, at);
    if (hostile != null) return hostile;
    var people =
        world.getEntitiesByClass(
            VillagerEntity.class,
            new Box(at).expand(32),
            v -> !v.getCommandTags().contains(BUILDER));
    if (people.size() < 3)
      throw new IllegalArgumentException("Find at least three villagers within 32 blocks.");
    SettlementState state = SettlementState.get(world);
    if (state.towns.size() >= MAX_TOWNS)
      throw new IllegalArgumentException("This world has reached its settlement limit.");
    BlockPos center = people.get(0).getBlockPos();
    JsonObject town = new JsonObject();
    town.addProperty("id", UUID.randomUUID().toString());
    town.addProperty("x", center.getX());
    town.addProperty("y", center.getY());
    town.addProperty("z", center.getZ());
    String[] first = {"Willow", "Copper", "Mossy", "Cedar", "Golden", "Silver", "Sunny", "Quiet"},
        last = {"Brook Village", "Meadow Town", "Lantern Hamlet", "Hill Market"};
    int hash = center.hashCode();
    town.addProperty(
        "name",
        first[Math.floorMod(hash, first.length)]
            + " "
            + last[Math.floorMod(hash / 8, last.length)]);
    town.addProperty("last", world.getTime());
    town.addProperty("bank", 0L);
    town.addProperty("age", 0L);
    town.addProperty("paused", false);
    town.add("credit", new JsonObject());
    town.add("completed", new JsonArray());
    town.add("residents", new JsonArray());
    town.addProperty("builder", "");
    town.addProperty("layoutSeed", Integer.toUnsignedLong(world.random.nextInt()));
    town.addProperty("project", NativeCatalog.find("cottage", null).get("file").getAsString());
    state.towns.add(town);
    state.checkpoint(world);
    builder(world, town);
    return town;
  }

  public static BlockPos pos(JsonObject t) {
    return new BlockPos(t.get("x").getAsInt(), t.get("y").getAsInt(), t.get("z").getAsInt());
  }

  static VillagerEntity builder(ServerWorld world, JsonObject t) {
    String id = t.get("builder").getAsString();
    if (!id.isEmpty()) {
      if (NativeHostileSites.staged(t, id)) return null;
      Entity e = world.getEntity(UUID.fromString(id));
      if (e instanceof VillagerEntity v) return v;
      return null;
    }
    if (NativeFactions.hostile(t) && !NativeFactions.defeated(t)) return NativeHostileSites.foreman(world, t);
    if (!world.isChunkLoaded(pos(t))) return null;
    if (NativeFactions.defeated(t)) return null;
    WorkerEntity v =
        (NativeFactions.hostile(t) ? VillageEntities.PILLAGER_BUILDER : VillageEntities.WORKER)
            .create(world);
    if (v == null) return null;
    v.refreshPositionAndAngles(pos(t).getX() + .5, pos(t).getY(), pos(t).getZ() + .5, 0, 0);
    v.setCustomName(Text.literal("Village Builder").formatted(Formatting.GOLD));
    v.setCustomNameVisible(true);
    v.setPersistent();
    v.addCommandTag(BUILDER);
    v.role("builder");
    v.membership(t);
    if (v.hostile())
      v.setCustomName(Text.literal("Pillager Foreman").formatted(Formatting.DARK_RED));
    if (!world.spawnEntity(v)) return null;
    t.addProperty("builder", v.getUuidAsString());
    SettlementState.get(world).checkpoint(world);
    return v;
  }

  public static JsonObject project(JsonObject t) {
    JsonObject result;
    if (t.has("job") && t.getAsJsonObject("job").has("project"))
      result = t.getAsJsonObject("job").getAsJsonObject("project").deepCopy();
    else {
      String file = t.get("project").getAsString();
      result = NativeCatalog.byFile(file).deepCopy();
    }
    if (t.has("job") && t.getAsJsonObject("job").has("needs"))
      result.add("needs", t.getAsJsonObject("job").get("needs").deepCopy());
    if (result.get("id").getAsString().equals("tavern")) {
      var current = NativeCatalog.find("tavern", result.get("variant").getAsString());
      result.add("name", current.get("name"));
      result.add("design", current.get("design"));
    }
    return result;
  }

  public static void show(ServerPlayerEntity player, JsonObject t) {
    if (t == null) throw new IllegalArgumentException("Find a settlement first.");
    JsonObject p = project(t);
    if (NativeFactions.hostile(t)) {
      player.sendMessage(
          Text.literal(
              t.get("name").getAsString()
                  + " · "
                  + (NativeFactions.defeated(t) ? "Defeated" : "Hostile pillager settlement")
                  + " · "
                  + t.getAsJsonArray("residents").size()
                  + " managed residents\n"
                  + status(t)
                  + "\nHostile controls are read-only. Buildings and loot remain after defeat."),
          false);
      var victoryNotice = NativeHostileSites.notice(t);
      if (victoryNotice != null) {
        player.sendMessage(Text.literal(victoryNotice), false);
        if (!NativeHostileSites.journal(t).getAsJsonObject("reward").has("credit"))
          SettlementControls.link(player, "Claim unclaimed victory", "/livingvillages claimvictory " + t.get("id").getAsString());
      }
      for (var need : p.getAsJsonObject("needs").entrySet())
        player.sendMessage(
            Text.literal(
                label(need.getKey())
                    + ": "
                    + credit(t, need.getKey())
                    + " / "
                    + need.getValue().getAsInt()),
            false);
      return;
    }
    player.sendMessage(
        Text.literal(t.get("name").getAsString()).formatted(Formatting.GOLD, Formatting.BOLD),
        false);
    player.sendMessage(
        Text.literal(
            p.get("name").getAsString()
                + " · "
                + p.get("design").getAsString()
                + "\n"
                + status(t)
                + "\n"
                + SurveyPreview.describe(t)),
        false);
    for (var e : p.getAsJsonObject("needs").entrySet())
      player.sendMessage(
          Text.literal(
              label(e.getKey()) + ": " + credit(t, e.getKey()) + " / " + e.getValue().getAsInt()),
          false);
    MutableText buttons = Text.empty();
    button(buttons, "Choose a building", "/livingvillages catalog 1");
    button(buttons, "Deliver supplies", "/livingvillages deliver");
    button(buttons, "Survey plot / hide", "/livingvillages survey");
    button(buttons, "Clearing order / status", "/livingvillages clearing");
    button(buttons, "Workers", "/livingvillages workers");
    button(buttons, "Population", "/livingvillages population");
    button(buttons, "Settlement controls", "/livingvillages controls");
    button(buttons, "Retry saved project", "/livingvillages retry");
    button(
        buttons,
        "Supply graph",
        "/livingvillages supply " + t.get("id").getAsString() + " all building 1");
    button(
        buttons,
        t.get("paused").getAsBoolean() ? "Resume growth" : "Pause growth",
        "/livingvillages pause");
    player.sendMessage(buttons, false);
  }

  private static void button(MutableText text, String label, String command) {
    text.append(
        Text.literal("[" + label + "] ")
            .formatted(Formatting.AQUA)
            .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))));
  }

  private static String label(String id) {
    return id.replace("minecraft:", "").replace('_', ' ');
  }

  public static String status(JsonObject t) {
    return t.has("job")
        ? t.getAsJsonObject("job").get("status").getAsString()
        : t.get("paused").getAsBoolean()
            ? "Autonomous growth paused; player deliveries remain available."
            : "Gather materials, or let the village develop gradually.";
  }

  public static void choose(ServerWorld w, JsonObject t, String id, String variant) {
    NativeFactions.requireFriendly(t);
    if (t.has("job")
        && Set.of("walking", "building", "finishing", "stocking")
            .contains(t.getAsJsonObject("job").get("phase").getAsString()))
      throw new IllegalArgumentException(
          "Finish the current construction before changing the project.");
    JsonObject p = NativeCatalog.find(id, variant);
    if (t.getAsJsonArray("completed").size() >= MAX_ADDITIONS)
      throw new IllegalArgumentException("Settlement at capacity.");
    for (JsonElement e : t.getAsJsonArray("completed"))
      if (e.getAsJsonObject().get("file").getAsString().equals(p.get("file").getAsString()))
        throw new IllegalArgumentException("That exact layout is already built here.");
    // Same-layout selection is idempotent even for old seed-zero intentions and snapshots.
    if (t.get("project").getAsString().equals(p.get("file").getAsString())) return;
    if (t.has("job") && t.getAsJsonObject("job").has("request"))
      NativeBlueprints.cancel(t.getAsJsonObject("job").get("request").getAsString());
    ClerkSources.cancelConstruction(w,t);
    t.remove("job");
    t.addProperty("layoutSeed", Integer.toUnsignedLong(w.random.nextInt()));
    t.addProperty("project", p.get("file").getAsString());
    t.addProperty("age", 0L);
    t.addProperty("blocked", false);
    SettlementState.get(w).checkpoint(w);
  }

  public static int credit(JsonObject t, String id) {
    return t.getAsJsonObject("credit").has(id) ? t.getAsJsonObject("credit").get(id).getAsInt() : 0;
  }

  private static boolean special(ItemStack s) {
    return s.contains(net.minecraft.component.DataComponentTypes.CUSTOM_NAME)
        || !s.getOrDefault(
                net.minecraft.component.DataComponentTypes.LORE,
                net.minecraft.component.type.LoreComponent.DEFAULT)
            .lines()
            .isEmpty()
        || s.hasEnchantments();
  }

  public static int deliver(ServerPlayerEntity player, JsonObject t) {
    NativeFactions.requireFriendly(t);
    if (!t.has("job") || !t.getAsJsonObject("job").get("phase").getAsString().equals("funding"))
      throw new IllegalArgumentException(
          "Wait for the local plot survey before delivering materials.");
    int paid = 0;
    for (var e : project(t).getAsJsonObject("needs").entrySet()) {
      int missing = Math.max(0, e.getValue().getAsInt() - credit(t, e.getKey()));
      for (int slot = 0; slot < player.getInventory().size() && missing > 0; slot++) {
        ItemStack stack = player.getInventory().getStack(slot);
        if (stack.isEmpty() || special(stack)) continue;
        String id = Registries.ITEM.getId(stack.getItem()).toString();
        boolean matches =
            id.equals(e.getKey())
                || e.getKey().equals("minecraft:oak_log")
                    && stack.isIn(net.minecraft.registry.tag.ItemTags.LOGS)
                || e.getKey().equals("minecraft:white_wool")
                    && stack.isIn(net.minecraft.registry.tag.ItemTags.WOOL)
                || e.getKey().equals("minecraft:cobblestone")
                    && stack.isIn(
                        net.minecraft.registry.tag.TagKey.of(
                            net.minecraft.registry.RegistryKeys.ITEM,
                            Identifier.of(LivingVillages.ID, "builder_masonry")));
        if (!matches) continue;
        int take = Math.min(missing, stack.getCount());
        stack.decrement(take);
        t.getAsJsonObject("credit").addProperty(e.getKey(), credit(t, e.getKey()) + take);
        paid += take;
        missing -= take;
      }
    }
    player.getInventory().markDirty();
    SettlementState.get(player.getServerWorld()).checkpoint(player.getServerWorld());
    return paid;
  }

  private static boolean funded(JsonObject t) {
    for (var e : project(t).getAsJsonObject("needs").entrySet())
      if (credit(t, e.getKey()) < e.getValue().getAsInt()) return false;
    return true;
  }

  private static boolean nearby(ServerWorld w, JsonObject t) {
    return w.getPlayers().stream().anyMatch(p -> p.getBlockPos().isWithinDistance(pos(t), 128));
  }

  private static final Map<ServerWorld, Integer> populationTurns = new WeakHashMap<>();

  private static void tick(ServerWorld w) {
    if (!w.getRegistryKey().equals(net.minecraft.world.World.OVERWORLD)) return;
    SettlementState state = SettlementState.get(w);
    long now = w.getTime();
    if (now % 100 == 0)
      for (ServerPlayerEntity player : w.getPlayers())
        if (nearest(w, player.getBlockPos(), 96) == null) {
          try {
            discover(w, player.getBlockPos());
          } catch (IllegalArgumentException ignored) {
          }
        }
    if (now % 100 == 0) NativeFactions.discoverNearby(w);
    Set<JsonObject> populationBatch = Collections.newSetFromMap(new IdentityHashMap<>());
    if (now % 100 == 0) {
      var eligible =
          state.towns.asList().stream()
              .map(JsonElement::getAsJsonObject)
              .filter(t -> nearby(w, t))
              .toList();
      int turn = populationTurns.getOrDefault(w, 0);
      for (int n = 0; n < Math.min(2, eligible.size()); n++)
        populationBatch.add(eligible.get(Math.floorMod(turn++, eligible.size())));
      populationTurns.put(w, turn);
    }
    for (JsonElement e : state.towns) {
      JsonObject t = e.getAsJsonObject();
      try {
        if (now % 100 == 0) {
          long elapsed = Math.max(0, Math.min(576000, now - t.get("last").getAsLong()));
          t.addProperty("last", now);
          if (!t.get("paused").getAsBoolean()
              && (!t.has("job")
                  || Set.of("survey", "funding")
                      .contains(t.getAsJsonObject("job").get("phase").getAsString())))
            t.addProperty("bank", Math.min(576000, t.get("bank").getAsLong() + elapsed));
          state.markDirty();
        }
        if (NativeFactions.hostile(t) && now % 100 == 0) {
          NativeHostileSites.inspect(w, t);
          NativeHostileSites.recoverSpawn(w, t);
          NativeHostileSites.reward(w, t);
        }
        if (NativeFactions.defeated(t)) continue;
        if (!nearby(w, t)) {
          NativeBlueprints.unload(t);
          continue;
        }
        if (populationBatch.contains(t)) {
          var foreman = builder(w, t);
          if (NativeFactions.hostile(t)
              && foreman instanceof WorkerEntity worker
              && !FactionCustody.busy(worker)
              && (!t.has("job")
                  || Set.of("generating", "survey", "pricing", "funding")
                      .contains(t.getAsJsonObject("job").get("phase").getAsString()))) {
            NativeFactions.equip(w, t, worker);
            if (!w.getEntitiesByClass(
                    net.minecraft.entity.LivingEntity.class,
                    new Box(worker.getBlockPos()).expand(16),
                    target -> NativeFactions.enemy(worker, target))
                .isEmpty()) {
              try {
                WorkerCombat.step(w, t, worker);
              } catch (IllegalArgumentException ex) {
                WorkerEngine.status(worker, ex.getMessage());
              }
            }
          }
          employ(w, t);
          SettlementPopulation.recruit(w, t);
        }
        if (t.has("job")) {
          if (t.getAsJsonObject("job").get("phase").getAsString().equals("funding")
              && now % 100 == 0
              && !t.get("paused").getAsBoolean()) grow(w, t);
          build(w, t);
          continue;
        }
        if (t.getAsJsonArray("completed").size() >= MAX_ADDITIONS) continue;
        if (now % 100 == 0 && !t.get("paused").getAsBoolean()) grow(w, t);
        if ((!t.has("blocked") || !t.get("blocked").getAsBoolean()) && now % 20 == 0) start(w, t);
      } catch (Exception error) {
        LivingVillages.LOGGER.warn("Settlement {} waits: {}", t.get("name"), error.getMessage());
        if (t.has("job"))
          t.getAsJsonObject("job").addProperty("status", "Waiting: " + error.getMessage());
      }
    }
  }

  private static void grow(ServerWorld w, JsonObject t) {
    if (NativeFactions.hostile(t)) {
      NativeFactions.fund(w, t);
      return;
    }
    long bank = t.get("bank").getAsLong();
    int pulses = (int) Math.min(16, bank / 600);
    if (pulses == 0) return;
    t.addProperty("bank", bank - pulses * 600L);
    long age = t.get("age").getAsLong() + pulses * 600L;
    t.addProperty("age", age);
    boolean hold = age < (project(t).get("id").getAsString().startsWith("mega_") ? 144000 : 24000);
    int count = 0;
    for (var e : project(t).getAsJsonObject("needs").entrySet()) {
      int cap = e.getValue().getAsInt() - (hold && count++ == 0 ? 1 : 0);
      int rate = e.getKey().equals("minecraft:cobblestone") ? 8 : 2;
      t.getAsJsonObject("credit")
          .addProperty(
              e.getKey(),
              Math.max(
                  credit(t, e.getKey()), Math.min(cap, credit(t, e.getKey()) + pulses * rate)));
    }
  }

  private static boolean natural(BlockState b) {
    return b.isIn(BlockTags.DIRT)
        || b.isIn(BlockTags.SAND)
        || b.isIn(BlockTags.BASE_STONE_OVERWORLD)
        || b.isOf(Blocks.SANDSTONE)
        || b.isOf(Blocks.RED_SANDSTONE)
        || b.isOf(Blocks.GRAVEL);
  }

  private static boolean replaceable(
      ServerWorld w, BlockPos at, JsonObject template, int y, int z, JsonObject owner) {
    if (!w.isChunkLoaded(at)
        || protectedAt(w, at, owner)
        || w.getBlockEntity(at) != null
        || MachineBlockEntity.protectedAt(w, at)
        || WorkerEngine.sites(w, at, null)) return false;
    BlockState b = w.getBlockState(at);
    if (template.has("nativeSnapshot")) return NativePlots.allowed(b, template, y, z);
    if (!b.getFluidState().isEmpty()) return false;
    if (b.isAir() || b.isIn(BlockTags.REPLACEABLE)) return true;
    int entry = template.getAsJsonObject("entry").get("y").getAsInt();
    return y < entry && natural(b);
  }

  private static void start(ServerWorld w, JsonObject t) {
    JsonObject p = project(t);
    JsonObject job = new JsonObject();
    job.addProperty("moatControlsVersion", 1);
    job.addProperty("phase", "survey");
    job.addProperty("candidate", 0);
    job.addProperty("cursor", 0);
    job.addProperty("status", "Surveying a clear local plot");
    job.add("before", new JsonArray());
    job.add("beforePalette", new JsonArray());
    job.addProperty("file", p.get("file").getAsString());
    job.add("project", p.deepCopy());
    if (t.has("layoutSeed")) {
      job.add("layoutSeed", t.get("layoutSeed"));
      job.addProperty("decorVersion", 3);
      SeededConstruction.begin(t, job, p, null);
    } else {
      var template = NativeCatalog.template(p).deepCopy();
      if (p.get("id").getAsString().equals("moated_fortress")) MoatControls.dryCommission(template);
      job.add("template", template);
    }
    t.add("job", job);
    SettlementState.get(w).checkpoint(w);
  }

  private static BlockPos origin(ServerWorld w, JsonObject t, JsonObject template, int candidate) {
    boolean seeded = template.has("nativeSnapshot");
    int
        radius =
            seeded
                ? (template.getAsJsonArray("blocks").size() > 8000
                        ? new int[] {36, 48, 64, 80}
                        : new int[] {24, 36, 48})
                    [candidate / 8]
                : 32 + candidate / 8 * 20,
        dx = (int) Math.round(Math.cos(candidate * Math.PI / 4) * radius),
        dz = (int) Math.round(Math.sin(candidate * Math.PI / 4) * radius);
    int x = pos(t).getX() + dx - template.get("width").getAsInt() / 2,
        z = pos(t).getZ() + dz - template.get("depth").getAsInt() / 2;
    if (!w.isChunkLoaded(x >> 4, z >> 4))
      throw new IllegalStateException("Survey terrain is unloaded");
    int y =
        w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z)
            - template.getAsJsonObject("entry").get("y").getAsInt();
    return new BlockPos(x, y, z);
  }

  private static BlockPos cell(BlockPos origin, JsonArray c) {
    return origin.add(c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt());
  }

  static void build(ServerWorld w, JsonObject t) {
    JsonObject job = t.getAsJsonObject("job");
    if (NativeFactions.defeated(t)) return;
    var actor =
        w.getEntity(
            UUID.fromString(
                t.get("builder").getAsString().isEmpty()
                    ? "00000000-0000-0000-0000-000000000000"
                    : t.get("builder").getAsString()));
    if (actor instanceof WorkerEntity worker && FactionCustody.busy(worker)) {
      job.addProperty("status", "Foreman's faction custody is paused; repair storage/restart");
      return;
    }
    String phase = job.get("phase").getAsString();
    if (phase.equals("funding") && (ClearingOrders.blocks(t) || job.has("clearingRequired") && job.get("clearingRequired").getAsBoolean())) {
      job.addProperty("status", "Clearing review/approval pending; use Clearing order status or cancel clearing");
      return;
    }
    if (phase.equals("generating") || phase.equals("pricing")) {
      SeededConstruction.poll(w, t, job);
      return;
    }
    JsonObject template =
        job.has("template") ? job.getAsJsonObject("template") : NativeCatalog.template(project(t));
    JsonArray cells = template.getAsJsonArray("blocks"),
        palette = template.getAsJsonArray("palette");
    if (phase.equals("survey")) {
      int candidate = job.get("candidate").getAsInt();
      int candidates = template.has("nativeSnapshot") && cells.size() > 8000 ? 32 : 24;
      if (candidate >= candidates) {
        t.remove("job");
        t.addProperty("blocked", true);
        SettlementState.get(w).checkpoint(w);
        return;
      }
      BlockPos o =
          job.has("x")
              ? new BlockPos(
                  job.get("x").getAsInt(), job.get("y").getAsInt(), job.get("z").getAsInt())
              : origin(w, t, template, candidate);
      if (!job.has("x")) {
        job.addProperty("x", o.getX());
        job.addProperty("y", o.getY());
        job.addProperty("z", o.getZ());
      }
      if (!template.has("nativeSnapshot") && !job.has("palette"))
        job.add("palette", NativePalette.sample(w, o, template));
      if (template.has("nativeSnapshot")
          ? !NativePlots.heightAllowed(o, template, w.getBottomY(), w.getTopY())
          : o.getY() < w.getBottomY()
              || o.getY() + template.get("height").getAsInt() >= w.getTopY()) {
        reject(job);
        return;
      }
      if (PublicSpaces.fixtureOverlap(SettlementState.get(w).towns,o,template)) { reject(job); return; }
      if (template.has("nativeSnapshot")) {
        if (NativePlots.collidesWithCompleted(SettlementState.get(w).towns, o, template)) {
          reject(job);
          return;
        }
      } else {
        for (JsonElement other : t.getAsJsonArray("completed")) {
          JsonObject b = other.getAsJsonObject();
          if (new Box(
                  o.getX(),
                  o.getY(),
                  o.getZ(),
                  o.getX() + template.get("width").getAsInt(),
                  o.getY() + template.get("height").getAsInt(),
                  o.getZ() + template.get("depth").getAsInt())
              .intersects(
                  new Box(
                      b.get("x").getAsInt() - 2,
                      b.get("y").getAsInt(),
                      b.get("z").getAsInt() - 2,
                      b.get("x").getAsInt() + b.get("w").getAsInt() + 2,
                      b.get("y").getAsInt() + b.get("h").getAsInt(),
                      b.get("z").getAsInt() + b.get("d").getAsInt() + 2))) {
            reject(job);
            return;
          }
        }
      }
      int cursor = job.get("cursor").getAsInt();
      JsonArray before = job.getAsJsonArray("before"), bp = job.getAsJsonArray("beforePalette");
      Map<String, Integer> names = new HashMap<>();
      for (int i = 0; i < bp.size(); i++) names.put(bp.get(i).getAsString(), i);
      for (int n = 0; n < CELLS_PER_TICK && cursor < cells.size(); n++, cursor++) {
        JsonArray c = cells.get(cursor).getAsJsonArray();
        BlockPos at = cell(o, c);
        if (!w.isChunkLoaded(at)) {
          job.addProperty(
              "status",
              "Waiting for survey chunks at "
                  + at.toShortString()
                  + " · candidate "
                  + candidate
                  + " · "
                  + job.get("lastReject"));
          return;
        }
        boolean replaceable = replaceable(w, at, template, c.get(1).getAsInt(), c.get(2).getAsInt(), t);
        boolean clearing = c.get(1).getAsInt() > 0 && !w.getBlockState(at).isAir()
            && !w.getBlockState(at).isReplaceable() && ClearingOrders.surveyCandidate(w, t, at);
        if (c.get(1).getAsInt() == 0 && !w.getBlockState(at.down()).isSolidBlock(w, at.down())
            || !replaceable && !clearing) {
          job.addProperty(
              "lastReject",
              w.getBlockState(at).toString()
                  + " support "
                  + w.getBlockState(at.down())
                  + " at "
                  + at.toShortString());
          reject(job);
          return;
        }
        if (clearing) job.addProperty("clearingRequired", true);
        String old = NativeCatalog.encode(w.getBlockState(at));
        if (!names.containsKey(old)) {
          names.put(old, bp.size());
          bp.add(old);
        }
        before.add(names.get(old));
        job.addProperty("cursor", cursor + 1);
      }
      job.addProperty("cursor", cursor);
      if (cursor == cells.size()) {
        var entry = template.getAsJsonObject("entry");
        BlockPos approach =
            o.add(
                entry.get("x").getAsInt(),
                entry.get("y").getAsInt(),
                entry.get("z").getAsInt() - 2);
        if (template.has("nativeSnapshot")
            ? !NativePlots.exits(w, o, template)
            : !w.isChunkLoaded(approach)
                || !w.getBlockState(approach).isAir()
                || !w.getBlockState(approach.up()).isAir()
                || !w.getBlockState(approach.down()).isSolidBlock(w, approach.down())) {
          reject(job);
          return;
        }
        job.addProperty("x", o.getX());
        job.addProperty("y", o.getY());
        job.addProperty("z", o.getZ());
        if (template.has("nativeSnapshot")) {
          SeededConstruction.begin(t, job, project(t), NativeSurvey.observations(w, o, template));
          SettlementState.get(w).checkpoint(w);
          return;
        }
        job.add(
            "needs",
            NativeEconomy.needs(
                template,
                job.getAsJsonObject("palette"),
                project(t).has("special") && project(t).get("special").getAsBoolean()));
        job.addProperty("phase", "funding");
        job.addProperty("since", w.getTime());
        job.addProperty("cursor", 0);
        job.addProperty("status", "Local plot surveyed; waiting for shared materials");
        SettlementState.get(w).checkpoint(w);
      }
      return;
    }
    BlockPos o =
        new BlockPos(job.get("x").getAsInt(), job.get("y").getAsInt(), job.get("z").getAsInt());
    if (phase.equals("funding")) {
      if (funded(t)) {
        job.addProperty("phase", "walking");
        job.addProperty("since", w.getTime());
        job.addProperty("status", "Builder is walking to the surveyed plot");
        SettlementState.get(w).checkpoint(w);
      }
      return;
    }
    if (phase.equals("walking")) {
      VillagerEntity b = builder(w, t);
      if (b == null) {
        job.addProperty("status", "Waiting for the loaded Village Builder");
        return;
      }
      JsonObject en = template.getAsJsonObject("entry");
      BlockPos target =
          o.add(en.get("x").getAsInt(), en.get("y").getAsInt(), en.get("z").getAsInt() - 2);
      if (w.getTime() - job.get("since").getAsLong() > 1800) {
        job.addProperty(
            "status", "Builder approach blocked. Clear the route, then /livingvillages retry.");
        return;
      }
      if (!b.getBlockPos().isWithinDistance(target, 3)) {
        if (w.getTime() % 20 == 0) {
          b.getBrain().remember(MemoryModuleType.WALK_TARGET, new WalkTarget(target, .7F, 2));
          b.getNavigation()
              .startMovingTo(target.getX() + .5, target.getY(), target.getZ() + .5, .7);
        }
        return;
      }
      if (template.has("nativeSnapshot")) {
        if (NativePlots.collidesWithCompleted(SettlementState.get(w).towns, o, template)) {
          job.addProperty(
              "status", "A neighboring building now reserves this plot; resurvey before payment");
          return;
        }
        int verify = job.has("verificationCursor") ? job.get("verificationCursor").getAsInt() : 0;
        JsonArray before = job.getAsJsonArray("before"),
            originals = job.getAsJsonArray("beforePalette");
        for (int n = 0; n < CELLS_PER_TICK && verify < cells.size(); n++, verify++) {
          JsonArray c = cells.get(verify).getAsJsonArray();
          BlockPos at = cell(o, c);
          if (!w.isChunkLoaded(at)) {
            job.addProperty("status", "Waiting to recheck loaded survey terrain before payment");
            return;
          }
          if (!w.getBlockState(at)
                  .equals(
                      NativeCatalog.state(
                          originals.get(before.get(verify).getAsInt()).getAsString()))
              || !replaceable(w, at, template, c.get(1).getAsInt(), c.get(2).getAsInt(), t)) {
            job.addProperty("verificationCursor", 0);
            job.addProperty(
                "status",
                "Survey changed at "
                    + at.toShortString()
                    + "; restore it and retry, or resurvey before payment");
            return;
          }
        }
        job.addProperty("verificationCursor", verify);
        if (verify < cells.size()) return;
        if (!NativePlots.exits(w, o, template)) {
          job.addProperty("status", "Repair the saved exits before payment");
          return;
        }
        if (!funded(t)) {
          job.addProperty("phase", "funding");
          return;
        }
      }
      for (var e : project(t).getAsJsonObject("needs").entrySet())
        t.getAsJsonObject("credit")
            .addProperty(e.getKey(), Math.max(0, credit(t, e.getKey()) - e.getValue().getAsInt()));
      job.addProperty("phase", "building");
      job.addProperty("status", "Building the village addition");
      SettlementState.get(w).checkpoint(w);
      return;
    }
    if (NativeFactions.hostile(t) && Set.of("building", "finishing", "stocking").contains(phase)) {
      var staff = builder(w, t);
      if (staff instanceof WorkerEntity equipped
          && WorkerEngine.tool(equipped, AxeItem.class, Blocks.OAK_LOG.getDefaultState()).isEmpty())
        NativeFactions.equip(w, t, equipped);
      if (!(staff instanceof WorkerEntity foreman)
          || !foreman.isAlive()
          || WorkerEngine.tool(foreman, AxeItem.class, Blocks.OAK_LOG.getDefaultState())
              .isEmpty()) {
        job.addProperty(
            "status", "Construction needs the loaded foreman and an intact axe from camp stores");
        return;
      }
      if (!foreman.getBlockPos().isWithinDistance(o, 96)) {
        job.addProperty("status", "Construction waits for its foreman at the local plot");
        return;
      }
    }
    if (phase.equals("stocking")) {
      JsonArray claimed = job.getAsJsonArray("stocked");
      for (JsonElement e : template.getAsJsonArray("containers")) {
        JsonObject c = e.getAsJsonObject();
        String key = c.get("key").getAsString();
        if (claimed.contains(new JsonPrimitive(key))) continue;
        BlockPos at = o.add(c.get("x").getAsInt(), c.get("y").getAsInt(), c.get("z").getAsInt());
        if (!w.isChunkLoaded(at)) return;
        var inventory = NativeInventories.at(w, at);
        claimed.add(key);
        SettlementState.get(w).checkpoint(w);
        if (inventory != null && inventory.isEmpty()) {
          JsonArray items;
          if (c.has("items")) items = c.getAsJsonArray("items");
          else {
            JsonObject pools = c.getAsJsonObject("supplies"),
                source = job.getAsJsonObject("palette");
            String biome = source.get("biome").getAsString(),
                wood = source.get("wood").getAsString(),
                theme =
                    biome.contains("badlands")
                        ? "badlands"
                        : biome.contains("desert")
                            ? "desert"
                            : biome.contains("snow")
                                ? "snowy"
                                : biome.contains("taiga")
                                    ? "taiga"
                                    : biome.contains("swamp")
                                        ? "swamp"
                                        : wood.equals("oak") ? "plains" : wood;
            items = pools.has(theme) ? pools.getAsJsonArray(theme) : pools.getAsJsonArray("plains");
          }
          java.util.List<ItemStack> supplies = new java.util.ArrayList<>();
          for (JsonElement item : items) {
            JsonObject row = item.getAsJsonObject();
            var id = Identifier.of(row.get("typeId").getAsString());
            if (!Registries.ITEM.containsId(id))
              throw new IllegalStateException("Unmapped room supply " + id);
            supplies.add(new ItemStack(Registries.ITEM.get(id), row.get("amount").getAsInt()));
          }
          NativeInventories.add(inventory, supplies);
        }
        job.addProperty("status", "Stocking room supplies once");
        return;
      }
      complete(w, t, template, o);
      return;
    }
    if (phase.equals("finishing")) {
      int cursor = job.get("cursor").getAsInt();
      for (int n = 0; n < 256 && cursor < cells.size(); n++, cursor++) {
        JsonArray c = cells.get(cursor).getAsJsonArray();
        BlockPos at = cell(o, c);
        if (!w.isChunkLoaded(at)) return;
        BlockState
            expected =
                SeededConstruction.state(
                    template,
                    palette.get(c.get(3).getAsInt()).getAsString(),
                    job.getAsJsonObject("palette")),
            actual = w.getBlockState(at);
        if (actual.isOf(expected.getBlock()) && !actual.isAir())
          w.setBlockState(at, Block.postProcessState(actual, w, at), Block.NOTIFY_ALL);
        job.addProperty("cursor", cursor + 1);
      }
      SettlementState.get(w).markDirty();
      if (cursor == cells.size()) {
        job.addProperty("phase", "stocking");
        job.add("stocked", new JsonArray());
        SettlementState.get(w).checkpoint(w);
      }
      return;
    }
    int cursor = job.get("cursor").getAsInt();
    JsonArray before = job.getAsJsonArray("before"), bp = job.getAsJsonArray("beforePalette");
    for (int n = 0; n < 64 && cursor < cells.size(); n++, cursor++) {
      JsonArray c = cells.get(cursor).getAsJsonArray();
      BlockPos at = cell(o, c);
      if (!w.isChunkLoaded(at)) {
        job.addProperty("status", "Construction waits for loaded terrain");
        return;
      }
      BlockState
          after =
              SeededConstruction.state(
                  template,
                  palette.get(c.get(3).getAsInt()).getAsString(),
                  job.getAsJsonObject("palette")),
          old = NativeCatalog.state(bp.get(before.get(cursor).getAsInt()).getAsString()),
          actual = w.getBlockState(at);
      if (!actual.equals(old) && !actual.isOf(after.getBlock())) {
        job.addProperty("status", "Construction waits for a changed cell at " + at.toShortString());
        return;
      }
      if (w.getBlockEntity(at) != null && !actual.equals(after)) {
        job.addProperty(
            "status", "Construction preserves a new inventory at " + at.toShortString());
        return;
      }
      if (!actual.isOf(after.getBlock()))
        w.setBlockState(at, after, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
      job.addProperty("cursor", cursor + 1);
    }
    if (NativeFactions.hostile(t) && builder(w, t) instanceof WorkerEntity foreman) {
      var axe = WorkerEngine.tool(foreman, AxeItem.class, Blocks.OAK_LOG.getDefaultState());
      if (!axe.isEmpty()) axe.damage(1, foreman, net.minecraft.entity.EquipmentSlot.MAINHAND);
    }
    SettlementState.get(w).markDirty();
    job.addProperty("status", "Building: " + Math.round((cursor * 100.0) / cells.size()) + "%");
    if (cursor == cells.size()) {
      job.addProperty("phase", "finishing");
      job.addProperty("cursor", 0);
      job.addProperty("status", "Joining fences and checking fixtures");
      SettlementState.get(w).checkpoint(w);
    }
  }

  private static void reject(JsonObject job) {
    job.remove("clearingRequired");
    job.remove("palette");
    job.remove("x");
    job.remove("y");
    job.remove("z");
    job.addProperty("candidate", job.get("candidate").getAsInt() + 1);
    job.addProperty("cursor", 0);
    job.add("before", new JsonArray());
    job.add("beforePalette", new JsonArray());
  }

  private static void complete(ServerWorld w, JsonObject t, JsonObject template, BlockPos o) {
    // Persist native cells/containers before committing completion. If saving
    // stops here, the still-pending journal can safely adopt its placed cells.
    w.getChunkManager().save(true);
    JsonObject b = new JsonObject();
    b.addProperty("faction", NativeFactions.faction(t));
    if (template.has("sourcePalette"))
      b.add("sourcePalette", template.get("sourcePalette").deepCopy());
    if (template.has("moatBasin")) b.add("moatBasin", template.get("moatBasin").deepCopy());
    b.add("beds", template.get("beds").deepCopy());
    b.add("workplaces", template.get("workplaces").deepCopy());
    if(template.has("herbalSites"))b.add("herbalSites",template.get("herbalSites").deepCopy());
    if (template.has("layoutSeed")) {
      b.add("layoutSeed", template.get("layoutSeed"));
      b.add("decorVersion", template.get("decorVersion"));
    }
    b.addProperty("file", project(t).get("file").getAsString());
    b.addProperty("x", o.getX());
    b.addProperty("y", o.getY());
    b.addProperty("z", o.getZ());
    b.addProperty("w", template.get("width").getAsInt());
    b.addProperty("h", template.get("height").getAsInt());
    b.addProperty("d", template.get("depth").getAsInt());
    int number = t.getAsJsonArray("completed").size() + 1;
    b.addProperty(
        "name",
        new String[] {"Copper", "Silver", "Golden", "Mossy", "Quiet", "Morning"}
                [Math.floorMod(pos(t).hashCode() + number, 6)]
            + " "
            + new String[] {"Willow", "Maple", "Stone", "Garden", "Lantern", "Harbor"}
                [Math.floorMod(pos(t).hashCode() / 6 + number, 6)]
            + " "
            + new String[] {"House", "Hall", "Court", "Workshop", "Tower", "Lodge"}
                [Math.floorMod(number, 6)]
            + " "
            + String.format("%02d", number));
    b.add("stocked", t.getAsJsonObject("job").get("stocked").deepCopy());
    b.add("palette", t.getAsJsonObject("job").get("palette").deepCopy());
    PublicSpaces.uniqueName(w,t,b);
    ClerkSources.completeConstruction(t,b);
    t.getAsJsonArray("completed").add(b);
    if (NativeFactions.hostile(t)) {
      if (!t.has("stores")) t.add("stores", new JsonArray());
      for (var element : template.getAsJsonArray("containers")) {
        var c = element.getAsJsonObject();
        long at =
            o.add(c.get("x").getAsInt(), c.get("y").getAsInt(), c.get("z").getAsInt()).asLong();
        var value = new JsonPrimitive(at);
        if (!t.getAsJsonArray("stores").contains(value)) t.getAsJsonArray("stores").add(value);
      }
    }
    t.remove("job");
    t.addProperty("age", 0L);
    // Every unbuilt layout can be planned, including landmarks in a new settlement.
    Set<String> done = new HashSet<>();
    for (JsonElement e : t.getAsJsonArray("completed"))
      done.add(e.getAsJsonObject().get("file").getAsString());
    List<JsonObject> next =
        NativeCatalog.layouts().stream()
            .filter(e -> !done.contains(e.get("file").getAsString()))
            .toList();
    if (!next.isEmpty())
      t.addProperty(
          "project",
          next.get(Math.floorMod(pos(t).hashCode() + number * 17, next.size()))
              .get("file")
              .getAsString());
    t.addProperty("layoutSeed", Integer.toUnsignedLong(w.random.nextInt()));
    SettlementState.get(w).checkpoint(w);
    for (ServerPlayerEntity p : w.getPlayers())
      if (p.getBlockPos().isWithinDistance(pos(t), 128))
        p.sendMessage(
            Text.literal(
                    t.get("name").getAsString() + " completed " + b.get("name").getAsString() + ".")
                .formatted(Formatting.GREEN),
            false);
  }

  static void employ(ServerWorld w, JsonObject town) {
    Set<String> occupied = new HashSet<>();
    for (JsonElement e : town.getAsJsonArray("residents")) {
      var r = e.getAsJsonObject();
      if (r.has("slot")) occupied.add(r.get("slot").getAsString());
    }
    for (JsonElement e : town.getAsJsonArray("residents")) {
      var r = e.getAsJsonObject();
      if (r.has("slot") || r.has("manual") && r.get("manual").getAsBoolean() && !r.has("replacement")) continue;
      Entity entity = w.getEntity(UUID.fromString(r.get("uuid").getAsString()));
      if (!(entity instanceof WorkerEntity worker) || FactionCustody.busy(worker) || NativeHostileSites.staged(town, worker.getUuidAsString())) continue;
      boolean assigned = false;
      for (JsonElement b : town.getAsJsonArray("completed")) {
        var building = b.getAsJsonObject();
        JsonArray workplaces =
            building.has("workplaces")
                ? building.getAsJsonArray("workplaces")
                : NativeCatalog.template(NativeCatalog.byFile(building.get("file").getAsString()))
                    .getAsJsonArray("workplaces");
        for (JsonElement slot : workplaces) {
          var job = slot.getAsJsonObject();
          String key = building.get("file").getAsString() + ":" + job.get("slot");
          if (occupied.contains(key)) continue;
          JsonObject station = job.getAsJsonObject("station");
          BlockPos at =
              new BlockPos(
                  building.get("x").getAsInt() + station.get("x").getAsInt(),
                  building.get("y").getAsInt() + station.get("y").getAsInt(),
                  building.get("z").getAsInt() + station.get("z").getAsInt());
          if (!w.isChunkLoaded(at)
              || !Registries.BLOCK
                  .getId(w.getBlockState(at).getBlock())
                  .toString()
                  .equals(job.get("stationType").getAsString())) continue;
          String role = job.get("role").getAsString();
          if (NativeFactions.hostile(town) && r.has("role") && !r.get("role").getAsString().equals("citizen") && !r.get("role").getAsString().equals(role)) continue;
          worker.role(role);
          worker.work.putLong("station", at.asLong());
          worker.work.putString(
              "stationType", Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString());
          r.addProperty("slot", key);
          r.addProperty("role", role);
          r.remove("replacement");
          occupied.add(key);
          SettlementState.get(w).markDirty();
          assigned = true;
          break;
        }
        if (assigned) break;
      }
    }
  }

  public static boolean protectedAt(ServerWorld w, BlockPos p) {
    return protectedAt(w, p, null);
  }

  static boolean protectedAt(ServerWorld w, BlockPos p, JsonObject ownJob) {
    for (JsonElement e : SettlementState.get(w).towns) {
      JsonObject t = e.getAsJsonObject();
      for (JsonElement b : t.getAsJsonArray("completed")) {
        JsonObject r = b.getAsJsonObject();
        if (p.getX() >= r.get("x").getAsInt()
            && p.getX() < r.get("x").getAsInt() + r.get("w").getAsInt()
            && p.getY() >= r.get("y").getAsInt()
            && p.getY() < r.get("y").getAsInt() + r.get("h").getAsInt()
            && p.getZ() >= r.get("z").getAsInt()
            && p.getZ() < r.get("z").getAsInt() + r.get("d").getAsInt()) return true;
      }
      if (t != ownJob && t.has("job")) {
        JsonObject j = t.getAsJsonObject("job");
        if (j.has("x")) {
          JsonObject l = project(t);
          if (p.getX() >= j.get("x").getAsInt()
              && p.getX() < j.get("x").getAsInt() + l.get("width").getAsInt()
              && p.getZ() >= j.get("z").getAsInt()
              && p.getZ() < j.get("z").getAsInt() + l.get("depth").getAsInt()) return true;
        }
      }
    }
    return false;
  }

  private SettlementRuntime() {}
}

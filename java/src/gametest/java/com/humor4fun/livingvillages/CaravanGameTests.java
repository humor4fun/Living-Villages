package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

/** Actual production adapters and native files. Prefix retries are not power-loss certification. */
public class CaravanGameTests implements FabricGameTest {
  @FunctionalInterface
  interface Checked {
    void run() throws Exception;
  }

  static void checked(Checked task) {
    try {
      task.run();
    } catch (Exception ex) {
      throw new RuntimeException(ex);
    }
  }

  static ItemStack original() {
    var item = new ItemStack(Items.DIAMOND_PICKAXE);
    item.setDamage(47);
    item.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Caravan original"));
    var opaque = new NbtCompound();
    opaque.putString("foreign:provenance", "original physical stack");
    item.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(opaque));
    return item;
  }

  static NbtCompound initial() {
    var r = new NbtCompound();
    r.putInt("version", 1);
    r.putUuid("id", UUID.randomUUID());
    r.put("operations", new NbtCompound());
    var m = new NbtCompound();
    m.putString("phase", "forming");
    m.putString("owner", "");
    m.putInt("chests", 1);
    m.putInt("cursor", 0);
    m.putLongArray("points", new long[] {0});
    var members = new NbtList();
    for (int i = 0; i < 10; i++) {
      var member = new NbtCompound();
      member.putUuid("uuid", UUID.randomUUID());
      member.putBoolean("dead", true);
      members.add(member);
    }
    m.put("members", members);
    r.put("manifest", m);
    return r;
  }

  static final class Fixture implements AutoCloseable {
    final TestContext c;
    final net.minecraft.server.world.ServerWorld w;
    final CaravanJournal journal;
    final Path file;
    final CaravanPackEntity pack;
    final BlockPos source, destination;
    final CaravanCustody custody;

    Fixture(TestContext c) throws Exception {
      this.c = c;
      w = c.getWorld();
      var root = initial();
      file = Caravans.directory(w).resolve("fixtures").resolve(root.getUuid("id") + ".nbt");
      journal = CaravanJournal.open(file, root);
      custody = new CaravanCustody(w, journal);
      source = c.getAbsolutePos(new BlockPos(2, 2, 2));
      destination = source.east(4);
      w.setBlockState(source, Blocks.BARREL.getDefaultState());
      w.setBlockState(destination, Blocks.BARREL.getDefaultState());
      w.setBlockState(source.down(), Blocks.STONE.getDefaultState());
      pack = VillageEntities.CARAVAN_PACK.create(w);
      pack.convoy = root.getUuid("id").toString();
      pack.refreshPositionAndAngles(source.getX() + .5, source.getY(), source.getZ() + 2.5, 0, 0);
      w.spawnEntity(pack);
    }

    NativeStoreCustody.Slot sourceSlot() {
      return NativeStoreCustody.slots(w, source).getFirst();
    }

    NativeStoreCustody.Slot outputSlot() {
      return NativeStoreCustody.slots(w, destination).getFirst();
    }

    @Override
    public void close() {
      pack.discard();
    }
  }

  static void finish(CaravanCustody custody, String id) throws Exception {
    for (int i = 0;
        i < 4 && !Set.of("done", "aborted").contains(custody.op(id).getString("phase"));
        i++) custody.recover(id);
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void originalNativeStackMovesFromStoreIntoActualAnimalAndReloadsWal(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    var original = original();
                    f.sourceSlot().inventory().setStack(0, original.copy());
                    f.custody.begin(
                        "load-0",
                        f.custody.blockAddress(f.sourceSlot()),
                        CaravanCustody.packAddress(f.pack, 0));
                    finish(f.custody, "load-0");
                    c.assertTrue(
                        f.sourceSlot().inventory().getStack(0).isEmpty(),
                        "Original source was physically debited");
                    c.assertTrue(
                        ItemStack.areEqual(original, f.pack.cargo.getStack(0)),
                        "Actual animal keeps all opaque native components");
                    var reopened = CaravanJournal.open(f.file, null);
                    c.assertTrue(
                        reopened
                            .read()
                            .getCompound("operations")
                            .getCompound("load-0")
                            .contains("sourceProof", 10),
                        "Proof is in actual private WAL");
                    var saved = RouteEntityIO.persist(f.w, f.pack, CaravanCustody.NONE, null);
                    c.assertTrue(
                        saved.contains(CaravanPackEntity.CARGO, 10),
                        "Actual native entity file contains animal cargo");
                    c.complete();
                  }
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void carrierRemovalCannotErasePrivatePhysicalDebitProof(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    var original = original();
                    f.pack.cargo.setStack(0, original.copy());
                    var source = CaravanCustody.packAddress(f.pack, 0);
                    var target = f.custody.blockAddress(f.outputSlot());
                    f.custody.begin("unload-0", source, target);
                    c.assertTrue(
                        f.pack.cargo.isEmpty(), "Carrier physically debited before removal");
                    f.pack.discard();
                    var reopened = new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
                    finish(reopened, "unload-0");
                    c.assertTrue(
                        ItemStack.areEqual(original, f.outputSlot().inventory().getStack(0)),
                        "Original carrier proof admits exact native cargo after entity removal");
                    var record = reopened.op("unload-0");
                    c.assertTrue(
                        record.contains("creditProof", 10), "Checked output provenance retained");
                    c.complete();
                  }
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void thirdRecipientAndDestroyedCollectorDoNotReplayAnArrival(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    var item = original();
                    f.pack.cargo.setStack(0, item.copy());
                    f.custody.begin(
                        "unload-0",
                        CaravanCustody.packAddress(f.pack, 0),
                        f.custody.blockAddress(f.outputSlot()));
                    f.custody.recover(
                        "unload-0"); // Durable public credit exists; private WAL is still admit.
                    var third = new net.minecraft.inventory.SimpleInventory(1);
                    third.setStack(0, f.outputSlot().inventory().removeStack(0));
                    f.w.setBlockState(f.destination, Blocks.AIR.getDefaultState());
                    f.pack.discard();
                    var reopened = new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
                    finish(reopened, "unload-0");
                    finish(reopened, "unload-0");
                    c.assertTrue(
                        ItemStack.areEqual(item, third.getStack(0)),
                        "Independent third recipient keeps the original stack");
                    c.assertTrue(
                        reopened.op("unload-0").getString("phase").equals("done"),
                        "Chunk credit receipt survives removed collector and original animal");
                    c.complete();
                  }
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void nativeWriteFailureRetainsSourceReceiptAndForeignEditsAcrossRetry(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    var original = original();
                    f.sourceSlot().inventory().setStack(0, original.copy());
                    var source = f.custody.blockAddress(f.sourceSlot());
                    boolean[] failed = {false};
                    var injected =
                        new CaravanCustody(
                            f.w,
                            f.journal,
                            (name, after) -> {
                              if (!failed[0] && name.equals("write") && after) {
                                failed[0] = true;
                                throw new IOException("native source saved prefix");
                              }
                            });
                    try {
                      injected.begin("load-0", source, CaravanCustody.packAddress(f.pack, 0));
                      throw new AssertionError("Fault must reach real native write");
                    } catch (IOException expected) {
                    }
                    f.sourceSlot().inventory().setStack(0, new ItemStack(Items.EMERALD, 3));
                    var reopened = new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
                    finish(reopened, "load-0");
                    c.assertTrue(
                        ItemStack.areEqual(original, f.pack.cargo.getStack(0)),
                        "Original debited payload survives native source-file prefix");
                    c.assertTrue(
                        f.sourceSlot().inventory().getStack(0).getCount() == 3,
                        "Foreign source edit remains freely accessible and untouched");
                    c.complete();
                  }
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void failedDetachedOutputNeverPublishesUnprovedCargo(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    f.pack.cargo.setStack(0, original());
                    f.custody.begin(
                        "unload-0",
                        CaravanCustody.packAddress(f.pack, 0),
                        f.custody.blockAddress(f.outputSlot()));
                    var injected =
                        new CaravanCustody(
                            f.w,
                            f.journal,
                            (name, after) -> {
                              if (name.equals("read") && after)
                                throw new IOException("detached output readback prefix");
                            });
                    try {
                      injected.recover("unload-0");
                      throw new AssertionError("Fault must reach checked output IO");
                    } catch (IOException expected) {
                    }
                    c.assertTrue(
                        f.outputSlot().inventory().isEmpty(),
                        "No unproven item was temporarily exposed to player/hopper");
                    c.assertTrue(
                        f.custody.op("unload-0").getString("phase").equals("admit"),
                        "Exact original payload remains in private authority");
                    var reopened = new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
                    finish(reopened, "unload-0");
                    c.assertTrue(
                        ItemStack.areEqual(original(), f.outputSlot().inventory().getStack(0)),
                        "Retry publishes original once");
                    c.complete();
                  }
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void fullDestinationWaitsAndResumesWithPhysicalCargoProof(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    f.pack.cargo.setStack(0, original());
                    var address = f.custody.blockAddress(f.outputSlot());
                    f.outputSlot().inventory().setStack(0, new ItemStack(Items.STONE, 64));
                    f.custody.begin("unload-0", CaravanCustody.packAddress(f.pack, 0), address);
                    try {
                      f.custody.recover("unload-0");
                      throw new AssertionError("Occupied output must wait");
                    } catch (IOException expected) {
                    }
                    c.assertTrue(
                        f.custody
                            .op("unload-0")
                            .getCompound("payload")
                            .equals(original().encode(f.w.getRegistryManager())),
                        "Exact original remains privately owned");
                    f.outputSlot().inventory().removeStack(0);
                    finish(f.custody, "unload-0");
                    c.assertTrue(
                        ItemStack.areEqual(original(), f.outputSlot().inventory().getStack(0)),
                        "Free capacity resumes original transfer");
                    c.complete();
                  }
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void realHopperCanTakePublishedCargoBeforeArrivalCheckpoint(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  var f = new Fixture(c);
                  var item = original();
                  f.w.setBlockState(f.destination.down(), Blocks.HOPPER.getDefaultState());
                  f.w.setBlockState(f.destination.down(2), Blocks.BARREL.getDefaultState());
                  f.pack.cargo.setStack(0, item.copy());
                  f.custody.begin(
                      "unload-0",
                      CaravanCustody.packAddress(f.pack, 0),
                      f.custody.blockAddress(f.outputSlot()));
                  f.custody.recover("unload-0");
                  c.waitAndRun(
                      40,
                      () ->
                          checked(
                              () -> {
                                try (f) {
                                  var hopper = (Inventory) f.w.getBlockEntity(f.destination.down());
                                  var collector =
                                      (Inventory) f.w.getBlockEntity(f.destination.down(2));
                                  int count = 0;
                                  for (var inventory : List.of(hopper, collector))
                                    for (int n = 0; n < inventory.size(); n++)
                                      if (ItemStack.areItemsAndComponentsEqual(
                                          item, inventory.getStack(n)))
                                        count += inventory.getStack(n).getCount();
                                  c.assertTrue(
                                      count == 1,
                                      "Real native hopper moved the actual public original into a"
                                          + " third participant");
                                  c.assertTrue(
                                      f.outputSlot().inventory().isEmpty(),
                                      "Original arrival slot was emptied by native hopper ticks");
                                  f.w.setBlockState(f.destination, Blocks.AIR.getDefaultState());
                                  f.pack.discard();
                                  var reopened =
                                      new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
                                  finish(reopened, "unload-0");
                                  finish(reopened, "unload-0");
                                  c.assertTrue(
                                      reopened.op("unload-0").getString("phase").equals("done"),
                                      "Physical chunk receipt defeats replay after hopper"
                                          + " extraction and destroyed collector");
                                  c.complete();
                                }
                              }));
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void sourceFilePrefixRecoveryDoesNotRequireOriginalSourceStore(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    var item = original();
                    f.sourceSlot().inventory().setStack(0, item.copy());
                    f.custody.begin(
                        "load-0",
                        f.custody.blockAddress(f.sourceSlot()),
                        CaravanCustody.packAddress(f.pack, 0));
                    f.w.setBlockState(f.source, Blocks.AIR.getDefaultState());
                    var reopened = new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
                    finish(reopened, "load-0");
                    c.assertTrue(
                        ItemStack.areEqual(item, f.pack.cargo.getStack(0)),
                        "Checked source-file proof outlives removed source barrel");
                    c.complete();
                  }
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void actualFatalPackCasualtyPublishesLabeledRealRoadsideCargoOnce(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    var m = Caravans.manifest(f.journal);
                    m.putLongArray("points", new long[] {f.source.asLong()});
                    var pack = m.getList("members", 10).getCompound(8);
                    pack.putUuid("uuid", f.pack.getUuid());
                    pack.putBoolean("dead", false);
                    Caravans.manifest(f.journal, m);
                    for (int x = -6; x <= 6; x++)
                      for (int z = -6; z <= 6; z++) {
                        var at = f.source.add(x, 0, z);
                        if (f.w.getBlockState(at).isAir())
                          f.w.setBlockState(at.down(), Blocks.STONE.getDefaultState());
                      }
                    String id = f.journal.read().getUuid("id").toString();
                    Caravans.fleet(f.w).put(id, f.journal);
                    try {
                      f.pack.cargo.setStack(0, original());
                      f.pack.damage(f.w.getDamageSources().generic(), 1000);
                      c.assertTrue(
                          !f.pack.isAlive(),
                          "Actual native pack death followed checked physical extraction");
                      Caravans.deliver(f.w, f.journal);
                      m = Caravans.manifest(f.journal);
                      c.assertTrue(
                          m.getString("owner").equals("recovery")
                              && m.getString("phase").equals("lost"),
                          "Casualty has one recovery owner");
                      var at = BlockPos.fromLong(m.getLongArray("recoveryStores")[0]);
                      var store = (Inventory) f.w.getBlockEntity(at);
                      c.assertTrue(
                          ItemStack.areEqual(original(), store.getStack(0)),
                          "Real roadside store owns original opaque native cargo");
                      c.assertTrue(
                          ((net.minecraft.util.Nameable) store)
                              .getName()
                              .getString()
                              .equals("Fallen caravan"),
                          "Public collector is labeled");
                      var third = store.removeStack(0);
                      Caravans.deliver(f.w, f.journal);
                      c.assertTrue(
                          ItemStack.areEqual(original(), third) && store.isEmpty(),
                          "Repeated arrival never regenerates looted cargo");
                      c.complete();
                    } finally {
                      Caravans.fleet(f.w).remove(id);
                    }
                  }
                }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void nativeGuardRetaliatesAgainstActualConvoyAttacker(TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  try (var f = new Fixture(c)) {
                    var guard = VillageEntities.CARAVAN_CREW.create(f.w);
                    guard.company(f.pack.convoy, "guard", false);
                    guard.refreshPositionAndAngles(
                        f.pack.getX() + 1, f.pack.getY(), f.pack.getZ(), 0, 0);
                    f.w.spawnEntity(guard);
                    var attacker = net.minecraft.entity.EntityType.ZOMBIE.create(f.w);
                    attacker.refreshPositionAndAngles(
                        f.pack.getX() + 1, f.pack.getY(), f.pack.getZ() + 1, 0, 0);
                    f.w.spawnEntity(attacker);
                    try {
                      f.pack.damage(f.w.getDamageSources().mobAttack(attacker), 1);
                      float before = attacker.getHealth();
                      c.assertTrue(
                          Caravans.respond(f.w, f.journal, guard, List.of(guard, f.pack)),
                          "Guard responds to actual native hurt event");
                      c.assertTrue(
                          attacker.getHealth() < before,
                          "Native guard attack actually damages the aggressor");
                      c.assertTrue(
                          Caravans.manifest(f.journal)
                              .getUuid("attacker")
                              .equals(attacker.getUuid()),
                          "Saved guard duty targets actual attacker UUID");
                      c.complete();
                    } finally {
                      guard.discard();
                      attacker.discard();
                    }
                  }
                }));
  }

  /** Separate from endpoint transfer fixtures: the native engine must actually move the crew. */
  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 600)
  public void actualNativeNavigationVisitsIntermediateWaypointsWithoutTeleporting(TestContext c) {
    checked(
        () -> {
          var w = c.getWorld();
          var root = initial();
          var m = root.getCompound("manifest");
          var start = c.getAbsolutePos(new BlockPos(2, 2, 2));
          var points = new long[13];
          for (int i = 0; i < 13; i++) {
            var at = start.east(i);
            points[i] = at.asLong();
            w.setBlockState(at.down(), Blocks.COBBLESTONE.getDefaultState());
            w.setBlockState(at, Blocks.AIR.getDefaultState());
            w.setBlockState(at.up(), Blocks.AIR.getDefaultState());
          }
          String from = UUID.randomUUID().toString(),
              to = UUID.randomUUID().toString(),
              road = UUID.randomUUID().toString();
          var r = new com.google.gson.JsonObject();
          r.addProperty("id", road);
          r.addProperty("from", from);
          r.addProperty("to", to);
          r.addProperty("ready", true);
          var path = new com.google.gson.JsonArray();
          for (long n : points) path.add(n);
          r.add("points", path);
          WorkerRoutes.rows(w, "roads").add(r);
          m.putLongArray("points", points);
          m.putString("origin", from);
          m.putString("target", to);
          m.putString("phase", "travelling");
          var legs = new NbtList();
          legs.add(NbtString.of(road));
          m.put("legs", legs);
          var actor = VillageEntities.CARAVAN_CREW.create(w);
          actor.company(root.getUuid("id").toString(), "trader", false);
          actor.refreshPositionAndAngles(start.getX() + .5, start.getY(), start.getZ() + .5, 0, 0);
          w.spawnEntity(actor);
          var member = m.getList("members", 10).getCompound(0);
          member.putUuid("uuid", actor.getUuid());
          member.putBoolean("dead", false);
          var j =
              CaravanJournal.open(
                  Caravans.directory(w).resolve("fixtures").resolve(root.getUuid("id") + ".nbt"),
                  root);
          boolean[] intermediate = {false};
          c.runAtEveryTick(
              () ->
                  checked(
                      () -> {
                        if (actor.getX() > start.getX() + 3 && actor.getX() < start.getX() + 10)
                          intermediate[0] = true;
                        if (c.getTick() % 5 == 0 && !Caravans.manifest(j).getBoolean("cleaned"))
                          Caravans.travel(w, j);
                        if (Caravans.manifest(j).getBoolean("cleaned")) {
                          c.assertTrue(
                              intermediate[0],
                              "Native movement must visit intermediate positions, not only endpoint"
                                  + " fixtures");
                          WorkerRoutes.rows(w, "roads").remove(r);
                          actor.discard();
                          c.complete();
                        }
                      }));
        });
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 100)
  public void neutralCrewIsOutsideResidentRecruitmentAndHostileDuties(TestContext c) {
    var crew = VillageEntities.CARAVAN_CREW.create(c.getWorld());
    crew.company(UUID.randomUUID().toString(), "trader", true);
    var guard = VillageEntities.PILLAGER_RESIDENT.create(c.getWorld());
    c.assertTrue(
        !NativeFactions.enemy(guard, crew),
        "Pillager charter does not make company merchants faction enemies");
    c.assertTrue(
        !((Object) crew instanceof WorkerEntity),
        "Company crew cannot receive resident jobs or recruitment");
    c.assertTrue(
        !((Object) crew instanceof net.minecraft.entity.passive.VillagerEntity),
        "Native illager villager target goals cannot match neutral merchants");
    c.assertTrue(
        CaravanRules.APPEARANCES.size() == 5,
        "Five existing appearance identities remain distinct");
    c.complete();
  }

  /** Production-owned fixture: no crew/pack spawning, dead flags, phase or cursor writes. */
  static final class Journey {
    final TestContext c;
    final net.minecraft.server.world.ServerWorld w;
    final com.google.gson.JsonObject a, b, target;
    final List<com.google.gson.JsonObject> roads = new ArrayList<>();
    final BlockPos start, source, relayStore, destination, overflow;
    final List<NbtCompound> originalStacks = new ArrayList<>();
    final List<NbtCompound> fillerStacks = new ArrayList<>();
    final Set<UUID> intermediate = new HashSet<>();
    final Set<UUID> crossedRelay = new HashSet<>();
    CaravanJournal journal;
    String id;
    List<UUID> roster;
    boolean loaded, outputPaused, casualty;

    Journey(TestContext c, boolean fullOutput) throws Exception {
      this.c = c;
      w = c.getWorld();
      start = c.getAbsolutePos(new BlockPos(4, 2, 9));
      // The custom template reserves this entire footprint from neighboring native tests.
      for (int x = 0; x < 40; x++)
        for (int z = 0; z < 20; z++) {
          var floor = c.getAbsolutePos(new BlockPos(x, 1, z));
          w.setBlockState(floor, Blocks.COBBLESTONE.getDefaultState());
        }
      source = start.north(5);
      relayStore = start.east(12).north(5);
      destination = start.east(24).north(5);
      overflow = start.east(24).south(5);
      for (var at : List.of(source, relayStore, destination, overflow))
        w.setBlockState(at, Blocks.BARREL.getDefaultState());
      a = town(start, true, source);
      b = town(start.east(12), true, relayStore);
      target = town(start.east(24), false, destination);
      road(a, b, start, start.east(12));
      road(b, target, start.east(12), start.east(24));
      for (int slot = 0; slot < 27; slot++) {
        var item = slot == 0 ? original() : new ItemStack(Items.BREAD, slot + 1);
        var provenance = new NbtCompound();
        provenance.putString("foreign:journey", a.get("id").getAsString());
        provenance.putInt("original-slot", slot);
        item.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(provenance));
        originalStacks.add((NbtCompound) item.encode(w.getRegistryManager()));
        inventory(source).setStack(slot, item);
        if (fullOutput) {
          var filler = new ItemStack(Items.STONE, 64);
          inventory(destination).setStack(slot, filler);
          fillerStacks.add((NbtCompound) filler.encode(w.getRegistryManager()));
        }
      }
      same(
          nativeStore(source),
          originalStacks,
          "All 27 source slots contain actual opaque native originals");
      if (fullOutput)
        same(
            nativeStore(destination), fillerStacks, "Physical destination is full before dispatch");
    }

    com.google.gson.JsonObject town(BlockPos at, boolean full, BlockPos store) {
      var t = new com.google.gson.JsonObject();
      t.addProperty("id", UUID.randomUUID().toString());
      t.addProperty("name", "Caravan journey fixture");
      t.addProperty("x", at.getX());
      t.addProperty("y", at.getY());
      t.addProperty("z", at.getZ());
      t.addProperty("faction", "friendly");
      t.addProperty("paused", false);
      t.addProperty("workersPaused", true);
      t.addProperty("blocked", true);
      t.addProperty("builder", "");
      t.addProperty("bank", 0L);
      t.addProperty("age", 0L);
      t.addProperty("last", w.getTime());
      t.addProperty("project", NativeCatalog.find("cottage", null).get("file").getAsString());
      t.add("credit", new com.google.gson.JsonObject());
      t.add("residents", new com.google.gson.JsonArray());
      var completed = new com.google.gson.JsonArray();
      for (int i = 0; i < (full ? 64 : 4); i++) completed.add(new com.google.gson.JsonObject());
      t.add("completed", completed);
      var stores = new com.google.gson.JsonArray();
      stores.add(store.asLong());
      t.add("stores", stores);
      SettlementState.get(w).towns.add(t);
      return t;
    }

    void road(
        com.google.gson.JsonObject from,
        com.google.gson.JsonObject to,
        BlockPos first,
        BlockPos last) {
      var road = new com.google.gson.JsonObject();
      road.addProperty("id", UUID.randomUUID().toString());
      road.addProperty("from", from.get("id").getAsString());
      road.addProperty("to", to.get("id").getAsString());
      road.addProperty("ready", true);
      var points = new com.google.gson.JsonArray();
      for (int x = first.getX(); x <= last.getX(); x++)
        points.add(new BlockPos(x, first.getY(), first.getZ()).asLong());
      road.add("points", points);
      WorkerRoutes.rows(w, "roads").add(road);
      roads.add(road);
    }

    Inventory inventory(BlockPos at) {
      return (Inventory) w.getBlockEntity(at);
    }

    static List<NbtCompound> stacks(NbtCompound inventory) {
      var result = new ArrayList<NbtCompound>();
      for (var entry : inventory.getList("Items", 10)) {
        var stack = ((NbtCompound) entry).copy();
        stack.remove("Slot");
        result.add(stack);
      }
      return result;
    }

    List<NbtCompound> nativeStore(BlockPos at) throws Exception {
      var saved = NativeStoreCustody.persist(w, at);
      for (var entry : saved.getList("block_entities", 10)) {
        var n = (NbtCompound) entry;
        if (n.getInt("x") == at.getX() && n.getInt("y") == at.getY() && n.getInt("z") == at.getZ())
          return stacks(n);
      }
      throw new AssertionError("Original physical store is absent from checked native chunk NBT");
    }

    List<NbtCompound> nativePack(CaravanPackEntity pack) throws Exception {
      return stacks(
          RouteEntityIO.persist(w, pack, CaravanCustody.NONE, null)
              .getCompound(CaravanPackEntity.CARGO));
    }

    NbtCompound disk() throws Exception {
      return FactionCustody.decode(Files.readAllBytes(Caravans.directory(w).resolve(id + ".nbt")));
    }

    void same(List<NbtCompound> actual, List<NbtCompound> expected, String message) {
      // Compare whole original stack NBT (count, damage, name and foreign components), never type
      // totals.
      var remaining = new ArrayList<>(actual);
      for (var item : expected)
        c.assertTrue(remaining.remove(item), message + ": missing original " + item);
      c.assertTrue(remaining.isEmpty(), message + ": unexpected physical stacks " + remaining);
    }

    void begin() throws Exception {
      var production = CaravanProduction.read(w);
      var sources = production.getCompound("sources");
      c.assertTrue(
          !sources.contains(a.get("id").getAsString())
              && !sources.contains(b.get("id").getAsString()),
          "Fresh full A and B have no source records or preseeded next links");
      // Seed only earned allowance to avoid a 12000-tick setup wait. No itinerary/next/manifest is
      // seeded.
      var allowance = new NbtCompound();
      allowance.putLong("bank", CaravanProduction.MIN_SHIPMENT);
      allowance.putLong("last", w.getTime());
      sources.put(a.get("id").getAsString(), allowance);
      CaravanProduction.write(w, production);
      c.assertTrue(
          !CaravanProduction.read(w)
              .getCompound("sources")
              .getCompound(a.get("id").getAsString())
              .contains("next"),
          "Production discovery starts without an A.next link");
      CaravanProduction.tick(
          w); // Real allowance -> discovery -> dispatch -> ten native births -> first load.
      var saved = FactionCustody.decode(Files.readAllBytes(CaravanProduction.path(w)));
      var origin = saved.getCompound("sources").getCompound(a.get("id").getAsString());
      c.assertTrue(
          origin.getString("next").equals(b.get("id").getAsString()),
          "Fresh A discovers B as full relay");
      var pending = origin.getCompound("pending");
      id = pending.getUuid("id").toString();
      c.assertTrue(
          pending.getInt("amount") == CaravanProduction.MIN_SHIPMENT && origin.getLong("bank") == 0,
          "Checked production file reserves exactly one earned allowance before physical dispatch");
      c.assertTrue(
          pending.getList("legs", 8).stream()
              .map(NbtElement::asString)
              .toList()
              .equals(roads.stream().map(r -> r.get("id").getAsString()).toList()),
          "Production reserves both actual verified legs");
      journal = Caravans.journal(w, id);
      var m = Caravans.manifest(journal);
      c.assertTrue(
          m.getString("phase").equals("forming")
              && m.getInt("chests") == 1
              && m.getList("sources", 10).size() == 27,
          "Real dispatch forms one 27-slot shipment, not a preseeded travelling manifest");
      c.assertTrue(
          m.getString("target").equals(target.get("id").getAsString()),
          "Full B relays toward growing C");
      roster =
          m.getList("members", 10).stream().map(e -> ((NbtCompound) e).getUuid("uuid")).toList();
      c.assertTrue(
          new HashSet<>(roster).size() == 10, "Dispatch assigned ten distinct native identities");
      fullRoster(m);
    }

    void fullRoster(NbtCompound m) throws Exception {
      var members = m.getList("members", 10);
      c.assertTrue(
          members.size() == 10
              && members.stream().noneMatch(e -> ((NbtCompound) e).getBoolean("dead")),
          "All eight crew and both animals remain live through formation and travel");
      for (int i = 0; i < 10; i++) {
        var member = members.getCompound(i);
        var actor = w.getEntity(roster.get(i));
        c.assertTrue(
            member.getUuid("uuid").equals(roster.get(i)) && actor != null && actor.isAlive(),
            "Original dispatched member stays loaded/alive");
        c.assertTrue(
            member.getString("role").equals(CaravanRules.ROSTER.get(i)),
            "Actual full roster preserves every role");
        c.assertTrue(
            i < 8 ? actor instanceof CaravanCrewEntity : actor instanceof CaravanPackEntity,
            "Native entity class matches full roster position");
      }
    }

    void observe() throws Exception {
      var m = Caravans.manifest(journal);
      if (m.getBoolean("cleaned")) return;
      if (!casualty) fullRoster(m);
      for (var uuid : roster) {
        var actor = w.getEntity(uuid);
        if (actor != null && actor.getX() > start.getX() + 3 && actor.getX() < start.getX() + 21)
          intermediate.add(uuid);
        if (actor != null
            && actor.getX() > start.getX() + 10.5
            && actor.getX() < start.getX() + 14.5) crossedRelay.add(uuid);
      }
      if (!loaded && m.getString("phase").equals("travelling")) {
        same(
            nativeStore(source), List.of(), "Loading physically debited the original source store");
        var physical = new ArrayList<NbtCompound>();
        for (int i = 8; i < 10; i++)
          physical.addAll(nativePack((CaravanPackEntity) w.getEntity(roster.get(i))));
        same(
            physical,
            originalStacks,
            "Actual two native animal files hold all 27 original stacks after formation");
        var ops = disk().getCompound("operations");
        for (int i = 0; i < 27; i++)
          c.assertTrue(
              ops.getCompound("load-" + i).getString("phase").equals("done")
                  && ops.getCompound("load-" + i).contains("sourceProof", 10)
                  && ops.getCompound("load-" + i).contains("creditProof", 10),
              "Actual private file retains checked source and carrier proof for every loaded slot");
        loaded = true;
      }
    }

    void retainPhysicalAndPrivateOriginals(boolean entirelyPrivate) throws Exception {
      var remaining = new ArrayList<NbtCompound>();
      if (!entirelyPrivate)
        for (int i = 8; i < 10; i++)
          remaining.addAll(nativePack((CaravanPackEntity) w.getEntity(roster.get(i))));
      int privatelyOwned = 0;
      var ops = disk().getCompound("operations");
      for (String key : ops.getKeys())
        if (key.startsWith("unload-")) {
          var op = ops.getCompound(key);
          c.assertTrue(
              op.getString("phase").equals("owned"),
              "Failed/full or fatal pre-publication cargo stays privately owned");
          c.assertTrue(
              op.contains("sourceProof", 10)
                  && op.getCompound("sourceProof")
                      .getCompound("address")
                      .getUuid("store")
                      .equals(roster.get(8)),
              "Retained private payload has checked original physical animal provenance");
          remaining.add(op.getCompound("payload"));
          privatelyOwned++;
        }
      c.assertTrue(
          privatelyOwned > 0 && (!entirelyPrivate || privatelyOwned == 27),
          "Native failure path retained original cargo before any publication");
      same(
          remaining,
          originalStacks,
          "Exactly one physical animal/private-proven owner per original native stack");
    }

    void finishProof(boolean recovery) throws Exception {
      var m = Caravans.manifest(journal);
      c.assertTrue(
          loaded && intermediate.containsAll(roster),
          "All ten actually walked through intermediate route positions");
      if (!recovery)
        c.assertTrue(
            crossedRelay.containsAll(roster),
            "All ten native actors physically passed the full relay on their way to C");
      c.assertTrue(
          m.getString("phase").equals(recovery ? "lost" : "delivered")
              && m.getString("owner").equals(recovery ? "recovery" : "delivery"),
          "One actual terminal cargo owner and completed native cleanup");
      same(nativeStore(source), List.of(), "Original source stays physically debited");
      same(nativeStore(relayStore), List.of(), "Full relay receives no copy of through cargo");
      var published = new ArrayList<NbtCompound>();
      if (recovery) {
        for (long at : m.getLongArray("recoveryStores")) {
          var pos = BlockPos.fromLong(at);
          published.addAll(nativeStore(pos));
          c.assertTrue(
              ((net.minecraft.util.Nameable) inventory(pos))
                  .getName()
                  .getString()
                  .equals("Fallen caravan"),
              "Actual roadside store is labeled");
        }
        same(
            nativeStore(destination),
            List.of(),
            "Casualty destination receives no cargo or fabricated credit");
      } else published.addAll(nativeStore(destination));
      same(
          published,
          originalStacks,
          "Actual checked native recipient/recovery files contain exactly the original cargo");
      int outputs = 0;
      var ops = disk().getCompound("operations");
      for (String key : ops.getKeys())
        if (key.startsWith("unload-")) {
          var op = ops.getCompound(key);
          outputs++;
          c.assertTrue(
              op.getString("phase").equals("done")
                  && op.contains("sourceProof", 10)
                  && op.contains("creditProof", 10),
              "After original animals retire, private native file still retains both physical"
                  + " proofs");
        }
      c.assertTrue(
          outputs == 27,
          "Exactly 27 actual physical unloading receipts; no virtual item-type accounting"
              + " substitute");
      CaravanProduction.tick(w);
      var allowance =
          FactionCustody.decode(Files.readAllBytes(CaravanProduction.path(w)))
              .getCompound("sources")
              .getCompound(a.get("id").getAsString());
      c.assertTrue(
          !allowance.contains("pending") && allowance.getUuid("lastRetired").toString().equals(id),
          "Production retires the same completed shipment without charging again");
      c.assertTrue(
          disk().getCompound("operations").equals(ops),
          "Archival retains original physical provenance");
    }

    void cleanup() throws Exception {
      // Only successful owned fixture records are removed. Never restore a global backup or discard
      // cargo owners.
      for (var t : List.of(a, b, target)) SettlementState.get(w).towns.remove(t);
      for (var r : roads) WorkerRoutes.rows(w, "roads").remove(r);
      var production = CaravanProduction.read(w);
      for (var t : List.of(a, b, target))
        production.getCompound("sources").remove(t.get("id").getAsString());
      CaravanProduction.write(w, production);
      SettlementState.get(w).markDirty();
    }
  }

  @GameTest(
      templateName = "living_villages_test:caravan_journey",
      batchId = "caravan_lifecycle",
      tickLimit = 2000)
  public void freshFullRelayProductionDispatchesFullRosterWalksAndResumesFullPhysicalArrival(
      TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  var f = new Journey(c, true);
                  f.begin();
                  c.runAtEveryTick(
                      () ->
                          checked(
                              () -> {
                                f.observe();
                                var m = Caravans.manifest(f.journal);
                                if (!f.outputPaused && m.getString("phase").equals("delivering")) {
                                  c.assertTrue(
                                      f.loaded && f.intermediate.containsAll(f.roster),
                                      "Formation and native ten-member walking preceded arrival");
                                  f.same(
                                      f.nativeStore(f.destination),
                                      f.fillerStacks,
                                      "Full physical recipient retains its preexisting stacks");
                                  f.retainPhysicalAndPrivateOriginals(false);
                                  for (int slot = 0; slot < 27; slot++)
                                    f.inventory(f.overflow)
                                        .setStack(
                                            slot, f.inventory(f.destination).removeStack(slot));
                                  f.same(
                                      f.nativeStore(f.overflow),
                                      f.fillerStacks,
                                      "Opening capacity moves test-owned filler into another real"
                                          + " native barrel");
                                  f.outputPaused = true;
                                }
                                if (m.getBoolean("cleaned")) {
                                  c.assertTrue(
                                      f.outputPaused, "Real full output paused before resuming");
                                  f.finishProof(false);
                                  f.cleanup();
                                  c.complete();
                                }
                              }));
                }));
  }

  @GameTest(
      templateName = "living_villages_test:caravan_journey",
      batchId = "caravan_lifecycle",
      tickLimit = 2000)
  public void dispatchedFullRosterWalkingCasualtyRetainsAllPhysicalCargoBeforeRoadsideRecovery(
      TestContext c) {
    c.waitAndRun(
        10,
        () ->
            checked(
                () -> {
                  var f = new Journey(c, false);
                  f.begin();
                  c.runAtEveryTick(
                      () ->
                          checked(
                              () -> {
                                f.observe();
                                var m = Caravans.manifest(f.journal);
                                if (!f.casualty
                                    && f.loaded
                                    && f.intermediate.containsAll(f.roster)
                                    && m.getString("phase").equals("travelling")) {
                                  f.casualty = true;
                                  var pack = (CaravanPackEntity) f.w.getEntity(f.roster.get(8));
                                  pack.damage(f.w.getDamageSources().generic(), 1000);
                                  c.assertTrue(
                                      !pack.isAlive(),
                                      "Actual dispatched animal dies after checked original cargo"
                                          + " extraction");
                                  f.retainPhysicalAndPrivateOriginals(true);
                                  c.assertTrue(
                                      Caravans.manifest(f.journal)
                                          .getString("owner")
                                          .equals("recovery"),
                                      "Fatal travel casualty commits only recovery ownership");
                                  f.same(
                                      f.nativeStore(f.destination),
                                      List.of(),
                                      "No arrival copy is created by a fatal journey");
                                }
                                if (Caravans.manifest(f.journal).getBoolean("cleaned")) {
                                  c.assertTrue(
                                      f.casualty,
                                      "Real walking casualty triggered recovery, not an endpoint"
                                          + " fixture");
                                  f.finishProof(true);
                                  f.cleanup();
                                  c.complete();
                                }
                              }));
                }));
  }
}

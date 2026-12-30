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
    } catch (Exception | AssertionError ex) {
      // GameTestState catches runtime failures; an uncaught assertion Error crashes the server.
      // Preserve the original failure as the cause so a missing native prefix still fails its case.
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

    Fixture(TestContext c) throws Exception { this(c, false); }

    Fixture(TestContext c, boolean generated) throws Exception {
      this.c = c;
      w = c.getWorld();
      var root = initial();
      if (generated) {
        var issue = new NbtCompound(); var m = root.getCompound("manifest");
        issue.putInt("version", 1); issue.putUuid("id", root.getUuid("id"));
        issue.putString("funding", "merchant");
        issue.putLong("seed", CaravanEconomy.seed(root.getUuid("id").toString()));
        var palette = com.google.gson.JsonParser.parseString("{\"wood\":\"oak\",\"base\":\"minecraft:cobblestone\"}").getAsJsonObject();
        issue.putString("palette", NativeCatalog.JSON.toJson(palette));
        issue.putString("pool", NativeCatalog.JSON.toJson(CaravanEconomy.pool(palette)));
        m.put("issuance", issue); m.putInt("chests", CaravanEconomy.bags(issue.getLong("seed")));
      }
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
      if (generated) {
        var m = Caravans.manifest(journal);
        m.getList("members", 10).getCompound(8).putUuid("uuid", pack.getUuid());
        Caravans.manifest(journal, m);
      }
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
    Fixture[] holder = {null};
    var item = original();
    long firstTick = c.getTick() + 10;
    // Both callbacks are registered at test entry, never from a running scheduled callback.
    c.runAtTick(
        firstTick,
        () ->
            checked(
                () -> {
                  var f = new Fixture(c);
                  f.w.setBlockState(f.destination.down(), Blocks.HOPPER.getDefaultState());
                  f.w.setBlockState(f.destination.down(2), Blocks.BARREL.getDefaultState());
                  f.pack.cargo.setStack(0, item.copy());
                  f.custody.begin(
                      "unload-0",
                      CaravanCustody.packAddress(f.pack, 0),
                      f.custody.blockAddress(f.outputSlot()));
                  f.custody.recover("unload-0");
                  holder[0] = f;
                }));
    c.runAtTick(
        firstTick + 40,
        () ->
            checked(
                () -> {
                  var f = holder[0];
                  c.assertTrue(
                      f != null, "Original native hopper fixture initialized before observation");
                  try (f) {
                    var hopper = (Inventory) f.w.getBlockEntity(f.destination.down());
                    var collector = (Inventory) f.w.getBlockEntity(f.destination.down(2));
                    int count = 0;
                    for (var inventory : List.of(hopper, collector))
                      for (int n = 0; n < inventory.size(); n++)
                        if (ItemStack.areItemsAndComponentsEqual(item, inventory.getStack(n)))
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
                    var reopened = new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
                    finish(reopened, "unload-0");
                    finish(reopened, "unload-0");
                    c.assertTrue(
                        reopened.op("unload-0").getString("phase").equals("done"),
                        "Physical chunk receipt defeats replay after hopper"
                            + " extraction and destroyed collector");
                    c.complete();
                  }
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
  @GameTest(templateName = "living_villages_test:caravan_journey",
      batchId = "caravan_lifecycle", tickLimit = 600)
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
          // This thirteen-cell road is inside the reserved journey envelope, not the tiny empty
          // fixture used by concurrent inventory tests. A genuine obstructed next cell must pause.
          var blocked = start.east();
          var beforeObstruction = Caravans.manifest(j).copy();
          w.setBlockState(blocked, Blocks.STONE.getDefaultState());
          try {
            try {
              Caravans.travel(w, j);
              throw new AssertionError("Physical next-waypoint obstruction must pause native travel");
            } catch (IOException expected) {
              c.assertTrue(expected.getMessage().contains("waypoint unloaded/obstructed"),
                  "Actual obstruction is reported with a repair instruction");
            }
            c.assertTrue(beforeObstruction.equals(Caravans.manifest(j)),
                "Rejected physical waypoint cannot advance saved route identity or cursor");
          } finally { w.setBlockState(blocked, Blocks.AIR.getDefaultState()); }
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
                          c.assertTrue(Caravans.manifest(j).getList("members", 10).getCompound(0).getInt("cursor")
                                  == points.length - 1,
                              "One-wide supported route acknowledges the actually walked terminal pose without requiring an off-road berth");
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
  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void malformedCompletedOriginIsPreservedWithoutNamingAtDefaultCoordinates(TestContext c) {
    var state = SettlementState.get(c.getWorld());
    var town = new com.google.gson.JsonObject();
    town.addProperty("id", UUID.randomUUID().toString());
    town.addProperty("faction", "friendly");
    town.addProperty("x", c.getAbsolutePos(BlockPos.ORIGIN).getX());
    town.addProperty("y", c.getAbsolutePos(BlockPos.ORIGIN).getY());
    town.addProperty("z", c.getAbsolutePos(BlockPos.ORIGIN).getZ());
    var completed = new com.google.gson.JsonArray();
    var malformed = new com.google.gson.JsonObject();
    malformed.addProperty("foreign:keep", "original damaged record");
    completed.add(malformed); town.add("completed", completed);
    var before = town.deepCopy();
    state.towns.add(town);
    try {
      PublicSpaces.names(c.getWorld());
      c.assertTrue(before.equals(town), "Malformed origin preserved, never named at invented zero coordinates");
      c.assertTrue(!PublicSpaces.positioned(malformed), "Malformed record remains explicitly unpositioned");
    } finally { state.towns.remove(town); state.markDirty(); }
    c.complete();
  }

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
    boolean loaded, outputPaused, casualty, routeRevisionChecked;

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
      var layout = NativeCatalog.find("cottage", null);
      for (int i = 0; i < (full ? 64 : 4); i++) {
        var building = new com.google.gson.JsonObject();
        // Historical completed records with explicit origins/dimensions, never empty placeholders.
        // Keep their footprints off the actual journey corridor and stores.
        building.addProperty("x", start.getX() - 4 + (i % 8) * 4);
        building.addProperty("y", start.getY() + 100);
        building.addProperty("z", start.getZ() - 9 + (i / 8) * 2);
        building.addProperty("w", layout.get("width").getAsInt());
        building.addProperty("h", layout.get("height").getAsInt());
        building.addProperty("d", layout.get("depth").getAsInt());
        building.addProperty("file", layout.get("file").getAsString());
        building.addProperty("name", "Journey historical cottage " + i);
        building.add("beds", new com.google.gson.JsonArray());
        completed.add(building);
      }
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

    void begin() throws Exception { begin(false); }

    void begin(boolean generated) throws Exception {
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
      if (!generated) {
        // Preserve the existing 27 opaque physical-stack journeys as version0 pending-shipment
        // migration regressions. Discover the fresh route with the production algorithm, then
        // restore an already-reserved legacy outbox; no people/phases/cursors are manufactured.
        var route = CaravanProduction.discover(SettlementState.get(w).towns,
            WorkerRoutes.rows(w, "roads"), a);
        c.assertTrue(route != null, "Fresh verified relay discovery succeeds without next links");
        var pendingLegacy = new NbtCompound();
        pendingLegacy.putUuid("id", UUID.randomUUID());
        pendingLegacy.putInt("amount", CaravanProduction.MIN_SHIPMENT);
        var legs = new NbtList();
        route.legs().forEach(id -> legs.add(NbtString.of(id)));
        pendingLegacy.put("legs", legs);
        var restored = CaravanProduction.read(w);
        var donor = restored.getCompound("sources").getCompound(a.get("id").getAsString());
        donor.putLong("bank", 0);
        donor.put("pending", pendingLegacy); // No issuanceVersion: real-store v0 ownership.
        CaravanProduction.write(w, restored);
      }
      CaravanProduction.tick(w); // Real dispatch -> ten native births -> first checked load.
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
              && (generated ? m.contains("issuance", 10)
                  : m.getInt("chests") == 1 && m.getList("sources", 10).size() == 27),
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

  static void checkedJourney(Journey[] holder, Checked task) {
    try { task.run(); }
    catch (Exception | AssertionError failure) {
      if (holder[0] != null) try { holder[0].cleanup(); }
      catch (Exception cleanupFailure) { failure.addSuppressed(cleanupFailure); }
      throw new RuntimeException(failure);
    }
  }

  static void cleanupJourneyAtDeadline(TestContext c, Journey[] holder, int ticks) {
    c.waitAndRun(ticks - 1, () -> checked(() -> {
      if (holder[0] != null) {
        var f = holder[0];
        if (f.id != null && !Caravans.manifest(f.journal).getBoolean("cleaned")) {
          LivingVillages.LOGGER.error("Journey deadline state: {}", Caravans.describe(f.w, f.id));
          for (var uuid : f.roster) {
            var actor = f.w.getEntity(uuid);
            LivingVillages.LOGGER.error("Journey member {} at {}", uuid,
                actor == null ? "missing/unloaded" : actor.getPos());
          }
        }
        f.cleanup();
      }
    }));
  }

  @GameTest(
      templateName = "living_villages_test:caravan_journey",
      batchId = "caravan_lifecycle",
      tickLimit = 2000)
  public void freshFullRelayProductionDispatchesFullRosterWalksAndResumesFullPhysicalArrival(
      TestContext c) {
    // Pre-register before GameTestState iterates ticksByRunnables; callbacks never add tasks.
    Journey[] holder = {null};
    cleanupJourneyAtDeadline(c, holder, 2000);
    long firstTick = c.getTick() + 10;
    c.runAtEveryTick(
        () ->
            checkedJourney(holder,
                () -> {
                  if (c.getTick() < firstTick) return;
                  if (holder[0] == null) {
                    holder[0] = new Journey(c, true);
                    holder[0].begin();
                  }
                  var f = holder[0];
                  f.observe();
                  var m = Caravans.manifest(f.journal);
                  if (!f.routeRevisionChecked && m.getString("phase").equals("travelling")) {
                    // Same points do not authorize a different recipient identity.
                    var road = f.roads.getLast();
                    String originalTarget = road.get("to").getAsString();
                    var before = m.copy();
                    road.addProperty("to", UUID.randomUUID().toString());
                    try {
                      try {
                        Caravans.travel(f.w, f.journal);
                        throw new AssertionError("Changed endpoint with unchanged waypoints must pause");
                      } catch (IOException expected) {
                        c.assertTrue(expected.getMessage().contains("recipient changed"),
                            "Route identity change reports an actionable restore instruction");
                      }
                      c.assertTrue(before.equals(Caravans.manifest(f.journal)),
                          "Rejected route cannot advance cursors or change original cargo ownership");
                      var originalCargo = new ArrayList<NbtCompound>();
                      for (int i = 8; i < 10; i++)
                        originalCargo.addAll(f.nativePack((CaravanPackEntity) f.w.getEntity(f.roster.get(i))));
                      f.same(originalCargo, f.originalStacks,
                          "Rejected route retains every opaque original in actual native animal cargo");
                    } finally { road.addProperty("to", originalTarget); }
                    f.routeRevisionChecked = true;
                  }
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
                          .setStack(slot, f.inventory(f.destination).removeStack(slot));
                    f.same(
                        f.nativeStore(f.overflow),
                        f.fillerStacks,
                        "Opening capacity moves test-owned filler into another real"
                            + " native barrel");
                    f.outputPaused = true;
                  }
                  if (m.getBoolean("cleaned")) {
                    c.assertTrue(f.outputPaused && f.routeRevisionChecked,
                        "Changed recipient paused, original route resumed, and full output paused before arrival");
                    f.finishProof(false);
                    f.cleanup();
                    c.complete();
                  }
                }));
  }

  @GameTest(
      templateName = "living_villages_test:caravan_journey",
      batchId = "caravan_lifecycle",
      tickLimit = 2000)
  public void dispatchedFullRosterWalkingCasualtyRetainsAllPhysicalCargoBeforeRoadsideRecovery(
      TestContext c) {
    // Pre-register before GameTestState iterates ticksByRunnables; callbacks never add tasks.
    Journey[] holder = {null};
    cleanupJourneyAtDeadline(c, holder, 2000);
    long firstTick = c.getTick() + 10;
    c.runAtEveryTick(
        () ->
            checkedJourney(holder,
                () -> {
                  if (c.getTick() < firstTick) return;
                  if (holder[0] == null) {
                    holder[0] = new Journey(c, false);
                    holder[0].begin();
                  }
                  var f = holder[0];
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
                        Caravans.manifest(f.journal).getString("owner").equals("recovery"),
                        "Fatal travel casualty commits only recovery ownership");
                    f.same(
                        f.nativeStore(f.destination),
                        List.of(),
                        "No arrival copy is created by a fatal journey");
                  }
                  if (Caravans.manifest(f.journal).getBoolean("cleaned")) {
                    c.assertTrue(
                        f.casualty,
                        "Real walking casualty triggered recovery, not an endpoint" + " fixture");
                    f.finishProof(true);
                    f.cleanup();
                    c.complete();
                  }
                }));
  }
  @GameTest(templateName = "living_villages_test:caravan_journey",
      batchId = "caravan_lifecycle", tickLimit = 4000)
  public void declaredSupportProductionWithoutDepotWalksFullRelayAndCreditsOnlyConsumedCargo(TestContext c) {
    Journey[] holder = {null};
    cleanupJourneyAtDeadline(c, holder, 4000);
    boolean[] loaded = {false};
    boolean[] creditCapacityPaused = {false};
    long firstTick = c.getTick() + 10;
    // Register at test start, never from another scheduled callback.
    c.runAtEveryTick(() -> checkedJourney(holder, () -> {
      if (c.getTick() < firstTick) return;
      if (holder[0] == null) {
        var f = new Journey(c, false);
        // The native source barrel still contains all27 opaque originals, but no depot is linked.
        // New production may neither require nor debit it.
        f.a.remove("stores"); f.target.remove("stores");
        holder[0] = f;
        f.begin(true);
        // Active settlements earn unrelated growth credit while the convoy walks. Hold delivery
        // at the real capacity boundary, then isolate its accounting in one server-thread call.
        var issue = Caravans.manifest(f.journal).getCompound("issuance");
        var palette = com.google.gson.JsonParser.parseString(issue.getString("palette")).getAsJsonObject();
        for (var type : com.google.gson.JsonParser.parseString(issue.getString("pool")).getAsJsonArray())
          f.target.getAsJsonObject("credit").addProperty(
              CaravanEconomy.resource(palette, type.getAsString()), Integer.MAX_VALUE);
      }
      var f = holder[0]; var m = Caravans.manifest(f.journal);
      if (!m.getBoolean("cleaned")) {
        f.fullRoster(m);
        for (var uuid : f.roster) {
          var actor = f.w.getEntity(uuid);
          if (actor.getX() > f.start.getX() + 3 && actor.getX() < f.start.getX() + 21)
            f.intermediate.add(uuid);
          if (actor.getX() > f.start.getX() + 10.5 && actor.getX() < f.start.getX() + 14.5)
            f.crossedRelay.add(uuid);
        }
      }
      if (!loaded[0] && m.getString("phase").equals("travelling")) {
        int count = 0;
        for (int i = 8; i < 10; i++) count += f.nativePack((CaravanPackEntity) f.w.getEntity(f.roster.get(i))).size();
        c.assertTrue(count == m.getInt("chests") * 27, "Every recipe slot is an actual saved animal stack");
        c.assertTrue(m.getInt("chests") == CaravanEconomy.bags(m.getCompound("issuance").getLong("seed")),
            "Bag count follows original seeded1..5 rule, independent of source slots");
        f.same(f.nativeStore(f.source), f.originalStacks, "Company production never debits player depot");
        loaded[0] = true;
      }
      if (!creditCapacityPaused[0] && m.getString("phase").equals("delivering")) {
        c.assertTrue(loaded[0] && f.intermediate.containsAll(f.roster) && f.crossedRelay.containsAll(f.roster),
            "Capacity pause follows actual full-roster native relay walking");
        var pendingOps = f.disk().getCompound("operations");
        c.assertTrue(pendingOps.getKeys().stream().anyMatch(id ->
            id.startsWith("unload-") && pendingOps.getCompound(id).getString("phase").equals("admit")),
            "Full builder capacity retains the physical consumption in pending admission");
        f.target.add("credit", new com.google.gson.JsonObject());
        creditCapacityPaused[0] = true;
        Caravans.deliver(f.w, f.journal);
        m = Caravans.manifest(f.journal);
      }
      if (m.getBoolean("cleaned")) {
        c.assertTrue(creditCapacityPaused[0], "Actual full builder credit paused and resumed before completion");
        c.assertTrue(loaded[0] && f.intermediate.containsAll(f.roster) && f.crossedRelay.containsAll(f.roster),
            "Full roster really walked A through full B to growing C");
        var expected = new com.google.gson.JsonObject();
        var ops = f.disk().getCompound("operations");
        for (String id : ops.getKeys()) if (id.startsWith("unload-")) {
          var op = ops.getCompound(id);
          c.assertTrue(op.getString("phase").equals("done") && op.contains("sourceProof",10)
              && op.contains("creditProof",10) && op.getCompound("admission").getString("kind").equals("builder"),
              "Physical native consumption and checked builder receipt retained after carrier retirement");
          var item = CaravanCustody.decode(f.w, op.getCompound("payload"));
          var key = op.getCompound("admission").getString("resource");
          expected.addProperty(key, (expected.has(key) ? expected.get(key).getAsInt() : 0) + item.getCount());
        }
        c.assertTrue(expected.equals(f.target.getAsJsonObject("credit")), "Builder receives exactly consumed physical goods");
        f.same(f.nativeStore(f.source), f.originalStacks, "Unlinked original cargo remains opaque and untouched");
        f.same(f.nativeStore(f.destination), List.of(), "No second public goods copy accompanies builder credit");
        Caravans.deliver(f.w, f.journal);
        c.assertTrue(expected.equals(f.target.getAsJsonObject("credit")), "Repeated arrival cannot credit twice");
        CaravanProduction.tick(f.w);
        c.assertTrue(!CaravanProduction.read(f.w).getCompound("sources")
            .getCompound(f.a.get("id").getAsString()).contains("pending"), "Earned allowance retires once");
        f.cleanup(); c.complete();
      }
    }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void initialProductionRetriesNativePublicationWithoutReissuingCollectedCargo(TestContext c) {
    c.waitAndRun(10, () -> checked(() -> {
      try (var f = new Fixture(c, true)) {
        f.custody.issue("load-0", 0, CaravanCustody.packAddress(f.pack, 0));
        var payload = f.custody.op("load-0").getCompound("payload").copy();
        boolean[] nativePrefix = {false};
        var injected = new CaravanCustody(f.w, f.journal, (name, after) -> {
          if (name.equals("entity-read") && after) {
            nativePrefix[0] = true;
            throw new IOException("issuance native-readback prefix");
          }
        });
        try { injected.recover("load-0"); throw new AssertionError("Native prefix must execute"); }
        catch (IOException expected) {
          c.assertTrue(nativePrefix[0] && expected.getMessage().equals("issuance native-readback prefix"),
              "Failure must originate after actual native entity readback, not an unrelated IO error");
        }
        var interrupted = CaravanJournal.open(f.file, null).read().getCompound("operations").getCompound("load-0");
        c.assertTrue(interrupted.getString("phase").equals("admit")
            && interrupted.getCompound("payload").equals(payload)
            && interrupted.contains("sourceProof", 10) && !interrupted.contains("creditProof"),
            "Actual failed native prefix retains its original private payload, declaration and admission intent");
        c.assertTrue(f.pack.cargo.isEmpty(), "No unproved initial production becomes public");
        var reopened = new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
        finish(reopened, "load-0");
        c.assertTrue(f.pack.cargo.getStack(0).encode(f.w.getRegistryManager()).equals(payload),
            "Checked retry publishes the exact once-owned native production stack");
        f.pack.cargo.removeStack(0);
        reopened.issue("load-0", 0, CaravanCustody.packAddress(f.pack, 0));
        finish(reopened, "load-0");
        c.assertTrue(f.pack.cargo.isEmpty(), "Original issuance receipt prevents refilling removed cargo");
        c.complete();
      }
    }));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void changedPhysicalProductionBecomesBuilderCreditOnceAfterCarrierRemoval(TestContext c) {
    c.waitAndRun(10, () -> checked(() -> {
      try (var f = new Fixture(c, true)) {
        var town = new com.google.gson.JsonObject();
        town.addProperty("id", UUID.randomUUID().toString()); town.addProperty("faction", "friendly");
        town.addProperty("paused", false); town.addProperty("workersPaused", true);
        town.addProperty("x", f.source.getX()); town.addProperty("y", f.source.getY()); town.addProperty("z", f.source.getZ());
        town.add("residents", new com.google.gson.JsonArray()); town.add("completed", new com.google.gson.JsonArray());
        town.add("credit", new com.google.gson.JsonObject());
        town.add("pending", com.google.gson.JsonNull.INSTANCE);
        SettlementState.get(f.w).towns.add(town);
        try {
        var m = Caravans.manifest(f.journal); m.putString("target", town.get("id").getAsString());
        Caravans.manifest(f.journal, m);
        f.custody.issue("load-0", 0, CaravanCustody.packAddress(f.pack, 0)); finish(f.custody, "load-0");
        m = Caravans.manifest(f.journal); m.putString("owner", "delivery"); Caravans.manifest(f.journal,m);
        // Actual native modification is authoritative, not the nominal declared type/count.
        var changed = new ItemStack(Items.DIAMOND, 3);
        changed.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Changed physical payload"));
        f.pack.cargo.setStack(0, changed);
        f.custody.begin("unload-0", CaravanCustody.packAddress(f.pack,0), CaravanCustody.terminal());
        c.assertTrue(f.pack.cargo.isEmpty(), "Native consumption removes physical goods before credit");
        var proof = f.custody.op("unload-0").getCompound("sourceProof").copy();
        f.pack.discard();
        var injected = new CaravanCustody(f.w, f.journal, (name, after) -> {
          if (name.equals("builder-write") && after) throw new IOException("checked builder saved prefix");
        });
        try { injected.recover("unload-0"); throw new AssertionError("Saved settlement prefix must execute"); }
        catch (IOException expected) { }
        c.assertTrue(town.getAsJsonObject("credit").size()==0,
            "Failed detached builder write never exposes pending credit to native construction");
        var reopened = new CaravanCustody(f.w, CaravanJournal.open(f.file, null));
        finish(reopened, "unload-0"); finish(reopened, "unload-0");
        c.assertTrue(town.getAsJsonObject("credit").size()==1 && town.getAsJsonObject("credit").get("minecraft:diamond").getAsInt()==3,
            "Exactly actual consumed count credited once; nominal missing recipe goods never refunded");
        c.assertTrue(reopened.op("unload-0").getCompound("payload").equals(changed.encode(f.w.getRegistryManager()))
            && reopened.op("unload-0").getCompound("sourceProof").equals(proof)
            && reopened.op("unload-0").contains("creditProof",10), "Opaque consumed payload and both native proofs outlive carrier");
        c.assertTrue(f.outputSlot().inventory().isEmpty(), "Builder credit has no public item copy");
        var saved = NbtIo.readCompressed(CaravanEconomy.stateFile(f.w), NbtSizeTracker.ofUnlimitedBytes());
        var savedTowns = com.google.gson.JsonParser.parseString(new String(
            saved.getCompound("data").getByteArray("townsData"), java.nio.charset.StandardCharsets.UTF_8))
            .getAsJsonObject().getAsJsonArray("towns");
        var savedTown = WorkerRoutes.find(savedTowns, town.get("id").getAsString());
        c.assertTrue(savedTown.has("pending") && savedTown.get("pending").isJsonNull(),
            "Actual detached builder credit preserves explicit pending null in the native save");
        c.assertTrue(saved.equals(CaravanEconomy.persistCredit(f.w)), "Actual native settlement readback contains receipt and credit");
        } finally {
          SettlementState.get(f.w).towns.remove(town); SettlementState.get(f.w).markDirty();
        }
        c.complete();
      }
    }));
  }

  @GameTest(templateName = "living_villages_test:caravan_journey",
      batchId = "caravan_lifecycle", tickLimit = 1000)
  public void cancelledInitialSupportIssuanceRecoversOriginalDeclarationWithoutRefundingBank(TestContext c) {
    Journey[] holder = {null};
    cleanupJourneyAtDeadline(c, holder, 1000); long firstTick = c.getTick() + 10;
    c.runAtEveryTick(() -> checkedJourney(holder, () -> {
      if (c.getTick() < firstTick) return;
      if (holder[0] == null) {
        var f = new Journey(c,false); f.a.remove("stores"); f.target.remove("stores");
        holder[0]=f; f.begin(true);
        c.assertTrue(Caravans.manifest(f.journal).getString("phase").equals("forming"),
            "Cancellation really interrupts partially issued native assembly");
        Caravans.cancel(f.w,f.id);
      }
      var f=holder[0]; var m=Caravans.manifest(f.journal);
      if (!m.getBoolean("cleaned")) return;
      c.assertTrue(m.getString("phase").equals("lost") && m.getString("owner").equals("recovery"),
          "One recovery owner prevents all builder credit");
      var expected=new ArrayList<NbtCompound>(); var actual=new ArrayList<NbtCompound>();
      var ops=f.disk().getCompound("operations");
      for(int i=0;i<m.getInt("chests")*27;i++) {
        var op=ops.getCompound("load-"+i);
        c.assertTrue(op.getString("phase").equals("done") && op.contains("creditProof",10),
            "Every original declaration slot is issued exactly once through checked native custody");
        expected.add(op.getCompound("payload"));
      }
      for(long n:m.getLongArray("recoveryStores")) {
        var at=BlockPos.fromLong(n); actual.addAll(f.nativeStore(at));
        c.assertTrue(((net.minecraft.util.Nameable)f.inventory(at)).getName().getString().equals("Fallen caravan"),
            "Actual recovery stores carry original roadside labels");
      }
      f.same(actual,expected,"Partial initial assembly recovers its entire declared physical recipe once");
      f.same(f.nativeStore(f.source),f.originalStacks,"Cancellation never debits unrelated opaque player goods");
      c.assertTrue(f.target.getAsJsonObject("credit").size()==0,"Recovery produces no builder-credit copy");
      CaravanProduction.tick(f.w);
      var donor=CaravanProduction.read(f.w).getCompound("sources").getCompound(f.a.get("id").getAsString());
      c.assertTrue(!donor.contains("pending") && donor.getUuid("lastRetired").toString().equals(f.id)
          && donor.getLong("bank") < CaravanProduction.MIN_SHIPMENT,
          "Original earned allowance retires, never refunded as a second production shipment");
      c.assertTrue(ops.equals(f.disk().getCompound("operations")),"Archival retains original native ownership proof");
      f.cleanup();c.complete();
    }));
  }

}

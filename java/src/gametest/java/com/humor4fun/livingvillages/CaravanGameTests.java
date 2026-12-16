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
}

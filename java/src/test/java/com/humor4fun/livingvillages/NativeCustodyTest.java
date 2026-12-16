package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** Each restart reads three independent files into NEW objects; never reuses live inventories. */
class NativeCustodyTest {
  @TempDir Path directory;

  @BeforeAll
  static void bootstrap() {
    SharedConstants.createGameVersion();
    Bootstrap.initialize();
  }

  static final String ID = "restart-test";

  static NbtCompound address(long pos) {
    var a = new NbtCompound();
    a.putLong("pos", pos);
    a.putInt("slot", 0);
    a.putUuid("store", new UUID(0, pos));
    return a;
  }

  static NbtCompound payload() {
    // Protocol treats these exact bytes as opaque; native codec/component test runs on real server.
    var p = new NbtCompound();
    p.putString("id", "minecraft:diamond_pickaxe");
    p.putInt("count", 1);
    var c = new NbtCompound();
    c.putInt("minecraft:damage", 37);
    c.putString("minecraft:custom_name", "\"Heirloom\"");
    var e = new NbtCompound();
    var levels = new NbtCompound();
    levels.putInt("minecraft:efficiency", 3);
    e.put("levels", levels);
    c.put("minecraft:enchantments", e);
    var opaque = new NbtCompound();
    opaque.putLong("foreign-data", 987654321L);
    c.put("minecraft:custom_data", opaque);
    p.put("components", c);
    return p;
  }

  static NbtCompound chunk(boolean item) {
    var c = new NbtCompound();
    if (item) c.put("item", payload());
    return c;
  }

  static class Fault {
    final String boundary;
    final boolean after;
    boolean fired;

    Fault(String boundary, boolean after) {
      this.boundary = boundary;
      this.after = after;
    }

    void at(String name, boolean post) throws IOException {
      if (!fired && name.equals(boundary) && post == after) {
        fired = true;
        throw new IOException("injected " + name);
      }
    }
  }

  class DiskAdapter implements NativeCustody.Adapter {
    final Path sourceFile, outputFile;
    NbtCompound source, output;
    final Fault fault;
    CustodyJournal.IOHook observer = (name, after) -> {};

    DiskAdapter(Path dir, Fault fault) throws IOException {
      sourceFile = dir.resolve("source.nbt");
      outputFile = dir.resolve("output.nbt");
      source = CustodyJournal.read(sourceFile);
      output = CustodyJournal.read(outputFile);
      this.fault = fault;
    }

    @Override
    public boolean receipt(NbtCompound r, String side) {
      return (side.equals("source") ? source : output).getBoolean("receipt");
    }

    @Override
    public void debit(NbtCompound r) {
      assertEquals(payload(), source.getCompound("item"));
      source.remove("item");
      source.putBoolean("receipt", true);
    }

    @Override
    public void admit(NbtCompound r) throws IOException {
      assertFalse(output.contains("item"));
      var staged = output.copy();
      staged.put("item", r.getCompound("payload").copy());
      staged.putBoolean("receipt", true);
      proveSnapshot("admission", staged); // Private until EVERY checked proof boundary succeeds.
      output = staged;
    }

    @Override
    public NbtCompound admission(NbtCompound r, boolean returning) {
      return address(2);
    }

    @Override
    public void prove(NbtCompound r, String side) throws IOException {
      proveSnapshot(side, side.equals("source") ? source : output);
    }

    void proveSnapshot(String side, NbtCompound live) throws IOException {
      Path file = side.equals("source") ? sourceFile : outputFile;
      for (String boundary : new String[] {"write", "sync", "read"}) {
        String name = side + ":" + boundary;
        observer.boundary(name, false);
        fault.at(name, false);
        if (boundary.equals("write")) CustodyJournal.write(file, live);
        if (boundary.equals("read")) assertTrue(CustodyJournal.read(file).getBoolean("receipt"));
        observer.boundary(name, true);
        fault.at(name, true);
      }
    }

    void save(String side) throws IOException {
      CustodyJournal.write(
          side.equals("source") ? sourceFile : outputFile, side.equals("source") ? source : output);
    }
  }

  @Test
  void independentPartialSavesEveryJournalAndPhysicalBoundaryBothSaveOrdersRepeatedRestart()
      throws Exception {
    var boundaries = new ArrayList<>(List.of("wal:extract", "wal:owned", "wal:admit", "wal:done"));
    for (String side : List.of("source", "admission"))
      for (String step : List.of("write", "sync", "read")) boundaries.add(side + ":" + step);
    int scenario = 0;
    for (String boundary : boundaries)
      for (boolean after : List.of(false, true))
        for (String save : List.of("none", "source", "output", "source-output", "output-source")) {
          Path dir = Files.createDirectory(directory.resolve("case" + (scenario++)));
          CustodyJournal.write(dir.resolve("source.nbt"), chunk(true));
          CustodyJournal.write(dir.resolve("output.nbt"), chunk(false));
          var disk = new CustodyJournal(dir.resolve("wal.nbt"));
          String ID = disk.issue();
          var fault = new Fault(boundary, after);
          var adapter = new DiskAdapter(dir, fault);
          NativeCustody.Journal writer =
              (id, r) -> {
                String name = "wal:" + r.getString("phase");
                fault.at(name, false);
                disk.put(id, r);
                fault.at(name, true);
              };
          var initial = NativeCustody.prepared(address(1), address(2), payload());
          try {
            NativeCustody.begin(ID, initial, writer, adapter);
            for (int n = 0; n < 8 && !NativeCustody.terminal(disk.get(ID)); n++)
              NativeCustody.recover(ID, disk.get(ID), false, writer, adapter);
            fail("Boundary was not reached: " + boundary);
          } catch (IOException expected) {
            assertTrue(fault.fired, boundary);
          }
          // Independently save NONE, either physical participant, or both in either order at crash.
          for (String side : save.split("-")) if (!side.equals("none")) adapter.save(side);
          for (int restart = 0; restart < 8; restart++) {
            var loaded = new CustodyJournal(dir.resolve("wal.nbt"));
            var fresh = new DiskAdapter(dir, new Fault("never", false));
            var r = loaded.get(ID);
            if (r != null)
              for (int step = 0; step < 6 && !NativeCustody.terminal(loaded.get(ID)); step++)
                NativeCustody.recover(ID, loaded.get(ID), false, loaded::put, fresh);
            int count =
                (fresh.source.contains("item") ? 1 : 0) + (fresh.output.contains("item") ? 1 : 0);
            r = loaded.get(ID);
            if (r != null
                && !NativeCustody.terminal(r)
                && fresh.source.getBoolean("receipt")
                && !fresh.output.getBoolean("receipt")) count++;
            assertEquals(
                1, count, boundary + " after=" + after + " save=" + save + " restart=" + restart);
            for (var c : List.of(fresh.source, fresh.output))
              if (c.contains("item")) assertEquals(payload(), c.getCompound("item"));
          }
          var completed = new CustodyJournal(dir.resolve("wal.nbt"));
          var fresh = new DiskAdapter(dir, new Fault("never", false));
          var r = completed.get(ID);
          if (r != null) assertTrue(NativeCustody.terminal(r));
          // A player/hopper takes completed output. Repeated recovery must NEVER replay it.
          if (r != null && r.getString("phase").equals("done")) {
            fresh.output.remove("item");
            fresh.save("output");
            for (int n = 0; n < 3; n++) {
              var next = new CustodyJournal(dir.resolve("wal.nbt"));
              var a = new DiskAdapter(dir, new Fault("never", false));
              NativeCustody.recover(ID, next.get(ID), false, next::put, a);
              assertFalse(a.output.contains("item"));
            }
          }
        }
  }

  @Test
  void thirdRecipientCannotCollectBeforeDurableAdmissionEvenWhenTargetProofFails()
      throws Exception {
    int scenario = 0;
    for (String boundary :
        List.of("admission:write", "admission:sync", "admission:read", "success"))
      for (boolean after : List.of(false, true)) {
        var dir = Files.createDirectory(directory.resolve("third" + scenario++));
        CustodyJournal.write(dir.resolve("source.nbt"), chunk(true));
        CustodyJournal.write(dir.resolve("output.nbt"), chunk(false));
        Path thirdFile = dir.resolve("third-recipient.nbt");
        var third = chunk(false);
        CustodyJournal.write(thirdFile, third);
        var j = new CustodyJournal(dir.resolve("wal.nbt"));
        String ID = j.issue();
        var adapter = new DiskAdapter(dir, new Fault(boundary, after));
        NativeCustody.begin(
            ID, NativeCustody.prepared(address(1), address(2), payload()), j::put, adapter);
        NativeCustody.recover(ID, j.get(ID), false, j::put, adapter);
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        adapter.observer =
            (name, post) -> {
              if (!name.startsWith("admission:")) return;
              attempts.incrementAndGet();
              // Ordinary collection would immediately save a third recipient independently.
              if (adapter.output.contains("item")) {
                third.put("item", adapter.output.getCompound("item").copy());
                adapter.output.remove("item");
              }
              CustodyJournal.write(thirdFile, third);
              assertFalse(third.contains("item"), "UNPROVEN item escaped during " + name);
            };
        boolean failed = false;
        try {
          NativeCustody.recover(ID, j.get(ID), false, j::put, adapter);
        } catch (IOException expected) {
          failed = true;
        }
        assertTrue(attempts.get() > 0);
        assertEquals(!boundary.equals("success"), failed);
        if (failed)
          assertFalse(adapter.output.contains("item"), "Failure cannot expose a staged credit");
        else {
          assertEquals(payload(), adapter.output.getCompound("item"));
          third.put("item", adapter.output.getCompound("item").copy());
          adapter.output.remove("item");
          adapter.save("output");
          CustodyJournal.write(thirdFile, third); // Normal post-proof pickup.
        }
        // Fresh independent WAL/source/target/third objects, including target old-empty/no-receipt.
        for (int restart = 0; restart < 5; restart++) {
          var fresh = new CustodyJournal(dir.resolve("wal.nbt"));
          var stores = new DiskAdapter(dir, new Fault("never", false));
          for (int n = 0; n < 6; n++)
            NativeCustody.recover(ID, fresh.get(ID), false, fresh::put, stores);
          var recipient = CustodyJournal.read(thirdFile);
          assertEquals(
              1,
              (stores.source.contains("item") ? 1 : 0)
                  + (stores.output.contains("item") ? 1 : 0)
                  + (recipient.contains("item") ? 1 : 0));
          assertTrue(NativeCustody.terminal(fresh.get(ID)));
          for (var owner : List.of(stores.source, stores.output, recipient))
            if (owner.contains("item")) assertEquals(payload(), owner.getCompound("item"));
        }
      }
  }

  @Test
  void legacyUnprovenAdmissionVersionIsPreservedAndNeverUpgraded() throws Exception {
    var file = directory.resolve("legacy.nbt");
    new CustodyJournal(file);
    var raw = CustodyJournal.read(file);
    var old = NativeCustody.prepared(address(1), address(2), payload());
    old.putInt("version", 1);
    old.putString("phase", "admit");
    old.put("admission", address(2));
    raw.getCompound("operations").put(ID, old);
    CustodyJournal.write(file, raw);
    var before = Files.readAllBytes(file);
    assertThrows(IOException.class, () -> new CustodyJournal(file));
    assertArrayEquals(before, Files.readAllBytes(file));
  }

  @Test
  void actualWalWriteReadForceRenameAndDirectoryFailuresNeverAuthorizeDebit() throws Exception {
    int scenario = 0;
    for (String stage :
        List.of("pending-write", "pending-read", "file-force", "rename", "directory-force"))
      for (boolean after : List.of(false, true)) {
        var file = Files.createDirectory(directory.resolve("io" + scenario++)).resolve("wal.nbt");
        String ID = new CustodyJournal(file).issue();
        var injected = new java.util.concurrent.atomic.AtomicBoolean();
        var journal =
            new CustodyJournal(
                file,
                (name, post) -> {
                  if (name.equals(stage) && post == after && injected.compareAndSet(false, true))
                    throw new IOException("injected real WAL IO");
                });
        var adapter =
            new NativeCustody.Adapter() {
              public boolean receipt(NbtCompound r, String side) {
                return false;
              }

              public void debit(NbtCompound r) {
                fail("Uncertain journal MUST NOT authorize debit");
              }

              public void admit(NbtCompound r) {
                fail("No admission");
              }

              public void prove(NbtCompound r, String side) {
                fail("No proof");
              }

              public NbtCompound admission(NbtCompound r, boolean back) {
                throw new AssertionError();
              }
            };
        assertThrows(
            IOException.class,
            () ->
                NativeCustody.begin(
                    ID,
                    NativeCustody.prepared(address(1), address(2), payload()),
                    journal::put,
                    adapter));
        assertTrue(injected.get());
        assertThrows(IllegalStateException.class, () -> journal.get(ID));
        var recovered = new CustodyJournal(file);
        var r = recovered.get(ID);
        if (r != null) {
          assertEquals(payload(), r.getCompound("payload"));
          NativeCustody.recover(ID, r, false, recovered::put, adapter);
          assertEquals("aborted", recovered.get(ID).getString("phase"));
        }
      }
  }

  @Test
  void missingCorruptUnknownAndExternallyChangedJournalsPreserveRawFiles() throws Exception {
    var file = directory.resolve("wal.nbt");
    var journal = new CustodyJournal(file);
    String ID = journal.issue();
    var r = NativeCustody.prepared(address(1), address(2), payload());
    journal.put(ID, r);
    byte[] good = Files.readAllBytes(file);
    Files.delete(file);
    assertThrows(IOException.class, () -> new CustodyJournal(file));
    assertFalse(Files.exists(file));
    Files.write(file, new byte[] {1, 2, 3});
    byte[] corrupt = Files.readAllBytes(file);
    assertThrows(IOException.class, () -> new CustodyJournal(file));
    assertArrayEquals(corrupt, Files.readAllBytes(file));
    Files.write(file, good);
    var loaded = new CustodyJournal(file);
    var raw = CustodyJournal.read(file);
    raw.putInt("version", 88);
    CustodyJournal.write(file, raw);
    var unknown = Files.readAllBytes(file);
    assertThrows(IOException.class, () -> loaded.put(ID, r));
    assertArrayEquals(unknown, Files.readAllBytes(file));
    assertThrows(IOException.class, () -> new CustodyJournal(file));
  }

  @Test
  void cancellationRetainsIntentAndTerminalTombstoneWithoutRecipeKnowledge() throws Exception {
    var r = NativeCustody.prepared(address(1), address(2), payload());
    r.putString("phase", "owned");
    final NbtCompound[] saved = {r};
    final boolean[] returning = {false};
    var adapter =
        new NativeCustody.Adapter() {
          public boolean receipt(NbtCompound r, String side) {
            return true;
          }

          public void debit(NbtCompound r) {
            fail("Cannot re-debit");
          }

          public void admit(NbtCompound r) {
            assertTrue(r.getBoolean("returning"));
          }

          public void prove(NbtCompound r, String side) {}

          public NbtCompound admission(NbtCompound r, boolean back) {
            returning[0] = back;
            return r.getCompound("source").copy();
          }
        };
    NativeCustody.Journal writer = (id, next) -> saved[0] = next.copy();
    NativeCustody.recover(ID, saved[0], true, writer, adapter);
    assertTrue(returning[0]);
    NativeCustody.recover(ID, saved[0], true, writer, adapter);
    assertEquals("done", saved[0].getString("phase"));
    assertFalse(saved[0].contains("payload"));
    for (int n = 0; n < 5; n++) NativeCustody.recover(ID, saved[0], false, writer, adapter);
  }
  @Test
  void retirementRenewsCapacityBeyondTwiceLimitAndNeverReadmitsOldIds() throws Exception {
    var file = directory.resolve("renew.nbt");
    String first = null;
    for (int n = 0; n < 520; n++) {
      var j = new CustodyJournal(file);
      String id = j.issue();
      if (first == null) first = id;
      var r = NativeCustody.prepared(address(1), address(2), payload());
      j.put(id, r);
      r.putString("phase", "aborted");
      r.remove("payload");
      j.put(id, r);
      j.retire(id);
      assertTrue(j.ids().isEmpty());
      assertTrue(j.reservations().isEmpty());
      assertTrue(Files.size(file) < 1024);
      var fresh = new CustodyJournal(file);
      String stale = first;
      assertThrows(IOException.class, () -> fresh.put(stale,
          NativeCustody.prepared(address(1), address(2), payload())));
      assertNull(fresh.get(stale));
    }
    assertEquals(521, CustodyJournal.read(file).getLong("next"));
  }

  @Test
  void everyRetirementWalBoundaryFailsClosedAndRestartCannotReplay() throws Exception {
    int scenario = 0;
    for (String stage : List.of("pending-write", "pending-read", "file-force", "rename", "directory-force"))
      for (boolean after : List.of(false, true)) {
        var file = Files.createDirectory(directory.resolve("retire" + scenario++)).resolve("wal.nbt");
        var j = new CustodyJournal(file);
        String id = j.issue();
        var r = NativeCustody.prepared(address(1), address(2), payload());
        j.put(id, r);
        r.putString("phase", "aborted"); r.remove("payload"); j.put(id, r);
        var fired = new java.util.concurrent.atomic.AtomicBoolean();
        var failing = new CustodyJournal(file, (name, post) -> {
          if (stage.equals(name) && post == after && fired.compareAndSet(false, true))
            throw new IOException("retirement boundary");
        });
        assertThrows(IOException.class, () -> failing.retire(id));
        assertTrue(fired.get());
        assertThrows(IllegalStateException.class, () -> failing.issue());
        for (int restart = 0; restart < 3; restart++) {
          var fresh = new CustodyJournal(file);
          assertThrows(IOException.class, () -> fresh.put(id,
              NativeCustody.prepared(address(1), address(2), payload())));
          if (fresh.get(id) != null) fresh.retire(id);
          assertNotEquals(id, fresh.issue());
        }
      }
  }

  @Test
  void checkedLegacyMigrationPreservesRecordsAndUnknownMetadata() throws Exception {
    var file = directory.resolve("migration.nbt");
    new CustodyJournal(file);
    var old = new NbtCompound(); old.putInt("version", 1);
    var operations = new NbtCompound();
    var active = NativeCustody.prepared(address(1), address(2), payload());
    operations.put("old-id", active);
    operations.put("issued:900", active.copy());
    old.put("operations", operations); old.putString("foreign:native", "untouched");
    CustodyJournal.write(file, old);
    var migrated = new CustodyJournal(file);
    assertEquals(active, migrated.get("old-id"));
    assertEquals("untouched", CustodyJournal.read(file).getString("foreign:native"));
    var aborted = active.copy(); aborted.putString("phase", "aborted"); aborted.remove("payload");
    migrated.put("old-id", aborted); migrated.retire("old-id");
    assertThrows(IOException.class, () -> migrated.put("old-id", active));
    assertFalse(migrated.reserved("old-id"));
    assertEquals("issued:901", migrated.issue());
  }

  @Test
  void everyMigrationBoundaryPreservesLegacyAuthorityAndResumesChecked() throws Exception {
    int scenario = 0;
    for (String stage : List.of("pending-write", "pending-read", "file-force", "rename", "directory-force"))
      for (boolean after : List.of(false, true)) {
        var file = Files.createDirectory(directory.resolve("migrate" + scenario++)).resolve("wal.nbt");
        new CustodyJournal(file);
        var legacy = new NbtCompound(); legacy.putInt("version", 1);
        var records = new NbtCompound();
        var active = NativeCustody.prepared(address(1), address(2), payload());
        records.put("legacy", active); legacy.put("operations", records);
        legacy.putString("foreign:root", "preserved"); CustodyJournal.write(file, legacy);
        var fired = new java.util.concurrent.atomic.AtomicBoolean();
        assertThrows(IOException.class, () -> new CustodyJournal(file, (name, post) -> {
          if (stage.equals(name) && post == after && fired.compareAndSet(false, true))
            throw new IOException("migration proof fault");
        }));
        assertTrue(fired.get());
        var fresh = new CustodyJournal(file);
        assertEquals(active, fresh.get("legacy"));
        assertEquals("preserved", CustodyJournal.read(file).getString("foreign:root"));
        assertEquals("issued:1", fresh.issue());
      }
  }

}

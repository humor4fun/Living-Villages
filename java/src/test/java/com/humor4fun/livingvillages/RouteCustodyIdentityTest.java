package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RouteCustodyIdentityTest {
  @TempDir Path directory;

  NbtCompound intent() {
    var address = new NbtCompound();
    address.putLong("pos", 0);
    address.putUuid("store", UUID.randomUUID());
    address.putInt("slot", 0);
    return NativeCustody.prepared(address, address, new NbtCompound());
  }

  static class Physical implements NativeCustody.Adapter {
    int debits;
    boolean source, credit;
    public boolean receipt(NbtCompound r, String side) {
      return side.equals("source") ? source : credit;
    }
    public void debit(NbtCompound r) { debits++; source = true; }
    public void prove(NbtCompound r, String side) {}
    public NbtCompound admission(NbtCompound r, boolean returning) {
      return r.getCompound("destination").copy();
    }
    public void admit(NbtCompound r) { credit = true; }
  }

  @Test
  void checkedRouteMappingReopensAndRecoversWithoutReissuingOrChangingReceiptIdentity()
      throws Exception {
    String route = UUID.randomUUID().toString();
    var file = directory.resolve(route + ".nbt");
    var journal = new CustodyJournal(file);
    var physical = new Physical();
    String operation = RouteCustodyIdentity.begin(journal, route, intent(), physical);
    assertEquals("issued:1", operation);
    assertNotEquals(route, operation);
    assertEquals(1, physical.debits);
    var entry = RouteCustodyIdentity.lookup(file, route);
    assertEquals(route, entry.record().getCompound("source").getUuid("route").toString());
    assertFalse(entry.legacy());
    for (int i = 0; i < 6; i++) {
      var reopened = new CustodyJournal(file);
      entry = RouteCustodyIdentity.lookup(file, route);
      assertEquals(operation, entry.operation());
      NativeCustody.recover(entry.operation(), entry.record(), false, reopened::put, physical);
    }
    assertEquals("done", RouteCustodyIdentity.lookup(file, route).record().getString("phase"));
    assertEquals(1, physical.debits);
    byte[] before = Files.readAllBytes(file);
    assertThrows(IOException.class,
        () -> RouteCustodyIdentity.begin(new CustodyJournal(file), route, intent(), physical));
    assertArrayEquals(before, Files.readAllBytes(file));
    assertEquals(1, physical.debits);
  }

  @Test
  void issuanceAndExtractWriteFaultsNeverDebitOrInventASecondIdentity() throws Exception {
    for (String boundary : List.of("pending-write", "pending-read", "file-force", "rename", "directory-force"))
      for (boolean after : new boolean[] {false, true})
        for (int write = 1; write <= 2; write++) {
          String route = UUID.randomUUID().toString();
          var file = directory.resolve(route + ".nbt");
          int[] commits = {0};
          boolean[] armed = {false};
          int selected = write;
          var journal = new CustodyJournal(file, (name, atAfter) -> {
            if (armed[0] && name.equals("pending-write") && !atAfter) commits[0]++;
            if (armed[0] && commits[0] == selected && name.equals(boundary) && atAfter == after)
              throw new IOException("injected issuance/mapping write");
          });
          armed[0] = true;
          var physical = new Physical();
          assertThrows(IOException.class,
              () -> RouteCustodyIdentity.begin(journal, route, intent(), physical));
          assertEquals(0, physical.debits);
          byte[] bytes = Files.readAllBytes(file);
          try {
            var entry = RouteCustodyIdentity.lookup(file, route);
            if (entry != null) {
              assertEquals("issued:1", entry.operation());
              // A durable extract with no physical receipt aborts; it never attempts debit again.
              var reopened = new CustodyJournal(file);
              NativeCustody.recover(entry.operation(), entry.record(), false, reopened::put, physical);
              assertEquals("aborted", RouteCustodyIdentity.lookup(file, route).record().getString("phase"));
            }
          } catch (IOException expected) {
            assertArrayEquals(bytes, Files.readAllBytes(file));
          }
          assertEquals(0, physical.debits);
        }
  }

  @Test
  void unusedReservationAndRetiredAuthorityNeverAuthorizeAnotherBegin() throws Exception {
    String route = UUID.randomUUID().toString();
    var file = directory.resolve(route + ".nbt");
    var journal = new CustodyJournal(file);
    String operation = journal.issue();
    assertNull(RouteCustodyIdentity.lookup(file, route));
    var physical = new Physical();
    assertThrows(IOException.class, () -> RouteCustodyIdentity.begin(journal, route, intent(), physical));
    journal.retire(operation);
    byte[] bytes = Files.readAllBytes(file);
    assertThrows(IOException.class, () -> RouteCustodyIdentity.lookup(file, route));
    assertThrows(IOException.class, () -> RouteCustodyIdentity.begin(journal, route, intent(), physical));
    assertArrayEquals(bytes, Files.readAllBytes(file));
    assertEquals(0, physical.debits);
  }

  @Test
  void legacyActiveAndTerminalRecordsAreReadOnlyWithoutGuessedIssuance() throws Exception {
    for (String phase : List.of("extract", "owned", "admit", "done", "aborted")) {
      String route = UUID.randomUUID().toString();
      var file = directory.resolve(route + ".nbt");
      var record = intent();
      record.putString("phase", phase);
      if (Set.of("admit", "done").contains(phase))
        record.put("admission", record.getCompound("destination").copy());
      if (Set.of("done", "aborted").contains(phase)) record.remove("payload");
      var root = new NbtCompound();
      root.putInt("version", 1);
      var operations = new NbtCompound();
      operations.put(route, record);
      root.put("operations", operations);
      Files.createFile(file.resolveSibling(file.getFileName() + ".initialized"));
      CustodyJournal.write(file, root);
      byte[] bytes = Files.readAllBytes(file);
      var entry = RouteCustodyIdentity.lookup(file, route);
      assertTrue(entry.legacy());
      assertEquals(route, entry.operation());
      if (NativeCustody.terminal(record)) RouteCustodyIdentity.recoverable(entry);
      else assertThrows(IOException.class, () -> RouteCustodyIdentity.recoverable(entry));
      assertArrayEquals(bytes, Files.readAllBytes(file));
      assertEquals(1, CustodyJournal.read(file).getInt("version"));
    }
  }

  @Test
  void wrongBindingMissingMarkerAndCorruptAuthorityArePreserved() throws Exception {
    for (String fault : List.of("route", "multiple", "marker", "next", "corrupt", "legacy-id")) {
      String route = UUID.randomUUID().toString();
      var file = directory.resolve(route + ".nbt");
      var journal = new CustodyJournal(file);
      RouteCustodyIdentity.begin(journal, route, intent(), new Physical());
      var root = CustodyJournal.read(file);
      switch (fault) {
        case "route" -> root.getCompound("operations").getCompound("issued:1")
            .getCompound("source").putUuid("route", UUID.randomUUID());
        case "multiple" -> {
          root.putLong("next", 3);
          root.getCompound("operations").put("issued:2", root.getCompound("operations").getCompound("issued:1").copy());
        }
        case "legacy-id" -> {
          var operations = root.getCompound("operations");
          operations.put(route, operations.getCompound("issued:1").copy());
          operations.remove("issued:1");
        }
        case "marker" -> Files.delete(file.resolveSibling(file.getFileName() + ".initialized"));
        case "next" -> root.putLong("next", 1);
      }
      if (fault.equals("corrupt")) Files.writeString(file, "damaged native WAL");
      else CustodyJournal.write(file, root);
      byte[] bytes = Files.readAllBytes(file);
      assertThrows(IOException.class, () -> RouteCustodyIdentity.lookup(file, route));
      assertArrayEquals(bytes, Files.readAllBytes(file));
    }
  }
}

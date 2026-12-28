package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RouteJournalTest {
  static final class Memory implements RouteJournal.Disk {
    JsonObject disk;
    boolean fail;

    public List<JsonObject> read() {
      return disk == null ? List.of() : List.of(disk.deepCopy());
    }

    public void write(JsonObject r) throws IOException {
      if (fail) throw new IOException("injected WAL write failure");
      disk = r.deepCopy();
    }
  }

  static JsonObject root(int credit) {
    var r = new JsonObject();
    r.addProperty("credit", credit);
    return r;
  }

  @Test
  void optionalObserverCannotMutateOrFailCheckedFileBackedRecovery(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
    var directory=temp.resolve("route-wal");var files=new RouteJournal.Files(directory);var seen=new ArrayList<JsonObject>();
    files.observe(record->{seen.add(record.deepCopy());record.addProperty("phase","forged");throw new IllegalStateException("Optional report unavailable");});
    var intent=RouteJournal.prepare(files,new JsonArray(),root(0),root(128));
    assertEquals(directory,files.directory());assertEquals(1,seen.size());assertEquals(intent,seen.get(0));
    assertEquals(List.of(intent),files.read());assertEquals(2,seen.size());
    var cold=new RouteJournal.Files(files.directory());assertEquals(List.of(intent),cold.read());
    RouteJournal.commit(files,intent,()->{});var reloaded=new RouteJournal.Files(files.directory());assertEquals("committed",reloaded.read().get(0).get("phase").getAsString());
  }

  @Test
  void optionalObserverNeverCertifiesAFailedCheckedWrite(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
    var files=new RouteJournal.Files(temp.resolve("route-wal"),(name,after)->{if(name.equals("route-record-readback")&&after)throw new IOException("Checked write interrupted");});
    int[] notices={0};files.observe(record->notices[0]++);
    assertThrows(IOException.class,()->RouteJournal.prepare(files,new JsonArray(),root(0),root(128)));
    assertEquals(0,notices[0]);assertThrows(IOException.class,files::read);
  }

  @Test
  void uncheckedPreparationNeverCallsNativeMutation() {
    var disk = new Memory();
    disk.fail = true;
    assertThrows(
        IOException.class, () -> RouteJournal.prepare(disk, new JsonArray(), root(0), root(128)));
    assertNull(disk.disk);
  }

  @Test
  void nativeCommitSurvivesFailureOfTheSeparateRoutePhaseWrite() throws Exception {
    var disk = new Memory();
    var intent = RouteJournal.prepare(disk, new JsonArray(), root(0), root(128));
    boolean[] nativeDurable = {false};
    disk.fail = true;
    assertThrows(
        IOException.class, () -> RouteJournal.commit(disk, intent, () -> nativeDurable[0] = true));
    assertEquals("prepared", disk.disk.get("phase").getAsString());
    disk.fail = false;
    var cached = root(0);
    int[] terrain = {0};
    assertTrue(
        RouteJournal.recover(
            disk,
            disk.disk.deepCopy(),
            new RouteJournal.Effects() {
              public boolean physicalCommitted(String token) {
                return nativeDurable[0];
              }

              public void terrain(JsonObject r) {
                terrain[0]++;
              }

              public void state(JsonObject r) {
                RouteJournal.apply(cached, r.getAsJsonArray("patches"));
              }
            }));
    assertEquals(128, cached.get("credit").getAsInt());
    assertEquals(1, terrain[0]);
  }

  @Test
  void independentNativeFailureCannotPublishTerrainOrCampCredit() throws Exception {
    var disk = new Memory();
    var r = RouteJournal.prepare(disk, new JsonArray(), root(0), root(128));
    var effects =
        new RouteJournal.Effects() {
          public boolean physicalCommitted(String token) {
            return false;
          }

          public void terrain(JsonObject record) {
            fail("No physical custody proof");
          }

          public void state(JsonObject record) {
            fail("No free camp credit");
          }
        };
    assertFalse(RouteJournal.recover(disk, r, effects));
  }

  @Test
  void partialSettlementSnapshotCannotPartlyPublishARosterOrCredit() throws Exception {
    var before = root(0);
    before.addProperty("members", 5);
    var after = root(128);
    after.addProperty("members", 0);
    var disk = new Memory();
    var r = RouteJournal.prepare(disk, new JsonArray(), before, after);
    var interference = root(0);
    interference.addProperty("members", 6);
    assertThrows(
        IllegalArgumentException.class,
        () -> RouteJournal.apply(interference, r.getAsJsonArray("patches")));
    assertEquals(0, interference.get("credit").getAsInt());
    assertEquals(6, interference.get("members").getAsInt());
  }

  @Test
  void checkedPreparationFaultsAtEveryRecordAndIndexBoundaryNeverSpend() throws Exception {
    int sequence = 0;
    for (String kind : List.of("route-record-", "route-index-"))
      for (String stage :
          List.of("pending-write", "file-force", "rename", "directory-force", "readback"))
        for (boolean after : new boolean[] {false, true}) {
          var path = directory.resolve("prepare-" + (sequence++));
          var disk =
              new RouteJournal.Files(
                  path,
                  (name, atAfter) -> {
                    if (name.equals(kind + stage) && atAfter == after)
                      throw new IOException("injected preparation");
                  });
          int[] nativeCalls = {0};
          assertThrows(
              IOException.class,
              () -> {
                var r = RouteJournal.prepare(disk, new JsonArray(), root(0), root(128));
                RouteJournal.commit(disk, r, () -> nativeCalls[0]++);
              });
          assertEquals(0, nativeCalls[0]);
        }
  }

  @Test
  void checkedPhaseWriteFaultsReconstructIndependentWalTerrainAndCampReceipts() throws Exception {
    int sequence = 0;
    for (String stage :
        List.of("pending-write", "file-force", "rename", "directory-force", "readback"))
      for (boolean after : new boolean[] {false, true}) {
        var path = directory.resolve("phase-" + (sequence++));
        var first = new RouteJournal.Files(path);
        var r = RouteJournal.prepare(first, new JsonArray(), root(0), root(128));
        var failing =
            new RouteJournal.Files(
                path,
                (name, atAfter) -> {
                  if (name.equals("route-record-" + stage) && atAfter == after)
                    throw new IOException("injected phase");
                });
        boolean[] nativePaid = {false};
        assertThrows(
            IOException.class, () -> RouteJournal.commit(failing, r, () -> nativePaid[0] = true));
        assertEquals(
            "prepared", r.get("phase").getAsString(), "Unproven in-memory phase cannot escape");
        assertThrows(
            IOException.class, failing::read, "Uncertain writers stay poisoned until restart");
        var restarted = new RouteJournal.Files(path);
        var loaded = restarted.read().getFirst();
        var cache = root(0);
        boolean[] terrainReceipt = {false};
        int[] placements = {0};
        var independent =
            new RouteJournal.Effects() {
              public boolean physicalCommitted(String token) {
                return nativePaid[0];
              }

              public void terrain(JsonObject record) {
                if (!terrainReceipt[0]) {
                  terrainReceipt[0] = true;
                  placements[0]++;
                }
              }

              public void state(JsonObject record) {
                RouteJournal.apply(cache, record.getAsJsonArray("patches"));
              }
            };
        assertTrue(RouteJournal.recover(restarted, loaded, independent));
        assertTrue(RouteJournal.recover(restarted, loaded, independent));
        assertEquals(1, placements[0]);
        assertEquals(128, cache.get("credit").getAsInt());
      }
  }

  @Test
  void missingCommittedRecordOrIndexNeverBecomesAnEmptyWorld() throws Exception {
    var path = directory.resolve("missing-record");
    var disk = new RouteJournal.Files(path);
    var r = RouteJournal.prepare(disk, new JsonArray(), root(0), root(128));
    java.nio.file.Files.delete(path.resolve(r.get("id").getAsString() + ".json"));
    assertThrows(IOException.class, () -> new RouteJournal.Files(path).read());
    var second = directory.resolve("missing-index");
    RouteJournal.prepare(new RouteJournal.Files(second), new JsonArray(), root(0), root(1));
    java.nio.file.Files.delete(second.resolve("index.json"));
    assertThrows(IOException.class, () -> new RouteJournal.Files(second).read());
  }

  @TempDir Path directory;

  @Test
  void checkedFilesReconstructTheActualDurableIntentAndRejectCorruption() throws Exception {
    var disk = new RouteJournal.Files(directory);
    var r = RouteJournal.prepare(disk, new JsonArray(), root(0), root(128));
    assertEquals(r, new RouteJournal.Files(directory).read().getFirst());
    java.nio.file.Files.writeString(
        directory.resolve(r.get("id").getAsString() + ".json"), "{broken");
    assertThrows(RuntimeException.class, () -> new RouteJournal.Files(directory).read());
  }
}

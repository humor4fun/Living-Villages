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

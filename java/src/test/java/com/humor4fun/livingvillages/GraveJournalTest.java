package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.DeflaterOutputStream;
import net.minecraft.nbt.*;
import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Real independent files/fresh readers; no PersistentState/live-object durability oracle. */
class GraveJournalTest {
  @TempDir Path dir;

  static NbtCompound snapshot(String token) {
    var item = new NbtCompound();
    item.putByte("Slot", (byte) 0);
    item.putString("id", "minecraft:diamond_sword");
    item.putInt("count", 1);
    var components = new NbtCompound();
    components.putInt("minecraft:damage", 17);
    var foreign = new NbtCompound();
    foreign.putString("opaque", "preserve every native byte/value");
    foreign.putLongArray("nested", new long[] {Long.MIN_VALUE, 17, Long.MAX_VALUE});
    components.put("foreign:component", foreign);
    item.put("components", components);
    var items = new NbtList();
    items.add(item);
    var payload = new NbtCompound();
    payload.put("Items", items);
    var r = new NbtCompound();
    r.putString("token", token);
    r.putString("phase", "capture");
    r.putUuid("owner", UUID.randomUUID());
    r.putString("dimension", "minecraft:overworld");
    r.putLong("death", 17);
    r.put("payload", payload);
    return r;
  }

  @Test
  void failedWritesNeverPublishAuthorityAndFreshReadersResolveAtomicRename() throws Exception {
    for (var boundary : GraveJournal.Boundary.values()) {
      var file = dir.resolve(boundary + "/graves.nbt");
      var initial = new GraveJournal(file);
      var before = snapshot(UUID.randomUUID().toString());
      initial.put(before);
      var next = before.copy();
      next.putString("phase", "grave");
      var failing =
          new GraveJournal(
              file,
              b -> {
                if (b == boundary) throw new IOException("injected " + b);
              });
      assertThrows(IOException.class, () -> failing.put(next));
      assertThrows(
          IllegalStateException.class,
          failing::snapshot,
          "Ambiguous IO must stop further handoffs");
      for (int replay = 0; replay < 5; replay++) {
        var recovered = new GraveJournal(file).record(before.getString("token"));
        assertEquals(
            boundary == GraveJournal.Boundary.DIRECTORY_FORCE ? "grave" : "capture",
            recovered.getString("phase"));
        assertEquals(
            before.getCompound("payload"),
            recovered.getCompound("payload"),
            "No component lost across IO failure/repeated reopen");
      }
    }
  }

  @Test
  void captureIntentAndPlayerReceiptSurviveBothIndependentFileOrders() throws Exception {
    for (boolean debitSaved : new boolean[] {false, true}) {
      var folder = dir.resolve("capture-" + debitSaved);
      Files.createDirectories(folder);
      var wal = folder.resolve("graves.nbt");
      var source = folder.resolve("player.dat");
      var r = snapshot(UUID.randomUUID().toString());
      var player = new NbtCompound();
      player.put("Inventory", r.getCompound("payload").getList("Items", 10).copy());
      NbtIo.writeCompressed(player, source);
      new GraveJournal(wal).put(r); // Only now may a native player debit occur.
      var cleared = new NbtCompound();
      cleared.putString("living_villages:death_token", r.getString("token"));
      cleared.put("Inventory", new NbtList());
      if (debitSaved) NbtIo.writeCompressed(cleared, source);
      for (int replay = 0; replay < 4; replay++) {
        var diskPlayer = GraveJournal.read(source);
        var diskRecord = new GraveJournal(wal).record(r.getString("token"));
        boolean walOwns = GraveService.sourceReceipt(diskPlayer, r.getString("token"));
        int nativeOwners = diskPlayer.getList("Inventory", 10).isEmpty() ? 0 : 1;
        assertEquals(
            1,
            nativeOwners + (walOwns ? 1 : 0),
            "Exactly one source or WAL owner for either partial player save");
        assertEquals(r.getCompound("payload"), diskRecord.getCompound("payload"));
      }
    }
  }

  @Test
  void unsupportedOrCorruptSnapshotsRemainUntouchedAndDoNotBecomeEmptyAuthority() throws Exception {
    var file = dir.resolve("graves.nbt");
    var store = new GraveJournal(file);
    store.put(snapshot("original"));
    byte[] original = Files.readAllBytes(file);
    var invalid = store.snapshot();
    invalid.putInt("version", 99);
    assertThrows(IOException.class, () -> store.commit(invalid));
    assertArrayEquals(original, Files.readAllBytes(file));
    Files.write(file, new byte[] {1, 2, 3, 4});
    byte[] corrupt = Files.readAllBytes(file);
    assertThrows(IOException.class, () -> new GraveJournal(file));
    assertArrayEquals(corrupt, Files.readAllBytes(file));
  }

  @Test
  void missingWalOrPendingFileCannotInventEmptyAuthority() throws Exception {
    var file = dir.resolve("identity.nbt");
    var store = new GraveJournal(file);
    store.put(snapshot("retained"));
    var bytes = Files.readAllBytes(file);
    Files.delete(file);
    assertThrows(
        IOException.class,
        () -> new GraveJournal(file),
        "Checked identity makes missing WAL a repair refusal");
    Files.write(file.resolveSibling(file.getFileName() + ".pending"), bytes);
    assertThrows(
        IOException.class,
        () -> new GraveJournal(file),
        "Unacknowledged pending files are never restart authority");
    Files.write(file, bytes);
    assertNotNull(new GraveJournal(file).record("retained"));
  }

  @Test
  void firstWalFailureCannotDebitTheOnlyNativeSource() throws Exception {
    for (var boundary : GraveJournal.Boundary.values()) {
      var folder = dir.resolve("initial-" + boundary);
      Files.createDirectories(folder);
      var file = folder.resolve("graves.nbt");
      var playerFile = folder.resolve("player.dat");
      var r = snapshot(UUID.randomUUID().toString());
      var source = new NbtCompound();
      source.put("Inventory", r.getCompound("payload").getList("Items", 10).copy());
      NbtIo.writeCompressed(source, playerFile);
      byte[] before = Files.readAllBytes(playerFile);
      var failing =
          new GraveJournal(
              file,
              b -> {
                if (b == boundary) throw new IOException("initial " + b);
              });
      assertThrows(IOException.class, () -> failing.put(r));
      assertArrayEquals(
          before,
          Files.readAllBytes(playerFile),
          "No destructive source step precedes checked WAL authority");
      assertFalse(GraveService.sourceReceipt(GraveJournal.read(playerFile), r.getString("token")));
      if (Files.exists(file))
        assertEquals(
            "capture", new GraveJournal(file).record(r.getString("token")).getString("phase"));
      else assertThrows(IOException.class, () -> new GraveJournal(file));
    }
  }

  @Test
  void capacityKeepsExistingCustodyUsable() throws Exception {
    var file = dir.resolve("capacity.nbt");
    var store = new GraveJournal(file);
    var root = store.snapshot();
    for (int i = 0; i < GraveJournal.LIMIT; i++)
      root.getCompound("records").put("grave" + i, snapshot("grave" + i));
    store.commit(root);
    assertThrows(GraveJournal.CapacityException.class, () -> store.put(snapshot("extra")));
    assertEquals(GraveJournal.LIMIT, store.snapshot().getCompound("records").getKeys().size());
    store.remove("grave0");
    store.put(snapshot("extra"));
    assertNotNull(
        new GraveJournal(file).record("extra"),
        "Recovering an old grave frees capacity without poisoning existing owners");
  }

  @Test
  void nativeRegionReaderChecksRealFramingExternalPayloadAndTruncation() throws Exception {
    var pos = new ChunkPos(-3, 35);
    var root = new NbtCompound();
    root.putIntArray("Position", new int[] {pos.x, pos.z});
    root.put("Entities", new NbtList());
    root.put("opaque-native", snapshot("opaque").getCompound("payload"));
    writeRegion(dir, pos, root, false);
    assertEquals(root, GraveDisk.region(dir, pos));
    writeRegion(dir, pos, root, true);
    assertEquals(
        root, GraveDisk.region(dir, pos), "External native payload is checked and decoded too");
    Path external = dir.resolve("c." + pos.x + "." + pos.z + ".mcc");
    Files.delete(external);
    assertThrows(
        IOException.class,
        () -> GraveDisk.region(dir, pos),
        "Missing external bytes never prove an empty release");
    writeRegion(dir, pos, root, false);
    Path region = dir.resolve("r." + (pos.x >> 5) + "." + (pos.z >> 5) + ".mca");
    try (var channel = java.nio.channels.FileChannel.open(region, StandardOpenOption.WRITE)) {
      channel.truncate(8194);
    }
    assertThrows(IOException.class, () -> GraveDisk.region(dir, pos));
  }

  static void writeRegion(Path directory, ChunkPos pos, NbtCompound root, boolean external)
      throws IOException {
    Files.createDirectories(directory);
    var compressed = new ByteArrayOutputStream();
    try (var output = new DataOutputStream(new DeflaterOutputStream(compressed))) {
      NbtIo.writeCompound(root, output);
    }
    byte[] bytes = compressed.toByteArray();
    if (bytes.length > 4091) throw new IOException("Fixture too large");
    var file = ByteBuffer.allocate(12288);
    file.putInt(4 * ((pos.x & 31) + (pos.z & 31) * 32), (2 << 8) | 1);
    file.position(8192);
    file.putInt(external ? 1 : bytes.length + 1);
    file.put((byte) (external ? 130 : 2));
    if (external) Files.write(directory.resolve("c." + pos.x + "." + pos.z + ".mcc"), bytes);
    else file.put(bytes);
    Files.write(directory.resolve("r." + (pos.x >> 5) + "." + (pos.z >> 5) + ".mca"), file.array());
  }
}

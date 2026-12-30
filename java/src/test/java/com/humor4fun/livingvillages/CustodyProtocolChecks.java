package com.humor4fun.livingvillages;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Focused executable crash matrix; compiles without Minecraft, Gradle or a native test slot. */
public final class CustodyProtocolChecks {
  static int checks;

  static void check(boolean value, String message) {
    checks++;
    if (!value) throw new AssertionError(message);
  }

  // Opaque bytes stand for a complete native inventory image; the engine never interprets metadata.
  static final byte[] EXACT = new byte[] {10, 0, 0, 9, 7, 99, 0, -1, 42, 11, 13, 10, 0, 127};

  static byte[] image(byte[] payload, boolean receipt) throws IOException {
    var bytes = new ByteArrayOutputStream();
    var out = new DataOutputStream(bytes);
    out.writeBoolean(receipt);
    out.writeInt(payload.length);
    out.write(payload);
    return bytes.toByteArray();
  }

  static class NativeImage implements CustodySteps.Endpoint {
    final Path path;
    final boolean debit;
    byte[] live;
    boolean receipt;
    boolean failWrite, skipWrite, failRead;

    NativeImage(Path path, boolean debit) throws IOException {
      this.path = path;
      this.debit = debit;
      reload();
    }

    void reload() throws IOException {
      var in = new DataInputStream(new ByteArrayInputStream(Files.readAllBytes(path)));
      receipt = in.readBoolean();
      live = in.readNBytes(in.readInt());
    }

    public boolean applied() {
      return receipt;
    }

    public boolean saved() throws IOException {
      if (failRead) throw new IOException("native read failure");
      return new DataInputStream(new ByteArrayInputStream(Files.readAllBytes(path))).readBoolean();
    }

    public void apply() {
      check(!receipt, "Endpoint cannot apply twice");
      check(Arrays.equals(live, debit ? EXACT : new byte[0]), "Before image unchanged");
      live = debit ? new byte[0] : EXACT.clone();
      receipt = true;
    }

    public void flush() throws IOException {
      if (failWrite) throw new IOException("native write failure");
      if (!skipWrite) CustodyFile.write(path, image(live, receipt), CustodyFile.NONE);
    }
  }

  static class Wal implements CustodySteps.Journal {
    final Path path;
    boolean failAdvance, failRetire;

    Wal(Path path) {
      this.path = path;
    }

    void start() throws IOException {
      CustodyFile.write(path, new byte[] {0}, CustodyFile.NONE);
    }

    int next() throws IOException {
      return Files.readAllBytes(path)[0];
    }

    public void advance(int next) throws IOException {
      if (failAdvance) throw new IOException("advance failure");
      CustodyFile.write(path, new byte[] {(byte) next}, CustodyFile.NONE);
    }

    public void retire() throws IOException {
      if (failRetire) throw new IOException("retire failure");
      CustodyFile.write(path, new byte[] {-1}, CustodyFile.NONE);
    }
  }

  static void matrix(Path dir, String direction) throws Exception {
    // Each endpoint file is saved independently. New objects read ONLY those persisted files.
    for (int next = 0; next <= 2; next++)
      for (boolean source : new boolean[] {false, true})
        for (boolean dest : new boolean[] {false, true}) {
          var s = dir.resolve("source");
          var d = dir.resolve("destination");
          var j = dir.resolve("wal");
          CustodyFile.write(s, image(source ? new byte[0] : EXACT, source), CustodyFile.NONE);
          CustodyFile.write(d, image(dest ? EXACT : new byte[0], dest), CustodyFile.NONE);
          CustodyFile.write(j, new byte[] {(byte) next}, CustodyFile.NONE);
          var from = new NativeImage(s, true);
          var to = new NativeImage(d, false);
          var wal = new Wal(j);
          boolean possible = (!dest || source) && (next == 0 || source) && (next < 2 || dest);
          try {
            CustodySteps.run(next, true, List.of(from, to), wal);
            check(possible, direction + " rejects impossible independent save prefix");
          } catch (IOException ex) {
            check(
                !possible,
                direction + " valid restart must recover: " + next + "/" + source + "/" + dest);
            continue;
          }
          from = new NativeImage(s, true);
          to = new NativeImage(d, false);
          check(
              (from.live.length > 0 ? 1 : 0) + (to.live.length > 0 ? 1 : 0) == 1,
              direction + " exactly one persisted owner");
          check(
              Arrays.equals(from.live.length > 0 ? from.live : to.live, EXACT),
              "Opaque component bytes unchanged");
          check(wal.next() == -1, "WAL retires only with source unchanged or both native proofs");
        }
  }

  static void failures(Path dir) throws Exception {
    for (String boundary :
        List.of(
            "before-write",
            "before-file-force",
            "before-rename",
            "before-directory-force",
            "after-commit")) {
      var file = dir.resolve("atomic");
      CustodyFile.write(file, new byte[] {1, 2, 3}, CustodyFile.NONE);
      try {
        CustodyFile.write(
            file,
            new byte[] {4, 5, 6},
            point -> {
              if (point.equals(boundary)) throw new IOException(point);
            });
        throw new AssertionError("injection missing");
      } catch (IOException expected) {
      }
      byte[] actual = Files.readAllBytes(file);
      check(
          Arrays.equals(actual, new byte[] {1, 2, 3})
              || Arrays.equals(actual, new byte[] {4, 5, 6}),
          "Atomic WAL old OR new, never partial");
    }
    for (String fault :
        List.of(
            "source-write",
            "source-silent-write",
            "source-read",
            "advance",
            "dest-write",
            "dest-silent-write",
            "dest-read",
            "retire")) {
      var s = dir.resolve("source");
      var d = dir.resolve("destination");
      var j = dir.resolve("wal");
      CustodyFile.write(s, image(EXACT, false), CustodyFile.NONE);
      CustodyFile.write(d, image(new byte[0], false), CustodyFile.NONE);
      var from = new NativeImage(s, true);
      var to = new NativeImage(d, false);
      var wal = new Wal(j);
      wal.start();
      from.failWrite = fault.equals("source-write");
      from.skipWrite = fault.equals("source-silent-write");
      from.failRead = fault.equals("source-read");
      to.failWrite = fault.equals("dest-write");
      to.skipWrite = fault.equals("dest-silent-write");
      to.failRead = fault.equals("dest-read");
      wal.failAdvance = fault.equals("advance");
      wal.failRetire = fault.equals("retire");
      try {
        CustodySteps.run(0, false, List.of(from, to), wal);
        throw new AssertionError("failure not observed: " + fault);
      } catch (IOException expected) {
      }
      // Native write/read errors do not permit the next endpoint to receive cargo/credit.
      if (fault.startsWith("source") || fault.equals("advance"))
        check(new NativeImage(d, false).live.length == 0, "No credit before checked debit proof");
      from = new NativeImage(s, true);
      to = new NativeImage(d, false);
      wal = new Wal(j);
      CustodySteps.run(wal.next(), true, List.of(from, to), wal);
      from = new NativeImage(s, true);
      to = new NativeImage(d, false);
      check(
          (from.live.length > 0 ? 1 : 0) + (to.live.length > 0 ? 1 : 0) == 1,
          "Restart retains exactly one owner after " + fault);
    }
  }

  static void intentFailures(Path dir) throws Exception {
    for (String failure :
        List.of(
            "before-write",
            "before-file-force",
            "before-rename",
            "before-directory-force",
            "after-commit")) {
      Path s = dir.resolve("initial-source"),
          d = dir.resolve("initial-destination"),
          j = dir.resolve("initial-wal");
      CustodyFile.write(s, image(EXACT, false), CustodyFile.NONE);
      CustodyFile.write(d, image(new byte[0], false), CustodyFile.NONE);
      var from = new NativeImage(s, true);
      var to = new NativeImage(d, false);
      var wal = new Wal(j);
      boolean rejected = false;
      try {
        CustodyFile.write(
            j,
            new byte[] {0},
            point -> {
              if (point.equals(failure)) throw new IOException("initial WAL " + point);
            });
        CustodySteps.run(0, false, List.of(from, to), wal);
      } catch (IOException expected) {
        rejected = true;
      }
      check(rejected, "Initial WAL failure reaches caller");
      check(
          Arrays.equals(new NativeImage(s, true).live, EXACT)
              && new NativeImage(d, false).live.length == 0,
          "Initial WAL failure never debits source or credits destination");
    }
  }

  static void funding(Path dir) throws Exception {
    final Path creditPath = dir.resolve("credit");
    final int[] live = {19};
    final boolean[] receipt = {false};
    class Credit implements CustodySteps.Endpoint {
      void reload() throws IOException {
        var in = new DataInputStream(new ByteArrayInputStream(Files.readAllBytes(creditPath)));
        receipt[0] = in.readBoolean();
        live[0] = in.readInt();
      }

      public boolean applied() {
        return receipt[0];
      }

      public boolean saved() throws IOException {
        return new DataInputStream(new ByteArrayInputStream(Files.readAllBytes(creditPath)))
            .readBoolean();
      }

      public void apply() {
        live[0] += 3;
        receipt[0] = true;
      }

      public void flush() throws IOException {
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeBoolean(receipt[0]);
        out.writeInt(live[0]);
        CustodyFile.write(creditPath, bytes.toByteArray(), CustodyFile.NONE);
      }
    }
    var credit = new Credit();
    credit.flush();
    var s = dir.resolve("funding-pack");
    CustodyFile.write(s, image(EXACT, false), CustodyFile.NONE);
    var from = new NativeImage(s, true);
    var wal = new Wal(dir.resolve("funding-wal"));
    wal.start();
    wal.failRetire = true;
    try {
      CustodySteps.run(0, false, List.of(from, credit), wal);
    } catch (IOException expected) {
    }
    for (int repeat = 0; repeat < 8; repeat++) {
      credit = new Credit();
      credit.reload();
      from = new NativeImage(s, true);
      wal = new Wal(dir.resolve("funding-wal"));
      // Repeat the last in-flight prefix (including failed final WAL retirement) against native
      // receipts.
      CustodySteps.run(1, true, List.of(from, credit), wal);
      credit.reload();
      check(live[0] == 22, "Repeated/restarted funding credits exactly once");
      check(from.live.length == 0, "Funding's real source remains debited");
    }
  }

  static void journey(Path dir) throws Exception {
    var source = dir.resolve("origin");
    var pack = dir.resolve("physical-carrier");
    var target = dir.resolve("target");
    CustodyFile.write(source, image(EXACT, false), CustodyFile.NONE);
    CustodyFile.write(pack, image(new byte[0], false), CustodyFile.NONE);
    CustodyFile.write(target, image(new byte[0], false), CustodyFile.NONE);
    var load = new Wal(dir.resolve("load-wal"));
    load.start();
    CustodySteps.run(
        0, false, List.of(new NativeImage(source, true), new NativeImage(pack, false)), load);
    check(
        new NativeImage(source, true).live.length == 0
            && new NativeImage(pack, false).live.length > 0
            && new NativeImage(target, false).live.length == 0,
        "Load commits into actual physical pack, not instant destination cargo");
    // Travel/restart keeps only the carrier as owner. Arrival is an entirely separate intent.
    var restartedCarrier = new NativeImage(pack, false);
    check(
        Arrays.equals(restartedCarrier.live, EXACT)
            && new NativeImage(target, false).live.length == 0
            && load.next() == -1,
        "Restart between load and arrival retains native pack custody with no active handoff or"
            + " credited destination");
    // The unloading operation has a distinct receipt in the same physical native image.
    CustodyFile.write(pack, image(EXACT, false), CustodyFile.NONE);
    var unload = new Wal(dir.resolve("unload-wal"));
    unload.start();
    CustodySteps.run(
        0, false, List.of(new NativeImage(pack, true), new NativeImage(target, false)), unload);
    check(
        new NativeImage(source, true).live.length == 0
            && new NativeImage(pack, true).live.length == 0
            && Arrays.equals(new NativeImage(target, false).live, EXACT),
        "Three independent native files retain one owner across load/travel/unload");
  }

  static void threeIndependentRoadEffects(Path dir) throws Exception {
    for (int next = 0; next <= 3; next++)
      for (int mask = 0; mask < 8; mask++) {
        var endpoints = new ArrayList<NativeImage>();
        for (int i = 0; i < 3; i++) {
          boolean applied = (mask & (1 << i)) != 0;
          Path p = dir.resolve("road-" + i);
          CustodyFile.write(
              p,
              image(
                  i == 0 ? (applied ? new byte[0] : EXACT) : (applied ? EXACT : new byte[0]),
                  applied),
              CustodyFile.NONE);
          endpoints.add(new NativeImage(p, i == 0));
        }
        boolean prefix = mask == 0 || mask == 1 || mask == 3 || mask == 7;
        boolean possible = prefix && (mask & ((1 << next) - 1)) == ((1 << next) - 1);
        var wal = new Wal(dir.resolve("road-wal"));
        CustodyFile.write(wal.path, new byte[] {(byte) next}, CustodyFile.NONE);
        try {
          CustodySteps.run(next, true, endpoints, wal);
          check(possible, "Road/source/route snapshots must be a durable prefix");
        } catch (IOException ex) {
          check(!possible, "Valid three-file prefix recovers");
          continue;
        }
        check(
            wal.next() == -1, "Three independent effect receipts all confirmed before retirement");
      }
  }

  static void slotPolicy() {
    var before = new ArrayList<byte[]>();
    var after = new ArrayList<byte[]>();
    for (int slot = 0; slot < 18; slot++) {
      before.add(EXACT.clone());
      after.add(EXACT.clone());
    }
    after.set(0, new byte[0]);
    after.set(7, new byte[] {1, 2, 3});
    for (int slot = 0; slot < 18; slot++)
      check(
          FactionSlotPolicy.changed(before, after, slot, Arrays::equals)
              == (slot == 0 || slot == 7),
          "Only component/count/damage deltas reserve a slot; unrelated slots stay public");
    after.set(12, new byte[] {-1, 0, 127});
    check(
        FactionSlotPolicy.changed(before, after, 12, Arrays::equals),
        "Native metadata-only changes remain reserved");
    check(
        !FactionSlotPolicy.changed(before, after, -1, Arrays::equals),
        "Invalid negative public index is not a hidden slot");
  }

  static void directoryBarrier(Path dir) throws IOException {
    Path parent = Files.createDirectory(dir.resolve("保存"));
    CustodyFile.forceDirectory(parent);
    Files.delete(parent); // The native handle must be closed on return.
    try {
      CustodyFile.forceDirectory(parent);
      throw new AssertionError("Missing directory acknowledged as durable");
    } catch (NoSuchFileException expected) {
      check(Files.notExists(parent), "Directory force must never create missing authority");
    }
  }

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("lv-custody-check-");
    directoryBarrier(dir);
    matrix(dir, "container -> physical pack");
    matrix(dir, "physical pack -> container");
    matrix(dir, "foreman pack -> town credit");
    slotPolicy();
    failures(dir);
    intentFailures(dir);
    threeIndependentRoadEffects(dir);
    journey(dir);
    funding(dir);
    // Repeated funding has no second source after successful delivery/credit.
    var from = new NativeImage(dir.resolve("funding-pack"), true);
    check(from.live.length == 0, "Confirmed funding debit cannot be funded twice");
    try (var stream = Files.walk(dir)) {
      for (var p : stream.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
    }
    System.out.println("Custody protocol checks passed: " + checks);
  }
}

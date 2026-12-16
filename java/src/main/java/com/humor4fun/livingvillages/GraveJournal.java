package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Grave-specific authority. No Minecraft save callback is a commit acknowledgement. */
final class GraveJournal {
  static final int LIMIT = 512;

  static final class CapacityException extends IOException {
    CapacityException() {
      super("Grave capacity full; recover older graves before another capture");
    }
  }

  static final long MAX_BYTES = 32L * 1024 * 1024;

  enum Boundary {
    WRITE,
    FILE_FORCE,
    RENAME,
    DIRECTORY_FORCE
  }

  @FunctionalInterface
  interface Fault {
    void at(Boundary boundary) throws IOException;
  }

  private final Path file;
  private final Fault fault;
  private NbtCompound root;
  private boolean poisoned;
  final boolean existedAtOpen;

  GraveJournal(Path file) throws IOException {
    this(file, b -> {});
  }

  GraveJournal(Path file, Fault fault) throws IOException {
    this.file = file;
    this.fault = fault;
    existedAtOpen = Files.exists(file);
    if (existedAtOpen) root = read(file);
    else {
      if (Files.exists(identity()))
        throw new IOException(
            "Grave WAL is missing but its checked identity exists; restore backup before recovery");
      root = new NbtCompound();
      root.putInt("version", 2);
      root.putUuid("generation", UUID.randomUUID());
      root.put("records", new NbtCompound());
      root.put("imports", new NbtCompound());
      root.put("legacy", new NbtCompound());
    }
    validate(root);
    if (Files.exists(identity())
        && !read(identity()).getUuid("generation").equals(root.getUuid("generation")))
      throw new IOException("Grave WAL identity mismatch; preserve both files");
  }

  private Path identity() {
    return file.resolveSibling(file.getFileName() + ".identity");
  }

  static void validate(NbtCompound root) throws IOException {
    if (!root.containsUuid("generation")
        || root.getInt("version") != 2
        || !root.contains("records", 10)
        || !root.contains("imports", 10)
        || !root.contains("legacy", 10)
        || root.getCompound("records").getKeys().size() > LIMIT)
      throw new IOException("Unsupported/over-limit grave journal; preserve raw file");
    for (String token : root.getCompound("records").getKeys()) {
      var r = root.getCompound("records").getCompound(token);
      if (!root.getUuid("generation").toString().equals(r.getString("generation"))
          || !token.equals(r.getString("token"))
          || !r.contains("payload", 10)
          || !r.getCompound("payload").contains("Items", 9)
          || !Set.of("capture", "legacy", "grave", "staging", "native")
              .contains(r.getString("phase"))
          || !r.contains("dimension", 8)
          || !r.contains("death", 4))
        throw new IOException("Unsupported grave record; preserve raw file");
      if (r.getString("phase").equals("capture") && !r.containsUuid("owner"))
        throw new IOException("Capture has no source owner");
      if (Set.of("staging", "native").contains(r.getString("phase"))
          && (!r.contains("drop", 4) || !r.contains("entities", 10)))
        throw new IOException("Release has no native entity receipts");
      if (r.getString("phase").equals("native")
          && !r.getString("nativeProof").matches("[0-9a-f]{64}"))
        throw new IOException("Release has no checked native persistence proof");
    }
  }

  synchronized String generation() {
    if (poisoned) throw new IllegalStateException("Grave IO failed; repair storage and restart");
    return root.getUuid("generation").toString();
  }

  synchronized NbtCompound snapshot() {
    if (poisoned) throw new IllegalStateException("Grave IO failed; repair storage and restart");
    return root.copy();
  }

  synchronized NbtCompound record(String token) {
    if (poisoned) throw new IllegalStateException("Grave IO failed; repair storage and restart");
    var records = root.getCompound("records");
    return records.contains(token, 10) ? records.getCompound(token).copy() : null;
  }

  synchronized void put(NbtCompound r) throws IOException {
    var next = snapshot();
    if (!next.getCompound("records").contains(r.getString("token"))
        && next.getCompound("records").getKeys().size() >= LIMIT) throw new CapacityException();
    next.getCompound("records").put(r.getString("token"), r.copy());
    if (r.getBoolean("legacy")) next.getCompound("legacy").putBoolean(r.getString("token"), true);
    commit(next);
    r.putString("generation", generation());
  }

  synchronized void remove(String token) throws IOException {
    var next = snapshot();
    next.getCompound("records").remove(token);
    commit(next);
  }

  synchronized void commit(NbtCompound next) throws IOException {
    snapshot();
    try {
      next = next.copy();
      if (!next.containsUuid("generation")
          || !next.getUuid("generation").equals(root.getUuid("generation")))
        throw new IOException("Changing grave journal generation is forbidden");
      if (next.containsUuid("generation"))
        for (String key : next.getCompound("records").getKeys()) {
          var r = next.getCompound("records").getCompound(key);
          if (!r.contains("generation"))
            r.putString("generation", next.getUuid("generation").toString());
        }
      validate(next);
      durableDirectories(file.getParent());
      // A durable identity distinguishes a new world from a missing/corrupt WAL.
      // It precedes the first authority commit; failure never permits source debit.
      if (!Files.exists(identity())) {
        var header = new NbtCompound();
        header.putUuid("generation", next.getUuid("generation"));
        Path pendingIdentity = identity().resolveSibling(identity().getFileName() + ".pending");
        NbtIo.writeCompressed(header, pendingIdentity);
        if (!read(pendingIdentity).equals(header))
          throw new IOException("Grave identity readback mismatch");
        force(pendingIdentity);
        Files.move(
            pendingIdentity,
            identity(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
        forceDirectory(file.getParent());
      }
      Path temporary = file.resolveSibling(file.getFileName() + ".pending");
      fault.at(Boundary.WRITE);
      NbtIo.writeCompressed(next, temporary);
      if (!read(temporary).equals(next)) throw new IOException("Grave journal readback mismatch");
      fault.at(Boundary.FILE_FORCE);
      force(temporary);
      fault.at(Boundary.RENAME);
      Files.move(
          temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      fault.at(Boundary.DIRECTORY_FORCE);
      forceDirectory(file.getParent());
      root = next.copy(); // Publish authority only after checked file + directory durability.
    } catch (IOException | RuntimeException ex) {
      poisoned = true; // Rename may have happened: only a fresh disk read may resolve authority.
      throw ex;
    }
  }

  static NbtCompound read(Path path) throws IOException {
    return NbtIo.readCompressed(path, NbtSizeTracker.of(MAX_BYTES));
  }

  static void force(Path path) throws IOException {
    try (var channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
      channel.force(true);
    }
  }

  static void forceDirectory(Path path) throws IOException {
    try (var channel = FileChannel.open(path, StandardOpenOption.READ)) {
      channel.force(true);
    }
  }

  private static void durableDirectories(Path path) throws IOException {
    if (Files.isDirectory(path)) return;
    durableDirectories(path.getParent());
    Files.createDirectory(path);
    forceDirectory(path.getParent());
    forceDirectory(path);
  }
}

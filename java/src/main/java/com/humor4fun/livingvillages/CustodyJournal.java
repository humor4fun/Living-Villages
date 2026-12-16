package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import net.minecraft.nbt.*;

/** Checked, bounded native NBT WAL. Callers must stop on ANY failed commit. */
public final class CustodyJournal {
  public static final int LIMIT = 256;

  interface IOHook {
    void boundary(String name, boolean after) throws IOException;
  }

  private static final IOHook NO_FAULT = (name, after) -> {};
  private final IOHook hook;
  private final Path file;
  private NbtCompound root;
  private boolean failed;

  public CustodyJournal(Path file) throws IOException {
    this(file, NO_FAULT);
  }

  CustodyJournal(Path file, IOHook hook) throws IOException {
    this.file = file;
    this.hook = hook;
    Path marker = file.resolveSibling(file.getFileName() + ".initialized");
    if (!Files.exists(file)) {
      if (Files.exists(marker))
        throw new IOException(
            "Custody WAL missing; restore matching journal and chunks from backup");
      createDirectoriesChecked(file.getParent());
      try (var ch =
          FileChannel.open(marker, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
        ch.force(true);
      }
      forceDirectory(file.getParent());
      var empty = new NbtCompound();
      empty.putInt("version", 1);
      empty.put("operations", new NbtCompound());
      write(file, empty, hook);
    } else if (!Files.exists(marker)) {
      throw new IOException("Custody initialization marker missing; preserve journal for repair");
    }
    root = read(file);
    validate(root);
  }

  static void validate(NbtCompound root) throws IOException {
    if (!root.contains("version", 3)
        || root.getInt("version") != 1
        || !root.contains("operations", 10)
        || root.getCompound("operations").getSize() > LIMIT)
      throw new IOException("Unsupported custody WAL; preserve raw file");
    for (var key : root.getCompound("operations").getKeys()) {
      if (!key.matches("[-\\w:]{1,100}") || !root.getCompound("operations").contains(key, 10))
        throw new IOException("Invalid custody operation; preserve raw file");
      try {
        NativeCustody.require(root.getCompound("operations").getCompound(key));
      } catch (RuntimeException ex) {
        throw new IOException("Unsupported custody record; preserve raw file", ex);
      }
    }
  }

  Path path() {
    return file;
  }

  public NbtCompound get(String id) {
    ensure();
    var all = root.getCompound("operations");
    return all.contains(id) ? all.getCompound(id).copy() : null;
  }

  public java.util.Set<String> ids() {
    ensure();
    return java.util.Set.copyOf(root.getCompound("operations").getKeys());
  }

  public void put(String id, NbtCompound operation) throws IOException {
    ensure();
    try {
      if (!read(file).equals(root))
        throw new IOException("Custody WAL changed outside checked writer; preserve file");
    } catch (IOException | RuntimeException ex) {
      failed = true;
      throw ex;
    }
    var previous = get(id);
    if (previous != null && !previous.equals(operation)) {
      String before = previous.getString("phase"), after = operation.getString("phase");
      boolean allowed =
          switch (before) {
            case "extract" -> java.util.Set.of("owned", "aborted").contains(after);
            case "owned" -> after.equals("admit");
            case "admit" -> java.util.Set.of("owned", "done").contains(after);
            default -> false;
          };
      if (!allowed
          || !previous.getCompound("source").equals(operation.getCompound("source"))
          || !previous.getCompound("destination").equals(operation.getCompound("destination"))
          || !NativeCustody.terminal(operation)
              && !previous.getCompound("payload").equals(operation.getCompound("payload"))
          || previous.getBoolean("returning") && !operation.getBoolean("returning"))
        throw new IOException("Illegal custody transition; preserve committed operation");
    }
    var next = root.copy();
    next.getCompound("operations").put(id, operation.copy());
    validate(next);
    try {
      write(file, next, hook);
      root = next;
    } catch (IOException | RuntimeException ex) {
      failed = true;
      throw ex;
    }
  }

  private void ensure() {
    if (!Files.isRegularFile(file)
        || !Files.isRegularFile(file.resolveSibling(file.getFileName() + ".initialized")))
      failed = true;
    if (failed)
      throw new IllegalStateException("Custody WAL commit uncertain; repair storage and restart");
  }

  public static NbtCompound read(Path file) throws IOException {
    return NbtIo.readCompressed(file, NbtSizeTracker.of(16 * 1024 * 1024));
  }

  static void createDirectoriesChecked(Path directory) throws IOException {
    var missing = new java.util.ArrayList<Path>();
    for (Path at = directory; at != null && !Files.exists(at); at = at.getParent()) missing.add(at);
    Files.createDirectories(directory);
    for (Path at : missing) {
      forceDirectory(at);
      if (at.getParent() != null) forceDirectory(at.getParent());
    }
  }

  static void forceDirectory(Path directory) throws IOException {
    try (var ch = FileChannel.open(directory, StandardOpenOption.READ)) {
      ch.force(true);
    }
  }

  public static void write(Path file, NbtCompound root) throws IOException {
    write(file, root, NO_FAULT);
  }

  private static void write(Path file, NbtCompound root, IOHook hook) throws IOException {
    Path pending = file.resolveSibling(file.getFileName() + ".pending");
    hook.boundary("pending-write", false);
    NbtIo.writeCompressed(root, pending);
    hook.boundary("pending-write", true);
    hook.boundary("pending-read", false);
    read(pending);
    hook.boundary("pending-read", true);
    hook.boundary("file-force", false);
    try (var ch = FileChannel.open(pending, StandardOpenOption.WRITE)) {
      ch.force(true);
    }
    hook.boundary("file-force", true);
    hook.boundary("rename", false);
    Files.move(pending, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    hook.boundary("rename", true);
    hook.boundary("directory-force", false);
    forceDirectory(file.getParent());
    hook.boundary("directory-force", true);
  }
}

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
  private java.util.function.BiConsumer<String,NbtCompound> observer=(id,r)->{};
  void observe(java.util.function.BiConsumer<String,NbtCompound> callback){observer=callback;var sorted=new java.util.ArrayList<>(ids());sorted.sort(java.util.Comparator.comparingLong(id->{try{return id.startsWith("issued:")?Long.parseLong(id.substring(7)):0L;}catch(RuntimeException ex){return 0L;}}));for(String id:sorted)notifyObserver(id,get(id));}
  private void notifyObserver(String id,NbtCompound r){try{observer.accept(id,r.copy());}catch(RuntimeException ignored){}}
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
    if (root.getInt("version") == 1) {
      if (root.contains("next") || root.contains("reservations"))
        throw new IOException("Legacy authority field collision; preserve raw file");
      var migrated = root.copy();
      migrated.putInt("version", 2);
      long next = 1;
      for (String id : root.getCompound("operations").getKeys()) {
        if (!id.matches("issued:[1-9][0-9]*")) continue;
        try {
          long used = Long.parseLong(id.substring(7));
          if (used == Long.MAX_VALUE) throw new IOException("Legacy issuance exhausted; preserve authority");
          next = Math.max(next, used + 1);
        } catch (NumberFormatException ignored) { /* Outside the issuable long namespace. */ }
      }
      migrated.putLong("next", next);
      migrated.put("reservations", new NbtCompound());
      commit(migrated);
    }
  }

  static void validate(NbtCompound root) throws IOException {
    if (!root.contains("version", 3)
        || !java.util.Set.of(1, 2).contains(root.getInt("version"))
        || !root.contains("operations", 10)
        || root.getCompound("operations").getSize() > LIMIT)
      throw new IOException("Unsupported custody WAL; preserve raw file");
    if (root.getInt("version") == 2) {
      if (!root.contains("next", 4) || root.getLong("next") < 1
          || !root.contains("reservations", 10)
          || root.getCompound("reservations").getSize()
              + root.getCompound("operations").getSize() > LIMIT)
        throw new IOException("Invalid custody issuance authority; preserve raw file");
      for (var id : root.getCompound("reservations").getKeys()) {
        if (!id.matches("issued:[1-9][0-9]*") || root.getCompound("operations").contains(id)
            || !root.getCompound("reservations").contains(id, 10)
            || !root.getCompound("reservations").getCompound(id).isEmpty())
          throw new IOException("Invalid custody reservation");
        try {
          if (Long.parseLong(id.substring(7)) >= root.getLong("next"))
            throw new IOException("Unissued custody reservation");
        } catch (NumberFormatException ex) { throw new IOException("Invalid issuance", ex); }
      }
    }
    for (var key : root.getCompound("operations").getKeys()) {
      if (root.getInt("version") == 2 && key.matches("issued:[1-9][0-9]*")) {
        try {
          if (Long.parseLong(key.substring(7)) >= root.getLong("next"))
            throw new IOException("Operation beyond issuance authority; preserve raw file");
        } catch (NumberFormatException ignored) { /* Legacy ID outside long namespace. */ }
      }
      if (!key.matches("[-\\w:]{1,100}") || !root.getCompound("operations").contains(key, 10))
        throw new IOException("Invalid custody operation; preserve raw file");
      try {
        var operation=root.getCompound("operations").getCompound(key);
        NativeCustody.require(operation);
        if(ClerkRecipe.present(operation)&&!operation.getCompound("clerk").getString("id").equals(key))throw new IllegalStateException("Clerk document identity differs from custody operation");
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
    TailorCustodyProtocol.transition(previous, operation);
    boolean bakerStep = BakerCustodyProtocol.transition(previous, operation);
    ClerkRecipe.require(operation);
    if(ClerkRecipe.present(operation)&&!operation.getCompound("clerk").getString("id").equals(id))throw new IOException("Clerk document identity differs from custody operation");
    if(previous!=null&&(ClerkRecipe.present(previous)||ClerkRecipe.present(operation))){
      if(!java.util.Objects.equals(previous.get("clerk"),operation.get("clerk"))
          || !NativeCustody.terminal(operation)&&!java.util.Objects.equals(previous.get("clerkOutput"),operation.get("clerkOutput")))throw new IOException("Clerk document authority changed; preserve custody");
    }
    if (previous == null && (!reserved(id) || !operation.getString("phase").equals("extract")))
      throw new IOException("Unissued or retired custody ID; no debit permitted");
    if(previous==null && operation.getBoolean("sortBaseSkipped"))
      throw new IOException("Initial sorting intent cannot skip an unproven input");
    if (previous != null && operation.getString("phase").equals("extract") && !PantryRecovery.transition(previous,operation))
      throw new IOException("Extraction already issued; never debit twice");
    if (previous != null && !previous.equals(operation)) {
      String before = previous.getString("phase"), after = operation.getString("phase");
      PantryCustody.immutable(previous,operation);
      boolean allowed = PantryRecovery.transition(previous,operation) ||
          switch (before) {
            case "extract" -> java.util.Set.of("owned", "aborted").contains(after);
            case "owned" -> after.equals("admit") || bakerStep;
            case "admit" -> java.util.Set.of("owned", "done").contains(after);
            default -> PantryCustody.settledTransition(previous,operation);
          };
      // Optional Storekeeper inputs are immutable authority, never editable after debit.
      for (String key : new String[] {"sortInput", "sortMerge", "sortBase"})
        if (!java.util.Objects.equals(previous.get(key), operation.get(key)))
          throw new IOException("Native sorting input changed; preserve committed operation");
      if (previous.getBoolean("sortBaseSkipped") && !operation.getBoolean("sortBaseSkipped")
          || operation.getBoolean("sortBaseSkipped")
              && (!operation.getBoolean("returning")
                  || !operation.contains("sortBase", 10)
                  || !previous.getBoolean("sortBaseSkipped") && !before.equals("extract")))
        throw new IOException("Sorting cancellation authority cannot be reversed");
      if (!allowed
          || !previous.getCompound("source").equals(operation.getCompound("source"))
          || !previous.getCompound("destination").equals(operation.getCompound("destination"))
          || !NativeCustody.terminal(operation)
              && !previous.getCompound("payload").equals(operation.getCompound("payload"))
          || previous.getBoolean("returning") && !operation.getBoolean("returning"))
        throw new IOException("Illegal custody transition; preserve committed operation");
    }
    var next = root.copy();
    next.getCompound("reservations").remove(id);
    next.getCompound("operations").put(id, operation.copy());
    commit(next);
    notifyObserver(id,operation);
  }

  public boolean reserved(String id) {
    ensure();
    return root.getCompound("reservations").contains(id);
  }

  /** Checked issuance before settlement JSON publication. Never reuse a retired ID. */
  public String issue() throws IOException {
    ensure();
    if (ids().size() + root.getCompound("reservations").getSize() >= LIMIT)
      throw new IllegalArgumentException("Native active/retained capacity full (256); load original receipt chunks for maintenance, archive finished orders");
    long serial = root.getLong("next");
    if (serial == Long.MAX_VALUE) throw new IOException("Custody issuance exhausted; preserve authority");
    String id = "issued:" + serial;
    // Legacy IDs used an unrestricted namespace; never collide with checked legacy records.
    var next = root.copy();
    while (next.getCompound("operations").contains(id)) {
      if (++serial == Long.MAX_VALUE) throw new IOException("Custody issuance exhausted");
      id = "issued:" + serial;
    }
    next.putLong("next", serial + 1);
    next.getCompound("reservations").put(id, new NbtCompound());
    commit(next);
    return id;
  }

  /** Only after terminal receipt cleanup has been durably proved, or before any debit. */
  void retire(String id) throws IOException {
    ensure();
    var r = get(id);
    if (r != null && !NativeCustody.terminal(r))
      throw new IOException("Cannot retire active custody");
    if(r!=null)notifyObserver(id,r);
    var next = root.copy();
    next.getCompound("operations").remove(id);
    next.getCompound("reservations").remove(id);
    commit(next);
  }

  public java.util.Set<String> reservations() {
    ensure();
    return java.util.Set.copyOf(root.getCompound("reservations").getKeys());
  }

  private void commit(NbtCompound next) throws IOException {
    ensure();
    validate(next);
    try {
      if (!read(file).equals(root))
        throw new IOException("Custody WAL changed outside checked writer; preserve file");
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
    if (!read(pending).equals(root)) throw new IOException("Pending custody WAL readback differs");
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

package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Checked route WAL. Native custody, terrain and camp state have independent durable receipts. */
final class RouteJournal {
  interface Disk {
    List<JsonObject> read() throws IOException;

    void write(JsonObject record) throws IOException;

    default int count() throws IOException {
      return read().size();
    }

    default long nextSequence() throws IOException {
      return read().stream().mapToLong(r -> r.get("sequence").getAsLong()).max().orElse(0) + 1;
    }
  }

  interface Effects {
    boolean physicalCommitted(String token);

    default boolean physicalAborted(String token) {
      return false;
    }

    void terrain(JsonObject record);

    void state(JsonObject record);
  }

  static final class Files implements Disk {
    private final Path directory, marker, index;
    private final CustodyJournal.IOHook hook;
    private final LinkedHashMap<String, JsonObject> expected = new LinkedHashMap<>();
    private JsonObject expectedIndex;
    private boolean loaded, failed;
    private java.util.function.Consumer<JsonObject> observer = record -> {};

    void observe(java.util.function.Consumer<JsonObject> callback) {
      observer = Objects.requireNonNull(callback);
    }

    private void notifyObserver(JsonObject record) {
      try { observer.accept(record.deepCopy()); }
      catch (RuntimeException ignored) { /* Optional reports cannot fail checked custody. */ }
    }


    Files(Path directory) {
      this(directory, (name, after) -> {});
    }

    Files(Path directory, CustodyJournal.IOHook hook) {
      this.hook = hook;
      this.directory = directory;
      marker = directory.resolveSibling(directory.getFileName() + ".initialized");
      index = directory.resolve("index.json");
    }

    Path directory() {
      return directory;
    }

    private void ensure(boolean create) throws IOException {
      if (failed) throw new IOException("Route WAL writer uncertain; repair storage and restart");
      if (loaded) {
        if (!java.nio.file.Files.isRegularFile(marker) || !java.nio.file.Files.isRegularFile(index))
          throw new IOException("Route WAL metadata missing");
        return;
      }
      if (!java.nio.file.Files.exists(marker)) {
        if (java.nio.file.Files.exists(directory))
          try (var contents = java.nio.file.Files.list(directory)) {
            if (contents.findAny().isPresent())
              throw new IOException(
                  "Route WAL initialization marker missing; preserve raw records");
          }
        if (!create) return;
        CustodyJournal.createDirectoriesChecked(directory);
        try (var ch =
            FileChannel.open(marker, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
          ch.force(true);
        }
        CustodyJournal.forceDirectory(marker.getParent());
        var initial = new JsonObject();
        initial.addProperty("version", 1);
        initial.add("ids", new JsonArray());
        atomic(index, initial);
      }
      if (!java.nio.file.Files.isDirectory(directory)
          || java.nio.file.Files.isSymbolicLink(directory))
        throw new IOException("Route WAL directory missing or unsupported");
      expectedIndex = readChecked(index);
      if (expectedIndex.get("version").getAsInt() != 1
          || expectedIndex.getAsJsonArray("ids").size() > 100000)
        throw new IOException("Unsupported route WAL index");
      for (var token : expectedIndex.getAsJsonArray("ids")) {
        String id = token.getAsString();
        UUID.fromString(id);
        var r = readChecked(directory.resolve(id + ".json"));
        validate(r);
        if (!r.get("id").getAsString().equals(id) || expected.putIfAbsent(id, r) != null)
          throw new IOException("Route WAL index identity mismatch");
      }
      try (var paths = java.nio.file.Files.list(directory)) {
        for (var path :
            paths
                .filter(p -> p.getFileName().toString().endsWith(".json") && !p.equals(index))
                .toList())
          if (!expected.containsKey(path.getFileName().toString().replace(".json", "")))
            throw new IOException("Unindexed route intent; preserve raw WAL before repair");
      }
      loaded = true;
    }

    @Override
    public int count() throws IOException {
      ensure(false);
      return expected.size();
    }

    @Override
    public long nextSequence() throws IOException {
      ensure(false);
      return expected.values().stream()
              .mapToLong(r -> r.get("sequence").getAsLong())
              .max()
              .orElse(0)
          + 1;
    }

    public List<JsonObject> read() throws IOException {
      ensure(false);
      var records = new ArrayList<JsonObject>();
      for (var r : expected.values()) records.add(r.deepCopy());
      records.sort(Comparator.comparingLong(r -> r.get("sequence").getAsLong()));
      records.forEach(this::notifyObserver);
      return records;
    }

    public void write(JsonObject record) throws IOException {
      validate(record);
      try {
        ensure(true);
        String id = record.get("id").getAsString();
        var file = directory.resolve(id + ".json");
        if (!readChecked(index).equals(expectedIndex))
          throw new IOException("Route WAL index changed outside checked writer");
        if (expected.containsKey(id)) {
          if (!readChecked(file).equals(expected.get(id)))
            throw new IOException("Route WAL record changed outside checked writer");
        } else if (java.nio.file.Files.exists(file))
          throw new IOException("Unindexed route record exists");
        atomic(file, record);
        if (!expected.containsKey(id)) {
          var next = expectedIndex.deepCopy();
          next.getAsJsonArray("ids").add(id);
          atomic(index, next);
          expectedIndex = next;
        }
        expected.put(id, record.deepCopy());
      } catch (IOException | RuntimeException ex) {
        failed = true;
        throw ex;
      }
      notifyObserver(record);
    }

    private static JsonObject readChecked(Path path) throws IOException {
      if (!java.nio.file.Files.isRegularFile(path)
          || java.nio.file.Files.isSymbolicLink(path)
          || java.nio.file.Files.size(path) > 16 * 1024 * 1024)
        throw new IOException("Route WAL missing, oversized or unsupported");
      var wrapper = JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject();
      var r = wrapper.getAsJsonObject("record");
      if (!hash(r.toString().getBytes(StandardCharsets.UTF_8))
          .equals(wrapper.get("sha256").getAsString()))
        throw new IOException("Route WAL checksum mismatch");
      return r;
    }

    private void atomic(Path path, JsonObject record) throws IOException {
      var wrapper = new JsonObject();
      wrapper.add("record", record.deepCopy());
      wrapper.addProperty("sha256", hash(record.toString().getBytes(StandardCharsets.UTF_8)));
      byte[] bytes = wrapper.toString().getBytes(StandardCharsets.UTF_8);
      if (bytes.length > 16 * 1024 * 1024) throw new IOException("Route WAL byte budget reached");
      var tmp = java.nio.file.Files.createTempFile(path.getParent(), "route-", ".tmp");
      String prefix = path.equals(index) ? "route-index-" : "route-record-";
      try {
        hook.boundary(prefix + "pending-write", false);
        try (var out = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
          var buffer = ByteBuffer.wrap(bytes);
          while (buffer.hasRemaining()) out.write(buffer);
          hook.boundary(prefix + "pending-write", true);
          hook.boundary(prefix + "file-force", false);
          out.force(true);
          hook.boundary(prefix + "file-force", true);
        }
        hook.boundary(prefix + "rename", false);
        java.nio.file.Files.move(
            tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        hook.boundary(prefix + "rename", true);
        hook.boundary(prefix + "directory-force", false);
        CustodyJournal.forceDirectory(path.getParent());
        hook.boundary(prefix + "directory-force", true);
        hook.boundary(prefix + "readback", false);
        if (!Arrays.equals(bytes, java.nio.file.Files.readAllBytes(path)))
          throw new IOException("Route WAL readback mismatch");
        hook.boundary(prefix + "readback", true);
      } finally {
        java.nio.file.Files.deleteIfExists(tmp);
      }
    }
  }

  static String hash(byte[] bytes) {
    try {
      return HexFormat.of()
          .formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (java.security.NoSuchAlgorithmException ex) {
      throw new IllegalStateException(ex);
    }
  }

  static void validate(JsonObject record) {
    if (record.get("version").getAsInt() != 1)
      throw new IllegalArgumentException("Unknown route WAL version");
    UUID.fromString(record.get("id").getAsString());
    if (!Set.of("prepared", "committed", "aborted").contains(record.get("phase").getAsString()))
      throw new IllegalArgumentException("Unknown route WAL phase");
    record.getAsJsonArray("edits");
    record.getAsJsonArray("patches");
  }

  static JsonObject prepare(Disk disk, JsonArray edits, JsonObject before, JsonObject after)
      throws IOException {
    return prepare(disk, edits, before, after, "");
  }

  static JsonObject prepare(
      Disk disk, JsonArray edits, JsonObject before, JsonObject after, String order)
      throws IOException {
    var record = new JsonObject();
    record.addProperty("version", 1);
    record.addProperty("id", UUID.randomUUID().toString());
    record.addProperty("phase", "prepared");
    record.addProperty("order", order);
    record.add("edits", edits.deepCopy());
    var patches = new JsonArray();
    diff(new JsonArray(), before, after, patches);
    record.add("patches", patches);
    if (disk.count() >= 100000)
      throw new IOException("Route WAL history budget reached; preserve records for review");
    record.addProperty("sequence", disk.nextSequence());
    disk.write(record);
    return record;
  }

  static void commit(Disk disk, JsonObject record, Runnable physicalCommit) throws IOException {
    // Physical adapter must durably prepare its own complete native inventory intent under this ID.
    physicalCommit.run();
    var committed = record.deepCopy();
    committed.addProperty("phase", "committed");
    disk.write(committed);
    record.addProperty("phase", "committed");
  }

  static boolean recover(Disk disk, JsonObject record, Effects effects) throws IOException {
    validate(record);
    if (record.get("phase").getAsString().equals("aborted")) return false;
    // A physical WAL may have committed just before the route phase write failed.
    if (!effects.physicalCommitted(record.get("id").getAsString())) {
      if (record.get("phase").getAsString().equals("committed"))
        throw new IOException("Committed route lost native custody proof; restore coherent backup");
      if (effects.physicalAborted(record.get("id").getAsString())) {
        var aborted = record.deepCopy();
        aborted.addProperty("phase", "aborted");
        disk.write(aborted);
        record.addProperty("phase", "aborted");
      }
      return false;
    }
    if (!record.get("phase").getAsString().equals("committed")) {
      var committed = record.deepCopy();
      committed.addProperty("phase", "committed");
      disk.write(committed);
      record.addProperty("phase", "committed");
    }
    effects.terrain(record);
    effects.state(record);
    return true;
  }

  static void diff(JsonArray path, JsonElement before, JsonElement after, JsonArray patches) {
    if (Objects.equals(before, after)) return;
    if (before != null && after != null && before.isJsonObject() && after.isJsonObject()) {
      var keys = new LinkedHashSet<>(before.getAsJsonObject().keySet());
      keys.addAll(after.getAsJsonObject().keySet());
      for (String key : keys) {
        var child = path.deepCopy();
        child.add(key);
        diff(child, before.getAsJsonObject().get(key), after.getAsJsonObject().get(key), patches);
      }
    } else {
      var p = new JsonObject();
      p.add("path", path.deepCopy());
      p.add("before", before == null ? JsonNull.INSTANCE : before.deepCopy());
      p.add("after", after == null ? JsonNull.INSTANCE : after.deepCopy());
      patches.add(p);
    }
  }

  static void apply(JsonObject root, JsonArray patches) {
    // Validate the complete batch before publishing any field, including roster/credit updates.
    for (var e : patches) {
      var p = e.getAsJsonObject();
      var path = p.getAsJsonArray("path");
      var owner = parent(root, path);
      var actual = owner.get(path.get(path.size() - 1).getAsString());
      var expected = p.get("before");
      var after = p.get("after");
      if (!Objects.equals(actual == null ? JsonNull.INSTANCE : actual, expected)
          && !Objects.equals(actual == null ? JsonNull.INSTANCE : actual, after))
        throw new IllegalArgumentException(
            "Route state changed independently; preserve journal and inspect");
    }
    for (var e : patches) {
      var p = e.getAsJsonObject();
      var path = p.getAsJsonArray("path");
      var owner = parent(root, path);
      var key = path.get(path.size() - 1).getAsString();
      if (p.get("after").isJsonNull()) owner.remove(key);
      else owner.add(key, p.get("after").deepCopy());
    }
  }

  private static JsonObject parent(JsonObject root, JsonArray path) {
    var owner = root;
    for (int n = 0; n < path.size() - 1; n++)
      owner = owner.getAsJsonObject(path.get(n).getAsString());
    return owner;
  }
}

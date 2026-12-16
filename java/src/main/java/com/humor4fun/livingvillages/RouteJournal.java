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
  }

  interface Effects {
    boolean physicalCommitted(String token);

    void terrain(JsonObject record);

    void state(JsonObject record);
  }

  static final class Files implements Disk {
    private final Path directory;

    Files(Path directory) {
      this.directory = directory;
    }

    public List<JsonObject> read() throws IOException {
      if (!java.nio.file.Files.exists(directory)) return List.of();
      var records = new ArrayList<JsonObject>();
      try (var paths = java.nio.file.Files.list(directory)) {
        for (var p :
            paths.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList()) {
          var wrapper = JsonParser.parseString(java.nio.file.Files.readString(p)).getAsJsonObject();
          var r = wrapper.getAsJsonObject("record");
          if (!hash(r.toString().getBytes(StandardCharsets.UTF_8))
              .equals(wrapper.get("sha256").getAsString()))
            throw new IOException("Route WAL checksum mismatch");
          validate(r);
          records.add(r);
        }
      }
      records.sort(Comparator.comparingLong(r -> r.get("sequence").getAsLong()));
      return records;
    }

    public void write(JsonObject record) throws IOException {
      validate(record);
      var missing = new ArrayList<Path>();
      for (var p = directory; !java.nio.file.Files.exists(p); p = p.getParent()) missing.add(p);
      Collections.reverse(missing);
      for (var p : missing) {
        java.nio.file.Files.createDirectory(p);
        try (var parent = FileChannel.open(p.getParent(), StandardOpenOption.READ)) {
          parent.force(true);
        }
      }
      if (java.nio.file.Files.isSymbolicLink(directory))
        throw new IOException("Route WAL directory is a symlink");
      var path = directory.resolve(record.get("id").getAsString() + ".json");
      var wrapper = new JsonObject();
      wrapper.add("record", record.deepCopy());
      wrapper.addProperty("sha256", hash(record.toString().getBytes(StandardCharsets.UTF_8)));
      byte[] bytes = wrapper.toString().getBytes(StandardCharsets.UTF_8);
      if (bytes.length > 16 * 1024 * 1024)
        throw new IOException("Route WAL record exceeds byte budget");
      var tmp = java.nio.file.Files.createTempFile(directory, "route-", ".tmp");
      try {
        try (var out = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
          var buffer = ByteBuffer.wrap(bytes);
          while (buffer.hasRemaining()) out.write(buffer);
          out.force(true);
        }
        java.nio.file.Files.move(
            tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        try (var dir = FileChannel.open(directory, StandardOpenOption.READ)) {
          dir.force(true);
        }
        if (!Arrays.equals(bytes, java.nio.file.Files.readAllBytes(path)))
          throw new IOException("Route WAL readback mismatch");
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
    if (!Set.of("prepared", "committed").contains(record.get("phase").getAsString()))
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
    var history = disk.read();
    if (history.size() >= 100000)
      throw new IOException("Route WAL history budget reached; preserve records for review");
    record.addProperty(
        "sequence",
        history.stream().mapToLong(r -> r.get("sequence").getAsLong()).max().orElse(0) + 1);
    disk.write(record);
    return record;
  }

  static void commit(Disk disk, JsonObject record, Runnable physicalCommit) throws IOException {
    // Physical adapter must durably prepare its own complete native inventory intent under this ID.
    physicalCommit.run();
    record.addProperty("phase", "committed");
    disk.write(record);
  }

  static boolean recover(Disk disk, JsonObject record, Effects effects) throws IOException {
    validate(record);
    // A physical WAL may have committed just before the route phase write failed.
    if (!effects.physicalCommitted(record.get("id").getAsString())) return false;
    if (!record.get("phase").getAsString().equals("committed")) {
      record.addProperty("phase", "committed");
      disk.write(record);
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

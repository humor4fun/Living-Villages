package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;

/** One checked issued operation per route UUID file; physical receipt keys remain route UUIDs. */
final class RouteCustodyIdentity {
  record Entry(String operation, NbtCompound record, boolean legacy) {}

  static void filename(Path file, String route) throws IOException {
    UUID.fromString(route);
    if (!file.getFileName().toString().equals(route + ".nbt"))
      throw new IOException("Route UUID does not match native journal filename");
  }

  static Entry lookup(Path file, String route) throws IOException {
    filename(file, route);
    if (!Files.isRegularFile(file)
        || !Files.isRegularFile(file.resolveSibling(file.getFileName() + ".initialized")))
      throw new IOException("Route native WAL/marker missing; restore coherent backup");
    var root = CustodyJournal.read(file);
    CustodyJournal.validate(root);
    var operations = root.getCompound("operations");
    // Old UUID operations have no issuance mapping. Inspect them without constructing/migrating
    // a generic journal. Only explicit terminal outcomes may authorize route state recovery.
    if (operations.getSize() == 1 && operations.contains(route)) {
      if (operations.getCompound(route).getCompound("source").contains("route")
          || root.getInt("version") == 2 && root.getLong("next") != 1
          || root.contains("reservations") && !root.getCompound("reservations").isEmpty())
        throw new IOException("Mixed legacy route authority; preserve raw WAL");
      return new Entry(route, operations.getCompound(route).copy(), true);
    }
    if (root.getInt("version") != 2 || root.getLong("next") != 2)
      throw new IOException("Missing or retired route issuance authority; preserve raw WAL");
    var reservations = root.getCompound("reservations");
    if (operations.isEmpty() && reservations.getSize() == 1 && reservations.contains("issued:1"))
      return null; // Checked reservation, no extract record: no native debit ever began.
    if (operations.getSize() != 1 || !operations.contains("issued:1") || !reservations.isEmpty())
      throw new IOException("Ambiguous route operation identity; preserve raw WAL");
    var record = operations.getCompound("issued:1");
    var source = record.getCompound("source");
    if (!source.containsUuid("route") || !source.getUuid("route").toString().equals(route))
      throw new IOException("Checked route/issued-operation binding mismatch; preserve raw WAL");
    return new Entry("issued:1", record.copy(), false);
  }

  static void recoverable(Entry entry) throws IOException {
    if (entry != null && entry.legacy() && !NativeCustody.terminal(entry.record()))
      throw new IOException("Legacy active route custody is read-only; restore coherent backup");
  }

  static String begin(
      CustodyJournal journal, String route, NbtCompound intent, NativeCustody.Adapter adapter)
      throws IOException {
    filename(journal.path(), route);
    var root = CustodyJournal.read(journal.path());
    CustodyJournal.validate(root);
    // Never reissue into a reserved, used, retired or legacy file, even from stale route JSON.
    if (root.getInt("version") != 2 || root.getLong("next") != 1
        || !root.getCompound("operations").isEmpty()
        || !root.getCompound("reservations").isEmpty())
      throw new IOException("Route issuance already exists or retired; recover original identity");
    NativeCustody.require(intent);
    if (intent.getCompound("source").contains("route"))
      throw new IOException("Route intent already bound; preserve original identity");
    var bound = intent.copy();
    bound.getCompound("source").putUuid("route", UUID.fromString(route));
    var operation = journal.issue();
    // The immutable source address binds route UUID to issued ID in the checked extract write,
    // before debit. A crash between issue and begin leaves only an unused checked reservation.
    NativeCustody.begin(operation, bound, journal::put, adapter);
    return operation;
  }

  private RouteCustodyIdentity() {}
}

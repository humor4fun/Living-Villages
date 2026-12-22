package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Convoy-private authority. Checked source proofs outlive the original physical participant. */
final class CaravanJournal {
  private final Path file;
  private NbtCompound root;
  private boolean failed;

  CaravanJournal(Path file, NbtCompound initial) throws IOException {
    this.file = file;
    Path marker = file.resolveSibling(file.getFileName() + ".initialized");
    if (!Files.exists(file)) {
      if (initial == null || Files.exists(marker))
        throw new IOException(
            "Convoy authority missing; restore original WAL, never recreate cargo");
      CustodyJournal.createDirectoriesChecked(file.getParent());
      CustodyFile.write(marker, new byte[] {1}, CustodyFile.NONE);
      commitInitial(initial);
    } else if (!Files.isRegularFile(marker)) {
      throw new IOException("Convoy authority marker missing; preserve original files");
    }
    root = FactionCustody.decode(Files.readAllBytes(file));
    validate(root);
  }

  private void commitInitial(NbtCompound initial) throws IOException {
    validate(initial);
    CustodyFile.write(file, FactionCustody.encode(initial), CustodyFile.NONE);
    // The file uses uncompressed NBT, as does FactionCustody. Read through the same codec.
  }

  static void validate(NbtCompound r) throws IOException {
    if (r.getInt("version") != 1
        || !r.containsUuid("id")
        || !r.contains("manifest", 10)
        || !r.contains("operations", 10)
        || r.getCompound("operations").getSize() > 512)
      throw new IOException("Unsupported convoy WAL; preserve all raw native data");
    var m = r.getCompound("manifest");
    CaravanEconomy.validateIssuance(m, r.getUuid("id"));
    if (!Set.of("forming", "travelling", "delivering", "wreck", "delivered", "lost")
            .contains(m.getString("phase"))
        || !Set.of("", "delivery", "recovery").contains(m.getString("owner"))
        || m.getInt("chests") < 1
        || m.getInt("chests") > 5
        || m.getInt("cursor") < 0
        || m.getList("members", 10).size() != 10
        || m.getLongArray("points").length < 1
        || m.getLongArray("points").length > 32768)
      throw new IOException("Invalid convoy manifest; retain native actors/cargo");
    for (String id : r.getCompound("operations").getKeys()) {
      var op = r.getCompound("operations").getCompound(id);
      if (!id.matches("[a-z0-9-]{1,80}")
          || !Set.of("extract", "owned", "admit", "done", "aborted").contains(op.getString("phase"))
          || !op.contains("source", 10)
          || !op.contains("destination", 10)
          || !op.contains("payload", 10))
        throw new IOException("Invalid convoy physical operation");
      if (op.getCompound("source").getString("kind").equals("production")) {
        var declaration = m.getCompound("issuance").copy();
        int slot = op.getCompound("source").getInt("slot");
        declaration.putString("kind", "production"); declaration.putInt("slot", slot);
        if (m.getCompound("issuance").getInt("version") != 1 || slot < 0 || slot >= m.getInt("chests") * 27
            || !id.equals("load-" + slot)
            || !declaration.equals(op.getCompound("source"))
            || !CaravanCustody.hash(declaration).equals(op.getCompound("sourceProof").getString("sha256")))
          throw new IOException("Initial production ownership differs from immutable declaration");
      }
      if (op.getString("phase").equals("done")
          && (!op.contains("creditProof", 10)
              || !op.getCompound("creditProof")
                  .getCompound("address")
                  .equals(op.getCompound("admission"))
              || !op.getCompound("creditProof").contains("sha256", 8)))
        throw new IOException("Completed convoy output lacks original checked physical proof");
      if (Set.of("owned", "admit", "done").contains(op.getString("phase"))
          && (!op.contains("sourceProof", 10)
              || !op.getCompound("sourceProof")
                  .getCompound("address")
                  .equals(op.getCompound("source"))
              || !op.getCompound("sourceProof").contains("sha256", 8)))
        throw new IOException("Convoy operation lacks checked original physical provenance");
    }
  }

  synchronized NbtCompound read() throws IOException {
    if (failed
        || !Files.isRegularFile(file)
        || !Files.isRegularFile(file.resolveSibling(file.getFileName() + ".initialized")))
      throw new IOException("Convoy IO uncertain; repair storage and restart");
    return root.copy();
  }

  synchronized void write(NbtCompound next) throws IOException {
    read();
    try {
      if (!FactionCustody.decode(Files.readAllBytes(file)).equals(root))
        throw new IOException("Convoy authority externally changed; preserve raw files");
      validate(next);
      if (!next.getUuid("id").equals(root.getUuid("id")))
        throw new IOException("Convoy identity changed");
      if (!Objects.equals(root.getCompound("manifest").get("issuance"),
          next.getCompound("manifest").get("issuance")))
        throw new IOException("Original production declaration changed");
      var before = root.getCompound("manifest").getString("owner");
      var after = next.getCompound("manifest").getString("owner");
      if (!before.isEmpty() && !before.equals(after))
        throw new IOException("Cargo terminal owner changed");
      for (String key : root.getCompound("operations").getKeys()) {
        var old = root.getCompound("operations").getCompound(key);
        var op = next.getCompound("operations").getCompound(key);
        if (!old.equals(op)) {
          String a = old.getString("phase"), b = op.getString("phase");
          boolean allowed =
              switch (a) {
                case "extract" -> Set.of("owned", "aborted").contains(b);
                case "owned" -> b.equals("admit");
                case "admit" -> Set.of("owned", "done").contains(b);
                default -> false;
              };
          if (!allowed
              || !old.getCompound("source").equals(op.getCompound("source"))
              || !old.getCompound("destination").equals(op.getCompound("destination"))
              || !old.getCompound("payload").equals(op.getCompound("payload")))
            throw new IOException("Illegal physical convoy transition");
        }
      }
      CustodyFile.write(file, FactionCustody.encode(next), CustodyFile.NONE);
      root = next.copy();
    } catch (IOException | RuntimeException ex) {
      failed = true;
      throw ex;
    }
  }

  static CaravanJournal open(Path file, NbtCompound initial) throws IOException {
    return new CaravanJournal(file, initial);
  }
}

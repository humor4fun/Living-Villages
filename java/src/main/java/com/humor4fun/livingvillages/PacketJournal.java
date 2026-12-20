package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;

/** Packet WAL only. PersistentState.save catches IOExceptions, so it is not a commit barrier. */
final class PacketJournal {
  private static final Map<ServerWorld,Long> reportNext=new WeakHashMap<>();
  private static final Set<ServerWorld> loaded = Collections.newSetFromMap(new WeakHashMap<>());
  private static final Set<ServerWorld> failed = Collections.newSetFromMap(new WeakHashMap<>());

  static Path path(ServerWorld w) {
    var id = w.getRegistryKey().getValue();
    return w.getServer()
        .getSavePath(WorldSavePath.ROOT)
        .resolve("living_villages/packets")
        .resolve(id.getNamespace())
        .resolve(id.getPath() + ".nbt");
  }

  static void load(ServerWorld w) {
    if (failed.contains(w))
      throw new IllegalStateException(
          "Packet journal commit failed; restart after repairing storage");
    if (loaded.contains(w)) return;
    var state = SettlementState.get(w);
    var file = path(w);
    try {
      if (Files.exists(file)) {
        var root = read(file);
        if (root.getInt("version") != 1 || !(root.get("packets") instanceof NbtList list))
          throw new IOException("Unknown packet WAL; preserve file");
        if (state.unsupportedPacketRegistry()) throw new IOException("Unsupported legacy registry");
        state.pumpPackets = list.copy();reportNext.put(w,root.contains("clerkNext")?root.getLong("clerkNext"):1L);
        state.markDirty();
      } else {
        if (state.unsupportedPacketRegistry()) throw new IOException("Unsupported legacy registry");
        validate(w);
        write(file, snapshot(state.pumpPackets));
      }
      loaded.add(w);for(var raw:state.pumpPackets)ClerkSources.packet(w,(NbtCompound)raw,DurablePumpPackets.v2((NbtCompound)raw)?"pending":"unknown");
    } catch (IOException ex) {
      failed.add(w);
      throw new IllegalStateException("Packet journal IO failure; custody paused", ex);
    }
  }

  static NbtCompound snapshot(NbtList packets) {
    var root = new NbtCompound();
    root.putInt("version", 1);
    root.put("packets", packets.copy());
    return root;
  }

  static NbtCompound read(Path file) throws IOException {
    return NbtIo.readCompressed(file, NbtSizeTracker.of(16 * 1024 * 1024));
  }

  static void write(Path file, NbtCompound root) throws IOException {
    Files.createDirectories(file.getParent());
    var tmp = file.resolveSibling(file.getFileName() + ".pending");
    NbtIo.writeCompressed(root, tmp);
    read(tmp); // Reject a snapshot exceeding the bounded restart reader before committing.
    try (var channel = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
      channel.force(true);
    }
    // No non-atomic fallback: retain the previous WAL if the filesystem cannot commit safely.
    Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    try (var directory = FileChannel.open(file.getParent(), StandardOpenOption.READ)) {
      directory.force(true);
    }
  }

  private static void validate(ServerWorld w) {
    for (var record : SettlementState.get(w).pumpPackets) PumpPackets.requireRecord(w, record);
  }

  static void checkpoint(ServerWorld w) {
    load(w);
    validate(w); // Unsupported raw data is never rewritten, even by an unrelated packet.
    try {
      var state=SettlementState.get(w);long serial=reportNext.getOrDefault(w,1L);for(var raw:state.pumpPackets){var r=(NbtCompound)raw;if(!r.contains("clerkOrdinal")&&serial>0&&serial<9_007_199_254_740_990L)r.putLong("clerkOrdinal",serial++);}var image=snapshot(state.pumpPackets);image.putLong("clerkNext",serial);
      write(path(w), image);reportNext.put(w,serial);
    } catch (IOException | RuntimeException ex) {
      failed.add(w);
      throw new IllegalStateException("Packet journal commit failed; no handoff replay", ex);
    }
    for(var raw:SettlementState.get(w).pumpPackets)ClerkSources.packet(w,(NbtCompound)raw,DurablePumpPackets.v2((NbtCompound)raw)?"pending":"unknown");
    SettlementState.get(w).markDirty();
  }

  private PacketJournal() {}
}

package com.humor4fun.livingvillages;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.storage.ChunkCompressionFormat;

/** Read persisted bytes, never a pending StorageIoWorker cache or a save return value. */
final class GraveDisk {
  @FunctionalInterface
  interface BeforeForce {
    void check(Path file) throws IOException;
  }

  static final ThreadLocal<BeforeForce> BEFORE_FORCE = ThreadLocal.withInitial(() -> file -> {});

  private static void force(Path file) throws IOException {
    BEFORE_FORCE.get().check(file);
    GraveJournal.force(file);
  }

  static Path dimension(ServerWorld w) {
    return DimensionType.getSaveDirectory(
        w.getRegistryKey(), w.getServer().getSavePath(WorldSavePath.ROOT));
  }

  static NbtCompound player(ServerWorld w, java.util.UUID owner) throws IOException {
    Path file = w.getServer().getSavePath(WorldSavePath.PLAYERDATA).resolve(owner + ".dat");
    if (!Files.exists(file)) return new NbtCompound();
    force(file);
    forceParents(file.getParent(), w.getServer().getSavePath(WorldSavePath.ROOT));
    return GraveJournal.read(file);
  }

  static NbtCompound chunk(ServerWorld w, ChunkPos pos, boolean entities) throws IOException {
    var directory = dimension(w).resolve(entities ? "entities" : "region");
    var result = region(directory, pos);
    if (Files.isDirectory(directory))
      forceParents(directory, w.getServer().getSavePath(WorldSavePath.ROOT));
    return result;
  }

  // Native region framing only; native compression and registry-aware item codecs
  // handle the contents. Read-only: never open a second RegionFile writer/cache.
  static NbtCompound region(Path directory, ChunkPos pos) throws IOException {
    Path file = directory.resolve("r." + (pos.x >> 5) + "." + (pos.z >> 5) + ".mca");
    if (!Files.exists(file)) return new NbtCompound();
    force(file);
    GraveJournal.forceDirectory(directory);
    try (var channel = FileChannel.open(file, StandardOpenOption.READ)) {
      ByteBuffer location = ByteBuffer.allocate(4);
      read(channel, location, 4L * ((pos.x & 31) + (pos.z & 31) * 32));
      int entry = location.getInt(0), offset = entry >>> 8, sectors = entry & 255;
      if (entry == 0) return new NbtCompound();
      if (offset < 2 || sectors == 0) throw new IOException("Invalid native region sector");
      ByteBuffer header = ByteBuffer.allocate(5);
      read(channel, header, (long) offset * 4096);
      int length = header.getInt(0), compression = header.get(4) & 255;
      if (length < 1 || length > (long) sectors * 4096 - 4)
        throw new IOException("Invalid native region length");
      var format = ChunkCompressionFormat.get(compression & 127);
      if (format == null || (compression & 127) == 127)
        throw new IOException("Unsupported native compression; retain custody");
      InputStream input;
      if ((compression & 128) != 0) {
        Path external = directory.resolve("c." + pos.x + "." + pos.z + ".mcc");
        force(external);
        GraveJournal.forceDirectory(directory);
        input = Files.newInputStream(external);
      } else {
        ByteBuffer bytes = ByteBuffer.allocate(length - 1);
        read(channel, bytes, (long) offset * 4096 + 5);
        input = new ByteArrayInputStream(bytes.array());
      }
      try (var data = new DataInputStream(format.wrap(input))) {
        return NbtIo.readCompound(data, NbtSizeTracker.of(GraveJournal.MAX_BYTES));
      }
    }
  }

  private static void forceParents(Path directory, Path root) throws IOException {
    while (directory != null && directory.startsWith(root)) {
      GraveJournal.forceDirectory(directory);
      if (directory.equals(root)) break;
      directory = directory.getParent();
    }
  }

  private static void read(FileChannel channel, ByteBuffer value, long offset) throws IOException {
    while (value.hasRemaining()) {
      int n = channel.read(value, offset + value.position());
      if (n <= 0) throw new EOFException("Incomplete persisted region record");
    }
  }
}

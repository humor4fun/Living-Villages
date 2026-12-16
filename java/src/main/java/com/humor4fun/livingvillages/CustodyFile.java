package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.Arrays;

/**
 * Checked write-ahead bytes. No PersistentState.save or successful unchecked world-save shortcut.
 */
final class CustodyFile {
  interface Fault {
    void at(String boundary) throws IOException;
  }

  static final Fault NONE = boundary -> {};

  static void write(Path file, byte[] bytes, Fault fault) throws IOException {
    Files.createDirectories(file.getParent());
    var pending = file.resolveSibling(file.getFileName() + ".pending");
    fault.at("before-write");
    try (var channel =
        FileChannel.open(
            pending,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE)) {
      var buffer = ByteBuffer.wrap(bytes);
      while (buffer.hasRemaining()) channel.write(buffer);
      fault.at("before-file-force");
      channel.force(true);
    }
    if (!Arrays.equals(bytes, Files.readAllBytes(pending)))
      throw new IOException("WAL readback mismatch");
    fault.at("before-rename");
    Files.move(pending, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    fault.at("before-directory-force");
    try (var directory = FileChannel.open(file.getParent(), StandardOpenOption.READ)) {
      directory.force(true);
    }
    if (!Arrays.equals(bytes, Files.readAllBytes(file)))
      throw new IOException("Committed WAL readback mismatch");
    fault.at("after-commit");
  }

  private CustodyFile() {}
}

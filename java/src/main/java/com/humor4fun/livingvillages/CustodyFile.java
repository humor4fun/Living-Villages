package com.humor4fun.livingvillages;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinNT;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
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
    forceDirectory(file.getParent());
    if (!Arrays.equals(bytes, Files.readAllBytes(file)))
      throw new IOException("Committed WAL readback mismatch");
    fault.at("after-commit");
  }

  static void forceDirectory(Path directory) throws IOException {
    if (java.io.File.separatorChar == '\\' && directory.getFileSystem() == FileSystems.getDefault()) {
      // Windows NIO opens ordinary files only. A directory handle requires backup semantics,
      // and FlushFileBuffers requires write access even when the file was already forced.
      if (!Files.readAttributes(directory, BasicFileAttributes.class).isDirectory())
        throw new NotDirectoryException(directory.toString());
      try {
        WindowsDirectory.flush(directory);
      } catch (LinkageError error) {
        throw new IOException("Windows directory flush unavailable for " + directory, error);
      }
      return;
    }
    try (var channel = FileChannel.open(directory, StandardOpenOption.READ)) {
      channel.force(true);
    }
  }

  // Load Minecraft's JNA bindings only for the Windows filesystem.
  private static final class WindowsDirectory {
    static void flush(Path directory) throws IOException {
      var kernel = Kernel32.INSTANCE;
      var handle = kernel.CreateFile(
          directory.toAbsolutePath().toString(),
          WinNT.GENERIC_WRITE,
          WinNT.FILE_SHARE_READ | WinNT.FILE_SHARE_WRITE | WinNT.FILE_SHARE_DELETE,
          null,
          WinNT.OPEN_EXISTING,
          WinNT.FILE_FLAG_BACKUP_SEMANTICS,
          null);
      if (WinBase.INVALID_HANDLE_VALUE.equals(handle))
        throw failure("CreateFile", directory, kernel.GetLastError());
      try (java.io.Closeable close = () -> {
        if (!kernel.CloseHandle(handle))
          throw failure("CloseHandle", directory, kernel.GetLastError());
      }) {
        if (!kernel.FlushFileBuffers(handle))
          throw failure("FlushFileBuffers", directory, kernel.GetLastError());
      }
    }

    private static IOException failure(String operation, Path directory, int code) {
      return new IOException(operation + " failed for " + directory + " (Win32 error " + code + ")");
    }
  }

  private CustodyFile() {}
}

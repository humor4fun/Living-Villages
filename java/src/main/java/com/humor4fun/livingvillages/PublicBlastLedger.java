package com.humor4fun.livingvillages;

import java.io.*;
import java.nio.file.*;
import java.util.UUID;
import net.minecraft.nbt.*;

/** Monotone expenditure independent of cached settlement saves and payment state patches. */
final class PublicBlastLedger {
  private final Path file, marker;
  private NbtCompound expected;
  private boolean failed;
  private NbtCompound attempted;
  PublicBlastLedger(Path file, boolean create) throws IOException {
    this.file = file;
    marker = file.resolveSibling(file.getFileName() + ".initialized");
    if (!Files.exists(marker)) {
      if (!create || Files.exists(file)) throw new IOException("Blast ledger authority missing");
      CustodyJournal.createDirectoriesChecked(file.getParent());
      expected = new NbtCompound();
      expected.putInt("version", 1);
      expected.put("spent", new NbtCompound());
      write(expected, CustodyFile.NONE);
      CustodyFile.write(marker, new byte[] {1}, CustodyFile.NONE);
    }
    if (!Files.isRegularFile(file) || Files.isSymbolicLink(file)
        || !Files.isRegularFile(marker) || Files.isSymbolicLink(marker))
      throw new IOException("Blast ledger missing or unsupported; preserve original files");
    expected = NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes());
    if (expected.getInt("version") != 1 || !expected.contains("spent", 10))
      throw new IOException("Unsupported blast ledger");
    if(expected.contains("decisions")&&!expected.contains("decisions",10))throw new IOException("Invalid blast receipt map");
    if(expected.contains("queueAuthority")&&!expected.containsUuid("queueAuthority"))throw new IOException("Invalid blast companion identity");
    var decisions=expected.getCompound("decisions");
    for(var key:decisions.getKeys())try {
      if(!decisions.contains(key,8)||expected.getCompound("spent").getLong(key)<1)throw new IllegalArgumentException();
      UUID.fromString(decisions.getString(key));
    }catch(IllegalArgumentException ex){throw new IOException("Invalid blast decision receipt",ex);}
    var spent = expected.getCompound("spent");
    if (spent.getSize() > 8192) throw new IOException("Blast ledger capacity exceeded");
    for (var key : spent.getKeys())
      if (!spent.contains(key,4) || spent.getLong(key) < 0 || spent.getLong(key) > PublicSpaceRules.MAX)
        throw new IOException("Invalid native blast expenditure; preserve original file");
  }
  long spent(String id) throws IOException {
    check();
    return expected.getCompound("spent").getLong(id);
  }
  private void check() throws IOException {
    if (failed || !Files.isRegularFile(marker)
        || !NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()).equals(expected))
      throw new IOException("Blast ledger changed; preserve files and restart after repair");
  }
  void spend(String id, long maximum, CustodyFile.Fault fault) throws IOException {
    spend(id,maximum,UUID.randomUUID().toString(),fault);
  }

  /** Idempotent debit for a retained native blast decision. Never accepts an unrelated image. */
  boolean settle(String id, long maximum, String token, CustodyFile.Fault fault) throws IOException {
    proveAuthority();
    if (expected.getCompound("decisions").getString(id).equals(token)) return true;
    if (expected.getCompound("spent").getLong(id)>=maximum) return false;
    spend(id,maximum,token,fault);
    return true;
  }

  private void proveAuthority() throws IOException {
    var actual=NbtIo.readCompressed(file,NbtSizeTracker.ofUnlimitedBytes());
    if (!Files.isRegularFile(marker) || !(actual.equals(expected) || attempted!=null&&actual.equals(attempted)))
      throw new IOException("Blast ledger changed; restore the original expenditure authority");
    write(actual,CustodyFile.NONE);
    expected=actual;attempted=null;failed=false;check();
  }

  UUID queueAuthority() throws IOException {
    proveAuthority();
    return expected.containsUuid("queueAuthority")?expected.getUuid("queueAuthority"):null;
  }

  void bindQueue(UUID authority) throws IOException {
    proveAuthority();
    if (expected.contains("queueAuthority")) {
      if (!expected.containsUuid("queueAuthority")||!expected.getUuid("queueAuthority").equals(authority))
        throw new IOException("Pending blast companion identity mismatch; preserve both native files");
      return;
    }
    var next=expected.copy();next.putUuid("queueAuthority",authority);attempted=next;
    try{write(next,CustodyFile.NONE);expected=next;attempted=null;}
    catch(IOException|RuntimeException ex){failed=true;throw ex;}
  }

  private void spend(String id, long maximum, String token, CustodyFile.Fault fault) throws IOException {
    check();
    if (!expected.getCompound("spent").contains(id) && expected.getCompound("spent").getSize() >= 8192)
      throw new IOException("Blast ledger capacity reached");
    long old = expected.getCompound("spent").getLong(id);
    if (old < 0 || old >= maximum || maximum > PublicSpaceRules.MAX)
      throw new IOException("Blast budget exhausted or invalid");
    var next = expected.copy();
    next.getCompound("spent").putLong(id, old + 1);
    var decisions=next.getCompound("decisions").copy(); decisions.putString(id,token);
    next.put("decisions",decisions); attempted=next;

    try {
      write(next, fault);
      expected = next; attempted=null;
    } catch (IOException | RuntimeException ex) {
      failed = true; // An uncertain fsync never refunds in memory or permits another spend.
      throw ex;
    }
  }
  private void write(NbtCompound next, CustodyFile.Fault fault) throws IOException {
    var bytes = new ByteArrayOutputStream();
    NbtIo.writeCompressed(next, bytes);
    CustodyFile.write(file, bytes.toByteArray(), fault);
  }
}

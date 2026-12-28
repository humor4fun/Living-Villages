package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import org.junit.jupiter.api.Test;

class MoatJournalTest {
  @Test void checkedIssuanceSurvivesNewWriterAndNeverReusesRetiredIds(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)throws Exception{
    var first=new NativeMoats.State(dir);
    assertEquals("moat:1",first.issue());
    assertEquals("moat:2",new NativeMoats.State(dir).issue());
    assertTrue(Files.exists(dir.resolve("operations.initialized")));
    assertTrue(Files.exists(dir.resolve("buckets.nbt.initialized")));
  }
  @Test void externallyChangedOrMissingWalNeverBecomesEmptyAuthority(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)throws Exception{
    var writer=new NativeMoats.State(dir);var changed=writer.root.copy();changed.putString("foreign","preserve");
    CustodyJournal.write(writer.file,changed);var raw=Files.readAllBytes(writer.file);
    assertThrows(java.io.IOException.class,writer::issue);
    assertTrue(writer.failed);assertArrayEquals(raw,Files.readAllBytes(writer.file));
    Files.delete(writer.file);
    assertThrows(java.io.IOException.class,()->new NativeMoats.State(dir));
    assertFalse(Files.exists(writer.file));
  }
  @Test void unknownVersionAndWrongNumericTypeArePreserved(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)throws Exception{
    var s=new NativeMoats.State(dir);var unsupported=s.root.copy();unsupported.putInt("version",99);
    CustodyJournal.write(s.file,unsupported);var raw=Files.readAllBytes(s.file);
    assertThrows(java.io.IOException.class,()->new NativeMoats.State(dir));
    assertArrayEquals(raw,Files.readAllBytes(s.file));
    unsupported.putInt("version",1);unsupported.putInt("next",1);CustodyJournal.write(s.file,unsupported);
    assertThrows(java.io.IOException.class,()->new NativeMoats.State(dir));
  }
}

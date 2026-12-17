package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.io.IOException;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PublicBlastLedgerTest {
  @TempDir Path directory;
  @Test void spendingSurvivesIndependentReopenAndExhaustsOnlyExtraBudget() throws Exception {
    var file=directory.resolve("blast.nbt"); var ledger=new PublicBlastLedger(file,true);
    ledger.spend("town:building",2,CustodyFile.NONE);
    var fresh=new PublicBlastLedger(file,false);
    assertEquals(1,fresh.spent("town:building"));
    fresh.spend("town:building",2,CustodyFile.NONE);
    assertThrows(IOException.class,() -> fresh.spend("town:building",2,CustodyFile.NONE));
    assertEquals(2,new PublicBlastLedger(file,false).spent("town:building"));
    // Another paid layer increases the upper bound, never clears earlier expenditure.
    fresh.spend("town:building",4,CustodyFile.NONE);
    assertEquals(3,new PublicBlastLedger(file,false).spent("town:building"));
  }
  @Test void actualAtomicWritePrefixesNeverRefundACommittedSpend() throws Exception {
    for (String boundary:new String[]{"before-write","before-file-force","before-rename","before-directory-force","after-commit"}) {
      var file=directory.resolve(boundary+".nbt"); var ledger=new PublicBlastLedger(file,true);
      assertThrows(IOException.class,() -> ledger.spend("building",2,at -> {
        if(at.equals(boundary)) throw new IOException("injected "+at);
      }));
      assertThrows(IOException.class,() -> ledger.spend("building",2,CustodyFile.NONE));
      var independent=new PublicBlastLedger(file,false);
      long expected=boundary.equals("before-directory-force")||boundary.equals("after-commit")?1:0;
      assertEquals(expected,independent.spent("building"));
    }
  }
  @Test void missingAuthorityOrForeignWriterIsNotReinitialized() throws Exception {
    var file=directory.resolve("blast.nbt"); var ledger=new PublicBlastLedger(file,true);
    ledger.spend("building",2,CustodyFile.NONE);
    Files.delete(file);
    assertThrows(IOException.class,() -> new PublicBlastLedger(file,true));
    assertThrows(IOException.class,() -> ledger.spent("building"));
  }
  @Test void receiptTokensResolveActualWritePrefixesWithoutRepeatingSpend() throws Exception {
    for(String boundary:new String[]{"before-file-force","before-directory-force","after-commit"}) {
      var file=directory.resolve("token-"+boundary+".nbt");var ledger=new PublicBlastLedger(file,true);
      var token=java.util.UUID.randomUUID().toString();
      assertThrows(IOException.class,()->ledger.settle("building",1,token,point->{
        if(point.equals(boundary))throw new IOException("injected prefix");
      }));
      assertTrue(ledger.settle("building",1,token,CustodyFile.NONE));
      assertTrue(new PublicBlastLedger(file,false).settle("building",1,token,CustodyFile.NONE));
      assertEquals(1,new PublicBlastLedger(file,false).spent("building"));
      assertFalse(ledger.settle("building",1,java.util.UUID.randomUUID().toString(),CustodyFile.NONE));
    }
  }
  @Test void pendingCompanionIdentityMigratesOnceAndRejectsForeignReplacement() throws Exception {
    var file=directory.resolve("bound.nbt");var ledger=new PublicBlastLedger(file,true);
    assertNull(ledger.queueAuthority());var identity=java.util.UUID.randomUUID();ledger.bindQueue(identity);
    var fresh=new PublicBlastLedger(file,false);assertEquals(identity,fresh.queueAuthority());
    assertThrows(IOException.class,()->fresh.bindQueue(java.util.UUID.randomUUID()));
    assertEquals(0,fresh.spent("building"));
  }

}

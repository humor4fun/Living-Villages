package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ClerkEventsTest {
  static JsonObject order(int id,String state){var order=ClerkLedgerTest.order("issued:"+id,state);order.addProperty("village","test-town");return order;}
  static ClerkEvents.Capture capture(JsonObject ledger,JsonObject source){var p=ClerkEvents.prepare(ledger,source);if(p.retired())return p;source.add("clerkAudit",p.receipt());return new ClerkEvents.Capture(ClerkEvents.seal(p.ledger(),source.get("id").getAsString(),p.receipt()),p.receipt(),false);}
  @Test void committedArchiveBeforeObservationHasOneDurableReceipt(){
    var source=order(1,"completed");var first=capture(ClerkLedger.empty(),source);var sourceReceipt=source.deepCopy();source=null;
    var ledger=ClerkLedger.validate(first.ledger());assertEquals("issued:1:committed",ledger.getAsJsonArray("entries").get(0).getAsJsonObject().get("event").getAsString());assertTrue(ledger.getAsJsonArray("entries").get(0).getAsJsonObject().get("sealed").getAsBoolean());
    var duplicate=capture(ledger,sourceReceipt);assertEquals(ledger,duplicate.ledger());assertEquals(1,duplicate.ledger().getAsJsonArray("entries").size());
  }
  @Test void fullLedgerCompactsAcknowledgedOutcomesAndSourceReceiptPreventsRetiredReplay(){
    var ledger=ClerkLedger.empty();JsonObject first=null;
    for(int n=1;n<=160;n++){var source=order(n,n%3==0?"cancelled":"completed");ledger=capture(ledger,source).ledger();if(n==1)first=source.deepCopy();}
    assertEquals(64,ledger.getAsJsonArray("entries").size());assertEquals(96,ledger.getAsJsonObject("archive").get("count").getAsInt());assertEquals(64,ledger.getAsJsonObject("archive").get("committed").getAsInt());assertEquals(32,ledger.getAsJsonObject("archive").get("cancelled").getAsInt());
    var duplicate=capture(ledger,first);assertTrue(duplicate.retired());assertEquals(ledger,duplicate.ledger());assertEquals("issued:160",ledger.getAsJsonArray("entries").get(63).getAsJsonObject().get("id").getAsString());
  }
  @Test void interruptedAcknowledgementPinsOriginalReceiptAndRetriesWithoutAnotherSequence(){
    var source=order(1,"completed");var prepared=ClerkEvents.prepare(ClerkLedger.empty(),source);var retry=ClerkEvents.prepare(prepared.ledger(),source);assertEquals(prepared.receipt(),retry.receipt());assertEquals(1,retry.ledger().getAsJsonArray("entries").size());assertEquals(2,retry.ledger().get("next").getAsInt());
    var ledger=ClerkEvents.upgrade(ClerkLedger.empty());for(int n=1;n<=64;n++)ledger=ClerkEvents.prepare(ledger,order(n,"completed")).ledger();var full=ledger;assertThrows(IllegalArgumentException.class,()->ClerkEvents.prepare(full,order(65,"completed")));assertEquals(0,ledger.getAsJsonObject("archive").get("count").getAsInt());
  }
  @Test void sourceShortagesClearOnProgressAndCompletionWithoutClerkObservation(){
    var source=order(1,"waiting");var ledger=capture(ClerkLedger.empty(),source).ledger();assertEquals(1,ledger.getAsJsonArray("shortages").size());source.addProperty("state","working");ledger=capture(ledger,source).ledger();assertTrue(ledger.getAsJsonArray("shortages").isEmpty());source.addProperty("state","completed");ledger=capture(ledger,source).ledger();assertTrue(ledger.getAsJsonArray("shortages").isEmpty());
  }
  @Test void digestAndLegacyMigrationHaveExplicitIdentity(){
    assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",ClerkEvents.hash("abc"));var old=ClerkLedger.empty();for(var row:List.of(order(1,"completed"),order(2,"prepared"))){row.addProperty("event",ClerkLedger.event(row));old.getAsJsonArray("entries").add(row);}var migrated=ClerkEvents.upgrade(old);assertEquals(old.get("entries"),migrated.get("legacy"));assertEquals(0,migrated.getAsJsonObject("archive").get("count").getAsInt());assertTrue(migrated.getAsJsonArray("entries").isEmpty());
  }
}

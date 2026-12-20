package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Source-owned audit receipts. Capture and source acknowledgement share the settlement image. */
final class ClerkEvents {
  record Capture(JsonObject ledger, JsonObject receipt, boolean retired) {}
  static boolean terminal(JsonObject o){return Set.of("completed","cancelled").contains(o.get("state").getAsString());}
  static JsonObject upgrade(JsonObject value){
    ClerkLedger.validate(value);if(value.get("version").getAsInt()==2)return value.deepCopy();
    var next=new JsonObject();next.addProperty("version",2);next.addProperty("next",1);next.addProperty("through",0);next.add("entries",new JsonArray());next.add("legacy",value.getAsJsonArray("entries").deepCopy());next.add("legacyShortages",value.has("shortages")?value.get("shortages").deepCopy():new JsonArray());next.add("shortages",new JsonArray());
    var archive=new JsonObject();for(String k:List.of("count","committed","cancelled"))archive.addProperty(k,0);archive.addProperty("digest","0".repeat(64));next.add("archive",archive);return next;
  }
  static String hash(String text){
    if(!text.chars().allMatch(c->c<128))throw new IllegalArgumentException("Unsupported audit digest text");
    try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII)));}catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
  }
  static Capture prepare(JsonObject value,JsonObject order){
    if(!order.get("service").getAsString().matches("[_a-z][_a-z0-9]{0,63}"))throw new IllegalArgumentException("Unsupported audit service identity; preserve original order");
    var next=upgrade(value);String id=order.get("id").getAsString(),event=ClerkLedger.event(order);var entries=next.getAsJsonArray("entries");JsonObject row=null;
    for(var e:entries)if(e.getAsJsonObject().get("id").getAsString().equals(id))row=e.getAsJsonObject();
    var ack=order.has("clerkAudit")?order.getAsJsonObject("clerkAudit"):null;
    if(ack!=null){if(!ack.has("village")||!ack.get("village").equals(order.get("village")))throw new IllegalArgumentException("Audit receipt belongs to another settlement; preserve original order");long sequence=integer(ack,"sequence",1,9_007_199_254_740_990L);integer(ack,"version",1,1);if(sequence>=next.get("next").getAsLong()||!Set.of(id+":pending",id+":committed",id+":cancelled").contains(ack.get("event").getAsString()))throw new IllegalArgumentException("Unsupported source audit receipt; preserve order and ledger");}
    var shortages=next.getAsJsonArray("shortages");for(var e:shortages.asList().toArray(JsonElement[]::new))if(e.getAsJsonObject().get("id").getAsString().equals(id))shortages.remove(e);
    if(row==null&&ack!=null){
      long sequence=integer(ack,"sequence",1,9_007_199_254_740_990L);if(integer(ack,"version",1,1)!=1||sequence>=next.get("next").getAsLong())throw new IllegalArgumentException("Saved audit receipt needs repair; keep the original order");
      if(sequence<=next.get("through").getAsLong()&&ack.get("event").getAsString().equals(event)&&terminal(order))return new Capture(next,ack.deepCopy(),true);
      throw new IllegalArgumentException("Missing retained audit row; keep the original order and ledger");
    }
    if(row!=null&&ack!=null&&integer(ack,"sequence",1,9_007_199_254_740_990L)!=row.get("sequence").getAsLong())throw new IllegalArgumentException("Audit receipt identity changed; preserve saved records");
    if(row==null){
      if(entries.size()==ClerkLedger.LIMIT){
        var old=entries.asList().stream().map(JsonElement::getAsJsonObject).filter(e->e.get("sealed").getAsBoolean()&&terminal(e)).min(Comparator.comparingLong(e->e.get("sequence").getAsLong())).orElseThrow(()->new IllegalArgumentException("Audit recovery pending; keep finished orders until their receipts are saved"));
        var a=next.getAsJsonObject("archive");long count=a.get("count").getAsLong();if(count>=9_007_199_254_740_991L)throw new IllegalArgumentException("Audit archive counter exhausted; preserve ledger");
        a.addProperty("digest",hash(a.get("digest").getAsString()+"\n"+old.get("sequence").getAsLong()+"\n"+old.get("id").getAsString()+"\n"+old.get("event").getAsString()+"\n"+old.get("service").getAsString()+"\n"+old.get("state").getAsString()+(ClerkReports.priority(old).equals("normal")?"":"\npriority:"+ClerkReports.priority(old))));a.addProperty("count",count+1);String kind=old.get("state").getAsString().equals("completed")?"committed":"cancelled";a.addProperty(kind,a.get(kind).getAsLong()+1);next.addProperty("through",Math.max(next.get("through").getAsLong(),old.get("sequence").getAsLong()));entries.remove(old);
      }
      long sequence=next.get("next").getAsLong();if(sequence>=9_007_199_254_740_991L)throw new IllegalArgumentException("Audit identity counter exhausted; preserve orders");
      row=new JsonObject();row.addProperty("id",id);row.addProperty("sequence",sequence);next.addProperty("next",sequence+1);entries.add(row);
      var legacy=next.getAsJsonArray("legacy");for(var e:legacy.asList().toArray(JsonElement[]::new))if(e.getAsJsonObject().get("id").getAsString().equals(id))legacy.remove(e);
    }
    if(!row.has("state")||!terminal(row)){for(String key:List.of("service","state"))row.add(key,order.get(key).deepCopy());String reason=order.get("reason").getAsString();row.addProperty("reason",reason.substring(0,Math.min(240,reason.length())));row.addProperty("event",event);row.addProperty("sealed",false);}
    if(Set.of("waiting","prepared","paused").contains(row.get("state").getAsString())){var shortage=new JsonObject();shortage.addProperty("id",id);shortage.addProperty("message",row.get("state").getAsString().equals("waiting")?row.get("reason").getAsString():"Inspect both linked stores; delivery is awaiting recovery or inspection");shortages.add(shortage);}
    var receipt=new JsonObject();receipt.addProperty("version",1);receipt.add("village",order.get("village").deepCopy());receipt.add("sequence",row.get("sequence").deepCopy());receipt.add("event",row.get("event").deepCopy());return new Capture(next,receipt,false);
  }
  static long integer(JsonObject value,String key,long min,long max){var e=value.get(key);if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Invalid audit number");try{long n=e.getAsBigDecimal().longValueExact();if(n<min||n>max)throw new ArithmeticException();return n;}catch(ArithmeticException ex){throw new IllegalArgumentException("Invalid audit number",ex);}}
  static JsonObject seal(JsonObject ledger,String id,JsonObject receipt){
    var next=upgrade(ledger);for(var value:next.getAsJsonArray("entries")){var row=value.getAsJsonObject();if(row.get("id").getAsString().equals(id)){if(!row.get("sequence").equals(receipt.get("sequence"))||!row.get("event").equals(receipt.get("event")))throw new IllegalArgumentException("Audit receipt does not match retained event");row.addProperty("sealed",terminal(row));return next;}}throw new IllegalArgumentException("Missing retained audit receipt");
  }
  static void capture(net.minecraft.server.world.ServerWorld w,JsonObject order){
    var town=ClerkService.town(w,order);var result=prepare(ClerkService.load(town),order);if(result.retired()){if(!result.ledger().equals(ClerkService.load(town))){town.add("clerkLedger",result.ledger());SettlementState.get(w).markDirty();}return;}
    // Both fields are serialized in the SAME complete persistent settlement image.
    var sealed=seal(result.ledger(),order.get("id").getAsString(),result.receipt());
    if(!sealed.equals(ClerkService.load(town))||!result.receipt().equals(order.get("clerkAudit"))){order.add("clerkAudit",result.receipt());town.add("clerkLedger",sealed);SettlementState.get(w).markDirty();}
  }
  private ClerkEvents() {}
}

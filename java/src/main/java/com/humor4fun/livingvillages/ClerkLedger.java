package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Bounded audit, never a goods balance. Identities are retained without silent eviction. */
final class ClerkLedger {
  static final int LIMIT = 64;
  static JsonObject empty() { var ledger=new JsonObject();ledger.addProperty("version",1);ledger.add("entries",new JsonArray());return ledger; }
  static String event(JsonObject order) { return order.get("id").getAsString()+":"+switch(order.get("state").getAsString()) {case "completed" -> "committed";case "cancelled" -> "cancelled";default -> "pending";}; }
  static JsonObject validate(JsonObject ledger) {
    if (!ledger.has("version") || !(ledger.get("version").equals(new JsonPrimitive(1))||ledger.get("version").equals(new JsonPrimitive(2))) || !ledger.has("entries") || !ledger.get("entries").isJsonArray() || ledger.getAsJsonArray("entries").size()>LIMIT)throw new IllegalArgumentException("Unsupported Town Clerk ledger; preserve saved records");
    if(ledger.has("shortages")){var shortages=ledger.getAsJsonArray("shortages");if(shortages.size()>32)throw new IllegalArgumentException("Invalid saved Clerk shortages");for(var s:shortages){s.getAsJsonObject().get("id").getAsString();if(s.getAsJsonObject().get("message").getAsString().length()>240)throw new IllegalArgumentException("Oversize Clerk shortage");}}
    if(ledger.get("version").getAsInt()==2){
      long next=ClerkEvents.integer(ledger,"next",1,9_007_199_254_740_991L);ClerkEvents.integer(ledger,"through",0,next-1);
      var a=ledger.getAsJsonObject("archive");long count=ClerkEvents.integer(a,"count",0,9_007_199_254_740_991L),committed=ClerkEvents.integer(a,"committed",0,count),cancelled=ClerkEvents.integer(a,"cancelled",0,count);
      if(count!=committed+cancelled||count>=next||(count==0)!=(ledger.get("through").getAsLong()==0)||!a.get("digest").getAsString().matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid compacted audit identity");
      var legacy=empty();legacy.add("entries",ledger.get("legacy"));if(ledger.has("legacyShortages"))legacy.add("shortages",ledger.get("legacyShortages"));validate(legacy);var sequences=new HashSet<Long>();
      for(var e:ledger.getAsJsonArray("entries")){var row=e.getAsJsonObject();if(!sequences.add(ClerkEvents.integer(row,"sequence",1,next-1))||!row.get("sealed").getAsJsonPrimitive().isBoolean()||row.get("sealed").getAsBoolean()&&!ClerkEvents.terminal(row))throw new IllegalArgumentException("Invalid retained audit receipt");}
    }
    var seen=new HashSet<String>();
    for(var value:ledger.getAsJsonArray("entries")) {
      var e=value.getAsJsonObject();String id=e.get("id").getAsString();
      if(!id.matches("[-\\w:]{1,100}")||!seen.add(id)||!Set.of("queued","waiting","working","prepared","paused","completed","cancelled").contains(e.get("state").getAsString())||!e.get("event").getAsString().equals(event(e))||e.get("reason").getAsString().length()>240)throw new IllegalArgumentException("Invalid Town Clerk audit identity; preserve ledger");
      if(!ClerkReports.PRIORITIES.contains(ClerkReports.priority(e)))throw new IllegalArgumentException("Invalid report priority");
      e.get("service").getAsString();
    }
    return ledger;
  }
  static JsonArray rows(JsonObject ledger){var unique=new LinkedHashMap<String,JsonObject>();for(String key:List.of("entries","legacy","workEntries"))if(ledger.has(key))for(var value:ledger.getAsJsonArray(key)){var r=value.getAsJsonObject();String id=r.get("id").getAsString();var old=unique.get(id);if(old==null||!Set.of("completed","committed","cancelled").contains(old.get("state").getAsString())&&Set.of("completed","committed","cancelled").contains(r.get("state").getAsString()))unique.put(id,r);}var values=new ArrayList<JsonObject>(unique.values());values.sort(ClerkReports.ORDER);var result=new JsonArray();values.forEach(result::add);return result;}
  static String page(JsonObject ledger,int page) {
    var entries=rows(validate(ledger));if(page<0||page>=Math.max(1,entries.size()))throw new IllegalArgumentException("Choose an existing ledger page");
    var lines=new ArrayList<String>();lines.add("Town Clerk · page "+(page+1));lines.add("A copy of recorded status; no payment promise.");
    for(int i=page;i<Math.min(entries.size(),page+1);i++){var e=entries.get(i).getAsJsonObject();lines.add(e.get("event").getAsString());lines.add("Report priority: "+ClerkReports.label(e)+" (reports only)");if(e.has("label")){lines.add(e.get("label").getAsString()+": "+e.get("state").getAsString());lines.add(e.get("reason").getAsString());continue;}lines.add(switch(e.get("service").getAsString()){case "native_delivery"->"Depot delivery";case "baker_bread"->"Bread order";case "storekeeper_sort"->"Store sorting";case "clerk_copy"->"Ledger copy";default->"Service order";}+": "+switch(e.get("state").getAsString()){case "completed"->"Committed delivery";case "cancelled"->"Cancelled, no delivery promised";default->"Not a committed delivery: "+switch(e.get("state").getAsString()){case "queued"->"Requested";case "waiting"->"Waiting for supplies or staff";case "working"->"In progress";case "prepared"->"Awaiting delivery confirmation";default->"Needs inspection";};});}
    if(ledger.has("shortages"))for(var shortage:ledger.getAsJsonArray("shortages")){var s=shortage.getAsJsonObject();for(int i=page;i<Math.min(entries.size(),page+1);i++)if(entries.get(i).getAsJsonObject().get("id").equals(s.get("id")))lines.add("Needs attention: "+s.get("message").getAsString());}
    if(ledger.has("legacyShortages")&&ledger.has("legacy"))for(var v:ledger.getAsJsonArray("legacy")){var legacy=v.getAsJsonObject();for(int i=page;i<Math.min(entries.size(),page+1);i++)if(entries.get(i).getAsJsonObject().get("id").equals(legacy.get("id")))for(var s:ledger.getAsJsonArray("legacyShortages"))if(s.getAsJsonObject().get("id").equals(legacy.get("id")))lines.add("Previous shortage observation: "+s.getAsJsonObject().get("message").getAsString());}
    return String.join("\n",lines);
  }
  private ClerkLedger() {}
}

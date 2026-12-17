package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Bounded audit, never a goods balance. Identities are retained without silent eviction. */
final class ClerkLedger {
  static final int LIMIT = 64;
  static JsonObject empty() { var ledger=new JsonObject();ledger.addProperty("version",1);ledger.add("entries",new JsonArray());return ledger; }
  static String event(JsonObject order) { return order.get("id").getAsString()+":"+switch(order.get("state").getAsString()) {case "completed" -> "committed";case "cancelled" -> "cancelled";default -> "pending";}; }
  static JsonObject validate(JsonObject ledger) {
    if (!ledger.has("version") || !ledger.get("version").equals(new JsonPrimitive(1)) || !ledger.has("entries") || !ledger.get("entries").isJsonArray() || ledger.getAsJsonArray("entries").size()>LIMIT)throw new IllegalArgumentException("Unsupported Town Clerk ledger; preserve saved records");
    if(ledger.has("shortages")){var shortages=ledger.getAsJsonArray("shortages");if(shortages.size()>32)throw new IllegalArgumentException("Invalid saved Clerk shortages");for(var s:shortages){s.getAsJsonObject().get("id").getAsString();if(s.getAsJsonObject().get("message").getAsString().length()>240)throw new IllegalArgumentException("Oversize Clerk shortage");}}
    var seen=new HashSet<String>();
    for(var value:ledger.getAsJsonArray("entries")) {
      var e=value.getAsJsonObject();String id=e.get("id").getAsString();
      if(!id.matches("[-\\w:]{1,100}")||!seen.add(id)||!Set.of("queued","waiting","working","prepared","paused","completed","cancelled").contains(e.get("state").getAsString())||!e.get("event").getAsString().equals(event(e))||e.get("reason").getAsString().length()>240)throw new IllegalArgumentException("Invalid Town Clerk audit identity; preserve ledger");
      e.get("service").getAsString();
    }
    return ledger;
  }
  static JsonObject update(JsonObject ledger,List<JsonObject> orders) {
    var next=validate(ledger).deepCopy();var entries=next.getAsJsonArray("entries");
    for(var order:orders) {
      int index=-1;for(int i=0;i<entries.size();i++)if(entries.get(i).getAsJsonObject().get("id").equals(order.get("id")))index=i;
      if(index<0&&entries.size()==LIMIT)continue;
      if(index>=0&&Set.of("completed","cancelled").contains(entries.get(index).getAsJsonObject().get("state").getAsString()))continue;
      var row=new JsonObject();for(String key:List.of("id","service","state"))row.add(key,order.get(key).deepCopy());
      String reason=order.get("reason").getAsString();row.addProperty("reason",reason.substring(0,Math.min(240,reason.length())));row.addProperty("event",event(order));
      if(index<0)entries.add(row);else entries.set(index,row);
    }
    return validate(next);
  }
  static String page(JsonObject ledger,int page) {
    var entries=validate(ledger).getAsJsonArray("entries");if(page<0||page>=Math.max(1,entries.size()))throw new IllegalArgumentException("Choose an existing ledger page");
    var lines=new ArrayList<String>();lines.add("Town Clerk · page "+(page+1));lines.add("A copy of recorded status; no payment promise.");
    for(int i=page;i<Math.min(entries.size(),page+1);i++){var e=entries.get(i).getAsJsonObject();lines.add(e.get("event").getAsString());lines.add(switch(e.get("service").getAsString()){case "native_delivery"->"Depot delivery";case "baker_bread"->"Bread order";case "storekeeper_sort"->"Store sorting";case "clerk_copy"->"Ledger copy";default->"Service order";}+": "+switch(e.get("state").getAsString()){case "completed"->"Committed delivery";case "cancelled"->"Cancelled, no delivery promised";default->"Not a committed delivery: "+switch(e.get("state").getAsString()){case "queued"->"Requested";case "waiting"->"Waiting for supplies or staff";case "working"->"In progress";case "prepared"->"Awaiting delivery confirmation";default->"Needs inspection";};});}
    if(ledger.has("shortages"))for(var shortage:ledger.getAsJsonArray("shortages")){var s=shortage.getAsJsonObject();for(int i=page;i<Math.min(entries.size(),page+1);i++)if(entries.get(i).getAsJsonObject().get("id").equals(s.get("id")))lines.add("Needs attention: "+s.get("message").getAsString());}
    return String.join("\n",lines);
  }
  private ClerkLedger() {}
}

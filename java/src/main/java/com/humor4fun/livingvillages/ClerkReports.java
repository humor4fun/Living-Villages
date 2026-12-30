package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Bounded observational history. No items, rewards or source action callbacks. */
final class ClerkReports {
  static final List<String> PRIORITIES=List.of("normal","attention","first");
  static final Set<String> STATES=Set.of("requested","pending","blocked","committed","cancelled","unknown");
  static String priority(JsonObject r){return r.has("priority")?r.get("priority").getAsString():"normal";}
  static String label(JsonObject r){return switch(priority(r)){case "first"->"Report first";case "attention"->"For attention";default->"Normal";};}
  static final Comparator<JsonObject> ORDER=Comparator.<JsonObject>comparingInt(r->-PRIORITIES.indexOf(priority(r))).thenComparing(r->r.get("id").getAsString());
  static String id(String kind,String key){return "work-"+kind+":"+ClerkEvents.hash(key);}
  static JsonObject empty(){return JsonParser.parseString("{\"version\":1,\"next\":1,\"rows\":[],\"streams\":{},\"archive\":{\"count\":0,\"digest\":\""+"0".repeat(64)+"\"},\"gap\":\"\"}").getAsJsonObject();}
  static boolean terminal(String state){return Set.of("committed","cancelled").contains(state);}
  static JsonObject event(String kind,String stream,String key,long ordinal,String state,String label,String reason){var r=new JsonObject();r.addProperty("id",id(kind,key));r.addProperty("stream",id(kind,stream));r.addProperty("ordinal",ordinal);r.addProperty("state",state);r.addProperty("label",label);r.addProperty("reason",reason);return r;}
  static JsonObject validate(JsonObject v){
    if(v.get("version").getAsInt()!=1||v.getAsJsonArray("rows").size()>64||v.getAsJsonObject("streams").size()>4096||v.get("gap").getAsString().length()>240)throw new IllegalArgumentException("Work history requires inspection; original journals unchanged");
    ClerkEvents.integer(v,"next",1,9_007_199_254_740_991L);var a=v.getAsJsonObject("archive");ClerkEvents.integer(a,"count",0,9_007_199_254_740_991L);if(!a.get("digest").getAsString().matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid report archive identity");
    var seen=new HashSet<String>();for(var value:v.getAsJsonArray("rows")){var r=value.getAsJsonObject();if(r.has("owner")&&r.get("owner").getAsString().length()>100)throw new IllegalArgumentException("Invalid work owner");if(!seen.add(r.get("id").getAsString())||!r.get("id").getAsString().matches("[-\\w:]{1,100}")||!r.get("stream").getAsString().matches("[-\\w:]{1,100}")||!STATES.contains(r.get("state").getAsString())||!PRIORITIES.contains(priority(r))||!r.get("event").getAsString().equals(r.get("id").getAsString()+":"+r.get("state").getAsString())||r.get("label").getAsString().length()>80||r.get("reason").getAsString().length()>240)throw new IllegalArgumentException("Invalid work report identity");ClerkEvents.integer(r,"ordinal",0,9_007_199_254_740_991L);}
    for(var e:v.getAsJsonObject("streams").entrySet()){var s=e.getValue().getAsJsonObject();ClerkEvents.integer(s,"ordinal",0,9_007_199_254_740_991L);if(!e.getKey().matches("[-\\w:]{1,100}")||!s.get("id").getAsString().matches("[-\\w:]{1,100}")||!STATES.contains(s.get("state").getAsString())||!PRIORITIES.contains(priority(s)))throw new IllegalArgumentException("Invalid report cursor");}return v;
  }
  static JsonObject observe(JsonObject before,JsonObject e){
    var v=validate(before).deepCopy();String id=e.get("id").getAsString(),stream=e.get("stream").getAsString(),state=e.get("state").getAsString();long ordinal=ClerkEvents.integer(e,"ordinal",0,9_007_199_254_740_991L);
    if(!id.matches("[-\\w:]{1,100}")||!stream.matches("[-\\w:]{1,100}")||!STATES.contains(state))throw new IllegalArgumentException("Invalid source identity");
    var streams=v.getAsJsonObject("streams");var s=streams.has(stream)?streams.getAsJsonObject(stream):null;var rows=v.getAsJsonArray("rows");var old=rows.asList().stream().map(JsonElement::getAsJsonObject).filter(r->r.get("id").getAsString().equals(id)).findFirst().orElse(null);
    if(old==null&&s!=null&&(ordinal<s.get("ordinal").getAsLong()||ordinal==s.get("ordinal").getAsLong()&&(!s.get("id").getAsString().equals(id)||s.get("state").getAsString().equals(state)||terminal(s.get("state").getAsString()))))return v;
    if(s==null&&streams.size()==4096){v.addProperty("gap","Report source capacity reached; further outcomes unknown here. Original work continues.");return v;}
    if(old!=null&&(old.get("ordinal").getAsLong()!=ordinal||!old.get("stream").getAsString().equals(stream)))throw new IllegalArgumentException("Changed source identity");
    if(old!=null&&terminal(old.get("state").getAsString()))return v;
    if(s!=null&&!s.get("id").getAsString().equals(id)&&!terminal(s.get("state").getAsString()))for(var value:rows){var prior=value.getAsJsonObject();if(prior.get("id").equals(s.get("id"))){prior.addProperty("state","unknown");prior.addProperty("event",prior.get("id").getAsString()+":unknown");prior.addProperty("reason","Source retired without a retained final receipt; outcome unknown");}}
    if(ordinal>(s==null?0:s.get("ordinal").getAsLong())+1)v.addProperty("gap","Earlier outcomes without retained receipts are unknown; no historical goods or rewards inferred.");
    if(old==null&&rows.size()==64){var retired=rows.remove(0).getAsJsonObject();var a=v.getAsJsonObject("archive");long count=ClerkEvents.integer(a,"count",0,9_007_199_254_740_990L);a.addProperty("digest",ClerkEvents.hash(a.get("digest").getAsString()+"\n"+retired.get("id").getAsString()+"\n"+retired.get("ordinal").getAsLong()+"\n"+retired.get("event").getAsString()+"\n"+priority(retired)));a.addProperty("count",count+1);}
    var row=old==null?new JsonObject():old;if(old==null){row.addProperty("id",id);long next=ClerkEvents.integer(v,"next",1,9_007_199_254_740_990L);row.addProperty("sequence",next);v.addProperty("next",next+1);row.addProperty("priority",s!=null&&s.get("id").getAsString().equals(id)?priority(s):"normal");rows.add(row);}
    for(String key:List.of("stream","ordinal","state"))row.add(key,e.get(key).deepCopy());for(String key:List.of("label","reason")){String text=e.get(key).getAsString();row.addProperty(key,text.substring(0,Math.min(text.length(),key.equals("label")?80:240)));}row.addProperty("event",id+":"+state);if(e.has("owner")){String owner=e.get("owner").getAsString();if(owner.length()>100)throw new IllegalArgumentException("Invalid work owner");row.addProperty("owner",owner);}
    if(s==null||ordinal>=s.get("ordinal").getAsLong()){var cursor=new JsonObject();for(String k:List.of("id","ordinal","state","priority"))cursor.add(k,row.get(k).deepCopy());streams.add(stream,cursor);}return validate(v);
  }
  static JsonObject prioritize(JsonObject before,String id,String priority){if(!PRIORITIES.contains(priority))throw new IllegalArgumentException("Choose normal, attention or first (reports only)");var v=validate(before).deepCopy();var row=v.getAsJsonArray("rows").asList().stream().map(JsonElement::getAsJsonObject).filter(r->r.get("id").getAsString().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Report detail archived; select a retained record"));row.addProperty("priority",priority);var s=v.getAsJsonObject("streams").getAsJsonObject(row.get("stream").getAsString());if(s.get("id").getAsString().equals(id))s.addProperty("priority",priority);return v;}
  private ClerkReports(){}
}

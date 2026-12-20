package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

/** Real civic desk observation. Ledger failure never blocks construction or goods custody. */
final class ClerkService {
  static void ready(ServerWorld w,JsonObject town,WorkerEntity staff) {
    if(staff==null||!staff.isAlive()||!staff.role().equals("clerk")||FactionCustody.busy(staff))throw new IllegalArgumentException("House and assign a living Town Clerk to the civic desk");
    if(town.has("workersPaused")&&town.get("workersPaused").getAsBoolean()||town.has("defeated")&&town.get("defeated").getAsBoolean())throw new IllegalArgumentException("Enable settlement work before staffing the civic desk");
    var resident=town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject).filter(r->r.get("uuid").getAsString().equals(staff.getUuidAsString())).findFirst().orElseThrow(()->new IllegalArgumentException("Town Clerk no longer belongs to this settlement"));
    if(!resident.has("bed")||!resident.has("slot")||!staff.work.contains("station"))throw new IllegalArgumentException("Assign the Town Clerk a home bed and town hall desk");
    var bed=BlockPos.fromLong(resident.get("bed").getAsLong());
    if(!w.isChunkLoaded(bed)||!(w.getBlockState(bed).getBlock() instanceof BedBlock))throw new IllegalArgumentException("Restore/load the Town Clerk home bed");
    var at=BlockPos.fromLong(staff.work.getLong("station"));
    for(var value:town.getAsJsonArray("completed")) {
      var b=value.getAsJsonObject();if(!b.get("file").getAsString().startsWith("town_hall--"))continue;
      var slots=b.has("workplaces")?b.getAsJsonArray("workplaces"):NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString())).getAsJsonArray("workplaces");
      for(var slot:slots){var s=slot.getAsJsonObject();if(!s.get("role").getAsString().equals("clerk"))continue;var station=s.getAsJsonObject("station");var expected=new BlockPos(b.get("x").getAsInt()+station.get("x").getAsInt(),b.get("y").getAsInt()+station.get("y").getAsInt(),b.get("z").getAsInt()+station.get("z").getAsInt());
        if(!at.equals(expected)||!resident.get("slot").getAsString().equals(b.get("file").getAsString()+":"+s.get("slot")))continue;
        if(!w.isChunkLoaded(at)||!w.getBlockState(at).isOf(Blocks.LECTERN))throw new IllegalArgumentException("Restore/load the Town Clerk lectern");
        var stand=new BlockPos(b.get("x").getAsInt()+s.get("x").getAsInt(),b.get("y").getAsInt()+s.get("y").getAsInt(),b.get("z").getAsInt()+s.get("z").getAsInt());
        if(!w.isChunkLoaded(stand)||!w.getBlockState(stand).isAir()||!w.getBlockState(stand.up()).isAir()||!w.getBlockState(stand.down()).isSolidBlock(w,stand.down()))throw new IllegalArgumentException("Clear the Town Clerk desk standing space");
        if(!stand.isWithinDistance(staff.getPos(),3))throw new IllegalArgumentException("Bring the Town Clerk within three blocks of the civic desk");return;
      }
    }
    throw new IllegalArgumentException("Assign the Town Clerk to a completed town hall lectern");
  }
  static JsonObject town(ServerWorld w,JsonObject order){return SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").equals(order.get("village"))).findFirst().orElseThrow();}
  static void ready(ServerWorld w,JsonObject order){var e=w.getEntity(UUID.fromString(order.get("staff").getAsString()));ready(w,town(w,order),e instanceof WorkerEntity s?s:null);}
  static WorkerEntity clerk(ServerWorld w,JsonObject town) {
    String reason="House and assign a Town Clerk to a town hall lectern";
    for(var value:town.getAsJsonArray("residents")) {var r=value.getAsJsonObject();var e=w.getEntity(UUID.fromString(r.get("uuid").getAsString()));if(!(e instanceof WorkerEntity staff)||!staff.role().equals("clerk"))continue;try{ready(w,town,staff);return staff;}catch(IllegalArgumentException ex){reason=ex.getMessage();}}
    throw new IllegalArgumentException(reason);
  }
  static JsonObject load(JsonObject town){return ClerkLedger.validate(town.has("clerkLedger")?town.getAsJsonObject("clerkLedger"):ClerkLedger.empty());}
  static JsonObject sync(ServerWorld w,JsonObject town) {
    ClerkSources.construction(w,town);ClerkSources.savedOrders(w,town);ClerkSources.absent(w,town);
    for(var o:ServiceEngine.orders(w,town))ClerkEvents.capture(w,o);
    var before=load(town);var next=before.deepCopy();
    var shortages=new JsonArray();for(var o:ServiceEngine.orders(w,town)){if(Set.of("completed","cancelled").contains(o.get("state").getAsString()))continue;try{diagnose(w,o);}catch(IllegalArgumentException ex){var shortage=new JsonObject();shortage.add("id",o.get("id"));String reason=ex.getMessage();shortage.addProperty("message",reason.substring(0,Math.min(240,reason.length())));shortages.add(shortage);}}next.add("shortages",shortages);ClerkLedger.validate(next);
    if(!next.equals(before)){town.add("clerkLedger",next);SettlementState.get(w).markDirty();}if(SettlementState.get(w).isDirty())SettlementState.get(w).checkpoint(w);
    var view=next.deepCopy();var work=new JsonArray();for(String key:List.of(town.get("id").getAsString(),ClerkSources.UNATTRIBUTED)){try{var history=ClerkSources.reports(SettlementState.get(w),key);for(var row:history.getAsJsonArray("rows")){var copy=row.getAsJsonObject().deepCopy();if(key.equals(ClerkSources.UNATTRIBUTED))copy.addProperty("label","Unattributed "+copy.get("label").getAsString());work.add(copy);}view.addProperty(key.equals(ClerkSources.UNATTRIBUTED)?"unattributedArchive":"workArchive",history.getAsJsonObject("archive").get("count").getAsLong()+" older "+(key.equals(ClerkSources.UNATTRIBUTED)?"unattributed ":"")+"work observations archived. Archive identity: "+history.getAsJsonObject("archive").get("digest").getAsString());if(!history.get("gap").getAsString().isEmpty())view.addProperty("workGap",history.get("gap").getAsString());}catch(RuntimeException ex){view.addProperty("workGap","Work history unavailable; original sources still govern.");}}view.add("workEntries",work);return view;
  }
  static void tick(ServerWorld w){for(var e:SettlementState.get(w).towns)try{sync(w,e.getAsJsonObject());}catch(RuntimeException ex){/* Audit has no authority over orders, construction or custody. */}}
  static void show(ServerPlayerEntity player,JsonObject town,int page) {
    var w=player.getServerWorld();JsonObject ledger;try{clerk(w,town);player.sendMessage(Text.literal("Town Clerk at the civic desk"),false);}catch(IllegalArgumentException ex){player.sendMessage(Text.literal(ex.getMessage()),false);}
    try{ledger=sync(w,town);}catch(IllegalArgumentException ex){ledger=load(town);player.sendMessage(Text.literal("Order records await recovery: "+ex.getMessage()),false);}
    int size=ledger.getAsJsonArray("entries").size();player.sendMessage(Text.literal(size+"/64 detailed receipts; older acknowledged outcomes compact explicitly."),false);
    if(ledger.has("archive")){var a=ledger.getAsJsonObject("archive");player.sendMessage(Text.literal(a.get("count").getAsLong()+" older outcomes archived ("+a.get("committed").getAsLong()+" committed, "+a.get("cancelled").getAsLong()+" cancelled). Archive identity: "+a.get("digest").getAsString()),false);}
    player.sendMessage(Text.literal(ClerkLedger.page(ledger,page)),false);
    var attention=new ArrayList<JsonObject>();for(var row:ClerkLedger.rows(ledger)){var r=row.getAsJsonObject();if(r.has("label")&&!Set.of("committed","cancelled").contains(r.get("state").getAsString()))attention.add(r.deepCopy());}
    for(var o:ServiceEngine.orders(w,town)){if(Set.of("completed","cancelled").contains(o.get("state").getAsString()))continue;try{diagnose(w,o);}catch(IllegalArgumentException ex){var r=ClerkLedger.rows(ledger).asList().stream().map(JsonElement::getAsJsonObject).filter(e->e.get("id").equals(o.get("id"))).findFirst().orElse(o).deepCopy();r.addProperty("label","Service order");r.addProperty("reason",ex.getMessage());attention.add(r);}}
    attention.sort(ClerkReports.ORDER);for(var r:attention)player.sendMessage(Text.literal(ClerkReports.label(r)+" · "+r.get("id").getAsString()+" · "+r.get("label").getAsString()+": "+r.get("reason").getAsString()),false);
    for(String key:List.of("workGap","workArchive","unattributedArchive"))if(ledger.has(key))player.sendMessage(Text.literal(ledger.get(key).getAsString()),false);
    var reportGaps=SettlementState.get(w).workReportGaps;for(String key:List.of(town.get("id").getAsString(),ClerkSources.UNATTRIBUTED))if(reportGaps.has(key))player.sendMessage(Text.literal(reportGaps.get(key).getAsString()),false);
    player.sendMessage(Text.literal("Report priorities order reports/copy choices only, not worker dispatch. Set /livingvillages clerkpriority <normal|attention|first> <record-id>. Read /livingvillages ledger <page>. Request /livingvillages clerkcopy <Clerk number> <writing bundle slot> <page>. One paper, one book and one ink sac inside a reusable bundle; separate linked output needs an empty slot. Requests are never received goods or paid rewards."),false);
  }
  static void priority(ServerPlayerEntity player,JsonObject town,String id,String priority){var w=player.getServerWorld();clerk(w,town);if(!ClerkReports.PRIORITIES.contains(priority))throw new IllegalArgumentException("Choose normal, attention or first (reports only)");var ledger=load(town).deepCopy();for(String key:List.of("entries","legacy"))if(ledger.has(key))for(var value:ledger.getAsJsonArray(key)){var r=value.getAsJsonObject();if(r.get("id").getAsString().equals(id)){r.addProperty("priority",priority);ClerkLedger.validate(ledger);town.add("clerkLedger",ledger);SettlementState.get(w).checkpoint(w);return;}}
    var state=SettlementState.get(w);for(String key:List.of(town.get("id").getAsString(),ClerkSources.UNATTRIBUTED)){var reports=ClerkSources.reports(state,key);if(reports.getAsJsonArray("rows").asList().stream().anyMatch(r->r.getAsJsonObject().get("id").getAsString().equals(id))){state.workReports.add(key,ClerkReports.prioritize(reports,id,priority));state.checkpoint(w);return;}}throw new IllegalArgumentException("Choose a retained report record; archived details keep their final priority");
  }
  static void diagnose(ServerWorld w,JsonObject o) {
    boolean pending=Set.of("prepared","paused").contains(o.get("state").getAsString());
    ServiceEngine.ready(w,o);var staff=(WorkerEntity)w.getEntity(UUID.fromString(o.get("staff").getAsString()));
    var from=ServiceEngine.store(w,BlockPos.fromLong(o.get("source").getAsLong()),staff);var to=ServiceEngine.store(w,BlockPos.fromLong(o.get("destination").getAsLong()),staff);
    int input=o.get("slot").getAsInt();if(!pending&&(input>=from.size()||from.getStack(input).isEmpty()))throw new IllegalArgumentException("Supply the selected input slot in the linked personal store");
    boolean empty=false;for(int i=0;i<to.size();i++)if(!FactionCustody.reserved(to,i)&&to.getStack(i).isEmpty())empty=true;
    if(!pending&&o.get("service").getAsString().equals("storekeeper_sort")){StorekeeperService.ready(w,town(w,o),staff);empty=StorekeeperService.output(to,from.getStack(input),true)>=0;}
    if(!empty)throw new IllegalArgumentException("Clear one slot in the output store");
    if(pending)throw new IllegalArgumentException("Inspect both linked stores; delivery is awaiting recovery or inspection");
    if(o.get("service").getAsString().equals(ClerkRecipe.ID)){ready(w,o);ClerkRecipe.paid(from.getStack(input),o.get("id").getAsString(),o.get("clerkText").getAsString());}
    if(o.get("service").getAsString().equals(BakerRecipe.ID)){BakerService.ready(w,o,true);BakerRecipe.ingredient(from.getStack(input));}
  }
  static void request(ServerPlayerEntity player,JsonObject town,WorkerEntity staff,int slot,int page) {
    var w=player.getServerWorld();ready(w,town,staff);String text=ClerkLedger.page(sync(w,town),page);var order=ServiceEngine.enqueue(w,town,staff,slot,ClerkRecipe.ID,null,null,text);VillageWorkersUI.services(player,town);
  }
  private ClerkService() {}
}

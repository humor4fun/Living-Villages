package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.Blocks;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Explicit, supplied loaded-world expeditions using existing navigation and native route WAL. */
public final class ExplorerExpeditions {
  static java.util.List<Integer> books(net.minecraft.inventory.Inventory inv,String id){
    var result=new ArrayList<Integer>();for(int i=0;i<inv.size();i++){var stack=inv.getStack(i);var data=stack.getOrDefault(net.minecraft.component.DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.DEFAULT).copyNbt();if(stack.isOf(Items.WRITABLE_BOOK)&&data.getString("living_villages:explorer_report").equals(id))result.add(i);}return result;
  }
  static void book(ServerWorld w,WorkerEntity a,JsonObject t,JsonObject s){
    // Preflight only. WorkerRoutes.action -> RouteInventoryPlan assigns the projected original
    // into the checked native after-image; no live pack write or early identity claim occurs here.
    String id=WorkerRoutes.text(t,"id");var slots=books(a.pack(),id);
    if(slots.size()==1){var original=a.pack().getStack(slots.get(0));var data=original.getOrDefault(net.minecraft.component.DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.DEFAULT);
      String raw=data.contains(ExplorerReport.PAYLOAD)?ExplorerReport.itemPayload(original):ExplorerReport.encode(ExplorerReport.build(t,w.getRegistryKey().getValue().toString()));ExplorerReport.updatedBook(original,raw);return;}
    if(slots.isEmpty()&&WorkerRoutes.text(s,"stage").equals("preparing"))for(int i=0;i<a.pack().size();i++)if(ExplorerReport.unassigned(a.pack().getStack(i))){ExplorerReport.claimedBook(a.pack().getStack(i),id,ExplorerReport.encode(ExplorerReport.build(t,w.getRegistryKey().getValue().toString())));return;}
    throw new IllegalArgumentException("Restore exactly one original native report book in the carried pack");
  }
  static JsonObject active(ServerWorld w,WorkerEntity a){
    for(var raw:WorkerRoutes.rows(w,"trails")){var t=raw.getAsJsonObject();if(t.has("survey")&&!WorkerRoutes.text(t.getAsJsonObject("survey"),"stage").equals("delivered")&&WorkerRoutes.text(t.getAsJsonObject("survey"),"staff").equals(a.getUuidAsString()))return t;}return null;
  }
  static String safe(ServerWorld w,BlockPos p,WorkerEntity a){
    if(!w.isChunkLoaded(p)||!w.isChunkLoaded(p.up())||!w.isChunkLoaded(p.down())||p.getY()<w.getBottomY()+2||p.getY()>=w.getTopY()-9)return "unknown";
    var below=w.getBlockState(p.down());String type=WorkerRoutes.block(w,p.down());
    return WorkerEngine.blocked(w,p,a)||!Set.of(Blocks.AIR,Blocks.SHORT_GRASS,Blocks.TALL_GRASS,Blocks.FERN).contains(w.getBlockState(p).getBlock())||!w.getBlockState(p.up()).isAir()||!(below.isSolidBlock(w,p.down())||below.isOf(Blocks.DIRT_PATH))||!below.getFluidState().isEmpty()||w.getBlockEntity(p.down())!=null||type.matches(".*(lava|magma|cactus|campfire|powder_snow).*")?"blocked":"walkable";
  }
  static boolean arrived(WorkerEntity a,BlockPos p){return ExplorerMovement.arrived(a,p);}
  static void walk(WorkerEntity a,BlockPos p){ExplorerMovement.walk(a,p);}
  public static void configure(ServerWorld w,JsonObject town,WorkerEntity a,String objective,int direction){configure(w,town,a,objective,direction,64);}
  public static void configure(ServerWorld w,JsonObject town,WorkerEntity a,String objective,int direction,int budget){
    NativeFactions.requireFriendly(town);WorkerRoutes.role(a,"explorer");
    if(active(w,a)!=null||WorkerRoutes.reserved(w,a.getUuidAsString())||ServiceEngine.assigned(w,a)||!RouteNativeCustody.packAvailable(a))throw new IllegalArgumentException("Finish the retained Explorer expedition before assigning another");
    if(!Set.of(64,256,1000).contains(budget)||!ExplorerEvidence.OBJECTIVES.contains(objective)||direction<0||direction>3)throw new IllegalArgumentException("Choose all, deposits, landmarks or hazards; bearing 0=N,1=E,2=S,3=W");
    if(!a.work.contains("store"))throw new IllegalArgumentException("Link an accessible archive chest/barrel first");
    var archive=BlockPos.fromLong(a.work.getLong("store"));var start=ExplorerMovement.feet(a);
    if(!start.isWithinDistance(archive,8)||NativeInventories.at(w,archive)==null||!ExplorerMovement.occupies(a,start))throw new IllegalArgumentException("Bring Explorer within eight blocks of its loaded archive on safe ground");
    if(WorkerRoutes.rows(w,"trails").size()>=RouteRules.TRAILS)throw new IllegalArgumentException("World trail limit reached; retained evidence is never discarded automatically");
    var t=WorkerRoutes.record(WorkerRoutes.text(town,"id"));t.addProperty("staff",a.getUuidAsString());t.addProperty("complete",false);t.addProperty("direction",direction);
    var points=new JsonArray();points.add(start.asLong());t.add("points",points);var d=WorkerRoutes.CARDINAL[direction];t.addProperty("goal",start.add(d[0]*budget,0,d[1]*budget).asLong());
    var s=new JsonObject();s.addProperty("version",1);s.addProperty("budget",budget);s.addProperty("staff",a.getUuidAsString());s.addProperty("objective",objective);s.addProperty("archive",archive.asLong());s.addProperty("stage","preparing");s.addProperty("cursor",0);s.addProperty("sampled",-1);s.add("observations",new JsonArray());s.add("segments",new JsonArray());t.add("survey",s);WorkerRoutes.rows(w,"trails").add(t);WorkerRoutes.save(w);
  }
  static JsonArray observe(ServerWorld w,BlockPos at,String objective){
    var rows=new JsonArray();
    for(var d:Direction.values())for(int n=1;n<=ExplorerEvidence.RADIUS;n++){
      var p=at.offset(d,n);if(!w.isChunkLoaded(p)||!w.isChunkLoaded(p.up())||!w.isChunkLoaded(p.down())||p.getY()<w.getBottomY()||p.getY()>=w.getTopY())break;
      var state=w.getBlockState(p);if(state.isAir())continue;String type=WorkerRoutes.block(w,p),kind=ExplorerEvidence.kind(type);
      if(kind!=null&&(objective.equals("all")||objective.equals(kind))){var row=new JsonObject();row.addProperty("key",p.getX()+","+p.getY()+","+p.getZ()+":"+type);row.addProperty("at",p.asLong());row.addProperty("type",type);row.addProperty("kind",kind);rows.add(row);}break;
    }return rows;
  }
  static void change(ServerWorld w,JsonObject t,JsonObject next){var a=WorkerRoutes.worker(w,WorkerRoutes.text(t,"staff"));WorkerRoutes.action(w,t,a,Map.of(),new JsonArray(),()->t.add("survey",next));}
  static void spend(ServerWorld w,JsonObject t,WorkerEntity a,Map<String,Integer> cost,JsonObject next){WorkerRoutes.action(w,t,a,cost,new JsonArray(),()->t.add("survey",next));}
  public static void step(ServerWorld w,JsonObject town,WorkerEntity a){
    var t=active(w,a);if(t==null)throw new IllegalArgumentException("Choose an expedition with /livingvillages explore <worker> <objective> <bearing>");
    if(t.has("prepared"))throw new IllegalArgumentException(ServiceOrders.RECOVERY);
    var s=t.getAsJsonObject("survey");WorkerEngine.status(a,"Explorer "+WorkerRoutes.text(s,"stage"));String stage=WorkerRoutes.text(s,"stage");
    if(stage.equals("delivered"))throw new IllegalArgumentException("Explorer report delivered; read archive findings in Routes and supply orders");
    if(!FarmerOrders.housed(w,town,a))throw new IllegalArgumentException("Explorer needs an intact assigned home bed");
    if(stage.equals("preparing")&&!arrived(a,BlockPos.fromLong(t.getAsJsonArray("points").get(0).getAsLong()))){var start=BlockPos.fromLong(t.getAsJsonArray("points").get(0).getAsLong());if(!ExplorerMovement.occupies(a,start))throw new IllegalArgumentException("Explorer displaced from safe departure cell");walk(a,start);return;}WorkerRoutes.tool(a,ShovelItem.class);WorkerRoutes.supplies(a.pack(),Map.of("compass",1));book(w,a,t,s);
    if(stage.equals("preparing")){WorkerRoutes.supplies(a.pack(),Map.of("bread",1+2*(WorkerRoutes.number(s,"budget")/16),"torch",1+WorkerRoutes.number(s,"budget")/16,"paper",1,"ink_sac",1));var next=s.deepCopy();next.addProperty("stage","outbound");spend(w,t,a,Map.of("paper",1,"ink_sac",1),next);return;}
    var points=t.getAsJsonArray("points");var current=BlockPos.fromLong(points.get(points.size()-1).getAsLong());
    if(stage.equals("outbound")){
      if(s.has("pending")){var target=WorkerRoutes.point(s,"pending");String state=safe(w,target,a);
        if(!state.equals("walkable")){ExplorerMovement.stop(a);var next=s.deepCopy();next.remove("pending");next.addProperty("stage","returning");next.addProperty("cursor",points.size()-1);segment(next,current,target,state);change(w,t,next);return;}
        if(!arrived(a,target)){walk(a,target);return;}ExplorerMovement.stop(a);WorkerRoutes.action(w,t,a,Map.of(),new JsonArray(),()->{points.add(target.asLong());s.remove("pending");});return;
      }
      if(!arrived(a,current)){if(ExplorerMovement.occupies(a,current)){walk(a,current);return;}ExplorerMovement.stop(a);throw new IllegalArgumentException("Explorer displaced; bring it back to the last walked point");}
      int index=points.size()-1;
      if(WorkerRoutes.number(s,"sampled")!=index){var next=s.deepCopy();try{next.add("observations",ExplorerEvidence.retain(s.getAsJsonArray("observations"),observe(w,current,WorkerRoutes.text(s,"objective")),index));var projected=t.deepCopy();var content=next.deepCopy();content.addProperty("reportRevision",(s.has("reportRevision")?WorkerRoutes.number(s,"reportRevision"):0)+1);projected.add("survey",content);var slots=books(a.pack(),WorkerRoutes.text(t,"id"));if(slots.size()!=1)throw new IllegalArgumentException("Restore original report");ExplorerReport.updatedBook(a.pack().getStack(slots.get(0)),ExplorerReport.encode(ExplorerReport.build(projected,w.getRegistryKey().getValue().toString())));}catch(IllegalArgumentException ex){next=s.deepCopy();next.addProperty("stage","returning");next.addProperty("cursor",index);next.addProperty("reason","Native report or observation budget reached; earlier evidence retained");change(w,t,next);return;}next.addProperty("sampled",index);if(index%16==0)spend(w,t,a,Map.of("bread",1,"torch",1),next);else change(w,t,next);return;}
      var dest=SettlementRuntime.nearest(w,current,24);
      if(dest==null&&w.getEntitiesByClass(net.minecraft.entity.passive.VillagerEntity.class,new Box(current).expand(24),v->!(v instanceof WorkerEntity)).size()>=3)dest=SettlementRuntime.discover(w,current);
      if(dest!=null&&dest!=town){t.addProperty("to",WorkerRoutes.text(dest,"id"));t.addProperty("complete",true);var next=s.deepCopy();next.addProperty("stage","returning");next.addProperty("cursor",index);next.addProperty("reason","Physically reached a loaded settlement connection");change(w,t,next);return;}
      if(index>0&&index%48==0)WorkerRoutes.survey(w,town,a,t,current);
      if(index>=WorkerRoutes.number(s,"budget")){var next=s.deepCopy();next.addProperty("stage","returning");next.addProperty("cursor",index);next.addProperty("reason","Bounded objective completed; terrain beyond endpoint unknown");change(w,t,next);return;}
      var d=WorkerRoutes.CARDINAL[WorkerRoutes.number(t,"direction")];BlockPos target=null;boolean unknown=false;
      for(int dy:new int[]{0,1,-1}){var p=current.add(d[0],dy,d[1]);String state=safe(w,p,a);unknown|=state.equals("unknown");if(state.equals("walkable")){target=p;break;}}
      var next=s.deepCopy();if(target==null){next.addProperty("stage","returning");next.addProperty("cursor",index);segment(next,current,current.add(d[0],0,d[1]),unknown?"unknown":"blocked");}else next.addProperty("pending",target.asLong());change(w,t,next);return;
    }
    if(stage.equals("returning")){int cursor=WorkerRoutes.number(s,"cursor");var target=BlockPos.fromLong(points.get(cursor).getAsLong());String state=safe(w,target,a);
      if(!state.equals("walkable")){ExplorerMovement.stop(a);var next=s.deepCopy();var segment=new JsonObject();segment.addProperty("from",points.get(Math.min(points.size()-1,cursor+1)).getAsLong());segment.addProperty("to",target.asLong());segment.addProperty("state",state);if(!next.getAsJsonArray("segments").contains(segment)){next.getAsJsonArray("segments").add(segment);change(w,t,next);}throw new IllegalArgumentException("Return segment "+cursor+" "+state+"; repair/load the original path; pack and findings retained");}
      if(!arrived(a,target)){walk(a,target);return;}ExplorerMovement.stop(a);var next=s.deepCopy();if(cursor>0){next.addProperty("cursor",cursor-1);if(cursor%16==0)spend(w,t,a,Map.of("bread",1),next);else change(w,t,next);}else{next.addProperty("stage","delivery");change(w,t,next);}return;
    }
    var archive=WorkerRoutes.point(s,"archive");var departure=BlockPos.fromLong(points.get(0).getAsLong());
    if(!safe(w,departure,a).equals("walkable")){ExplorerMovement.stop(a);throw new IllegalArgumentException("Restore/load safe archive departure ground before delivery");}
    // Arrival on the previous return tick is not proof of arrival now: native motion can
    // still settle outside the strict center. Reapproach normally; never move the book early.
    if(!arrived(a,departure)){walk(a,departure);return;}ExplorerMovement.stop(a);
    if(!a.getBlockPos().isWithinDistance(archive,8))throw new IllegalArgumentException("Return physically to archive departure point");
    var out=NativeInventories.at(w,archive);if(out==null||GardenerOrders.approach(w,archive)==null)throw new IllegalArgumentException("Load/restore accessible archive storage");
    int slot=books(a.pack(),WorkerRoutes.text(t,"id")).get(0);
    var next=s.deepCopy();next.addProperty("stage","delivered");WorkerRoutes.action(w,t,a,Map.of(),new JsonArray(),()->t.add("survey",next),out,archive,slot);
  }
  static void segment(JsonObject s,BlockPos from,BlockPos to,String state){var row=new JsonObject();row.addProperty("from",from.asLong());row.addProperty("to",to.asLong());row.addProperty("state",state);s.getAsJsonArray("segments").add(row);}
  static String readiness(ServerWorld w,JsonObject town,WorkerEntity a){try{
    var t=active(w,a);if(t==null)throw new IllegalArgumentException("Choose an Explorer expedition");if(ServiceEngine.assigned(w,a)||!RouteNativeCustody.packAvailable(a)||t.has("prepared"))throw new IllegalArgumentException("Native operation is recovering or another order owns staff");if(!FarmerOrders.housed(w,town,a))throw new IllegalArgumentException("Restore Explorer home bed");WorkerRoutes.tool(a,ShovelItem.class);WorkerRoutes.supplies(a.pack(),Map.of("compass",1));var s=t.getAsJsonObject("survey");if(WorkerRoutes.text(s,"stage").equals("preparing")){WorkerRoutes.supplies(a.pack(),Map.of("bread",1+2*(WorkerRoutes.number(s,"budget")/16),"torch",1+WorkerRoutes.number(s,"budget")/16,"paper",1,"ink_sac",1));boolean book=false;for(int i=0;i<a.pack().size();i++)if(a.pack().getStack(i).isOf(Items.WRITABLE_BOOK))book=true;if(!book)throw new IllegalArgumentException("Carry an unassigned report book");}else if(books(a.pack(),WorkerRoutes.text(t,"id")).size()!=1)throw new IllegalArgumentException("Restore original report book");return null;
  }catch(IllegalArgumentException e){return e.getMessage();}}
  public static void show(net.minecraft.server.network.ServerPlayerEntity p,JsonObject town){
    var trails=new JsonArray();for(var raw:WorkerRoutes.rows(p.getServerWorld(),"trails")){var t=raw.getAsJsonObject();if(!t.get("from").equals(town.get("id"))||!t.has("survey"))continue;trails.add(t);
      var s=t.getAsJsonObject("survey");p.sendMessage(net.minecraft.text.Text.literal("Expedition "+WorkerRoutes.text(t,"id")+" · "+WorkerRoutes.text(s,"objective")+" · "+WorkerRoutes.text(s,"stage")+" · "+t.getAsJsonArray("points").size()+" walked points; beyond endpoint unknown · "+s.getAsJsonArray("segments")+" · walked "+t.getAsJsonArray("points").asList().stream().map(e->BlockPos.fromLong(e.getAsLong()).toShortString()).toList()+" · planned (not walked) "+(s.has("pending")?BlockPos.fromLong(s.get("pending").getAsLong()).toShortString():"none")),false);
    }
    for(var raw:ExplorerEvidence.reports(trails,true)){var r=raw.getAsJsonObject();p.sendMessage(net.minecraft.text.Text.literal("Delivered observation (not mined stock): "+r.get("type")+" at "+BlockPos.fromLong(r.get("at").getAsLong())+" · "+r.getAsJsonArray("evidence").size()+" retained expedition witnesses; read Routes for walked paths"),false);}
  }
  private ExplorerExpeditions(){}
}

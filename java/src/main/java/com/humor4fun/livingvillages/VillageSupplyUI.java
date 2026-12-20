package com.humor4fun.livingvillages;
import com.google.gson.*;
import java.util.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.*;
import net.minecraft.util.Formatting;
/** Edition-native clickable chat browser; all navigation is read only. */
public final class VillageSupplyUI {
  public static JsonObject boundTown(ServerPlayerEntity player,String id) {
    for(JsonElement e:SettlementState.get(player.getServerWorld()).towns){
      var town=e.getAsJsonObject();
      if(town.get("id").getAsString().equals(id)){
        if(!player.getBlockPos().isWithinDistance(SettlementRuntime.pos(town),128))throw new IllegalArgumentException("Return to the selected settlement to inspect its supply graph.");
        return town;
      }
    }
    throw new IllegalArgumentException("The selected settlement is unavailable.");
  }
  public static com.mojang.brigadier.builder.RequiredArgumentBuilder<net.minecraft.server.command.ServerCommandSource,String> arguments() {
    return net.minecraft.server.command.CommandManager.argument("supplyTown",com.mojang.brigadier.arguments.StringArgumentType.word())
        .then(net.minecraft.server.command.CommandManager.argument("supplyNode",com.mojang.brigadier.arguments.StringArgumentType.word())
          .then(net.minecraft.server.command.CommandManager.argument("supplyDirection",com.mojang.brigadier.arguments.StringArgumentType.word())
            .then(net.minecraft.server.command.CommandManager.argument("supplyPage",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,256))
              .executes(VillageSupplyUI::openBound))));
  }
  private static int openBound(com.mojang.brigadier.context.CommandContext<net.minecraft.server.command.ServerCommandSource> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
    var player=c.getSource().getPlayerOrThrow();
    try{
      show(player,boundTown(player,com.mojang.brigadier.arguments.StringArgumentType.getString(c,"supplyTown")),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"supplyNode"),com.mojang.brigadier.arguments.StringArgumentType.getString(c,"supplyDirection"),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"supplyPage"));
      return 1;
    }catch(IllegalArgumentException e){c.getSource().sendError(Text.literal(e.getMessage()));return 0;}
  }
  private static void text(ServerPlayerEntity p,String value){
    p.sendMessage(Text.literal(value),false);
  }
  private static void link(ServerPlayerEntity p,String town,String title,String selector,String direction,int page){
    String command="/livingvillages supply "+town+" "+selector+" "+direction+" "+page;
    p.sendMessage(Text.literal("["+title+"] ").formatted(Formatting.AQUA).styled(s->s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,command))),false);
  }
  public static void show(ServerPlayerEntity player,JsonObject town,String selector,String direction,int page){
    if(!town.get("id").getAsString().matches("[A-Za-z0-9_-]{1,80}"))throw new IllegalArgumentException("Invalid settlement identity");
    if(page<1)throw new IllegalArgumentException("Supply graph pages start at one");
    var graph=SettlementSupplyGraph.graph();
    var snapshot=SettlementSupplyGraph.observe(player.getServerWorld(),town);
    var states=SettlementSupplyGraph.evaluate(snapshot,graph);
    text(player,town.get("name").getAsString()+" · Supply graph · Read only");
    text(player,"[+] verified operational · [~] present/recorded · [-] absent. No construction unlocks; planned services never become operational merely because a building exists.");
    if(selector.equals("all")){
      for(JsonElement e:graph.getAsJsonArray("groups")){
        var g=e.getAsJsonObject();
        link(player,town.get("id").getAsString(),g.get("name").getAsString(),g.get("id").getAsString(),"building",1);
      }
      for(JsonElement e:graph.getAsJsonArray("cycles"))text(player,e.getAsJsonObject().get("explanation").getAsString());
      return;
    }
    Set<String> kinds=Set.of("building","profession","special","service","resource","equipment");
    List<JsonObject> entries=new ArrayList<>();
    boolean group=false;
    for(JsonElement e:graph.getAsJsonArray("groups"))if(e.getAsJsonObject().get("id").getAsString().equals(selector))group=true;
    if(group){
      if(!kinds.contains(direction))throw new IllegalArgumentException("Choose a supply node kind");
      for(JsonElement e:graph.getAsJsonArray("nodes")){
        var n=e.getAsJsonObject();
        if(n.get("group").getAsString().equals(selector)&&n.get("kind").getAsString().equals(direction))entries.add(n);
      }
      entries.sort(Comparator.comparingInt((JsonObject n)->n.get("order").getAsInt()).thenComparing(n->n.get("name").getAsString()));
      for(String kind:List.of("building","profession","special","service","resource","equipment"))link(player,town.get("id").getAsString(),"Show "+kind,selector,kind,1);
    }
    else{
      var n=SettlementSupplyGraph.node(selector);
      var state=states.getAsJsonObject(selector);
      text(player,n.get("name").getAsString()+" · "+(state.get("planned").getAsBoolean()?"PLANNED · ":"")+state.get("state").getAsString()+" · "+state.get("count").getAsInt()+" recorded/observed · "+state.get("operational").getAsInt()+" operational");
      if(selector.equals("role:explorer")||selector.equals("service:work:explorer")||selector.equals("service:explorer_surveys"))ExplorerExpeditions.show(player,town);
      if(n.has("description"))text(player,n.get("description").getAsString());
      if(n.has("issue"))text(player,"Proposed service; presence does not implement it.");
      if(n.has("requirements"))for(var e:n.getAsJsonObject("requirements").entrySet()){
        var labels=new ArrayList<String>();
        for(JsonElement value:e.getValue().getAsJsonArray())labels.add(value.getAsString());
        text(player,e.getKey()+": "+String.join("; ",labels));
      }
      for(JsonElement reason:state.getAsJsonArray("shortages"))text(player,reason.getAsString());
      if(!Set.of("upstream","downstream").contains(direction))throw new IllegalArgumentException("Choose upstream or downstream");
      for(JsonElement e:graph.getAsJsonArray("edges")){
        var edge=e.getAsJsonObject();
        String from=edge.get("from").getAsString(),to=edge.get("to").getAsString();
        if((direction.equals("upstream")?to:from).equals(selector))entries.add(SettlementSupplyGraph.node(direction.equals("upstream")?from:to));
      }
      link(player,town.get("id").getAsString(),"Browse upstream",selector,"upstream",1);
      link(player,town.get("id").getAsString(),"Browse downstream",selector,"downstream",1);
      link(player,town.get("id").getAsString(),"Back to economic group",n.get("group").getAsString(),n.get("kind").getAsString(),1);
      text(player,"Planned links are not implemented recipes. Stores remain freely accessible. Normal native work, inventory and safety checks still apply.");
    }
    int pages=Math.max(1,(entries.size()+7)/8);
    if(page>pages)throw new IllegalArgumentException("Unknown supply graph page");
    text(player,"Page "+page+"/"+pages+" · "+direction);
    for(int i=(page-1)*8;i<Math.min(page*8,entries.size());i++){
      var n=entries.get(i);
      var s=states.getAsJsonObject(n.get("id").getAsString());
      String mark=s.get("operational").getAsInt()>0?"[+]":s.get("count").getAsInt()>0?"[~]":"[-]";
      link(player,town.get("id").getAsString(),mark+" "+n.get("name").getAsString()+" · "+s.get("count").getAsInt()+" present / "+s.get("operational").getAsInt()+" operational",n.get("id").getAsString(),"upstream",1);
    }
    if(page>1)link(player,town.get("id").getAsString(),"Previous page",selector,direction,page-1);
    if(page<pages)link(player,town.get("id").getAsString(),"Next page",selector,direction,page+1);
    link(player,town.get("id").getAsString(),"Economic groups","all","building",1);
  }
  private VillageSupplyUI() {
  }
}

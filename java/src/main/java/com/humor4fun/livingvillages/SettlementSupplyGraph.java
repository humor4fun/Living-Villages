package com.humor4fun.livingvillages;
import com.google.gson.*;
import java.util.*;
import net.minecraft.entity.Entity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
/** Read-only observations. No inventory custody, save migration or construction policy changes. */
public final class SettlementSupplyGraph {
  private static JsonArray array(JsonObject o, String key) {
    return o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
  }
  private static String string(JsonObject o, String key, String fallback) {
    return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : fallback;
  }
  private static int count(JsonObject o, String key) {
    return o != null && o.has(key) ? Math.max(0, o.get(key).getAsInt()) : 0;
  }
  private static void increment(JsonObject o, String key) {
    o.addProperty(key, count(o, key) + 1);
  }
  private static boolean flag(JsonObject o, String key) {
    return o.has(key) && o.get(key).getAsBoolean();
  }
  public static JsonObject graph() {
    return NativeCatalog.index().getAsJsonObject("supplyGraph");
  }
  public static JsonObject node(String id) {
    for (JsonElement e : graph().getAsJsonArray("nodes"))
    if (e.getAsJsonObject().get("id").getAsString().equals(id)) return e.getAsJsonObject();
    throw new IllegalArgumentException("Unknown supply graph node");
  }
  private static Entity entity(ServerWorld world, String id) {
    try {
      return world.getEntity(UUID.fromString(id));
    }
    catch (IllegalArgumentException e) {
      return null;
    }
  }
  private static void service(JsonObject snapshot, String id, boolean ready, String reason, String member, String building) {
    var services = snapshot.getAsJsonObject("services");
    if (!services.has(id)) {
      var state = new JsonObject();
      state.addProperty("operational", 0);
      state.add("shortages", new JsonArray());
      state.add("members",new JsonArray());
      state.add("buildings",new JsonArray());
      services.add(id, state);
    }
    var state = services.getAsJsonObject(id);
    if (ready && member!=null) {
      if(!state.getAsJsonArray("members").contains(new JsonPrimitive(member)))state.getAsJsonArray("members").add(member);
      if(building!=null&&!state.getAsJsonArray("buildings").contains(new JsonPrimitive(building)))state.getAsJsonArray("buildings").add(building);
      state.addProperty("operational",state.getAsJsonArray("members").size());
    }
    else if (reason != null) state.getAsJsonArray("shortages").add(reason);
  }
  private static JsonObject member(JsonObject town, String uuid, String role, Entity entity) {
    var r = new JsonObject();
    r.addProperty("id", uuid);
    r.addProperty("role", role);
    r.addProperty("settlement", town.get("id").getAsString());
    r.addProperty("loaded", entity != null && entity.isAlive());
    r.addProperty("dead", entity != null && !entity.isAlive());
    return r;
  }
  private static boolean station(ServerWorld world,JsonObject town,JsonObject resident,WorkerEntity worker) {
    if(!resident.has("slot")||!worker.work.contains("station")||!worker.work.contains("stationType"))return false;
    BlockPos at=BlockPos.fromLong(worker.work.getLong("station"));
    if(!world.isChunkLoaded(at)||!Registries.BLOCK.getId(world.getBlockState(at).getBlock()).toString().equals(worker.work.getString("stationType")))return false;
    for(JsonElement e:array(town,"completed")){
      var building=e.getAsJsonObject();if(!resident.get("slot").getAsString().startsWith(building.get("file").getAsString()+":"))continue;
      JsonArray slots;try{slots=building.has("workplaces")?building.getAsJsonArray("workplaces"):NativeCatalog.template(NativeCatalog.byFile(building.get("file").getAsString())).getAsJsonArray("workplaces");}catch(IllegalArgumentException unavailable){continue;}
      for(JsonElement value:slots){var slot=value.getAsJsonObject();if(!slot.get("role").getAsString().equals(worker.role()))continue;var p=slot.getAsJsonObject("station");var expected=new BlockPos(building.get("x").getAsInt()+p.get("x").getAsInt(),building.get("y").getAsInt()+p.get("y").getAsInt(),building.get("z").getAsInt()+p.get("z").getAsInt());if(at.equals(expected)&&slot.get("stationType").getAsString().equals(worker.work.getString("stationType")))return true;}
    }
    return false;
  }
  private static String buildingId(JsonObject building) {
    if(building.has("id"))return NativeCatalog.canonicalType(building.get("id").getAsString());
    String file=building.get("file").getAsString();
    return NativeCatalog.canonicalType(file.contains("--")?file.substring(0,file.indexOf("--")):file);
  }
  private static Set<String> clinic(ServerWorld world, JsonObject town, WorkerEntity worker) {
    Set<String> ready=new HashSet<>();
    for (JsonElement e : array(town, "completed")) {
      var b = e.getAsJsonObject();
      if (!buildingId(b).equals("doctor")) continue;
      JsonArray slots;
      try {
        slots=b.has("workplaces")?b.getAsJsonArray("workplaces"):NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString())).getAsJsonArray("workplaces");
      }
      catch(IllegalArgumentException unavailable){
        continue;
      }
      for (JsonElement s : slots) {
        var slot = s.getAsJsonObject();
        if (!slot.get("role").getAsString().equals("healer")) continue;
        var p = slot.getAsJsonObject("station");
        var at = new BlockPos(b.get("x").getAsInt()+p.get("x").getAsInt(), b.get("y").getAsInt()+p.get("y").getAsInt(), b.get("z").getAsInt()+p.get("z").getAsInt());
        if (world.isChunkLoaded(at) && worker.getBlockPos().isWithinDistance(at, 8)
        && Registries.BLOCK.getId(world.getBlockState(at).getBlock()).toString().equals(slot.get("stationType").getAsString())) ready.add(b.get("file").getAsString()+":"+b.get("x")+","+b.get("y")+","+b.get("z"));
      }
    }
    return ready;
  }
  private static String requiredTool(String role) {
    return switch(role) {
      case "farmer" -> "hoe";
      case "miner" -> "mining_tool";
      case "lumberjack" -> "axe";
      case "town_guard", "raider", "caravan_guard" -> "sword";
      case "ranger" -> "bow";
      default -> "";
    }
    ;
  }
  private static boolean usableTool(ItemStack item, String role) {
    if (!NativeInventories.ordinary(item) || item.isDamageable() && item.getDamage() >= item.getMaxDamage()) return false;
    return switch(role) {
      case "farmer" -> item.getItem() instanceof HoeItem;
      case "miner" -> item.getItem() instanceof PickaxeItem || item.getItem() instanceof ShovelItem;
      case "lumberjack" -> item.getItem() instanceof AxeItem;
      case "town_guard", "raider", "caravan_guard" -> item.getItem() instanceof SwordItem;
      case "ranger" -> item.getItem() instanceof BowItem;
      default -> true;
    }
    ;
  }
  public static JsonObject observe(ServerWorld world, JsonObject town) {
    var s = new JsonObject();
    s.add("id", town.get("id"));
    s.addProperty("name", string(town,"name","Settlement"));
    s.addProperty("edition","java");
    for (String key : List.of("completed","unfinished","roster")) s.add(key,new JsonArray());
    for (String key : List.of("resources","equipment","services")) s.add(key,new JsonObject());
    for (JsonElement e : array(town,"completed")) {
      var b=e.getAsJsonObject();
      var n=new JsonObject();
      n.addProperty("id",buildingId(b));
      n.addProperty("key", b.get("file").getAsString()+":"+b.get("x")+","+b.get("y")+","+b.get("z"));
      n.add("settlement",town.get("id"));
      s.getAsJsonArray("completed").add(n);
    }
    if (town.has("project")) {
      var p=new JsonObject();
      var selected=new JsonObject();
      selected.add("file",town.get("project"));
      p.addProperty("id",buildingId(selected));
      s.getAsJsonArray("unfinished").add(p);
    }
    Map<String,Set<String>> equipmentMembers=new HashMap<>();
    List<Inventory> inventories=new ArrayList<>();
    Set<BlockPos> stores=new HashSet<>();
    Set<String> people=new HashSet<>();
    for (JsonElement e : array(town,"residents")) {
      var r=e.getAsJsonObject();
      String uuid=r.get("uuid").getAsString();
      if(uuid.equals(string(town,"builder",""))||!people.add(uuid))continue;
      Entity actor=entity(world,uuid);
      String role=string(r,"role", actor instanceof WorkerEntity w?w.role():"citizen");
      s.getAsJsonArray("roster").add(member(town,uuid,role,actor));
      if(actor==null)s.addProperty("resourceSurveyLimited",true);
      if (!(actor instanceof WorkerEntity worker) || !worker.isAlive() || !worker.role().equals(role)) continue;
      if(inventories.size()<96)inventories.add(worker.pack());
      else s.addProperty("resourceSurveyLimited",true);
      stores.addAll(WorkerEngine.stores(town,worker));
      boolean intact=station(world,town,r,worker);
      if(intact)equipmentMembers.computeIfAbsent("equipment:workstation:"+role,k->new HashSet<>()).add(Long.toString(worker.work.getLong("station")));
      boolean stock=intact&&worker.getOffers().stream().anyMatch(offer->!offer.isDisabled());
      service(s,"service:trade:"+role,stock,intact?"Native shop stock exhausted; restocking and payment remain native trade checks.":"Needs an intact assigned workstation.",uuid,null);
      if(role.equals("clerk")){boolean operational=false;String reason=null;try{ClerkService.ready(world,town,worker);operational=true;}catch(RuntimeException ex){reason=ex.getMessage();}service(s,"service:clerk_records",operational,reason,uuid,null);}
      if(role.equals("storekeeper")){
        boolean operational=false;String reason=null;
        try { StorekeeperService.ready(world,town,worker);operational=true; }
        catch(RuntimeException ex){reason=ex.getMessage();}
        service(s,"service:storekeeping",operational,reason,uuid,null);
        boolean pantryReady=false;String pantryReason="Explicitly assign household pantry and food targets; see /livingvillages pantries";
        try {
          StorekeeperService.credentials(world,town,worker);
          for(var raw:HouseholdPantries.rows(town)){
            var p=raw.getAsJsonObject();if(!HouseholdPantries.occupied(town,p)||p.getAsJsonArray("targets").isEmpty())continue;
            HouseholdPantries.homeReady(world,town,p);var counts=HouseholdPantries.counts(HouseholdPantries.inventory(world,p));boolean stocked=true;
            for(var value:p.getAsJsonArray("targets")){var target=value.getAsJsonObject();String item=target.get("item").getAsString();int missing=target.get("count").getAsInt()-counts.getOrDefault(item,0);if(missing>0){stocked=false;pantryReason="Pantry shortage: "+missing+" "+item+"; see pantry food orders";}}
            if(stocked){pantryReady=true;service(s,"service:household_pantry",true,null,uuid,p.get("home").getAsString().replace('@',':'));}
          }
        }catch(IllegalArgumentException ex){pantryReason=ex.getMessage();}
        if(!pantryReady)service(s,"service:household_pantry",false,pantryReason,uuid,null);

        if(operational)for(int i=0;i<3;i++)equipmentMembers.computeIfAbsent("equipment:profession:storekeeper:"+i,k->new HashSet<>()).add(uuid);
      }
      if(worker.role().equals("bath_attendant")) {
        boolean ready=BathhouseService.operational(world,worker);
        String building=null;
        if(r!=null&&r.has("slot"))for(var bathBuilding:array(town,"completed")){var b=bathBuilding.getAsJsonObject();if(b.get("file").getAsString().startsWith("bathhouse--")&&r.get("slot").getAsString().startsWith(b.get("file").getAsString()+":"))building=b.get("file").getAsString()+":"+b.get("x")+","+b.get("y")+","+b.get("z");}
        service(s,"service:bath_recovery",ready,ready?null:"Request a supplied bath with plain water bucket and white-wool towel beside an attended safe changing fixture",uuid,building);
      }
      if(role.equals("healer")){
        var clinics=clinic(world,town,worker);
        if(clinics.isEmpty())service(s,"service:clinic",false,"Healer must attend an intact completed clinic. Basic care stays free.",uuid,null);
        else for(String building:clinics)service(s,"service:clinic",true,null,uuid,building);
      }
      if(role.equals("gardener")){String reason=GardenerOrders.readiness(world,town,worker);service(s,"service:gardener_orders",reason==null,reason,uuid,null);}
      if(role.equals("miller")||role.equals("baker"))for(String recipe:role.equals("miller")?List.of(BakerRecipe.MILL):List.of(BakerRecipe.ID,BakerRecipe.FLOUR_BREAD)){
        boolean operational=false;String reason="Queue a "+recipe+" order; physical stock remains in linked stores";
        var order=ServiceEngine.orders(world,town).stream().filter(o->o.get("staff").getAsString().equals(uuid)&&o.get("service").getAsString().equals(recipe)&&!ServiceOrders.TERMINAL.contains(o.get("state").getAsString())).findFirst().orElse(null);
        if(order!=null)try{ServiceEngine.observeProcessing(world,order);operational=true;}catch(RuntimeException ex){reason=ex.getMessage();}
        String workBuilding=null;
        if(r.has("slot")){String file=r.get("slot").getAsString();int split=file.lastIndexOf(':');if(split>=0)file=file.substring(0,split);for(var value:array(town,"completed")){var building=value.getAsJsonObject();if(building.get("file").getAsString().equals(file))workBuilding=file+":"+building.get("x")+","+building.get("y")+","+building.get("z");}}
        service(s,"service:"+recipe,operational,reason,uuid,workBuilding);
        if(recipe.equals(BakerRecipe.MILL))service(s,"service:windmill_flour",operational,reason,uuid,workBuilding);
        if(recipe.equals(BakerRecipe.ID))service(s,"service:bakery_bread",operational,reason,uuid,workBuilding);
      }
      if(role.equals("farmer")){String reason=FarmerOrders.readiness(world,town,worker);service(s,"service:farmer_orders",reason==null,reason,uuid,null);}
      boolean tool=requiredTool(role).isEmpty(),space=false;
      for(int slot=0;slot<worker.pack().size();slot++){
        var item=worker.pack().getStack(slot);
        if(item.isEmpty())space=true;
        if(usableTool(item,role))tool=true;
      }
      if(role.equals("ranger"))tool=tool&&NativeInventories.count(worker.pack(),Items.ARROW)>0;
      if(!requiredTool(role).isEmpty()&&tool)equipmentMembers.computeIfAbsent("equipment:tool:"+requiredTool(role),k->new HashSet<>()).add(uuid);
      String status=worker.work.getString("status");
      boolean observed=List.of("Planting","Tending","Fed a pair","Cutting","Excavating","Advancing","Patrolling","Protecting","Defending").stream().anyMatch(status::startsWith);
      boolean site=worker.work.contains("site")&&world.isChunkLoaded(BlockPos.fromLong(worker.work.getLong("site"))) || Set.of("town_guard","ranger","raider","caravan_guard").contains(role);
      boolean needsOutput=Set.of("farmer","miner","lumberjack").contains(role);
      // Reuse the same read-only supported-order predicate as WorkerEngine.
      boolean reserved=ServiceEngine.assigned(world,worker);
      boolean ready=!reserved&&observed&&site&&tool&&(!needsOutput||space)&&!flag(town,"workersPaused")&&world.getTimeOfDay()%24000<12000;
      if(role.equals("explorer")){String why=ExplorerExpeditions.readiness(world,town,worker);service(s,"service:explorer_surveys",!reserved&&why==null&&status.startsWith("Explorer "),why==null?status:why,uuid,null);}
      service(s,"service:work:"+role,ready,reserved?"Assigned to a depot delivery; see Service orders.":!tool?"Supply a usable "+requiredTool(role)+(role.equals("ranger")?" and arrows":"")+" in this worker’s pack.":needsOutput&&!space?"Free output capacity in the worker pack.":status.isBlank()?"Awaiting a verified current field duty.":status,uuid,null);
    }
    for (JsonElement e:array(town,"stores"))stores.add(BlockPos.fromLong(e.getAsLong()));
    List<BlockPos> counted=new ArrayList<>();
    for(BlockPos pos:stores){
      if(inventories.size()>=96){
        s.addProperty("resourceSurveyLimited",true);
        break;
      }
      Inventory inv=NativeInventories.at(world,pos);
      if(inv==null){
        s.addProperty("resourceSurveyLimited",true);
        continue;
      }
      // A double chest is one native inventory. Conservatively avoid adjacent aliases;
      // an ambiguous adjacency makes the survey a lower bound rather than double counting.
      if(inv.size()>27&&counted.stream().anyMatch(p->p.getManhattanDistance(pos)==1)){
        s.addProperty("resourceSurveyLimited",true);
        continue;
      }
      counted.add(pos);
      inventories.add(inv);
    }
    int reads=0;
    for(Inventory inv:inventories)for(int slot=0;slot<inv.size();slot++){
      if(++reads>4096){
        s.addProperty("resourceSurveyLimited",true);
        break;
      }
      var stack=inv.getStack(slot);
      if(NativeInventories.ordinary(stack)&&(!stack.isDamageable()||stack.getDamage()<stack.getMaxDamage())){
        String id=Registries.ITEM.getId(stack.getItem()).toString();
        s.getAsJsonObject("resources").addProperty(id,count(s.getAsJsonObject("resources"),id)+stack.getCount());
      }
    }
    Set<String> clinicStations=new HashSet<>();
    for(JsonElement value:array(town,"completed")){var building=value.getAsJsonObject();if(!buildingId(building).equals("doctor"))continue;JsonArray slots;try{slots=building.has("workplaces")?building.getAsJsonArray("workplaces"):NativeCatalog.template(NativeCatalog.byFile(building.get("file").getAsString())).getAsJsonArray("workplaces");}catch(IllegalArgumentException unknown){continue;}for(JsonElement e:slots){var slot=e.getAsJsonObject();if(!slot.get("role").getAsString().equals("healer"))continue;var local=slot.getAsJsonObject("station");var pos=new BlockPos(building.get("x").getAsInt()+local.get("x").getAsInt(),building.get("y").getAsInt()+local.get("y").getAsInt(),building.get("z").getAsInt()+local.get("z").getAsInt());if(world.isChunkLoaded(pos)&&Registries.BLOCK.getId(world.getBlockState(pos).getBlock()).toString().equals(slot.get("stationType").getAsString()))clinicStations.add(Long.toString(pos.asLong()));}}
    equipmentMembers.put("equipment:clinic_station",clinicStations);for(var e:equipmentMembers.entrySet())s.getAsJsonObject("equipment").addProperty(e.getKey(),e.getValue().size());
    String builder=string(town,"builder","");
    if(!builder.isBlank()){
      var actor=entity(world,builder);
      s.getAsJsonArray("roster").add(member(town,builder,"builder",actor));
      service(s,"service:construction:builder",actor!=null&&actor.isAlive()&&actor.getCommandTags().contains("living_villages.builder"),"The settlement builder is unloaded or unavailable.",builder,null);
    }
    return s;
  }
  /** Shared normalized contract also used by the Bedrock pure evaluator and fixture tests. */
  public static JsonObject evaluate(JsonObject snapshot, JsonObject graph) {
    String town=snapshot.get("id").getAsString();
    var buildings=new JsonObject();
    var roles=new JsonObject();
    var loaded=new JsonObject();
    var pending=new JsonObject();
    var states=new JsonObject();
    Set<String> seen=new HashSet<>();
    Map<String,Set<String>> buildingKeys=new HashMap<>(),loadedMembers=new HashMap<>();
    for(JsonElement e:array(snapshot,"completed")){
      var b=e.getAsJsonObject();
      if(b.has("settlement")&&!b.get("settlement").getAsString().equals(town)||b.has("completed")&&!b.get("completed").getAsBoolean())continue;
      String key=string(b,"key",b.get("id").getAsString());
      if(seen.add(key)){
        String id=b.get("id").getAsString();
        increment(buildings,id);
        buildingKeys.computeIfAbsent(id,k->new HashSet<>()).add(key);
      }
    }
    for(JsonElement e:array(snapshot,"unfinished"))increment(pending,e.getAsJsonObject().get("id").getAsString());
    seen.clear();
    for(JsonElement e:array(snapshot,"roster")){
      var r=e.getAsJsonObject();
      if(!string(r,"settlement","").equals(town)||flag(r,"dead")||!seen.add(r.get("id").getAsString()))continue;
      String role=r.get("role").getAsString();
      increment(roles,role);
      if(flag(r,"loaded")){
        increment(loaded,role);
        loadedMembers.computeIfAbsent(role,k->new HashSet<>()).add(r.get("id").getAsString());
      }
    }
    var nodes=graph.getAsJsonArray("nodes");
    Map<String,JsonObject> byId=new HashMap<>();
    for(JsonElement e:nodes)byId.put(e.getAsJsonObject().get("id").getAsString(),e.getAsJsonObject());
    for(JsonElement e:nodes){
      var n=e.getAsJsonObject();
      if(!n.get("kind").getAsString().equals("service"))continue;
      String id=n.get("id").getAsString();
      var owner=byId.get(string(n,"owner",""));
      String role=string(n,"role",owner==null?"":string(owner,"key",""));
      int amount=owner!=null&&owner.get("kind").getAsString().equals("building")?count(buildings,owner.get("key").getAsString()):count(roles,role);
      int ready=0;
      Set<String> members=new HashSet<>(),operatingBuildings=new HashSet<>();
      var reasons=new JsonArray();
      boolean planned=flag(n,"planned");
      if(planned)reasons.add("Planned service — not implemented.");
      else{
        var edition=n.has("edition")?n.getAsJsonObject("edition"):byId.containsKey("role:"+role)?byId.get("role:"+role).getAsJsonObject("edition"):null;
        if(edition!=null&&!edition.get(snapshot.get("edition").getAsString()).getAsBoolean())reasons.add("This duty is not implemented in "+snapshot.get("edition").getAsString()+".");
        if(n.has("building")&&count(buildings,n.get("building").getAsString())==0)reasons.add("Needs a completed "+n.get("building").getAsString()+" in this settlement.");
        if(amount==0)reasons.add("No "+role+" in this settlement roster.");
        JsonObject observation=snapshot.getAsJsonObject("services");
        var observed=observation!=null&&observation.has(id)?observation.getAsJsonObject(id):null;
        if(reasons.isEmpty()&&observed!=null){
          for(JsonElement member:array(observed,"members"))if(loadedMembers.getOrDefault(role,Set.of()).contains(member.getAsString()))members.add(member.getAsString());
          if(n.has("building")){
            for(JsonElement building:array(observed,"buildings"))if(buildingKeys.getOrDefault(n.get("building").getAsString(),Set.of()).contains(building.getAsString()))operatingBuildings.add(building.getAsString());
            if(operatingBuildings.isEmpty())members.clear();
          }
          ready=members.size();
        }
        if(ready==0&&amount>0){
          if(observed!=null&&observed.has("shortages")&&!observed.getAsJsonArray("shortages").isEmpty())reasons.addAll(observed.getAsJsonArray("shortages"));
          else reasons.add("Not verified ready: inspect loaded staff, intact equipment and real supplies.");
        }
      }
      var state=state(amount,count(loaded,role),ready,planned,reasons);
      state.add("members",NativeCatalog.JSON.toJsonTree(members));
      state.add("buildings",NativeCatalog.JSON.toJsonTree(operatingBuildings));
      states.add(id,state);
    }
    for(JsonElement e:nodes){
      var n=e.getAsJsonObject();
      String id=n.get("id").getAsString();
      if(states.has(id))continue;
      String kind=n.get("kind").getAsString();
      int amount=0,ready=0,live=0;
      var reasons=new JsonArray();
      if(kind.equals("building")){
        String key=n.get("key").getAsString();
        amount=count(buildings,key);
        Set<String> readyKeys=new HashSet<>();
        for(JsonElement sid:array(n,"services"))for(JsonElement building:array(states.getAsJsonObject(sid.getAsString()),"buildings"))if(buildingKeys.getOrDefault(key,Set.of()).contains(building.getAsString()))readyKeys.add(building.getAsString());
        ready=readyKeys.size();
        if(amount==0)reasons.add("No completed "+n.get("name").getAsString()+" here."+(count(pending,key)>0?" Unfinished projects do not count as capacity.":""));
      }
      else if(kind.equals("profession")||kind.equals("special")){
        String key=n.get("key").getAsString();
        amount=count(roles,key);
        live=count(loaded,key);
        Set<String> readyPeople=new HashSet<>();
        for(JsonElement sid:array(n,"services"))for(JsonElement member:array(states.getAsJsonObject(sid.getAsString()),"members"))if(loadedMembers.getOrDefault(key,Set.of()).contains(member.getAsString()))readyPeople.add(member.getAsString());
        ready=readyPeople.size();
        if(n.has("edition")&&!n.get("edition").isJsonNull()&&!n.getAsJsonObject("edition").get(snapshot.get("edition").getAsString()).getAsBoolean())reasons.add("This role is not implemented in "+snapshot.get("edition").getAsString()+".");
        else if(amount==0)reasons.add("No assigned "+n.get("name").getAsString()+" in this settlement.");
        else if(live<amount)reasons.add((amount-live)+" recorded member(s) are unloaded; readiness is not assumed.");
      }
      else if(kind.equals("resource")){
        for(JsonElement item:array(n,"items"))amount+=count(snapshot.getAsJsonObject("resources"),item.getAsString());
        ready=flag(n,"planned")?0:amount;
        if(amount==0)reasons.add(flag(n,"planned")?"Planned output; no implemented producer.":"None observed in linked stores or managed packs. Construction credit and shop stock are separate.");
        if(flag(snapshot,"resourceSurveyLimited"))reasons.add("Supply survey is incomplete; counts are verified lower bounds.");
      }
      else if(kind.equals("equipment")){
        amount=count(snapshot.getAsJsonObject("equipment"),id);
        ready=flag(n,"planned")?0:amount;
        if(flag(n,"planned")||amount==0)reasons.add(flag(n,"planned")?"Planned equipment specification, not an implemented service.":"No verified usable equipment observation in this settlement.");
      }
      states.add(id,state(amount,live,ready,flag(n,"planned"),reasons));
    }
    return states;
  }
  private static JsonObject state(int count,int loaded,int operational,boolean planned,JsonArray reasons){
    var s=new JsonObject();
    s.addProperty("count",count);
    s.addProperty("loaded",loaded);
    s.addProperty("operational",operational);
    s.addProperty("state",operational>0?"operational":count>0?"present":"absent");
    s.addProperty("planned",planned);
    s.add("shortages",reasons);
    return s;
  }
  private SettlementSupplyGraph() {
  }
}

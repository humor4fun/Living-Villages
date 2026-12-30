package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.entity.Entity;
import net.minecraft.screen.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.*;
import net.minecraft.util.*;
import net.minecraft.util.hit.*;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;

public final class VillageWorkersUI {
  private static void link(ServerPlayerEntity p, String label, String command) {
    p.sendMessage(
        Text.literal(label)
            .formatted(Formatting.AQUA)
            .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))),
        false);
  }

  public static WorkerEntity worker(ServerPlayerEntity p, JsonObject t, int index) {
    if (index < 1 || index > t.getAsJsonArray("residents").size())
      throw new IllegalArgumentException("Unknown resident number");
    String id =
        t.getAsJsonArray("residents").get(index - 1).getAsJsonObject().get("uuid").getAsString();
    Entity e = p.getServerWorld().getEntity(UUID.fromString(id));
    if (!(e instanceof WorkerEntity w))
      throw new IllegalArgumentException("Worker is unloaded or unavailable");
    return w;
  }

  public static void show(ServerPlayerEntity p, JsonObject t) {
    p.sendMessage(
        Text.literal(t.get("name").getAsString() + " · Workers").formatted(Formatting.GOLD), false);
    int i = 0;
    for (JsonElement e : t.getAsJsonArray("residents")) {
      i++;
      try {
        var w = worker(p, t, i);
        link(
            p,
            i + ". " + w.getName().getString() + " · " + w.work.getString("status")
                + (w.role().equals("miner") ? " · " + WorkerMining.report(w) : ""),
            SettlementControls.residentCommand(w.getUuidAsString(), "roles 1"));
      } catch (IllegalArgumentException ex) {
        p.sendMessage(Text.literal(i + ". Resident is unloaded; assignment preserved."), false);
      }
    }
    link(p, "[Read role catalog]", "/livingvillages rolecatalog");
    link(p, "[Link communal storage: look at a chest first]", "/livingvillages storage");
    link(p, "[Pause/resume working professions]", "/livingvillages workpause");
    link(p, "[Storekeeper stock / categories / targets]", "/livingvillages stock");
    link(p,"[Household pantries / food requests]","/livingvillages pantries");
    services(p, t);
    p.sendMessage(
        Text.literal(
            "Use /livingvillages pack <number> near a worker, or /livingvillages storage <number>"
                + " to link personal storage. Crops: wheat, carrot, potato, beetroot. Patterns:"
                + " branch, gallery, straight."),
        false);
  }

  public static void gardenerStation(ServerPlayerEntity p, JsonObject town, int index) {
    var hit =
        p.getServerWorld()
            .raycast(
                new RaycastContext(
                    p.getEyePos(),
                    p.getEyePos().add(p.getRotationVec(1).multiply(6)),
                    RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE,
                    p));
    if (hit.getType() != HitResult.Type.BLOCK)
      throw new IllegalArgumentException("Look at a Gardener station within six blocks");
    GardenerOrders.assignStation(
        p.getServerWorld(), town, worker(p, town, index), hit.getBlockPos());
    p.sendMessage(Text.literal("Gardener station assigned; link storage and use gardenplot."),false);
  }

  public static void storekeeperStation(ServerPlayerEntity p, JsonObject town, int index) {
    var hit =
        p.getServerWorld()
            .raycast(
                new RaycastContext(
                    p.getEyePos(),
                    p.getEyePos().add(p.getRotationVec(1).multiply(6)),
                    RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE,
                    p));
    if (hit.getType() != HitResult.Type.BLOCK)
      throw new IllegalArgumentException("Look at a Storekeeper station within six blocks");
    StorekeeperService.assignStation(
        p.getServerWorld(), town, worker(p, town, index), hit.getBlockPos());
    stock(p, town);
  }

  public static void stock(ServerPlayerEntity p, JsonObject town) {
    int n = 0;
    for (var row : StorekeeperService.observe(p.getServerWorld(), town, null)) {
      p.sendMessage(
          Text.literal(
              (++n)
                  + ". "
                  + row.at().toShortString()
                  + " · "
                  + row.rule().get("category").getAsString()
                  + " · "
                  + (row.error() == null ? row.counts() : row.error())),
          false);
      for (var e : row.rule().getAsJsonArray("targets")) {
        var t = e.getAsJsonObject();
        int count = row.counts().getOrDefault(t.get("item").getAsString(), 0);
        p.sendMessage(
            Text.literal(
                t.get("item").getAsString()
                    + ": observed "
                    + (row.error() == null ? count : "unknown")
                    + ", shortage "
                    + (row.error() == null
                        ? Math.max(0, t.get("min").getAsInt() - count)
                        : "unknown")
                    + ", surplus "
                    + (row.error() == null
                        ? Math.max(0, count - t.get("max").getAsInt())
                        : "unknown")
                    + " (target "
                    + t.get("min")
                    + "–"
                    + t.get("max")
                    + ")"),
            false);
      }
    }
    p.sendMessage(
        Text.literal(
            "Live physical stock orders; no shop credit or reservation. /livingvillages"
                + " storecategory <store> <all|food|wood|stone|metal|equipment|other>;"
                + " /livingvillages storetarget <store> \"minecraft:wheat\" <minimum> <maximum>."
                + " Zero/zero removes target. Link public stores with /livingvillages storage and"
                + " the Storekeeper personal store with /livingvillages storage <worker>. Housed"
                + " staff attend their assigned intact station; keep both stores within eight"
                + " blocks. Whole stacks only; archive completed Service orders to renew history"
                + " capacity."),
        false);
  }

  public static void services(ServerPlayerEntity p, JsonObject town) {
    if (SettlementState.get(p.getServerWorld()).serviceOrders.asList().stream()
        .anyMatch(o -> !ServiceEngine.supported(o)))
      p.sendMessage(
          Text.literal(
              "Unsupported saved service records are paused and preserved. No original items will"
                  + " be recreated or moved."),
          false);
    p.sendMessage(
        Text.literal("Service orders · /livingvillages bakerybread, bakerycookies, bakerypie, bakerycake <worker> <slot>: one coal plus recipe ingredients in a reusable shulker. Intact smoker required."), false);
    p.sendMessage(
        Text.literal("Service orders · Milling: 3 wheat → 3 flour. Bread: 3 wheat or 3 flour → 1 bread."), false);
    link(p,"[Town Clerk ledger and shortages]","/livingvillages ledger");

    int n = 0;
    for (var o : ServiceEngine.orders(p.getServerWorld(), town)) {
      if(BakeryBatchRecipe.supports(o.get("service").getAsString()))p.sendMessage(Text.literal(BakeryBatchRecipe.description(o.get("service").getAsString())),false);
      n++;
      if(o.get("service").getAsString().equals(BakerRecipe.MILL))p.sendMessage(Text.literal(MillerService.report(p.getServerWorld(),o)),false);
      p.sendMessage(
          Text.literal(
              n
                  + ". "
                  + (o.has("customer") ? o.get("customer").getAsString()+" · " : "")
                  + o.get("service").getAsString()+" · "
                  + o.get("id").getAsString()
                  + " · "
                  + o.get("state").getAsString()
                  + " "
                  + o.get("progress").getAsInt()
                  + "/2 · "
                  + o.get("reason").getAsString()),
          false);
      p.sendMessage(
          Text.literal(
              "Staff "
                  + o.get("staff").getAsString()
                  + " · "
                  + BlockPos.fromLong(o.get("source").getAsLong()).toShortString()
                  + " slot "
                  + (o.get("slot").getAsInt() + 1)
                  + " → "
                  + BlockPos.fromLong(o.get("destination").getAsLong()).toShortString()
                  + (o.has("outputSlot") ? " reserved slot " + (o.get("outputSlot").getAsInt() + 1) : "")),
          false);
      link(
          p,
          "[Cancel before handoff]",
          "/livingvillages servicecancel " + o.get("id").getAsString());
      if (o.get("service").getAsString().equals(TailorRecipe.ID) && o.has("delivery"))
        link(p, "[Cancel and reclaim at original input]",
            "/livingvillages tailorreturn " + o.get("id").getAsString());
      if (Set.of("completed", "cancelled").contains(o.get("state").getAsString()))
        link(p, "[Archive]", "/livingvillages servicearchive " + o.get("id").getAsString());
    }
    var custody = ServiceCustody.journal(p.getServerWorld());
    long retained =
        custody.ids().stream().filter(id -> NativeCustody.terminal(custody.get(id))).count();
    p.sendMessage(
        Text.literal(
            "Native capacity: "
                + (custody.ids().size() - retained + custody.reservations().size())
                + " active/reserved, "
                + retained
                + " retained history / 256. History clears automatically with loaded original"
                + " receipt chunks; archive finished JSON history separately."),
        false);
    p.sendMessage(Text.literal("Tailor recovery: ordinary cancellation lets the original live Tailor walk back. To voluntarily cancel retained routed custody yourself, stand within four blocks of the original unlocked, loaded input chest/barrel and use /livingvillages tailorreturn <order>. Friendly-town service managers can reclaim original inputs into that same native container, with real empty capacity. Missing staff is not proof of death. A delivery already published is finalized without another refund."), false);
    p.sendMessage(
        Text.literal(
            "Tailor: /livingvillages tailororder <Tailor number> <carrier slot> <textile|bed|banner|bandage> <color> <plain|white_cross|black_border>. Craft a Tailor Carrier with 2 leather + 2 string and fill it using native inventory clicks; vanilla bundles remain supported. No experiments required for the carrier. Bed uses 3 matching wool + 3 oak planks, banner 6 matching wool + stick + pattern dye, textile 4 string + dye except white, bandage 1 white wool + 2 string for 2 non-healing materials. Keep the housed Tailor at its intact loom. Use /livingvillages millreserves <seeds> <emergency wheat> <flour target> before new milling orders (defaults 16/16/64). /livingvillages millorder <Miller number> <slot> mills 3 wheat to 3 flour at an intact registered windmill; /livingvillages flourbreadorder <Baker number> <slot> bakes 3 flour to 1 bread. /livingvillages bakeorder <Baker number> <slot 1–54> for one bread from 3 wheat, no fuel. Requires a housed Baker at an intact bakery workstation. /livingvillages serviceorder <worker> <slot 1–54> moves that personal-store slot"
                + " to the first communal store; staff must remain within eight blocks of both"
                + " accessible stores. Slot contents at handoff move intact. Trades and free clinic"
                + " care stay separate. Java custody waits for original loaded stores and empty"
                + " capacity; cancel pending custody to return it. Storage errors need"
                + " administrator repair. Legacy uncertain handoffs stay paused; preserve journals"
                + " and matching backups."),
        false);
  }

  public static void serviceAction(
      ServerPlayerEntity p, JsonObject town, String id, boolean archive) {
    var list = ServiceEngine.orders(p.getServerWorld(), town);
    var o =
        list.stream()
            .filter(order -> order.get("id").getAsString().equals(id))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown service order"));
    if (archive) {
      if (!Set.of("completed", "cancelled").contains(o.get("state").getAsString()))
        throw new IllegalArgumentException("Only completed or cancelled orders can be archived");
      ServiceEngine.archive(p.getServerWorld(),o);
    } else {
      if(o.get("service").getAsString().equals("household_pantry")){
        var retained=ServiceCustody.journal(p.getServerWorld()).get(id);
        if(retained!=null)HouseholdPantries.retire(p.getServerWorld(),town,retained.getString("pantry"));
      }
      ServiceOrders.cancel(o, next -> ServiceEngine.save(p.getServerWorld(), next));
    }

    ServiceCustody.reconcile(p.getServerWorld());
    services(p, town);
  }

  public static void roles(ServerPlayerEntity p, JsonObject t, int index, int page) {
    var w = worker(p, t, index);
    if(w.role().equals("rancher")) {
      p.sendMessage(Text.literal("Rancher: assign an intact home and a hay block, cauldron or barrel station. Stop one existing chest minecart inside a level enclosed 3–12 block paddock whose perimeter fits one chunk. Bring the Rancher into that chunk and stand within four blocks of the cart. /livingvillages ranchherd <worker> <min x y z> <max x y z> <cow|sheep|pig|chicken> <limit> <adult stock reserve> <feed reserve> explicitly registers the existing unnamed, unowned, unleashed species there. Supply the cart with real tools, buckets and species feed; it stays freely accessible. /livingvillages ranchorder <worker> <wool|milk|eggs|breed> <quantity>; ranchstatus and ranchcancel inspect/cancel orders. Paid breeding waits for native birth or love expiry; no feed refund or scripted offspring. ranchstatus also shows the durable custody UUID. Its original authorizer can use ranchrepair, ranchrecipient or ranchsettle with that UUID; ranchretire releases a fully settled herd, and ranchstaff <new worker> <custody UUID> assigns replacement housed staff. Actual cargo survives recipient or staff death."),false);
    }
    if(w.role().equals("farmer")) {
      p.sendMessage(Text.literal("Crop orders: /livingvillages farmfield <number> centers a new 5 by 5 field at your feet. Link a single field chest/barrel with storage <number>, then /livingvillages farmorder <number> wheat,carrot 24 24 false. Crops are comma-separated; arguments are native produce quota, seed reserve (0–64), repeat true/false. Same-chunk store and field, real hoe, water bucket, seeds, intact home and accessible storage required. Old crops drain naturally. Shop stock is separate."),false);
      if(w.work.getBoolean("cropOrders")) {
        var e=FarmerFieldCustody.get(p.getServerWorld(),BlockPos.fromLong(w.work.getLong("site")),w.getUuidAsString());
        if(!e.isEmpty())p.sendMessage(Text.literal(FarmerPlan.summary(FarmerOrders.plan(e))+(e.contains("pending")?" · Native output retained; inspect field and original store":"")),false);
      }
    }
    var jobs = NativeCatalog.index().getAsJsonArray("professions");
    int start = (page - 1) * 10;
    p.sendMessage(
        Text.literal(w.getName().getString() + " · Choose profession").formatted(Formatting.GOLD),
        false);
    link(
        p,
        "Resident / no work role",
        SettlementControls.residentCommand(w.getUuidAsString(), "assign citizen"));
    for (int i = start; i < Math.min(start + 10, jobs.size()); i++) {
      var j = jobs.get(i).getAsJsonObject();
      link(
          p,
          j.get("name").getAsString(),
          SettlementControls.residentCommand(
              w.getUuidAsString(), "assign " + j.get("id").getAsString()));
    }
    if (start + 10 < jobs.size())
      link(
          p,
          "[Next professions]",
          SettlementControls.residentCommand(w.getUuidAsString(), "roles " + (page + 1)));
  }

  public static void catalog(ServerPlayerEntity player, int page) {
    var roles = new ArrayList<JsonObject>();
    var catalog = NativeCatalog.roleCatalog().getAsJsonArray("roles");
    for (String kind : List.of("special", "profession"))
      for (JsonElement entry : catalog) {
        var role = entry.getAsJsonObject();
        if (role.get("kind").getAsString().equals(kind)) roles.add(role);
      }
    int pages = (roles.size() + 9) / 10;
    if (page < 1 || page > pages) throw new IllegalArgumentException("Unknown role catalog page");
    player.sendMessage(
        Text.literal("Role catalog — read only · " + page + "/" + pages).formatted(Formatting.GOLD),
        false);
    for (int i = (page - 1) * 10; i < Math.min(page * 10, roles.size()); i++) {
      var role = roles.get(i);
      player.sendMessage(
          Text.literal(
                  role.get("name").getAsString()
                      + " · "
                      + (role.get("mayorAssignable").getAsBoolean()
                          ? "Resident assignment"
                          : "Lifecycle-managed role"))
              .formatted(Formatting.AQUA),
          false);
      player.sendMessage(
          Text.literal(
              role.get("assignment").getAsString()
                  + " "
                  + role.getAsJsonObject("java").get("description").getAsString()),
          false);
    }
    if (page > 1) link(player, "[Previous roles]", "/livingvillages rolecatalog " + (page - 1));
    if (page < pages) link(player, "[Next roles]", "/livingvillages rolecatalog " + (page + 1));
  }

  public static void assign(ServerPlayerEntity p, JsonObject t, int index, String role) {
    if (!NativeCatalog.mayorAssignable(role))
      throw new IllegalArgumentException(
          "Choose Ordinary Resident or a resident profession. Builders, foremen and caravan crew"
              + " have separate membership.");
    var worker = worker(p, t, index);
    if (WorkerRoutes.reserved(p.getServerWorld(), worker.getUuidAsString()))
      throw new IllegalArgumentException("This resident is reserved by a travelling founding team");
    worker.role(role);
    var record = t.getAsJsonArray("residents").get(index - 1).getAsJsonObject();
    record.remove("slot");
    record.addProperty("manual", true);
    record.addProperty("role", role);
    SettlementState.get(p.getServerWorld()).checkpoint(p.getServerWorld());
    WorkerEngine.inspect(p, worker);
  }

  public static void pack(ServerPlayerEntity p, WorkerEntity worker) {
    if(MineCustody.pending(worker))throw new IllegalArgumentException("Finish retained mine custody first");
    if (!RouteNativeCustody.packAvailable(worker))
      throw new IllegalArgumentException(
          "Carried items are in checked private custody; finish recovery before opening this worker"
              + " pack");
    if (p.squaredDistanceTo(worker) > 36)
      throw new IllegalArgumentException("Walk within six blocks of this worker to open the pack");
    if (FactionCustody.busy(worker))
      p.sendMessage(
          Text.literal(
              "Only slots in this worker's pending faction transfer are reserved; other gear"
                  + " remains usable. Repair storage/restart to recover."),
          false);
    p.openHandledScreen(
        new SimpleNamedScreenHandlerFactory(
            (sync, inventory, player) ->
                new GenericContainerScreenHandler(
                    ScreenHandlerType.GENERIC_9X2, sync, inventory, worker.pack(), 2) {
                  @Override
                  public boolean canUse(net.minecraft.entity.player.PlayerEntity user) {
                    return worker.isAlive()
                        && RouteNativeCustody.packAvailable(worker)
                        && user.squaredDistanceTo(worker) <= 36;
                  }
                },
            worker.getName()));
  }

  public static void storage(ServerPlayerEntity p, JsonObject town, Integer index) {
    Vec3d start = p.getEyePos(), end = start.add(p.getRotationVec(1).multiply(6));
    var hit =
        p.getServerWorld()
            .raycast(
                new RaycastContext(
                    start,
                    end,
                    RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE,
                    p));
    if (hit.getType() != HitResult.Type.BLOCK
        || NativeInventories.at(p.getServerWorld(), hit.getBlockPos()) == null)
      throw new IllegalArgumentException("Look at a loaded chest or barrel within six blocks");
    BlockPos at = hit.getBlockPos();
    if (!at.isWithinDistance(SettlementRuntime.pos(town), 192))
      throw new IllegalArgumentException("Choose storage near this settlement");
    if(HouseholdPantries.isPantry(p.getServerWorld(),at))throw new IllegalArgumentException("Assigned household pantry: choose separate work/communal storage");
    if (index != null) {
      var staff=worker(p,town,index);
      if(Set.of("gardener","herbalist").contains(staff.role())&&GardenerOrders.assigned(p.getServerWorld(),staff))throw new IllegalArgumentException("Registered gardens retain their original recovery store");
      if(staff.role().equals("farmer")&&FarmerOrders.assigned(p.getServerWorld(),staff)&&staff.work.getLong("store")!=at.asLong())throw new IllegalArgumentException("Configured Farmer fields retain their original store; restore that chest/barrel rather than replacing the link");
      staff.work.putLong("store",at.asLong());
    }
    else {
      if (!town.has("stores")) town.add("stores", new JsonArray());
      var list = town.getAsJsonArray("stores");
      if (list.size() >= 8) throw new IllegalArgumentException("At most eight communal stores");
      if (!list.contains(new JsonPrimitive(at.asLong()))) list.add(at.asLong());
    }
    SettlementState.get(p.getServerWorld()).checkpoint(p.getServerWorld());
    p.sendMessage(
        Text.literal(
            "Linked real storage at "
                + at.toShortString()
                + ". Players may freely contribute or take supplies."),
        false);
  }

  private VillageWorkersUI() {}
}

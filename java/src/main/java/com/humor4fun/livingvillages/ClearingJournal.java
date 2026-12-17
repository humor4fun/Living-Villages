package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Private producer WAL; never overloads service-order JSON as native item authority. */
final class ClearingJournal {
  static final int LIMIT = 64;
  private final Path path;
  private final ClearingPages pages;
  private NbtCompound root;
  private boolean poisoned;
  private final CustodyJournal.IOHook hook;

  ClearingJournal(Path path, CustodyJournal.IOHook hook) throws IOException {
    this.path = path; this.hook = hook; this.pages=new ClearingPages(path,hook);
    var marker = path.resolveSibling(path.getFileName() + ".initialized");
    if (!Files.exists(path)) {
      if (Files.exists(marker)) throw new IOException("Clearing WAL missing; preserve chunks and restore coherent backup");
      CustodyJournal.createDirectoriesChecked(path.getParent());
      Files.createFile(marker);
      try (var channel = java.nio.channels.FileChannel.open(marker, StandardOpenOption.WRITE)) { channel.force(true); }
      CustodyJournal.forceDirectory(path.getParent());
      var first = new NbtCompound();
      first.putInt("version", 1); first.putLong("next", 1); first.put("operations", new NbtCompound()); first.put("orders", new NbtCompound());
      CustodyJournal.write(path, first, hook);
    } else if (!Files.exists(marker)) throw new IOException("Clearing authority marker missing; preserve WAL");
    root = readState(CustodyJournal.read(path));
    validate(root);
  }

  private NbtCompound readState(NbtCompound raw) throws IOException {
    var decoded=raw.copy();var operations=decoded.getCompound("operations");
    for(String id:Set.copyOf(operations.getKeys())) {
      var entry=operations.getCompound(id);
      if(entry.contains("page",8)) {
        var payload=pages.operation(entry.getString("page"));
        if(!payload.getString("id").equals(id)||!payload.contains("record",10))throw new IOException("Wrong native operation page");
        operations.put(id,payload.getCompound("record"));
      }
    }
    var orders=decoded.getCompound("orders");
    for(String id:Set.copyOf(orders.getKeys())){var entry=orders.getCompound(id);if(entry.contains("page",8)){var payload=pages.operation(entry.getString("page"));if(!payload.containsUuid("order")||!payload.getUuid("order").toString().equals(id)||!payload.contains("plan",10))throw new IOException("Wrong native plan page");orders.put(id,payload.getCompound("plan"));}}
    return decoded;
  }

  private NbtCompound writeState(NbtCompound next,NbtCompound previous) throws IOException {
    var encoded=next.copy();var operations=encoded.getCompound("operations");
    for(String id:Set.copyOf(operations.getKeys())) {
      var old=previous.getCompound("operations").getCompound(id);var descriptor=new NbtCompound();
      if(old.contains("page",8)&&root.getCompound("operations").getCompound(id).equals(operations.getCompound(id)))descriptor=old.copy();
      else {var payload=new NbtCompound();payload.putString("id",id);payload.put("record",operations.getCompound(id).copy());descriptor.putString("page",pages.putOperation(id,payload));}
      operations.put(id,descriptor);
    }
    var orders=encoded.getCompound("orders");
    for(String id:Set.copyOf(orders.getKeys())){var old=previous.getCompound("orders").getCompound(id);var descriptor=new NbtCompound();
      if(old.contains("page",8)&&root.getCompound("orders").getCompound(id).equals(orders.getCompound(id)))descriptor=old.copy();
      else{var payload=new NbtCompound();payload.putUuid("order",UUID.fromString(id));payload.put("plan",orders.getCompound(id).copy());descriptor.putString("page",pages.putOperation("plan:"+id,payload));}orders.put(id,descriptor);
    }
    return encoded;
  }

  static void validate(NbtCompound root) throws IOException {
    if (root.getInt("version") != 1 || !root.contains("version", 3) || !root.contains("next", 4)
        || root.getLong("next") < 1 || !root.contains("operations", 10)
        || root.getCompound("operations").getSize() > LIMIT || !root.contains("orders", 10)
        || root.getCompound("orders").getSize() > LIMIT) throw new IOException("Unsupported clearing WAL; preserve raw data");
    if(root.contains("garbageOperations")&&!root.contains("garbageOperations",9))throw new IOException("Unsupported native page retirement queue");
    for(var raw:root.getList("garbageOperations",10)){var job=(NbtCompound)raw;if(!job.getString("manifest").matches("[0-9a-f]{64}")||!job.contains("total",3)||job.getInt("total")<1||!job.contains("cursor",3)||job.getInt("cursor")<0||job.getInt("cursor")>job.getInt("total")||job.contains("pending")&&!job.getString("pending").matches("[0-9a-f]{64}"))throw new IOException("Invalid native page retirement cursor");}
    for (String order : root.getCompound("orders").getKeys()) {
      try { UUID.fromString(order); } catch (IllegalArgumentException ex) { throw new IOException("Invalid frozen order UUID", ex); }
      var plan = root.getCompound("orders").getCompound(order);
      if (!plan.contains("cells", 10) || !plan.contains("used", 10) || plan.getCompound("cells").isEmpty()
          || plan.getCompound("cells").getSize() > ClearingOrders.LIMIT) throw new IOException("Invalid frozen plan authority");
      if(plan.contains("surveyRoot")) {
        if(!plan.contains("surveyRoot",8)||!plan.getString("surveyRoot").matches("[0-9a-f]{64}")||!plan.contains("surveyCount",3)||plan.getInt("surveyCount")<1||!plan.contains("surveyFrozen",3)||plan.getInt("surveyFrozen")<1||plan.getInt("surveyFrozen")>plan.getInt("surveyCount")||plan.getInt("batch")>=plan.getInt("surveyFrozen"))throw new IOException("Invalid paged native survey authority");
      }
      if (plan.contains("sequence")) {
        var sequence = plan.getLongArray("sequence"); var unique = new HashSet<Long>();
        if (!plan.contains("sequence", 12) || sequence.length != plan.getCompound("cells").getSize()
            || !plan.contains("progress", 3) || plan.getInt("progress") < 0 || plan.getInt("progress") > sequence.length
            || !plan.contains("batch", 3) || plan.getInt("batch") < 0 || !plan.contains("binding", 8) || plan.getString("binding").isEmpty()) throw new IOException("Invalid native batch progress");
        for (long at : sequence) if (!unique.add(at) || !plan.getCompound("cells").contains(Long.toString(at))) throw new IOException("Invalid native batch sequence");
      }
      if (plan.contains("survey")) {
        if (!plan.contains("survey",9)) throw new IOException("Unsupported frozen survey geometry");
        var batches=plan.getList("survey",9);int selected=plan.getInt("batch");var seen=new HashSet<Long>();
        if (batches.isEmpty() || selected<0 || selected>=batches.size()) throw new IOException("Invalid frozen survey batch");
        for (int batch=0;batch<batches.size();batch++) {
          var cells=(NbtList)batches.get(batch);if(cells.isEmpty()||cells.size()>ClearingOrders.LIMIT)throw new IOException("Invalid frozen survey segment");
          for(var raw:cells) {
            if(!(raw instanceof NbtCompound c)||!c.contains("pos",4)||!seen.add(c.getLong("pos"))||!c.contains("before",8)
                ||!Set.of("terrain","tree").contains(c.getString("kind"))||!Set.of("pickaxe","shovel","axe").contains(c.getString("tool")))throw new IOException("Invalid frozen survey cell");
          }
        }
        var active=(NbtList)batches.get(selected);var sequence=plan.getLongArray("sequence");
        if(active.size()!=sequence.length)throw new IOException("Native survey/sequence differs");
        for(int n=0;n<sequence.length;n++){var c=active.getCompound(n);if(c.getLong("pos")!=sequence[n]||!c.getString("before").equals(plan.getCompound("cells").getString(Long.toString(sequence[n]))))throw new IOException("Native current batch differs from frozen survey");}
      }
      for (String cell : plan.getCompound("cells").getKeys()) {
        try { if (!Long.toString(Long.parseLong(cell)).equals(cell)) throw new IOException("Noncanonical frozen cell"); }
        catch (NumberFormatException ex) { throw new IOException("Invalid frozen cell", ex); }
        if (!plan.getCompound("cells").contains(cell, 8) || plan.getCompound("cells").getString(cell).isEmpty()
            || plan.getCompound("cells").getString(cell).length() > 2048) throw new IOException("Unsupported frozen state signature");
      }
      for (String cell : plan.getCompound("used").getKeys()) {
        String id = plan.getCompound("used").getString(cell);
        try { if (!plan.getCompound("cells").contains(cell) || !id.matches("clearing:[1-9][0-9]*")
            || Long.parseLong(id.substring(9)) >= root.getLong("next")) throw new IOException("Invalid frozen cell issuance"); }
        catch (NumberFormatException ex) { throw new IOException("Invalid frozen cell issuance", ex); }
      }
    }
    for (var id : root.getCompound("operations").getKeys()) {
      try {
        if (!id.matches("clearing:[1-9][0-9]*") || Long.parseLong(id.substring(9)) >= root.getLong("next")) throw new IOException("Unissued clearing operation");
      } catch (NumberFormatException ex) { throw new IOException("Invalid clearing issuance", ex); }
      var r = root.getCompound("operations").getCompound(id);
      if (r.getInt("version") != 1 || !r.containsUuid("order") || !r.containsUuid("worker")
          || !r.contains("source", 4) || !r.contains("tool", 10) || !r.contains("toolSlot", 3)
          || r.getInt("toolSlot") < 0 || r.getInt("toolSlot") >= 18
          || !Set.of("issued", "tool", "evaluated", "source", "settling", "done", "aborted").contains(r.getString("phase")))
        throw new IOException("Unsupported clearing native operation; preserve raw record");
      try { NativeCustody.requireAddress(r.getCompound("output")); }
      catch (RuntimeException ex) { throw new IOException("Invalid physical clearing destination", ex); }
      if(r.contains("capacity")) {
        if(!r.contains("capacity",9)||r.getList("capacity",10).size()!=r.getCompound("rewards").getList("loot",10).size()+1)throw new IOException("Invalid native output capacity reservation");
        var slots=new HashSet<Integer>();var indices=new HashSet<Integer>();for(var raw:r.getList("capacity",10)){
          var c=(NbtCompound)raw;try{NativeCustody.requireAddress(c);}catch(RuntimeException ex){throw new IOException("Invalid reserved native slot",ex);}
          if(c.getLong("pos")!=r.getCompound("output").getLong("pos")||!c.getUuid("store").equals(r.getCompound("output").getUuid("store"))||!slots.add(c.getInt("slot"))||!c.contains("index",3)||!indices.add(c.getInt("index"))||c.getInt("index")<0||c.getInt("index")>=r.getList("capacity",10).size())throw new IOException("Native capacity identity differs");
        }
      }
      var plan = root.getCompound("orders").getCompound(r.getUuid("order").toString());
      String cell = Long.toString(r.getLong("source"));
      if (!plan.getCompound("used").getString(cell).equals(id) || !plan.getCompound("cells").getString(cell).equals(r.getString("before")))
        throw new IOException("Operation does not match its checked frozen cell");
    }
  }

  private void commit(NbtCompound next) throws IOException {
    if (poisoned) throw new IOException("Clearing WAL failed; repair and restart before writes");
    try {
      var previous=CustodyJournal.read(path);
      if (!readState(previous).equals(root)) throw new IOException("Clearing authority changed outside writer");
      validate(next);
      var encoded=writeState(next,previous);
      var retained=new HashSet<String>();for(String table:List.of("operations","orders"))for(String id:encoded.getCompound(table).getKeys())retained.add(encoded.getCompound(table).getCompound(id).getString("page"));
      var garbage=next.getList("garbageOperations",10).copy();
      for(String table:List.of("operations","orders"))for(String id:previous.getCompound(table).getKeys()) {
        String old=previous.getCompound(table).getCompound(id).getString("page");
        if(!old.isEmpty()&&!retained.contains(old)){var job=new NbtCompound();job.putString("manifest",old);job.putInt("total",pages.operationRefs(old).size());job.putInt("cursor",0);garbage.add(job);}
      }
      if(!garbage.isEmpty()){next.put("garbageOperations",garbage);encoded.put("garbageOperations",garbage.copy());}
      CustodyJournal.write(path, encoded, hook);
      hook.boundary("committed-read", false);
      if (!CustodyJournal.read(path).equals(encoded) || !readState(encoded).equals(next)) throw new IOException("Committed clearing authority readback differs");
      hook.boundary("committed-read", true);
      root = next;
    } catch (IOException | RuntimeException ex) { poisoned = true; throw ex; }
  }

  String issue(UUID order, UUID worker, BlockPosData source, int toolSlot, NbtCompound exactTool, NbtCompound output) throws IOException {
    var next = root.copy(); var operations = next.getCompound("operations");
    var plans = next.getCompound("orders"); var plan = plans.getCompound(order.toString());
    if (!plans.contains(order.toString()) || !plan.getCompound("cells").contains(Long.toString(source.position()))
        || !plan.getCompound("cells").getString(Long.toString(source.position())).equals(source.state())) throw new IOException("No checked authority for this frozen order/cell");
    String cellKey = Long.toString(source.position());
    if (plan.getCompound("used").contains(cellKey)) {
      String previous = plan.getCompound("used").getString(cellKey);
      if (operations.contains(previous)) return previous;
      throw new IOException("This native clearing cell is irrevocably retired; stale JSON cannot reissue it");
    }
    if (operations.getSize() >= LIMIT || next.getLong("next") == Long.MAX_VALUE) throw new IOException("Settle retained clearing operations to renew bounded capacity");
    for (String id : operations.getKeys()) {
      var r = operations.getCompound(id);
      if (r.getUuid("order").equals(order) && r.getLong("source") == source.position()) return id;
      if (r.getUuid("worker").equals(worker) && !Set.of("done", "aborted").contains(r.getString("phase"))) throw new IOException("Worker already has private clearing custody");
    }
    String id = "clearing:" + next.getLong("next");
    next.putLong("next", next.getLong("next") + 1);
    var r = new NbtCompound(); r.putInt("version", 1); r.putUuid("order", order); r.putUuid("worker", worker);
    r.putLong("source", source.position()); r.putString("before", source.state()); r.putInt("toolSlot", toolSlot);
    r.put("tool", exactTool.copy()); r.put("output", output.copy()); r.putString("phase", "issued"); r.putBoolean("issueStarted", false); operations.put(id, r);
    var used = plan.getCompound("used").copy(); used.putString(cellKey, id); plan.put("used", used);
    commit(next); return id;
  }

  /** Called only for a newly reviewed UUID, not to recover or adopt independently restored JSON. */
  void authorize(UUID order, Map<Long, String> frozenCells) throws IOException {
    if (frozenCells.isEmpty() || frozenCells.size() > ClearingOrders.LIMIT) throw new IOException("Invalid frozen clearing authority");
    if(!terminal(order).isEmpty())throw new IOException("Native order is terminal; stale JSON cannot reopen it");
    var next = root.copy(); var plans = next.getCompound("orders");
    if (plans.contains(order.toString()) || plans.getSize() >= LIMIT) throw new IOException("Order already authorized or native plan budget full");
    var plan = new NbtCompound(); var cells = new NbtCompound();
    frozenCells.forEach((at, before) -> cells.putString(Long.toString(at), before));
    plan.put("cells", cells); plan.put("used", new NbtCompound()); plans.put(order.toString(), plan); commit(next);
  }

  boolean activeOrder(UUID order){return root.getCompound("orders").contains(order.toString());}
  NbtCompound plan(UUID order) { return root.getCompound("orders").getCompound(order.toString()).copy(); }

  /** Idempotent startup admission, bound to the exact design and monotonic batch. */
  void authorizeBatch(UUID order, String binding, int batch, Map<Long, String> frozenCells) throws IOException {
    if (frozenCells.isEmpty() || frozenCells.size() > ClearingOrders.LIMIT || batch < 0) throw new IOException("Invalid frozen batch");
    if(!terminal(order).isEmpty())throw new IOException("Native order is terminal; stale JSON cannot reopen it");
    var old = plan(order); var cells = new NbtCompound(); frozenCells.forEach((at, state) -> cells.putString(Long.toString(at), state));
    if (old.getBoolean("cancelled")) throw new IOException("Native order is cancelled; stale JSON cannot reopen it");
    if (!old.isEmpty() && old.getInt("batch") == batch) {
      if (!old.getString("binding").equals(binding) || !old.getCompound("cells").equals(cells)) throw new IOException("Frozen batch differs from native authority");
      return;
    }
    if (!old.isEmpty()) {
      if (!old.getString("binding").equals(binding) || batch != old.getInt("batch") + 1
          || old.getInt("progress") != old.getLongArray("sequence").length) throw new IOException("Previous batch not durably complete");
      for (String id : ids()) if (get(id).getUuid("order").equals(order)) throw new IOException("Retire settled previous batch before continuation");
    } else if (batch != 0) throw new IOException("Missing original native batch authority");
    if(old.contains("surveyRoot",8)) {
      var frozen=surveyBatch(order,batch);var expected=new LinkedHashMap<Long,String>();for(var raw:frozen){var c=(NbtCompound)raw;expected.put(c.getLong("pos"),c.getString("before"));}
      if(!new ArrayList<>(expected.entrySet()).equals(new ArrayList<>(frozenCells.entrySet())))throw new IOException("Next native batch differs from immutable survey");
    }
    var next = root.copy(); var plans = next.getCompound("orders");
    if (old.isEmpty() && plans.getSize() >= LIMIT) throw new IOException("Native order capacity exhausted");
    var p = new NbtCompound(); p.put("cells", cells); p.put("used", new NbtCompound()); p.putString("binding", binding);
    if (old.contains("survey", 9)) p.put("survey", old.getList("survey", 9).copy());
    for(String key:List.of("surveyRoot","surveyCount","surveyFrozen"))if(old.contains(key))p.put(key,old.get(key).copy());
    p.putInt("batch", batch); p.putInt("progress", 0); p.putLongArray("sequence", frozenCells.keySet().stream().mapToLong(Long::longValue).toArray());
    plans.put(order.toString(), p); commit(next);
  }

  /** Retain immutable batch geometry independently of settlement JSON save timing. */
  void freezeSurvey(UUID order, NbtList survey) throws IOException {
    var p = plan(order);
    if (p.contains("survey", 9)) {
      if (!p.getList("survey", 9).equals(survey)) throw new IOException("Native frozen survey differs");
      return;
    }
    if (p.isEmpty() || p.getInt("batch") != 0 || p.getInt("progress") != 0 || !p.getCompound("used").isEmpty()) throw new IOException("Cannot adopt geometry after native execution");
    if (survey.isEmpty()) throw new IOException("Empty frozen batch geometry");
    var next=root.copy();next.getCompound("orders").getCompound(order.toString()).put("survey",survey.copy());commit(next);
  }

  /** One bounded immutable survey segment; publication precedes its checked root pointer. */
  void freezeBatch(UUID order,int index,int count,NbtList cells) throws IOException {
    var p=plan(order);if(p.isEmpty()||index<0||index>=count||cells.isEmpty()||cells.size()>ClearingOrders.LIMIT)throw new IOException("Invalid immutable survey segment");
    if(p.contains("surveyCount")&&p.getInt("surveyCount")!=count)throw new IOException("Frozen survey count changed");
    var payload=new NbtCompound();payload.putUuid("order",order);payload.putString("binding",p.getString("binding"));payload.putInt("index",index);payload.put("cells",cells.copy());
    var unique=new HashSet<Long>();
    for(var raw:cells){if(!(raw instanceof NbtCompound c)||!c.contains("pos",4)||!unique.add(c.getLong("pos"))||c.getString("before").isEmpty()||c.getString("before").length()>2048||!Set.of("terrain","tree").contains(c.getString("kind"))||!Set.of("axe","pickaxe","shovel").contains(c.getString("tool")))throw new IOException("Invalid frozen native cell page");}
    if(index==p.getInt("batch")){var sequence=p.getLongArray("sequence");if(sequence.length!=cells.size())throw new IOException("Current frozen sequence differs");for(int n=0;n<sequence.length;n++)if(sequence[n]!=cells.getCompound(n).getLong("pos")||!p.getCompound("cells").getString(Long.toString(sequence[n])).equals(cells.getCompound(n).getString("before")))throw new IOException("Frozen cell signature changed");}
    String existing=pages.get(p.getString("surveyRoot"),index);
    if(!existing.isEmpty()){if(!pages.operation(existing).equals(payload))throw new IOException("Frozen survey segment changed");return;}
    if(index!=p.getInt("surveyFrozen"))throw new IOException("Survey segments must freeze in sequence");
    var replaced=pages.indexPath(p.getString("surveyRoot"),index);
    String digest=pages.putOperation("survey:"+order+":"+index,payload);String updated=pages.set(p.getString("surveyRoot"),index,digest,order);
    var next=root.copy();var target=next.getCompound("orders").getCompound(order.toString());target.putString("surveyRoot",updated);target.putInt("surveyCount",count);target.putInt("surveyFrozen",index+1);commit(next);
    for(String old:replaced)try{pages.forgetSurvey(old,order);}catch(IOException cleanup){LivingVillages.LOGGER.warn("Inert clearing index revision waits: {}",cleanup.getMessage());}
  }

  NbtList surveyBatch(UUID order,int index) throws IOException {
    var p=plan(order);
    if(p.contains("survey",9))return ((NbtList)p.getList("survey",9).get(index)).copy();
    if(index<0||index>=p.getInt("surveyFrozen"))throw new IOException("Unfrozen native survey segment");
    var payload=pages.operation(pages.get(p.getString("surveyRoot"),index));
    if(!payload.containsUuid("order")||!payload.getUuid("order").equals(order)||payload.getInt("index")!=index||!payload.getString("binding").equals(p.getString("binding")))throw new IOException("Wrong immutable native survey page");
    return payload.getList("cells",10).copy();
  }

  NbtCompound terminal(UUID order) throws IOException {return pages.terminalReceipt(order);}

  /** Terminal UUID receipts are tiny disk shards, freeing the bounded active-plan table. */
  void finishOrder(UUID order,String state) throws IOException {
    for(String id:ids())if(get(id).getUuid("order").equals(order))throw new IOException("Native operation still holds physical obligations");
    var p=plan(order);if(p.isEmpty())return;
    var receipt=new NbtCompound();receipt.putInt("version",1);receipt.putUuid("order",order);receipt.putString("state",state);receipt.putString("binding",p.getString("binding"));
    receipt.putLong("issuedBefore",root.getLong("next"));
    var previous=terminal(order);if(!previous.isEmpty()){if(!previous.getString("state").equals(state)||!previous.getString("binding").equals(p.getString("binding")))throw new IOException("Terminal order state differs");receipt=previous;}
    pages.finish(order,receipt);
    var next=root.copy();next.getCompound("orders").remove(order.toString());
    if(!p.getString("surveyRoot").isEmpty()) {
      var gc=next.getList("garbage",10).copy();var job=new NbtCompound();var stack=new NbtList();stack.add(NbtString.of(p.getString("surveyRoot")));job.putUuid("order",order);job.put("stack",stack);gc.add(job);next.put("garbage",gc);
    }
    commit(next);
  }

  /** At most budget page retirements; durable traversal state precedes every unlink. */
  void maintain(int budget) throws IOException {
    for(int n=0;n<budget;n++) {
      var operationGc=root.getList("garbageOperations",10);
      if(!operationGc.isEmpty()) {
        var next=root.copy();var jobs=next.getList("garbageOperations",10);var job=jobs.getCompound(0);
        if(job.getInt("cursor")>=job.getInt("total")){jobs.remove(0);commit(next);continue;}
        var retained=new HashSet<String>();var raw=CustodyJournal.read(path);
        for(String table:List.of("operations","orders"))for(String id:raw.getCompound(table).getKeys()){String digest=raw.getCompound(table).getCompound(id).getString("page");if(!digest.isEmpty())retained.addAll(pages.operationRefs(digest));}
        String pending=job.getString("pending");
        if(!pending.isEmpty()){if(!retained.contains(pending))pages.forget(pending);job.remove("pending");job.putInt("cursor",job.getInt("cursor")+1);commit(next);continue;}
        var refs=pages.operationRefs(job.getString("manifest"));job.putString("pending",refs.get(job.getInt("cursor")));commit(next);continue;
      }
      var gc=root.getList("garbage",10);if(gc.isEmpty())return;
      var next=root.copy();var jobs=next.getList("garbage",10);var job=jobs.getCompound(0);
      if(!job.containsUuid("order")||root.getCompound("orders").contains(job.getUuid("order").toString())||terminal(job.getUuid("order")).isEmpty())throw new IOException("Cannot retire active or unproven native order pages");
      var owner=job.getUuid("order");String pending=job.getString("pending");
      if(!pending.isEmpty()){pages.forgetSurvey(pending,owner);job.remove("pending");commit(next);continue;}
      var stack=job.getList("stack",8);
      if(stack.isEmpty()){jobs.remove(0);commit(next);continue;}
      String digest=stack.getString(stack.size()-1);var page=pages.read(digest);
      if(!page.containsUuid("order")||!page.getUuid("order").equals(owner))throw new IOException("Native GC traversal crossed order ownership");
      stack.remove(stack.size()-1);
      if(page.contains("children",10))for(String key:page.getCompound("children").getKeys())stack.add(NbtString.of(page.getCompound("children").getString(key)));
      else if(page.getInt("format")==2)for(var child:page.getList("chunks",8))stack.add(child.copy());
      job.putString("pending",digest);commit(next); // Retry unlink after a real interruption.
    }
  }

  String operation(UUID order, long source) { return plan(order).getCompound("used").getString(Long.toString(source)); }

  /** A terminal recipient/source/tool proof precedes this cursor; JSON can lag safely. */
  void advance(String id) throws IOException {
    var r = get(id); var p = plan(r.getUuid("order"));
    if (!r.getString("phase").equals("done") || !r.getBoolean("harvested") || !r.getBoolean("toolSettled")) throw new IOException("Native physical obligations are not settled");
    if (r.getBoolean("orderCommitted")) return;
    int cursor = p.getInt("progress"); var sequence = p.getLongArray("sequence");
    if (cursor >= sequence.length || sequence[cursor] != r.getLong("source")) throw new IOException("Native cursor does not own this frozen cell");
    var next = root.copy(); next.getCompound("orders").getCompound(r.getUuid("order").toString()).putInt("progress", cursor + 1);
    r.putBoolean("orderCommitted", true); next.getCompound("operations").put(id, r); commit(next);
  }

  void cancelOrder(UUID order) throws IOException { finishOrder(order,"cancelled"); }

  void finishOrder(UUID order) throws IOException { finishOrder(order,"cancelled"); }

  boolean retired(String id) {
    try { return id.matches("clearing:[1-9][0-9]*") && Long.parseLong(id.substring(9)) < root.getLong("next") && !root.getCompound("operations").contains(id); }
    catch (NumberFormatException ex) { return false; }
  }

  record Capacity(String owner,int slot,NbtCompound proof) {}
  List<Capacity> capacity(long position,int selected) {
    var result=new ArrayList<Capacity>();
    for(String id:root.getCompound("operations").getKeys()) {
      var r=root.getCompound("operations").getCompound(id);String phase=r.getString("phase");if(!Set.of("evaluated","source","settling").contains(phase))continue;
      var loot=r.getCompound("rewards").getList("loot",10);
      for(var raw:r.getList("capacity",10)) {
        var c=(NbtCompound)raw;int index=c.getInt("index"),slot=c.getInt("slot");if(c.getLong("pos")!=position||selected>=0&&selected!=slot)continue;
        var proof=new NbtCompound();proof.putString("operation",id);
        if(index<loot.size()) {
          if(index<r.getInt("admitted")||phase.equals("settling")&&!r.getBoolean("harvested"))continue;
          proof.putInt("index",index);if(selected>=0)proof.put("payload",loot.getCompound(index).copy());
        }else {
          if(r.getBoolean("toolSettled")||r.getBoolean("toolReturned")||r.getBoolean("harvested")&&!r.getCompound("rewards").contains("toolAfter",10))continue;
          proof.putString("kind","tool");var payload=r.getBoolean("harvested")?r.getCompound("rewards").getCompound("toolAfter"):r.getCompound("tool");if(selected>=0)proof.put("payload",payload.copy());
        }
        result.add(new Capacity(id,slot,proof));
      }
    }
    return result;
  }
  record BlockPosData(long position, String state) {}
  boolean healthy() { return !poisoned; }
  NbtCompound get(String id) { return root.getCompound("operations").getCompound(id).copy(); }
  Set<String> ids() { return Set.copyOf(root.getCompound("operations").getKeys()); }
  void put(String id, NbtCompound record) throws IOException {
    if (!root.getCompound("operations").contains(id)) throw new IOException("Cannot create an unissued clearing record");
    var next = root.copy(); next.getCompound("operations").put(id, record.copy()); commit(next);
  }
  void retire(String id) throws IOException {
    var r = get(id);
    if (!Set.of("done", "aborted").contains(r.getString("phase")) || !r.getBoolean("receiptsRetired")) throw new IOException("Physical receipt retirement required");
    var next = root.copy(); next.getCompound("operations").remove(id); commit(next);
  }
}

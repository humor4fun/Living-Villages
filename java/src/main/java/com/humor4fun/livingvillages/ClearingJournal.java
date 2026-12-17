package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Private producer WAL; never overloads service-order JSON as native item authority. */
final class ClearingJournal {
  static final int LIMIT = 64;
  private final Path path;
  private NbtCompound root;
  private boolean poisoned;
  private final CustodyJournal.IOHook hook;

  ClearingJournal(Path path, CustodyJournal.IOHook hook) throws IOException {
    this.path = path; this.hook = hook;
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
    root = CustodyJournal.read(path);
    validate(root);
  }

  static void validate(NbtCompound root) throws IOException {
    if (root.getInt("version") != 1 || !root.contains("version", 3) || !root.contains("next", 4)
        || root.getLong("next") < 1 || !root.contains("operations", 10)
        || root.getCompound("operations").getSize() > LIMIT || !root.contains("orders", 10)
        || root.getCompound("orders").getSize() > LIMIT) throw new IOException("Unsupported clearing WAL; preserve raw data");
    for (String order : root.getCompound("orders").getKeys()) {
      try { UUID.fromString(order); } catch (IllegalArgumentException ex) { throw new IOException("Invalid frozen order UUID", ex); }
      var plan = root.getCompound("orders").getCompound(order);
      if (!plan.contains("cells", 10) || !plan.contains("used", 10) || plan.getCompound("cells").isEmpty()
          || plan.getCompound("cells").getSize() > ClearingOrders.LIMIT) throw new IOException("Invalid frozen plan authority");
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
      var plan = root.getCompound("orders").getCompound(r.getUuid("order").toString());
      String cell = Long.toString(r.getLong("source"));
      if (!plan.getCompound("used").getString(cell).equals(id) || !plan.getCompound("cells").getString(cell).equals(r.getString("before")))
        throw new IOException("Operation does not match its checked frozen cell");
    }
  }

  private void commit(NbtCompound next) throws IOException {
    if (poisoned) throw new IOException("Clearing WAL failed; repair and restart before writes");
    try {
      if (!CustodyJournal.read(path).equals(root)) throw new IOException("Clearing authority changed outside writer");
      validate(next);
      CustodyJournal.write(path, next, hook);
      hook.boundary("committed-read", false);
      if (!CustodyJournal.read(path).equals(next)) throw new IOException("Committed clearing authority readback differs");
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
    var next = root.copy(); var plans = next.getCompound("orders");
    if (plans.contains(order.toString()) || plans.getSize() >= LIMIT) throw new IOException("Order already authorized or native plan budget full");
    var plan = new NbtCompound(); var cells = new NbtCompound();
    frozenCells.forEach((at, before) -> cells.putString(Long.toString(at), before));
    plan.put("cells", cells); plan.put("used", new NbtCompound()); plans.put(order.toString(), plan); commit(next);
  }

  NbtCompound plan(UUID order) { return root.getCompound("orders").getCompound(order.toString()).copy(); }

  /** Idempotent startup admission, bound to the exact design and monotonic batch. */
  void authorizeBatch(UUID order, String binding, int batch, Map<Long, String> frozenCells) throws IOException {
    if (frozenCells.isEmpty() || frozenCells.size() > ClearingOrders.LIMIT || batch < 0) throw new IOException("Invalid frozen batch");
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
    var next = root.copy(); var plans = next.getCompound("orders");
    if (old.isEmpty() && plans.getSize() >= LIMIT) throw new IOException("Native order capacity exhausted");
    var p = new NbtCompound(); p.put("cells", cells); p.put("used", new NbtCompound()); p.putString("binding", binding);
    if (old.contains("survey", 9)) p.put("survey", old.getList("survey", 9).copy());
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

  void cancelOrder(UUID order) throws IOException {
    for (String id : ids()) if (get(id).getUuid("order").equals(order)) throw new IOException("Settle original native operation first");
    var next=root.copy();next.getCompound("orders").getCompound(order.toString()).putBoolean("cancelled",true);commit(next);
  }

  void finishOrder(UUID order) throws IOException {
    for (String id : ids()) if (get(id).getUuid("order").equals(order)) throw new IOException("Settle and retire native harvest history before releasing plan authority");
    var next = root.copy(); next.getCompound("orders").remove(order.toString()); commit(next);
  }

  boolean retired(String id) {
    try { return id.matches("clearing:[1-9][0-9]*") && Long.parseLong(id.substring(9)) < root.getLong("next") && !root.getCompound("operations").contains(id); }
    catch (NumberFormatException ex) { return false; }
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

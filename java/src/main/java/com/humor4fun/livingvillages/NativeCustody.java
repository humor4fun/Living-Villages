package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.Set;
import net.minecraft.nbt.NbtCompound;

/** Reusable whole-stack custody protocol. No recipes, entity projections, or unchecked saves. */
public final class NativeCustody {
  public interface Adapter {
    /** Receipt in the currently loaded physical chunk; survives store destruction. */
    boolean receipt(NbtCompound record, String side) throws IOException;

    /** Inventory mutation AND matching chunk receipt, synchronously, without yielding. */
    void debit(NbtCompound record) throws IOException;

    /**
     * Must prove detached credit+receipt durable BEFORE publishing any live/public stack. On every
     * failure no unproven item may be exposed. No yielding/reentrant game actions.
     */
    void admit(NbtCompound record) throws IOException;

    /** Checked inventory+receipt write, sync and saved receipt verification. */
    void prove(NbtCompound record, String side) throws IOException;

    /** Optional producer-owned checked phases before the ordinary final admission. */
    default boolean beforeAdmission(String id, NbtCompound record, boolean cancel, Journal journal)
        throws IOException { return false; }

    /** Prove extraction before ownership. Role adapters may complete additional checked inputs. */
    default void own(NbtCompound record, boolean cancel) throws IOException {
      prove(record, "source");
    }

    /** Resolve a currently empty slot in the pinned original output (or source on return). */
    NbtCompound admission(NbtCompound record, boolean returning) throws IOException;
  }

  public interface Journal {
    void put(String id, NbtCompound record) throws IOException;
  }

  public static void require(NbtCompound r) {
    if (!r.contains("version", 3)
        || r.getInt("version") != 2
        || !r.contains("phase", 8)
        || !Set.of("extract", "owned", "admit", "done", "aborted").contains(r.getString("phase"))
        || !r.contains("source", 10)
        || !r.contains("destination", 10)
        || !r.contains("returning", 1))
      throw new IllegalStateException("Unsupported custody operation; preserve native record");
    if (r.contains("recipe") && (!(r.getString("recipe").equals("baker_bread")||Set.of("herbal_honey","herbal_stew").contains(r.getString("recipe")))
        || !terminal(r) && (!r.contains("inputSnapshot", 10) || !r.contains("creditPayload", 10))))
      throw new IllegalStateException("Unsupported recipe custody; preserve record");
    BakerCustodyProtocol.require(r);
    for (String side : new String[] {"source", "destination"}) requireAddress(r.getCompound(side));
    if (!Set.of("done", "aborted").contains(r.getString("phase")) && !r.contains("payload", 10))
      throw new IllegalStateException("Missing exact native payload; preserve record");
    if (r.contains("admission") || r.getString("phase").equals("done") || r.getString("phase").equals("admit")) requireAddress(r.getCompound("admission"));
  }

  static void requireAddress(NbtCompound a) {
    if (!a.contains("pos", 4)
        || !a.containsUuid("store")
        || !a.contains("slot", 3)
        || a.getInt("slot") < 0
        || a.getInt("slot") >= 27)
      throw new IllegalStateException("Unsupported physical custody address");
  }

  public static NbtCompound prepared(
      NbtCompound source, NbtCompound destination, NbtCompound payload) {
    var r = new NbtCompound();
    r.putInt("version", 2);
    r.putString("phase", "extract");
    r.put("source", source.copy());
    r.put("destination", destination.copy());
    r.put("payload", payload.copy());
    r.putBoolean("returning", false);
    require(r);
    return r;
  }

  public static boolean terminal(NbtCompound r) {
    return Set.of("done", "aborted").contains(r.getString("phase"));
  }

  private static void phase(String id, NbtCompound r, String phase, Journal journal)
      throws IOException {
    var next = r.copy();
    next.putString("phase", phase);
    if (Set.of("done", "aborted").contains(phase)) {
      next.remove("payload");
      if (next.contains("recipe")) {
        next.remove("inputSnapshot");
        next.remove("creditPayload");
      }
    }
    journal.put(id, next);
  }

  /** Initial debit only, called after checked WAL commit. Never invoked during restart recovery. */
  public static void begin(String id, NbtCompound r, Journal journal, Adapter adapter)
      throws IOException {
    require(r);
    if (!r.getString("phase").equals("extract")) throw new IOException("Begin requires fresh extraction intent");
    journal.put(id, r);
    adapter.debit(r);
  }

  /** One bounded phase per call. Caller reloads the checked record after each call. */
  public static void recover(
      String id, NbtCompound r, boolean cancel, Journal journal, Adapter adapter)
      throws IOException {
    require(r);
    switch (r.getString("phase")) {
      case "extract" -> {
        if (!adapter.receipt(r, "source")) {
          // Source save did not debit. It may now have been edited; never guess a second debit.
          phase(id, r, "aborted", journal);
        } else {
          adapter.own(r, cancel);
          if (cancel) r.putBoolean("returning", true);
          phase(id, r, "owned", journal);
        }
      }
      case "owned" -> {
        if (!adapter.receipt(r, "source"))
          throw new IllegalStateException(
              "Durable source receipt missing; preserve journal/chunks and restore coherent"
                  + " backup");
        if (adapter.beforeAdmission(id, r, cancel || r.getBoolean("returning"), journal)) return;
        var next = r.copy();
        next.putBoolean("returning", cancel || r.getBoolean("returning"));
        next.put("admission", adapter.admission(next, next.getBoolean("returning")));
        next.putString("phase", "admit");
        journal.put(id, next);
        adapter.admit(next);
      }
      case "admit" -> {
        if (!adapter.receipt(r, "source"))
          throw new IllegalStateException("Durable source receipt missing; do not replay output");
        if (adapter.receipt(r, "admission")) {
          adapter.prove(r, "admission");
          phase(id, r, "done", journal);
        } else {
          // No durable credit. Payload remains owned by WAL; select fresh capacity next time.
          phase(id, r, "owned", journal);
        }
      }
      case "done", "aborted" -> {
        /* Terminal until checked receipt reclamation; issuance authority defeats stale JSON. */
      }
      default -> throw new IllegalStateException("Unsupported custody phase");
    }
  }

  private NativeCustody() {}
}

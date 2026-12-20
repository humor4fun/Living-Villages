package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.Objects;
import java.util.Set;
import net.minecraft.nbt.NbtCompound;

/** Typed WAL contract only; native receipts/proofs remain owned by BakerStoreCustody. */
final class BakerCustodyProtocol {
  private static final Set<String> FIELDS = Set.of(
      "recipe", "recipeCustody", "inputSnapshot", "creditPayload", "recipeStage", "remainder");

  static boolean present(NbtCompound r) {
    return r != null && !TailorCustodyProtocol.present(r) && FIELDS.stream().anyMatch(r::contains);
  }

  static void require(NbtCompound r) {
    if (!present(r)) return;
    boolean batch = BakeryBatchRecipe.supports(r.getString("recipe"));
    boolean herbal = HerbalRecipe.supports(r.getString("recipe"));
    check(r.contains("recipe", 8) && (Set.of("baker_bread", "miller_flour", "baker_flour").contains(r.getString("recipe")) || batch || herbal)
        && r.contains("recipeCustody", 3) && r.getInt("recipeCustody") == (herbal ? 1 : batch ? 3 : 2),
        "Unsupported Baker recipe authority");
    for (String key : Set.of("sortBase", "sortInput", "sortMerge", "sortBaseSkipped"))
      check(!r.contains(key), "Baker and sorting authority cannot be combined");
    String phase = r.getString("phase"), stage = r.getString("recipeStage");
    check(!(batch || herbal) || !r.contains("recipeStage") && !r.contains("remainder"), "Packaged batch cannot carry legacy wheat remainder");
    check(!r.contains("recipeStage") || r.contains("recipeStage", 8)
        && Set.of("remainder_admit", "remainder_done").contains(stage), "Unknown Baker stage");
    check(r.contains("remainder") == !stage.isEmpty(), "Incomplete Baker remainder intent");
    if (!stage.isEmpty()) {
      check(r.contains("remainder", 10), "Invalid Baker remainder address");
      pinned(r.getCompound("remainder"), r.getCompound("source"));
      check(!phase.equals("extract") && !phase.equals("aborted"), "Premature Baker remainder");
      check(!stage.equals("remainder_admit") || phase.equals("owned") && !r.getBoolean("returning"),
          "Unproved remainder must stay owned before return decision");
    }
    if (NativeCustody.terminal(r)) {
      for (String key : Set.of("payload", "inputSnapshot", "creditPayload"))
        check(!r.contains(key), "Terminal Baker payload must be retired");
    } else {
      check(r.contains("inputSnapshot", 10) && r.contains("creditPayload", 10)
          && r.contains("payload", 10), "Missing Baker input/output authority");
      var input = r.getCompound("inputSnapshot");
      if (herbal) {
        for (var payload : java.util.List.of(input, r.getCompound("creditPayload")))
          check(payload.contains("id", 8) && (payload.getString("id").equals("minecraft:bundle") || payload.getString("id").equals("minecraft:shulker_box") || payload.getString("id").matches("minecraft:(white|orange|magenta|light_blue|yellow|lime|pink|gray|light_gray|cyan|purple|blue|brown|green|red|black)_shulker_box")) && payload.contains("count", 3) && payload.getInt("count") == 1 && payload.contains("components", 10), "Herbal batch must retain one native kit");
      } else if (batch) {
        check(BakeryBatchRecipe.bake(input,r.getString("recipe")).equals(r.getCompound("creditPayload")),
            "Packaged bakery output differs from exact recipe");
      } else {
        String recipe = r.getString("recipe");
        plain(input, recipe.equals("baker_flour") ? "living_villages:flour" : "minecraft:wheat", 3, 64);
        boolean milling = recipe.equals("miller_flour");
        plain(r.getCompound("creditPayload"), milling ? "living_villages:flour" : "minecraft:bread", milling ? 3 : 1, milling ? 3 : 1);
      }
      check(input.equals(r.getCompound("payload")), "Baker original payload changed");
      check(stage.isEmpty() || input.getInt("count") > 3, "Three wheat needs no remainder");
      if (!batch && !herbal && phase.equals("admit"))
        check(r.getBoolean("returning") || input.getInt("count") == 3
            || stage.equals("remainder_done"), "Bread requires proved remainder phase");
    }
    if (phase.equals("extract"))
      check(stage.isEmpty() && !r.contains("admission") && !r.getBoolean("returning"),
          "Baker extraction cannot contain later authority");
    if (phase.equals("aborted"))
      check(stage.isEmpty() && !r.contains("admission") && !r.getBoolean("returning"),
          "Aborted Baker cannot carry credit authority");
    if (r.contains("admission"))
      pinned(r.getCompound("admission"), r.getCompound(r.getBoolean("returning") ? "source" : "destination"));
  }

  private static void plain(NbtCompound item, String id, int min, int max) {
    check(item.getSize() == 2 && item.contains("id", 8) && item.getString("id").equals(id)
        && item.contains("count", 3) && item.getInt("count") >= min && item.getInt("count") <= max,
        "Unsupported Baker native recipe payload");
  }

  private static void pinned(NbtCompound address, NbtCompound original) {
    NativeCustody.requireAddress(address);
    var expected = original.copy();expected.putInt("slot", address.getInt("slot"));
    check(expected.equals(address), "Baker admission must remain in original physical half");
  }

  private static boolean sameExcept(NbtCompound a, NbtCompound b, String... keys) {
    a = a.copy();b = b.copy();
    for (String key : keys) { a.remove(key);b.remove(key); }
    return a.equals(b);
  }

  /** True ONLY for the precisely defined owned->owned remainder substeps. */
  static boolean transition(NbtCompound before, NbtCompound after) throws IOException {
    if (!present(before) && !present(after)) return false;
    try {
      require(after);
      if (before == null) {
        check(after.getString("phase").equals("extract"), "Baker must begin at extraction");
        return false;
      }
      require(before);
      check(present(before) && present(after), "Recipe authority cannot be added or removed");
      if (before.equals(after)) return false;
      String from = before.getString("phase"), to = after.getString("phase");
      String a = before.getString("recipeStage"), b = after.getString("recipeStage");
      check(!before.getBoolean("returning") || after.getBoolean("returning"), "Baker return cannot reverse");
      if (from.equals("owned") && to.equals("owned")) {
        check(sameExcept(before, after, "recipeStage", "remainder", "returning"),
            "Baker remainder transition changed committed authority");
        if (a.isEmpty() && b.equals("remainder_admit")) {
          check(!before.getBoolean("returning") && !after.getBoolean("returning"),
              "Cancelled Baker cannot prepare another remainder");
        } else if (a.equals("remainder_admit") && b.equals("remainder_admit")) {
          // Only the adapter's loaded, absent-receipt branch may reselect capacity.
          check(before.getBoolean("returning") == after.getBoolean("returning"), "Retry cannot change return direction");
        } else if (a.equals("remainder_admit") && b.equals("remainder_done")) {
          // The adapter has proved the exact native remainder receipt before this commit.
          check(Objects.equals(before.get("remainder"), after.get("remainder"))
              && before.getBoolean("returning") == after.getBoolean("returning"),
              "Remainder proof cannot change its pinned intent");
        } else if (a.equals("remainder_admit") && b.isEmpty()) {
          // Only loaded absent-receipt cancellation; persist the irreversible return decision.
          check(after.getBoolean("returning"), "Unproved reset requires cancellation");
        } else throw new IllegalStateException("Unsupported Baker remainder transition");
        return true;
      }
      check(a.equals(b) && Objects.equals(before.get("remainder"), after.get("remainder")),
          "Generic transition cannot alter remainder authority");
      if (from.equals("extract") && to.equals("owned"))
        check(sameExcept(before, after, "phase", "returning"), "Baker ownership authority changed");
      else if (from.equals("owned") && to.equals("admit")) {
        check(!a.equals("remainder_admit"), "Unproved remainder cannot admit final output");
        check(sameExcept(before, after, "phase", "returning", "admission"), "Baker final intent changed authority");
      } else if (from.equals("admit") && to.equals("owned"))
        check(sameExcept(before, after, "phase"), "Uncredited retry changed authority");
      else if (from.equals("admit") && to.equals("done") || from.equals("extract") && to.equals("aborted")) {
        var terminal = before.copy();terminal.putString("phase", to);
        for (String key : Set.of("payload", "inputSnapshot", "creditPayload")) terminal.remove(key);
        check(terminal.equals(after), "Baker terminal cleanup changed authority");
      } else throw new IllegalStateException("Unsupported Baker custody transition");
      return false;
    } catch (IllegalStateException | IllegalArgumentException ex) {
      throw new IOException("Illegal Baker custody transition; preserve committed operation", ex);
    }
  }

  private static void check(boolean ok, String message) {
    if (!ok) throw new IllegalStateException(message);
  }

  private BakerCustodyProtocol() {}
}

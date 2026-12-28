package com.humor4fun.livingvillages;

import java.io.IOException;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;

/** Whole-stack escrow, then checked remainder admission, then the ordinary paid bread admission.
 * No live source remainder exists at any unproved IO boundary. The WAL and physical receipts,
 * never a count in settlement JSON, decide which native portion is still owed. */
final class BakerStoreCustody {
  static boolean advance(ServerWorld w, String id, NbtCompound r, boolean cancel,
      NativeCustody.Journal journal, NativeStoreCustody adapter) throws IOException {
    BakerRecipe.validate(w, r);
    if (BakeryBatchRecipe.supports(r.getString("recipe"))) return false;
    var original = NativeStoreCustody.payload(w, r);
    if (original.getCount() == 3) return false;
    String stage = r.getString("recipeStage");
    if (!stage.isEmpty() && !stage.equals("remainder_admit") && !stage.equals("remainder_done"))
      throw new IllegalStateException("Unsupported bakery remainder phase; preserve custody");
    if (stage.equals("remainder_done")) {
      if (!adapter.receipt(r, "remainder"))
        throw new IllegalStateException("Paid remainder receipt missing; preserve custody");
      return false;
    }
    if (stage.equals("remainder_admit") && adapter.receipt(r, "remainder")) {
      adapter.prove(r, "remainder");
      var next = r.copy();next.putString("recipeStage", "remainder_done");journal.put(id, next);
      return true;
    }
    if (cancel) {
      // No loaded remainder receipt means no public remainder escaped. Return the entire native
      // original using the ordinary checked admission, with no guessed partial refund.
      if (stage.isEmpty()) return false;
      var next=r.copy();next.remove("remainder");next.remove("recipeStage");next.putBoolean("returning",true);journal.put(id,next);
      return true;
    }
    var returning = r.copy();returning.putBoolean("returning", true);
    var next=r.copy();next.put("remainder",adapter.admission(returning,true));
    next.putString("recipeStage","remainder_admit");journal.put(id,next);
    adapter.admitStack(next,"remainder",original.copyWithCount(original.getCount()-3));
    return true;
  }
  private BakerStoreCustody() {}
}

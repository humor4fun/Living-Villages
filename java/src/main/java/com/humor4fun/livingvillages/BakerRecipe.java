package com.humor4fun.livingvillages;

import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;

/** Only the explicit direct recipe. Exact before-image stays in the checked native WAL. */
final class BakerRecipe {
  static final String ID = "baker_bread";

  static void ingredient(ItemStack stack) {
    if (!stack.isOf(Items.WHEAT) || stack.getCount() < 3
        || !ItemStack.areItemsAndComponentsEqual(stack, new ItemStack(Items.WHEAT)))
      throw new IllegalArgumentException("Bread needs 3 plain wheat in the selected ingredient slot");
  }

  static ItemStack decode(ServerWorld w, NbtCompound raw) {
    var stack = ItemStack.fromNbt(w.getRegistryManager(), raw)
        .orElseThrow(() -> new IllegalStateException("Invalid bakery native payload; preserve WAL"));
    if (stack.isEmpty() || stack.getCount() > stack.getMaxCount()
        || !stack.encode(w.getRegistryManager()).equals(raw))
      throw new IllegalStateException("Unsupported bakery native payload; preserve WAL");
    return stack;
  }

  static void validate(ServerWorld w, NbtCompound record) {
    if (!record.contains("recipe")) return;
    if(HerbalRecipe.supports(record.getString("recipe"))){HerbalRecipe.validate(w,record);return;}
    if (!record.getString("recipe").equals(ID) || record.getInt("recipeCustody") != 2)
      throw new IllegalStateException("Unsupported production recipe; preserve WAL");
    if (NativeCustody.terminal(record)) return;
    String stage = record.getString("recipeStage");
    if (!stage.isEmpty()) {
      if (!java.util.Set.of("remainder_admit", "remainder_done").contains(stage))
        throw new IllegalStateException("Unsupported bakery remainder phase; preserve WAL");
      NativeCustody.requireAddress(record.getCompound("remainder"));
    }
    var before = decode(w, record.getCompound("inputSnapshot"));
    ingredient(before);
    var paid = before;
    if (!paid.encode(w.getRegistryManager()).equals(record.getCompound("payload"))
        || !new ItemStack(Items.BREAD).encode(w.getRegistryManager()).equals(record.getCompound("creditPayload")))
      throw new IllegalStateException("Unsupported bakery recipe quantities; preserve WAL");
  }

  static NbtCompound prepare(ServerWorld w, NbtCompound record) {
    var before = NativeStoreCustody.payload(w, record);
    ingredient(before);
    record.putString("recipe", ID);
    record.putInt("recipeCustody", 2);
    record.put("inputSnapshot", before.encode(w.getRegistryManager()));
    // Whole original stack is escrowed. No remainder is ever public before checked proof.
    record.put("payload", before.encode(w.getRegistryManager()));
    record.put("creditPayload", new ItemStack(Items.BREAD).encode(w.getRegistryManager()));
    validate(w, record);
    return record;
  }

  static ItemStack credit(ServerWorld w, NbtCompound record) {
    validate(w, record);
    if(HerbalRecipe.supports(record.getString("recipe")))return HerbalRecipe.credit(w,record);
    if (!record.contains("recipe")) return NativeStoreCustody.payload(w, record);
    if (!record.getBoolean("returning")) return decode(w, record.getCompound("creditPayload"));
    var original = NativeStoreCustody.payload(w, record);
    return record.getString("recipeStage").equals("remainder_done") ? original.copyWithCount(3) : original;
  }

  private BakerRecipe() {}
}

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
    if (!record.getString("recipe").equals(ID))
      throw new IllegalStateException("Unsupported production recipe; preserve WAL");
    if (NativeCustody.terminal(record)) return;
    var before = decode(w, record.getCompound("inputSnapshot"));
    ingredient(before);
    var paid = before.copyWithCount(3);
    if (!paid.encode(w.getRegistryManager()).equals(record.getCompound("payload"))
        || !new ItemStack(Items.BREAD).encode(w.getRegistryManager()).equals(record.getCompound("creditPayload")))
      throw new IllegalStateException("Unsupported bakery recipe quantities; preserve WAL");
  }

  static NbtCompound prepare(ServerWorld w, NbtCompound record) {
    var before = NativeStoreCustody.payload(w, record);
    ingredient(before);
    record.putString("recipe", ID);
    record.put("inputSnapshot", before.encode(w.getRegistryManager()));
    record.put("payload", before.copyWithCount(3).encode(w.getRegistryManager()));
    record.put("creditPayload", new ItemStack(Items.BREAD).encode(w.getRegistryManager()));
    validate(w, record);
    return record;
  }

  static ItemStack credit(ServerWorld w, NbtCompound record) {
    validate(w, record);
    return record.contains("recipe") && !record.getBoolean("returning")
        ? decode(w, record.getCompound("creditPayload")) : NativeStoreCustody.payload(w, record);
  }

  private BakerRecipe() {}
}

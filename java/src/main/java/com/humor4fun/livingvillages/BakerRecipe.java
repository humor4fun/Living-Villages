package com.humor4fun.livingvillages;

import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;

/** Legacy direct bread plus packaged oven batches. Exact native before-images stay in the checked WAL. */
final class BakerRecipe {
  static final String ID = "baker_bread";

  static final String MILL = "miller_flour", FLOUR_BREAD = "baker_flour";
  static boolean processing(String id) { return java.util.Set.of(ID, MILL, FLOUR_BREAD).contains(id); }
  static net.minecraft.item.Item input(String id) { return id.equals(FLOUR_BREAD) ? VillageBlocks.FLOUR : Items.WHEAT; }
  static ItemStack output(String id) { return id.equals(MILL) ? new ItemStack(VillageBlocks.FLOUR, 3) : new ItemStack(Items.BREAD); }
  static boolean service(String id) { return processing(id) || BakeryBatchRecipe.supports(id); }
  static void batchIngredient(ServerWorld w, ItemStack stack, String id) {
    if (processing(id)) ingredient(stack,id);
    else decode(w, BakeryBatchRecipe.bake((NbtCompound)stack.encode(w.getRegistryManager()),id));
  }
  static void ingredient(ItemStack stack) { ingredient(stack, ID); }
  static void ingredient(ItemStack stack, String recipe) {
    if (!stack.isOf(input(recipe)) || stack.getCount() < 3
        || !ItemStack.areItemsAndComponentsEqual(stack, new ItemStack(input(recipe))))
      throw new IllegalArgumentException("Processing needs three plain recipe ingredients in the selected slot");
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
    if(TailorCustodyProtocol.present(record)){TailorRecipe.validate(w,record);return;}
    if (HerbalRecipe.supports(record.getString("recipe"))) { HerbalRecipe.validate(w, record); return; }
    if (BakeryBatchRecipe.supports(record.getString("recipe"))) {
      BakerCustodyProtocol.require(record);
      if (!NativeCustody.terminal(record)) {
        decode(w, record.getCompound("inputSnapshot"));decode(w, record.getCompound("creditPayload"));
      }
      return;
    }
    if (!processing(record.getString("recipe")) || record.getInt("recipeCustody") != 2)
      throw new IllegalStateException("Unsupported production recipe; preserve WAL");
    if (NativeCustody.terminal(record)) return;
    String stage = record.getString("recipeStage");
    if (!stage.isEmpty()) {
      if (!java.util.Set.of("remainder_admit", "remainder_done").contains(stage))
        throw new IllegalStateException("Unsupported bakery remainder phase; preserve WAL");
      NativeCustody.requireAddress(record.getCompound("remainder"));
    }
    var before = decode(w, record.getCompound("inputSnapshot"));
    ingredient(before, record.getString("recipe"));
    var paid = before;
    if (!paid.encode(w.getRegistryManager()).equals(record.getCompound("payload"))
        || !output(record.getString("recipe")).encode(w.getRegistryManager()).equals(record.getCompound("creditPayload")))
      throw new IllegalStateException("Unsupported bakery recipe quantities; preserve WAL");
  }

  static NbtCompound prepare(ServerWorld w, NbtCompound record) { return prepare(w, record, ID); }
  static NbtCompound prepare(ServerWorld w, NbtCompound record, String recipe) {
    if (!processing(recipe)) throw new IllegalArgumentException("Unknown processing recipe");
    var before = NativeStoreCustody.payload(w, record);
    ingredient(before, recipe);
    record.putString("recipe", recipe);
    record.putInt("recipeCustody", 2);
    record.put("inputSnapshot", before.encode(w.getRegistryManager()));
    // Whole original stack is escrowed. No remainder is ever public before checked proof.
    record.put("payload", before.encode(w.getRegistryManager()));
    record.put("creditPayload", output(record.getString("recipe")).encode(w.getRegistryManager()));
    validate(w, record);
    return record;
  }

  static NbtCompound prepareBatch(ServerWorld w, NbtCompound record, String recipe) {
    if(processing(recipe)) return prepare(w,record,recipe);
    var original=NativeStoreCustody.payload(w,record);
    var raw=(NbtCompound)original.encode(w.getRegistryManager());
    var baked=BakeryBatchRecipe.bake(raw,recipe);
    decode(w,baked); // Require exact native codec roundtrip before a live debit.
    record.putString("recipe",recipe);record.putInt("recipeCustody",3);
    record.put("inputSnapshot",raw);record.put("creditPayload",baked);
    validate(w,record);return record;
  }

  static ItemStack credit(ServerWorld w, NbtCompound record) {
    if(TailorCustodyProtocol.present(record))return TailorRecipe.credit(w,record);
    validate(w, record);
    if(HerbalRecipe.supports(record.getString("recipe")))return HerbalRecipe.credit(w,record);
    if (!record.contains("recipe")) return NativeStoreCustody.payload(w, record);
    if (!record.getBoolean("returning")) return decode(w, record.getCompound("creditPayload"));
    var original = NativeStoreCustody.payload(w, record);
    if (BakeryBatchRecipe.supports(record.getString("recipe"))) return original;
    return record.getString("recipeStage").equals("remainder_done") ? original.copyWithCount(3) : original;
  }

  private BakerRecipe() {}
}

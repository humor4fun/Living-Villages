package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.*;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

/** One native bundle is the input/return unit. No partial ingredient refund is reconstructed. */
final class ClerkRecipe {
  static final String ID="clerk_copy";
  static List<Text> lines(String id,String text) {
    if(text==null||text.isEmpty()||text.length()>768)throw new IllegalArgumentException("Choose a valid ledger page before requesting a copy");
    var result=new ArrayList<Text>();for(String line:(id+"\n"+text).split("\n"))for(int i=0;i<line.length();i+=48)result.add(Text.literal(line.substring(i,Math.min(line.length(),i+48))));
    if(result.size()>20)throw new IllegalArgumentException("This ledger page is too long for a physical copy");return result;
  }
  static ItemStack paid(ItemStack original,String id,String text) {
    var contents=original.get(DataComponentTypes.BUNDLE_CONTENTS);
    if(!(original.isOf(Items.BUNDLE)||original.isOf(VillageBlocks.TAILOR_CARRIER))||original.getCount()!=1||contents==null)throw new IllegalArgumentException("Put paper, a book and an ink sac inside one reusable bundle or Tailor Carrier");
    var stacks=new ArrayList<ItemStack>();contents.iterateCopy().forEach(stacks::add);
    for(var ingredient:List.of(Items.PAPER,Items.BOOK,Items.INK_SAC)) {
      var input=stacks.stream().filter(s->s.isOf(ingredient)&&!s.isEmpty()&&ItemStack.areItemsAndComponentsEqual(s,new ItemStack(ingredient))).findFirst().orElseThrow(()->new IllegalArgumentException("Supply one plain "+ingredient.getName().getString()+" inside the writing bundle"));input.decrement(1);
    }
    stacks.removeIf(ItemStack::isEmpty);
    var copy=new ItemStack(Items.BOOK);copy.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Town Clerk ledger copy"));copy.set(DataComponentTypes.LORE,new LoreComponent(lines(id,text)));stacks.add(copy);
    var output=new BundleContentsComponent(stacks);
    if(output.getOccupancy().doubleValue()>1)throw new IllegalArgumentException("Writing bundle needs room for its ledger copy");
    var paid=original.copy();paid.set(DataComponentTypes.BUNDLE_CONTENTS,output);return paid;
  }
  static boolean present(NbtCompound r){return r!=null&&(r.contains("clerk")||r.contains("clerkOutput"));}
  static void require(NbtCompound r) {
    if(!present(r))return;
    if(!r.contains("clerk",10)||r.contains("recipe")||r.contains("sortInput")||r.contains("sortBase")||r.contains("sortMerge"))throw new IllegalStateException("Unsupported Clerk custody authority");
    var clerk=r.getCompound("clerk");
    if(clerk.getSize()!=3||!clerk.contains("version",3)||clerk.getInt("version")!=1||!clerk.contains("id",8)||!clerk.getString("id").matches("[-\\w:]{1,100}")||!clerk.contains("text",8))throw new IllegalStateException("Invalid Clerk document authority");
    lines(clerk.getString("id"),clerk.getString("text"));
    if(NativeCustody.terminal(r)?r.contains("clerkOutput"):!r.contains("clerkOutput",10))throw new IllegalStateException("Missing or retired Clerk output authority");
  }
  static void validate(ServerWorld w,NbtCompound r) {
    require(r);if(!present(r)||NativeCustody.terminal(r))return;
    var original=BakerRecipe.decode(w,r.getCompound("payload"));var clerk=r.getCompound("clerk");
    if(!paid(original,clerk.getString("id"),clerk.getString("text")).encode(w.getRegistryManager()).equals(r.getCompound("clerkOutput")))throw new IllegalStateException("Clerk paid bundle differs from real writing supplies; preserve custody");
  }
  static void prepare(ServerWorld w,NbtCompound r,String id,String text) {
    var original=NativeStoreCustody.payload(w,r);var clerk=new NbtCompound();clerk.putInt("version",1);clerk.putString("id",id);clerk.putString("text",text);r.put("clerk",clerk);r.put("clerkOutput",paid(original,id,text).encode(w.getRegistryManager()));validate(w,r);
  }
  static ItemStack credit(ServerWorld w,NbtCompound r) {
    validate(w,r);return r.getBoolean("returning")?NativeStoreCustody.payload(w,r):BakerRecipe.decode(w,r.getCompound("clerkOutput"));
  }
  private ClerkRecipe() {}
}

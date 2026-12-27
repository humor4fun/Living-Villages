package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;

/** One real native bundle is the complete debit/credit unit; no partial ingredient WAL. */
final class HerbalRecipe {
  record Recipe(Map<Item,Integer> inputs,Item output,int count){}
  /** Native item data is initialized only when an actual recipe is used. */
  private static final class NativeRecipes {
    private static final Map<String,Recipe> RECIPES=Map.of(
      "herbal_honey",new Recipe(Map.of(Items.HONEY_BLOCK,1,Items.GLASS_BOTTLE,4,Items.DANDELION,1),Items.HONEY_BOTTLE,4),
      "herbal_stew",new Recipe(Map.of(Items.BROWN_MUSHROOM,1,Items.RED_MUSHROOM,1,Items.BOWL,1,Items.POPPY,1),Items.MUSHROOM_STEW,1));
  }
  static boolean supports(String id){return Set.of("herbal_honey","herbal_stew").contains(id);}
  static Map<String,Recipe> recipes(){return NativeRecipes.RECIPES;}
  static ItemStack paid(String id,ItemStack original){
    var recipe=recipes().get(id);
    boolean box=original.getItem() instanceof BlockItem block&&block.getBlock() instanceof ShulkerBoxBlock;
    if(recipe==null||original.getCount()!=1||!box&&(!original.isOf(Items.BUNDLE)||!original.contains(DataComponentTypes.BUNDLE_CONTENTS)))
      throw new IllegalArgumentException("Put the complete Herbalist recipe in one real shulker box (or enabled native bundle)");
    var remaining=new ArrayList<ItemStack>();
    if(box){var contents=original.getOrDefault(DataComponentTypes.CONTAINER,ContainerComponent.DEFAULT);contents.stream().forEach(stack->remaining.add(stack.copy()));}
    else original.get(DataComponentTypes.BUNDLE_CONTENTS).iterateCopy().forEach(remaining::add);
    for(var input:recipe.inputs().entrySet()){
      int missing=input.getValue();
      for(var stack:remaining)if(stack.isOf(input.getKey())&&ItemStack.areItemsAndComponentsEqual(stack,new ItemStack(input.getKey()))){int take=Math.min(missing,stack.getCount());stack.decrement(take);missing-=take;}
      if(missing>0)throw new IllegalArgumentException("Shortage: "+missing+" plain "+input.getKey().getName().getString()+" in recipe bundle");
    }
    var result=original.copy();
    if(box){
      var inventory=new net.minecraft.inventory.SimpleInventory(27);
      for(int n=0;n<remaining.size();n++){if(n>=27)throw new IllegalArgumentException("Native shulker kit exceeds slot capacity");inventory.setStack(n,remaining.get(n));}
      if(!NativeInventories.add(inventory,List.of(new ItemStack(recipe.output(),recipe.count()))))throw new IllegalArgumentException("Free room inside the shulker kit for recipe output");
      var stacks=DefaultedList.ofSize(27,ItemStack.EMPTY);for(int n=0;n<27;n++)stacks.set(n,inventory.getStack(n));
      result.set(DataComponentTypes.CONTAINER,ContainerComponent.fromStacks(stacks));return result;
    }
    var builder=new BundleContentsComponent.Builder(BundleContentsComponent.DEFAULT);
    for(var stack:remaining)if(!stack.isEmpty()){int count=stack.getCount();if(builder.add(stack)!=count)throw new IllegalArgumentException("Retained bundle contents exceed native capacity");}
    var output=new ItemStack(recipe.output(),recipe.count());
    if(builder.add(output)!=recipe.count())throw new IllegalArgumentException("Recipe output does not fit bundle; remove surplus contents");
    result.set(DataComponentTypes.BUNDLE_CONTENTS,builder.build());return result;
  }
  static NbtCompound prepare(ServerWorld w,NbtCompound record,String id){
    var before=NativeStoreCustody.payload(w,record);var after=paid(id,before);
    record.putString("recipe",id);record.putInt("recipeCustody",1);
    record.put("inputSnapshot",before.encode(w.getRegistryManager()));
    record.put("creditPayload",after.encode(w.getRegistryManager()));validate(w,record);return record;
  }
  static void validate(ServerWorld w,NbtCompound record){
    String id=record.getString("recipe");
    if(!supports(id)||record.getInt("recipeCustody")!=1)throw new IllegalStateException("Unsupported herbal recipe custody; preserve WAL");
    if(NativeCustody.terminal(record))return;
    if(record.contains("recipeStage"))throw new IllegalStateException("Herbal recipe cannot have a partial debit/remainder phase");
    var before=BakerRecipe.decode(w,record.getCompound("inputSnapshot"));
    if(!before.encode(w.getRegistryManager()).equals(record.getCompound("payload"))||!paid(id,before).encode(w.getRegistryManager()).equals(record.getCompound("creditPayload")))
      throw new IllegalStateException("Herbal recipe native quantities/components differ; preserve WAL");
  }
  static ItemStack credit(ServerWorld w,NbtCompound record){
    validate(w,record);
    return BakerRecipe.decode(w,record.getCompound(record.getBoolean("returning")?"payload":"creditPayload"));
  }
  private HerbalRecipe(){}
}

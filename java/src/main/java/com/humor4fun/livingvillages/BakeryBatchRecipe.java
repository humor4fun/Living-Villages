package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.nbt.*;

/** Registry-independent exact native payload transform, also checked by the WAL protocol.
 * A reusable shulker is one custody unit: no partial multi-slot public debit is possible. */
final class BakeryBatchRecipe {
  static boolean supports(String id) {
    return Set.of("bakery_bread", "bakery_cookies", "bakery_pie", "bakery_cake").contains(id);
  }

  static String description(String recipe) {
    return switch(recipe) {
      case "bakery_bread" -> "Oven bread: 3 wheat + 1 coal -> 1 bread";
      case "bakery_cookies" -> "Cookies: 2 wheat + 1 cocoa beans + 1 coal -> 8 cookies";
      case "bakery_pie" -> "Pumpkin pie: 1 pumpkin + 1 sugar + 1 egg + 1 coal -> 1 pumpkin pie";
      case "bakery_cake" -> "Cake: 3 wheat + 2 sugar + 1 egg + 3 milk buckets + 1 coal -> 1 cake + 3 returned buckets";
      default -> throw new IllegalArgumentException("Unknown bakery batch");
    };
  }

  private static Map<String,Integer> ingredients(String id) {
    var result = new LinkedHashMap<String,Integer>();
    switch(id) {
      case "bakery_bread" -> result.put("wheat",3);
      case "bakery_cookies" -> {result.put("wheat",2);result.put("cocoa_beans",1);}
      case "bakery_pie" -> {result.put("pumpkin",1);result.put("sugar",1);result.put("egg",1);}
      case "bakery_cake" -> {result.put("wheat",3);result.put("sugar",2);result.put("egg",1);result.put("milk_bucket",3);}
      default -> throw new IllegalArgumentException("Unknown bakery batch");
    }
    result.put("coal",1);return result;
  }

  private static NbtCompound plain(String id,int count) {
    var item=new NbtCompound();item.putString("id","minecraft:"+id);item.putInt("count",count);return item;
  }

  private static boolean ingredient(NbtCompound item,String id) {
    return item.getSize()==2 && item.contains("id",8) && item.getString("id").equals("minecraft:"+id)
        && item.contains("count",3) && item.getInt("count")>0
        && item.getInt("count")<=(id.equals("milk_bucket")?1:id.equals("egg")?16:64);
  }

  static NbtCompound bake(NbtCompound original,String recipe) {
    String type=original.getString("id");
    if(!supports(recipe)||!type.startsWith("minecraft:")||!(type.equals("minecraft:shulker_box")||type.endsWith("_shulker_box"))
        ||original.getInt("count")!=1)
      throw new IllegalArgumentException("Supply one reusable shulker box containing the complete baking batch");
    var result=original.copy();var components=result.getCompound("components");
    if(!components.contains("minecraft:container",9))throw new IllegalArgumentException("Fill the ingredient shulker with the complete batch and one coal");
    var contents=components.getList("minecraft:container",10);var slots=new NbtCompound[27];
    for(int i=0;i<contents.size();i++){
      var entry=contents.getCompound(i);int slot=entry.getInt("slot");
      if(entry.getSize()!=2||!entry.contains("slot",3)||!entry.contains("item",10)||slot<0||slot>=27||slots[slot]!=null)
        throw new IllegalArgumentException("Unsupported native shulker contents; preserve original");
      slots[slot]=entry.getCompound("item").copy();
    }
    // Validate every ingredient first. All mutation is on a detached copy regardless of failure.
    for(var required:ingredients(recipe).entrySet()){
      int total=0;for(var item:slots)if(item!=null&&ingredient(item,required.getKey()))total+=item.getInt("count");
      if(total<required.getValue())throw new IllegalArgumentException("Missing "+required.getValue()+" plain "+required.getKey()+" in the ingredient shulker");
    }
    for(var required:ingredients(recipe).entrySet()){
      int left=required.getValue();
      for(int i=0;i<slots.length&&left>0;i++)if(slots[i]!=null&&ingredient(slots[i],required.getKey())){
        int count=slots[i].getInt("count"),take=Math.min(left,count);left-=take;
        if(count==take)slots[i]=null;else slots[i].putInt("count",count-take);
      }
    }
    String product=switch(recipe){case "bakery_bread"->"bread";case "bakery_cookies"->"cookie";case "bakery_pie"->"pumpkin_pie";default->"cake";};
    add(slots,plain(product,recipe.equals("bakery_cookies")?8:1));
    if(recipe.equals("bakery_cake"))add(slots,plain("bucket",3));
    var updated=new NbtList();for(int i=0;i<slots.length;i++)if(slots[i]!=null){
      var entry=new NbtCompound();entry.putInt("slot",i);entry.put("item",slots[i]);updated.add(entry);
    }
    components.put("minecraft:container",updated);result.put("components",components);return result;
  }

  private static void add(NbtCompound[] slots,NbtCompound item){
    // Reserve actual native product/container slots before beginning custody; no guessed merges.
    for(int i=0;i<slots.length;i++)if(slots[i]==null){slots[i]=item;return;}
    throw new IllegalArgumentException("Ingredient shulker needs room for finished food and returned buckets; supplies untouched");
  }

  private BakeryBatchRecipe() {}
}

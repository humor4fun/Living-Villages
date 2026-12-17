package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;

class BakeryBatchRecipeTest {
  static NbtCompound item(String id,int count){var n=new NbtCompound();n.putString("id","minecraft:"+id);n.putInt("count",count);return n;}
  static NbtCompound box(String recipe){
    var items=new ArrayList<NbtCompound>();
    switch(recipe){
      case "bakery_bread" -> items.add(item("wheat",3));
      case "bakery_cookies" -> {items.add(item("wheat",2));items.add(item("cocoa_beans",1));}
      case "bakery_pie" -> {items.add(item("pumpkin",1));items.add(item("sugar",1));items.add(item("egg",1));}
      default -> {items.add(item("wheat",3));items.add(item("sugar",2));items.add(item("egg",1));for(int n=0;n<3;n++)items.add(item("milk_bucket",1));}
    }
    items.add(item("coal",1));
    var keepsake=item("diamond_pickaxe",1);var data=new NbtCompound();data.putInt("minecraft:damage",37);keepsake.put("components",data);items.add(keepsake);
    var contents=new NbtList();for(int i=0;i<items.size();i++){var slot=new NbtCompound();slot.putInt("slot",i);slot.put("item",items.get(i));contents.add(slot);}
    var box=item("red_shulker_box",1);var components=new NbtCompound();components.put("minecraft:container",contents);components.putString("minecraft:custom_name","\"Family bakery\"");box.put("components",components);return box;
  }
  static int count(NbtCompound box,String id){int total=0;for(var e:box.getCompound("components").getList("minecraft:container",10)){
    var i=((NbtCompound)e).getCompound("item");if(i.getString("id").equals("minecraft:"+id))total+=i.getInt("count");
  }return total;}
  @Test void allFueledBatchesPreserveNativeMetadataAndReturnExactlyThreeCakeBuckets(){
    for(String id:List.of("bakery_bread","bakery_cookies","bakery_pie","bakery_cake")){
      var before=box(id);var saved=before.copy();var after=BakeryBatchRecipe.bake(before,id);
      assertEquals(saved,before);assertEquals(before.getString("id"),after.getString("id"));
      assertEquals(before.getCompound("components").getString("minecraft:custom_name"),after.getCompound("components").getString("minecraft:custom_name"));
      assertEquals(0,count(after,"coal"));assertEquals(1,count(after,"diamond_pickaxe"));
      String product=switch(id){case "bakery_bread"->"bread";case "bakery_cookies"->"cookie";case "bakery_pie"->"pumpkin_pie";default->"cake";};
      assertEquals(id.equals("bakery_cookies")?8:1,count(after,product));assertEquals(id.equals("bakery_cake")?3:0,count(after,"bucket"));assertEquals(0,count(after,"milk_bucket"));
    }
  }
  @Test void everyMissingCakeIngredientAndFuelRefusesWithoutMutation(){
    for(String ingredient:List.of("wheat","sugar","egg","milk_bucket","coal")){
      var before=box("bakery_cake");var contents=before.getCompound("components").getList("minecraft:container",10);
      for(int n=contents.size()-1;n>=0;n--)if(contents.getCompound(n).getCompound("item").getString("id").equals("minecraft:"+ingredient)){contents.remove(n);break;}
      var snapshot=before.copy();assertThrows(IllegalArgumentException.class,()->BakeryBatchRecipe.bake(before,"bakery_cake"));assertEquals(snapshot,before);
    }
  }
  @Test void namedIngredientIsNotSpentAndFullInnerStoreReservesFoodAndContainerSpace(){
    final var before=box("bakery_cake");var contents=before.getCompound("components").getList("minecraft:container",10);
    var custom=new NbtCompound();custom.putString("minecraft:custom_name","\"Seed collection\"");contents.getCompound(0).getCompound("item").put("components",custom);
    assertThrows(IllegalArgumentException.class,()->BakeryBatchRecipe.bake(before,"bakery_cake"));
    var full=box("bakery_bread");var rows=full.getCompound("components").getList("minecraft:container",10);
    rows.getCompound(0).getCompound("item").putInt("count",4);rows.getCompound(1).getCompound("item").putInt("count",2);
    for(int n=rows.size();n<27;n++){var e=new NbtCompound();e.putInt("slot",n);e.put("item",item("stone",64));rows.add(e);}
    var snapshot=full.copy();assertThrows(IllegalArgumentException.class,()->BakeryBatchRecipe.bake(full,"bakery_bread"));assertEquals(snapshot,full);
  }
}

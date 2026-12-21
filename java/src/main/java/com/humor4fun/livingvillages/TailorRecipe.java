package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.BannerPatternsComponent;
import net.minecraft.block.entity.BannerPatterns;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;

/** One supplied native carrier is the entire checked input/credit unit. */
final class TailorRecipe {
  static final String ID="tailor_commission";
  static final List<String> COLORS=List.of("white","orange","magenta","light_blue","yellow","lime","pink","gray","light_gray","cyan","purple","blue","brown","green","red","black");
  static final Set<String> PATTERNS=Set.of("plain","white_cross","black_border");
  record Design(String kind,String color,String pattern) {
    Design {
      if(!Set.of("textile","bed","banner","bandage").contains(kind)||!COLORS.contains(color)||!PATTERNS.contains(pattern)
          ||!kind.equals("banner")&&!pattern.equals("plain")||kind.equals("bandage")&&!color.equals("white"))
        throw new IllegalArgumentException("Choose a listed textile design; bandages use white wool only");
    }
    String receipt(){return "Tailor receipt: "+kind+", "+color+", "+pattern+"; native goods in supplied bundle"+(kind.equals("bandage")?"; material only, no healing effect":"");}
  }
  static Design design(JsonObject o){
    if(!o.has("commission")||!o.get("commission").isJsonObject())throw new IllegalArgumentException("Missing Tailor commission");
    var c=o.getAsJsonObject("commission");
    try{return new Design(c.get("kind").getAsString(),c.get("color").getAsString(),c.get("pattern").getAsString());}
    catch(NullPointerException|UnsupportedOperationException ex){throw new IllegalArgumentException("Malformed Tailor commission",ex);}
  }
  static Design design(NbtCompound r){return new Design(r.getString("textileKind"),r.getString("textileColor"),r.getString("textilePattern"));}
  static Item item(String id){return Registries.ITEM.getOrEmpty(Identifier.of(id)).orElseThrow(()->new IllegalArgumentException("Native textile item unavailable: "+id));}
  static Map<String,Integer> inputs(Design c){
    var r=new LinkedHashMap<String,Integer>();String wool="minecraft:"+c.color()+"_wool";
    switch(c.kind()){
      case "textile" -> {r.put("minecraft:string",4);if(!c.color().equals("white"))r.put("minecraft:"+c.color()+"_dye",1);}
      case "bed" -> {r.put(wool,3);r.put("minecraft:oak_planks",3);}
      case "banner" -> {r.put(wool,6);r.put("minecraft:stick",1);if(!c.pattern().equals("plain"))r.put("minecraft:"+(c.pattern().equals("white_cross")?"white":"black")+"_dye",1);}
      case "bandage" -> {r.put("minecraft:white_wool",1);r.put("minecraft:string",2);}
    }return r;
  }
  static ItemStack output(ServerWorld w,Design c){
    var output=new ItemStack(c.kind().equals("bandage")?VillageBlocks.BANDAGE:item("minecraft:"+c.color()+"_"+(c.kind().equals("textile")?"wool":c.kind())),c.kind().equals("bandage")?2:1);
    if(c.kind().equals("banner")&&!c.pattern().equals("plain")){
      var pattern=c.pattern().equals("white_cross")?BannerPatterns.CROSS:BannerPatterns.BORDER;
      var color=c.pattern().equals("white_cross")?DyeColor.WHITE:DyeColor.BLACK;
      output.set(DataComponentTypes.BANNER_PATTERNS,new BannerPatternsComponent.Builder().add(w.getRegistryManager().get(RegistryKeys.BANNER_PATTERN).entryOf(pattern),color).build());
    }return output;
  }
  static ItemStack transform(ServerWorld w,Design c,ItemStack original){
    var contents=original.get(DataComponentTypes.BUNDLE_CONTENTS);
    if(!(original.isOf(Items.BUNDLE)||original.isOf(VillageBlocks.TAILOR_CARRIER))||original.getCount()!=1||contents==null)throw new IllegalArgumentException("Select one supplied Tailor Carrier or vanilla ingredient bundle");
    var items=new ArrayList<ItemStack>();for(var stack:contents.iterateCopy())items.add(stack);
    for(var e:inputs(c).entrySet()){
      int left=e.getValue();var expected=new ItemStack(item(e.getKey()));
      for(var stack:items)if(left>0&&ItemStack.areItemsAndComponentsEqual(stack,expected)){
        int take=Math.min(left,stack.getCount());stack.decrement(take);left-=take;
      }
      if(left>0)throw new IllegalArgumentException("Tailor needs "+e.getValue()+" plain "+e.getKey()+" in the bundle");
    }
    items.removeIf(ItemStack::isEmpty);items.add(output(w,c));
    var result=new BundleContentsComponent(items);
    if(result.getOccupancy().compareTo(org.apache.commons.lang3.math.Fraction.ONE)>0)throw new IllegalArgumentException("Ingredient bundle needs capacity for finished goods; remove extra contents");
    var paid=original.copy();paid.set(DataComponentTypes.BUNDLE_CONTENTS,result);return paid;
  }
  static NbtCompound prepare(ServerWorld w,NbtCompound r,JsonObject order){
    var c=design(order);var original=NativeStoreCustody.payload(w,r);var paid=transform(w,c,original);
    r.putString("recipe",ID);r.putInt("recipeCustody",1);
    r.putString("textileKind",c.kind());r.putString("textileColor",c.color());r.putString("textilePattern",c.pattern());
    TailorDelivery.bind(w,r,order);
    r.put("inputSnapshot",original.encode(w.getRegistryManager()));r.put("creditPayload",paid.encode(w.getRegistryManager()));validate(w,r);return r;
  }
  static void validate(ServerWorld w,NbtCompound r){
    TailorCustodyProtocol.require(r);if(NativeCustody.terminal(r))return;
    var original=BakerRecipe.decode(w,r.getCompound("inputSnapshot"));
    if(!original.encode(w.getRegistryManager()).equals(r.getCompound("payload"))||!transform(w,design(r),original).encode(w.getRegistryManager()).equals(r.getCompound("creditPayload")))throw new IllegalStateException("Tailor native recipe authority mismatch; preserve WAL");
  }
  static ItemStack credit(ServerWorld w,NbtCompound r){validate(w,r);return BakerRecipe.decode(w,r.getCompound(r.getBoolean("returning")?"payload":"creditPayload"));}
  private TailorRecipe(){}
}

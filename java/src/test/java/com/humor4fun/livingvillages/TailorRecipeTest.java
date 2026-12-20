package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import org.junit.jupiter.api.*;

class TailorRecipeTest {
  @BeforeAll static void bootstrap(){SharedConstants.createGameVersion();Bootstrap.initialize();}
  private static ItemStack bundle(ItemStack... items){var b=new ItemStack(Items.BUNDLE);b.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(items)));return b;}
  @Test void nativeBedTransformsRealMatchingWoolOakAndKeepsOuterMetadata(){
    var original=bundle(new ItemStack(Items.RED_WOOL,3),new ItemStack(Items.OAK_PLANKS,3));original.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Owned bag"));var before=original.copy();
    var paid=TailorRecipe.transform(null,new TailorRecipe.Design("bed","red","plain"),original);
    assertTrue(ItemStack.areEqual(original,before));assertEquals(paid.get(DataComponentTypes.CUSTOM_NAME),original.get(DataComponentTypes.CUSTOM_NAME));
    var items=paid.get(DataComponentTypes.BUNDLE_CONTENTS);assertEquals(items.size(),1);assertTrue(items.get(0).isOf(Items.RED_BED));assertEquals(items.getOccupancy(),org.apache.commons.lang3.math.Fraction.ONE);
  }
  @Test void nativeSpecialInputsWrongColorWrongWoodAndFinishedCapacityRefuseWithoutMutation(){
    var design=new TailorRecipe.Design("bed","red","plain");var named=new ItemStack(Items.RED_WOOL,3);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Do not spend"));
    for(var b:List.of(bundle(named,new ItemStack(Items.OAK_PLANKS,3)),bundle(new ItemStack(Items.BLUE_WOOL,3),new ItemStack(Items.OAK_PLANKS,3)),bundle(new ItemStack(Items.RED_WOOL,3),new ItemStack(Items.BIRCH_PLANKS,3)),bundle(new ItemStack(Items.RED_WOOL,3),new ItemStack(Items.OAK_PLANKS,3),new ItemStack(Items.DIAMOND)))){
      var before=b.copy();assertThrows(IllegalArgumentException.class,()->TailorRecipe.transform(null,design,b));assertTrue(ItemStack.areEqual(before,b));
    }
  }
  @Test void designValidationDoesNotPromiseUnsupportedPatternsOrHealing(){
    assertThrows(IllegalArgumentException.class,()->new TailorRecipe.Design("bed","red","white_cross"));assertThrows(IllegalArgumentException.class,()->new TailorRecipe.Design("bandage","red","plain"));assertThrows(IllegalArgumentException.class,()->new TailorRecipe.Design("banner","red","lore"));
    assertEquals(TailorRecipe.inputs(new TailorRecipe.Design("bandage","white","plain")),java.util.Map.of("minecraft:white_wool",1,"minecraft:string",2));
    assertTrue(new TailorRecipe.Design("bandage","white","plain").receipt().contains("no healing"));
  }
}

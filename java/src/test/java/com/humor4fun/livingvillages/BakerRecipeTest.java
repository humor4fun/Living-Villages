package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.item.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.text.Text;
import org.junit.jupiter.api.*;

class BakerRecipeTest {
  @BeforeAll static void bootstrap(){SharedConstants.createGameVersion();Bootstrap.initialize();}
  @Test void bakeryAcceptsOnlyEnoughRealPlainWheatAndPreservesSpecialIngredients(){
    assertDoesNotThrow(()->BakerRecipe.ingredient(new ItemStack(Items.WHEAT,3)));
    assertDoesNotThrow(()->BakerRecipe.ingredient(new ItemStack(Items.WHEAT,64)));
    for(var item:new ItemStack[]{ItemStack.EMPTY,new ItemStack(Items.WHEAT,2),new ItemStack(Items.SUGAR,3),new ItemStack(Items.BREAD,3)})
      assertThrows(IllegalArgumentException.class,()->BakerRecipe.ingredient(item));
    var named=new ItemStack(Items.WHEAT,12);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Seed collection"));var copy=named.copy();
    assertThrows(IllegalArgumentException.class,()->BakerRecipe.ingredient(named));assertTrue(ItemStack.areEqual(copy,named));
  }
}

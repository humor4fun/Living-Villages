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

  @Test void craftedCarrierIsNativeInteractiveAndEnabledWithOnlyVanillaFeatures(){
    var item=VillageBlocks.TAILOR_CARRIER;
    assertInstanceOf(BundleItem.class,item);
    var baseline=net.minecraft.resource.featuretoggle.FeatureFlags.VANILLA_FEATURES;
    assertTrue(baseline.contains(net.minecraft.resource.featuretoggle.FeatureFlags.VANILLA));
    assertFalse(baseline.contains(net.minecraft.resource.featuretoggle.FeatureFlags.BUNDLE));
    assertFalse(baseline.contains(net.minecraft.resource.featuretoggle.FeatureFlags.TRADE_REBALANCE));
    assertEquals(baseline,net.minecraft.resource.featuretoggle.FeatureFlags.DEFAULT_ENABLED_FEATURES);
    // Test-only native gate, without allocating an Item/entry after registry freeze.
    var experimental=new net.minecraft.resource.featuretoggle.ToggleableFeature(){
      public net.minecraft.resource.featuretoggle.FeatureSet getRequiredFeatures(){return net.minecraft.resource.featuretoggle.FeatureSet.of(net.minecraft.resource.featuretoggle.FeatureFlags.BUNDLE);}
    };
    assertTrue(experimental.getRequiredFeatures().contains(net.minecraft.resource.featuretoggle.FeatureFlags.BUNDLE));
    assertFalse(experimental.getRequiredFeatures().isSubsetOf(baseline));
    assertFalse(experimental.isEnabled(baseline));
    assertTrue(item.getRequiredFeatures().isSubsetOf(baseline));
    assertTrue(item.isEnabled(net.minecraft.resource.featuretoggle.FeatureFlags.VANILLA_FEATURES));
    var empty=new ItemStack(item);assertEquals(empty.getMaxCount(),1);assertNotNull(empty.get(DataComponentTypes.BUNDLE_CONTENTS));assertTrue(empty.get(DataComponentTypes.BUNDLE_CONTENTS).isEmpty());
  }
  @Test void craftedCarrierTransformsWithoutConversionAndRetainsUnknownNativeComponents(){
    var b=new ItemStack(VillageBlocks.TAILOR_CARRIER);
    var opaque=new net.minecraft.nbt.NbtCompound();opaque.putString("foreign:opaque","original owner");
    b.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(opaque));b.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Made at home"));
    var keepsake=new ItemStack(Items.WHITE_WOOL,2);keepsake.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Do not spend"));
    b.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(new ItemStack(Items.STRING,8),keepsake)));
    var original=b.copy();var paid=TailorRecipe.transform(null,new TailorRecipe.Design("textile","white","plain"),b);
    assertTrue(ItemStack.areEqual(original,b));assertTrue(paid.isOf(VillageBlocks.TAILOR_CARRIER));assertEquals(paid.get(DataComponentTypes.CUSTOM_DATA),b.get(DataComponentTypes.CUSTOM_DATA));
    assertTrue(paid.get(DataComponentTypes.BUNDLE_CONTENTS).stream().anyMatch(i->ItemStack.areEqual(i,keepsake)));
    assertEquals(paid.get(DataComponentTypes.BUNDLE_CONTENTS).stream().filter(i->i.isOf(Items.STRING)).mapToInt(ItemStack::getCount).sum(),4);
    var fake=new ItemStack(Items.PAPER);fake.set(DataComponentTypes.BUNDLE_CONTENTS,b.get(DataComponentTypes.BUNDLE_CONTENTS));
    assertThrows(IllegalArgumentException.class,()->TailorRecipe.transform(null,new TailorRecipe.Design("textile","white","plain"),fake));
  }
}

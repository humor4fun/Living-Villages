package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import org.junit.jupiter.api.*;

class BathhouseServiceTest {
  @BeforeAll static void bootstrap() { SharedConstants.createGameVersion();Bootstrap.initialize(); }

  @Test void acceptsOnlyExplicitNativeWaterAndReusableWhiteWool() {
    assertTrue(BathhouseService.plain(new ItemStack(Items.WATER_BUCKET),Items.WATER_BUCKET));
    assertTrue(BathhouseService.plain(new ItemStack(Items.WHITE_WOOL,3),Items.WHITE_WOOL));
    assertFalse(BathhouseService.plain(new ItemStack(Items.LAVA_BUCKET),Items.WATER_BUCKET));
    assertFalse(BathhouseService.plain(new ItemStack(Items.GRAY_WOOL),Items.WHITE_WOOL));
    assertFalse(BathhouseService.plain(ItemStack.EMPTY,Items.WHITE_WOOL));
  }

  @Test void refusesNativeMetadataWithoutReplacingOrStrippingIt() {
    var water=new ItemStack(Items.WATER_BUCKET);
    water.set(DataComponentTypes.CUSTOM_NAME,Text.literal("My keepsake"));
    var original=water.copy();
    assertFalse(BathhouseService.plain(water,Items.WATER_BUCKET));
    assertTrue(ItemStack.areEqual(water,original));
    var towel=new ItemStack(Items.WHITE_WOOL);
    var data=new NbtCompound();data.putString("other-addon","preserve");
    towel.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));
    original=towel.copy();
    assertFalse(BathhouseService.plain(towel,Items.WHITE_WOOL));
    assertTrue(ItemStack.areEqual(towel,original));
  }
}

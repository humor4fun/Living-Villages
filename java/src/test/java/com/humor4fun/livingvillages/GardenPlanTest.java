package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import org.junit.jupiter.api.*;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.text.Text;

class GardenPlanTest {
  @BeforeAll static void bootstrap(){net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();}
  static JsonObject plan(){var p=new JsonObject();p.addProperty("version",1);p.addProperty("kind","garden");p.addProperty("reserve",8);p.addProperty("cursor",0);var cells=new JsonArray();for(int x=0;x<3;x+=2)for(int z=0;z<3;z+=2)cells.add(GardenPlan.cell(x,64,z,"berries","minecraft:dirt"));p.add("cells",cells);return p;}
  @Test void invalidOrDuplicateCellsFailClosedWithoutChangingRawJournal(){
    var p=plan();assertEquals(4,GardenPlan.validate(p).getAsJsonArray("cells").size());String original=p.toString();
    for(int n=0;n<5;n++){var bad=p.deepCopy();switch(n){case 0->bad.addProperty("reserve",0);case 1->bad.addProperty("cursor",9);case 2->bad.getAsJsonArray("cells").add(bad.getAsJsonArray("cells").get(0).deepCopy());case 3->bad.getAsJsonArray("cells").get(0).getAsJsonObject().addProperty("plant","invented_herb");case 4->bad.getAsJsonArray("cells").get(1).getAsJsonObject().getAsJsonObject("at").addProperty("x",4);}
      String raw=bad.toString();assertThrows(IllegalArgumentException.class,()->GardenPlan.validate(bad));assertEquals(raw,bad.toString());
    }assertEquals(original,p.toString());
  }
  @Test void nativeMaturitySoilAndRealInputsNeverConsumeSpecialBelongings(){
    assertFalse(GardenerOrders.mature("berries",Blocks.SWEET_BERRY_BUSH.getDefaultState().with(SweetBerryBushBlock.AGE,2)));
    assertTrue(GardenerOrders.mature("berries",Blocks.SWEET_BERRY_BUSH.getDefaultState().with(SweetBerryBushBlock.AGE,3)));
    assertFalse(GardenerOrders.mature("oak",Blocks.OAK_SAPLING.getDefaultState()));assertFalse(GardenerOrders.soil("wheat",Blocks.DIRT.getDefaultState()));assertTrue(GardenerOrders.soil("wheat",Blocks.FARMLAND.getDefaultState()));
    var inv=new SimpleInventory(3);var named=new ItemStack(Items.SWEET_BERRIES,8);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Keepsake"));inv.setStack(0,named.copy());inv.setStack(1,new ItemStack(Items.SWEET_BERRIES));assertTrue(FarmerOrders.take(inv,GardenerOrders.seed("berries"),1));assertFalse(FarmerOrders.take(inv,GardenerOrders.seed("berries"),1));assertTrue(ItemStack.areEqual(named,inv.getStack(0)));
  }
}

package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import org.junit.jupiter.api.*;

class ClerkLedgerTest {
  @BeforeAll static void bootstrap(){SharedConstants.createGameVersion();Bootstrap.initialize();}
  static JsonObject order(String id,String state){var o=new JsonObject();o.addProperty("id",id);o.addProperty("service","native_delivery");o.addProperty("state",state);o.addProperty("reason","Supply the selected input slot");return o;}
  @Test void legacyPageKeepsIdentityAndDoesNotInventPendingDelivery(){
    var ledger=ClerkLedger.empty();var row=order("issued:1","prepared");row.addProperty("event","issued:1:pending");ledger.getAsJsonArray("entries").add(row);assertTrue(ClerkLedger.page(ledger,0).contains("Not a committed delivery"));assertTrue(ClerkLedger.page(ledger,0).contains("issued:1:pending"));
    var migrated=ClerkEvents.upgrade(ledger);assertEquals(ledger.get("entries"),migrated.get("legacy"));assertTrue(migrated.getAsJsonArray("entries").isEmpty());
  }
  static ItemStack bundle(){var item=new ItemStack(Items.BUNDLE);item.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Family writing bag"));item.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(new ItemStack(Items.PAPER,2),new ItemStack(Items.BOOK,2),new ItemStack(Items.INK_SAC,2))));return item;}
  @Test void copyPaysOnlyRealWritingSuppliesAndPreservesOriginalNativeMetadata(){
    var original=bundle();var snapshot=original.copy();var paid=ClerkRecipe.paid(original,"issued:1","issued:9:committed\nnative_delivery: Committed delivery");assertTrue(ItemStack.areEqual(original,snapshot));assertEquals(original.get(DataComponentTypes.CUSTOM_NAME),paid.get(DataComponentTypes.CUSTOM_NAME));
    int copies=0,paper=0,books=0,ink=0;for(var s:paid.get(DataComponentTypes.BUNDLE_CONTENTS).iterate()){if(s.get(DataComponentTypes.CUSTOM_NAME)!=null)copies+=s.getCount();else if(s.isOf(Items.PAPER))paper+=s.getCount();else if(s.isOf(Items.BOOK))books+=s.getCount();else if(s.isOf(Items.INK_SAC))ink+=s.getCount();}assertEquals(1,copies);assertEquals(1,paper);assertEquals(1,books);assertEquals(1,ink);
    var named=new ItemStack(Items.PAPER);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Personal note"));original.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(named,new ItemStack(Items.BOOK),new ItemStack(Items.INK_SAC))));snapshot=original.copy();assertThrows(IllegalArgumentException.class,()->ClerkRecipe.paid(original,"issued:2","Page"));assertTrue(ItemStack.areEqual(original,snapshot));
  }
}

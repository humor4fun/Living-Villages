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
  @Test void duplicateRecoveryKeepsOneIdentityAndNoPendingDelivery(){
    var o=order("issued:1","prepared");var ledger=ClerkLedger.update(ClerkLedger.empty(),List.of(o,o));assertEquals(1,ledger.getAsJsonArray("entries").size());assertTrue(ClerkLedger.page(ledger,0).contains("Not a committed delivery"));
    ledger=ClerkLedger.update(ledger,List.of(order("issued:1","completed")));for(int n=0;n<12;n++)ledger=ClerkLedger.update(ledger,List.of(o,order("issued:1","completed")));
    assertEquals(1,ledger.getAsJsonArray("entries").size());assertEquals("issued:1:committed",ledger.getAsJsonArray("entries").get(0).getAsJsonObject().get("event").getAsString());
  }
  @Test void fullLedgerPreservesEveryRetainedIdentityAndSourceOrders(){
    var orders=new ArrayList<JsonObject>();for(int n=0;n<65;n++)orders.add(order("issued:"+(n+1),"working"));var original=orders.toString();var ledger=ClerkLedger.update(ClerkLedger.empty(),orders);assertEquals(64,ledger.getAsJsonArray("entries").size());assertEquals(original,orders.toString());
    var next=ClerkLedger.update(ledger,List.of(order("issued:1","completed"),order("issued:65","completed")));assertEquals("completed",next.getAsJsonArray("entries").get(0).getAsJsonObject().get("state").getAsString());assertFalse(next.toString().contains("issued:65"));
  }
  static ItemStack bundle(){var item=new ItemStack(Items.BUNDLE);item.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Family writing bag"));item.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(new ItemStack(Items.PAPER,2),new ItemStack(Items.BOOK,2),new ItemStack(Items.INK_SAC,2))));return item;}
  @Test void copyPaysOnlyRealWritingSuppliesAndPreservesOriginalNativeMetadata(){
    var original=bundle();var snapshot=original.copy();var paid=ClerkRecipe.paid(original,"issued:1","issued:9:committed\nnative_delivery: Committed delivery");assertTrue(ItemStack.areEqual(original,snapshot));assertEquals(original.get(DataComponentTypes.CUSTOM_NAME),paid.get(DataComponentTypes.CUSTOM_NAME));
    int copies=0,paper=0,books=0,ink=0;for(var s:paid.get(DataComponentTypes.BUNDLE_CONTENTS).iterate()){if(s.get(DataComponentTypes.CUSTOM_NAME)!=null)copies+=s.getCount();else if(s.isOf(Items.PAPER))paper+=s.getCount();else if(s.isOf(Items.BOOK))books+=s.getCount();else if(s.isOf(Items.INK_SAC))ink+=s.getCount();}assertEquals(1,copies);assertEquals(1,paper);assertEquals(1,books);assertEquals(1,ink);
    var named=new ItemStack(Items.PAPER);named.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Personal note"));original.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(named,new ItemStack(Items.BOOK),new ItemStack(Items.INK_SAC))));snapshot=original.copy();assertThrows(IllegalArgumentException.class,()->ClerkRecipe.paid(original,"issued:2","Page"));assertTrue(ItemStack.areEqual(original,snapshot));
  }
}

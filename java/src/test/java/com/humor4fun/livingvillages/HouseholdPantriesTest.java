package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class HouseholdPantriesTest {
  @TempDir Path directory;
  @BeforeAll static void bootstrap(){SharedConstants.createGameVersion();Bootstrap.initialize();}
  @Test void boundedTargetsContainActualFoodAndNeverAuthorizeSeedOrToolConsumption(){
    for(String id:List.of("minecraft:bread","minecraft:apple","minecraft:cooked_beef")){HouseholdPantries.validateTarget(id,0);HouseholdPantries.validateTarget(id,3456);assertThrows(IllegalArgumentException.class,()->HouseholdPantries.validateTarget(id,-1));assertThrows(IllegalArgumentException.class,()->HouseholdPantries.validateTarget(id,3457));}
    for(String id:List.of("minecraft:wheat_seeds","minecraft:bread_fake","mod:bread","minecraft:diamond_pickaxe"))assertThrows(IllegalArgumentException.class,()->HouseholdPantries.validateTarget(id,16));
  }
  @Test void nativeFoodCountsIncludeNamedLoreItemsAndNeverMutateThem(){
    var inv=new SimpleInventory(2);var original=new ItemStack(Items.BREAD,8);original.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Family heirloom food"));original.set(DataComponentTypes.LORE,new LoreComponent(List.of(Text.literal("Native lore"))));inv.setStack(0,original);
    assertEquals(8,HouseholdPantries.counts(inv).get("minecraft:bread"));assertSame(original,inv.getStack(0));assertEquals(1,HouseholdPantries.empty(inv));assertEquals("Family heirloom food",original.getName().getString());
  }
  @Test void wholeSurplusNeverBorrowsApprovedStockAndRetiredZeroCanDrain(){
    assertFalse(HouseholdPantries.wholeSurplus(70,64,64));assertTrue(HouseholdPantries.wholeSurplus(70,64,6));assertFalse(HouseholdPantries.wholeSurplus(70,68,6));assertFalse(HouseholdPantries.wholeSurplus(64,64,1));assertFalse(HouseholdPantries.wholeSurplus(70,64,0));assertTrue(HouseholdPantries.wholeSurplus(70,0,64));assertFalse(HouseholdPantries.wholeSurplus(66,64,6));
  }
  @Test void nativeTargetSlotBudgetCombinesFoodTypesWithoutChangingSavedNumericCompatibility(){
    var targets=JsonParser.parseString("[{\"item\":\"minecraft:bread\",\"count\":1728}]").getAsJsonArray();assertEquals(27,HouseholdPantries.targetSlots(targets));
    targets.add(JsonParser.parseString("{\"item\":\"minecraft:apple\",\"count\":1}"));assertEquals(28,HouseholdPantries.targetSlots(targets));targets.get(0).getAsJsonObject().addProperty("count",1664);targets.get(1).getAsJsonObject().addProperty("count",64);assertEquals(27,HouseholdPantries.targetSlots(targets));
    HouseholdPantries.validateTarget("minecraft:bread",3456); // Existing saves remain readable; admission has the tighter aggregate rule.
  }
  static NbtCompound pantryRecord(){
    var worker=UUID.randomUUID();var source=new NbtCompound();source.putLong("pos",1);source.putUuid("store",UUID.randomUUID());source.putInt("slot",0);
    var dest=new NbtCompound();dest.putLong("pos",2);dest.putUuid("store",worker);dest.putInt("slot",0);dest.putString("kind","pantry-pack");
    var item=new NbtCompound();item.putString("id","minecraft:bread");item.putInt("count",8);var unknown=new NbtCompound();unknown.putUuid("owner",UUID.randomUUID());item.put("opaque",unknown);
    var r=NativeCustody.prepared(source,dest,item);r.putString("pantryLeg","pickup");r.putString("pantry","pantry:unit");r.putString("pantrySnapshot","{}");r.putString("home","cottage@1,64,1");r.putString("village","town");r.putUuid("staff",worker);r.putInt("packSlot",0);r.putLong("foodSource",1);r.putLong("foodDestination",3);r.putString("parent","");r.putBoolean("surplus",false);r.putString("item","minecraft:bread");r.putInt("count",8);NativeCustody.require(r);return r;
  }
  @Test void journalRetainsOpaquePayloadRejectsChangedBindingsAndAllowsOnlyOneWaySettlement()throws Exception {
    var path=directory.resolve("pantry.nbt");var journal=new CustodyJournal(path);String id=journal.issue();var r=pantryRecord();journal.put(id,r);
    var owned=r.copy();owned.putString("phase","owned");var changed=owned.copy();changed.putString("pantry","different-household");assertThrows(java.io.IOException.class,()->journal.put(id,changed));journal.put(id,owned);
    var fresh=new CustodyJournal(path);assertEquals(r.getCompound("payload"),fresh.get(id).getCompound("payload"));
    var admit=owned.copy();admit.putString("phase","admit");admit.put("admission",r.getCompound("destination").copy());fresh.put(id,admit);
    var done=admit.copy();done.putString("phase","done");done.remove("payload");fresh.put(id,done);
    var settled=done.copy();settled.putBoolean("settled",true);fresh.put(id,settled);assertThrows(java.io.IOException.class,()->fresh.put(id,done));
    assertTrue(new CustodyJournal(path).get(id).getBoolean("settled"));
  }
  @Test void staffAndPhysicalPackIdentityCannotBeSubstitutedDuringRecovery(){
    var r=pantryRecord();var edited=r.copy();edited.putUuid("staff",UUID.randomUUID());var badStaff=edited;assertThrows(IllegalStateException.class,()->NativeCustody.require(badStaff));
    edited=r.copy();edited.putInt("packSlot",18);var invalid=edited;assertThrows(IllegalStateException.class,()->NativeCustody.require(invalid));
  }
  @Test void householdIdentityUsesSavedBuildingOriginAndExistingBedWithoutChangingLegacyRecord(){
    var town=JsonParser.parseString("{\"completed\":[{\"file\":\"cottage--legacy\",\"x\":10,\"y\":64,\"z\":20,\"beds\":[{\"x\":1,\"y\":0,\"z\":2}]}]}").getAsJsonObject();var resident=new JsonObject();resident.addProperty("bed",new net.minecraft.util.math.BlockPos(11,64,22).asLong());String before=town.toString();assertEquals("cottage--legacy@10,64,20",HouseholdPantries.home(town,resident));assertEquals(before,town.toString());resident.remove("bed");assertNull(HouseholdPantries.home(town,resident));
  }
  static NbtCompound loss(String reason){
    var loss=new NbtCompound();loss.putInt("version",1);loss.putLong("at",2);loss.putString("reason",reason);loss.put("receipts",new NbtCompound());loss.putString("delegate","");loss.putString("state","observed");return loss;
  }
  @Test void unavailableAndUnloadedAreNotPermanentRemovalAuthority(){
    for(String reason:List.of("UNLOADED_TO_CHUNK","UNLOADED_WITH_PLAYER","CHANGED_DIMENSION","UNKNOWN")){
      var r=pantryRecord();r.put(PantryRecovery.LOSS,loss(reason));assertThrows(IllegalStateException.class,()->NativeCustody.require(r));
    }
    for(String reason:List.of("KILLED","DISCARDED")){var r=pantryRecord();r.put(PantryRecovery.LOSS,loss(reason));NativeCustody.require(r);}
  }
  @Test void removedFoodRetainsIssuedPrefixAndOnlyCheckedTypedReturnCanRetirePayload()throws Exception {
    var path=directory.resolve("removed.nbt");var journal=new CustodyJournal(path);String id=journal.issue();var start=pantryRecord();journal.put(id,start);
    var owned=start.copy();owned.putString("phase","owned");journal.put(id,owned);
    var observed=owned.copy();observed.put(PantryRecovery.LOSS,loss("DISCARDED"));journal.put(id,observed);
    var forged=observed.copy();forged.put("source",start.getCompound("destination").copy());assertThrows(java.io.IOException.class,()->journal.put(id,forged));
    var proved=observed.copy();var owner=proved.getCompound(PantryRecovery.LOSS);owner.putString("state","proved");owner.putString("owner","wal");owner.put("payload",owned.getCompound("payload").copy());journal.put(id,proved);
    var reopened=new CustodyJournal(path);assertEquals(owned.getCompound("payload"),reopened.get(id).getCompound(PantryRecovery.LOSS).getCompound("payload"));
    var planned=proved.copy();planned.getCompound(PantryRecovery.LOSS).putString("state","planned");planned.put(PantryRecovery.RETURN,start.getCompound("source").copy());reopened.put(id,planned);
    var retarget=planned.copy();retarget.getCompound(PantryRecovery.RETURN).putInt("slot",5);assertThrows(java.io.IOException.class,()->reopened.put(id,retarget));
    var done=planned.copy();done.getCompound(PantryRecovery.LOSS).putString("state","done");done.getCompound(PantryRecovery.LOSS).remove("payload");done.remove("payload");done.putString("phase","done");done.put("admission",start.getCompound("destination").copy());done.putBoolean("settled",true);reopened.put(id,done);
    assertFalse(new CustodyJournal(path).get(id).contains("payload"));assertThrows(java.io.IOException.class,()->reopened.put(id,planned));
  }
  @Test void entityIoClosureIsAppendOnlyAndCannotDiscardAnEarlierNativePrefix()throws Exception {
    var journal=new CustodyJournal(directory.resolve("chunks.nbt"));String id=journal.issue();var r=pantryRecord();journal.put(id,r);
    var first=r.copy();var chunks=new net.minecraft.nbt.NbtList();chunks.add(net.minecraft.nbt.NbtLong.of(1));first.put(PantryRecovery.CHUNKS,chunks);journal.put(id,first);
    var next=first.copy();next.getList(PantryRecovery.CHUNKS,4).add(net.minecraft.nbt.NbtLong.of(2));journal.put(id,next);
    var truncated=next.copy();truncated.getList(PantryRecovery.CHUNKS,4).remove(0);assertThrows(java.io.IOException.class,()->journal.put(id,truncated));
    assertEquals(2,journal.get(id).getList(PantryRecovery.CHUNKS,4).size());
  }

}

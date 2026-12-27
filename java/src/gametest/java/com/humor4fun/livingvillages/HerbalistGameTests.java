package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.*;
import net.minecraft.entity.effect.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

/** Authored native acceptance; must run under an admitted exact-head server plan. */
public class HerbalistGameTests implements FabricGameTest {
  static ItemStack kit(String recipe,boolean bundle){
    var r=HerbalRecipe.recipes().get(recipe);var contents=new ArrayList<ItemStack>();
    for(var input:r.inputs().entrySet())contents.add(new ItemStack(input.getKey(),input.getValue()));
    var original=new ItemStack(bundle?Items.BUNDLE:Items.BLUE_SHULKER_BOX);
    if(bundle)original.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(contents));
    else original.set(DataComponentTypes.CONTAINER,ContainerComponent.fromStacks(contents));
    original.set(DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Clinic keepsake kit"));
    var data=new NbtCompound();data.putString("foreign","exact native component");original.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));return original;
  }
  static int count(ItemStack kit,Item item){
    var contents=kit.isOf(Items.BUNDLE)?kit.get(DataComponentTypes.BUNDLE_CONTENTS).stream():kit.get(DataComponentTypes.CONTAINER).stream();
    return contents.filter(s->s.isOf(item)).mapToInt(ItemStack::getCount).sum();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="herbal-recipes",tickLimit=100)
  public void herbalNativeRecipesContainersMetadataShortagesAndWeight(TestContext c){
    for(String recipe:HerbalRecipe.recipes().keySet())for(boolean bundle:List.of(false,true)){
      var before=kit(recipe,bundle);var snapshot=before.copy();var after=HerbalRecipe.paid(recipe,before);var r=HerbalRecipe.recipes().get(recipe);
      var shared=NativeCatalog.index().getAsJsonObject("services").getAsJsonObject(recipe);var expectedInputs=new HashMap<String,Integer>();
      for(var input:shared.getAsJsonArray("inputs")){var value=input.getAsJsonObject();expectedInputs.put(value.get("item").getAsString(),value.get("count").getAsInt());}
      var nativeInputs=new HashMap<String,Integer>();r.inputs().forEach((item,n)->nativeInputs.put(net.minecraft.registry.Registries.ITEM.getId(item).toString(),n));
      c.assertTrue(expectedInputs.equals(nativeInputs),"Recipes must match the Bedrock service registry exactly");var output=shared.getAsJsonArray("outputs").get(0).getAsJsonObject();
      c.assertTrue(output.get("item").getAsString().equals(net.minecraft.registry.Registries.ITEM.getId(r.output()).toString())&&output.get("count").getAsInt()==r.count(),"Output identity and quantity match both editions");
      c.assertTrue(ItemStack.areEqual(before,snapshot),"Detached recipe must leave live native input untouched");
      c.assertEquals(count(after,r.output()),r.count(),"Exact paid native output");
      for(var input:r.inputs().keySet())c.assertEquals(count(after,input),0,"Every complete ingredient consumed");
      c.assertTrue(before.get(DataComponentTypes.CUSTOM_NAME).equals(after.get(DataComponentTypes.CUSTOM_NAME))&&before.get(DataComponentTypes.CUSTOM_DATA).equals(after.get(DataComponentTypes.CUSTOM_DATA)),"Native outer metadata survives");
      for(var input:r.inputs().keySet()){
        var missing=kit(recipe,bundle);var entries=new ArrayList<ItemStack>();
        for(var e:r.inputs().entrySet())if(e.getKey()!=input)entries.add(new ItemStack(e.getKey(),e.getValue()));
        if(bundle)missing.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(entries));else missing.set(DataComponentTypes.CONTAINER,ContainerComponent.fromStacks(entries));
        try{HerbalRecipe.paid(recipe,missing);throw new AssertionError("Missing ingredient accepted");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("Shortage"),"Actionable shortage");}
      }
    }
    var full=kit("herbal_stew",true);var contents=new ArrayList<ItemStack>();full.get(DataComponentTypes.BUNDLE_CONTENTS).iterateCopy().forEach(contents::add);contents.add(new ItemStack(Items.DIAMOND));full.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(contents));
    try{HerbalRecipe.paid("herbal_stew",full);throw new AssertionError("Stew overweight bundle accepted");}catch(IllegalArgumentException expected){}
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="herbal-effects",tickLimit=100)
  public void herbalNativeHoneyRemovesOnlyPoisonAndStewOnlyFeeds(TestContext c){
    var w=c.getWorld();var patient=c.createMockPlayer(GameMode.SURVIVAL);patient.setHealth(10);patient.getHungerManager().setFoodLevel(8);
    patient.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON,200,0));patient.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED,200,0));
    var bottle=new ItemStack(Items.HONEY_BOTTLE).finishUsing(w,patient);
    c.assertTrue(bottle.isOf(Items.GLASS_BOTTLE),"Patient receives real bottle");c.assertTrue(!patient.hasStatusEffect(StatusEffects.POISON)&&patient.hasStatusEffect(StatusEffects.SPEED),"Honey removes Poison only");
    c.assertEquals(patient.getHealth(),10f,"No instant health curing");c.assertEquals(patient.getHungerManager().getFoodLevel(),14,"Native honey restores six hunger");
    patient.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON,200,0));patient.getHungerManager().setFoodLevel(8);
    var bowl=new ItemStack(Items.MUSHROOM_STEW).finishUsing(w,patient);
    c.assertTrue(bowl.isOf(Items.BOWL),"Patient receives real bowl");c.assertTrue(patient.hasStatusEffect(StatusEffects.POISON),"Stew never cures Poison");c.assertEquals(patient.getHungerManager().getFoodLevel(),14,"Native stew restores six hunger");c.complete();
  }
  static void reset(TestContext c,BlockPos a,BlockPos b,String recipe){
    var w=c.getWorld();for(var p:List.of(a,b)){w.getChunk(p);w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p,Blocks.BARREL.getDefaultState());((AttachmentTarget)w.getWorldChunk(p)).setAttached(NativeStoreCustody.RECEIPTS,new NbtCompound());}
    NativeInventories.at(w,a).setStack(0,kit(recipe,false));
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="herbal-custody",tickLimit=400)
  public void herbalCheckedNativeWalAndIndependentChunkReloadNeverDuplicates(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(220000);var b=a.east(32);
    for(String recipe:HerbalRecipe.recipes().keySet())for(String phase:List.of("extract","owned","admit","done"))for(boolean cancel:List.of(false,true)){
      reset(c,a,b,recipe);var j=new CustodyJournal(Files.createTempDirectory("lv-herbal-").resolve("wal.nbt"));String id=j.issue();
      var adapter=new NativeStoreCustody(w,id,j);var record=HerbalRecipe.prepare(w,adapter.prepare(a,0,b,0),recipe);NativeCustody.begin(id,record,j::put,adapter);
      if(!phase.equals("extract"))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
      if(Set.of("admit","done").contains(phase))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
      if(phase.equals("done"))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
      var savedA=NativeStoreCustody.persist(w,a);var savedB=NativeStoreCustody.persist(w,b);
      CustodyGameTests.reloadParticipant(w,b,savedB);CustodyGameTests.reloadParticipant(w,a,savedA);j=new CustodyJournal(j.path());
      for(int n=0;n<6;n++){j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),cancel,j::put,new NativeStoreCustody(w,id,j));}
      int kits=0;ItemStack result=ItemStack.EMPTY;for(var inv:List.of(NativeInventories.at(w,a),NativeInventories.at(w,b)))for(int n=0;n<inv.size();n++)if(!inv.getStack(n).isEmpty()){kits++;result=inv.getStack(n);}
      c.assertEquals(kits,1,"Exactly one native kit, no repeated recipe or guessed refund");
      var r=HerbalRecipe.recipes().get(recipe);c.assertTrue(ItemStack.areEqual(result,kit(recipe,false))||ItemStack.areEqual(result,HerbalRecipe.paid(recipe,kit(recipe,false))),"Original unpaid kit or exact paid kit survives independent saves");
      c.assertTrue(NativeCustody.terminal(j.get(id)),"Checked physical custody completed");
    }c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="herbal-worksite",tickLimit=100)
  public void herbalNativeHousedStationRoomAccessAndDeathRestrictions(TestContext c){
    var w=c.getWorld();var row=NativeCatalog.find("doctor","herb_clinic");var template=NativeCatalog.template(row);
    var b=new JsonObject();b.addProperty("file",row.get("file").getAsString());var origin=c.getAbsolutePos(new BlockPos(1,3,1)).east(230000);
    b.addProperty("x",origin.getX());b.addProperty("y",origin.getY());b.addProperty("z",origin.getZ());b.add("workplaces",template.get("workplaces").deepCopy());b.add("herbalSites",template.get("herbalSites").deepCopy());
    // Use actual exported native block states, no fabricated room or fixture metadata.
    for(var raw:template.getAsJsonArray("blocks")){var cell=raw.getAsJsonArray();var at=origin.add(cell.get(0).getAsInt(),cell.get(1).getAsInt(),cell.get(2).getAsInt());w.getChunk(at);w.setBlockState(at,NativeCatalog.state(template.getAsJsonArray("palette").get(cell.get(3).getAsInt()).getAsString()));}
    var slot=template.getAsJsonArray("workplaces").asList().stream().map(JsonElement::getAsJsonObject).filter(v->v.get("role").getAsString().equals("herbalist")).findFirst().orElseThrow();
    var staff=VillageEntities.WORKER.create(w);staff.role("herbalist");var stand=HerbalistService.absolute(b,slot);staff.refreshPositionAndAngles(stand.getX()+.5,stand.getY(),stand.getZ()+.5,0,0);
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());var residents=new JsonArray();var resident=new JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("slot",row.get("file").getAsString()+":"+slot.get("slot").getAsString());
    var bed=origin.west(3);w.setBlockState(bed,Blocks.RED_BED.getDefaultState());resident.addProperty("bed",bed.asLong());residents.add(resident);town.add("residents",residents);var completed=new JsonArray();completed.add(b);town.add("completed",completed);
    c.assertTrue(HerbalistService.site(w,town,staff).stand().equals(stand),"Real catalog herb room supports production");
    try{HerbalistService.site(w,town,null);throw new AssertionError("Unloaded Herbalist accepted");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("home bed"),"Missing worker is an actionable wait, not a null failure");}
    var fixture=HerbalistService.absolute(b,slot.getAsJsonObject("station"));var saved=w.getBlockState(fixture);w.setBlockState(fixture,Blocks.AIR.getDefaultState());
    try{HerbalistService.site(w,town,staff);throw new AssertionError("Missing fixture accepted");}catch(IllegalArgumentException expected){}w.setBlockState(fixture,saved);
    var shell=HerbalistService.absolute(b,template.getAsJsonArray("herbalSites").get(0).getAsJsonObject().getAsJsonArray("shell").get(0).getAsJsonObject());var wall=w.getBlockState(shell);w.setBlockState(shell,Blocks.AIR.getDefaultState());
    try{HerbalistService.site(w,town,staff);throw new AssertionError("Broken room accepted");}catch(IllegalArgumentException expected){}w.setBlockState(shell,wall);
    for(var replacement:List.of(Blocks.WATER,Blocks.DIAMOND_BLOCK)){
      w.setBlockState(shell,replacement.getDefaultState());try{HerbalistService.site(w,town,staff);throw new AssertionError("Substituted room shell accepted");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("floor, walls and ceiling"),"Original structural materials are required");}
    }w.setBlockState(shell,wall);
    var healerSlot=template.getAsJsonArray("workplaces").asList().stream().map(JsonElement::getAsJsonObject).filter(v->v.get("role").getAsString().equals("healer")).findFirst().orElseThrow();
    var clinic=HerbalistService.absolute(b,healerSlot.getAsJsonObject("station"));var healer=VillageEntities.WORKER.create(w);healer.role("healer");healer.refreshPositionAndAngles(clinic.getX()+.5,clinic.getY(),clinic.getZ()+.5,0,0);
    var healerRecord=new JsonObject();healerRecord.addProperty("uuid",healer.getUuidAsString());residents.add(healerRecord);var stores=new JsonArray();stores.add(clinic.asLong());town.add("stores",stores);
    var state=SettlementState.get(w);state.towns.add(town);w.spawnEntity(staff);w.spawnEntity(healer);
    try{
      var order=new JsonObject();order.add("village",town.get("id"));order.addProperty("staff",staff.getUuidAsString());order.addProperty("source",stand.west().asLong());order.addProperty("destination",clinic.asLong());
      try{HerbalistService.ready(w,order,false);throw new AssertionError("Changed ingredient-store link accepted");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("original linked Herbalist ingredient store"),"Restore/cancel instructions precede any new debit or delivery");}
      staff.refreshPositionAndAngles(stand.getX()+3.7,stand.getY(),stand.getZ()+.5,0,0);
      try{HerbalistService.ready(w,order,false);throw new AssertionError("Displaced Herbalist accepted");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("walking to preparation station"),"Retained kit awaits attendance");}
      c.assertTrue(staff.work.getString("status").startsWith("Walking to "),"Approach requests navigation inside attendance radius, including the old 3–3.5 block dead zone");
      order.addProperty("staff",UUID.randomUUID().toString());try{HerbalistService.ready(w,order,false);throw new AssertionError("Unloaded Herbalist accepted");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("living assigned Herbalist"),"Missing entity does not crash recovery");}
    }finally{state.towns.remove(town);healer.discard();staff.refreshPositionAndAngles(stand.getX()+.5,stand.getY(),stand.getZ()+.5,0,0);}
    w.setBlockState(stand,Blocks.STONE.getDefaultState());try{HerbalistService.site(w,town,staff);throw new AssertionError("Blocked work access accepted");}catch(IllegalArgumentException expected){}w.setBlockState(stand,Blocks.AIR.getDefaultState());
    w.setBlockState(bed,Blocks.AIR.getDefaultState());try{HerbalistService.site(w,town,staff);throw new AssertionError("Unhoused staff accepted");}catch(IllegalArgumentException expected){}w.setBlockState(bed,Blocks.RED_BED.getDefaultState());
    staff.setHealth(0);try{HerbalistService.site(w,town,staff);throw new AssertionError("Dead staff accepted");}catch(IllegalArgumentException expected){}staff.discard();c.complete();
  }
}

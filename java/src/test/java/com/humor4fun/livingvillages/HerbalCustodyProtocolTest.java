package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** WAL authority tests, not native recipe execution; the server suite validates actual contents. */
class HerbalCustodyProtocolTest {
  static NbtCompound address(long at){var n=new NbtCompound();n.putLong("pos",at);n.putInt("slot",0);n.putUuid("store",UUID.randomUUID());return n;}
  static NbtCompound recipe(){
    var kit=new NbtCompound();kit.putString("id","minecraft:blue_shulker_box");kit.putInt("count",1);var components=new NbtCompound();components.putString("minecraft:custom_name","\"Native kit\"");kit.put("components",components);
    var r=NativeCustody.prepared(address(1),address(2),kit);r.putString("recipe","herbal_honey");r.putInt("recipeCustody",1);r.put("inputSnapshot",kit.copy());r.put("creditPayload",kit.copy());return r;
  }
  @Test void herbalWholeKitWalRejectsPartialDebitAndChangedRecipeAuthority() throws Exception {
    var j=new CustodyJournal(Files.createTempDirectory("herbal-unit-").resolve("wal.nbt"));String id=j.issue();var r=recipe();j.put(id,r);
    var owned=r.copy();owned.putString("phase","owned");j.put(id,owned);
    for(String field:List.of("recipeStage","remainder","recipe","recipeCustody","creditPayload","inputSnapshot")){
      var changed=owned.copy();
      switch(field){case "recipeStage"->changed.putString(field,"remainder_admit");case "remainder"->changed.put(field,address(1));case "recipe"->changed.putString(field,"herbal_stew");case "recipeCustody"->changed.putInt(field,2);default->{var payload=changed.getCompound(field).copy();payload.putInt("count",2);changed.put(field,payload);}}
      assertThrows(IOException.class,()->new CustodyJournal(j.path()).put(id,changed));assertEquals(owned,new CustodyJournal(j.path()).get(id));
    }
  }
  @Test void herbalWalPinsWholeKitAdmissionAndRetiresPayloadWithoutReplay() throws Exception {
    var j=new CustodyJournal(Files.createTempDirectory("herbal-unit-").resolve("wal.nbt"));String id=j.issue();var r=recipe();j.put(id,r);r.putString("phase","owned");j.put(id,r);
    var invalid=r.copy();invalid.putString("phase","admit");invalid.put("admission",address(999));assertThrows(IOException.class,()->j.put(id,invalid));
    var admitted=r.copy();admitted.putString("phase","admit");admitted.put("admission",r.getCompound("destination").copy());j.put(id,admitted);
    var done=admitted.copy();done.putString("phase","done");for(String key:List.of("payload","inputSnapshot","creditPayload"))done.remove(key);j.put(id,done);
    assertEquals(done,new CustodyJournal(j.path()).get(id));assertThrows(IOException.class,()->j.put(id,admitted));
  }
}

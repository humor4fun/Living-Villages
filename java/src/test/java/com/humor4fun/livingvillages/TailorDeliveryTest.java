package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

class TailorDeliveryTest {
  static NbtCompound route(){
    var r=NativeCustody.prepared(NativeCustodyTest.address(1),NativeCustodyTest.address(2),NativeCustodyTest.payload());
    r.putString("recipe",TailorRecipe.ID);r.putInt("recipeCustody",1);r.putString("textileKind","banner");r.putString("textileColor","blue");r.putString("textilePattern","black_border");r.put("inputSnapshot",r.getCompound("payload").copy());r.put("creditPayload",NativeCustodyTest.payload());
    var d=new NbtCompound();d.putInt("version",1);d.putString("kind","housing");d.putString("building","tailor--workshop_home");d.putLong("origin",0);d.putLong("at",2);d.putInt("index",0);d.putUuid("staff",new UUID(0,8));d.putString("village","town");r.put("tailorDelivery",d);return r;
  }
  @Test void immutableDestinationAndWorkerCannotChangeAtAnyCustodyTransition(){
    var before=route();var owned=before.copy();owned.putString("phase","owned");assertDoesNotThrow(()->TailorCustodyProtocol.transition(before,owned));
    for(String key:new String[]{"staff","at","building","kind","village"}){
      var changed=owned.copy();var d=changed.getCompound("tailorDelivery");if(key.equals("staff"))d.putUuid(key,new UUID(0,9));else if(key.equals("at"))d.putLong(key,3);else d.putString(key,key.equals("kind")?"clinic":"changed");
      assertThrows(java.io.IOException.class,()->TailorCustodyProtocol.transition(before,changed),key);
    }
  }
  @Test void destinationValidationRejectsLossyNumbersUnknownKindsAndExtraAuthority(){
    var valid=JsonParser.parseString("{\"kind\":\"clinic\",\"building\":\"doctor--clinic\",\"origin\":0,\"index\":0,\"at\":2}").getAsJsonObject();TailorDelivery.require(valid);
    for(String field:new String[]{"origin","index","at"})for(String value:new String[]{"1.5","\"2\"","true","9223372036854775808","null"}){var bad=valid.deepCopy();bad.add(field,JsonParser.parseString(value));assertThrows(IllegalArgumentException.class,()->TailorDelivery.require(bad));}
    var bad=valid.deepCopy();bad.addProperty("kind","healing");assertThrows(IllegalArgumentException.class,()->TailorDelivery.require(bad));var extra=valid.deepCopy();extra.addProperty("extra","redirect");assertThrows(IllegalArgumentException.class,()->TailorDelivery.require(extra));
  }
  @Test void oldLocalAuthorityDoesNotAcquireRetroactiveDeliveryCertification(){
    var r=route();r.remove("tailorDelivery");assertDoesNotThrow(()->TailorCustodyProtocol.require(r));var after=r.copy();after.putString("phase","owned");after.put("tailorDelivery",route().getCompound("tailorDelivery"));assertThrows(java.io.IOException.class,()->TailorCustodyProtocol.transition(r,after));
  }
  @Test void explicitReturnUsesExistingCheckedTransitionAndCannotRedirectOrChangeOpaqueInputs(){
    var owned=route();owned.putString("phase","owned");var admission=owned.copy();
    admission.putBoolean("returning",true);admission.put("admission",owned.getCompound("source").copy());admission.putString("phase","admit");
    assertDoesNotThrow(()->TailorCustodyProtocol.transition(owned,admission));
    var redirected=admission.copy();redirected.put("admission",owned.getCompound("destination").copy());
    assertThrows(java.io.IOException.class,()->TailorCustodyProtocol.transition(owned,redirected));
    for(String key:new String[]{"payload","inputSnapshot","creditPayload","tailorDelivery"}){
      var changed=admission.copy();changed.getCompound(key).putString("foreign:changed","forbidden");
      assertThrows(java.io.IOException.class,()->TailorCustodyProtocol.transition(owned,changed));
    }
  }
  @Test void lateCancelFinalizesPublishedReceiptWithoutAskingForAnotherReturnAuthority() throws Exception {
    var r=route();r.putString("phase","admit");r.put("admission",r.getCompound("destination").copy());
    var saved=new java.util.concurrent.atomic.AtomicReference<NbtCompound>();var proved=new java.util.concurrent.atomic.AtomicBoolean();
    NativeCustody.recover("issued:1",r,true,(id,next)->saved.set(next.copy()),new NativeCustody.Adapter(){
      public boolean receipt(NbtCompound record,String side){return true;}
      public void debit(NbtCompound record){fail("No new debit");}
      public void admit(NbtCompound record){fail("No second credit/refund");}
      public void prove(NbtCompound record,String side){assertEquals("admission",side);proved.set(true);}
      public boolean beforeAdmission(String id,NbtCompound record,boolean cancel,NativeCustody.Journal writer){fail("No new authority needed for existing receipt");return false;}
      public NbtCompound admission(NbtCompound record,boolean returning){fail("No capacity/refund selection after publication");return null;}
    });
    assertTrue(proved.get());assertEquals("done",saved.get().getString("phase"));assertFalse(saved.get().getBoolean("returning"));
    assertEquals(r.getCompound("tailorDelivery"),saved.get().getCompound("tailorDelivery"));assertFalse(saved.get().contains("payload"));
  }
}

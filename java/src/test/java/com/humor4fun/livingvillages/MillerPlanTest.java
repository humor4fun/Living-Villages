package com.humor4fun.livingvillages;
import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
class MillerPlanTest {
 @Test void seedEmergencyAndWholeBatchTargetsRemainIndependentUnderDemand(){
  var o=new JsonObject();for(int demand=0;demand<200;demand++){
   assertThrows(IllegalArgumentException.class,()->MillerPlan.ready(o,15,3456,0));
   assertThrows(IllegalArgumentException.class,()->MillerPlan.ready(o,16,18,0));
   assertThrows(IllegalArgumentException.class,()->MillerPlan.ready(o,16,19,62));
  }
  assertDoesNotThrow(()->MillerPlan.ready(o,16,19,61));o.addProperty("grainReserve",0);assertDoesNotThrow(()->MillerPlan.ready(o,16,3,0));
 }
 @Test void reservesRejectFractionalNegativeOverflowAndText(){for(String raw:new String[]{"-1","3457","1.5","\"16\"","null"}){
  var o=new JsonObject();o.add("seedReserve",JsonParser.parseString(raw));assertThrows(IllegalArgumentException.class,()->MillerPlan.count(o,"seedReserve",16));
 }}
}

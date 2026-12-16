package com.humor4fun.livingvillages;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
class FarmerPlanTest {
 @org.junit.jupiter.api.BeforeAll static void bootstrap(){net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();}
 @Test void checkedIndexRestartsRejectsMissingMarkerAndPinsOriginalField(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
  var file=dir.resolve("fields.nbt");var index=new FarmerFieldIndex(file);String owner=java.util.UUID.randomUUID().toString();index.register(owner,123L);
  var restarted=new FarmerFieldIndex(file);assertEquals(123L,restarted.site(owner));assertThrows(IllegalArgumentException.class,()->restarted.register(owner,456L));
  assertEquals(123L,new FarmerFieldIndex(file).site(owner));java.nio.file.Files.delete(file);assertThrows(java.io.IOException.class,()->new FarmerFieldIndex(file));
 }

 @Test void orderBoundsAndCropIdentitiesPreserveInvalidRecords(){
  for(String crops:new String[]{"wheat,wheat","corn","","wheat,carrot,potato,beetroot,wheat"})assertThrows(IllegalArgumentException.class,()->FarmerPlan.create(crops,24,24,false));
  assertThrows(IllegalArgumentException.class,()->FarmerPlan.create("wheat",0,24,false));assertThrows(IllegalArgumentException.class,()->FarmerPlan.create("wheat",24,-1,false));assertThrows(IllegalArgumentException.class,()->FarmerPlan.create("wheat",24,65,false));
  var p=FarmerPlan.create("wheat,carrot,potato,beetroot",4096,64,true);assertEquals(4,p.getAsJsonArray("crops").size());assertTrue(FarmerPlan.summary(p).contains("native produce"));
 }
}

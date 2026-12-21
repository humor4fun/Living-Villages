package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Pure policy tests; no claim of native animal actions or recovery coverage. */
class RancherPolicyTest {
  static RancherPolicy.Herd herd(int limit, int reserve) {
    return new RancherPolicy.Herd(1,"herd-a","save-a","minecraft:overworld","village-a",
        "staff-a","player-a","cow",new RancherPolicy.Point(2,64,2),new RancherPolicy.Point(6,64,6),
        List.of("cow-a","cow-b"),limit,reserve,0);
  }
  static RancherPolicy.Animal animal(String id, String name, Boolean owned, Boolean ready, Boolean love) {
    return new RancherPolicy.Animal(id,"save-a","minecraft:overworld","cow",3,64,3,true,true,
        name,true,false,owned,false,true,ready,love);
  }
  static RancherPolicy.Animal animal(String id) { return animal(id,"",false,true,false); }
  @Test void explicitlyAuthorizesExistingIdentitiesAndPreventsReassignment() {
    var h=herd(12,2); var pair=List.of(animal("cow-a"),animal("cow-b"));
    assertSame(h,RancherPolicy.propose(h,pair,List.of()));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.propose(h,List.of(animal("cow-a")),List.of()));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.propose(h,pair,List.of(h)));
    assertThrows(UnsupportedOperationException.class,()->h.animals().add("extra"));
  }
  @Test void protectsNamedOwnedAndUnknownAnimalsOnEveryUse() {
    var h=herd(12,2);
    for(var a:List.of(animal("cow-a","Bessie",false,true,false),animal("cow-a","",true,true,false),
        animal("cow-a","",null,true,false)))
      assertThrows(IllegalArgumentException.class,()->RancherPolicy.authorized(h,a));
    assertDoesNotThrow(()->RancherPolicy.authorized(h,animal("cow-a")));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.authorized(h,animal("visitor")));
  }
  @Test void usesNativeReadinessAndCountsAllLocalAnimalsAndPendingBirths() {
    var h=herd(3,2); var pair=List.of(animal("cow-b"),animal("cow-a"));
    assertEquals(List.of("cow-a","cow-b"),RancherPolicy.pair(h,pair,0));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.pair(h,pair,1));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.pair(h,List.of(animal("cow-a"),animal("cow-b"),animal("visitor")),0));
    for(var a:List.of(animal("cow-b","",false,false,false),animal("cow-b","",false,null,false),
        animal("cow-b","",false,true,true),animal("cow-b","",false,true,null)))
      assertThrows(IllegalArgumentException.class,()->RancherPolicy.pair(h,List.of(animal("cow-a"),a),0));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.pair(herd(12,3),pair,0));
  }
  @Test void checksEveryInteriorAndPerimeterCell() {
    var h=herd(12,2);
    RancherPolicy.Reader reader=p->p.y()==63?new RancherPolicy.Block(true,true,false,null,null):
        p.x()==1||p.x()==7||p.z()==1||p.z()==7?new RancherPolicy.Block(true,null,false,null,true):
        new RancherPolicy.Block(true,false,false,true,false);
    assertDoesNotThrow(()->RancherPolicy.inspect(h,reader));
    for(var point:List.of(new RancherPolicy.Point(4,63,4),new RancherPolicy.Point(4,65,4),new RancherPolicy.Point(7,64,7)))
      assertThrows(IllegalArgumentException.class,()->RancherPolicy.inspect(h,p->p.equals(point)?null:reader.read(p)));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.inspect(h,p->p.x()==1&&p.z()==4?
        new RancherPolicy.Block(true,false,false,true,false):reader.read(p)));
  }
  @Test void plansTwoRealSpeciesFeedAboveReserveWithoutMutatingSupplies() {
    for(var entry:RancherPolicy.FEED.entrySet())for(var feed:entry.getValue()){
      var stock=new HashMap<>(Map.of(feed,26));
      assertEquals(feed,RancherPolicy.feed(entry.getKey(),stock,24));assertEquals(26,stock.get(feed));
      assertThrows(IllegalArgumentException.class,()->RancherPolicy.feed(entry.getKey(),Map.of(feed,25),24));
    }
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.feed("cow",Map.of("carrot",64),0));
  }
  @Test void nativeCallerOrderCannotBypassOriginalCustodyAndPaidPair(){
    for(boolean reversed:List.of(false,true)){
      String first=reversed?"cow-b":"cow-a",second=reversed?"cow-a":"cow-b";
      assertTrue(RancherPolicy.paidPair(first,second,"custody","custody","custody","cow-a","cow-b",false));
      assertFalse(RancherPolicy.paidPair(first,second,reversed?"custody":null,reversed?null:"custody","custody","cow-a","cow-b",false));
      assertFalse(RancherPolicy.paidPair(first,second,reversed?"custody":"foreign",reversed?"foreign":"custody","custody","cow-a","cow-b",false));
      assertFalse(RancherPolicy.paidPair(first,second,"custody","custody","custody","cow-a","other",false));
      assertFalse(RancherPolicy.paidPair(first,second,"custody","custody","custody","cow-a","cow-b",true));
      assertFalse(RancherPolicy.paidPair(first,second,"custody","custody","custody",null,null,false));
    }
    assertFalse(RancherPolicy.paidPair("cow-a","cow-a","custody","custody","custody","cow-a","cow-a",false));
  }

  @Test void mixedNativeSpeciesFeedPreservesTotalStockAndRechecksUnpaidDemand(){
    var stock=new HashMap<>(Map.of("carrot",1,"potato",3,"stone",64));
    assertEquals(List.of("carrot","potato"),RancherPolicy.feedPlan("pig",stock,2,2));
    assertEquals(Map.of("carrot",1,"potato",3,"stone",64),stock);
    assertEquals(List.of("potato"),RancherPolicy.feedPlan("pig",Map.of("potato",3),2,1));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.feedPlan("pig",Map.of("potato",2,"stone",64),2,1));
    assertThrows(IllegalArgumentException.class,()->RancherPolicy.feedPlan("cow",Map.of("carrot",64),0,2));
    for(int unpaid:List.of(0,3))assertThrows(IllegalArgumentException.class,()->RancherPolicy.feedPlan("pig",stock,2,unpaid));
  }

}

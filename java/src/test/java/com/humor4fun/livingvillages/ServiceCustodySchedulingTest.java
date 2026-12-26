package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

class ServiceCustodySchedulingTest {
  private static NbtCompound record(String phase){var r=new NbtCompound();r.putString("phase",phase);return r;}
  @Test void paidRecoveryAndMaintenanceRemainFairWithRetainedHistoryAndWaitingParents(){
    var records=new LinkedHashMap<String,NbtCompound>();
    for(int n=0;n<40;n++)records.put(String.format("history-%02d",n),record("done"));
    records.put("active-a",record("owned"));records.put("active-b",record("admit"));
    var untouched=new LinkedHashMap<String,NbtCompound>();records.forEach((id,r)->untouched.put(id,r.copy()));
    var paid=new ArrayList<String>();var maintenance=new ArrayList<String>();
    for(int turn=0;turn<32;turn++){
      var order=ServiceCustody.schedulingOrder(records,turn);
      assertEquals(records.keySet(),new HashSet<>(order));assertEquals(records.size(),order.size());
      if(turn%8==7)maintenance.add(order.getFirst());else paid.add(order.getFirst());
    }
    assertEquals(28,paid.size());for(int n=0;n<paid.size();n++)assertEquals(n%2==0?"active-a":"active-b",paid.get(n));
    assertEquals(List.of("history-00","history-01","history-02","history-03"),maintenance);
    assertEquals(untouched,records,"Scheduling never edits custody payload/history");
    var parent=record("done");parent.putString("pantryLeg","pickup");var loss=new NbtCompound();loss.putString("state","observed");loss.putString("delegate","child");parent.put(PantryRecovery.LOSS,loss);
    var child=record("admit");child.putString("pantryLeg","drop");var childLoss=new NbtCompound();childLoss.putString("state","observed");child.put(PantryRecovery.LOSS,childLoss);
    var dependent=Map.of("parent",parent,"child",child,"history",record("done"));
    for(int turn=0;turn<16;turn++)assertEquals(turn%8==7?"history":"child",ServiceCustody.schedulingOrder(dependent,turn).getFirst());
    var onlyMaintenance=Map.of("a",record("done"),"b",record("done"));
    for(int turn=0;turn<8;turn++)assertEquals(turn%2==0?"a":"b",ServiceCustody.schedulingOrder(onlyMaintenance,turn).getFirst());
  }
}

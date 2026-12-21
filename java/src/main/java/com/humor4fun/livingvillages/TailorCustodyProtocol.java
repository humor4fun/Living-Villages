package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.Set;
import net.minecraft.nbt.NbtCompound;

/** Immutable whole-bundle recipe authority. No same-phase production transitions. */
final class TailorCustodyProtocol {
  static boolean present(NbtCompound r){return r!=null&&r.getString("recipe").equals(TailorRecipe.ID);}
  static void require(NbtCompound r){
    if(!present(r))return;
    check(r.contains("recipeCustody",3)&&r.getInt("recipeCustody")==1,"Unsupported Tailor authority");TailorRecipe.design(r);TailorDelivery.require(r);
    for(String key:Set.of("recipeStage","remainder","sortBase","sortInput","sortMerge","sortBaseSkipped"))check(!r.contains(key),"Mixed Tailor custody authority");
    if(NativeCustody.terminal(r)){for(String key:Set.of("payload","inputSnapshot","creditPayload"))check(!r.contains(key),"Terminal Tailor payload retained");}
    else check(r.contains("inputSnapshot",10)&&r.contains("creditPayload",10)&&r.getCompound("payload").equals(r.getCompound("inputSnapshot")),"Missing original Tailor authority");
    if(Set.of("extract","aborted").contains(r.getString("phase")))check(!r.contains("admission")&&!r.getBoolean("returning"),"Premature Tailor admission");
    if(r.contains("admission")){
      var address=r.getCompound("admission");NativeCustody.requireAddress(address);
      var expected=r.getCompound(r.getBoolean("returning")?"source":"destination").copy();expected.putInt("slot",address.getInt("slot"));check(expected.equals(address),"Tailor output redirected");
    }
  }
  static void transition(NbtCompound before,NbtCompound after)throws IOException{
    if(!present(before)&&!present(after))return;
    try{
      require(after);if(before==null){check(after.getString("phase").equals("extract"),"Tailor must start at extraction");return;}
      require(before);check(present(before)&&present(after),"Tailor authority cannot be added/removed");
      if(before.equals(after))return;
      String from=before.getString("phase"),to=after.getString("phase");var expected=before.copy();expected.putString("phase",to);
      check(!before.getBoolean("returning")||after.getBoolean("returning"),"Tailor return cannot reverse");
      if(from.equals("extract")&&to.equals("owned"))expected.putBoolean("returning",after.getBoolean("returning"));
      else if(from.equals("owned")&&to.equals("admit")){expected.putBoolean("returning",after.getBoolean("returning"));expected.put("admission",after.getCompound("admission").copy());}
      else if(from.equals("admit")&&to.equals("owned")){}
      else if(from.equals("admit")&&to.equals("done")||from.equals("extract")&&to.equals("aborted")){for(String key:Set.of("payload","inputSnapshot","creditPayload"))expected.remove(key);}
      else throw new IllegalStateException("Unsupported Tailor transition");
      check(expected.equals(after),"Tailor transition changed immutable native/design authority");
    }catch(RuntimeException ex){throw new IOException("Illegal Tailor custody transition; preserve committed operation",ex);}
  }
  private static void check(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
  private TailorCustodyProtocol(){}
}

package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.FactionCustody;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Slot.class)
public abstract class FactionSlotMixin {
  @Inject(
      method = {"canInsert", "canTakeItems"},
      at = @At("HEAD"),
      cancellable = true)
  private void faction$permission(CallbackInfoReturnable<Boolean> cir) {
    var slot = (Slot) (Object) this;
    if (FactionCustody.reserved(slot.inventory, slot.getIndex())) cir.setReturnValue(false);
  }
}

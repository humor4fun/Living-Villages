package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ScreenHandler.class)
public abstract class FactionScreenMixin {
  @Inject(method = "onSlotClick", at = @At("HEAD"), cancellable = true)
  private void faction$click(
      int index, int button, SlotActionType action, PlayerEntity player, CallbackInfo ci) {
    var screen = (ScreenHandler) (Object) this;
    if (index < 0 || index >= screen.slots.size()) return;
    var slot = screen.slots.get(index);
    if (FactionCustody.reserved(slot.inventory, slot.getIndex())) {
      player.sendMessage(
          net.minecraft.text.Text.literal(
              "This slot's faction transfer is paused; other slots remain accessible. Repair"
                  + " storage and restart to recover."),
          false);
      ci.cancel();
    }
  }

  @Inject(method = "insertItem", at = @At("HEAD"), cancellable = true)
  private void faction$merge(
      ItemStack stack, int start, int end, boolean reverse, CallbackInfoReturnable<Boolean> cir) {
    var slots = ((ScreenHandler) (Object) this).slots;
    if (FactionSlotTransfer.hasReserved(slots, start, end))
      cir.setReturnValue(FactionSlotTransfer.insert(slots, stack, start, end, reverse));
  }
}

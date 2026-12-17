package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RancherService;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.item.ItemConvertible;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Proof originates only from the pinned native laying call, never nearby loose eggs. */
@Mixin(ChickenEntity.class)
public abstract class RancherChickenMixin {
  @Redirect(method="tickMovement",at=@At(value="INVOKE",target="Lnet/minecraft/entity/passive/ChickenEntity;dropItem(Lnet/minecraft/item/ItemConvertible;)Lnet/minecraft/entity/ItemEntity;"))
  private ItemEntity rancher$laid(ChickenEntity chicken,ItemConvertible item){
    var egg=chicken.dropItem(item);try{RancherService.naturalEgg(chicken,egg);}catch(RuntimeException ex){RancherService.hookFailure(chicken,ex);}return egg;
  }
  @Inject(method="tickMovement",at=@At("RETURN"))
  private void rancher$saveTimerAndEgg(CallbackInfo ci){
    var chicken=(ChickenEntity)(Object)this;
    try{RancherService.eggTickFinished(chicken);}catch(RuntimeException ex){RancherService.hookFailure(chicken,ex);}
  }
}

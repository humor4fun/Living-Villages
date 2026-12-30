package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RancherService;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.item.ItemConvertible;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Calls the actual vanilla drop method, then binds its actual returned entity.
 * Unrelated loose wool and player shearing are never adopted as Rancher harvest.
 */
@Mixin(SheepEntity.class)
public abstract class RancherSheepMixin {
  @Redirect(method="sheared",at=@At(value="INVOKE",target="Lnet/minecraft/entity/passive/SheepEntity;dropItem(Lnet/minecraft/item/ItemConvertible;I)Lnet/minecraft/entity/ItemEntity;"))
  private ItemEntity rancher$actualWool(SheepEntity sheep,ItemConvertible item,int offset){
    var drop=sheep.dropItem(item,offset);RancherService.naturalWool(sheep,drop);return drop;
  }
}

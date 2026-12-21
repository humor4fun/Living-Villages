package com.humor4fun.livingvillages.mixin;

import net.minecraft.entity.passive.ChickenEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only proof of the pinned vanilla timer reset; never sets/shortens a laying timer. */
@Mixin(ChickenEntity.class)
public interface RancherChickenStateAccessor {
  @Accessor("eggLayTime") int livingVillages$rancherEggLayTime();
}

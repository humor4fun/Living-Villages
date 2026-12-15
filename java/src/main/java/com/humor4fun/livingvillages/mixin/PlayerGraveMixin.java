package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
public abstract class PlayerGraveMixin implements GraveOwner {
  @Unique private String livingVillages$token = "";

  public String livingVillages$deathToken() {
    return livingVillages$token;
  }

  public void livingVillages$deathToken(String token) {
    livingVillages$token = token;
  }

  @Inject(method = "dropInventory", at = @At("HEAD"), cancellable = true)
  private void livingVillages$capture(CallbackInfo ci) {
    if ((Object) this instanceof ServerPlayerEntity player && GraveService.capture(player))
      ci.cancel();
  }

  @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
  private void livingVillages$saveReceipt(NbtCompound nbt, CallbackInfo ci) {
    nbt.putString("living_villages:death_token", livingVillages$token);
  }

  @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
  private void livingVillages$readReceipt(NbtCompound nbt, CallbackInfo ci) {
    livingVillages$token = nbt.getString("living_villages:death_token");
  }
}

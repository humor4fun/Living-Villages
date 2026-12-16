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
  @Unique private boolean livingVillages$keepXp;
  @Unique private boolean livingVillages$keepGraveInventory;

  public boolean livingVillages$keepGraveInventory() {
    return livingVillages$keepGraveInventory;
  }

  public void livingVillages$keepGraveInventory(boolean keep) {
    livingVillages$keepGraveInventory = keep;
  }

  @Unique private int livingVillages$levels, livingVillages$total;
  @Unique private float livingVillages$progress;

  public void livingVillages$retainExperience() {
    PlayerEntity self = (PlayerEntity) (Object) this;
    livingVillages$keepXp = true;
    livingVillages$levels = self.experienceLevel;
    livingVillages$total = self.totalExperience;
    livingVillages$progress = self.experienceProgress;
  }

  public void livingVillages$restoreExperience(ServerPlayerEntity target) {
    if (!livingVillages$keepXp) return;
    target.experienceLevel = livingVillages$levels;
    target.totalExperience = livingVillages$total;
    target.experienceProgress = livingVillages$progress;
  }

  @Inject(method = "getXpToDrop", at = @At("HEAD"), cancellable = true)
  private void livingVillages$noXpOrbs(
      org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> ci) {
    if (livingVillages$keepXp) ci.setReturnValue(0);
  }

  @Unique private String livingVillages$token = "";

  public String livingVillages$deathToken() {
    return livingVillages$token;
  }

  public void livingVillages$deathToken(String token) {
    livingVillages$token = token;
  }

  @Inject(method = "dropInventory", at = @At("HEAD"), cancellable = true)
  private void livingVillages$capture(CallbackInfo ci) {
    if ((Object) this instanceof ServerPlayerEntity player) {
      // Bedrock retains all levels/progress. Inventory custody is independent,
      // including an empty inventory and a deferred grave placement.
      livingVillages$retainExperience();
      if (GraveService.capture(player)) ci.cancel();
    }
  }

  @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
  private void livingVillages$saveReceipt(NbtCompound nbt, CallbackInfo ci) {
    nbt.putString("living_villages:death_token", livingVillages$token);
    nbt.putBoolean("living_villages:keep_xp", livingVillages$keepXp);
    nbt.putBoolean("living_villages:keep_grave_inventory", livingVillages$keepGraveInventory);
    nbt.putInt("living_villages:xp_levels", livingVillages$levels);
    nbt.putInt("living_villages:xp_total", livingVillages$total);
    nbt.putFloat("living_villages:xp_progress", livingVillages$progress);
  }

  @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
  private void livingVillages$readReceipt(NbtCompound nbt, CallbackInfo ci) {
    livingVillages$token = nbt.getString("living_villages:death_token");
    livingVillages$keepXp = nbt.getBoolean("living_villages:keep_xp");
    livingVillages$keepGraveInventory = nbt.getBoolean("living_villages:keep_grave_inventory");
    livingVillages$levels = nbt.getInt("living_villages:xp_levels");
    livingVillages$total = nbt.getInt("living_villages:xp_total");
    livingVillages$progress = nbt.getFloat("living_villages:xp_progress");
  }
}

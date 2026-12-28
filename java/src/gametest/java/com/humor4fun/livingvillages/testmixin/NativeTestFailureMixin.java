package com.humor4fun.livingvillages.testmixin;

import net.minecraft.test.GameTestState;
import net.minecraft.test.TestFunction;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserve each engine failure immediately even if a later case crashes the test server. */
@Mixin(GameTestState.class)
public abstract class NativeTestFailureMixin {
  @Shadow public abstract TestFunction getTestFunction();

  @Inject(method = "fail", at = @At("TAIL"))
  private void livingVillages$logFailure(Throwable failure, CallbackInfo ci) {
    LoggerFactory.getLogger("living_villages.native-tests")
        .error("Native GameTest {} failed", getTestFunction().templatePath(), failure);
  }
}

package com.humor4fun.livingvillages.testmixin;

import java.util.ArrayList;
import java.util.Set;
import net.minecraft.resource.DataPackSettings;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.test.TestServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Configure the disposable native test world at creation, never an existing/player world. */
@Mixin(TestServer.class)
public abstract class BaselineTestServerMixin {
  @ModifyArgs(method = "create", at = @At(value = "INVOKE", target =
      "Lnet/minecraft/resource/DataConfiguration;<init>(Lnet/minecraft/resource/DataPackSettings;Lnet/minecraft/resource/featuretoggle/FeatureSet;)V"))
  private static void livingVillages$baselineConfiguration(Args args) {
    DataPackSettings original = args.get(0);
    Set<String> experimental = Set.of("bundle", "trade_rebalance");
    var enabled = original.getEnabled().stream().filter(id -> !experimental.contains(id)).toList();
    var disabled = new ArrayList<>(original.getDisabled());
    for (String id : experimental) if (!disabled.contains(id)) disabled.add(id);
    args.set(0, new DataPackSettings(enabled, disabled));
    args.set(1, FeatureFlags.VANILLA_FEATURES);
  }

  @ModifyArg(method = "create", at = @At(value = "INVOKE", target =
      "Lnet/minecraft/server/SaveLoading$DataPacks;<init>(Lnet/minecraft/resource/ResourcePackManager;Lnet/minecraft/resource/DataConfiguration;ZZ)V"), index = 3)
  private static boolean livingVillages$respectDeclaredPacks(boolean originalInitMode) {
    // TestServer otherwise asks the loader to initialize every available experimental pack.
    return false;
  }
}

package com.humor4fun.livingvillages;

public interface GraveOwner {
  String livingVillages$deathToken();

  void livingVillages$deathToken(String token);

  void livingVillages$retainExperience();

  void livingVillages$restoreExperience(net.minecraft.server.network.ServerPlayerEntity target);

  boolean livingVillages$keepGraveInventory();

  void livingVillages$keepGraveInventory(boolean keep);
}

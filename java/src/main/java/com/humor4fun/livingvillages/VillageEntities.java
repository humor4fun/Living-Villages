package com.humor4fun.livingvillages;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.*;
import net.minecraft.util.Identifier;

public final class VillageEntities {
  public static final EntityType<WorkerEntity> WORKER =
      Registry.register(
          Registries.ENTITY_TYPE,
          Identifier.of(LivingVillages.ID, "resident"),
          EntityType.Builder.create(WorkerEntity::new, SpawnGroup.CREATURE)
              .dimensions(.6F, 1.95F)
              .maxTrackingRange(10)
              .build("living_villages:resident"));

  public static void initialize() {
    FabricDefaultAttributeRegistry.register(WORKER, VillagerEntity.createVillagerAttributes());
  }

  private VillageEntities() {}
}

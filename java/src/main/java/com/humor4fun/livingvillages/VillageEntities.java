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

  public static final EntityType<PumpPacketEntity> PUMP_PACKET =
      Registry.register(
          Registries.ENTITY_TYPE,
          Identifier.of(LivingVillages.ID, "pump_packet"),
          EntityType.Builder.create(PumpPacketEntity::new, SpawnGroup.MISC)
              .dimensions(.1F, .1F)
              .trackingTickInterval(1)
              .maxTrackingRange(4)
              .build("living_villages:pump_packet"));

  public static final EntityType<WorkerEntity> PILLAGER_RESIDENT = hostile("pillager_resident");
  public static final EntityType<RancherCustodyEntity> RANCHER_CUSTODY = Registry.register(
      Registries.ENTITY_TYPE,Identifier.of(LivingVillages.ID,"rancher_custody"),
      EntityType.Builder.create(RancherCustodyEntity::new,SpawnGroup.MISC)
          .dimensions(.01F,.01F).maxTrackingRange(4).build("living_villages:rancher_custody"));
  public static final EntityType<WorkerEntity> PILLAGER_BUILDER = hostile("pillager_builder");

  private static EntityType<WorkerEntity> hostile(String id) {
    return Registry.register(
        Registries.ENTITY_TYPE,
        Identifier.of(LivingVillages.ID, id),
        EntityType.Builder.create(WorkerEntity::new, SpawnGroup.MONSTER)
            .dimensions(.6F, 1.95F)
            .maxTrackingRange(10)
            .build(LivingVillages.ID + ":" + id));
  }

  public static final EntityType<CaravanCrewEntity> CARAVAN_CREW =
      Registry.register(
          Registries.ENTITY_TYPE,
          Identifier.of(LivingVillages.ID, "caravan_crew"),
          EntityType.Builder.create(CaravanCrewEntity::new, SpawnGroup.CREATURE)
              .dimensions(.6F, 1.95F)
              .maxTrackingRange(10)
              .build("living_villages:caravan_crew"));
  public static final EntityType<CaravanPackEntity> CARAVAN_PACK =
      Registry.register(
          Registries.ENTITY_TYPE,
          Identifier.of(LivingVillages.ID, "caravan_llama"),
          EntityType.Builder.create(CaravanPackEntity::new, SpawnGroup.CREATURE)
              .dimensions(.9F, 1.87F)
              .maxTrackingRange(10)
              .build("living_villages:caravan_llama"));

  public static void initialize() {
    FabricDefaultAttributeRegistry.register(
        CARAVAN_CREW,
        net.minecraft.entity.mob.MobEntity.createMobAttributes()
            .add(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE, 4));
    FabricDefaultAttributeRegistry.register(
        CARAVAN_PACK, net.minecraft.entity.passive.LlamaEntity.createLlamaAttributes());
    FabricDefaultAttributeRegistry.register(WORKER, VillagerEntity.createVillagerAttributes());
    FabricDefaultAttributeRegistry.register(
        PILLAGER_RESIDENT, VillagerEntity.createVillagerAttributes());
    FabricDefaultAttributeRegistry.register(
        PILLAGER_BUILDER, VillagerEntity.createVillagerAttributes());
  }

  private VillageEntities() {}
}

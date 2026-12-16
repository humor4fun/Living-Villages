package com.humor4fun.livingvillages.client;

import com.humor4fun.livingvillages.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.render.entity.feature.VillagerClothingFeatureRenderer;
import net.minecraft.client.render.entity.model.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.Identifier;

public final class VillageClient implements ClientModInitializer {
  @Override
  @SuppressWarnings({"rawtypes", "unchecked"})
  public void onInitializeClient() {
    EntityRendererRegistry.register(VillageEntities.PUMP_PACKET, EmptyEntityRenderer::new);
    BlockEntityRendererFactories.register(VillageBlocks.MACHINE_ENTITY, QuarryRenderer::new);
    BlockEntityRendererFactories.register(VillageBlocks.GRAVE_ENTITY, GraveRenderer::new);
    EntityRendererRegistry.register(
        VillageEntities.WORKER, context -> (EntityRenderer) new WorkerRenderer(context));
    EntityRendererRegistry.register(VillageEntities.PILLAGER_RESIDENT, HostileWorkerRenderer::new);
    EntityRendererRegistry.register(VillageEntities.PILLAGER_BUILDER, HostileWorkerRenderer::new);
    net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap.INSTANCE.putBlock(
        VillageBlocks.PIPE, net.minecraft.client.render.RenderLayer.getCutout());
  }

  /**
   * Illager geometry/UVs with worker-native animation; managed workers never join vanilla raids.
   */
  private static final class HostileWorkerRenderer
      extends MobEntityRenderer<WorkerEntity, HostileModel> {
    HostileWorkerRenderer(EntityRendererFactory.Context context) {
      super(context, new HostileModel(), .5F);
    }

    @Override
    public Identifier getTexture(WorkerEntity entity) {
      return Identifier.of("minecraft", "textures/entity/illager/pillager.png");
    }
  }

  private static final class HostileModel extends SinglePartEntityModel<WorkerEntity> {
    private final net.minecraft.client.model.ModelPart root =
        IllagerEntityModel.getTexturedModelData().createModel();

    @Override
    public net.minecraft.client.model.ModelPart getPart() {
      return root;
    }

    @Override
    public void setAngles(
        WorkerEntity entity,
        float limbAngle,
        float limbDistance,
        float animationProgress,
        float headYaw,
        float headPitch) {
      root.getChild("head").yaw = headYaw * ((float) Math.PI / 180);
      root.getChild("head").pitch = headPitch * ((float) Math.PI / 180);
      root.getChild("right_leg").pitch =
          net.minecraft.util.math.MathHelper.cos(limbAngle * .6662F) * 1.4F * limbDistance * .5F;
      root.getChild("left_leg").pitch =
          net.minecraft.util.math.MathHelper.cos(limbAngle * .6662F + (float) Math.PI)
              * 1.4F
              * limbDistance
              * .5F;
      root.getChild("right_arm").visible = false;
      root.getChild("left_arm").visible = false;
    }
  }

  private static final class WorkerRenderer extends VillagerEntityRenderer {
    WorkerRenderer(EntityRendererFactory.Context context) {
      super(context);
      features.removeIf(f -> f instanceof VillagerClothingFeatureRenderer);
    }

    @Override
    public Identifier getTexture(VillagerEntity entity) {
      if (entity instanceof WorkerEntity hostile && hostile.hostile())
        return Identifier.of("minecraft", "textures/entity/illager/pillager.png");
      String role = entity instanceof WorkerEntity worker ? worker.role() : "citizen";
      if (role.equals("builder")) role = "carpenter";
      return Identifier.of(LivingVillages.ID, "textures/entity/workers/" + role + ".png");
    }
  }
}

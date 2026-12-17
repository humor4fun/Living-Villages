package com.humor4fun.livingvillages.client;

import com.humor4fun.livingvillages.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.render.entity.feature.VillagerClothingFeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.entity.model.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.Identifier;

public final class VillageClient implements ClientModInitializer {
  @Override
  @SuppressWarnings({"rawtypes", "unchecked"})
  public void onInitializeClient() {
    EntityRendererRegistry.register(VillageEntities.PUMP_PACKET, PumpPacketRenderer::new);
    EntityRendererRegistry.register(VillageEntities.RANCHER_CUSTODY, EmptyEntityRenderer::new);
    BlockEntityRendererFactories.register(VillageBlocks.MACHINE_ENTITY, QuarryRenderer::new);
    BlockEntityRendererFactories.register(VillageBlocks.GRAVE_ENTITY, GraveRenderer::new);
    BlockEntityRendererFactories.register(VillageBlocks.HOSTILE_MARKER_ENTITY, HostileMarkerRenderer::new);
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
      addFeature(new HostileWorkerOutfit(this));
    }

    @Override
    public Identifier getTexture(WorkerEntity entity) {
      return Identifier.of("minecraft", "textures/entity/illager/pillager.png");
    }
  }

  static final class HostileModel extends SinglePartEntityModel<WorkerEntity> {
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
      addFeature(new WorkerOutfit(this));
    }

    @Override
    public Identifier getTexture(VillagerEntity entity) {
      // Preserve the producer's fallback for legacy hostile-faction original worker entities.
      if (entity instanceof WorkerEntity worker && worker.hostile())
        return Identifier.of("minecraft", "textures/entity/illager/pillager.png");
      return super.getTexture(entity);
    }
  }

  // Match the existing semantic identity; hostile builders wear the foreman standard.
  static Identifier outfitTexture(String role, boolean hostile) {
    String texture = hostile ? (role.equals("builder") ? "foreman" : "pillager_" + role) : role;
    return Identifier.of(LivingVillages.ID, "textures/entity/workers/" + texture + ".png");
  }

  // Use each renderer's actual model and retain its native skin beneath transparent clothing.
  private static final class WorkerOutfit
      extends FeatureRenderer<VillagerEntity, VillagerResemblingModel<VillagerEntity>> {
    WorkerOutfit(WorkerRenderer renderer) { super(renderer); }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertices, int light,
        VillagerEntity entity, float limbAngle, float limbDistance, float tickDelta,
        float animationProgress, float headYaw, float headPitch) {
      String role = entity instanceof WorkerEntity worker ? worker.role() : "citizen";
      boolean hostile = entity instanceof WorkerEntity worker && worker.hostile();
      renderModel(getContextModel(), outfitTexture(role, hostile),
          matrices, vertices, light, entity, -1);
    }
  }

  private static final class HostileWorkerOutfit extends FeatureRenderer<WorkerEntity, HostileModel> {
    HostileWorkerOutfit(HostileWorkerRenderer renderer) { super(renderer); }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertices, int light,
        WorkerEntity entity, float limbAngle, float limbDistance, float tickDelta,
        float animationProgress, float headYaw, float headPitch) {
      renderModel(getContextModel(), outfitTexture(entity.role(), true),
          matrices, vertices, light, entity, -1);
    }
  }
}

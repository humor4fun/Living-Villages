package com.humor4fun.livingvillages.client;

import com.humor4fun.livingvillages.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.VillagerClothingFeatureRenderer;
import net.minecraft.client.render.entity.model.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.Identifier;

public final class VillageClient implements ClientModInitializer {
  @Override
  @SuppressWarnings({"rawtypes", "unchecked"})
  public void onInitializeClient() {
    EntityRendererRegistry.register(VillageEntities.PUMP_PACKET, PumpPacketRenderer::new);
    EntityRendererRegistry.register(VillageEntities.RANCHER_CUSTODY, EmptyEntityRenderer::new);

    EntityRendererRegistry.register(
        VillageEntities.CARAVAN_CREW, context -> (EntityRenderer) new CompanyRenderer(context));
    EntityRendererRegistry.register(
        VillageEntities.CARAVAN_PACK, context -> (EntityRenderer) new CompanyPackRenderer(context));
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

  private static final class CompanyPackRenderer extends LlamaEntityRenderer {
    CompanyPackRenderer(EntityRendererFactory.Context context) {
      super(context, EntityModelLayers.LLAMA);
      addFeature(new CompanyCargo(this, context.getItemRenderer()));
    }
  }

  private static final class CompanyCargo
      extends FeatureRenderer<
          net.minecraft.entity.passive.LlamaEntity,
          LlamaEntityModel<net.minecraft.entity.passive.LlamaEntity>> {
    final net.minecraft.client.render.item.ItemRenderer items;

    CompanyCargo(
        CompanyPackRenderer renderer, net.minecraft.client.render.item.ItemRenderer items) {
      super(renderer);
      this.items = items;
    }

    @Override
    public void render(
        MatrixStack matrices,
        VertexConsumerProvider vertices,
        int light,
        net.minecraft.entity.passive.LlamaEntity entity,
        float limbAngle,
        float limbDistance,
        float tickDelta,
        float animationProgress,
        float headYaw,
        float headPitch) {
      int count = entity instanceof CaravanPackEntity pack ? pack.bags() : 0;
      for (int bag = 0; bag < count; bag++) {
        matrices.push();
        matrices.translate(bag == 2 ? 0 : bag == 0 ? -.42 : .42, .65, bag == 2 ? .05 : .15);
        matrices.scale(.55F, .55F, .55F);
        items.renderItem(
            new net.minecraft.item.ItemStack(net.minecraft.item.Items.CHEST),
            net.minecraft.client.render.model.json.ModelTransformationMode.FIXED,
            light,
            net.minecraft.client.render.OverlayTexture.DEFAULT_UV,
            matrices,
            vertices,
            entity.getWorld(),
            entity.getId() + bag);
        matrices.pop();
      }
    }
  }

  private static final class CompanyRenderer extends WanderingTraderEntityRenderer {
    CompanyRenderer(EntityRendererFactory.Context context) {
      super(context);
      addFeature(new CompanyOutfit(this));
      addFeature(new CompanyCloak(this));
    }
  }

  static Identifier companyOutfitTexture(String role, boolean charter) {
    String appearance = CaravanRules.appearance(role);
    return Identifier.of(
        LivingVillages.ID,
        "textures/entity/workers/" + (charter ? "raider_" : "") + appearance + ".png");
  }

  static Identifier companyCloakTexture(String role) {
    return Identifier.of(
        LivingVillages.ID,
        "textures/entity/workers/cloak_" + CaravanRules.appearance(role) + ".png");
  }

  private static final class CompanyOutfit
      extends FeatureRenderer<
          net.minecraft.entity.passive.WanderingTraderEntity,
          VillagerResemblingModel<net.minecraft.entity.passive.WanderingTraderEntity>> {
    CompanyOutfit(CompanyRenderer renderer) {
      super(renderer);
    }

    @Override
    public void render(
        MatrixStack matrices,
        VertexConsumerProvider vertices,
        int light,
        net.minecraft.entity.passive.WanderingTraderEntity entity,
        float limbAngle,
        float limbDistance,
        float tickDelta,
        float animationProgress,
        float headYaw,
        float headPitch) {
      var crew = (CaravanCrewEntity) entity;
      renderModel(
          getContextModel(),
          companyOutfitTexture(crew.role(), crew.pillagerCharter()),
          matrices,
          vertices,
          light,
          entity,
          -1);
    }
  }

  /** Same authored cloak dimensions and south UV [20,44]..[28,56]; all other faces stay plain. */
  static net.minecraft.client.model.ModelPart companyCloakModel() {
    var data = new net.minecraft.client.model.ModelData();
    data.getRoot()
        .addChild(
            "cloak",
            net.minecraft.client.model.ModelPartBuilder.create()
                .uv(0, 38)
                .cuboid(-4, 6, -3, 8, 12, 6, new Dilation(.15F, 0, .15F)),
            ModelTransform.NONE);
    return TexturedModelData.of(data, 64, 64).createModel().getChild("cloak");
  }

  private static final class CompanyCloak
      extends FeatureRenderer<
          net.minecraft.entity.passive.WanderingTraderEntity,
          VillagerResemblingModel<net.minecraft.entity.passive.WanderingTraderEntity>> {
    final net.minecraft.client.model.ModelPart cloak = companyCloakModel();

    CompanyCloak(CompanyRenderer renderer) {
      super(renderer);
    }

    @Override
    public void render(
        MatrixStack matrices,
        VertexConsumerProvider vertices,
        int light,
        net.minecraft.entity.passive.WanderingTraderEntity entity,
        float limbAngle,
        float limbDistance,
        float tickDelta,
        float animationProgress,
        float headYaw,
        float headPitch) {
      if (entity.isInvisible()
          || !(entity instanceof CaravanCrewEntity crew)
          || !crew.pillagerCharter()) return;
      matrices.push();
      getContextModel().getPart().getChild("body").rotate(matrices);
      cloak.render(
          matrices,
          vertices.getBuffer(
              net.minecraft.client.render.RenderLayer.getEntityCutoutNoCull(
                  companyCloakTexture(crew.role()))),
          light,
          net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
      matrices.pop();
    }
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
    WorkerOutfit(WorkerRenderer renderer) {
      super(renderer);
    }

    @Override
    public void render(
        MatrixStack matrices,
        VertexConsumerProvider vertices,
        int light,
        VillagerEntity entity,
        float limbAngle,
        float limbDistance,
        float tickDelta,
        float animationProgress,
        float headYaw,
        float headPitch) {
      String role = entity instanceof WorkerEntity worker ? worker.role() : "citizen";
      boolean hostile = entity instanceof WorkerEntity worker && worker.hostile();
      renderModel(
          getContextModel(), outfitTexture(role, hostile), matrices, vertices, light, entity, -1);
    }
  }

  private static final class HostileWorkerOutfit
      extends FeatureRenderer<WorkerEntity, HostileModel> {
    HostileWorkerOutfit(HostileWorkerRenderer renderer) {
      super(renderer);
    }

    @Override
    public void render(
        MatrixStack matrices,
        VertexConsumerProvider vertices,
        int light,
        WorkerEntity entity,
        float limbAngle,
        float limbDistance,
        float tickDelta,
        float animationProgress,
        float headYaw,
        float headPitch) {
      renderModel(
          getContextModel(),
          outfitTexture(entity.role(), true),
          matrices,
          vertices,
          light,
          entity,
          -1);
    }
  }
}

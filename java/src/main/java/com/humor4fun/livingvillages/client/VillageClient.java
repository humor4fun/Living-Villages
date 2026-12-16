package com.humor4fun.livingvillages.client;

import com.humor4fun.livingvillages.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.render.entity.feature.VillagerClothingFeatureRenderer;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.Identifier;

public final class VillageClient implements ClientModInitializer {
  @Override
  @SuppressWarnings({"rawtypes", "unchecked"})
  public void onInitializeClient() {
    EntityRendererRegistry.register(VillageEntities.PUMP_PACKET, EmptyEntityRenderer::new);
    BlockEntityRendererFactories.register(VillageBlocks.GRAVE_ENTITY, GraveRenderer::new);
    EntityRendererRegistry.register(
        VillageEntities.WORKER, context -> (EntityRenderer) new WorkerRenderer(context));
    net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap.INSTANCE.putBlock(
        VillageBlocks.PIPE, net.minecraft.client.render.RenderLayer.getCutout());
  }

  private static final class WorkerRenderer extends VillagerEntityRenderer {
    WorkerRenderer(EntityRendererFactory.Context context) {
      super(context);
      features.removeIf(f -> f instanceof VillagerClothingFeatureRenderer);
    }

    @Override
    public Identifier getTexture(VillagerEntity entity) {
      String role = entity instanceof WorkerEntity worker ? worker.role() : "citizen";
      if (role.equals("builder")) role = "carpenter";
      return Identifier.of(LivingVillages.ID, "textures/entity/workers/" + role + ".png");
    }
  }
}

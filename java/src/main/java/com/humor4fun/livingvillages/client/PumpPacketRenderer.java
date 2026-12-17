package com.humor4fun.livingvillages.client;

import com.humor4fun.livingvillages.PumpPacketEntity;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** A gold tracer beside the opaque pipe, located by the native custody carrier. */
public final class PumpPacketRenderer extends EntityRenderer<PumpPacketEntity> {
  public PumpPacketRenderer(EntityRendererFactory.Context context) { super(context); }
  @Override public Identifier getTexture(PumpPacketEntity packet) { return net.minecraft.screen.PlayerScreenHandler.BLOCK_ATLAS_TEXTURE; }
  @Override public void render(PumpPacketEntity packet,float yaw,float delta,MatrixStack matrices,VertexConsumerProvider vertices,int light) {
    matrices.push();matrices.translate(.25,.25,.25);matrices.scale(.125F,.125F,.125F);
    MinecraftClient.getInstance().getBlockRenderManager().renderBlockAsEntity(Blocks.GOLD_BLOCK.getDefaultState(),matrices,vertices,light,OverlayTexture.DEFAULT_UV);
    matrices.pop();super.render(packet,yaw,delta,matrices,vertices,light);
  }
}

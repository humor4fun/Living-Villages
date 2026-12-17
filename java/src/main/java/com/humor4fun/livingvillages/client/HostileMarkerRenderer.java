package com.humor4fun.livingvillages.client;

import com.humor4fun.livingvillages.HostileMarkerBlockEntity;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

/** One keyed automatic inscription on the actual monument, with no chat transport. */
public final class HostileMarkerRenderer implements BlockEntityRenderer<HostileMarkerBlockEntity> {
  private final TextRenderer text;
  public HostileMarkerRenderer(BlockEntityRendererFactory.Context context) { text=context.getTextRenderer(); }
  @Override public void render(HostileMarkerBlockEntity marker,float delta,MatrixStack matrices,VertexConsumerProvider vertices,int light,int overlay) {
    if(!marker.shown)return;
    var lines=marker.inscription.split("\\n");int width=1;for(var line:lines)width=Math.max(width,text.getWidth(line));
    float scale=Math.min(.012f,1.5f/width);
    for(int angle:new int[]{0,90,180,270}){
      matrices.push();matrices.translate(.5,1.45,.5);
      matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(angle));matrices.scale(scale,-scale,scale);
      for(int i=0;i<lines.length;i++)text.draw(lines[i],-text.getWidth(lines[i])/2f,i*10,0xffffdd66,false,matrices.peek().getPositionMatrix(),vertices,TextRenderer.TextLayerType.NORMAL,0,light);
      matrices.pop();
    }
  }
}

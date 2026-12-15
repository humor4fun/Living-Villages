package com.humor4fun.livingvillages.client;

import com.humor4fun.livingvillages.GraveBlockEntity;
import com.humor4fun.livingvillages.GraveLabel;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

/** Fixed, depth-tested lettering on both broad stone faces; no helper entities. */
public final class GraveRenderer implements BlockEntityRenderer<GraveBlockEntity> {
  private final TextRenderer text;

  public GraveRenderer(BlockEntityRendererFactory.Context context) {
    text = context.getTextRenderer();
  }

  @Override
  public void render(
      GraveBlockEntity grave,
      float tickDelta,
      MatrixStack matrices,
      VertexConsumerProvider vertices,
      int light,
      int overlay) {
    String[] lines = GraveLabel.lines(grave.owner);
    int width = 1;
    for (String line : lines) width = Math.max(width, text.getWidth(line));
    float scale = Math.min(.011f, .42f / width);
    for (boolean north : new boolean[] {true, false}) {
      matrices.push();
      matrices.translate(.5, .67, north ? .374 : .626);
      if (north) matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180));
      matrices.scale(scale, -scale, scale);
      for (int i = 0; i < lines.length; i++)
        text.draw(
            lines[i],
            -text.getWidth(lines[i]) / 2f,
            i * 10,
            0xff242424,
            false,
            matrices.peek().getPositionMatrix(),
            vertices,
            TextRenderer.TextLayerType.NORMAL,
            0,
            light);
      matrices.pop();
    }
  }
}

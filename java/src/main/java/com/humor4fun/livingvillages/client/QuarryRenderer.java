package com.humor4fun.livingvillages.client;

import com.humor4fun.livingvillages.*;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.*;

/** Native block models rendered directly; no entities and no inventory custody. */
public final class QuarryRenderer implements BlockEntityRenderer<MachineBlockEntity> {
  public QuarryRenderer(BlockEntityRendererFactory.Context context) {}
  @Override public boolean rendersOutsideBoundingBox(MachineBlockEntity machine) { return true; }
  @Override public int getRenderDistance() { return 96; }
  private void part(BlockState block,MatrixStack m,VertexConsumerProvider v,int light,int overlay,double x,double y,double z,float sx,float sy,float sz) {
    m.push(); m.translate(x,y,z); m.scale(sx,sy,sz);
    MinecraftClient.getInstance().getBlockRenderManager().renderBlockAsEntity(block,m,v,light,overlay);m.pop();
  }
  @Override public void render(MachineBlockEntity q,float delta,MatrixStack m,VertexConsumerProvider v,int light,int overlay) {
    if(!q.getCachedState().isOf(VillageBlocks.QUARRY)||q.drillAt==null||q.getWorld()==null)return;
    var b=q.frameBounds();if(b.isEmpty())return;
    var origin=q.getPos();var at=q.drillAt;
    float movement=Math.min(1,((q.getWorld().getTime()%5)+delta)/5f);
    var prev=q.previousDrill==null?at:q.previousDrill;
    double x=MathHelper.lerp((double)movement,prev.getX(),at.getX())-origin.getX()+.5;
    double y=MathHelper.lerp((double)movement,prev.getY(),at.getY())-origin.getY()+.5;
    double z=MathHelper.lerp((double)movement,prev.getZ(),at.getZ())-origin.getZ()+.5;
    float width=b.getInt("x1")-b.getInt("x0")+1;
    part(Blocks.IRON_BLOCK.getDefaultState(),m,v,light,overlay,b.getInt("x0")-origin.getX(),1.25,z-.1,width,.2f,.2f);
    part(Blocks.IRON_BLOCK.getDefaultState(),m,v,light,overlay,x-.08,y,z-.08,.16f,(float)(1.25-y),.16f);
    part(Blocks.DIAMOND_BLOCK.getDefaultState(),m,v,light,overlay,x-.2,y-.2,z-.2,.4f,.4f,.4f);
    if(q.liftTicks>=0&&q.harvestOutput()!=null) {
      float lift=Math.min(1,(q.liftTicks+(q.getWorld().getTime()%5)+delta)/5f);
      double rise=Math.min(1,lift*2),cross=Math.max(0,lift*2-1);
      var out=q.harvestOutput();
      part(q.harvestedBlock,m,v,light,overlay,x+(out.getX()-at.getX())*cross-.2,y+(1.25-y)*rise+(out.getY()-origin.getY()+.5-1.25)*cross-.2,z+(out.getZ()-at.getZ())*cross-.2,.4f,.4f,.4f);
    }
  }
}

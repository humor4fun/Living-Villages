package com.humor4fun.livingvillages.client;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import javax.imageio.ImageIO;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.junit.jupiter.api.Test;

class HostileProfessionOutfitTest {
  @Test
  void actualHostileRendererModelMapsOnlyOuterBackToTheSemanticPatch() {
    var vertices = new Capture();
    // The same model class used by both hostile entity registrations, not a substitute cuboid.
    new VillageClient.HostileModel().getPart().render(new MatrixStack(), vertices, 0, 0);
    int hits=0;
    for(int i=0;i<vertices.rows.size();i+=4){
      float minU=64,maxU=0,minV=64,maxV=0;
      for(int j=0;j<4;j++){var v=vertices.rows.get(i+j);minU=Math.min(minU,v[0]);maxU=Math.max(maxU,v[0]);minV=Math.min(minV,v[1]);maxV=Math.max(maxV,v[1]);}
      if(minU<28&&maxU>20&&minV<55&&maxV>45){
        hits++;assertEquals(20,minU,.001);assertEquals(28,maxU,.001);
        assertEquals(44,minV,.001);assertEquals(64,maxV,.001);
        assertEquals(1,vertices.rows.get(i)[2],.001,"Only south/back may sample the patch");
      }
    }
    assertEquals(1,hits,"No mark on a native illager head, arm, leg or front face");
  }

  @Test
  void everyHostileRoleSelectsItsOriginalExportWithTransparentNativeFaceAndUniqueBack() throws Exception {
    JsonObject catalog;
    try(var stream=getClass().getResourceAsStream("/data/living_villages/catalog/index.json")){
      assertNotNull(stream);catalog=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
    }
    List<String> roles=new ArrayList<>(List.of("citizen"));
    for(var role:catalog.getAsJsonArray("professions"))roles.add(role.getAsJsonObject().get("id").getAsString());
    roles.add("builder");assertEquals(43,roles.size());Set<String> marks=new HashSet<>();
    for(String role:roles){
      var texture=VillageClient.outfitTexture(role,true);
      String file=role.equals("builder")?"foreman":"pillager_"+role;
      assertEquals("living_villages:textures/entity/workers/"+file+".png",texture.toString());
      assertEquals("living_villages:textures/entity/workers/"+role+".png",VillageClient.outfitTexture(role,false).toString());
      try(var stream=getClass().getResourceAsStream("/assets/"+texture.getNamespace()+"/"+texture.getPath())){
        assertNotNull(stream,role);var image=ImageIO.read(stream);StringBuilder mask=new StringBuilder();
        for(int y=45;y<55;y++)for(int x=20;x<28;x++){
          int pixel=image.getRGB(x,y);assertEquals(255,pixel>>>24);mask.append((pixel&0xffffff)==0x12161d?'0':'1');
        }
        assertTrue(marks.add(mask.toString()),role);
        // Illager head north/front is (8,8,8,12); leave its base native faction face exposed.
        for(int y=8;y<20;y++)for(int x=8;x<16;x++)assertEquals(0,image.getRGB(x,y)>>>24,role);
      }
    }
    assertEquals(43,marks.size());
  }

  private static final class Capture implements VertexConsumer {
    final List<float[]> rows=new ArrayList<>();float u,v;
    public VertexConsumer vertex(float x,float y,float z){return this;}
    public VertexConsumer color(int r,int g,int b,int a){return this;}
    public VertexConsumer texture(float u,float v){this.u=u*64;this.v=v*64;return this;}
    public VertexConsumer overlay(int u,int v){return this;}
    public VertexConsumer light(int u,int v){return this;}
    public VertexConsumer normal(float x,float y,float z){rows.add(new float[]{u,v,z});return this;}
  }
}

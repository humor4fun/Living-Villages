package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.VillagerResemblingModel;
import net.minecraft.client.util.math.MatrixStack;
import org.junit.jupiter.api.Test;

class ProfessionOutfitTest {
  @Test
  void exportedTexturesPreserveEveryProfessionAndSpecialIdentifier() throws Exception {
    JsonObject catalog;
    try (var stream = getClass().getResourceAsStream("/data/living_villages/catalog/index.json")) {
      assertNotNull(stream);
      catalog = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
    }
    Set<String> ids = new LinkedHashSet<>();
    for (var profession : catalog.getAsJsonArray("professions")) ids.add(profession.getAsJsonObject().get("id").getAsString());
    assertEquals(41, ids.size());
    ids.addAll(List.of("citizen", "builder", "foreman", "caravan_worker", "caravan_trader",
        "caravan_guard_crew", "caravan_farmer", "caravan_blacksmith"));
    Set<String> masks = new HashSet<>();
    for (String id : ids) {
      try (var stream = getClass().getResourceAsStream("/assets/living_villages/textures/entity/workers/" + id + ".png")) {
        assertNotNull(stream, id);
        var image = ImageIO.read(stream);
        assertEquals(64, image.getWidth()); assertEquals(64, image.getHeight());
        for (int y=8;y<18;y++) for(int x=8;x<16;x++)
          assertEquals(0,image.getRGB(x,y)>>>24,"Preserve the native friendly face: "+id);
        StringBuilder mask = new StringBuilder();
        for (int y = 45; y < 55; y++) for (int x = 20; x < 28; x++) {
          int pixel = image.getRGB(x, y);assertEquals(255, pixel >>> 24, id);
          mask.append((pixel & 0xffffff) == 0x12161d ? '0' : '1');
        }
        assertTrue(masks.add(mask.toString()), "Duplicate back icon: " + id);
      }
    }
    assertEquals(49, masks.size());
  }

  @Test
  void bakedNativeModelMapsPatchOnlyToTheBackOfTheOuterRobe() {
    // Exercise the actual pinned Minecraft 1.21.1 model and its emitted UVs.
    var model = VillagerResemblingModel.getModelData().getRoot().createPart(64,64);
    var vertices = new Capture();
    model.render(new MatrixStack(), vertices, 0, 0);
    int matches = 0;
    for (int i = 0; i < vertices.rows.size(); i += 4) {
      float minU=64, minV=64, maxU=0, maxV=0;
      for (int j=0;j<4;j++) {var row=vertices.rows.get(i+j);minU=Math.min(minU,row[0]);maxU=Math.max(maxU,row[0]);minV=Math.min(minV,row[1]);maxV=Math.max(maxV,row[1]);}
      if (minU < 28 && maxU > 20 && minV < 55 && maxV > 45) {
        matches++;
        assertEquals(20, minU, 0.001);assertEquals(28, maxU, 0.001);
        assertEquals(44, minV, 0.001);assertEquals(64, maxV, 0.001);
        assertEquals(1, vertices.rows.get(i)[2], 0.001, "Mark must face south/back");
      }
    }
    assertEquals(1,matches,"No duplicated mark on head, limb or front faces");
  }

  private static class Capture implements VertexConsumer {
    final List<float[]> rows = new ArrayList<>();
    float u,v;
    public VertexConsumer vertex(float x,float y,float z){return this;}
    public VertexConsumer color(int r,int g,int b,int a){return this;}
    public VertexConsumer texture(float u,float v){this.u=u*64;this.v=v*64;return this;}
    public VertexConsumer overlay(int u,int v){return this;}
    public VertexConsumer light(int u,int v){return this;}
    public VertexConsumer normal(float x,float y,float z){rows.add(new float[]{u,v,z});return this;}
  }
}

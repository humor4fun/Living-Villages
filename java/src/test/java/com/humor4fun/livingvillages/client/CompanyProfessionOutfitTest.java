package com.humor4fun.livingvillages.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.junit.jupiter.api.Test;

class CompanyProfessionOutfitTest {
  @Test
  void allFiveSemanticCompanyRolesKeepFriendlyCharterAndCloakAssets() throws Exception {
    var marks = new HashSet<String>();
    for (String role : List.of("worker", "trader", "guard", "farmer", "blacksmith")) {
      String id = "caravan_" + (role.equals("guard") ? "guard_crew" : role);
      assertEquals(
          "living_villages:textures/entity/workers/" + id + ".png",
          VillageClient.companyOutfitTexture(role, false).toString());
      assertEquals(
          "living_villages:textures/entity/workers/raider_" + id + ".png",
          VillageClient.companyOutfitTexture(role, true).toString());
      var cloak = VillageClient.companyCloakTexture(role);
      assertEquals(
          "living_villages:textures/entity/workers/cloak_" + id + ".png", cloak.toString());
      try (var stream =
          getClass()
              .getResourceAsStream("/assets/" + cloak.getNamespace() + "/" + cloak.getPath())) {
        assertNotNull(stream, role);
        var image = ImageIO.read(stream);
        var mark = new StringBuilder();
        for (int y = 45; y < 55; y++)
          for (int x = 20; x < 28; x++) {
            int pixel = image.getRGB(x, y);
            assertEquals(255, pixel >>> 24);
            mark.append((pixel & 0xffffff) == 0x12161d ? '0' : '1');
          }
        assertTrue(
            marks.add(mark.toString()), role + " keeps its distinct semantic cloak insignia");
      }
      var bare = VillageClient.companyOutfitTexture(role, true);
      try (var stream =
          getClass().getResourceAsStream("/assets/" + bare.getNamespace() + "/" + bare.getPath())) {
        assertNotNull(stream, role);
        assertEquals(
            0,
            ImageIO.read(stream).getRGB(20, 45) >>> 24,
            "No duplicate bare insignia may show beside the separate cloak");
      }
    }
    assertEquals(5, marks.size());
    assertThrows(
        IllegalArgumentException.class, () -> VillageClient.companyCloakTexture("carpenter"));
  }

  @Test
  void actualCompanyCloakModelMapsTheSemanticPatchOnlyToItsSouthFace() {
    var vertices = new Capture();
    // This is the same model factory used by the registered CompanyCloak feature.
    VillageClient.companyCloakModel().render(new MatrixStack(), vertices, 0, 0);
    float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
    float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
    float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
    for (var v : vertices.rows) {
      minX = Math.min(minX, v[3]);
      maxX = Math.max(maxX, v[3]);
      minY = Math.min(minY, v[4]);
      maxY = Math.max(maxY, v[4]);
      minZ = Math.min(minZ, v[5]);
      maxZ = Math.max(maxZ, v[5]);
    }
    assertEquals(8.3 / 16, maxX - minX, .001);
    assertEquals(12.0 / 16, maxY - minY, .001);
    assertEquals(6.3 / 16, maxZ - minZ, .001);
    assertEquals(6.0 / 16, minY, .001);
    int hits = 0;
    for (int i = 0; i < vertices.rows.size(); i += 4) {
      float minU = 64, maxU = 0, minV = 64, maxV = 0;
      for (int j = 0; j < 4; j++) {
        var v = vertices.rows.get(i + j);
        minU = Math.min(minU, v[0]);
        maxU = Math.max(maxU, v[0]);
        minV = Math.min(minV, v[1]);
        maxV = Math.max(maxV, v[1]);
      }
      if (minU < 28 && maxU > 20 && minV < 55 && maxV > 45) {
        hits++;
        assertEquals(20, minU, .001);
        assertEquals(28, maxU, .001);
        assertEquals(44, minV, .001);
        assertEquals(56, maxV, .001);
        assertEquals(
            1,
            vertices.rows.get(i)[2],
            .001,
            "Only the south/back face samples the semantic patch");
      }
    }
    assertEquals(1, hits, "Cloak cannot repeat the back mark on its front, sides, head or limbs");
  }

  private static final class Capture implements VertexConsumer {
    final List<float[]> rows = new ArrayList<>();
    float u, v, x, y, z;

    public VertexConsumer vertex(float x, float y, float z) {
      this.x = x;
      this.y = y;
      this.z = z;
      return this;
    }

    public VertexConsumer color(int r, int g, int b, int a) {
      return this;
    }

    public VertexConsumer texture(float u, float v) {
      this.u = u * 64;
      this.v = v * 64;
      return this;
    }

    public VertexConsumer overlay(int u, int v) {
      return this;
    }

    public VertexConsumer light(int u, int v) {
      return this;
    }

    public VertexConsumer normal(float x, float y, float z) {
      rows.add(new float[] {u, v, z, this.x, this.y, this.z});
      return this;
    }
  }
}

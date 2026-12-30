package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PipeAssetsTest {
  private JsonObject resource(String file) throws IOException {
    try (var stream =
        getClass().getClassLoader().getResourceAsStream("assets/living_villages/" + file)) {
      assertNotNull(stream, file);
      return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
          .getAsJsonObject();
    }
  }

  private double[] rotate(double[] p, int x, int y) {
    double a = Math.toRadians(x), b = Math.toRadians(y);
    double yy = p[1] * Math.cos(a) - p[2] * Math.sin(a);
    double zz = p[1] * Math.sin(a) + p[2] * Math.cos(a);
    return new double[] {
      p[0] * Math.cos(b) + zz * Math.sin(b), yy, -p[0] * Math.sin(b) + zz * Math.cos(b)
    };
  }

  @Test
  void renderedModelHasOnlyTwoPortsAndRotatesToTheSameNativeAxisBounds() throws IOException {
    var model = resource("models/block/item_pipe.json");
    assertEquals(1, model.getAsJsonArray("elements").size());
    var element = model.getAsJsonArray("elements").get(0).getAsJsonObject();
    assertEquals(
        "#port",
        element.getAsJsonObject("faces").getAsJsonObject("up").get("texture").getAsString());
    assertEquals(
        "#port",
        element.getAsJsonObject("faces").getAsJsonObject("down").get("texture").getAsString());
    for (String face : new String[] {"north", "south", "east", "west"})
      assertEquals(
          "#metal",
          element.getAsJsonObject("faces").getAsJsonObject(face).get("texture").getAsString());
    var variants = resource("blockstates/item_pipe.json").getAsJsonObject("variants");
    assertEquals(15, variants.size());
    for (String axis : new String[] {"x", "y", "z"}) {
      var variant = variants.getAsJsonObject("axis=" + axis + ",bend=0");
      int x = variant.has("x") ? variant.get("x").getAsInt() : 0;
      int y = variant.has("y") ? variant.get("y").getAsInt() : 0;
      double[] min = {100, 100, 100}, max = {-100, -100, -100};
      for (int mask = 0; mask < 8; mask++) {
        double[] p = new double[3];
        for (int i = 0; i < 3; i++)
          p[i] =
              element.getAsJsonArray((mask & (1 << i)) == 0 ? "from" : "to").get(i).getAsDouble()
                  - 8;
        var r = rotate(p, x, y);
        for (int i = 0; i < 3; i++) {
          min[i] = Math.min(min[i], r[i] + 8);
          max[i] = Math.max(max[i], r[i] + 8);
        }
      }
      for (int i = 0; i < 3; i++) {
        assertEquals(i == "xyz".indexOf(axis) ? 0 : 5, min[i], 0.000001);
        assertEquals(i == "xyz".indexOf(axis) ? 16 : 11, max[i], 0.000001);
      }
      var port = rotate(new double[] {0, 1, 0}, x, y);
      assertEquals(1, Math.abs(port["xyz".indexOf(axis)]), 0.000001);
    }
    assertEquals(
        "living_villages:block/item_pipe",
        resource("models/item/item_pipe.json").get("parent").getAsString());
  }
}

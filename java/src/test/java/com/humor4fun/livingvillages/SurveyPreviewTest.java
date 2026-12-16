package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

class SurveyPreviewTest {
  static JsonObject town() {
    return JsonParser.parseString(
            """
{"id":"test-town","project":"not-a-current-catalog-file","credit":{"minecraft:diamond":7},
 "job":{"phase":"funding","x":-13,"y":12,"z":61,"cursor":19,"before":[0,1],
  "project":{"id":"frozen-old-design"},"needs":{"minecraft:diamond":3},
  "template":{"width":31,"depth":27,"height":22,"entry":{"x":15,"y":9,"z":0},
   "exits":[{"x":0,"y":9,"z":12,"side":"west"},{"x":30,"y":9,"z":14,"side":"east"}]}}}
""")
        .getAsJsonObject();
  }

  @Test
  void exactSavedTemplateAndOriginWinOverAnyCurrentCatalog() {
    var town = town();
    var before = town.deepCopy();
    var job = SurveyPreview.surveyedJob(town);
    var f = SurveyPreview.fromJob(job);
    assertEquals(new BlockPos(-13, 12, 61), f.origin());
    assertEquals(31, f.width());
    assertEquals(27, f.depth());
    assertEquals(22, f.height());
    assertEquals(21, f.entryY());
    assertEquals(2, f.approaches());
    assertTrue(f.points().contains(new SurveyPreview.Point(-15, 21, 73)));
    assertTrue(f.points().contains(new SurveyPreview.Point(19, 21, 75)));
    assertTrue(f.points().size() < 256);
    assertEquals(before, town);
    var restored = JsonParser.parseString(town.toString()).getAsJsonObject();
    assertEquals(f, SurveyPreview.fromJob(SurveyPreview.surveyedJob(restored)));
    job.getAsJsonObject("template").addProperty("width", 47);
    assertEquals(47, SurveyPreview.fromJob(job).width());
  }

  @Test
  void neverTreatGenerationPricingOrPartialSurveyAsReadyAndNeverMutateJournal() {
    for (String phase :
        new String[] {
          "generating", "pricing", "survey", "walking", "building", "finishing", "stocking"
        }) {
      var t = town();
      t.getAsJsonObject("job").addProperty("phase", phase);
      var before = t.deepCopy();
      assertNull(SurveyPreview.surveyedJob(t));
      assertEquals(before, t);
    }
    for (String key : new String[] {"x", "y", "z", "template"}) {
      var t = town();
      t.getAsJsonObject("job").remove(key);
      var before = t.deepCopy();
      assertNull(SurveyPreview.surveyedJob(t));
      assertEquals(before, t);
    }
  }

  @Test
  void ordinaryLegacyTemplateUsesItsActualEntryWithoutInventingExtraExits() {
    var t = town();
    var template = t.getAsJsonObject("job").getAsJsonObject("template");
    template.remove("exits");
    var before = t.deepCopy();
    var f = SurveyPreview.fromJob(SurveyPreview.surveyedJob(t));
    assertEquals(1, f.approaches());
    assertTrue(f.points().contains(new SurveyPreview.Point(2, 21, 59)));
    assertEquals(before, t);
  }

  @Test
  void transientLeaseStopsOnExpiryUnloadDepartureChangeConstructionOrReload() {
    var town = town();
    var view = SurveyPreview.lease(town, 50);
    var saved = town.deepCopy();
    assertTrue(SurveyPreview.retained(view, town, 51, true, true));
    assertFalse(SurveyPreview.retained(view, town, 2450, true, true));
    assertFalse(SurveyPreview.retained(view, town, 51, false, true));
    assertFalse(SurveyPreview.retained(view, town, 51, true, false));
    assertFalse(SurveyPreview.retained(view, null, 51, true, true));
    assertFalse(
        SurveyPreview.retained(
            view, JsonParser.parseString(town.toString()).getAsJsonObject(), 51, true, true));
    assertEquals(saved, town);
    town.getAsJsonObject("job").addProperty("phase", "building");
    assertFalse(SurveyPreview.retained(view, town, 51, true, true));
    town.getAsJsonObject("job").addProperty("phase", "funding");
    town.getAsJsonObject("job").getAsJsonObject("template").addProperty("width", 12);
    assertFalse(SurveyPreview.retained(view, town, 51, true, true));
  }
}

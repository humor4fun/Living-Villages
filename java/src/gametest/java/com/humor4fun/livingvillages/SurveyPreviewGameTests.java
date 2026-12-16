package com.humor4fun.livingvillages;

import com.google.gson.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

public class SurveyPreviewGameTests implements FabricGameTest {
  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void collaborativeFrameNeverChangesBlocksInventoryOrSavedPendingWork(TestContext context) {
    var world = context.getWorld();
    var first = context.createMockCreativeServerPlayerInWorld();
    var second = context.createMockCreativeServerPlayerInWorld();
    var at = context.getAbsolutePos(new BlockPos(1, 2, 1));
    world.setBlockState(at, Blocks.CHEST.getDefaultState());
    var item = new ItemStack(Items.DIAMOND, 7);
    item.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Keep this heirloom"));
    first.getInventory().setStack(0, item);
    var town =
        JsonParser.parseString(
                """
{"id":"survey-native-test","project":"unpublished-frozen-file","credit":{"minecraft:diamond":4},
 "job":{"phase":"funding","cursor":23,"before":[2,1,0],"beforePalette":["minecraft:air"],
  "project":{"id":"saved-design"},"needs":{"minecraft:diamond":9},
  "template":{"width":5,"depth":6,"height":4,"entry":{"x":2,"y":1,"z":0}}}}
""")
            .getAsJsonObject();
    var job = town.getAsJsonObject("job");
    job.addProperty("x", at.getX());
    job.addProperty("y", at.getY());
    job.addProperty("z", at.getZ());
    var saved = town.deepCopy();
    SurveyPreview.toggle(first, town);
    context.assertEquals(SurveyPreview.active(world), 1, "One frame is shared by the town");
    SurveyPreview.toggle(second, town);
    context.assertEquals(SurveyPreview.active(world), 0, "A collaborator can hide the same frame");
    context.assertEquals(
        town,
        saved,
        "Preview and cancel preserve the exact saved template, cursor, before-images and credit");
    context.assertEquals(
        first.getInventory().getStack(0).getCount(), 7, "Preview takes no inventory");
    context.assertEquals(
        first.getInventory().getStack(0).getName().getString(),
        "Keep this heirloom",
        "Item metadata stays intact");
    context.assertTrue(
        world.getBlockState(at).isOf(Blocks.CHEST), "Preview leaves blocking storage untouched");
    var restored = JsonParser.parseString(town.toString()).getAsJsonObject();
    context.assertEquals(
        SurveyPreview.fromJob(restored.getAsJsonObject("job")),
        SurveyPreview.fromJob(job),
        "Reload retains one exact frozen survey");
    for (String phase : new String[] {"generating", "pricing", "survey", "building"}) {
      job.addProperty("phase", phase);
      context.assertTrue(
          SurveyPreview.surveyedJob(town) == null,
          "Incomplete or active work cannot be previewed: " + phase);
    }
    first.discard();
    second.discard();
    context.complete();
  }
}

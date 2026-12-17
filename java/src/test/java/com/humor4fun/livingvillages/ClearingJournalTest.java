package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class ClearingJournalTest {
  @TempDir Path directory;
  @BeforeAll static void bootstrap() { SharedConstants.createGameVersion(); Bootstrap.initialize(); }

  // Typed protocol fixture, not a claim of a real native store (server tests provide that).
  static NbtCompound address() {
    var a = new NbtCompound(); a.putLong("pos", 0); a.putInt("slot", 0); a.putUuid("store", new UUID(0, 1)); return a;
  }

  @Test void oldPendingConstructionNbtRoundTripDoesNotCreateOrRewriteClearing() {
    var state = new SettlementState();
    var town = com.google.gson.JsonParser.parseString("{\"id\":\"legacy-town\",\"residents\":[],\"job\":{\"phase\":\"building\",\"cursor\":37,\"layoutSeed\":917,\"beforePalette\":[\"minecraft:stone\"],\"before\":[0,0],\"foreignJournalField\":{\"retained\":true}},\"credit\":{\"stone\":53}}").getAsJsonObject();
    state.towns.add(town); var before = town.get("job").deepCopy();
    var lookup = net.minecraft.registry.RegistryWrapper.WrapperLookup.of(java.util.stream.Stream.empty());
    var restored = SettlementState.read(state.writeNbt(new NbtCompound(), lookup), lookup);
    var fresh = restored.towns.get(0).getAsJsonObject();
    assertEquals(before, fresh.get("job")); assertFalse(fresh.has("clearing")); assertFalse(ClearingOrders.blocks(fresh));
    assertEquals(53, fresh.getAsJsonObject("credit").get("stone").getAsInt());
  }

  @Test void checkedIssuanceSurvivesFreshObjectsAndStaleCellCannotReplayAfterRetirement() throws Exception {
    var file = directory.resolve("clearing.nbt"); var order = UUID.randomUUID(); var worker = UUID.randomUUID();
    var j = new ClearingJournal(file, (a,b) -> {}); var raw = new NbtCompound(); raw.putString("id", "minecraft:diamond_pickaxe");
    assertThrows(java.io.IOException.class, () -> j.issue(order, worker, new ClearingJournal.BlockPosData(24, "minecraft:stone"), 0, raw, address()));
    j.authorize(order, Map.of(24L, "minecraft:stone"));
    String id = j.issue(order, worker, new ClearingJournal.BlockPosData(24, "minecraft:stone"), 0, raw, address());
    var fresh = new ClearingJournal(file, (a,b) -> {});
    assertEquals(id, fresh.issue(order, worker, new ClearingJournal.BlockPosData(24, "minecraft:stone"), 0, raw, address()));
    var terminal = fresh.get(id); terminal.putString("phase", "aborted"); fresh.put(id, terminal);
    assertThrows(java.io.IOException.class, () -> fresh.retire(id));
    terminal.putBoolean("receiptsRetired", true); fresh.put(id, terminal); fresh.retire(id);
    var again = new ClearingJournal(file, (a,b) -> {});
    assertTrue(again.retired(id));
    assertThrows(java.io.IOException.class, () -> again.issue(order, worker, new ClearingJournal.BlockPosData(24, "minecraft:stone"), 0, raw, address()));
    again.finishOrder(order);
    assertThrows(java.io.IOException.class, () -> again.issue(order, worker, new ClearingJournal.BlockPosData(24, "minecraft:stone"), 0, raw, address()));
  }

  @Test void everyActualWalBoundaryKeepsSourceAuthoritativeUntilCheckedIssuanceReturns() throws Exception {
    for (String stage : List.of("pending-write", "pending-read", "file-force", "rename", "directory-force", "committed-read"))
      for (boolean after : List.of(false, true)) {
        var file = directory.resolve(stage + after + ".nbt");
        var initial = new ClearingJournal(file, (a,b) -> {});
        var order = UUID.randomUUID(); initial.authorize(order, Map.of(7L, "minecraft:stone"));
        final boolean[] fired = {false};
        var fault = new ClearingJournal(file, (name, post) -> {
          if (name.equals(stage) && post == after && !fired[0]) { fired[0] = true; throw new java.io.IOException("injected"); }
        });
        var tool = new NbtCompound(); tool.putString("id", "minecraft:iron_pickaxe");
        try { fault.issue(order, UUID.randomUUID(), new ClearingJournal.BlockPosData(7, "minecraft:stone"), 0, tool, address()); }
        catch (java.io.IOException expected) { assertEquals("injected", expected.getMessage()); }
        assertTrue(fired[0], "The declared real WAL boundary must actually execute");
        // These are WAL boundaries only; no mock assertion claims physical tool/world debit.
        var restart = new ClearingJournal(file, (a,b) -> {});
        assertTrue(restart.ids().size() <= 1);
        for (String id : restart.ids()) assertEquals("issued", restart.get(id).getString("phase"));
      }
  }

  @Test void detachedPaletteExpansionChangesOnlyApprovedCellAndPreservesUnrelatedNativeData() throws Exception {
    var image = new NbtCompound(); image.putInt("xPos", -1); image.putInt("zPos", 0);
    image.putString("foreign:metadata", "preserve exact value"); var sections = new NbtList(); var section = new NbtCompound(); section.putByte("Y", (byte) -1);
    var states = new NbtCompound(); var palette = new NbtList();
    var colors = new net.minecraft.block.Block[]{Blocks.WHITE_WOOL,Blocks.ORANGE_WOOL,Blocks.MAGENTA_WOOL,Blocks.LIGHT_BLUE_WOOL,Blocks.YELLOW_WOOL,Blocks.LIME_WOOL,Blocks.PINK_WOOL,Blocks.GRAY_WOOL,Blocks.LIGHT_GRAY_WOOL,Blocks.CYAN_WOOL,Blocks.PURPLE_WOOL,Blocks.BLUE_WOOL,Blocks.BROWN_WOOL,Blocks.GREEN_WOOL,Blocks.RED_WOOL,Blocks.BLACK_WOOL};
    for (var color : colors) palette.add(NbtHelper.fromBlockState(color.getDefaultState()));
    long[] data = new long[256];
    for (int i=0;i<4096;i++) data[i/16] |= ((long)(i%16)) << ((i%16)*4);
    states.put("palette", palette); states.putLongArray("data", data); section.put("block_states", states); sections.add(section); image.put("sections", sections);
    var at = new BlockPos(-1,-1,15); int target = 4095;
    var changed = ClearingAfterimage.remove(image, at, palette.getCompound(15));
    assertEquals("preserve exact value", changed.getString("foreign:metadata")); assertEquals(16, palette.size());
    var output = changed.getList("sections",10).getCompound(0).getCompound("block_states");
    var decoded = RouteTerrainAdmission.STATES.parse(NbtOps.INSTANCE, output).getOrThrow();
    for (int i=0;i<4096;i++) assertEquals(i==target?Blocks.AIR.getDefaultState():colors[i%16].getDefaultState(),decoded.get(i&15,(i>>>8)&15,(i>>>4)&15));
    assertThrows(java.io.IOException.class, () -> ClearingAfterimage.remove(image, at, NbtHelper.fromBlockState(Blocks.DIRT.getDefaultState())));
    assertThrows(java.io.IOException.class, () -> ClearingAfterimage.remove(image, at.east(), palette.getCompound(15)));
  }
  @Test void nativeBatchCursorRequiresTerminalHarvestAndSurvivesOldJsonAndRetirement() throws Exception {
    var file = directory.resolve("batch.nbt"); var order = UUID.randomUUID(); var worker = UUID.randomUUID();
    var j = new ClearingJournal(file, (a,b) -> {}); var cells = new LinkedHashMap<Long,String>();
    cells.put(1L,"minecraft:stone"); cells.put(2L,"minecraft:diamond_ore");
    j.authorizeBatch(order,"full-design",0,cells);
    var tool = new NbtCompound(); tool.putString("id","minecraft:diamond_pickaxe");
    String id = j.issue(order,worker,new ClearingJournal.BlockPosData(1,"minecraft:stone"),0,tool,address());
    assertThrows(java.io.IOException.class, () -> j.advance(id)); assertEquals(0,j.plan(order).getInt("progress"));
    var r = j.get(id); r.putString("phase","done"); r.putBoolean("harvested",true); j.put(id,r);
    assertThrows(java.io.IOException.class, () -> j.advance(id));
    // A unit protocol fixture supplies terminal flags; actual native provenance belongs to GameTests.
    r.putBoolean("toolSettled",true); j.put(id,r); j.advance(id); j.advance(id);
    assertEquals(1,new ClearingJournal(file,(a,b)->{}).plan(order).getInt("progress"));
    r=j.get(id); r.putBoolean("receiptsRetired",true); j.put(id,r); j.retire(id);
    assertThrows(java.io.IOException.class, () -> j.authorizeBatch(order,"full-design",1,Map.of(3L,"minecraft:stone")));
    String second=j.issue(order,worker,new ClearingJournal.BlockPosData(2,"minecraft:diamond_ore"),0,tool,address());
    r=j.get(second);r.putString("phase","done");r.putBoolean("harvested",true);r.putBoolean("toolSettled",true);j.put(second,r);j.advance(second);
    r=j.get(second);r.putBoolean("receiptsRetired",true);j.put(second,r);j.retire(second);
    j.authorizeBatch(order,"full-design",1,Map.of(3L,"minecraft:stone"));
    var fresh=new ClearingJournal(file,(a,b)->{}); assertEquals(1,fresh.plan(order).getInt("batch"));
    assertThrows(java.io.IOException.class, () -> fresh.authorizeBatch(order,"full-design",0,cells));
    assertThrows(java.io.IOException.class, () -> fresh.authorizeBatch(order,"foreign-design",1,Map.of(3L,"minecraft:stone")));
  }

  @Test void orderMigrationAcceptsDurableOperationButNeverChangesOldConstruction() {
    var town=com.google.gson.JsonParser.parseString("{\"job\":{\"phase\":\"building\",\"cursor\":37,\"foreign\":{\"keep\":true}}}").getAsJsonObject();
    var old=town.get("job").deepCopy();
    var o=com.google.gson.JsonParser.parseString("{\"schema\":1,\"id\":\"00000000-0000-4000-8000-000000000024\",\"binding\":\"frozen\",\"reviewComplete\":true,\"surveyCursor\":0,\"cancel\":false,\"reason\":\"native settlement\",\"cursor\":0,\"state\":\"settling\",\"operation\":\"clearing:17\",\"cells\":[],\"batches\":[]}").getAsJsonObject();
    assertSame(o,ClearingOrders.require(o)); assertNull(SurveyPreview.surveyedJob(town)); assertEquals(old,town.get("job"));
    o.addProperty("operation","foreign:17");assertThrows(IllegalArgumentException.class,()->ClearingOrders.require(o));assertEquals(old,town.get("job"));
  }

  @Test void checkedClearedPreimageChangesOnlyProvenFundingCellsAndKeepsDesign() throws Exception {
    String stone=NativeCatalog.encode(Blocks.STONE.getDefaultState());String ore=NativeCatalog.encode(Blocks.DIAMOND_ORE.getDefaultState());
    var town=com.google.gson.JsonParser.parseString("{\"job\":{\"phase\":\"funding\",\"x\":0,\"y\":10,\"z\":0,\"layoutSeed\":971,\"palette\":{},\"before\":[0,1],\"beforePalette\":[],\"template\":{\"blocks\":[[0,1,0,0],[1,1,0,0]],\"palette\":[\"minecraft:air\"]}}}").getAsJsonObject();
    var job=town.getAsJsonObject("job");job.getAsJsonArray("beforePalette").add(stone);job.getAsJsonArray("beforePalette").add(ore);
    var design=job.get("template").deepCopy();var o=new com.google.gson.JsonObject();o.addProperty("binding",ClearingOrders.binding(town));o.add("origin",com.google.gson.JsonParser.parseString("{\"x\":0,\"y\":10,\"z\":0}"));
    var authority=new NbtCompound();authority.putLongArray("sequence",new long[]{new BlockPos(0,11,0).asLong(),new BlockPos(1,11,0).asLong()});authority.putInt("progress",1);
    var cells=new NbtCompound();cells.putString(Long.toString(new BlockPos(0,11,0).asLong()),stone);cells.putString(Long.toString(new BlockPos(1,11,0).asLong()),ore);authority.put("cells",cells);
    ClearingOrders.updatePreimages(town,o,authority);ClearingOrders.updatePreimages(town,o,authority);
    assertEquals(NativeCatalog.encode(Blocks.AIR.getDefaultState()),job.getAsJsonArray("beforePalette").get(job.getAsJsonArray("before").get(0).getAsInt()).getAsString());
    assertEquals(1,job.getAsJsonArray("before").get(1).getAsInt());assertEquals(design,job.get("template"));assertEquals(971,job.get("layoutSeed").getAsInt());assertEquals(o.get("binding").getAsString(),ClearingOrders.binding(town));
    job.addProperty("phase","building");var old=job.deepCopy();ClearingOrders.updatePreimages(town,o,authority);assertEquals(old,job);
  }

  @Test void largeFrozenSurveyRestoresLaterBatchFromOlderOrderProjection() throws Exception {
    // Scheduler geometry fixture, not physical provenance for 4096 harvested blocks.
    var survey=new NbtList();
    for(int batch=0;batch<2;batch++){var cells=new NbtList();int length=batch==0?4096:2;
      for(int n=0;n<length;n++){var c=new NbtCompound();c.putLong("pos",new BlockPos(batch*4096+n,10,0).asLong());c.putString("before","minecraft:stone");c.putString("kind","terrain");c.putString("tool","pickaxe");cells.add(c);}survey.add(cells);}
    var authority=new NbtCompound();authority.put("survey",survey);authority.putInt("batch",1);authority.putInt("progress",1);
    var old=new com.google.gson.JsonObject();old.addProperty("batchIndex",0);old.addProperty("cursor",4096);old.add("cells",new com.google.gson.JsonArray());
    ClearingOrders.restoreBatch(old,authority);
    assertEquals(1,old.get("batchIndex").getAsInt());assertEquals(1,old.get("cursor").getAsInt());assertEquals(2,old.getAsJsonArray("cells").size());
    assertEquals(4096,old.getAsJsonArray("cells").get(0).getAsJsonObject().getAsJsonObject("at").get("x").getAsInt());assertTrue(old.getAsJsonArray("batches").isEmpty());
  }

}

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

  @Test void committedCancellationSurvivesReopenAndAFalseCallerWithoutAnotherWrite() throws Exception {
    var file=directory.resolve("cancel-reopen.nbt");var order=UUID.randomUUID();var worker=UUID.randomUUID();
    var initial=new ClearingJournal(file,(name,after)->{});var tool=new NbtCompound();tool.putString("id","minecraft:diamond_pickaxe");
    initial.authorize(order,Map.of(24L,"minecraft:stone"));var id=initial.issue(order,worker,new ClearingJournal.BlockPosData(24L,"minecraft:stone"),0,tool,address());
    var old=Files.readAllBytes(file);assertFalse(initial.requestCancellation(id,false));assertArrayEquals(old,Files.readAllBytes(file));
    var cut=new ClearingJournal(file,(name,after)->{if(name.equals("committed-read")&&after)throw new java.io.IOException("cancel committed before caller save");});
    assertThrows(java.io.IOException.class,()->cut.requestCancellation(id,true));assertFalse(cut.healthy());
    var reopened=new ClearingJournal(file,(name,after)->{});assertTrue(reopened.get(id).getBoolean("cancelRequested"));
    var committed=Files.readAllBytes(file);assertTrue(reopened.requestCancellation(id,false));assertTrue(reopened.requestCancellation(id,true));assertArrayEquals(committed,Files.readAllBytes(file));
    assertEquals("issued",reopened.get(id).getString("phase"));assertEquals(tool,reopened.get(id).getCompound("tool"));assertEquals(worker,reopened.get(id).getUuid("worker"));
    assertThrows(java.io.IOException.class,()->reopened.requestCancellation("unissued",false));
  }

  @Test void previsitedStoreStanceSurvivesColdRetryAndEveryPublicationBoundary() throws Exception {
    for(String stage:List.of("pending-write","pending-read","file-force","rename","directory-force","committed-read"))
      for(boolean after:List.of(false,true)) {
        var file=directory.resolve("return-"+stage+after+".nbt");var order=UUID.randomUUID();
        var initial=new ClearingJournal(file,(a,b)->{});initial.authorize(order,Map.of(24L,"minecraft:stone"));
        var interrupted=new ClearingJournal(file,(point,done)->{if(point.equals(stage)&&done==after)throw new java.io.IOException("return stance fault");});
        assertThrows(java.io.IOException.class,()->interrupted.bindReturnStand(order,99L,7L));
        var cold=new ClearingJournal(file,(a,b)->{});cold.bindReturnStand(order,99L,7L);
        assertEquals(7L,cold.plan(order).getCompound("returnStands").getLong("99"));
        assertThrows(java.io.IOException.class,()->cold.bindReturnStand(order,99L,8L));
        assertEquals(7L,new ClearingJournal(file,(a,b)->{}).plan(order).getCompound("returnStands").getLong("99"));
        assertEquals(0,cold.plan(order).getInt("progress"));assertTrue(cold.ids().isEmpty());
      }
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

  @Test void opaqueNativeOperationPagesRoundTripBeyondTheOldWholeWalReaderBound() throws Exception {
    var pages=new ClearingPages(directory.resolve("large.nbt"),(a,b)->{});var record=new NbtCompound();byte[] bytes=new byte[17*1024*1024];for(int n=0;n<bytes.length;n++)bytes[n]=(byte)(n%251);
    record.putByteArray("foreign:native-components",bytes);record.putString("opaque","preserve without reconstructing components");
    String digest=pages.putOperation("clearing:1",record);assertEquals(record,pages.operation(digest));assertTrue(pages.operationRefs(digest).size()>2);
  }

  @Test void finishedOrdersReleaseActiveCapacityWhileAnInflightOriginalToolRemainsAuthoritative() throws Exception {
    var file=directory.resolve("capacity.nbt");var j=new ClearingJournal(file,(a,b)->{});var held=UUID.randomUUID();var raw=new NbtCompound();raw.putString("id","minecraft:diamond_pickaxe");
    j.authorize(held,Map.of(1L,"minecraft:stone"));String id=j.issue(held,UUID.randomUUID(),new ClearingJournal.BlockPosData(1,"minecraft:stone"),0,raw,address());
    for(int n=0;n<130;n++){var order=UUID.randomUUID();j.authorizeBatch(order,"design-"+n,0,Map.of(2L,"minecraft:stone"));j.finishOrder(order,"cancelled");assertEquals("cancelled",j.terminal(order).getString("state"));assertThrows(java.io.IOException.class,()->j.authorize(order,Map.of(2L,"minecraft:stone")));j.maintain(16);}
    var cold=new ClearingJournal(file,(a,b)->{});assertEquals(raw,cold.get(id).getCompound("tool"));assertEquals("issued",cold.get(id).getString("phase"));assertFalse(cold.retired(id));
    // Native physical provenance belongs to server fixtures; this tests real WAL/page retirement only.
  }

  @Test void immutableSurveyShardsSurviveColdReadersAndGcNeverTouchesAnotherOrdersProof() throws Exception {
    var file=directory.resolve("pages.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();var held=UUID.randomUUID();
    j.authorizeBatch(order,"whole-design",0,Map.of(10L,"minecraft:stone"));j.authorizeBatch(held,"other-design",0,Map.of(10L,"minecraft:stone"));
    for(var uuid:List.of(order,held))for(int batch=0;batch<3;batch++){var cells=new NbtList();var c=new NbtCompound();c.putLong("pos",10+batch);c.putString("before","minecraft:stone");c.putString("kind","terrain");c.putString("tool","pickaxe");cells.add(c);j.freezeBatch(uuid,batch,3,cells);}
    var cold=new ClearingJournal(file,(a,b)->{});assertFalse(cold.plan(order).contains("survey"));assertEquals(12,cold.surveyBatch(order,2).getCompound(0).getLong("pos"));
    cold.finishOrder(order,"cancelled");for(int n=0;n<100;n++)cold.maintain(16);
    var fresh=new ClearingJournal(file,(a,b)->{});assertEquals(12,fresh.surveyBatch(held,2).getCompound(0).getLong("pos"));assertFalse(fresh.terminal(order).isEmpty());
  }

  @Test void terminalReceiptInterruptedBeforeRootReleaseRetriesAfterOtherIssuance() throws Exception {
    var file=directory.resolve("terminal.nbt");var order=UUID.randomUUID();var initial=new ClearingJournal(file,(a,b)->{});initial.authorizeBatch(order,"original",0,Map.of(1L,"minecraft:stone"));
    boolean[] hit={false};var fault=new ClearingJournal(file,(name,after)->{if(name.equals("terminal-directory-force")&&after&&!hit[0]){hit[0]=true;throw new java.io.IOException("actual checked terminal prefix");}});
    assertThrows(java.io.IOException.class,()->fault.finishOrder(order,"cancelled"));assertTrue(hit[0]);
    var cold=new ClearingJournal(file,(a,b)->{});assertFalse(cold.terminal(order).isEmpty());var other=UUID.randomUUID();cold.authorizeBatch(other,"another",0,Map.of(2L,"minecraft:stone"));var raw=new NbtCompound();raw.putString("id","minecraft:iron_pickaxe");cold.issue(other,UUID.randomUUID(),new ClearingJournal.BlockPosData(2,"minecraft:stone"),0,raw,address());cold.finishOrder(order,"cancelled");assertTrue(cold.plan(order).isEmpty());
  }

  @Test void deferredCanopyOver4096AndMutableJsonIndexResumeIn32CellWindows() {
    var o=new com.google.gson.JsonObject();o.add("cells",new com.google.gson.JsonArray());o.add("batches",new com.google.gson.JsonArray());o.add("deferred",new com.google.gson.JsonArray());var overflow=new com.google.gson.JsonArray();o.getAsJsonArray("batches").add(overflow);
    for(int n=0;n<4098;n++){var c=new com.google.gson.JsonObject();var p=new com.google.gson.JsonObject();p.addProperty("x",n);p.addProperty("y",10);p.addProperty("z",0);c.add("at",p);c.addProperty("before","minecraft:jungle_leaves");(n<4096?o.getAsJsonArray("cells"):overflow).add(c);var d=new com.google.gson.JsonObject();d.addProperty("pos",new BlockPos(n,10,0).asLong());d.addProperty("before","minecraft:jungle_leaves");o.getAsJsonArray("deferred").add(d);}
    int warm=0;while(!ClearingOrders.warmReview(o)){assertTrue(++warm<130);o.addProperty("reason","Mutable projection must keep identity cache");}
    int turns=0;while(!ClearingOrders.checkDeferred(o)){assertTrue(++turns<130);assertEquals((turns)*32,o.get("deferredCursor").getAsInt());o.addProperty("cursor",0);}
    assertEquals(4098,o.get("deferredCursor").getAsInt());assertEquals(128,turns);
  }

  @Test void preimagesTraverseTheEntireLargeFrozenTemplateWithoutSkippingOrRewritingLegacyJournals() throws Exception {
    var town=new com.google.gson.JsonObject();var job=new com.google.gson.JsonObject();job.addProperty("phase","funding");job.addProperty("x",0);job.addProperty("y",10);job.addProperty("z",0);var template=new com.google.gson.JsonObject();var cells=new com.google.gson.JsonArray();var before=new com.google.gson.JsonArray();var palette=new com.google.gson.JsonArray();String stone=NativeCatalog.encode(Blocks.STONE.getDefaultState());palette.add(stone);
    for(int n=0;n<130;n++){var c=new com.google.gson.JsonArray();c.add(n);c.add(1);c.add(0);c.add(0);cells.add(c);before.add(0);}template.add("blocks",cells);job.add("template",template);job.add("before",before);job.add("beforePalette",palette);town.add("job",job);
    var o=new com.google.gson.JsonObject();o.addProperty("binding",ClearingOrders.binding(town));o.add("origin",com.google.gson.JsonParser.parseString("{\"x\":0,\"y\":10,\"z\":0}"));var authority=new NbtCompound();long at=new BlockPos(129,11,0).asLong();authority.putLongArray("sequence",new long[]{at});authority.putInt("progress",1);var states=new NbtCompound();states.putString(Long.toString(at),stone);authority.put("cells",states);
    for(int turn=1;turn<=4;turn++){assertFalse(ClearingOrders.updatePreimages(town,o,authority));assertEquals(turn*32,o.get("preimageCursor").getAsInt());assertEquals(0,before.get(129).getAsInt());}
    assertTrue(ClearingOrders.updatePreimages(town,o,authority));assertEquals(130,o.get("preimageCursor").getAsInt());assertEquals(1,before.get(129).getAsInt());assertEquals(0,before.get(0).getAsInt());
    job.addProperty("phase","building");var unchanged=job.deepCopy();assertTrue(ClearingOrders.updatePreimages(town,o,authority));assertEquals(unchanged,job);
  }

  @Test void placementBitsScalePast8192WithoutBlockingUneditedNaturalCellsAndKeepLegacyMarkers() {
    NbtCompound state=null;
    for(int n=0;n<9000;n++){var at=new BlockPos(n&15,(n>>>8),((n>>>4)&15));state=ClearingProtection.remember(state,at);}
    assertFalse(state.getBoolean("all"));assertTrue(ClearingProtection.protectedIn(state,new BlockPos(0,0,0)));assertFalse(ClearingProtection.protectedIn(state,new BlockPos(0,63,0)));
    var old=new NbtCompound();old.putBoolean(Long.toString(new BlockPos(2,10,3).asLong()),true);var migrated=ClearingProtection.remember(old,new BlockPos(4,20,5));assertTrue(ClearingProtection.protectedIn(migrated,new BlockPos(2,10,3)));assertTrue(ClearingProtection.protectedIn(migrated,new BlockPos(4,20,5)));
    var legacyAll=new NbtCompound();legacyAll.putBoolean("all",true);assertTrue(ClearingProtection.protectedIn(ClearingProtection.remember(legacyAll,new BlockPos(1,1,1)),new BlockPos(9,40,9)));
  }

  @Test void checkedCapacityRoundTripsAndReleasesOnlySettledPhysicalObligations() throws Exception {
    var file=directory.resolve("capacity.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();j.authorize(order,Map.of(9L,"minecraft:diamond_ore"));
    var tool=new NbtCompound();tool.putString("id","minecraft:diamond_pickaxe");String id=j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(9,"minecraft:diamond_ore"),0,tool,address());
    var r=j.get(id);var reward=new NbtCompound();var loot=new NbtList();var diamond=new NbtCompound();diamond.putString("id","minecraft:diamond");loot.add(diamond);reward.put("loot",loot);reward.put("toolAfter",tool.copy());r.put("rewards",reward);r.putString("phase","evaluated");
    var capacity=new NbtList();for(int n=0;n<2;n++){var a=address();a.putInt("slot",n);a.putInt("index",n);capacity.add(a);}r.put("capacity",capacity);j.put(id,r);
    var cold=new ClearingJournal(file,(a,b)->{});assertEquals(2,cold.capacity(0,-1).size());assertEquals(diamond,cold.capacity(0,0).get(0).proof().getCompound("payload"));
    r=cold.get(id);r.putBoolean("harvested",true);r.putString("phase","settling");r.putInt("admitted",1);cold.put(id,r);assertTrue(cold.capacity(0,0).isEmpty());assertEquals(1,cold.capacity(0,1).size());
    r.putBoolean("toolSettled",true);cold.put(id,r);assertTrue(new ClearingJournal(file,(a,b)->{}).capacity(0,-1).isEmpty());
    // Typed protocol state only. Native output protection and cancellation have a server fixture.
  }

  // These typed WAL transitions are not a substitute for actual native harvest receipts.
  private static void settleProtocolFixture(ClearingJournal j,String id)throws Exception {
    var r=j.get(id);r.putString("phase","done");r.putBoolean("harvested",true);r.putBoolean("toolSettled",true);j.put(id,r);j.advance(id);r=j.get(id);r.putBoolean("receiptsRetired",true);j.put(id,r);j.retire(id);
  }
  private static NbtList nativeSegment(long... positions) {
    var result=new NbtList();for(long at:positions){var c=new NbtCompound();c.putLong("pos",at);c.putString("before","minecraft:stone");c.putString("kind","terrain");c.putString("tool","pickaxe");result.add(c);}return result;
  }
  @Test void noncontiguousFrontierProofSurvivesRestartWithoutMovingTheFrozenCursorAcrossAHole()throws Exception {
    var file=directory.resolve("frontier.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();var cells=new LinkedHashMap<Long,String>();cells.put(1L,"minecraft:stone");cells.put(2L,"minecraft:stone");j.authorizeBatch(order,"immutable",0,cells);var tool=new NbtCompound();tool.putString("id","minecraft:diamond_pickaxe");
    settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(2,"minecraft:stone"),0,tool,address()));
    j=new ClearingJournal(file,(a,b)->{});assertEquals(0,j.plan(order).getInt("progress"));assertTrue(j.plan(order).getCompound("completed").getBoolean("2"));
    var cold=j;assertThrows(java.io.IOException.class,()->cold.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(2,"minecraft:stone"),0,tool,address()));
    settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(1,"minecraft:stone"),0,tool,address()));assertEquals(2,j.plan(order).getInt("progress"));assertArrayEquals(new long[]{1,2},j.plan(order).getLongArray("sequence"));
  }
  @Test void partialFrontierBatchesSwitchColdAndRepeatedNoChangeArchivesRemainReadableThroughGc()throws Exception {
    var file=directory.resolve("frontier-pages.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();var cells=new LinkedHashMap<Long,String>();cells.put(1L,"minecraft:stone");cells.put(2L,"minecraft:stone");j.authorizeBatch(order,"immutable",0,cells);j.freezeBatch(order,0,2,nativeSegment(1,2));j.freezeBatch(order,1,2,nativeSegment(3));var tool=new NbtCompound();tool.putString("id","minecraft:diamond_pickaxe");
    settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(2,"minecraft:stone"),0,tool,address()));j.switchBatch(order,1);
    j=new ClearingJournal(file,(a,b)->{});j.switchBatch(order,0);assertTrue(j.plan(order).getCompound("completed").getBoolean("2"));assertEquals(0,j.plan(order).getInt("progress"));
    for(int n=0;n<3;n++){j.switchBatch(order,1);j.switchBatch(order,0);j.maintain(16);j=new ClearingJournal(file,(a,b)->{});assertArrayEquals(new long[]{1,2},j.plan(order).getLongArray("sequence"));assertTrue(j.batchWork(order,0).getCompound("completed").getBoolean("2"));assertArrayEquals(new long[]{3},j.batchWork(order,1).getLongArray("sequence"));assertEquals(2,j.surveyBatch(order,0).size());assertEquals(1,j.surveyBatch(order,1).size());}
    settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(1,"minecraft:stone"),0,tool,address()));j.switchBatch(order,1);assertEquals(1,ClearingJournal.completedBatches(j.plan(order)));settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(3,"minecraft:stone"),0,tool,address()));j.finishOrder(order,"clear");for(int n=0;n<120;n++)j.maintain(16);assertEquals("clear",new ClearingJournal(file,(a,b)->{}).terminal(order).getString("state"));
    assertTrue(CustodyJournal.read(file).getList("garbageOperations",10).isEmpty());assertTrue(CustodyJournal.read(file).getList("garbage",10).isEmpty());
    // Additional actual NBT/page fixtures, still inside this named regression:
    // legacy duplicate queues, genuinely shared compressed byte pages, and fresh
    // readers after failed queue publication or the manifest's final unlink.
    for(String boundary:List.of("rename","cursor-rename","gc-unlink"))for(boolean after:List.of(false,true))retirementRetryFixture(boundary,after);
    legacyFinalUnlinkFixture();
    liveSharedClosureFixture();
  }

  private static Path pageFile(Path journal,String digest){return journal.resolveSibling(journal.getFileName()+".pages").resolve(digest.substring(0,2)).resolve(digest+".nbt");}
  private static NbtCompound legacyRetirement(ClearingPages pages,String digest)throws Exception {
    var job=new NbtCompound();job.putString("manifest",digest);job.putInt("cursor",0);job.putInt("total",pages.operationRefs(digest).size());return job;
  }
  private void retirementRetryFixture(String boundary,boolean after)throws Exception {
    var file=directory.resolve("gc-retry-"+boundary+after+".nbt");new ClearingJournal(file,(a,b)->{});var pages=new ClearingPages(file,(a,b)->{});
    byte[] bytes=new byte[180000];new Random(240).nextBytes(bytes);var payload=new NbtCompound();payload.putByteArray("opaque",bytes);String a=pages.putOperation("shared-fixture",payload);
    bytes[bytes.length-1]^=1;payload.putByteArray("opaque",bytes);String b=pages.putOperation("shared-fixture",payload);
    var first=pages.operationRefs(a);var second=pages.operationRefs(b);var shared=new HashSet<>(first);shared.retainAll(second);assertFalse(shared.isEmpty(),"Actual compressed native byte pages must share a dependency for this regression");assertNotEquals(a,b);
    var raw=CustodyJournal.read(file);var jobs=new NbtList();jobs.add(legacyRetirement(pages,a));jobs.add(legacyRetirement(pages,b));jobs.add(legacyRetirement(pages,a));raw.put("garbageOperations",jobs);CustodyJournal.write(file,raw);
    boolean[] fired={false},cursorRename={false};var fault=new ClearingJournal(file,(name,post)->{
      if(boundary.equals("cursor-rename")&&name.equals("rename")){
        if(!post){var q=CustodyJournal.read(file).getList("garbageOperations",10);cursorRename[0]=!q.isEmpty()&&q.getCompound(0).getString("pending").equals(a);}
        if(post==after&&cursorRename[0]&&!fired[0]){fired[0]=true;throw new java.io.IOException("gc fixture interruption");}return;
      }
      if(!name.equals(boundary)||post!=after||fired[0])return;
      if(name.equals("gc-unlink")){var q=CustodyJournal.read(file).getList("garbageOperations",10);if(q.isEmpty()||!q.getCompound(0).getString("pending").equals(a))return;}
      fired[0]=true;throw new java.io.IOException("gc fixture interruption");
    });
    assertThrows(java.io.IOException.class,()->fault.maintain(100));assertTrue(fired[0],"Declared actual publication/unlink boundary must execute");
    var cold=new ClearingJournal(file,(x,y)->{});
    for(int n=0;n<80;n++){
      var queue=CustodyJournal.read(file).getList("garbageOperations",10);if(queue.isEmpty())break;
      boolean aQueued=false,bQueued=false;var unique=new HashSet<String>();
      for(var item:queue){var job=(NbtCompound)item;if(job.getString("manifest").equals(a))aQueued=true;if(job.getString("manifest").equals(b))bQueued=true;}
      // Legacy duplicates are allowed only until the first migration commit.
      if(queue.getCompound(0).contains("refs",9))for(var item:queue)assertTrue(unique.add(((NbtCompound)item).getString("manifest")),"One durable owner for a repeated content identity");
      if(aQueued&&bQueued)assertEquals(payload,pages.operation(b),"Earlier retirement cannot consume later queued native dependencies");
      cold.maintain(1);cold=new ClearingJournal(file,(x,y)->{});
    }
    assertTrue(CustodyJournal.read(file).getList("garbageOperations",10).isEmpty(),"Cold retries renew GC capacity; no indefinite duplicate lock");
    var all=new HashSet<>(first);all.addAll(second);for(String ref:all)assertFalse(Files.exists(pageFile(file,ref)),"Last queued reference eventually releases every fixture page");
    // These typed NBT fixtures do not prove physical harvest, Minecraft walking,
    // a process restart, or the absent manager failure-directory contents.
  }
  private void legacyFinalUnlinkFixture()throws Exception {
    var file=directory.resolve("legacy-final-unlink.nbt");new ClearingJournal(file,(a,b)->{});var pages=new ClearingPages(file,(a,b)->{});var payload=new NbtCompound();payload.putString("fixture","old final persisted unlink intent");String digest=pages.putOperation("old-gc",payload);var job=legacyRetirement(pages,digest);job.putInt("cursor",job.getInt("total")-1);job.putString("pending",digest);
    for(String ref:pages.operationRefs(digest))pages.forget(ref);var raw=CustodyJournal.read(file);var queue=new NbtList();queue.add(job);raw.put("garbageOperations",queue);CustodyJournal.write(file,raw);
    for(int n=0;n<8;n++)new ClearingJournal(file,(a,b)->{}).maintain(1);
    assertTrue(CustodyJournal.read(file).getList("garbageOperations",10).isEmpty(),"Exact old final-unlink intent retries without rereading a legitimately removed manifest");
    String missing=pages.putOperation("missing-fixture",payload);var damaged=legacyRetirement(pages,missing);pages.forget(missing);raw=CustodyJournal.read(file);queue=new NbtList();queue.add(damaged);raw.put("garbageOperations",queue);CustodyJournal.write(file,raw);
    var cold=new ClearingJournal(file,(a,b)->{});assertThrows(NoSuchFileException.class,()->cold.maintain(1));assertEquals(raw,CustodyJournal.read(file),"An unproven missing manifest is an error; never skip a damaged legacy queue");assertThrows(java.io.IOException.class,()->cold.maintain(1));
  }
  private void liveSharedClosureFixture()throws Exception {
    var file=directory.resolve("gc-live-shared.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();j.authorize(order,Map.of(1L,"minecraft:stone"));var tool=new NbtCompound();tool.putString("id","minecraft:diamond_pickaxe");String id=j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(1,"minecraft:stone"),0,tool,address());
    byte[] bytes=new byte[180000];new Random(24).nextBytes(bytes);var r=j.get(id);r.putByteArray("fixtureOpaque",bytes);j.put(id,r);String prior=CustodyJournal.read(file).getCompound("operations").getCompound(id).getString("page");
    bytes[bytes.length-1]^=1;r.putByteArray("fixtureOpaque",bytes);j.put(id,r);String live=CustodyJournal.read(file).getCompound("operations").getCompound(id).getString("page");var pages=new ClearingPages(file,(a,b)->{});var shared=new HashSet<>(pages.operationRefs(prior));shared.retainAll(pages.operationRefs(live));assertFalse(shared.isEmpty(),"Two actual native record revisions share compressed pages");
    for(int n=0;n<40;n++){j.maintain(1);j=new ClearingJournal(file,(a,b)->{});assertEquals(r,j.get(id),"Every cold GC step retains the whole live operation, not merely matching counts");}
    r.putString("phase","aborted");r.putBoolean("receiptsRetired",true);j.put(id,r);j.retire(id);j.finishOrder(order);
    for(int n=0;n<120;n++)new ClearingJournal(file,(a,b)->{}).maintain(16);
    assertTrue(CustodyJournal.read(file).getList("garbageOperations",10).isEmpty());for(String ref:shared)assertFalse(Files.exists(pageFile(file,ref)),"Shared byte pages release after the final live reference retires");
  }
  @Test void oldMonotonicBatchPrefixMigratesAsCompletedAndNeverReissuesRetiredCells()throws Exception {
    var j=new ClearingJournal(directory.resolve("legacy-prefix.nbt"),(a,b)->{});var order=UUID.randomUUID();j.authorizeBatch(order,"old",0,Map.of(1L,"minecraft:stone"));var survey=new NbtList();survey.add(nativeSegment(1));survey.add(nativeSegment(2));survey.add(nativeSegment(3));j.freezeSurvey(order,survey);var tool=new NbtCompound();tool.putString("id","minecraft:iron_pickaxe");
    settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(1,"minecraft:stone"),0,tool,address()));j.authorizeBatch(order,"old",1,Map.of(2L,"minecraft:stone"));settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(2,"minecraft:stone"),0,tool,address()));j.authorizeBatch(order,"old",2,Map.of(3L,"minecraft:stone"));
    j.switchBatch(order,0);assertEquals(1,j.plan(order).getInt("progress"));assertTrue(j.plan(order).getBoolean("reported"));assertEquals(2,ClearingJournal.completedBatches(j.plan(order)));assertThrows(java.io.IOException.class,()->j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(1,"minecraft:stone"),0,tool,address()));j.switchBatch(order,2);assertEquals(0,j.plan(order).getInt("progress"));
  }
  @Test void treeAttachmentDependencyIsGlobalAcrossColdFrontierBatchSwitches()throws Exception {
    var file=directory.resolve("tree-frontier.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();j.authorizeBatch(order,"tree",0,Map.of(1L,"minecraft:stone"));
    for(int batch=0;batch<2;batch++){var segment=nativeSegment(batch+1);var c=segment.getCompound(0);c.putString("kind","tree");c.putString("tool","axe");c.putLong("tree",917);c.putInt("rank",batch);j.freezeBatch(order,batch,2,segment);}
    var tool=new NbtCompound();tool.putString("id","minecraft:diamond_axe");j.switchBatch(order,1);assertFalse(ClearingJournal.treeReady(j.plan(order),2));var blocked=j;assertThrows(java.io.IOException.class,()->blocked.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(2,"minecraft:stone"),0,tool,address()));
    j.switchBatch(order,0);settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(1,"minecraft:stone"),0,tool,address()));j=new ClearingJournal(file,(a,b)->{});j.switchBatch(order,1);assertTrue(ClearingJournal.treeReady(j.plan(order),2));assertEquals(1,j.plan(order).getCompound("treeProgress").getInt("917"));
  }

  @Test void generationReceiptPreservesLoadTimeChangesAndMalformedBitmapsRemainConservative() {
    var at=new BlockPos(2,12,3);var before=ClearingProtection.remember(null,at);assertFalse(before.getBoolean("generated"));var generated=ClearingProtection.generated(before);assertTrue(generated.getBoolean("generated"));assertTrue(ClearingProtection.protectedIn(generated,at));assertFalse(ClearingProtection.protectedIn(generated,at.east()));
    var malformed=new NbtCompound();malformed.putInt("version",2);malformed.putString("sections","unknown raw data");assertEquals(malformed,ClearingProtection.remember(malformed,at));assertTrue(ClearingProtection.protectedIn(ClearingProtection.generated(malformed),at.east()));
  }

  @Test void overlappingCrewsCannotIssueTheSameFaceBeforeTheOriginalNativeOperationRetires()throws Exception {
    var j=new ClearingJournal(directory.resolve("two-crews.nbt"),(a,b)->{});var a=UUID.randomUUID();var b=UUID.randomUUID();j.authorizeBatch(a,"one",0,Map.of(7L,"minecraft:stone"));j.authorizeBatch(b,"two",0,Map.of(7L,"minecraft:stone"));var tool=new NbtCompound();tool.putString("id","minecraft:diamond_pickaxe");String first=j.issue(a,UUID.randomUUID(),new ClearingJournal.BlockPosData(7,"minecraft:stone"),0,tool,address());
    assertThrows(java.io.IOException.class,()->j.issue(b,UUID.randomUUID(),new ClearingJournal.BlockPosData(7,"minecraft:stone"),0,tool,address()));assertEquals(Set.of(first),j.ids());assertEquals(0,j.plan(b).getInt("progress"));
  }

  @Test void accessEnumerationReadsInactivePartialBatchProofWithoutInventingCompletionFromCurrentCursor()throws Exception {
    var file=directory.resolve("access-batches.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();var first=new LinkedHashMap<Long,String>();first.put(1L,"minecraft:stone");first.put(2L,"minecraft:stone");j.authorizeBatch(order,"same-design",0,first);j.freezeBatch(order,0,2,nativeSegment(1,2));j.freezeBatch(order,1,2,nativeSegment(3));var tool=new NbtCompound();tool.putString("id","minecraft:diamond_pickaxe");
    settleProtocolFixture(j,j.issue(order,UUID.randomUUID(),new ClearingJournal.BlockPosData(2,"minecraft:stone"),0,tool,address()));j.switchBatch(order,1);j=new ClearingJournal(file,(a,b)->{});
    var inactive=j.batchWork(order,0);assertEquals(0,inactive.getInt("progress"));assertTrue(inactive.getCompound("completed").getBoolean("2"));assertFalse(inactive.getCompound("completed").getBoolean("1"));assertEquals(2,j.surveyBatch(order,0).size());assertEquals(0,j.batchWork(order,1).getInt("progress"));assertEquals(1,j.plan(order).getInt("batch"));
  }


  @Test void publicReceiptMustMatchCompleteTypedRetainedProofBeforeSkippingProjection() {
    String id="clearing:17:0";var expected=new NbtCompound();expected.putString("operation","clearing:17");expected.putInt("index",0);var payload=new NbtCompound();payload.putString("id","minecraft:diamond");payload.putInt("count",1);expected.put("payload",payload);
    assertFalse(ClearingRecovery.exactPublicReceipt(null,id,expected));
    assertFalse(ClearingRecovery.exactPublicReceipt(new NbtCompound(),id,expected));
    var all=new NbtCompound();all.put(id,expected.copy());var before=all.copy();
    assertTrue(ClearingRecovery.exactPublicReceipt(all,id,expected));assertEquals(before,all);
    for(String field:java.util.List.of("operation","index","payload","extra")){
      var bad=expected.copy();if(field.equals("index"))bad.putInt(field,1);else bad.putString(field,"foreign");
      var receipts=new NbtCompound();receipts.put(id,bad);var original=receipts.copy();
      assertThrows(IllegalStateException.class,()->ClearingRecovery.exactPublicReceipt(receipts,id,expected));assertEquals(original,receipts);
    }
    var wrongType=new NbtCompound();wrongType.putString(id,"foreign");
    assertThrows(IllegalStateException.class,()->ClearingRecovery.exactPublicReceipt(wrongType,id,expected));
    var source=new NbtCompound();source.putInt("version",1);source.putLong("source",18);source.put("before",new NbtCompound());source.put("loot",new net.minecraft.nbt.NbtList());
    var sourceReceipts=new NbtCompound();sourceReceipts.put("clearing:17",source.copy());var moved=source.copy();moved.putLong("source",19);
    assertThrows(IllegalStateException.class,()->ClearingRecovery.exactPublicReceipt(sourceReceipts,"clearing:17",moved));
  }
}

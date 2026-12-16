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
}

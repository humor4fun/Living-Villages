package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.io.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.*;

class CatalogTest {
  @BeforeAll
  static void bootstrap() {
    SharedConstants.createGameVersion();
    Bootstrap.initialize();
    VillageBlocks.initialize();
  }

  @Test
  void roleCatalogKeepsSpecialIdentitiesOutOfResidentProfessionIds() {
    var roles = NativeCatalog.roleCatalog();
    assertEquals(1, roles.get("version").getAsInt());
    assertEquals(45, roles.getAsJsonArray("roles").size());
    assertEquals(41, NativeCatalog.index().getAsJsonArray("professions").size());
    java.util.Set<String> ids = new java.util.HashSet<>();
    int professions = 0, specials = 0;
    for (JsonElement e : roles.getAsJsonArray("roles")) {
      var role = e.getAsJsonObject();
      String id = role.get("id").getAsString();
      assertTrue(ids.add(id));
      if (role.get("kind").getAsString().equals("profession")) {
        professions++;
        assertTrue(NativeCatalog.mayorAssignable(id));
        assertEquals(professions, role.get("residentVariant").getAsInt());
      } else specials++;
    }
    assertEquals(41, professions);
    assertEquals(4, specials);
    assertTrue(NativeCatalog.mayorAssignable("citizen"));
    for (String id : java.util.List.of("builder", "foreman", "caravan_crew", "unknown"))
      assertFalse(NativeCatalog.mayorAssignable(id));
  }

  @Test
  void allExportedNativeStatesExistAndRoundTrip() throws Exception {
    try (Reader r =
        new InputStreamReader(
            CatalogTest.class.getResourceAsStream("/data/living_villages/catalog/states.json"))) {
      for (JsonElement e : JsonParser.parseReader(r).getAsJsonArray()) {
        var state = NativeCatalog.state(e.getAsString());
        assertEquals(state, NativeCatalog.state(NativeCatalog.encode(state)), e.getAsString());
      }
    }
  }

  @Test
  void furniturePairsKeepTheCorrectNativeDirection() {
    for (JsonObject row : NativeCatalog.layouts()) {
      var t = NativeCatalog.template(row);
      java.util.Map<net.minecraft.util.math.BlockPos, net.minecraft.block.BlockState> cells =
          new java.util.HashMap<>();
      for (JsonElement e : t.getAsJsonArray("blocks")) {
        var c = e.getAsJsonArray();
        String id = t.getAsJsonArray("palette").get(c.get(3).getAsInt()).getAsString();
        if (id.contains("_bed[") || id.contains("_door["))
          cells.put(
              new net.minecraft.util.math.BlockPos(
                  c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt()),
              NativeCatalog.state(id));
      }
      for (var e : cells.entrySet())
        if (e.getValue().getBlock() instanceof net.minecraft.block.BedBlock
            && e.getValue().get(net.minecraft.block.BedBlock.PART)
                == net.minecraft.block.enums.BedPart.FOOT) {
          var head =
              cells.get(e.getKey().offset(e.getValue().get(net.minecraft.block.BedBlock.FACING)));
          assertNotNull(head, row.get("file") + " bed points away from its head " + e.getKey());
          assertEquals(
              net.minecraft.block.enums.BedPart.HEAD, head.get(net.minecraft.block.BedBlock.PART));
        }
    }
  }

  @Test
  void everyLayoutFitsRecoveryBoundsAndHasAPrintedName() {
    assertEquals(273, NativeCatalog.layouts().size());
    for (JsonObject row : NativeCatalog.layouts()) {
      JsonObject t = NativeCatalog.template(row);
      assertTrue(t.getAsJsonArray("blocks").size() <= 90000);
      assertFalse(row.get("name").getAsString().isBlank());
      int w = t.get("width").getAsInt(),
          d = t.get("depth").getAsInt(),
          h = t.get("height").getAsInt();
      for (JsonElement cell : t.getAsJsonArray("blocks")) {
        var b = cell.getAsJsonArray();
        assertTrue(b.get(0).getAsInt() >= 0 && b.get(0).getAsInt() < w);
        assertTrue(b.get(1).getAsInt() >= 0 && b.get(1).getAsInt() < h);
        assertTrue(b.get(2).getAsInt() >= 0 && b.get(2).getAsInt() < d);
        assertTrue(
            b.get(3).getAsInt() >= 0 && b.get(3).getAsInt() < t.getAsJsonArray("palette").size());
      }
    }
  }

  @Test
  void largeConstructionJournalsRoundTripThroughNativeNbt() throws Exception {
    SettlementState state = new SettlementState();
    state.clinicCooldowns.addProperty("patient", 1234L);
    JsonObject town = new JsonObject();
    // A realistic mega-project before-image exceeds NBT's UTF string ceiling.
    String journal = "original-cell,".repeat(20000);
    town.addProperty("journal", journal);
    state.towns.add(town);
    var encoded = state.writeNbt(new net.minecraft.nbt.NbtCompound(), null);
    var bytes = new ByteArrayOutputStream();
    net.minecraft.nbt.NbtIo.write(encoded, new DataOutputStream(bytes));
    var decoded =
        net.minecraft.nbt.NbtIo.readCompound(
            new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())),
            net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes());
    var loaded = SettlementState.read(decoded, null);
    assertEquals(journal, loaded.towns.get(0).getAsJsonObject().get("journal").getAsString());
    assertFalse(encoded.contains("towns"));
    assertEquals(1234L, loaded.clinicCooldowns.get("patient").getAsLong());
    var legacy = new net.minecraft.nbt.NbtCompound();
    legacy.putString("towns", "{\"schema\":1,\"towns\":[],\"placedLogs\":[42]}");
    assertEquals(42, SettlementState.read(legacy, null).placedLogs.get(0).getAsLong());
  }

  @Test
  void refreshmentCommandsHideOldLabelsButKeepOldSaveKeys() {
    assertEquals(
        NativeCatalog.find("tavern", "beer_garden"),
        NativeCatalog.find("juice_house", "juice_garden"));
    assertEquals("refreshment_hall", NativeCatalog.publicLayout("taproom"));
    assertEquals("juice_house", NativeCatalog.publicType("tavern"));
  }
}

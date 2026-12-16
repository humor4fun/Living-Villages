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
  void completedHistoricalCastleBedsKeepTheirFileAndSnapshotPrecedence() {
    var historical = NativeCatalog.index().getAsJsonArray("historicalLayouts").asList().stream()
        .map(JsonElement::getAsJsonObject)
        .filter(row -> row.get("id").getAsString().equals("mega_neuschwanstein"))
        .findFirst().orElseThrow();
    var building = new JsonObject();
    building.addProperty("file", historical.get("file").getAsString());
    var expected = NativeCatalog.template(historical).getAsJsonArray("beds");
    assertTrue(expected.isEmpty(), "Published historical castle payload has no catalog beds");
    assertEquals(expected, SettlementPopulation.beds(building));
    var snapshot = new JsonArray();
    for (int n = 0; n < 128; n++) {
      var bed = new JsonObject();
      bed.addProperty("x", n % 16);
      bed.addProperty("y", 0);
      bed.addProperty("z", n / 16 * 2);
      snapshot.add(bed);
    }
    building.add("beds", snapshot);
    assertSame(snapshot, SettlementPopulation.beds(building));
    assertEquals(128, SettlementPopulation.beds(building).size(),
        "Completed bed metadata overrides the historical catalog for the whole roster");
    assertFalse(SettlementPopulation.beds(building).isEmpty());
    var saved = building.deepCopy();
    SettlementPopulation.beds(building);
    assertEquals(saved, building, "Recovery lookup never rewrites completed metadata");
    building.add("beds", new JsonArray());
    assertTrue(SettlementPopulation.beds(building).isEmpty(),
        "An explicitly saved empty snapshot must not gain catalog beds");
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
  void paversReloadNativeNbtAndLegacyStatesWithTheSameInset() throws Exception {
    var registry = net.minecraft.registry.Registries.BLOCK.getReadOnlyWrapper();
    for (var direction : net.minecraft.util.math.Direction.values()) {
      var state =
          VillageBlocks.LIGHT_PAVER.getDefaultState().with(LightPaverBlock.FACING, direction);
      var bytes = new ByteArrayOutputStream();
      net.minecraft.nbt.NbtIo.write(
          net.minecraft.nbt.NbtHelper.fromBlockState(state), new DataOutputStream(bytes));
      var stored =
          net.minecraft.nbt.NbtIo.readCompound(
              new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())),
              net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes());
      assertEquals(state, net.minecraft.nbt.NbtHelper.toBlockState(registry, stored));
      assertEquals(state, NativeCatalog.state(NativeCatalog.encode(state)));
      assertEquals(15, state.getLuminance());
    }
    var old = new net.minecraft.nbt.NbtCompound();
    old.putString("Name", "living_villages:light_paver");
    assertEquals(
        net.minecraft.util.math.Direction.UP,
        net.minecraft.nbt.NbtHelper.toBlockState(registry, old).get(LightPaverBlock.FACING));
    assertEquals(
        net.minecraft.util.math.Direction.UP,
        NativeCatalog.state("living_villages:light_paver").get(LightPaverBlock.FACING));
    assertEquals(
        NativeCatalog.state("living_villages:light_paver"),
        NativeCatalog.state("living_villages:light_paver[facing=up]"),
        "Historical castle payloads keep the bare default-UP spelling");
    assertEquals(6, VillageBlocks.LIGHT_PAVER.getStateManager().getStates().size());
  }

  @Test
  void paverAssetVariantsRotateTheActualTopInsetInAllSixDirections() throws Exception {
    try (Reader source =
        new InputStreamReader(
            CatalogTest.class.getResourceAsStream(
                "/assets/living_villages/blockstates/light_paver.json"))) {
      var variants = JsonParser.parseReader(source).getAsJsonObject().getAsJsonObject("variants");
      assertEquals(6, variants.size());
      for (var direction : net.minecraft.util.math.Direction.values()) {
        var model = variants.getAsJsonObject("facing=" + direction.getName());
        assertEquals("living_villages:block/light_paver", model.get("model").getAsString());
        double x = -Math.toRadians(model.get("x").getAsDouble());
        double y = -Math.toRadians(model.get("y").getAsDouble());
        assertEquals(direction.getOffsetX(), Math.sin(x) * Math.sin(y), 1e-9);
        assertEquals(direction.getOffsetY(), Math.cos(x), 1e-9);
        assertEquals(direction.getOffsetZ(), Math.sin(x) * Math.cos(y), 1e-9);
      }
    }
    try (Reader source =
        new InputStreamReader(
            CatalogTest.class.getResourceAsStream(
                "/assets/living_villages/models/block/light_paver.json"))) {
      var elements = JsonParser.parseReader(source).getAsJsonObject().getAsJsonArray("elements");
      var inset = elements.get(5).getAsJsonObject();
      assertEquals(JsonParser.parseString("[2,15,2]"), inset.getAsJsonArray("from"));
      assertEquals(JsonParser.parseString("[14,16,14]"), inset.getAsJsonArray("to"));
      assertEquals(
          "#light",
          inset.getAsJsonObject("faces").getAsJsonObject("up").get("texture").getAsString());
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
    town.add("residents", new JsonArray());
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

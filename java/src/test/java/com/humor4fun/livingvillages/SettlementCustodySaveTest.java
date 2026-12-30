package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import org.junit.jupiter.api.Test;

class SettlementCustodySaveTest {
  @org.junit.jupiter.api.BeforeAll
  static void bootstrap() {
    net.minecraft.SharedConstants.createGameVersion();
    net.minecraft.Bootstrap.initialize();
  }

  @Test
  void checkedNativeSettlementSavePreservesOldOrNewCompleteStateAndReportsIoFailure()
      throws Exception {
    var lookup = RegistryWrapper.WrapperLookup.of(java.util.stream.Stream.empty());
    Path directory = Files.createTempDirectory("lv-settlement-commit-");
    Path file = directory.resolve("living_villages.dat");
    var state = new SettlementState();
    state.markDirty();
    state.save(file.toFile(), lookup);
    assertFalse(state.isDirty());
    var before = Files.readAllBytes(file);
    var root = NbtIo.readCompressed(file, NbtSizeTracker.of(64 * 1024 * 1024));
    assertTrue(root.contains("DataVersion", 3));
    assertTrue(root.getCompound("data").contains("townsData", 7));
    state.clinicCooldowns.addProperty("preserved", 17);
    state.markDirty();
    var obstruction = file.resolveSibling("living_villages.dat.pending");
    Files.createDirectory(obstruction);
    assertThrows(java.io.IOException.class, () -> state.saveChecked(file.toFile(), lookup));
    assertDoesNotThrow(
        () -> state.save(file.toFile(), lookup),
        "Ordinary native save/death/tick callbacks pause safely instead of throwing");
    assertTrue(state.isDirty(), "Failed native commit cannot clear dirty state");
    assertArrayEquals(
        before,
        Files.readAllBytes(file),
        "IO failure retains the previous complete native .dat image");
    Files.delete(obstruction);
    state.save(file.toFile(), lookup);
    assertFalse(state.isDirty());
    var restored =
        SettlementState.read(
            NbtIo.readCompressed(file, NbtSizeTracker.of(64 * 1024 * 1024)).getCompound("data"),
            lookup);
    assertEquals(
        17,
        restored.clinicCooldowns.get("preserved").getAsInt(),
        "Native format and unrelated state survive checked replacement");
    Files.delete(file);
    Files.delete(directory);
  }
  @Test
  void detachedCheckedImageNeverPublishesIntoLiveStateBeforeReadback(
      @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
    var lookup = RegistryWrapper.WrapperLookup.of(java.util.stream.Stream.empty());
    var state = new SettlementState();
    state.clinicCooldowns.addProperty("foreign:keep", 19);
    var before = state.writeNbt(new NbtCompound(), lookup);
    var candidate = before.copy(); candidate.putString("foreign:opaque", "retained snapshot");
    var file = directory.resolve("living_villages.dat");
    var saved = SettlementState.writeImageChecked(file,candidate);
    assertEquals(candidate,saved.getCompound("data"));
    assertEquals(saved,NbtIo.readCompressed(file,NbtSizeTracker.ofUnlimitedBytes()));
    assertEquals(before,state.writeNbt(new NbtCompound(),lookup),
        "Checked detached persistence itself cannot expose pending builder value in live state");
    var obstruction=file.resolveSibling("living_villages.dat.pending"); Files.createDirectory(obstruction);
    var next=candidate.copy();next.putString("foreign:opaque","unproved replacement");
    assertThrows(java.io.IOException.class,()->SettlementState.writeImageChecked(file,next));
    assertEquals(saved,NbtIo.readCompressed(file,NbtSizeTracker.ofUnlimitedBytes()));
    assertEquals(before,state.writeNbt(new NbtCompound(),lookup));
  }

  @Test
  void caravanCreditCandidateRetainsExplicitNullsAndForeignStateWithoutMutatingInput()
      throws Exception {
    var root = com.google.gson.JsonParser.parseString(
        "{\"towns\":[{\"id\":\"recipient\",\"pending\":null,\"credit\":{},"
        + "\"foreign\":{\"opaque\":null}}],\"workReports\":{\"saved\":null}}")
        .getAsJsonObject();
    var original = new NbtCompound();
    original.putByteArray("townsData", SettlementJson.encode(root));
    original.putString("foreign:native", "original opaque data");
    var before = original.copy();
    var credit = new com.google.gson.JsonObject(); credit.addProperty("minecraft:diamond", 3);
    var receipts = new com.google.gson.JsonObject(); receipts.addProperty("convoy/unload/credit", "proof");
    var candidate = CaravanEconomy.creditData(original, "recipient", credit, receipts);
    assertEquals(before, original, "Detached credit cannot modify the original settlement image");
    var saved = com.google.gson.JsonParser.parseString(new String(candidate.getByteArray("townsData"),
        java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
    var recipient = saved.getAsJsonArray("towns").get(0).getAsJsonObject();
    assertTrue(recipient.has("pending") && recipient.get("pending").isJsonNull());
    assertEquals(root.getAsJsonArray("towns").get(0).getAsJsonObject().get("foreign"),
        recipient.get("foreign"));
    assertEquals(root.get("workReports"), saved.get("workReports"));
    assertEquals("original opaque data", candidate.getString("foreign:native"));
    assertEquals(credit, recipient.get("credit"));
    assertEquals(receipts, recipient.get("caravanConsumed"));
    assertThrows(java.io.IOException.class,
        () -> CaravanEconomy.creditData(original, "missing-recipient", credit, receipts));
    assertEquals(before, original);
  }

  @Test
  void publicBuildingOriginRejectsMissingNullFractionAndOverflowWithoutDefaults() {
    for (String raw : java.util.List.of("{}", "{\"x\":null,\"y\":0,\"z\":0}",
        "{\"x\":0.5,\"y\":0,\"z\":0}", "{\"x\":2147483648,\"y\":0,\"z\":0}")) {
      var building = com.google.gson.JsonParser.parseString(raw).getAsJsonObject();
      var before = building.deepCopy();
      assertFalse(PublicSpaces.positioned(building));
      assertEquals(before, building);
    }
    assertTrue(PublicSpaces.positioned(com.google.gson.JsonParser.parseString(
        "{\"x\":-12,\"y\":64,\"z\":0}").getAsJsonObject()));
  }

}

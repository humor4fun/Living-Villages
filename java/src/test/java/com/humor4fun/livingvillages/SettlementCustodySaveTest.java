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
}

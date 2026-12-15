package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SettlementControlsTest {
  @Test
  void savedWorkerUuidSurvivesRosterRemovalWithoutRedirectingAnAssignment() {
    JsonObject town = new JsonObject();
    JsonArray residents = new JsonArray();
    String first = UUID.randomUUID().toString(), second = UUID.randomUUID().toString();
    for (String id : new String[] {first, second}) {
      JsonObject r = new JsonObject();
      r.addProperty("uuid", id);
      residents.add(r);
    }
    town.add("residents", residents);
    String command = SettlementControls.residentCommand(second, "assign farmer");
    assertTrue(command.contains(second));
    assertEquals(2, SettlementControls.residentIndex(town, second));
    residents.remove(0);
    assertEquals(1, SettlementControls.residentIndex(town, second));
    assertThrows(
        IllegalArgumentException.class, () -> SettlementControls.residentIndex(town, first));
  }

  @Test
  void savedGeneratorIntentSurvivesNbtWithItsSeedAndRequestIdentity() {
    SettlementState state = new SettlementState();
    JsonObject town = new JsonObject(), job = new JsonObject(), project = new JsonObject();
    town.addProperty("id", UUID.randomUUID().toString());
    job.addProperty("layoutSeed", 4294967295L);
    project.addProperty("id", "cottage");
    project.addProperty("variant", "parlor");
    SeededConstruction.begin(town, job, project, null);
    town.add("job", job);
    state.towns.add(town);
    var loaded =
        SettlementState.read(state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null)
            .towns
            .get(0)
            .getAsJsonObject()
            .getAsJsonObject("job");
    assertEquals(job, loaded);
    assertEquals(4294967295L, loaded.get("layoutSeed").getAsLong());
    assertEquals("generating", loaded.get("phase").getAsString());
    assertEquals(job.get("request"), loaded.get("request"));
  }
}

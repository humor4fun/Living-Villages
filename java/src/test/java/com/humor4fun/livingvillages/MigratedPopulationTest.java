package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MigratedPopulationTest {
  JsonObject migrant() {
    var camp = new JsonObject();
    String team = UUID.randomUUID().toString();
    camp.addProperty("id", team);
    camp.addProperty("foundingToken", team);
    var record = new JsonObject();
    record.addProperty("uuid", UUID.randomUUID().toString());
    var provenance = new JsonObject();
    provenance.addProperty("from", UUID.randomUUID().toString());
    provenance.addProperty("team", team);
    provenance.addProperty("previousBed", 124L);
    record.add("migration", provenance);
    var residents = new JsonArray();
    residents.add(record);
    camp.add("residents", residents);
    return camp;
  }

  @Test
  void actualUnhousedMigrationRetainsUuidTeamAndFormerHomeAcrossNbt() {
    var camp = migrant();
    var state = new SettlementState();
    camp.addProperty("faction", "friendly");
    state.towns.add(camp);
    state.routeReceipts.addProperty("paid", true);
    var packets = new net.minecraft.nbt.NbtCompound();
    packets.putString("unsupportedRaw", "preserve");
    var snapshot = state.writeNbt(new net.minecraft.nbt.NbtCompound(), null);
    snapshot.put("pumpPackets", packets);
    var reloadedRaw = SettlementState.read(snapshot, null);
    assertTrue(reloadedRaw.unsupportedPacketRegistry());
    assertEquals(packets, reloadedRaw.writeNbt(new net.minecraft.nbt.NbtCompound(), null).get("pumpPackets"));
    assertEquals(state.routes, reloadedRaw.routes);
    assertEquals(state.routeReceipts, reloadedRaw.routeReceipts);
    var reloaded =
        SettlementState.read(state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null);
    assertEquals(camp, reloaded.towns.get(0));
    assertFalse(
        reloaded
            .towns
            .get(0)
            .getAsJsonObject()
            .getAsJsonArray("residents")
            .get(0)
            .getAsJsonObject()
            .has("bed"));
  }

  @Test
  void absentBedsAndInvalidProvenanceAreStillRejected() {
    var camp = migrant();
    var record = camp.getAsJsonArray("residents").get(0).getAsJsonObject();
    camp.addProperty("faction", "unknown");
    assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(camp));
    camp.addProperty("faction", "friendly");
    var provenance = record.remove("migration");
    assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(camp));
    record.add("migration", provenance);
    camp.addProperty("foundingToken", UUID.randomUUID().toString());
    assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(camp));
  }

  @Test
  void migrantsCannotCreateDuplicateActiveHomeClaims() {
    var camp = migrant();
    var first = camp.getAsJsonArray("residents").get(0).getAsJsonObject();
    first.addProperty("bed", 88L);
    var second = first.deepCopy();
    second.addProperty("uuid", UUID.randomUUID().toString());
    camp.getAsJsonArray("residents").add(second);
    assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(camp));
    second.addProperty("bed", 89L);
    assertDoesNotThrow(() -> SettlementPopulation.validate(camp));
  }
}

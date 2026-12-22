package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.UUID;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CaravanJournalTest {
  @TempDir Path temporary;

  static NbtCompound initial() {
    var r = new NbtCompound();
    r.putInt("version", 1);
    r.putUuid("id", UUID.randomUUID());
    r.put("operations", new NbtCompound());
    var m = new NbtCompound();
    m.putString("phase", "forming");
    m.putString("owner", "");
    m.putInt("chests", 1);
    m.putInt("cursor", 0);
    m.putLongArray("points", new long[] {0});
    var members = new NbtList();
    for (int i = 0; i < 10; i++) {
      var member = new NbtCompound();
      member.putUuid("uuid", UUID.randomUUID());
      members.add(member);
    }
    m.put("members", members);
    r.put("manifest", m);
    return r;
  }

  @Test
  void actualPrivateFileReloadPreservesUnknownManifestFields() throws Exception {
    var r = initial();
    r.getCompound("manifest").putString("future-opaque", "keep this");
    var file = temporary.resolve("convoy.nbt");
    var j = CaravanJournal.open(file, r);
    assertEquals(r, j.read());
    assertEquals(r, CaravanJournal.open(file, null).read());
    assertEquals(r, FactionCustody.decode(Files.readAllBytes(file)));
  }

  @Test
  void foreignEditFailsClosedWithoutOverwritingTheChangedFile() throws Exception {
    var file = temporary.resolve("convoy.nbt");
    var j = CaravanJournal.open(file, initial());
    var foreign = j.read();
    foreign.putString("foreign", "preserve");
    Files.write(file, FactionCustody.encode(foreign));
    assertThrows(java.io.IOException.class, () -> j.write(j.read()));
    assertEquals(foreign, FactionCustody.decode(Files.readAllBytes(file)));
    assertThrows(java.io.IOException.class, j::read);
  }

  @Test
  void missingAuthorityWithExistingInitializationMarkerCannotMintANewFleet() throws Exception {
    var file = temporary.resolve("convoy.nbt");
    CaravanJournal.open(file, initial());
    Files.delete(file);
    assertThrows(java.io.IOException.class, () -> CaravanJournal.open(file, initial()));
  }

  @Test
  void terminalOwnerIsImmutableAcrossARealFileReload() throws Exception {
    var file = temporary.resolve("convoy.nbt");
    var j = CaravanJournal.open(file, initial());
    var next = j.read();
    next.getCompound("manifest").putString("owner", "delivery");
    j.write(next);
    var reopened = CaravanJournal.open(file, null);
    var other = reopened.read();
    other.getCompound("manifest").putString("owner", "recovery");
    assertThrows(java.io.IOException.class, () -> reopened.write(other));
    assertEquals(
        "delivery",
        FactionCustody.decode(Files.readAllBytes(file)).getCompound("manifest").getString("owner"));
  }

  @Test
  void anOwnedPayloadWithoutActualPhysicalProofIsRejected() throws Exception {
    var r = initial();
    var op = new NbtCompound();
    op.putString("phase", "owned");
    op.put("source", new NbtCompound());
    op.put("destination", new NbtCompound());
    op.put("payload", new NbtCompound());
    r.getCompound("operations").put("load-0", op);
    assertThrows(
        java.io.IOException.class, () -> CaravanJournal.open(temporary.resolve("bad.nbt"), r));
  }
  static NbtCompound produced() {
    var r = initial(); var issue = new NbtCompound(); var m = r.getCompound("manifest");
    issue.putInt("version",1); issue.putUuid("id",r.getUuid("id"));
    issue.putString("funding","merchant");
    issue.putLong("seed",CaravanEconomy.seed(r.getUuid("id").toString()));
    var palette = com.google.gson.JsonParser.parseString("{\"wood\":\"oak\",\"base\":\"minecraft:cobblestone\"}").getAsJsonObject();
    issue.putString("palette",NativeCatalog.JSON.toJson(palette));
    issue.putString("pool",NativeCatalog.JSON.toJson(CaravanEconomy.pool(palette)));
    m.put("issuance",issue); m.putInt("chests",CaravanEconomy.bags(issue.getLong("seed")));
    return r;
  }

  @Test void productionDeclarationCannotChangeAcrossActualFileReload() throws Exception {
    var file = temporary.resolve("production.nbt"); var original = produced();
    var j = CaravanJournal.open(file,original);
    var reopened = CaravanJournal.open(file,null); var changed = reopened.read();
    changed.getCompound("manifest").getCompound("issuance").putString("unknown-funding","replace");
    assertThrows(java.io.IOException.class,()->reopened.write(changed));
    assertEquals(original,FactionCustody.decode(Files.readAllBytes(file)));
    assertEquals(original,j.read());
  }

  @Test void supportCannotIssueWithoutOriginalBankReservationProof() throws Exception {
    var r=produced(); var issue=r.getCompound("manifest").getCompound("issuance");
    issue.putString("funding","support"); issue.putInt("allowance",6000);
    assertThrows(java.io.IOException.class,()->CaravanJournal.open(temporary.resolve("unfunded.nbt"),r));
    assertFalse(Files.exists(temporary.resolve("unfunded.nbt")));
  }

}

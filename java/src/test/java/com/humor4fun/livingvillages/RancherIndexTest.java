package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RancherIndexTest {
  @TempDir Path directory;
  @Test void checkedPointersSurviveReopenAndCannotReassignAnimalsOrReplaceCart() throws Exception {
    var file=directory.resolve("index.nbt");var first=new RancherIndex(file);String owner=UUID.randomUUID().toString();String animal=UUID.randomUUID().toString();var cart=UUID.randomUUID();
    first.register(owner,cart,42,List.of(animal));var reopened=new RancherIndex(file);
    assertEquals(cart,reopened.get(owner).getUuid("cart"));assertTrue(reopened.get(owner).getCompound("animals").contains(animal));
    assertThrows(IllegalArgumentException.class,()->reopened.register(owner,UUID.randomUUID(),42,List.of(animal)));
    assertThrows(IllegalArgumentException.class,()->reopened.register(UUID.randomUUID().toString(),UUID.randomUUID(),99,List.of(animal)));
    assertEquals(cart,new RancherIndex(file).get(owner).getUuid("cart"));
  }
  @Test void missingIndexOrInitializationMarkerIsNotAnEmptyReplacement() throws Exception {
    var file=directory.resolve("index.nbt");new RancherIndex(file);Files.delete(file);assertThrows(IOException.class,()->new RancherIndex(file));
    var second=directory.resolve("other.nbt");new RancherIndex(second);Files.delete(second.resolveSibling("other.nbt.initialized"));assertThrows(IOException.class,()->new RancherIndex(second));
  }
  @Test void childRegistrationOnlyFollowsAnExistingStaffPointer() throws Exception {
    var index=new RancherIndex(directory.resolve("index.nbt"));String owner=UUID.randomUUID().toString();var child=UUID.randomUUID();
    assertThrows(IllegalArgumentException.class,()->index.child(owner,child));index.register(owner,UUID.randomUUID(),42,List.of(UUID.randomUUID().toString()));index.child(owner,child);
    assertTrue(new RancherIndex(directory.resolve("index.nbt")).get(owner).getCompound("animals").contains(child.toString()));
    var malformed=new NbtCompound();malformed.putInt("version",1);assertThrows(IOException.class,()->RancherIndex.validate(malformed));
  }
  @Test void checkedHoldAndStaffDeathSurviveReopenBeforeEntityLoad() throws Exception {
    var file=directory.resolve("hold.nbt");var index=new RancherIndex(file);String staff=UUID.randomUUID().toString();var cart=UUID.randomUUID();var custody=UUID.randomUUID();var animal=UUID.randomUUID();var site=new net.minecraft.util.math.BlockPos(35,70,49);
    index.register(staff,cart,site.asLong(),List.of(animal.toString()));index.bindCarrier(staff,cart,custody);index.hold(staff,custody,true);index.staffDied(staff,custody);
    var reloaded=new RancherIndex(file);assertTrue(reloaded.held(site));assertEquals(custody,reloaded.owner(animal));assertTrue(reloaded.get(staff).getBoolean("staffDead"));assertTrue(reloaded.cartClaimed(cart));
    reloaded.hold(staff,custody,false);assertFalse(new RancherIndex(file).held(site));
  }
  @Test void settledRetirementAndReauthorizationKeepOldGenerationTombstone() throws Exception {
    var file=directory.resolve("lifecycle.nbt");var index=new RancherIndex(file);String staff=UUID.randomUUID().toString();var cart=UUID.randomUUID();var custody=UUID.randomUUID();var animal=UUID.randomUUID();
    index.register(staff,cart,42,List.of(animal.toString()));index.bindCarrier(staff,cart,custody);index.retire(staff,custody,9);
    assertNull(index.owner(animal));assertTrue(index.get(staff).isEmpty());assertFalse(index.cartClaimed(cart));
    index.register(staff,cart,42,List.of(animal.toString()));var next=UUID.randomUUID();index.bindCarrier(staff,cart,next);
    var reloaded=new RancherIndex(file);assertTrue(reloaded.retiredBinding(staff,custody));assertEquals(next,reloaded.owner(animal));
    assertThrows(IllegalArgumentException.class,()->reloaded.hold(staff,custody,false));
  }
  @Test void staffTransferRetainsCargoIdentityAndNativeDeathCannotReauthorize() throws Exception {
    var file=directory.resolve("transfer.nbt");var index=new RancherIndex(file);String first=UUID.randomUUID().toString(),second=UUID.randomUUID().toString();var cart=UUID.randomUUID();var custody=UUID.randomUUID();var animal=UUID.randomUUID();
    index.register(first,cart,42,List.of(animal.toString()));index.bindCarrier(first,cart,custody);index.staffDied(first,custody);index.reassign(first,second,custody);index.reassign(first,second,custody);
    assertTrue(index.get(first).isEmpty());assertEquals(custody,index.owner(animal));assertEquals(second,index.staffOwner(custody));assertFalse(index.get(second).getBoolean("staffDead"));assertTrue(index.get(second).getBoolean("hold"));
    var proof=new NbtCompound();proof.putUuid("custody",custody);proof.putUuid("animal",animal);proof.putString("nativeEvidence","AFTER_DEATH");index.dead(second,custody,animal,proof);index.retire(second,custody,10);
    var reloaded=new RancherIndex(file);assertTrue(reloaded.knownDead(animal));assertEquals(proof,reloaded.deathsFor(custody).getCompound(animal.toString()));
    assertThrows(IllegalArgumentException.class,()->reloaded.register(second,cart,42,List.of(animal.toString())));
  }
  @Test void legacyVersionOneIndexIsReadableAndExplicitMutationAddsNewState() throws Exception {
    var file=directory.resolve("legacy.nbt");new RancherIndex(file);var root=CustodyJournal.read(file);root.putInt("version",1);root.remove("history");root.remove("deaths");CustodyJournal.write(file,root);
    var old=new RancherIndex(file);assertTrue(old.entries().isEmpty());old.register(UUID.randomUUID().toString(),UUID.randomUUID(),42,List.of(UUID.randomUUID().toString()));
    assertEquals(2,CustodyJournal.read(file).getInt("version"));assertTrue(CustodyJournal.read(file).contains("history",10));
  }

  @Test void rejectedDeadIdentityLeavesTheSameHealthyIndexAndNativeFileUsable() throws Exception {
    var file=directory.resolve("healthy-death.nbt");var index=new RancherIndex(file);String staff=UUID.randomUUID().toString();var cart=UUID.randomUUID();var custody=UUID.randomUUID();var dead=UUID.randomUUID();
    index.register(staff,cart,42,List.of(dead.toString()));index.bindCarrier(staff,cart,custody);
    var proof=new NbtCompound();proof.putUuid("custody",custody);proof.putUuid("animal",dead);proof.putString("nativeEvidence","AFTER_DEATH");index.dead(staff,custody,dead,proof);index.retire(staff,custody,7);
    var before=Files.readAllBytes(file);assertThrows(IllegalArgumentException.class,()->index.register(staff,cart,42,List.of(dead.toString())));
    assertArrayEquals(before,Files.readAllBytes(file));assertTrue(index.knownDead(dead));assertTrue(index.retiredBinding(staff,custody));
    String another=UUID.randomUUID().toString();var live=UUID.randomUUID();var otherCart=UUID.randomUUID();index.register(another,otherCart,88,List.of(live.toString()));
    var fresh=new RancherIndex(file);assertEquals(otherCart,fresh.get(another).getUuid("cart"));assertTrue(fresh.knownDead(dead));assertTrue(fresh.retiredBinding(staff,custody));
  }
  @Test void rejectedDuplicateAnimalCannotPoisonOtherLiveHerdRegistration() throws Exception {
    var file=directory.resolve("healthy-conflict.nbt");var index=new RancherIndex(file);String first=UUID.randomUUID().toString(),second=UUID.randomUUID().toString();var animal=UUID.randomUUID();var firstCart=UUID.randomUUID();
    index.register(first,firstCart,42,List.of(animal.toString()));var before=Files.readAllBytes(file);
    assertThrows(IllegalArgumentException.class,()->index.register(second,UUID.randomUUID(),88,List.of(animal.toString())));assertArrayEquals(before,Files.readAllBytes(file));
    index.register(second,UUID.randomUUID(),88,List.of(UUID.randomUUID().toString()));assertEquals(firstCart,index.get(first).getUuid("cart"));assertEquals(2,new RancherIndex(file).entries().size());
  }
  @Test void genuineDurableIoFailureStillRequiresExplicitIndexReopenAfterRepair() throws Exception {
    var file=directory.resolve("io-fault.nbt");var index=new RancherIndex(file);String original=UUID.randomUUID().toString();var cart=UUID.randomUUID();index.register(original,cart,42,List.of(UUID.randomUUID().toString()));
    var backup=directory.resolve("io-fault-backup.nbt");Files.move(file,backup);Files.createDirectory(file);
    try{assertThrows(IllegalArgumentException.class,()->index.register(UUID.randomUUID().toString(),UUID.randomUUID(),88,List.of(UUID.randomUUID().toString())));}
    finally{Files.delete(file);Files.move(backup,file);}
    assertThrows(IllegalArgumentException.class,()->index.register(UUID.randomUUID().toString(),UUID.randomUUID(),88,List.of(UUID.randomUUID().toString())));
    var reopened=new RancherIndex(file);assertEquals(cart,reopened.get(original).getUuid("cart"));assertEquals(1,reopened.entries().size());
  }

}

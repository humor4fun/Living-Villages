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
}

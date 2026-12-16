package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class NativeHostileSitesTest {
  @Test void membershipCountsSavedIdentitiesIncludingUnloadedWorkersAndDeduplicatesForeman() {
    var t = JsonParser.parseString("""
      {"builder":"foreman","founders":["founder"],"residents":[
       {"uuid":"settler"},{"uuid":"worker"},{"uuid":"foreman"}]}
      """).getAsJsonObject();
    assertEquals(Set.of("foreman", "founder", "settler", "worker"), NativeHostileSites.members(t));
  }
  @Test void persistedSiteTombstonesRejectUnknownPhasesAndDuplicateIdentities() {
    var t = JsonParser.parseString("""
      {"faction":"pillager","hostileSites":{"version":1,"sites":[
       {"id":"camp","pos":0,"phase":"destroyed"}]}}
      """).getAsJsonObject();
    NativeHostileSites.validate(t);
    NativeHostileSites.sites(t).add(NativeHostileSites.sites(t).get(0).deepCopy());
    assertThrows(IllegalArgumentException.class, () -> NativeHostileSites.validate(t));
  }
}

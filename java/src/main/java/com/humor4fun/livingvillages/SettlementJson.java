package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;

/** Durable settlement graphs distinguish an explicit null from an absent key. */
final class SettlementJson {
  // Keep this save-specific policy separate from catalog/generator serialization.
  private static final Gson SAVE_JSON = new GsonBuilder().serializeNulls().create();

  static byte[] encode(JsonObject root) {
    return SAVE_JSON.toJson(root).getBytes(StandardCharsets.UTF_8);
  }

  private SettlementJson() {}
}

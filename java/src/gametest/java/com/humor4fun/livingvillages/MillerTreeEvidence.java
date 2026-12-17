package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Test evidence only: inspect live Gson nodes without using the settlement serializer. */
final class MillerTreeEvidence {
  private MillerTreeEvidence() {}

  static String quote(String text) {
    var out = new StringBuilder("\"");
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '"' || c == '\\') out.append('\\').append(c);
      else if (c < 32 || Character.isSurrogate(c))
        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
      else out.append(c);
    }
    return out.append('"').toString();
  }

  private static String path(String parent, String key) {
    return parent + "/" + key.replace("~", "~0").replace("/", "~1");
  }

  static String describe(JsonElement node) {
    if (node == null) return "MISSING";
    if (node.isJsonNull()) return "JSON_NULL";
    if (node.isJsonObject())
      return "OBJECT keys=" + keys(node.getAsJsonObject());
    if (node.isJsonArray()) return "ARRAY length=" + node.getAsJsonArray().size();
    var p = node.getAsJsonPrimitive();
    if (p.isNumber())
      return "NUMBER class=" + p.getAsNumber().getClass().getName()
          + " text=" + quote(p.getAsNumber().toString());
    return (p.isBoolean() ? "BOOLEAN" : "STRING") + " text=" + quote(p.getAsString());
  }

  private static String keys(JsonObject object) {
    var keys = new ArrayList<String>();
    for (String key : object.keySet()) keys.add(quote(key));
    return "[" + String.join(",", keys) + "]";
  }

  static String tree(JsonElement node) {
    var out = new StringBuilder();
    tree(out, "$", node);
    return out.toString();
  }

  private static void tree(StringBuilder out, String at, JsonElement node) {
    out.append(quote(at)).append('\t').append(describe(node)).append('\n');
    if (node != null && node.isJsonObject()) {
      for (var entry : node.getAsJsonObject().entrySet())
        tree(out, path(at, entry.getKey()), entry.getValue());
    } else if (node != null && node.isJsonArray()) {
      var array = node.getAsJsonArray();
      for (int i = 0; i < array.size(); i++) tree(out, at + "/" + i, array.get(i));
    }
  }

  // Report ALL typed differences, including representation differences that Gson
  // equals may accept. Each row also states equals, so those cannot be mistaken
  // for a demonstrated structural failure. Object traversal is deterministic.
  static String differences(JsonElement expected, JsonElement actual) {
    var out = new StringBuilder();
    differences(out, "$", expected, actual);
    return out.length() == 0 ? "NO_TYPED_DIFFERENCES\n" : out.toString();
  }

  private static void differences(
      StringBuilder out, String at, JsonElement expected, JsonElement actual) {
    String left = describe(expected), right = describe(actual);
    if (!left.equals(right))
      out.append(quote(at)).append(" equals=").append(Objects.equals(expected, actual))
          .append(" expected=").append(left).append(" actual=").append(right).append('\n');
    if (expected != null && actual != null
        && expected.isJsonObject() && actual.isJsonObject()) {
      var a = expected.getAsJsonObject();
      var b = actual.getAsJsonObject();
      var keys = new TreeSet<String>(a.keySet());
      keys.addAll(b.keySet());
      for (String key : keys) differences(out, path(at, key), a.get(key), b.get(key));
    } else if (expected != null && actual != null
        && expected.isJsonArray() && actual.isJsonArray()) {
      var a = expected.getAsJsonArray();
      var b = actual.getAsJsonArray();
      for (int i = 0; i < Math.max(a.size(), b.size()); i++)
        differences(out, at + "/" + i,
            i < a.size() ? a.get(i) : null, i < b.size() ? b.get(i) : null);
    }
  }
}

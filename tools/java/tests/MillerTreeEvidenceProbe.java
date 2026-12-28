package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.file.*;

/** Bounded offline tests for test-only evidence rendering; no Minecraft classes or engine. */
public final class MillerTreeEvidenceProbe {
  private static int checks;

  private static void require(boolean condition, String message) {
    checks++;
    if (!condition) throw new AssertionError(message);
  }

  public static void main(String[] args) throws Exception {
    var expected = new JsonObject();
    expected.add("explicitNull", JsonNull.INSTANCE);
    expected.addProperty("large", 9007199254740993L);
    expected.addProperty("negative", -3893235219136938040L);
    expected.addProperty("label", "\"\\\n\t\u0000\ud83c\udf3e");
    var array = new JsonArray();
    array.add("first");array.add("second");array.add(JsonNull.INSTANCE);
    expected.add("a/b~c", array);
    String tree = MillerTreeEvidence.tree(expected);
    require(tree.contains("\"$/explicitNull\"\tJSON_NULL\n"), "Explicit null must remain in raw tree");
    require(tree.contains("NUMBER class=java.lang.Long text=\"9007199254740993\""), "No floating conversion of large integer");
    require(tree.contains("text=\"-3893235219136938040\""), "Packed native address must remain exact");
    require(tree.contains("$/a~1b~0c/2"), "Pointer escaping and array index retained");
    require(tree.contains("\\u000a\\u0009\\u0000\\ud83c\\udf3e"), "Controls/surrogates escaped losslessly");
    require(MillerTreeEvidence.differences(expected, expected.deepCopy()).equals("NO_TYPED_DIFFERENCES\n"), "Deep copy stays exact");
    var frozen = expected.deepCopy();
    var changed = expected.deepCopy();changed.remove("explicitNull");
    String missing = MillerTreeEvidence.differences(expected, changed);
    require(missing.contains("\"$/explicitNull\" equals=false expected=JSON_NULL actual=MISSING"), "Missing key differs from JsonNull");
    require(missing.contains("OBJECT keys="), "Complete object-key lists identify missing key");
    changed = expected.deepCopy();changed.getAsJsonArray("a/b~c").set(0, new JsonPrimitive("second"));
    changed.getAsJsonArray("a/b~c").set(1, new JsonPrimitive("first"));
    String order = MillerTreeEvidence.differences(expected, changed);
    require(order.indexOf("$/a~1b~0c/0") < order.indexOf("$/a~1b~0c/1"), "All changed array positions reported deterministically");
    require(order.contains("expected=STRING text=\"first\" actual=STRING text=\"second\""), "Array values preserved");
    changed.getAsJsonArray("a/b~c").remove(2);
    require(MillerTreeEvidence.differences(expected, changed).contains("expected=JSON_NULL actual=MISSING"), "Short arrays report missing tail");
    require(MillerTreeEvidence.describe(new JsonPrimitive(true)).startsWith("BOOLEAN"), "Boolean type");
    require(MillerTreeEvidence.describe(new JsonPrimitive("true")).startsWith("STRING"), "String type");
    require(MillerTreeEvidence.differences(new JsonPrimitive(true), new JsonPrimitive("true")).contains("equals=false"), "Scalar type change cannot be hidden");
    var integer = new JsonPrimitive(1L);
    var parsed = JsonParser.parseString("1");
    require(integer.equals(parsed), "Control: Gson accepts equivalent numeric values");
    String numeric = MillerTreeEvidence.differences(integer, parsed);
    require(numeric.contains("equals=true") && numeric.contains("java.lang.Long") && numeric.contains("LazilyParsedNumber"), "Representational difference is labeled as equality, not a structural failure");
    require(MillerTreeEvidence.describe(JsonParser.parseString("1.00e+3")).contains("text=\"1.00e+3\""), "Original parsed number text retained");
    var left = JsonParser.parseString("{\"b\":2,\"a\":1}");
    var right = JsonParser.parseString("{\"a\":1,\"b\":2}");
    require(left.equals(right), "Object order control");
    require(MillerTreeEvidence.differences(left, right).contains("equals=true"), "Object order diagnostic does not redefine equality");
    require(tree.equals(MillerTreeEvidence.tree(frozen)), "Diagnostics never mutate expected image");
    require(expected.equals(frozen), "All fixture data survives diagnostic inspection");
    System.out.println("PASS " + checks + " offline Gson evidence checks; no native NBT or Minecraft execution.");
    if (args.length == 2) {
      var actualSaved = JsonParser.parseString(Files.readString(Path.of(args[0])));
      Files.writeString(Path.of(args[1]), MillerTreeEvidence.tree(actualSaved));
      System.out.println("Rendered supplied saved JSON only; missing expected/live input prevents a cause diagnosis.");
    }
  }
}

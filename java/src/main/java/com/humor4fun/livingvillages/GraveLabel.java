package com.humor4fun.livingvillages;

/** Presentation only; persisted owners and native inventory journals are never rewritten. */
public final class GraveLabel {
  public static String[] lines(String name) {
    String plain =
        (name == null ? "" : name)
            .replaceAll("§[\\s\\S]?", "")
            .replaceAll("[\\p{Cc}\\u200b-\\u200f\\u202a-\\u202e\\u2060-\\u206f\\ufeff]", "")
            .replaceAll("(?U)\\s+", " ")
            .trim();
    if (plain.isEmpty()) plain = "Player";
    int[] points = plain.codePoints().toArray();
    String bounded = points.length > 16 ? new String(points, 0, 15) + "…" : plain;
    int count = bounded.codePointCount(0, bounded.length());
    if (count <= 8) return new String[] {bounded};
    int split = bounded.offsetByCodePoints(0, 8);
    return new String[] {bounded.substring(0, split), bounded.substring(split)};
  }

  private GraveLabel() {}
}

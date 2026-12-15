package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class GraveLabelTest {
  @Test
  void plainBoundedLinesPreserveUnicodeAndDiscardFormatting() {
    assertArrayEquals(new String[] {"Alex"}, GraveLabel.lines("§aAlex§r"));
    assertArrayEquals(new String[] {"12345678", "90123456"}, GraveLabel.lines("1234567890123456"));
    assertArrayEquals(new String[] {"12345678", "9012345…"}, GraveLabel.lines("12345678901234567"));
    assertArrayEquals(new String[] {"Player"}, GraveLabel.lines("§k\n\u202e\u0000"));
    assertArrayEquals(
        new String[] {"😀".repeat(8), "😀".repeat(7) + "…"}, GraveLabel.lines("😀".repeat(17)));
    assertArrayEquals(new String[] {"Player"}, GraveLabel.lines(null));
  }
}

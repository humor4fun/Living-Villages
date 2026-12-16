package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Draft read-only player controls. No native debit or public fluid is admitted here. */
final class MoatControls {
  static MoatClaims.Claim fromBuilding(JsonObject b) {
    if (!b.has("moatBasin")) return null; // Never regenerate/guess a historic seeded layout.
    var basin = b.getAsJsonObject("moatBasin");
    if (exactInt(basin.get("version")) != MoatClaims.VERSION
        || !basin.get("migration").getAsString().equals("legacy-uncredited"))
      throw new IllegalArgumentException("Unsupported saved moat claim; preserve metadata");
    var cells = new ArrayList<BlockPos>();
    var origin = new BlockPos(b.get("x").getAsInt(), b.get("y").getAsInt(), b.get("z").getAsInt());
    for (var e : basin.getAsJsonArray("cells")) {
      var p = e.getAsJsonArray();
      if (p.size() != 3) throw new IllegalArgumentException("Unsupported saved moat cell");
      cells.add(origin.add(exactInt(p.get(0)), exactInt(p.get(1)), exactInt(p.get(2))));
    }
    if (exactInt(basin.get("fillableCount")) != cells.size())
      throw new IllegalArgumentException("Saved moat fillable-cell count mismatch");
    if (cells.isEmpty()) return null;
    return new MoatClaims.Claim("moat:" + origin.getX() + ":" + origin.getY() + ":" + origin.getZ(),
        origin, cells, "legacy-uncredited", 0);
  }

  private static int exactInt(JsonElement e) {
    try {
      if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber())
        throw new ArithmeticException();
      return e.getAsBigDecimal().intValueExact();
    } catch (ArithmeticException | NumberFormatException ex) {
      throw new IllegalArgumentException("Invalid saved moat coordinate/version/count", ex);
    }
  }

  static void show(ServerPlayerEntity player, JsonObject town) {
    NativeFactions.requireFriendly(town);
    int shown = 0;
    for (var e : town.getAsJsonArray("completed")) {
      var b = e.getAsJsonObject();
      var claim = fromBuilding(b);
      if (claim == null) continue;
      shown++;
      var problems = MoatClaims.inspectLegacy(player.getServerWorld(), claim);
      player.sendMessage(Text.literal(b.get("name").getAsString() + " · " + claim.cells().size()
          + " fillable cells · dry free · water 2 filled buckets · lava "
          + MoatClaims.cost(MoatClaims.Mode.LAVA, claim.cells().size()) + " filled buckets"
          + " · " + problems.size() + " blocked/uncredited/unloaded cells"), false);
      problems.stream().limit(6).forEach(p -> player.sendMessage(Text.literal(
          p.at().toShortString() + ": " + switch (p.problem()) {
            case UNLOADED -> "Load this basin chunk";
            case FOREIGN_FLUID -> "Remove uncredited/player fluid yourself before management";
            case BLOCKED -> "Clear this obstruction yourself; player blocks are preserved";
          }), false));
    }
    if (shown == 0) player.sendMessage(Text.literal(
        "No exact saved moat claim is available. Historic Java basin migration is pending; layouts are preserved."), false);
    player.sendMessage(Text.literal("Moat cost preview only. Paid fill/refund controls await checked native custody and fluid ownership recovery. Legacy automatic fills have no paid refund credit."), false);
  }
  private MoatControls() {}
}

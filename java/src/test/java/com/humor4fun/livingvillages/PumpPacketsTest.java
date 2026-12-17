package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import org.junit.jupiter.api.*;

class PumpPacketsTest {
  @BeforeAll
  static void bootstrap() {
    SharedConstants.createGameVersion();
    Bootstrap.initialize();
  }

  @Test
  void presentationExpiresAndReloadNeverReplaysSavedStroke() {
    for (int pulse : new int[] {1, 2}) {
      assertEquals(pulse, MachineBlockEntity.pumpPose(109, 110, pulse, false));
      assertEquals(3, MachineBlockEntity.pumpPose(110, 110, pulse, false));
      assertEquals(0, MachineBlockEntity.pumpPose(110, 110, pulse, true));
      assertEquals(3, MachineBlockEntity.pumpPose(1, 0, pulse, false));
    }
  }

  @Test
  void admissionChecksAllCompatibleSlotsBeforeEmptyAndHonorsActualMaximum() {
    var item = new ItemStack(Items.GOLD_INGOT);
    item.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Parcel"));
    item.set(DataComponentTypes.MAX_STACK_SIZE, 16);
    var data = new NbtCompound();
    data.putString("opaque", "value");
    item.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(data));
    var output = new SimpleInventory(9);
    output.setStack(7, item.copyWithCount(15));
    var incompatible = item.copy();
    var other = new NbtCompound();
    other.putString("opaque", "other");
    incompatible.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(other));
    output.setStack(2, incompatible.copyWithCount(4));
    assertEquals(7, PumpPackets.admission(output, item));
    assertEquals(15, output.getStack(7).getCount());
    output.setStack(7, item.copyWithCount(16));
    assertEquals(0, PumpPackets.admission(output, item));
    for (int n = 0; n < output.size(); n++) output.setStack(n, item.copyWithCount(16));
    assertEquals(-1, PumpPackets.admission(output, item));
  }

  @Test
  void damagedNativeEquipmentDoesNotMergeIntoAnotherVariant() {
    var item = new ItemStack(Items.DIAMOND_PICKAXE);
    item.setDamage(31);
    item.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Family tool"));
    var output = new SimpleInventory(2);
    var other = item.copy();
    other.setDamage(32);
    output.setStack(0, other);
    assertEquals(1, PumpPackets.admission(output, item));
    output.setStack(1, item.copy());
    assertEquals(-1, PumpPackets.admission(output, item));
    assertEquals(31, item.getDamage());
    assertEquals(32, output.getStack(0).getDamage());
  }

  @Test
  void malformedRegistryTypesAreNotCoercedAndUnknownPayloadRoundTrips() {
    var r = new NbtCompound();
    r.putInt("version", 1);
    r.putLong("controller", 0);
    r.putLong("location", 0);
    r.putUuid("carrier", java.util.UUID.randomUUID());
    r.putString("direction", "east");
    r.putString("intent", "arrival");
    assertSame(r, PumpPackets.requireRecord(r));
    var malformed = r.copy();
    malformed.putDouble("controller", .5);
    var before = malformed.copy();
    assertThrows(IllegalStateException.class, () -> PumpPackets.requireRecord(malformed));
    assertEquals(before, malformed);
    var raw = new NbtCompound();
    raw.putString("pumpPackets", "future registry metadata");
    var state = SettlementState.read(raw, null);
    assertTrue(state.unsupportedPacketRegistry());
    var written = state.writeNbt(new NbtCompound(), null);
    assertEquals(raw.get("pumpPackets"), written.get("pumpPackets"));
  }
  @Test
  void tierAndFractionalDistanceValidateWithoutRewritingLegacyOrUnknownFields() {
    var r=new NbtCompound();r.putInt("version",2);r.putLong("controller",0);r.putLong("location",0);
    r.putLong("source",net.minecraft.util.math.BlockPos.ORIGIN.west().asLong());
    r.putLong("destination",net.minecraft.util.math.BlockPos.ORIGIN.east(2).asLong());
    r.putUuid("carrier",java.util.UUID.randomUUID());r.putUuid("packet",java.util.UUID.randomUUID());
    r.putString("direction","east");r.putString("intent","");r.putString("phase","transit");r.putString("status","waiting");r.putInt("progress",0);
    var payload=new NbtCompound();var items=new net.minecraft.nbt.NbtList();items.add(new NbtCompound());payload.put("Items",items);r.put("payload",payload);
    r.putString("foreign","retain exact unknown metadata");
    assertSame(r,PumpPackets.requireRecord(r)); // Legacy fields are optional and default at hydration.
    r.putInt("pumpTier",8);r.putInt("distanceUnits",15);assertSame(r,PumpPackets.requireRecord(r));
    for(String field:new String[]{"pumpTier","distanceUnits"}) {
      var bad=r.copy();bad.putString(field,"future");var before=bad.copy();
      assertThrows(IllegalStateException.class,()->PumpPackets.requireRecord(bad));assertEquals(before,bad);
    }
    var badTier=r.copy();badTier.putInt("pumpTier",9);assertThrows(IllegalStateException.class,()->PumpPackets.requireRecord(badTier));
    var invalid=r.copy();invalid.putInt("distanceUnits",21);assertThrows(IllegalStateException.class,()->PumpPackets.requireRecord(invalid));
    assertEquals("retain exact unknown metadata",r.getString("foreign"));
  }

}

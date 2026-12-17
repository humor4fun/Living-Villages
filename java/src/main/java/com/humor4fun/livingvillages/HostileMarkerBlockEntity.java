package com.humor4fun.livingvillages;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;

public final class HostileMarkerBlockEntity extends BlockEntity {
  public String key = "", dimension = "", generation = "", owner = "", inscription = "";
  public boolean shown;
  public HostileMarkerBlockEntity(BlockPos pos, BlockState state) { super(VillageBlocks.HOSTILE_MARKER_ENTITY, pos, state); }
  void identity(String token, String dim, String player, String text) {
    key = token; generation = token; dimension = dim; owner = player; inscription = text; markDirty();
  }
  @Override protected void writeNbt(NbtCompound n, RegistryWrapper.WrapperLookup lookup) {
    super.writeNbt(n, lookup); n.putString("key",key);n.putString("dimension",dimension);n.putString("generation",generation);
    n.putString("owner",owner);n.putString("inscription",inscription);n.putBoolean("shown",shown);
  }
  @Override protected void readNbt(NbtCompound n, RegistryWrapper.WrapperLookup lookup) {
    super.readNbt(n, lookup);key=n.getString("key");dimension=n.getString("dimension");generation=n.getString("generation");
    owner=n.getString("owner");inscription=n.getString("inscription");shown=n.getBoolean("shown");
  }
  @Override public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup lookup) {
    var n=new NbtCompound();n.putString("inscription",inscription);n.putBoolean("shown",shown);return n;
  }
  @Override public BlockEntityUpdateS2CPacket toUpdatePacket() { return BlockEntityUpdateS2CPacket.create(this); }
}

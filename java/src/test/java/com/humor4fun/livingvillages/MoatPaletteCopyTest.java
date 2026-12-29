package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.*;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.chunk.PalettedContainer;
import org.junit.jupiter.api.*;

class MoatPaletteCopyTest {
  @BeforeAll static void bootstrap(){SharedConstants.createGameVersion();Bootstrap.initialize();}
  private static List<Block> states(){return List.of(Blocks.AIR,Blocks.STONE_BRICKS,Blocks.STONE,Blocks.DIRT,
    Blocks.GRANITE,Blocks.DIORITE,Blocks.ANDESITE,Blocks.COBBLESTONE,Blocks.MOSSY_COBBLESTONE,
    Blocks.BRICKS,Blocks.SANDSTONE,Blocks.RED_SANDSTONE,Blocks.END_STONE,Blocks.END_STONE_BRICKS,
    Blocks.OBSIDIAN,Blocks.CRYING_OBSIDIAN,Blocks.OAK_PLANKS,Blocks.SPRUCE_PLANKS,Blocks.BIRCH_PLANKS,
    Blocks.JUNGLE_PLANKS,Blocks.ACACIA_PLANKS,Blocks.DARK_OAK_PLANKS,Blocks.MANGROVE_PLANKS,
    Blocks.CHERRY_PLANKS,Blocks.BAMBOO_PLANKS,Blocks.CRIMSON_PLANKS,Blocks.WARPED_PLANKS,
    Blocks.NETHERRACK,Blocks.NETHER_BRICKS,Blocks.RED_NETHER_BRICKS,Blocks.BLACKSTONE,Blocks.POLISHED_BLACKSTONE,
    Blocks.DEEPSLATE,Blocks.COBBLED_DEEPSLATE,Blocks.POLISHED_DEEPSLATE,Blocks.CALCITE,Blocks.TUFF);}

  @Test void writableNativeDecodeGrowthNeverChangesOriginalContainerOrItsResizeListener(){
    var states=states();
    var codec=PalettedContainer.createPalettedContainerCodec(Block.STATE_IDS,BlockState.CODEC,
      PalettedContainer.PaletteProvider.BLOCK_STATE,Blocks.AIR.getDefaultState());
    for(int initial:List.of(16,32)){
      var live=new PalettedContainer<>(Block.STATE_IDS,Blocks.AIR.getDefaultState(),PalettedContainer.PaletteProvider.BLOCK_STATE);
      for(int i=0;i<4096;i++)live.set(i&15,(i>>8)&15,(i>>4)&15,states.get(i%initial).getDefaultState());
      var before=codec.encodeStart(NbtOps.INSTANCE,live).getOrThrow().copy();
      var isolated=MoatPaletteCopy.independent(live);
      // 16 existing + 17 additions crosses both the 16 and 32 thresholds.
      // 32 existing + additions separately exercises the 32->64 resize boundary.
      for(int i=0;i<states.size();i++)isolated.set(i&15,(i>>8)&15,(i>>4)&15,states.get(i).getDefaultState());
      isolated.set(15,15,15,Blocks.LAVA.getDefaultState());
      assertEquals(before,codec.encodeStart(NbtOps.INSTANCE,live).getOrThrow(),"Live palette/storage must remain byte-for-byte native-codec equivalent");
      for(int i=0;i<4096;i++)assertEquals(states.get(i%initial).getDefaultState(),live.get(i&15,(i>>8)&15,(i>>4)&15));
      // Conversely growing the live original must not mutate the staged graph.
      var staged=codec.encodeStart(NbtOps.INSTANCE,isolated).getOrThrow().copy();
      live.set(3,3,3,Blocks.WATER.getDefaultState());
      assertEquals(staged,codec.encodeStart(NbtOps.INSTANCE,isolated).getOrThrow());
    }
  }
}

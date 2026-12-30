package com.humor4fun.livingvillages;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class VillageBlocks {
  public static final Item FLOUR = Registry.register(Registries.ITEM, Identifier.of(LivingVillages.ID, "flour"), new Item(new Item.Settings().maxCount(64)));
  public static final Item TAILOR_CARRIER = Registry.register(Registries.ITEM, Identifier.of(LivingVillages.ID, "tailor_carrier"), new TailorCarrierItem());
  public static final Item BANDAGE = Registry.register(Registries.ITEM, Identifier.of(LivingVillages.ID, "bandage"), new Item(new Item.Settings().maxCount(64)));
  public static final Item DRILL_BIT = Registry.register(Registries.ITEM, Identifier.of(LivingVillages.ID, "upgrade_drill_bit"), new Item(new Item.Settings().maxCount(64)));
  public static final Block LIGHT_PAVER =
      register(
          "light_paver",
          new LightPaverBlock(
              AbstractBlock.Settings.copy(Blocks.STONE_BRICKS)
                  .luminance(s -> 15)
                  .strength(1.5F, 3F)));

  private static Block register(String id, Block block) {
    Identifier key = Identifier.of(LivingVillages.ID, id);
    Registry.register(Registries.BLOCK, key, block);
    Registry.register(Registries.ITEM, key, block instanceof PipeBlock ? new PipeBlock.PipeItem(block) : new BlockItem(block, new Item.Settings()));
    return block;
  }

  public static final java.util.Map<String, Block> STUMPS = new java.util.LinkedHashMap<>();
  public static final Block STANDARD =
      register(
          "pillager_standard",
          new Block(AbstractBlock.Settings.copy(Blocks.GRAY_WOOL).noCollision()));
  public static final Block SPAWN_SITE = register("hostile_spawn_site", new HostileMarkerBlock(AbstractBlock.Settings.copy(Blocks.CRYING_OBSIDIAN).strength(1.5F, 3F).luminance(s -> 8)));
  public static final Block VICTORY = register("victory_monument", new HostileMarkerBlock(AbstractBlock.Settings.copy(Blocks.GOLD_BLOCK).strength(1.5F, 3F).luminance(s -> 10)));
  public static final net.minecraft.block.entity.BlockEntityType<HostileMarkerBlockEntity> HOSTILE_MARKER_ENTITY =
      Registry.register(Registries.BLOCK_ENTITY_TYPE, Identifier.of(LivingVillages.ID,"hostile_marker"),
          net.minecraft.block.entity.BlockEntityType.Builder.create(HostileMarkerBlockEntity::new, SPAWN_SITE, VICTORY).build(null));
  public static final Block FRAME =
      register(
          "quarry_frame",
          new Block(AbstractBlock.Settings.copy(Blocks.IRON_BLOCK).nonOpaque().strength(2F, 6F)));
  public static final Block PIPE =
      register(
          "item_pipe",
          new PipeBlock(
              AbstractBlock.Settings.copy(Blocks.IRON_BLOCK).nonOpaque().strength(1.5F, 6F)));
  public static final Block PUMP =
      register(
          "item_pump",
          new MachineBlock(AbstractBlock.Settings.copy(Blocks.IRON_BLOCK).strength(3F, 6F)));
  public static final Block[] PUMPS = pumps();
  private static Block[] pumps() {
    var blocks = new Block[8]; blocks[0]=PUMP;
    for(int i=1;i<8;i++) blocks[i]=register("item_pump_tier"+(i+1),new MachineBlock(AbstractBlock.Settings.copy(Blocks.IRON_BLOCK).strength(3F,6F)));
    return blocks;
  }
  public static boolean isPump(net.minecraft.block.BlockState state) { return pumpTier(state)>0; }
  public static int pumpTier(net.minecraft.block.BlockState state) {
    for(int i=0;i<PUMPS.length;i++) if(state.isOf(PUMPS[i])) return i+1;
    return 0;
  }
  private static Block[] machines() {
    var blocks=java.util.Arrays.copyOf(PUMPS,9); blocks[8]=QUARRY; return blocks;
  }
  public static final Block QUARRY =
      register(
          "quarry",
          new MachineBlock(AbstractBlock.Settings.copy(Blocks.IRON_BLOCK).strength(4F, 6F)));
  public static final net.minecraft.block.entity.BlockEntityType<MachineBlockEntity>
      MACHINE_ENTITY =
          Registry.register(
              Registries.BLOCK_ENTITY_TYPE,
              Identifier.of(LivingVillages.ID, "machine"),
              net.minecraft.block.entity.BlockEntityType.Builder.create(
                      MachineBlockEntity::new, machines())
                  .build(null));
  public static final Block GRAVE =
      register(
          "gravestone",
          new GraveBlock(
              AbstractBlock.Settings.copy(Blocks.STONE)
                  .strength(1.5F, 3600000F)
                  .nonOpaque()
                  .pistonBehavior(net.minecraft.block.piston.PistonBehavior.BLOCK)));
  public static final net.minecraft.block.entity.BlockEntityType<GraveBlockEntity> GRAVE_ENTITY =
      Registry.register(
          Registries.BLOCK_ENTITY_TYPE,
          Identifier.of(LivingVillages.ID, "gravestone"),
          net.minecraft.block.entity.BlockEntityType.Builder.create(GraveBlockEntity::new, GRAVE)
              .build(null));

  public static void initialize() {
    for (String wood :
        new String[] {
          "oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry"
        })
      STUMPS.put(
          wood,
          register(
              wood + "_stump",
              new StumpBlock(AbstractBlock.Settings.copy(Blocks.OAK_PLANKS).strength(1.5F))));
    net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(
            net.minecraft.item.ItemGroups.BUILDING_BLOCKS)
        .register(
            entries -> {
              entries.add(LIGHT_PAVER);
              entries.add(FRAME);
              entries.add(PIPE);
              for(var pump:PUMPS) entries.add(pump);
              entries.add(QUARRY);
              entries.add(DRILL_BIT);
              entries.add(FLOUR);
              STUMPS.values().forEach(entries::add);
              entries.add(STANDARD);
            });
  }

  private VillageBlocks() {}
}

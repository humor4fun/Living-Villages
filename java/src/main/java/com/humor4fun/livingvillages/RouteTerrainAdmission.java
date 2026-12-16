package com.humor4fun.livingvillages;

import com.google.gson.*;
import com.mojang.serialization.Codec;
import java.io.IOException;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.fluid.FluidState;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.chunk.*;

/** A terrain after-image is private until the complete native chunk+receipt is proved durable. */
final class RouteTerrainAdmission {
  // Same exact codec construction as pinned ChunkSerializer.CODEC, without reflective access.
  private static final Codec<PalettedContainer<BlockState>> STATES =
      PalettedContainer.createPalettedContainerCodec(
          Block.STATE_IDS,
          BlockState.CODEC,
          PalettedContainer.PaletteProvider.BLOCK_STATE,
          Blocks.AIR.getDefaultState());

  static PalettedContainer<BlockState> privateStates(PalettedContainer<BlockState> source) {
    // Pinned vanilla copy() preserves the source palette's resize listener. A writable copy
    // must instead be decoded into a new native container whose palette owns its listener.
    return RoutePaletteCopy.writable(STATES, source);
  }

  record Prepared(
      WorldChunk live,
      List<JsonObject> edits,
      Map<BlockPos, BlockState> states,
      Map<BlockPos, NbtCompound> blockEntities,
      NbtCompound snapshot) {}

  static Map<BlockPos, BlockState> states(ServerWorld world, JsonArray edits) {
    var planned = new LinkedHashMap<BlockPos, BlockState>();
    if (edits.size() > 256)
      throw new IllegalArgumentException("Route terrain edit budget exceeded");
    for (var e : edits) {
      var edit = e.getAsJsonObject();
      var at = WorkerRoutes.point(edit, "at");
      WorkerRoutes.loaded(world, at);
      if (planned.putIfAbsent(at, NativeCatalog.state(edit.get("afterState").getAsString()))
          != null) throw new IllegalArgumentException("Duplicate route terrain cell; preserve WAL");
    }
    BlockView overlay =
        new BlockView() {
          public BlockState getBlockState(BlockPos p) {
            var state = planned.get(p);
            if (state != null) return state;
            WorkerRoutes.loaded(world, p);
            return world.getBlockState(p);
          }

          public BlockEntity getBlockEntity(BlockPos p) {
            if (planned.containsKey(p)) return null;
            WorkerRoutes.loaded(world, p);
            return world.getBlockEntity(p);
          }

          public FluidState getFluidState(BlockPos p) {
            return getBlockState(p).getFluidState();
          }

          public int getHeight() {
            return world.getHeight();
          }

          public int getBottomY() {
            return world.getBottomY();
          }
        };
    // Fence shape computation uses a read-only overlay. No neighbor callbacks, ticks or writes.
    for (var e : planned.entrySet())
      if (e.getValue().getBlock() instanceof FenceBlock fence) {
        var state = e.getValue();
        for (var d : Direction.Type.HORIZONTAL) {
          var at = e.getKey().offset(d);
          var neighbor = overlay.getBlockState(at);
          var property =
              switch (d) {
                case NORTH -> FenceBlock.NORTH;
                case SOUTH -> FenceBlock.SOUTH;
                case EAST -> FenceBlock.EAST;
                case WEST -> FenceBlock.WEST;
                default -> throw new AssertionError(d);
              };
          state =
              state.with(
                  property,
                  fence.canConnect(
                      neighbor,
                      neighbor.isSideSolidFullSquare(overlay, at, d.getOpposite()),
                      d.getOpposite()));
        }
        e.setValue(state);
      }
    return planned;
  }

  static void validate(ServerWorld world, List<JsonObject> edits) {
    for (var edit : edits) {
      var p = WorkerRoutes.point(edit, "at");
      WorkerRoutes.loaded(world, p);
      if (!NativeCatalog.encode(world.getBlockState(p))
              .equals(edit.get("beforeState").getAsString())
          || world.getBlockEntity(p) != null)
        throw new IllegalArgumentException(
            "Unreceipted route terrain changed; preserve blocks and inspect WAL");
    }
  }

  static Prepared prepare(
      ServerWorld world,
      WorldChunk live,
      List<JsonObject> edits,
      Map<BlockPos, BlockState> planned,
      String id) {
    validate(world, edits);
    for (var edit : edits)
      if (!new ChunkPos(WorkerRoutes.point(edit, "at")).equals(live.getPos()))
        throw new IllegalArgumentException("Detached terrain admission must stay in its chunk");
    if (RouteChunkReceipts.of(live).size() >= 4096)
      throw new IllegalArgumentException("Route chunk receipt budget reached; preserve WAL");
    var snapshot = ChunkSerializer.serialize(world, live).copy();
    var detached = new WorldChunk(world, live.getPos());
    var touched = new HashSet<Integer>();
    for (var edit : edits)
      touched.add(live.getSectionIndex(WorkerRoutes.point(edit, "at").getY()));
    // Only writable touched sections need independent resize ownership. Other copied sections
    // are read-only inputs to native heightmap calculation; no native world callbacks run.
    for (int i = 0; i < live.getSectionArray().length; i++) {
      var section = live.getSection(i);
      detached.getSectionArray()[i] =
          new ChunkSection(
              touched.contains(i)
                  ? privateStates(section.getBlockStateContainer())
                  : section.getBlockStateContainer().copy(),
              section.getBiomeContainer());
    }
    var entities = new LinkedHashMap<BlockPos, NbtCompound>();
    var blockEntities = snapshot.getList("block_entities", 10);
    for (var edit : edits) {
      var at = WorkerRoutes.point(edit, "at");
      var state = planned.get(at);
      for (var old : blockEntities) {
        var nbt = (NbtCompound) old;
        if (nbt.getInt("x") == at.getX()
            && nbt.getInt("y") == at.getY()
            && nbt.getInt("z") == at.getZ())
          throw new IllegalArgumentException(
              "Unexpected native block-entity snapshot; preserve original data");
      }
      int index = detached.getSectionIndex(at.getY());
      touched.add(index);
      detached
          .getSection(index)
          .setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15, state);
      if (state.getBlock() instanceof BlockEntityProvider provider) {
        var entity = provider.createBlockEntity(at, state);
        if (entity == null)
          throw new IllegalArgumentException("Native route block entity unavailable");
        var nbt = entity.createNbtWithIdentifyingData(world.getRegistryManager());
        if (edit.has("lines")) {
          if (!(entity instanceof SignBlockEntity sign))
            throw new IllegalArgumentException("Native route sign expected");
          for (boolean front : new boolean[] {true, false}) {
            var text = sign.getText(front);
            int line = 0;
            for (var value : edit.getAsJsonArray("lines")) {
              if (line == 4) break;
              text = text.withMessage(line++, net.minecraft.text.Text.literal(value.getAsString()));
            }
            nbt.put(
                front ? "front_text" : "back_text",
                SignText.CODEC
                    .encodeStart(world.getRegistryManager().getOps(NbtOps.INSTANCE), text)
                    .getOrThrow());
          }
          nbt.putBoolean("is_waxed", true);
        }
        entities.put(at, nbt.copy());
        blockEntities.add(nbt);
      }
    }
    snapshot.put("block_entities", blockEntities);
    var sections = snapshot.getList(ChunkSerializer.SECTIONS_KEY, 10);
    for (int index : touched) {
      int y = detached.sectionIndexToCoord(index);
      NbtCompound target = null;
      for (var value : sections)
        if (((NbtCompound) value).getByte("Y") == y) {
          target = (NbtCompound) value;
          break;
        }
      if (target == null) {
        target = new NbtCompound();
        target.putByte("Y", (byte) y);
        sections.add(target);
      }
      target.put(
          "block_states",
          STATES
              .encodeStart(NbtOps.INSTANCE, detached.getSection(index).getBlockStateContainer())
              .getOrThrow());
    }
    snapshot.put(ChunkSerializer.SECTIONS_KEY, sections);
    var types = EnumSet.noneOf(Heightmap.Type.class);
    for (var height : live.getHeightmaps()) types.add(height.getKey());
    Heightmap.populateHeightmaps(detached, types);
    var heights = snapshot.getCompound(ChunkSerializer.HEIGHTMAPS_KEY).copy();
    for (var type : types)
      heights.putLongArray(type.getName(), detached.getHeightmap(type).asLongArray());
    snapshot.put(ChunkSerializer.HEIGHTMAPS_KEY, heights);
    // Changed opacity/emission invalidates the saved light cache; vanilla relights on load.
    snapshot.putBoolean(ChunkSerializer.IS_LIGHT_ON_KEY, false);
    for (var value : sections) {
      ((NbtCompound) value).remove(ChunkSerializer.BLOCK_LIGHT_KEY);
      ((NbtCompound) value).remove(ChunkSerializer.SKY_LIGHT_KEY);
    }
    var receipts = snapshot.getList("living_villages:route_receipts", 8).copy();
    receipts.add(NbtString.of(id));
    snapshot.put("living_villages:route_receipts", receipts);
    return new Prepared(live, List.copyOf(edits), planned, entities, snapshot);
  }

  static void admit(ServerWorld world, Prepared prepared, String id, CustodyJournal.IOHook hook)
      throws IOException {
    if (!world.getServer().isOnThread())
      throw new IOException("Terrain admission requires server thread");
    var at = WorkerRoutes.point(prepared.edits().getFirst(), "at");
    var saved = NativeStoreCustody.persistSnapshot(world, at, prepared.snapshot(), hook);
    if (!saved.equals(prepared.snapshot()))
      throw new IOException("Detached terrain snapshot readback differs");
    // A fault at ANY IO/proof boundary above has exposed no after-state, BE, receipt or callbacks.
    validate(world, prepared.edits());
    RouteChunkReceipts.of(prepared.live()).add(id);
    // No IO/hooks/yielding after this point. Native physics and player access resume normally.
    for (var edit : prepared.edits()) {
      var p = WorkerRoutes.point(edit, "at");
      var state = prepared.states().get(p);
      world.setBlockState(p, state, Block.NOTIFY_ALL);
      var nbt = prepared.blockEntities().get(p);
      if (nbt != null) {
        var entity = world.getBlockEntity(p);
        if (entity == null)
          throw new IllegalStateException("Proven native route block entity missing");
        entity.read(nbt, world.getRegistryManager());
        entity.markDirty();
        world.updateListeners(p, state, state, Block.NOTIFY_ALL);
      }
    }
    prepared.live().setNeedsSaving(true);
  }

  private RouteTerrainAdmission() {}
}

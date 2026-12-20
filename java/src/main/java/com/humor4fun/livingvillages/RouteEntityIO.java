package com.humor4fun.livingvillages;

import com.humor4fun.livingvillages.mixin.*;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import net.minecraft.nbt.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.*;
import net.minecraft.world.storage.*;

/** Checked entity-region IO; serializes ALL native entities in the fully loaded chunk. */
final class RouteEntityIO {
  static void validate(ServerWorld world, WorkerEntity worker) throws IOException {
    var manager = ((RouteWorldEntityAccessor) world).livingVillages$routeEntityManager();
    if (!world.getServer().isOnThread()
        || !world.isChunkLoaded(worker.getBlockPos())
        || !manager.isLoaded(new ChunkPos(worker.getBlockPos()).toLong())
        || worker.hasVehicle()
        || worker.hasPassengers()
        || world.getEntity(worker.getUuid()) != worker)
      throw new IOException(
          "Worker must be a registered, unmounted entity in its fully loaded native chunk");
    if (!(((RouteEntityManagerAccessor) manager).livingVillages$routeDataAccess()
        instanceof EntityChunkDataAccess))
      throw new IOException("Unsupported native entity storage");
  }

  static NbtCompound persist(ServerWorld world, WorkerEntity worker, CustodyJournal.IOHook hook)
      throws IOException {
    return persist(world, worker, hook, null);
  }

  static NbtCompound admit(
      ServerWorld world,
      WorkerEntity worker,
      CustodyJournal.IOHook hook,
      String id,
      NbtCompound after,
      NbtCompound address)
      throws IOException {
    return persist(
        world,
        worker,
        hook,
        nbt -> {
          var pack = after.copy();
          pack.remove("size");
          nbt.put("living_villages:pack", pack);
          var receipts = nbt.getCompound(RouteNativeCustody.RECEIPTS).copy();
          receipts.put(id + "/credit", address.copy());
          nbt.put(RouteNativeCustody.RECEIPTS, receipts);
        });
  }

  static NbtCompound persist(
      ServerWorld world,
      WorkerEntity worker,
      CustodyJournal.IOHook hook,
      java.util.function.Consumer<NbtCompound> detached)
      throws IOException {
    return persist(world, worker, hook, detached, false);
  }

  static NbtCompound persistPhysical(ServerWorld world, WorkerEntity worker,
      CustodyJournal.IOHook hook, java.util.function.Consumer<NbtCompound> detached) throws IOException {
    return persist(world, worker, hook, detached, true);
  }

  private static NbtCompound persist(ServerWorld world, WorkerEntity worker,
      CustodyJournal.IOHook hook, java.util.function.Consumer<NbtCompound> detached, boolean physical) throws IOException {
    validate(world, worker);
    return persistEntity(world,worker,hook,detached,physical);
  }

  /** Same checked fully loaded entity-region path, for a typed private native item candidate. */
  static NbtCompound admitItem(ServerWorld world,ItemEntity item,NbtCompound after,CustodyJournal.IOHook hook)
      throws IOException {
    if(item.getClass()!=ItemEntity.class||world.getEntity(item.getUuid())!=item||item.getWorld()!=world
        ||!world.getServer().isOnThread()||!after.getString("id").equals("minecraft:item")
        ||!after.containsUuid("UUID")||!after.getUuid("UUID").equals(item.getUuid()))
      throw new IOException("Unsupported native item candidate identity");
    // Publication checks its typed forced-disk receipt after this ordinary checked write.
    return persistEntity(world,item,hook,nbt->{
      for(var key:new java.util.ArrayList<>(nbt.getKeys()))nbt.remove(key);
      nbt.copyFrom(after);
    }, false);
  }

  private static NbtCompound persistEntity(ServerWorld world,Entity worker,CustodyJournal.IOHook hook,
      java.util.function.Consumer<NbtCompound> detached, boolean physical) throws IOException {
    var manager = ((RouteWorldEntityAccessor) world).livingVillages$routeEntityManager();
    var pos = new ChunkPos(worker.getBlockPos());
    if (!manager.isLoaded(pos.toLong())
        || !world.isChunkLoaded(worker.getBlockPos())
        || worker.hasVehicle()
        || worker.hasPassengers())
      throw new IOException(
          "Worker entity chunk is pending/unloaded or riding; wait before custody");
    var access = ((RouteEntityManagerAccessor) manager).livingVillages$routeDataAccess();
    if (!(access instanceof EntityChunkDataAccess))
      throw new IOException("Unsupported native entity data access");
    var storage = ((RouteEntityStorageAccessor) access).livingVillages$routeEntityStorage();
    var entities = new NbtList();
    // Same SectionedEntityCache enumeration and Entity.saveNbt filter used by pinned vanilla
    // trySave.
    ((RouteEntityManagerAccessor) manager)
        .livingVillages$routeEntityCache()
        .getTrackingSections(pos.toLong())
        .flatMap(section -> section.stream())
        .forEach(
            entity -> {
              var nbt = new NbtCompound();
              if (entity.saveNbt(nbt)) {
                if (detached != null && entity.getUuid().equals(worker.getUuid()))
                  detached.accept(nbt);
                entities.add(nbt);
              }
            });
    boolean present =
        entities.stream()
            .map(e -> (NbtCompound) e)
            .anyMatch(e -> e.containsUuid("UUID") && e.getUuid("UUID").equals(worker.getUuid()));
    if (!present) throw new IOException("Worker is absent from complete native entity snapshot");
    var snapshot = NbtHelper.putDataVersion(new NbtCompound());
    snapshot.put("Entities", entities);
    snapshot.putIntArray("Position", new int[] {pos.x, pos.z});
    try {
      hook.boundary("entity-write", false);
      storage.set(pos, snapshot).join();
      ((RouteEntityStorageAccessor) access)
          .livingVillages$routeEmptyEntityChunks()
          .remove(pos.toLong());
      hook.boundary("entity-write", true);
      hook.boundary("entity-sync", false);
      storage.completeAll(true).join();
      hook.boundary("entity-sync", true);
      hook.boundary("entity-directory-force", false);
      var root = world.getServer().getSavePath(WorldSavePath.ROOT);
      var directory =
          net.minecraft.world.dimension.DimensionType.getSaveDirectory(world.getRegistryKey(), root)
              .resolve("entities");
      var external = directory.resolve("c." + pos.x + "." + pos.z + ".mcc");
      if (Files.exists(external))
        try (var file = FileChannel.open(external, StandardOpenOption.WRITE)) {
          file.force(true);
        }
      for (var at = directory; at != null; at = at.getParent()) {
        CustodyJournal.forceDirectory(at);
        if (at.equals(root)) break;
      }
      hook.boundary("entity-directory-force", true);
      hook.boundary("entity-read", false);
      var saved =
          storage
              .read(pos)
              .join()
              .orElseThrow(() -> new IOException("Saved entity region missing"));
      hook.boundary("entity-read", true);
      if (!saved.equals(snapshot))
        throw new IOException(
            "Complete native entity-region readback differs from detached snapshot");
      if (physical) {
        hook.boundary("entity-region-force-read", false);
        if (!GraveDisk.chunk(world, pos, true).equals(snapshot))
          throw new IOException("Complete forced native entity-region bytes differ from detached snapshot");
        hook.boundary("entity-region-force-read", true);
      }
      return saved.getList("Entities", 10).stream()
          .map(e -> (NbtCompound) e)
          .filter(e -> e.containsUuid("UUID") && e.getUuid("UUID").equals(worker.getUuid()))
          .findFirst()
          .orElseThrow(() -> new IOException("Saved worker receipt entity missing"));
    } catch (java.util.concurrent.CompletionException ex) {
      throw new IOException("Checked entity write/sync/read failed", ex);
    }
  }

  private RouteEntityIO() {}
}

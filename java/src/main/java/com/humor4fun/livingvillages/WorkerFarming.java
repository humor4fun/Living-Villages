package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

public final class WorkerFarming {
  public static Item seed(String crop) {
    return switch (crop) {
      case "carrot" -> Items.CARROT;
      case "potato" -> Items.POTATO;
      case "beetroot" -> Items.BEETROOT_SEEDS;
      default -> Items.WHEAT_SEEDS;
    };
  }

  private static CropBlock crop(String name) {
    return (CropBlock)
        switch (name) {
          case "carrot" -> Blocks.CARROTS;
          case "potato" -> Blocks.POTATOES;
          case "beetroot" -> Blocks.BEETROOTS;
          default -> Blocks.WHEAT;
        };
  }

  public static void crop(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if(worker.work.getBoolean("cropOrders")){FarmerOrders.step(w,town,worker);return;}
    BlockPos site = WorkerEngine.site(w, town, worker);
    if (!WorkerEngine.go(worker, site)) return;
    if (!worker.work.getBoolean("surveyed")) {
      for (int x = -2; x <= 2; x++)
        for (int z = -2; z <= 2; z++) {
          BlockPos p = site.add(x, 0, z);
          if (!w.isChunkLoaded(p)
              || WorkerEngine.blocked(w, p, worker)
              || w.getBlockEntity(p.down()) != null)
            throw new IllegalArgumentException("Farm needs clear loaded ground");
          var ground = w.getBlockState(p.down());
          if (!ground.isIn(net.minecraft.registry.tag.BlockTags.DIRT)
              && !(ground.getBlock() instanceof FarmlandBlock)
              && !(x == 0 && z == 0 && ground.isOf(Blocks.WATER)))
            throw new IllegalArgumentException("Field needs supported level soil");
          var top = w.getBlockState(p);
          if (!top.isAir() && !top.isReplaceable() && !(top.getBlock() instanceof CropBlock))
            throw new IllegalArgumentException("Field preserves an occupied cell");
        }
      worker.work.putBoolean("surveyed", true);
    }
    if (!w.getBlockState(site.down()).isOf(Blocks.WATER)) {
      if (!NativeInventories.take(worker.pack(), Items.WATER_BUCKET, 1))
        throw new IllegalArgumentException("Supply a water bucket");
      NativeInventories.add(worker.pack(), List.of(new ItemStack(Items.BUCKET)));
      w.setBlockState(site.down(), Blocks.WATER.getDefaultState(), Block.NOTIFY_ALL);
      return;
    }
    int cursor = worker.work.getInt("cursor") % 25;
    worker.work.putInt("cursor", cursor + 1);
    if (cursor == 12) return;
    BlockPos p = site.add(cursor % 5 - 2, 0, cursor / 5 - 2);
    if (WorkerEngine.blocked(w, p, worker) || !w.isChunkLoaded(p))
      throw new IllegalArgumentException("Field is unavailable");
    var ground = w.getBlockState(p.down());
    var top = w.getBlockState(p);
    String name = worker.work.getString("crop");
    CropBlock crop = crop(name);
    if (!(ground.getBlock() instanceof FarmlandBlock)) {
      var hoe = WorkerEngine.tool(worker, HoeItem.class, ground);
      if (hoe.isEmpty()) throw new IllegalArgumentException("Supply a hoe");
      if (!ground.isIn(net.minecraft.registry.tag.BlockTags.DIRT)
          || !top.isAir() && !top.isReplaceable())
        throw new IllegalArgumentException("Field terrain changed");
      w.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
      w.setBlockState(
          p.down(),
          Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7),
          Block.NOTIFY_ALL);
      hoe.damage(1, worker, net.minecraft.entity.EquipmentSlot.MAINHAND);
      return;
    }
    if (top.isOf(crop) && crop.isMature(top)) {
      WorkerEngine.harvest(w, worker, p, ItemStack.EMPTY);
      top = w.getBlockState(p);
    }
    if (top.isAir() || top.isReplaceable()) {
      if (!NativeInventories.take(worker.pack(), seed(name), 1))
        throw new IllegalArgumentException("Supply " + seed(name).getName().getString());
      w.setBlockState(p, crop.getDefaultState(), Block.NOTIFY_ALL);
      WorkerEngine.status(
          worker, "Planting a dedicated " + (name.isBlank() ? "wheat" : name) + " field");
    } else WorkerEngine.status(worker, "Tending the growing field");
  }

  public static void animals(ServerWorld w, JsonObject town, WorkerEntity worker) {
    var animals =
        w.getEntitiesByClass(
            AnimalEntity.class,
            new Box(SettlementRuntime.pos(town)).expand(32),
            a -> a.isAlive() && !a.isBaby());
    if (animals.size() >= 24)
      throw new IllegalArgumentException("Animal population is at its local limit");
    for (AnimalEntity first : animals)
      if (first.canEat() && !first.isInLove())
        for (AnimalEntity second : animals)
          if (second != first
              && second.getType() == first.getType()
              && second.canEat()
              && !second.isInLove()
              && first.squaredDistanceTo(second) < 64) {
            ItemStack food = ItemStack.EMPTY;
            for (int i = 0; i < worker.pack().size(); i++) {
              var s = worker.pack().getStack(i);
              if (NativeInventories.ordinary(s)
                  && first.isBreedingItem(s)
                  && NativeInventories.count(worker.pack(), s.getItem()) >= 2) {
                food = s;
                break;
              }
            }
            if (food.isEmpty())
              throw new IllegalArgumentException("Supply food for two adult animals");
            if (!WorkerEngine.go(worker, first.getBlockPos())) return;
            NativeInventories.take(worker.pack(), food.getItem(), 2);
            first.lovePlayer(null);
            second.lovePlayer(null);
            WorkerEngine.status(worker, "Fed a pair; native breeding now takes over");
            return;
          }
    WorkerEngine.status(worker, "Waiting for two ready adult animals");
  }

  private WorkerFarming() {}
}

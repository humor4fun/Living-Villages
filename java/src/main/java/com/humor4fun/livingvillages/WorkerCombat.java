package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;

public final class WorkerCombat {
  public static void step(ServerWorld w, JsonObject town, WorkerEntity worker) {
    var targets =
        w.getEntitiesByClass(
            LivingEntity.class,
            new Box(worker.getBlockPos()).expand(24),
            e -> NativeFactions.enemy(worker, e));
    if (targets.isEmpty()) {
      WorkerEngine.go(
          worker,
          SettlementRuntime.pos(town)
              .add(
                  (int) (Math.cos(w.getTime() / 100.0) * 16),
                  0,
                  (int) (Math.sin(w.getTime() / 100.0) * 16)));
      WorkerEngine.status(worker, "Patrolling the settlement");
      return;
    }
    var target =
        targets.stream()
            .min(java.util.Comparator.comparingDouble(worker::squaredDistanceTo))
            .orElseThrow();
    if (worker.role().equals("ranger")) {
      if (worker.squaredDistanceTo(target) > 24 * 24) {
        WorkerEngine.go(worker, target.getBlockPos());
        return;
      }
      if (!worker.canSee(target)) throw new IllegalArgumentException("Target is out of sight");
      int bowSlot = NativeInventories.slot(worker.pack(), Items.BOW);
      ItemStack bow = bowSlot < 0 ? ItemStack.EMPTY : worker.pack().getStack(bowSlot);
      if (bow.isEmpty()
          || bow.getDamage() >= bow.getMaxDamage()
          || !NativeInventories.take(worker.pack(), Items.ARROW, 1))
        throw new IllegalArgumentException("Supply a bow and arrows");
      var arrow =
          ((ArrowItem) Items.ARROW)
              .createArrow(w, new ItemStack(Items.ARROW), worker, new ItemStack(Items.BOW));
      double dx = target.getX() - worker.getX(),
          dz = target.getZ() - worker.getZ(),
          dy = target.getBodyY(.5) - arrow.getY() + Math.sqrt(dx * dx + dz * dz) * .1;
      arrow.setVelocity(dx, dy, dz, 1.6F, 4F);
      w.spawnEntity(arrow);
      bow.damage(1, worker, net.minecraft.entity.EquipmentSlot.MAINHAND);
      WorkerEngine.status(worker, "Protecting the town with supplied arrows");
      return;
    }
    var sword =
        WorkerEngine.tool(
            worker,
            worker.role().equals("builder") ? AxeItem.class : SwordItem.class,
            net.minecraft.block.Blocks.COBWEB.getDefaultState());
    if (sword.isEmpty())
      throw new IllegalArgumentException(
          worker.role().equals("builder") ? "Supply an intact axe" : "Supply an intact sword");
    if (worker.squaredDistanceTo(target) > 6) {
      WorkerEngine.go(worker, target.getBlockPos());
      return;
    }
    target.damage(w.getDamageSources().mobAttack(worker), 4);
    sword.damage(1, worker, net.minecraft.entity.EquipmentSlot.MAINHAND);
    worker.swingHand(Hand.MAIN_HAND);
    WorkerEngine.status(worker, "Defending nearby workers");
  }

  private WorkerCombat() {}
}

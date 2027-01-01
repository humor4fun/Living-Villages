package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

public final class WorkerMining {
  public static List<BlockPos> route(BlockPos start, String pattern) {
    List<BlockPos> points = new ArrayList<>();
    BlockPos p = start;
    points.add(p);
    for (int i = 0; i < 8 && p.getY() > -58; i++) {
      p = p.east().down();
      points.add(p);
    }
    int turn = 0;
    while (points.size() < 129) {
      for (int i = 0; i < 4 && points.size() < 129; i++) {
        p = p.east();
        points.add(p);
      }
      if (pattern.equals("straight")) continue;
      Direction side = (turn++ % 2 == 0 ? Direction.SOUTH : Direction.NORTH);
      int span = pattern.equals("gallery") ? 8 : 6;
      for (int i = 0; i < span && points.size() < 129; i++) {
        p = p.offset(side);
        points.add(p);
      }
      if (pattern.equals("gallery"))
        for (int i = 0; i < 4 && points.size() < 129; i++) {
          p = p.east();
          points.add(p);
        }
      for (int i = 0; i < span && points.size() < 129; i++) {
        p = p.offset(side.getOpposite());
        points.add(p);
      }
    }
    return points;
  }

  static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  static boolean natural(BlockState state) {
    var id = Registries.BLOCK.getId(state.getBlock());
    if (!id.getNamespace().equals("minecraft")) return false;
    return NATURAL.contains(id.getPath()) || deposit(state);
  }

  private static final Set<String> NATURAL=Set.of(
      "stone","granite","diorite","andesite","deepslate","tuff","calcite","sandstone","red_sandstone",
      "dirt","coarse_dirt","rooted_dirt","grass_block","clay","mud","snow_block","gravel","sand","red_sand",
      "obsidian","crying_obsidian");

  static boolean deposit(BlockState state) {
    var id=Registries.BLOCK.getId(state.getBlock());
    return state.isOf(Blocks.ANCIENT_DEBRIS) || id.getNamespace().equals("minecraft")&&id.getPath().endsWith("_ore");
  }

  static boolean equipped(ItemStack carried,ItemStack offered) {
    if (!(offered.getItem() instanceof PickaxeItem))return true;
    for(var sample:List.of(Blocks.IRON_ORE,Blocks.DIAMOND_ORE,Blocks.OBSIDIAN))
      if (offered.isSuitableFor(sample.getDefaultState())&&!carried.isSuitableFor(sample.getDefaultState()))return false;
    return true;
  }

  /** An unfinished commissioned route can be explicitly cleared, never silently reassigned. */
  static boolean ordered(WorkerEntity worker) {
    return worker.role().equals("miner") && worker.work.contains("site")
        && worker.work.getInt("cursor") < (worker.work.contains("excavate") ? 1 : 128);
  }

  static String report(WorkerEntity worker) {
    var data = worker.work;
    if (!data.contains("site")) return "Awaiting entrance survey";
    return "Entrance " + BlockPos.fromLong(data.getLong("site")).toShortString()
        + " · " + data.getInt("cursor") + "/" + (data.contains("excavate") ? 1 : 128)
        + " · " + data.getInt("mined") + " recovered · " + data.getInt("oreCells")
        + " ore cells depleted · " + data.getString("finding");
  }

  static void commission(ServerWorld world, JsonObject town, WorkerEntity worker, BlockPos site) {
    require(worker.role().equals("miner") && worker.isAlive(), "Choose a living Miner");
    require(!ClearingToolIssue.busy(worker),"Cancel plot clearing and settle its retained native custody before commissioning a mine");
    require((!worker.work.contains("site") || !worker.work.contains("excavate")
        && worker.work.getInt("cursor")==0 && worker.work.getInt("mined")==0 && worker.work.getInt("lit")==0)
        && !MineCustody.pending(worker),
        "Clear the old mine order before commissioning a new cell");
    require(site.getSquaredDistance(SettlementRuntime.pos(town))<=4096, "Stand within 64 blocks of town");
    BlockPos face = site.east();
    BlockState state = safe(world,worker,face);
    require(natural(state) && !TreeFelling.owned(world,face), "Stand west of a natural face");
    worker.work.remove("mineClaim");
    worker.work.putLong("site",site.asLong());
    worker.work.putString("excavate",Registries.BLOCK.getId(state.getBlock()).toString());
    worker.work.putString("finding","Commissioned " + face.toShortString());
  }

  static BlockState safe(ServerWorld w, WorkerEntity worker, BlockPos at) {
    require(w.isChunkLoaded(at) && w.getWorldBorder().contains(at)
        && w.isInBuildLimit(at) && at.getY()>w.getBottomY(),
        "Load the mine and keep inside the world at " + at.toShortString());
    BlockState state = w.getBlockState(at);
    require(state.getFluidState().isEmpty() && !(state.getBlock() instanceof FallingBlock)
        && !state.isOf(Blocks.POINTED_DRIPSTONE) && !state.isOf(Blocks.POWDER_SNOW)
        && !state.isOf(Blocks.MAGMA_BLOCK) && !state.isOf(Blocks.FIRE)
        && !state.isOf(Blocks.SOUL_FIRE) && !state.isOf(Blocks.CACTUS),
        "Wet, hot or unstable mine cell at " + at.toShortString());
    require(w.getBlockEntity(at)==null && !WorkerEngine.blocked(w,at,worker),
        "Protected mine cell at " + at.toShortString());
    return state;
  }

  static void footing(ServerWorld w, WorkerEntity worker, BlockPos p) {
    BlockState floor = safe(w,worker,p.down());
    require(floor.isSolidBlock(w,p.down()) && natural(floor), "Restore solid footing at " + p.toShortString());
  }

  static void receipt(WorkerEntity worker,BlockPos at,net.minecraft.nbt.NbtCompound result) {
    var id=result.getString("Name");
    if(id.equals("minecraft:torch")) {
      worker.work.putInt("lit",worker.work.getInt("cursor")+1);
      return;
    }
    if(id.equals("minecraft:oak_planks")){
      worker.work.putBoolean("braced",true);
      return;
    }
    require(id.equals("minecraft:air"),"Unknown mine receipt");
    String source=worker.work.getCompound("mineHold").getCompound("source").getString("Name");
    worker.work.putInt("mined", worker.work.getInt("mined")+1);
    if (source.endsWith("_ore") || source.equals("minecraft:ancient_debris")) {
      worker.work.putInt("oreCells",worker.work.getInt("oreCells")+1);
      worker.work.putString("finding","Depleted " + source+" at "+at.toShortString());
    }
    if (worker.work.contains("excavate")) {
      worker.work.putInt("cursor",1);
      worker.work.remove("mineClaim");
    }
  }

  static void supply(ServerWorld w, WorkerEntity worker, BlockPos p, Item item, Block block) {
    require(worker.squaredDistanceTo(Vec3d.ofCenter(p))<=10.24,"Stand within reach of the entrance");
    require(NativeInventories.count(worker.pack(),item)>0,"Supply " + Registries.ITEM.getId(item));
    var state=block.getDefaultState();
    require(state.canPlaceAt(w,p),"Restore support at " + p.toShortString());
    int slot=NativeInventories.slot(worker.pack(),item);
    MineCustody.edit(w,worker,p,w.getBlockState(p),state,worker.pack().getStack(slot),List.of(),false);
  }

  static void dig(ServerWorld world, WorkerEntity worker, BlockPos at, BlockState state,
                  BlockPos stand, boolean excavation) {
    boolean shovel = state.isIn(BlockTags.SHOVEL_MINEABLE);
    ItemStack tool = WorkerEngine.tool(worker,shovel?ShovelItem.class:PickaxeItem.class,state);
    require(!tool.isEmpty() && tool.isDamageable() && (!state.isToolRequired() || tool.isSuitableFor(state)),
        "Supply a harvest-tier " + (shovel?"shovel":"pickaxe") + " for " + Registries.BLOCK.getId(state.getBlock()));
    require(worker.squaredDistanceTo(Vec3d.ofCenter(at))<=10.24,"Walk within reach of the surveyed deposit");
    var drops=Block.getDroppedStacks(state,world,at,null,worker,tool);
    require(!drops.isEmpty(),"No native drops; face retained");
    var depot=NativeInventories.at(world,BlockPos.fromLong(worker.work.getLong("store")));
    require(depot!=null && NativeInventories.fits(depot,drops),"Free linked ore storage before excavation");
    require(NativeInventories.fits(worker.pack(),drops),"Free carried pack space for the native drops");
    if (excavation) {
      var brace=stand.up(2);
      var anchor=safe(world,worker,at.up(2));
      require(anchor.isSolidBlock(world,at.up(2)) && natural(anchor),
          "Restore solid natural anchorage two blocks above the commissioned face");
      var ceiling=safe(world,worker,brace);
      if (!worker.work.getBoolean("braced")) {
        require(ceiling.isAir(),"Clear overhead space for the oak brace");
        supply(world,worker,brace,Items.OAK_PLANKS,Blocks.OAK_PLANKS);
        return;
      }
      require(ceiling.isOf(Blocks.OAK_PLANKS),"Restore the oak entrance brace");
    }
    MineCustody.edit(world,worker,at,state,Blocks.AIR.getDefaultState(),tool,drops,true);
    WorkerEngine.status(worker,report(worker));
  }

  public static void step(ServerWorld w, JsonObject town, WorkerEntity worker) {
    var data=worker.work;
    if (MineCustody.pending(worker)) { MineCustody.recover(w,worker);return; }
    require(worker.isAlive() && worker.role().equals("miner") && FarmerOrders.housed(w,town,worker),
        "Miner needs a living assigned worker and an intact loaded bed");
    require(data.contains("store") && NativeInventories.at(w,BlockPos.fromLong(data.getLong("store")))!=null,
        "Link and load a personal ore chest or barrel");
    require(!data.contains("excavate")||data.contains("site",4),"Restore the authorized mine entrance");
    BlockPos site=WorkerEngine.site(w,town,worker);
    int cursor=data.getInt("cursor");
    boolean excavation=data.contains("excavate");
    require(cursor>=0 && cursor<(excavation?1:128),"Mine complete. Clear the order after reading the report");
    require(!excavation||data.contains("site",4)&&!data.getString("excavate").isBlank(),
        "Malformed authorization; preserve the original Miner order");
    var path=excavation?List.of(site,site.east()):route(site,data.getString("pattern"));
    BlockPos stand=path.get(cursor),target=path.get(cursor+1);
    if (data.contains("mineClaim")) require(data.getLong("mineClaim")==target.asLong(),
        "Changed mine assignment; clear and resurvey");
    require(w.isChunkLoaded(target) && !WorkerEngine.blocked(w,target,worker),"Load the unclaimed authorized face");
    data.putLong("mineClaim",target.asLong());
    footing(w,worker,stand);
    footing(w,worker,target);
    var feet=safe(w,worker,stand);
    require((feet.isAir()||feet.isOf(Blocks.TORCH)) && safe(w,worker,stand.up()).isAir(),
        "Clear the entrance and headroom before advancing");
    int height=excavation?1:stand.getY()>target.getY()?3:2;
    BlockPos next=null;
    for (int dy=height-1;dy>=0;dy--) {
      var at=target.up(dy);
      var state=safe(w,worker,at);
      if (excavation) require(data.getString("excavate").equals(Registries.BLOCK.getId(state.getBlock()).toString()),
          "Commissioned cell changed; review the order");
      for (Direction d:Direction.values()) safe(w,worker,at.offset(d));
      if (state.isAir()||state.isOf(Blocks.TORCH)) continue;
      require(natural(state)&&!TreeFelling.owned(w,at),"Player edit or unknown material at "+at.toShortString());
      if (next==null) next=at;
      if (deposit(state)) data.putString("finding","Surveyed "+Registries.BLOCK.getId(state.getBlock())+" at "+at.toShortString());
    }
    if (!WorkerEngine.go(worker,stand,1.6)) return;
    require(Math.abs(worker.getY()-stand.getY())<1.1,"Walk to the entrance instead of reaching through the floor");
    if (cursor%4!=0) {
      var last=path.get(cursor-cursor%4);
      require(safe(w,worker,last).isOf(Blocks.TORCH),"Restore tunnel light at "+last.toShortString());
    }
    if (data.getInt("lit")==cursor+1&&!feet.isOf(Blocks.TORCH))
      throw new IllegalArgumentException("Restore the missing tunnel torch");
    if (cursor%4==0 && !feet.isOf(Blocks.TORCH)) {
      for (var side:Direction.values())safe(w,worker,stand.offset(side));
      require(!TreeFelling.owned(w,stand),"Player edits protect the tunnel mouth");
      supply(w,worker,stand,Items.TORCH,Blocks.TORCH);
      WorkerEngine.status(worker,report(worker));
      return;
    }
    if (cursor%4==0 && feet.isOf(Blocks.TORCH))data.putInt("lit",cursor+1);
    if (next!=null) {
      dig(w,worker,next,w.getBlockState(next),stand,excavation);
      return;
    }
    data.putInt("cursor",cursor+1);
    data.remove("mineClaim");
    WorkerEngine.status(worker,report(worker));
  }

  private WorkerMining() {}
}

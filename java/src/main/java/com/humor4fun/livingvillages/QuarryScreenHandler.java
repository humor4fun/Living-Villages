package com.humor4fun.livingvillages;

import net.minecraft.entity.player.*;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.*;
import net.minecraft.screen.slot.Slot;

/** Vanilla two-row screen, preserving all nine old fuel indices. */
final class QuarryScreenHandler extends ScreenHandler {
  private final Inventory machine;
  QuarryScreenHandler(int sync, PlayerInventory player, Inventory machine) {
    super(ScreenHandlerType.GENERIC_9X2, sync);
    this.machine=machine;
    for(int i=0;i<18;i++) {
      final int index=i;
      addSlot(new Slot(machine,i,8+(i%9)*18,18+(i/9)*18) {
        @Override public boolean canInsert(ItemStack stack) { return machine.isValid(index,stack); }
      });
    }
    for(int row=0;row<3;row++)for(int col=0;col<9;col++)addSlot(new Slot(player,col+row*9+9,8+col*18,67+row*18));
    for(int col=0;col<9;col++)addSlot(new Slot(player,col,8+col*18,125));
  }
  @Override public boolean canUse(PlayerEntity player) { return machine.canPlayerUse(player); }
  @Override public ItemStack quickMove(PlayerEntity player,int index) {
    Slot slot=slots.get(index);if(!slot.hasStack())return ItemStack.EMPTY;
    ItemStack stack=slot.getStack(),copy=stack.copy();
    if(index<18) { if(!insertItem(stack,18,slots.size(),true))return ItemStack.EMPTY; }
    else if(stack.isOf(VillageBlocks.DRILL_BIT)) { if(!insertItem(stack,9,10,false))return ItemStack.EMPTY; }
    else if(!insertItem(stack,0,9,false))return ItemStack.EMPTY;
    if(stack.isEmpty())slot.setStack(ItemStack.EMPTY);else slot.markDirty();
    return copy;
  }
}

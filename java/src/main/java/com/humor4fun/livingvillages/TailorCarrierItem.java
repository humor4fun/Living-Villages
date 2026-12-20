package com.humor4fun.livingvillages;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.item.BundleItem;

/** Ordinary survival item using native inventory clicks, tooltip and unpacking.
 * Unlike Items.BUNDLE's registration, these settings request no experimental feature.
 * The complete native contents component remains part of this one checked ItemStack.
 */
public final class TailorCarrierItem extends BundleItem {
  public TailorCarrierItem() {
    super(new Settings().maxCount(1)
        .component(DataComponentTypes.BUNDLE_CONTENTS, BundleContentsComponent.DEFAULT));
  }
}

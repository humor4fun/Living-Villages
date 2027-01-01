package com.humor4fun.livingvillages;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LivingVillages implements ModInitializer {
  public static final String ID = "living_villages";
  public static final Logger LOGGER = LoggerFactory.getLogger(ID);

  @Override
  public void onInitialize() {
    NativeStoreCustody.initialize();
    FarmerFieldCustody.initialize();
    MineCustody.initialize();
    GardenerOrders.initialize();
    QuarryCustody.initialize();
    ClearingAfterimage.initialize();
    ClearingStoreAdmission.initialize();
    ClearingProtection.initialize();
    MoatWorld.initialize();
    NativeMoats.initialize();
    VillageBlocks.initialize();
    VillageEntities.initialize();
    PumpPackets.initialize();

    FactionCustody.initialize();
    SettlementRuntime.initialize();
    SurveyPreview.initialize();
    ClearingOrders.initialize();
    VillageCommands.initialize();
    TreeFelling.initialize();
    GraveService.initialize();
    RouteNativeCustody.initialize();
    PublicSpaces.initialize();
    RancherService.initialize();
    PantryRecovery.initialize();
    WorkerEngine.initialize();
    Caravans.initialize();
    NativeHostileSites.initialize();
    LOGGER.info("Living Villages Java preview loaded for Minecraft 1.21.1");
  }
}

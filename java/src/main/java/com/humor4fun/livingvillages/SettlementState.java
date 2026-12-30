package com.humor4fun.livingvillages;

import com.google.gson.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

public final class SettlementState extends PersistentState {
  private static final Type<SettlementState> TYPE =
      new Type<>(SettlementState::new, SettlementState::read, null);
  public JsonObject workReports = new JsonObject();
  public JsonObject workReportGaps = new JsonObject();
  public JsonObject clinicCooldowns = new JsonObject();
  public JsonObject bathReceipts = new JsonObject();
  public JsonArray towns = new JsonArray();
  public JsonArray placedLogs = new JsonArray();
  public JsonObject routeReceipts = new JsonObject();
  public JsonObject routes = RouteRules.empty();
  public JsonArray serviceOrders = new JsonArray();
  private net.minecraft.nbt.NbtElement unsupportedPumpPackets;

  public boolean unsupportedPacketRegistry() {
    return unsupportedPumpPackets != null;
  }

  public net.minecraft.nbt.NbtList pumpPackets = new net.minecraft.nbt.NbtList();
  public net.minecraft.nbt.NbtList machineZones = new net.minecraft.nbt.NbtList();
  public net.minecraft.nbt.NbtList pendingGraves = new net.minecraft.nbt.NbtList();

  public static SettlementState get(ServerWorld world) {
    return world.getPersistentStateManager().getOrCreate(TYPE, "living_villages");
  }

  static SettlementState read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    SettlementState result = new SettlementState();
    if (nbt.contains("pumpPackets")) {
      var raw = nbt.get("pumpPackets");
      if (raw instanceof net.minecraft.nbt.NbtList list) result.pumpPackets = list.copy();
      else result.unsupportedPumpPackets = raw.copy();
    }
    if (nbt.contains("machineZones")) result.machineZones = nbt.getList("machineZones", 10);
    if (nbt.contains("pendingGraves")) result.pendingGraves = nbt.getList("pendingGraves", 10);
    if (nbt.contains("townsData") || nbt.contains("towns")) {
      String text =
          nbt.contains("townsData")
              ? new String(nbt.getByteArray("townsData"), java.nio.charset.StandardCharsets.UTF_8)
              : nbt.getString("towns");
      JsonObject root = JsonParser.parseString(text).getAsJsonObject();
      if (root.get("schema").getAsInt() != 1)
        throw new IllegalStateException(
            "Unknown Living Villages save version; world data preserved");
      result.towns = root.getAsJsonArray("towns");
      for (var town : result.towns) SettlementPopulation.validate(town.getAsJsonObject());
      if(root.has("workReports"))result.workReports=root.getAsJsonObject("workReports");
      if(root.has("workReportGaps"))result.workReportGaps=root.getAsJsonObject("workReportGaps");
      if (root.has("clinicCooldowns"))
        result.clinicCooldowns = root.getAsJsonObject("clinicCooldowns");
      if (root.has("bathReceipts")) result.bathReceipts = root.getAsJsonObject("bathReceipts");
      if (root.has("placedLogs")) result.placedLogs = root.getAsJsonArray("placedLogs");
      if (root.has("routeReceipts")) result.routeReceipts = root.getAsJsonObject("routeReceipts");
      if (root.has("routes")) {
        result.routes = root.getAsJsonObject("routes");
        RouteRules.validate(result.routes);
      }
      if (root.has("serviceOrders")) result.serviceOrders = root.getAsJsonArray("serviceOrders");
    }
    return result;
  }

  @Override
  public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    JsonObject root = new JsonObject();
    nbt.put(
        "pumpPackets",
        unsupportedPumpPackets != null ? unsupportedPumpPackets.copy() : pumpPackets.copy());
    nbt.put("pendingGraves", pendingGraves.copy());
    nbt.put("machineZones", machineZones.copy());
    root.addProperty("schema", 1);
    root.add("towns", towns);
    root.add("workReports",workReports);root.add("workReportGaps",workReportGaps);
    root.add("clinicCooldowns", clinicCooldowns);
    root.add("bathReceipts", bathReceipts);
    root.add("placedLogs", placedLogs);
    root.add("serviceOrders", serviceOrders);
    root.add("routes", routes);
    root.add("routeReceipts", routeReceipts);
    // NBT strings use a 65,535-byte modified UTF limit. Large construction
    // journals must be byte arrays; the native persistent-state file compresses them.
    nbt.remove("towns");
    nbt.putByteArray("townsData", SettlementJson.encode(root));
    return nbt;
  }

  /** Native callbacks remain non-throwing; failed writes retain dirty state for repair/retry. */
  @Override
  public void save(java.io.File file, RegistryWrapper.WrapperLookup lookup) {
    try {
      saveChecked(file, lookup);
    } catch (java.io.IOException | RuntimeException ex) {
      setDirty(true);
      LivingVillages.LOGGER.error(
          "Settlement save paused; complete image and dirty state retained", ex);
    }
  }

  /**
   * Explicit checked barrier used only by custody, followed by its independent receipt readback.
   */
  void saveChecked(java.io.File file, RegistryWrapper.WrapperLookup lookup)
      throws java.io.IOException {
    if (!isDirty()) return;
    writeImageChecked(file.toPath(), writeNbt(new NbtCompound(), lookup));
    setDirty(false);
  }

  /** Same checked native writer, also used for a detached custody-owned candidate image. */
  static NbtCompound writeImageChecked(java.nio.file.Path file, NbtCompound data)
      throws java.io.IOException {
    NbtCompound root = new NbtCompound();
    root.put("data", data);
    net.minecraft.nbt.NbtHelper.putDataVersion(root);
    var bytes = new java.io.ByteArrayOutputStream();
    net.minecraft.nbt.NbtIo.writeCompressed(root, bytes);
    CustodyFile.write(file, bytes.toByteArray(), CustodyFile.NONE);
    var saved = net.minecraft.nbt.NbtIo.readCompressed(
        file, net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes());
    if (!saved.equals(root)) throw new java.io.IOException("Native settlement receipt readback mismatch");
    return saved;
  }

  public void checkpoint(ServerWorld world) {
    for(var town:towns)try{
      ClerkSources.construction(world,town.getAsJsonObject());ClerkSources.savedOrders(world,town.getAsJsonObject());
    }catch(RuntimeException ignored){ClerkSources.gap(world,ClerkSources.UNATTRIBUTED,"Some source records cannot be observed; original checkpoint remains authoritative.");}
    markDirty();
    world.getPersistentStateManager().save();
  }
}

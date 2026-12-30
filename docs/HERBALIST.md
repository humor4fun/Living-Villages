# Herbalist clinic supplies

![A paid kit goes from herb preparation to a real clinic store](../guidebook/assets/herbalist-orders.svg)

Herbalists prepare the following **service recipes**, identically in Java and Bedrock. These are explicit Living Villages recipes, including the flowers, rather than new vanilla crafting-grid recipes. The outputs are ordinary native items. There are no custom potion effects, instant health grants, infection cures, villager cures or automatic NPC treatment.

| Clinic request | Complete ingredients consumed per order | Native output | Patient use and restrictions |
| --- | --- | --- | --- |
| `herbal_honey`, floral honey / Poison antidote | 1 honey block, 4 glass bottles, 1 dandelion | 4 honey bottles | A living player drinks one bottle normally. Native honey removes **Poison only**, restores up to 6 hunger, and returns one glass bottle. Other effects, including Wither, remain. Honey can be drunk at full hunger. |
| `herbal_stew`, poppy mushroom meal | 1 brown mushroom, 1 red mushroom, 1 bowl, 1 poppy | 1 mushroom stew | A hungry living survival player eats it normally: up to 6 hunger, then one returned bowl. No instant health and no effect removal. Full-hunger survival players cannot eat it. |

Native saturation, consumption time, creative-mode rules and later food-driven regeneration remain the edition's vanilla behavior. Preparing or collecting a kit applies no effect. Unpack and consume each output yourself. Basic Healer treatment is still free, restores up to four hearts with its existing 30-second cooldown, and never requires these supplies.

## Staff and physical setup

1. Assign a living, housed **Herbalist** to an actual **herb room** in the herb clinic, or a greenhouse workstation. Ordinary legacy clinic consulting rooms do not qualify for production. Existing layouts, beds and inventories are not rewritten. Keep the assigned bed, preparation fixture, original room floor/walls/ceiling and workstation standing space intact and loaded.
2. Link an accessible personal ingredient chest/barrel and a **separate public clinic output chest/barrel**. The public store must be within eight blocks of an intact completed clinic treatment station with a living resident Healer attending it. Keep both stores within eight blocks of the Herbalist while attending the assigned workstation. Locate the output between the preparation room and treatment station if necessary. A distant greenhouse needs a nearby clinic; this order does not teleport goods across settlements.
3. Put the complete plain recipe into **one real reusable kit** in the selected input slot. Bedrock uses a vanilla bundle, including colored bundles. Java 1.21.1 accepts an ordinary or colored shulker box, or a native bundle if your world already supports it. A Java bundles experiment is not required when using a shulker box. The kit itself may be named and retain foreign components. Named/custom recipe ingredients are protected rather than spent; supply ordinary ingredients instead.
4. Leave room **inside the kit** for all recipe outputs, and an empty slot in the public output store. Bedrock native bundle weight is enforced: one mushroom stew occupies the whole bundle, so use the exact stew recipe without surplus contents. Native API capacity errors pause before debit. Java shulker contents retain their native components and unused items.

## Make an actual clinic request

**Bedrock:** Mayor → Service orders → New delivery, milling or baking batch → choose floral honey or poppy mushroom meal, the Herbalist, an eligible public clinic store, and the input kit slot. You can also sneak-interact with the Healer and choose **Request Herbalist clinic supplies**. The form describes ingredients and patient effects. This creates one real request for one batch at the selected clinic store; it is not a virtual production total or an unlimited automatic refill.

**Java:** use `/livingvillages workers` for the worker number and `/livingvillages stock` for public store numbers. Look at the assigned Herbalist fixture and run `/livingvillages gardenerstation <worker>` (the shared cultivation station command accepts Herbalists). Use `/livingvillages storage <worker>` for personal input and `/livingvillages storage` for public output while looking at those chests/barrels. Then request:

```text
/livingvillages herbalorder <worker> herbal_honey <input slot 1–54> <clinic public store 1–8>
/livingvillages herbalorder <worker> herbal_stew <input slot 1–54> <clinic public store 1–8>
```

Read **Service orders** or `/livingvillages services` for progress, retained custody and actionable shortages. Supply the named missing ingredient in the selected kit, restore the home/room/fixture, load the original stores, bring the Healer back, or clear output space as instructed. Cancel unused requests and archive finished history with the existing service controls. Requests do not reserve all public inventories; players remain free to contribute or collect goods without penalties.

## Attended ingredient cultivation

The Herbalist shares Gardener's explicit four-corner planting, native harvest, real replanting stock and interruption journal. In the Mayor worker menu choose **Register public garden at my feet**, selecting **poppy or dandelion**. Java uses `/livingvillages gardenplot <worker> dandelion 8` or `poppy`, after assigning the Herbalist fixture with `gardenerstation`. A usable ordinary hoe and real flowers are required. Use dirt/grass, clear standing access and loaded empty cells within sixteen blocks of the assigned station, outside protected building cells. Java's four cells and original single chest/barrel must share one chunk; its store must be within five blocks of the first corner. Bedrock uses the real carried pack and original recovery store.

Flowers yield their native flower drop, then consume a real flower when replanted. They **do not multiply**. Supply additional harvested flowers for recipe kits; mushrooms and honey are supplied native ingredients, not synthetic cultivation yields. Gardener can deliver actual surplus to explicit ingredient-store minimum/maximum targets, preserving its planting reserve. Players assemble recipe kits from those real supplies. Herbalists can likewise deliver surplus flower stacks through the shared garden demand machinery. Existing plants cannot be claimed; edits retire registered cells. Registered plots retain their owner and original recovery store across reloads; choose a different resident for a different plot/profession.

## Recovery and edition limits

Bedrock prepares a detached exact kit clone, then replaces the single input kit with the complete paid kit and moves that whole native item. A saved prepared order searches for its native batch identity; it never reruns the recipe from saved ingredient counts. A delivery failure retains the paid kit at input or output. Taking the kit or replacing its slot cannot cause another batch. Canceling a retained paid kit leaves it accessible in input without a guessed refund. If the original bundle inventory API or native move operation is unavailable, preparation fails before live writes. Mock tests model these APIs; a real Bedrock engine run is still required to validate its serialization/crash behavior.

Restore the room's original structural block types using its saved layout and material palette; substituting water or an unrelated solid block does not repair a damaged shell. Door states may change normally. Keep the order's original personal ingredient-store link until completion. Changing the link pauses preparation or delivery; restore that link or cancel the order rather than creating replacement supplies. A displaced worker must return to the intact station before the retained paid kit can be delivered. Multiple Bedrock kits bearing the same batch identity are an ambiguous recovery: all remain accessible and unchanged for inspection, with no automatic selection, deletion or extra production.

Java uses the existing checked WAL and physical chunk receipts to escrow the whole native kit before admitting the exact paid output. A canceled private operation can return its original unpaid kit; an already admitted paid kit is never manufactured again. Missing/replaced stores, unproven IO, mismatched components, damaged journals and full physical output halves wait for repair; do not replace custody journals with empty files. Retain matching WAL/chunk backups. Shared garden custody remains authoritative for planting/harvest recovery, separately from recipe service custody.

No physical Minecraft, Android or Xbox pass is implied. Full mock/source gates and Java compile/unit/native server GameTests require master admission. Guide rendering, PDF creation and release artifacts remain deferred under the current pause.

## Primary API references

- [Bedrock ItemInventoryComponent](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/iteminventorycomponent?view=minecraft-bedrock-stable), [ItemStack clone and native properties](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/itemstack?view=minecraft-bedrock-stable), [Container native moves and capacity rules](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/container?view=minecraft-bedrock-stable).
- Yarn 1.21.1 build 3: [BundleContentsComponent](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/component/type/BundleContentsComponent.html), [its Builder](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/component/type/BundleContentsComponent.Builder.html), [ContainerComponent native copies](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/component/type/ContainerComponent.html).
- Mojang: [native honey behavior](https://www.minecraft.net/ja-jp/article/taking-inventory--honey-bottle), [native mushroom stew behavior](https://www.minecraft.net/de-de/article/taking-inventory--mushroom-stew), [bundles were still experimental before their later Java release](https://www.minecraft.net/en-us/article/minecraft-snapshot-24w33a).

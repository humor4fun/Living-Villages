# Gravestones (0.20)

After an actual player death, a custom stone marker stores the player's hotbar, ordinary inventory, four armor slots and offhand. Mine the stone to release the stored items onto the ground. The stone itself never drops as an item, including when mined in Creative or with Silk Touch/Fortune. There is no crafting recipe or creative-menu entry. Anyone can break a grave, so family members can help recover each other's belongings.

Interact with the marker to see its owner and original death coordinates. A message gives the grave's coordinates and dimension when capture completes. Empty-inventory deaths also leave a marker. Graves work independently of village discovery in the Overworld, Nether and End.

## Placement and recovery

The first choice is the block cell containing the player's feet when they died. Existing solid blocks, chests and other graves are preserved: placement searches within four blocks horizontally and two blocks upward. Water/lava and a small list of replaceable plants can be replaced. Out-of-world deaths use the last recorded safe footing, or world spawn when no safe footing has been recorded. The original death location remains in the record even when the marker has to move. The [native default spawn height sentinel](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/world?view=minecraft-bedrock-stable#getdefaultspawnlocation) is resolved from loaded surface terrain before placing a fallback grave.

If the area is unavailable or placement/transfer fails, untransferred items remain with their owner under native Keep Inventory. Capture retries after respawning/rejoining and during loaded-world maintenance. An unfinished grave cannot be opened. Recover a pending grave before moving its retained inventory around: a missing or changed source item can require restoring it to finish capture. Items already moved are never cleared a second time from the player's source slot.

The native grave inventory persists across saves and unloaded chunks. Graves do not expire and do not force chunks to load. A 512-record safety ceiling leaves new death inventories with their owners until older graves are recovered. No ender chest, external chest or other player's inventory is captured.

Graves resist explosions, cannot be pushed by pistons and are protected from quarries. Their inventory has no interaction, hopper extraction or visible entity model. If a command/other add-on removes the stone, loaded maintenance restores the marker in replaceable space; occupied foreign blocks are retained. Missing/unloaded inventory entities are never replaced with synthetic copies. Unknown records/markers fail closed for recovery rather than deleting stored items.

Before release, the grave looks for a dry landing above safe solid ground within four blocks horizontally and two vertically, or the nearby breaking player's safe footing. A grave suspended over lava or the void stays closed until a safe platform is available. Loose items have normal pickup, despawn, physics and hazard behavior **after release**; make room to collect them. An explosion does not open a grave.

## Keep Inventory and compatibility

This version enables and maintains the world's **Keep Inventory** gamerule as an internal safety guard, then transfers retained items into the grave. **Experience stays with the player.** It does not intercept lethal damage or simulate death, so native combat and totems decide whether an actual death occurred. Other add-ons that replace death/inventory handling or expect Keep Inventory to be false need compatibility testing. Removing the behavior pack does not automatically reset this native world setting; recover graves before removing the pack, then choose the world's preferred setting yourself.

Items stay as native ItemStacks in a persistent 54-slot entity inventory, preserving native names, durability, enchantments, lore, custom properties and packed-container contents. [Native container moves](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/container?view=minecraft-bedrock-stable#moveitem) handle ordinary slots. Equipment uses native stack copies and a journaled temporary unique name; recovery clears the marked source and restores its original name before opening the grave. Item payloads are never reconstructed from JSON.

Opening removes the carrier's damage guard and uses [native entity death](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/entity?view=minecraft-bedrock-stable#kill) to release its inventory once. The inventory's [private flag is false](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/entityreference/examples/entitycomponents/minecraftcomponent_inventory?view=minecraft-bedrock-stable), its entity/block loot tables are empty, and native mob/entity drop rules are enabled only for the synchronous release call and restored immediately afterward. No per-item scripted spawn loop is used. Registry records and carrier metadata provide recovery journals; native inventories hold the actual items. UUIDs, building layouts, village saves and machine inventories are unchanged.

## Validation status

Automated tests model native moves/death drops and inject storage, journal, block, spawn and release failures. They cover item metadata, equipment handoffs, multiplayer deaths, three dimensions, void fallback, unloaded chunks, safe release and repeat-break protection. These do not prove native engine schemas, death-event component availability, atomic world saves, native equipment semantics, container death drops, fluid behavior or device performance. Retail Minecraft, Android and Xbox/split-screen acceptance remain **pending**; see [the device checklist](TESTING.md).

# Framed quarry and item transport

Version 0.12 adds four craftable blocks: **Framed Quarry**, **Quarry Frame**, **Item Pipe**, and **Directional Item Pump**. They use original geometry and vanilla materials. [Block schematics](previews/machinery.png) show the generated models, rather than Minecraft screenshots. No experimental toggles or commands are required for normal setup.

```mermaid
flowchart LR
  Fuel[Fuel chest] --> Quarry[Framed quarry]
  Frame[Rectangular boundary frame] -. excavation bounds .-> Quarry
  Quarry --> Output[Output chest]
  Output --> Pump[Directional pump]
  Pump --> Pipes[Item pipes]
  Pipes --> Storage[Destination chest or barrel]
```

## Crafting

Recipes appear in the crafting table after obtaining an iron ingot. In the patterns below, spaces are empty slots.

| Block | Pattern, top to bottom | Ingredients | Result |
| --- | --- | --- | --- |
| Framed Quarry | `IRI / IPI / IFI` | I = iron ingot; R = redstone; P = diamond pickaxe; F = furnace | 1 |
| Quarry Frame | `NNN / NSN / NNN` | N = iron nugget; S = stick | 8 |
| Item Pipe | `IGI / G G / IGI` | I = iron ingot; G = glass | 16 |
| Directional Item Pump | `IRI / IPI / IRI` | I = iron ingot; R = redstone; P = piston | 1 |

The pickaxe is a crafting ingredient; the installed drill harvests at unenchanted diamond-pickaxe capability. Fortune, Silk Touch, experience collection and drill wear/upgrades are not implemented. Pumps need no fuel in this first version; the quarry consumes fuel.

## Set up a quarry

1. Choose the excavation site in the Overworld. Place the quarry at one corner of a complete, level rectangle made from Quarry Frames. Either horizontal orientation works. Outer sides may be **4–17 blocks**, including their corners. Only the interior is excavated, beginning one block below the frame.
2. A **5 × 5** outer frame is a useful starter. It needs the controller and 15 frame blocks, enclosing a 3 × 3 dig area. Two frame recipes provide enough blocks. At the default 16-layer depth it visits 144 cells; five coal/charcoal can mine that many solid blocks.
3. Place separate fuel and output chests or barrels within eight blocks of the controller. Both halves of a double chest count as one inventory, so they cannot serve as separate fuel/output storage.
4. Interact with the quarry and choose **Detect rectangular frame**. Review the displayed bounds. Choose **Link fuel chest**, close the form, then interact with that chest. Repeat with **Link output chest**.
5. Put supported fuel in the linked fuel chest. Before excavation starts, use **Change depth** to cycle through 8, 16, 32 or 64 layers, as the world's minimum height allows. The default is 16 layers, reduced to 8 close to the bottom.
6. Choose **Start / retry**. The controller displays progress, depth, linked chest coordinates, fuel reserve and the latest pause reason. **Pause** stops new work. A previously journaled operation may finish recovery first.

Example 5 × 5 frame, viewed from above (`Q` = quarry, `F` = frame, `.` = interior):

```text
Q F F F F
F . . . F
F . . . F
F . . . F
F F F F F
```

Normal interaction opens controls. Sneak while holding an item to place/use that item against a machine without opening its form. Touch and controller form behavior still needs device acceptance.

The frame and depth remain pinned once digging begins. Pause to change chest links. To start a different excavation, dismantle and reposition the controller, then detect the new frame. Dismantling retires its saved progress and any remaining already-burned fuel credit; items in the linked chests stay there. A controller with pending recovery cannot be mined until that operation is settled. Overlapping registered excavation volumes are rejected.

## Fuels

Fuel is paid per successfully mined solid block. Air costs nothing. The quarry consumes the first supported, plain stack in the fuel chest only when it needs another fuel unit and has room for all current drops. Named, enchanted or otherwise customized fuel items are left alone. Unused burn credit survives pauses and reloads.

| Fuel | Solid blocks per item |
| --- | ---: |
| Coal | 32 |
| Charcoal | 32 |
| Coal block | 320 |
| Blaze rod | 48 |
| Dried kelp block | 80 |
| Supported Overworld logs or planks | 6 |
| Stick | 2 |

The nine supported wood species are oak, spruce, birch, jungle, acacia, dark oak, mangrove, cherry and pale oak. Charcoal provides a renewable option alongside whole-tree harvesting. Fuel values are quarry balance values; this system does not change furnace recipes.

## Connect pipes and pumps

1. Place a pump directly beside the source chest/barrel. Interact with the pump while stopped and choose its output-arrow direction: north, south, west, east, up or down.
2. Put the source behind the arrow. Place an ordinary Item Pipe against the output face, or put the destination chest or barrel directly there. Extend a tip from any face. The new segment stays straight and a free port on the old tip turns to meet it. Only the two gold ports carry cargo.
3. For an S-shaped offset, click either end toward the gap marked x. Both ends turn. Breaking the bridge straightens the ends along the connections that remain.

   ```text
   Before      After
   ───         ──┐
     x           │
     ───         └──
   ```

4. Choose **Start / retry**. Each pump holds one native item in transit. Wait for a full output to clear. Up to **128 pipe segments** may connect the pump and the destination, including vertical turns. Loops, side entry and branches cannot deliver.
5. Restore the original ports and loaded chunks for a stopped packet, even if a different line reaches the same chest. **Sneak-use with an empty hand** to straighten a bend or cycle the straight axes **Y → X → Z → Y**. Rebuild a turn by extending the repaired tip.

An effective quarry layout is output chest → pump → pipes → storage. Draining the output chest lets a storage-full quarry resume automatically. Additional pumps can feed the fuel chest from another chest. Native transfers preserve names, lore, enchantments and other item data; items are never held in scripted pipe buffers or discarded into the world. Pumps transfer items between chests, trapped chests and barrels. Furnaces and third-party machine inventories need future slot-specific adapters. Adjacent double-chest endpoints are conservatively excluded when they could alias the source; barrels provide unambiguous endpoints.

Old straight pipes retain their saved orientation. Missing orientation defaults to vertical. The same Item Pipe, recipe and drops serve all twelve elbow orientations. Both editions use six-pixel-wide arms. Java follows their union for selection and collision. Bedrock uses the single box enclosing both arms.

## Pauses, protection and recovery

- Full output pauses **before** consuming fuel or removing a block. All drops from one block must fit together. Empty storage or drain it through a pump to resume.
- Unloaded frame/working-area/container/path positions or no nearby Overworld player pause work. No chunks are forced loaded, and there is no offline catch-up. Returning resumes saved progress and fuel credit.
- Broken frames, missing/replaced storage, insufficient fuel, liquids, waterlogged blocks, containers, bedrock, machinery and nonterrain blocks pause new mining. Clear the obstruction or repair the setup before retrying. The initial supported targets are ordinary terrain and vanilla ores; arbitrary player-built stone can still match ordinary terrain, so the deliberately selected frame bounds matter.
- Completed and currently building Living Villages structure volumes are protected. Other addons can tag blocks `living_villages:quarry_protected`. Custom terrain may opt in with `living_villages:quarry_mineable`, provided its drops are plain stackable items; hard-protected blocks and inventories always take precedence. Special metadata-bearing mining drops remain unmined, while pipes can transport such items natively.
- Mining uses the current native loot table with a diamond pickaxe; `doTileDrops=false` disables collection. Ordinary physics such as falling gravel and liquid flow remain native.
- A per-controller journal saves the target permutation, planned changed inventory slots, next cursor and fuel credit before mutation. Recovery checks current terrain and slot contents before finishing the saved operation. Unloaded data waits; conflicting player/container changes are preserved and shown as a recovery conflict. Linked chests are reserved from pumps and other quarry work while an operation is pending.
- If recovery reports a conflict, restore the recorded block/slot state or inspect the saved journal before retrying; the addon does not overwrite arbitrary replacements. Chests remain player-accessible for that repair. Native hoppers and other addons can change inventories outside these script locks. The journal handles ordinary interrupted writes but cannot provide an atomic database transaction across Minecraft's world/inventory/property saves or distinguish every coincidentally matching external edit after a crash.

There are at most **16 registered quarries and 64 pumps** per world. Up to four eligible quarries and four pumps are serviced every ten game ticks, with round-robin scheduling when more are active. A lone active quarry nominally processes up to two cells per second at 20 TPS. Actual tablet/console performance and native inventory/loot semantics require playtesting.

Machinery uses separate versioned world dynamic properties. Existing village layouts, inventories, contributions, terrain journals and pack UUIDs remain unchanged. Invalid machinery records pause machinery and preserve saved data for inspection.

## Pump mechanism feedback

The gold collar retracts toward the source on committed extraction, then extends toward the arrow only on successful outlet admission. A raised side latch means waiting; paused machinery rests idle. The stepped poses use the same six-face direction as the pump arrow. Empty input, full output and damaged/unloaded routes do not run an idle transfer loop. Read the pump status and restore the reported source, capacity or route.

Bedrock changes block geometry permutations after native custody operations. Java changes synchronized block states after a proved source receipt or checked private arrival publication. Pulses last about ten game ticks; stopped poses are restored after reload, with no saved success pulse replay. Visual updates do not write inventory or change the existing receipt/WAL protocol. Returning cargo does not masquerade as an outlet push. Pumps retain their current crafted iron/redstone/piston recipe and fuel-free operation; no new staffing requirement is introduced.

Authored instructions and source geometry reviewed for issue #34. Generated guide/PDF/release checks remain deferred under the artifact pause; graphical Minecraft, Android and Xbox visual acceptance is still unperformed.

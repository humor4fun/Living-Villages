# Contribution flow illustration source

Issue #17 adds `scene--supply-flow` to the authored commission page. The recipe
uses two complete `cottage/parlor` blueprints at decoration version 3, native log
and cobblestone blocks, and an enlarged hopper with pinned native terrain
textures. The second cottage keeps its geometry, states and UVs; an x-slice is
desaturated to illustrate unfunded work. The 40% label is an example, not live
progress, a material-count calculation, or construction placement order.

The camera, output size, hopper placement and gray-block mask are serialized
model inputs. Both renderer source inventories include the new recipe and face
adapter. Existing scenes retain their models and default camera; the cover's
village model is guarded by a source digest regression check. No cover source or
generated artwork is changed.

Manual instruction review used the actual implementations:

- Bedrock `main.js` `carriedSupplies`/`contribute` reads the interacting player's
  inventory through the container API, applies `domain.js` `donationPlan` and
  `economy.js` `planSupplies`, and restores inventory/credit on failure.
- Java `SettlementRuntime.deliver` uses the native player inventory, item tags,
  `ItemStack.decrement`, special-item filtering and a settlement checkpoint.
  Both delivery paths cap each resource at the current project's missing amount.
- Bedrock `remainingCredit` and Java settlement completion subtract only project
  needs. Existing surplus credit can therefore help later projects. The diagram
  does not invite overdelivery or imply automatic collection from chests.
- Builder credit is distinct from worker-carried supplies and service products.
  No gameplay, clinic care, store access, UUIDs, native metadata, layouts, saves
  or pending-operation recovery behavior changes in this source-only issue.

Focused tests inspect native blueprint fidelity, masks, source fingerprints,
cover stability, labels/caption, alpha-preserving desaturation, hopper faces and
default face identity. The Python source test does not call the rasterizer or
write images. Full npm/source checks remain manager-owned on the frozen head.
Java compile/unit/server tests are not affected by these guide-only changes;
no native pass is claimed or inherited from an older head.

**DEFERRED:** actual rendered scene, browser/Letter page fit, caption/label
legibility, gray/color distinction, cover pixel comparison and PDF inspection.
Review these in the authorized grouped artifact batch. Rendering, PNG/PDF
generation, packaging and publication remain paused. Hosted CI is billing
locked; no graphical Minecraft, Android or Xbox acceptance is claimed.

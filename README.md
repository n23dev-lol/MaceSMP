# MaceSMP 1.2.0

Paper / Purpur **1.21.11**, Java 21. Package `com.macesmp.plugin`.

Build: `mvn clean package` -> `target/MaceSMP-1.2.0.jar` (also built by `.github/workflows/build.yml`).

## What it does
- **Only 12 Maces exist on the server**, one per ability (Spear, Teleport, Shieldbreaker, Tomahawk, Tank, Thunder, Blast, Vampire, Anchor, Stonewall, Sovereign, Cursed Domain).
- Admins place a single-use **forge** with `/macesmp forge <ability>`: a pedestal built from vanilla blocks with a floating Mace and a hologram of the recipe. Right-click it holding the ingredients (recipes in `config.yml`, exact amounts are taken from stacks). The forge disappears and the server is told a powerful weapon was forged (ability not revealed).
- **Ritual:** right-clicking the forge starts a 15 minute ritual (`ritual.duration-seconds`). The crafter must stay within `ritual.radius` blocks of the forge. A boss bar shows everyone the crafter's name and the forge coordinates (never the ability). If the crafter dies, leaves the area or logs off, the ritual fails and the ingredients drop at the forge; the forge resets. Only one ritual can run at a time. Surviving gives the Mace and removes the forge.
- A Mace only works while it is **anywhere in the holder's own inventory** (passive and ultimate). Ultimate: **Shift + Right-Click** with the Mace in hand.
- One Mace per player. It cannot go into chests, ender chests, barrels, shulkers, hoppers, item frames, armor stands or bundles.
- Dropping it (or dying, even with keepInventory) leaves an **invulnerable item with a live 60s countdown**. Nobody picks it up -> it is deleted and the server is told it decayed. A killer can pick it up.
- **Texture pack:** lives in `resourcepack/` in this repo. The GitHub Action builds it together with the jar and publishes both in the release `latest` (jar + `MaceSMP-pack.zip`), so the pack always matches the plugin. The plugin sends it on join (`resource-pack.*` in `config.yml`), gives each mace the item model `macesmp:<ability>`, and reports load failures to the player and console. `/macesmp pack` resends it.
- Maces are Density II, Wind Burst I (turn off with `mace.wind-burst-enabled: false`), unbreakable, and cannot be enchanted, disenchanted, renamed, repaired or modified.
- `/macesmp holders` (admin GUI) / `/macesmp status`: state of every Mace, holder, last online time, decay timer.
- Global Netherite cap (only Tank wears netherite), global spear lunge limiter (1 lunge / 30s, Spear ability 3 / 30s), `/trust`, `/untrust`, `/cooldown`.
- **InvSee++ support**: Maces an admin adds to or removes from a player through `/invsee` (online or offline) update `/macesmp status` and `/macesmp holders` immediately. Admins need `macesmp.admin` to move a Mace in or out.
- **Hand forges**: `/macesmp forge hand` stores the item in your main hand (e.g. a shulker box of gear) in a single-use forge. Recipe, ritual time and radius are under `forge.hand` in `config.yml`. Same ritual rules as the Mace forges, but they run separately. `/macesmp forge remove hand [all]` returns the item to you.
- **Cursed Domain** blocks wind charges in and into the dome. **Sovereign**'s Time Stop stops frozen players from placing anything (blocks, cobwebs, buckets, boats).
- **Rollback safe (InventoryRollbackPlus etc.)**: every Mace has a unique id checked against `maces.yml`. Restored duplicates, decayed or already claimed Maces are removed from inventories, cursors and ender chests (on join and every 0.5s). A restore that deletes a holder's Mace releases it after a short grace period so no phantom owner remains.
- Crash-safe `players.yml`, `maces.yml` and `forges.yml` (atomic writes).

## Abilities
Obtainable (join + reroll): Spear, Teleport, Shieldbreaker, Tomahawk, Tank, Thunder, Blast, Vampire, **Anchor**, **Stonewall**.

Anchor and Stonewall counter mace play: Anchor cancels wind charge boosts and pulls enemies to the ground, Stonewall resists smashes and removes fall distance inside its ring. To make either one special/admin-only, change its `obtainable` flag in `AbilityType.java` to `false`.
Special / unobtainable (admin only via `/macesmp setability <player> <ability>` or the admin GUI): **Sovereign** (alias `time`) and **Cursed Domain** (alias `domain`). Holders of a special ability cannot reroll it away.

## Lunge limits with LungeCooldown
Install **LungeCooldown 3.2** next to MaceSMP (MaceSMP soft-depends on it and finds it automatically; the console prints "Hooked into LungeCooldown"). LungeCooldown blocks the lunge; MaceSMP decides the charges: 1 lunge per 30s window, 3 for the Spear ability, unlimited during the Spear ultimate. Set `lunge-1/2/3` to `30s` in its config. Without LungeCooldown, MaceSMP falls back to a less reliable built-in limiter.

## Design notes
- Tank-made netherite pieces are tagged in their PersistentDataContainer, so only those revert to diamond. Real netherite armor owned by other players is never converted.
- The lunge limiter counts a spear use as a lunge only if the spear has the Lunge enchantment (`spear-require-lunge-enchant`). Set it to `false` to count every spear use.
- Thunder true damage and Blast shock damage/explosions are applied one tick after the hit, behind a re-entrancy guard, so they cannot loop.
- Trusted players (and the owner) are immune to the owner's ability effects.
- Soulbound Mace may still be used in anvils, enchanting tables, grindstones and smithing tables; it cannot go into any storage container.

## Permissions
`macesmp.use` (default true), `macesmp.trust` (default true), `macesmp.admin` (default op).

## Changes in this update
- Anchor passive: wind charges thrown by untrusted players near an Anchor owner are cancelled (`anchor.block-wind-charges`).
- Cursed Domain: trapped players get Weakness (cannot deal damage), Slowness III, Nausea and a Curse Mark; red wireframe dome with a particle budget (`dome-particles-per-pass`); marked enemies show red particles above their head.
- Sovereign: Slowness after the freeze ends (`sovereign.post-freeze-*`).
- Shieldbreaker: shields are only broken the vanilla way (axes). Shields you break stay on cooldown longer, and your own recovers faster.
- Mace Upgrade item is invulnerable (explosions, fire, lava, cactus) and rescued from the void.
- Maces cannot be enchanted; Wind Burst and Density are applied by the plugin according to `mace:` in the config.

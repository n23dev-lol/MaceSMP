# MaceSMP 1.2.0

Paper / Purpur **1.21.11**, Java 21. Package `com.macesmp.plugin`.

Build: `mvn clean package` -> `target/MaceSMP-1.2.0.jar` (also built by `.github/workflows/build.yml`).

## What it does
- Soulbound Mace per player with one of 7 abilities (Spear, Teleport, Shieldbreaker, Tomahawk, Tank, Thunder, Blast).
- Tiers +1..+5 (start +3). PvP kill +1, death -1. Damage scales per tier. Ultimates unlock at +5 via **Shift + Right-Click** (no smash needed).
- Global Netherite cap (only Tank can wear it; Tank diamond armor becomes netherite and reverts to diamond when removed or when the ability changes).
- Global spear lunge limiter: 1 lunge / 30s, Spear ability 3 / 30s, unlimited during the Spear ultimate.
- `/trust`, `/untrust`, `/cooldown`, `/macesmp <gui|help|setability|settier|give|reload>`.
- Crash-safe `players.yml` (immediate saves, 60s autosave, atomic writes, save on quit and disable).
- Craftable Ability Reroll and Mace Upgrade items (recipes in `config.yml`).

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
- Shieldbreaker: any weapon (swords included) breaks shields (`shieldbreaker.break-with-any-weapon`).
- Mace Upgrade item is invulnerable (explosions, fire, lava, cactus) and rescued from the void.
- Soulbound Mace cannot be enchanted; it gets Wind Burst I automatically at tier +4 and above.

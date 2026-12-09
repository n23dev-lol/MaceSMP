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

## Design notes
- Tank-made netherite pieces are tagged in their PersistentDataContainer, so only those revert to diamond. Real netherite armor owned by other players is never converted.
- The lunge limiter counts a spear use as a lunge only if the spear has the Lunge enchantment (`spear-require-lunge-enchant`). Set it to `false` to count every spear use.
- Thunder true damage and Blast shock damage/explosions are applied one tick after the hit, behind a re-entrancy guard, so they cannot loop.
- Trusted players (and the owner) are immune to the owner's ability effects.
- Soulbound Mace may still be used in anvils, enchanting tables, grindstones and smithing tables; it cannot go into any storage container.

## Permissions
`macesmp.use` (default true), `macesmp.trust` (default true), `macesmp.admin` (default op).

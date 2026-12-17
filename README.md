# Ramiel – Minecraft 1.21.1 (NeoForge)

Adds **Ramiel** (5th Angel, Evangelion) as a giant boss.

## What it does
- **Shapeshifting** – regular blue octahedron with a red core. When charging, the panels split apart and the body spikes; when drilling, it pinches into a long drill.
- **Giant explosions** – locks onto you (~1.5 s warning with a spark line), then fires a beam that damages everything on the line and detonates a power-16 explosion at the impact point plus 4 smaller ones around it (TNT = 4).
- **Drilling** – if you're 10+ blocks below the surface, Ramiel morphs into a drill, flies over you, bores straight down and tunnels toward you, damaging anything near the tip.
- Boss bar, 600 HP, immune to fire / explosions / fall / drowning / knockback, ignores effects.
- Respects the `mobGriefing` gamerule (no block damage if it's off).

## Use in game
Creative inventory → Spawn Eggs → **Ramiel Spawn Egg**, or `/summon ramiel:ramiel ~ ~ ~`.
(Creative-mode players are targeted too, so you can test it.)

## Build
1. Install JDK 21.
2. In this folder run `gradle wrapper --gradle-version 8.10.2` once (or copy `gradlew`, `gradlew.bat` and `gradle/` from the official NeoForge MDK).
3. `./gradlew runClient` to test, `./gradlew build` to produce `build/libs/ramiel-1.0.0.jar` for your mods folder.

If Gradle complains about versions, bump `net.neoforged.moddev` in build.gradle and `neoForge.version` to the latest 21.1.x.

## Tuning
Constants at the top of `RamielEntity.java`: size, HP (in `createRamielAttributes`), explosion power, charge time, drill depth threshold, hover distance, etc.

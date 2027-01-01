# AntiCheat

Paper plugin for Minecraft 1.21+ (Java 21+). The built jar is in `dist/`.

## Install
Drop the jar into `plugins/` and restart the server.

## Permissions (LuckPerms)
    /lp group staff permission set anticheat.alerts true
    /lp group admin permission set anticheat.admin true

Ops have both by default. `anticheat.bypass` skips all checks for a player.

## Commands
- `/ac alerts` toggles your alerts
- `/ac reload` reloads config.yml

## Checks
- **TriggerBot (Streak)**: 15 attacks in a row with no missed swing
- **TriggerBot (Delay)**: 8 of the last 10 attack delays identical

A flag is a reason to watch a player, not proof. Thresholds are in `config.yml`.

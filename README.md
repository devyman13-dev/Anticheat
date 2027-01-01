# AntiCheat

Paper plugin for Minecraft 1.21.4+ (Java 21+). The built jar is in `dist/`.

## Install
Drop the jar into `plugins/` and restart the server.

## Permissions (LuckPerms)
    /lp group staff permission set anticheat.alerts true
    /lp group admin permission set anticheat.admin true

Ops have both by default. `anticheat.bypass` skips all checks for a player.

## Commands
- `/ac alerts` toggles your alerts
- `/ac client <player>` shows their client and mod channels
- `/ac reload` reloads config.yml

## Checks
| Type | Checks |
| --- | --- |
| TriggerBot | hit streak, repeated delay, instant cooldown hits |
| Combat | jump reset, reach, aimassist, killaura, autoclicker, criticals, autototem, anti-knockback |
| Movement | flight, speed, noslow, nofall, jesus, spider, step, timer |
| X-ray | fake ores, flags players who dig to them |
| World | fastbreak, nuker, fastplace, scaffold, fastuse, fastbow, cheststealer |

A flag is a reason to watch a player, not proof. Alerts only: nobody is kicked or banned.
Toggle and tune each check in `config.yml`.

Client-only cheats (ESP, tracers, fullbright, freecam) send nothing to the server and cannot be detected.

# Compass to Map

Turn structures and biomes found with Explorer's Compass, Nature's Compass, or Structure Compass into JourneyMap waypoints without copying coordinates by hand.

When either compass finishes a search, Compass to Map creates the waypoint immediately. It can handle structures, biomes, or both, depending on which compass mods are installed.

## Features

- **Automatic waypoints** — records each successful compass result in JourneyMap.
- **Useful colours** — uses category colours for familiar structures and stable generated colours for modded structures.
- **Safer discovery messages** — shows coordinates to everyone and gives operators a clickable `/tp` suggestion.
- **Chat fallback** — still reports the discovery when JourneyMap integration is unavailable.

The config can toggle structure detection, biome detection, discovery messages, category colours, and persistent waypoints.

## Dependencies and limitations

At least one of [Explorer's Compass](https://modrinth.com/mod/explorers-compass), [Nature's Compass](https://modrinth.com/mod/natures-compass), or [Structure Compass](https://www.curseforge.com/minecraft/mc-mods/structure-compass) (NeoForge 1.21.1 / Forge 1.20.1) is required. [JourneyMap](https://modrinth.com/mod/journeymap) is required to create waypoints; without it, discoveries are reported in chat only.

JourneyMap integration is available on Forge and NeoForge and on Fabric 1.21.4 or newer. Fabric 1.20.1 and 1.21.1 gained it in version 2.1.0; earlier releases for those two versions report discoveries in chat only. Forge 1.20.1 targets JourneyMap 5.10.5. Fabric 1.20.1 and newer cells use JourneyMap 6.x. Fabric builds also require [Forge Config API Port](https://modrinth.com/mod/forge-config-api-port).

All Rights Reserved. Modpack inclusion is allowed without permission or credit.

[Source](https://github.com/KURONAMI333/compass-to-map)

## Published builds

The table lists files attached to the public GitHub release; choose the file for your Minecraft version and loader.

| Minecraft | NeoForge | Forge | Fabric |
|---|:---:|:---:|:---:|
| 1.20.1 | — | Yes | Yes |
| 1.21.1 | Yes | Yes | Yes |
| 1.21.4 | Yes | — | Yes |
| 1.21.11 | Yes | — | Yes |
| 26.1.2 | Yes | — | Yes |
| 26.2 | Yes | — | Yes |

Fabric 1.20.1 and 1.21.1 gained JourneyMap waypoints in version 2.1.0; earlier releases for those two versions only show discovery messages.

## Downloads and support

Downloads: [CurseForge](https://www.curseforge.com/minecraft/mc-mods/compass-to-map) · [GitHub Releases](https://github.com/KURONAMI333/compass-to-map/releases/tag/v2.0.4).

For bugs and questions, comment on the [CurseForge page](https://www.curseforge.com/minecraft/mc-mods/compass-to-map) or DM [@kuronami333 on X](https://x.com/kuronami333).

[Source](https://github.com/KURONAMI333/compass-to-map) · [License](LICENSE)

## Download filenames

From version 2.1.1, release files use `compass-to-map-journeymap-<modversion>+<loader>-<minecraft>.jar`, for example `compass-to-map-journeymap-2.1.1+neoforge-1.21.1.jar`.

Turn structures and biomes found with Explorer's Compass, Nature's Compass, or Structure Compass into JourneyMap waypoints without copying coordinates by hand.

**Also available for [Xaero's Minimap](https://www.curseforge.com/minecraft/mc-mods/compass-to-map-xaeros) and [FTB Chunks](https://www.curseforge.com/minecraft/mc-mods/compass-to-map-ftb).**

When any supported compass finishes a search, Compass to Map creates the waypoint immediately. It handles structures, biomes, or both, depending on which compass mods are installed.

## Features

- **Automatic waypoints** — records each successful compass result in JourneyMap.
- **Useful colours** — uses category colours for familiar structures and stable generated colours for modded structures.
- **Safer discovery messages** — shows coordinates to everyone and gives operators a clickable `/tp` suggestion.
- **Chat fallback** — still reports the discovery when JourneyMap integration is unavailable.

The config can toggle Explorer's Compass, Nature's Compass, Structure Compass, discovery messages, category colours, and persistent waypoints.

## Dependencies and limitations

At least one of [Explorer's Compass](https://www.curseforge.com/minecraft/mc-mods/explorers-compass), [Nature's Compass](https://www.curseforge.com/minecraft/mc-mods/natures-compass), or [Structure Compass](https://www.curseforge.com/minecraft/mc-mods/structure-compass) (supported on NeoForge 1.21.1 and Forge 1.20.1) is required. [JourneyMap](https://www.curseforge.com/minecraft/mc-mods/journeymap) is required to create waypoints; without it, discoveries are reported in chat only.

JourneyMap integration is available on Forge and NeoForge and on Fabric 1.21.4 or newer. Fabric 1.20.1 and 1.21.1 gained it in version 2.1.0; earlier releases for those two versions report discoveries in chat only. Forge 1.20.1 targets JourneyMap 5.10.5. Fabric 1.20.1 and newer cells use JourneyMap 6.x. Fabric builds also require [Forge Config API Port](https://www.curseforge.com/minecraft/mc-mods/forge-config-api-port).

All Rights Reserved. Modpack inclusion is allowed without permission or credit.

Bugs and questions: comment on the CurseForge page, or DM @kuronami333 on X.

[Source](https://github.com/KURONAMI333/compass-to-map)

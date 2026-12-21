# Changelog

## v2.2.0 - 2026-12-22

### Added
- Support [Structure Compass](https://www.curseforge.com/minecraft/mc-mods/structure-compass) on NeoForge 1.21.1 (4.2.1+) and Forge 1.20.1 (2.3.0+).
- Add `feature.enableStructureCompass` config toggle (enabled by default).
- Resolve surface Y and preserve the structure's target dimension on JourneyMap waypoints, while guarding against carried-over or stale compass readings.

## v2.1.1 - 2026-11-10

- Use the same release filename format for both map editions: `compass-to-map-<journeymap|xaero>-<modversion>+<loader>-<minecraft>.jar`.
- Fix JourneyMap 5.10.5 waypoint registration on Forge 1.20.1.
- Fix waypoints not appearing on Forge 1.20.1 when Forge is older than 47.4.
### Fixed
- Fix missed discoveries when an older found compass precedes another compass in the inventory or offhand.
- Suppress every carried-over result observed at login, including multiple compasses for the same biome.
- Correct the minimum Minecraft version of the Fabric 1.21.11 build.
- Clarify JourneyMap support in Fabric 1.20.1 and 1.21.1 since 2.1.0.

Earlier release notes are available in the [GitHub releases](https://github.com/KURONAMI333/compass-to-map/releases).

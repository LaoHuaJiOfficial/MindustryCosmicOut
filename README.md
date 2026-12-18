# Cosmic Out

[中文 README](README.zh-CN.md)

Java library mod for Mindustry campaign starmaps, sector logistics, and planetary logistics. It provides the starmap renderer/UI and logistics block types; the blocks and sprites themselves are defined by mods that depend on it.

- Minimum game version: `160.8`
- Internal name: `cosmic-out`
- Main class: `mod.CosmicOut`
- Example addon: [`example/`](example/) (`cosmic-out-example`)

## Highlights

- Independent 3D starmap preview renderer with sun-aligned lighting, clouds, atmosphere, and a self-contained bloom pass.
- Effective-content framing: detects visible pixel bounds (including atmosphere and bloom), centers on the planet, crops, and scales the result into a truly transparent preview texture.
- Hex-unit sizing with `size` for the starmap footprint and `renderSize` for the actual drawn preview texture size, plus optional 2D `sprite` icons and a planet-relative `camScale` multiplier for oversized extra content such as rings.
- Unified starmap view: all solar systems are shown together, with a top-left system selector that jumps to a system instead of hiding the others.
- Mobile-aware preview limits and cache management.
- Twelve sector and planetary logistics block types with shared configuration fields and statistics UI.

## Overview

| System | Scope | Type prefix |
|--------|-------|-------------|
| Sector logistics | sector → sector (same planet) | `Item` / `Liquid` / `Payload` + `LaunchPad` / `LandingPad` |
| Planetary logistics | planet → planet (starmap) | `Planetary` + the same suffixes |

Also includes starmap UI and sector/planet logistics statistics dialogs.

## Starmap

Place `starmap.hjson` in the mod root. On content load, `StarMapScanner` scans every enabled mod. Coordinates are local to each planet's solar system.

```hjson
planets: [
  { name: sun, axis0: 0, axis120: 0, size: 3 }
  { name: erekir, axis0: 6, axis120: -1, size: 1 }
  { name: serpulo, axis0: 4, axis120: -12, size: 2 }
  { name: my-ringed-planet, axis0: -14, axis120: 8, size: 2, camScale: 3, renderSize: 4 }
]
```

### Fields

| Field | Default | Description |
|-------|---------|-------------|
| `name` | required | Planet content ID; must already exist in enabled content. Unknown entries are skipped with a warning |
| `axis0` | `0` | Hex coordinate, axis 0 |
| `axis120` | `0` | Hex coordinate, 120° axis (third axis = `-(axis0 + axis120)`) |
| `size` | auto | Starmap footprint radius in hex lengths; controls the occupied hex range and the default drawn size. Auto is `2` for suns and derived from the planet visual radius for planets (clamped to `0.5–2`); explicit values are clamped to `0.5–4` |
| `renderSize` | auto | Actual drawn preview texture radius on the starmap in hex lengths, not output texture pixels. Omitted means `size`; the drawn square side is `2 × renderSize` hex lengths. The internal output texture resolution is derived automatically from the drawn size at a fixed preview density and bounded by mobile/hardware limits |
| `camScale` | `1` | Preview camera distance multiplier relative to the planet's original automatic framing. Increase for planets whose extra content (rings, large glow, etc.) extends far beyond the planet body. Values `<= 0` fall back to `1`; alias `cameraScale` |
| `sprite` | — | Optional atlas region name. If found, the region is drawn directly on the starmap instead of the 3D preview; lookup is by atlas region only and missing regions fall back to the 3D preview |

### Preview rendering

- Each preview is rendered lazily and cached by planet, output resolution, and `camScale`. Mobile caches at most `32` previews.
- A working buffer of up to twice the requested resolution is used, capped by the same preview size limits. The effective pixel bounds, including atmosphere and bloom/glow, are detected; the region is cropped around the projected planet center and rescaled into the requested render box.
- Previews use a transparent background and straight-alpha output; planet orientation and sunlight direction follow the starmap sun's direction.
- `size` controls the starmap footprint radius and default drawn size, while `renderSize` controls the actual drawn texture radius on the starmap; neither takes pixel values. Output texture resolution is derived internally from the drawn size.
- `camScale` multiplies the preview camera distance relative to the planet's original automatic framing. If oversized extras still touch or cross the preview edge, increase it further.

### Starmap UI

All solar systems are always displayed together; selecting a system never hides the others. When multiple systems are registered, the top-left reference selector shows an "All Systems" entry followed by each system, colored by its planet icon color. Selecting an entry jumps to and centers that system. The selector is hidden when only one sun is present.

The view automatically centers and fits all visible planets, and manual zoom, pan, and recentering remain available. If the same planet is registered by multiple mods, the later-loaded entry replaces the earlier one. Only planets registered on the starmap (excluding suns) can be used as `Planetary*` destinations.

Example: [`example/starmap.hjson`](example/starmap.hjson)

## Block Types

Add `dependencies: [cosmic-out]` in your mod's `mod.hjson`. The twelve type names below are registered by `ClassMapRegister`; examples are in [`example/content/blocks/`](example/content/blocks/).

### Sector logistics (6 types)

Launch pads target a `Sector`; landing pads receive from other sectors.

| Type | New fields |
|------|------------|
| `SectorItemLaunchPad` | `maxPath` |
| `SectorItemLandingPad` | — |
| `SectorLiquidLaunchPad` | `maxPath`, `launchVolume` |
| `SectorLiquidLandingPad` | `landingVolume` |
| `SectorPayloadLaunchPad` | `maxPath`, `payloadCapacity`, `payloadLaunchCount` |
| `SectorPayloadLandingPad` | `payloadSpeed`, `payloadRotateSpeed` |

### Planetary logistics (6 types)

Launch pads target a `Planet`; landing pads receive from other planets.

| Type | New fields |
|------|------------|
| `PlanetaryItemLaunchPad` | `maxPath` |
| `PlanetaryItemLandingPad` | — |
| `PlanetaryLiquidLaunchPad` | `maxPath`, `launchVolume` |
| `PlanetaryLiquidLandingPad` | `landingVolume` |
| `PlanetaryPayloadLaunchPad` | `maxPath`, `payloadCapacity`, `payloadLaunchCount` |
| `PlanetaryPayloadLandingPad` | `payloadSpeed`, `payloadRotateSpeed` |

### Shared fields

| Field | Default | Description |
|-------|---------|-------------|
| `maxPath` | `0` | Maximum path length. `0` means no limit display; values `> 0` are used for path validation |
| `launchVolume` | `100` | Liquid volume per launch |
| `landingVolume` | `100` | Liquid volume per landing |
| `payloadCapacity` | `1` | Maximum payloads held by a launch pad |
| `payloadLaunchCount` | `1` | Payloads launched at once |
| `payloadSpeed` | `0.7` | Landing pad output speed |
| `payloadRotateSpeed` | `5` | Landing pad output rotation speed |
| `consumeLiquidAmount` | vanilla | Set to `-1` on a landing pad to disable landed liquid consumption |

All vanilla `LaunchPad` / `LandingPad` fields still apply. Payload blocks require companion sprites (`-pod`, `-preview`, `-light`, `-in`, `-out`); see [`example/sprites/`](example/sprites/).

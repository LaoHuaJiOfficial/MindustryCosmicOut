# Cosmic Out

[中文 README](README.zh-CN.md)

Mindustry `160.8` Java library mod (`cosmic-out`, main class `mod.CosmicOut`).

## Starmap Registration

Place `starmap.hjson` in the mod root. All enabled mods are scanned on content load.

```hjson
planets: [
  { name: sun, axis0: 0, axis120: 0, size: 3 }
  { name: erekir, axis0: 6, axis120: -1, size: 1 }
  { name: my-ringed-planet, axis0: -14, axis120: 8, size: 2, renderSize: 4, camScale: 3 }
]
```

| Field | Default | Description |
|-------|---------|-------------|
| `name` | required | Planet content ID; unknown entries are skipped |
| `axis0` | `0` | Hex coordinate, axis 0 |
| `axis120` | `0` | Hex coordinate, 120° axis (third axis = `-(axis0 + axis120)`) |
| `size` | auto | Starmap footprint radius in hex lengths; auto is `2` for suns and derived for planets (clamped to `0.5–2`); explicit values are clamped to `0.5–4` |
| `renderSize` | `size` | Drawn preview texture radius on the starmap in hex lengths; output texture resolution is derived internally, never entered in pixels |
| `camScale` | `1` | Preview camera multiplier relative to the planet's original framing; values `<= 0` fall back to `1`; alias `cameraScale` |
| `sprite` | — | Optional atlas region name for a 2D starmap icon; missing regions fall back to the 3D preview |

Coordinates are local to each solar system. Later registrations for the same planet replace earlier ones. Only registered planets (excluding suns) can be used as `Planetary*` destinations.

Example: [`example/starmap.hjson`](example/starmap.hjson)

## New Classes

Add `dependencies: [cosmic-out]` in `mod.hjson`. The twelve classes below are registered by `ClassMapRegister`; examples are in [`example/content/blocks/`](example/content/blocks/).

### Sector (6)

Launch pads target a `Sector`; landing pads receive from other sectors.

| Class | New fields |
|-------|------------|
| `SectorItemLaunchPad` | `maxPath` |
| `SectorItemLandingPad` | — |
| `SectorLiquidLaunchPad` | `maxPath`, `launchVolume` |
| `SectorLiquidLandingPad` | `landingVolume` |
| `SectorPayloadLaunchPad` | `maxPath`, `payloadCapacity`, `payloadLaunchCount` |
| `SectorPayloadLandingPad` | `payloadSpeed`, `payloadRotateSpeed` |

### Planetary (6)

Launch pads target a `Planet`; landing pads receive from other planets.

| Class | New fields |
|-------|------------|
| `PlanetaryItemLaunchPad` | `maxPath` |
| `PlanetaryItemLandingPad` | — |
| `PlanetaryLiquidLaunchPad` | `maxPath`, `launchVolume` |
| `PlanetaryLiquidLandingPad` | `landingVolume` |
| `PlanetaryPayloadLaunchPad` | `maxPath`, `payloadCapacity`, `payloadLaunchCount` |
| `PlanetaryPayloadLandingPad` | `payloadSpeed`, `payloadRotateSpeed` |

### Shared fields

| Field | Default | Description |
|-------|---------|-------------|
| `maxPath` | `0` | Maximum path length; `0` means no limit display, `> 0` enables path validation |
| `launchVolume` | `100` | Liquid volume per launch |
| `landingVolume` | `100` | Liquid volume per landing |
| `payloadCapacity` | `1` | Maximum payloads held by a launch pad |
| `payloadLaunchCount` | `1` | Payloads launched at once |
| `payloadSpeed` | `0.7` | Landing pad output speed |
| `payloadRotateSpeed` | `5` | Landing pad output rotation speed |
| `consumeLiquidAmount` | vanilla | Set to `-1` on a landing pad to disable landed liquid consumption |

Vanilla `LaunchPad` / `LandingPad` fields still apply. Payload classes need sprites (`-pod`, `-preview`, `-light`, `-in`, `-out`); see [`example/sprites/`](example/sprites/).

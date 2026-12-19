# Cosmic Out

[English README](README.md)

Mindustry `160.8` Java 库模组（`cosmic-out`，主类 `mod.CosmicOut`）。

## 星图注册

在模组根目录放置 `starmap.hjson`，内容加载时会扫描所有已启用模组。

```hjson
planets: [
  { name: sun, axis0: 0, axis120: 0, size: 3 }
  { name: erekir, axis0: 6, axis120: -1, size: 1 }
  { name: my-ringed-planet, axis0: -14, axis120: 8, size: 2, renderSize: 4, camScale: 3 }
]
```

| 字段 | 默认值 | 说明 |
|------|--------|------|
| `name` | 必填 | 行星内容 ID；未知条目会被跳过 |
| `axis0` | `0` | 六边形坐标轴 0 |
| `axis120` | `0` | 六边形坐标轴 120°（第三轴 = `-(axis0 + axis120)`） |
| `size` | 自动 | 星图占用半径（单位：hex 长度）；太阳自动为 `2`，行星自动推导（裁剪到 `0.5–2`）；显式值裁剪到 `0.5–4` |
| `renderSize` | `size` | 预览纹理在星图上的绘制半径（单位：hex 长度）；输出纹理分辨率内部换算，不使用像素填写 |
| `camScale` | `1` | 以星球原始取景为基准的预览相机倍率；值 `<= 0` 回退为 `1`，别名为 `cameraScale` |
| `sprite` | — | 可选 atlas region 名称，用 2D 贴图替代 3D 预览；缺失时回退到 3D 预览 |

坐标按各行星所属恒星系独立计算。同一行星重复注册时后加载的条目覆盖先前的条目。只有已注册的行星（太阳除外）可以作为 `Planetary*` 目标。

示例：[`example/starmap.hjson`](example/starmap.hjson)

## 新增类

在 `mod.hjson` 中添加 `dependencies: [cosmic-out]`。以下十二个类已在 `ClassMapRegister` 中注册，示例见 [`example/content/blocks/`](example/content/blocks/)。

### 区块（6 种）

发射台目标为 `Sector`，接收台从其他区块接收。

| 类 | 新增 field |
|----|------------|
| `SectorItemLaunchPad` | `maxPath` |
| `SectorItemLandingPad` | — |
| `SectorLiquidLaunchPad` | `maxPath`, `launchVolume` |
| `SectorLiquidLandingPad` | `landingVolume` |
| `SectorPayloadLaunchPad` | `maxPath`, `payloadCapacity`, `payloadLaunchCount` |
| `SectorPayloadLandingPad` | `payloadSpeed`, `payloadRotateSpeed` |

### 行星（6 种）

发射台目标为 `Planet`，接收台从其他行星接收。

| 类 | 新增 field |
|----|------------|
| `PlanetaryItemLaunchPad` | `maxPath` |
| `PlanetaryItemLandingPad` | — |
| `PlanetaryLiquidLaunchPad` | `maxPath`, `launchVolume` |
| `PlanetaryLiquidLandingPad` | `landingVolume` |
| `PlanetaryPayloadLaunchPad` | `maxPath`, `payloadCapacity`, `payloadLaunchCount` |
| `PlanetaryPayloadLandingPad` | `payloadSpeed`, `payloadRotateSpeed` |

### 共享 field

| field | 默认值 | 说明 |
|-------|--------|------|
| `maxPath` | `0` | 最大路径长度；`0` 不显示限制，`> 0` 时用于路径校验 |
| `launchVolume` | `100` | 单次发射液体量 |
| `landingVolume` | `100` | 单次接收液体量 |
| `payloadCapacity` | `1` | 发射台载荷上限 |
| `payloadLaunchCount` | `1` | 单次发射载荷数 |
| `payloadSpeed` | `0.7` | 接收台输出速度 |
| `payloadRotateSpeed` | `5` | 接收台输出旋转速度 |
| `consumeLiquidAmount` | 原版默认 | 接收台设为 `-1` 可关闭落地液体消耗 |

仍可使用原版 `LaunchPad` / `LandingPad` 的全部 field。载荷类需要配套贴图（`-pod`、`-preview`、`-light`、`-in`、`-out`），见 [`example/sprites/`](example/sprites/)。

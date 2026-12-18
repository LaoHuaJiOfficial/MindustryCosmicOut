# Cosmic Out

[English README](README.md)

Mindustry Java 库模组，提供战役星图、区块物流与行星物流。它提供星图渲染/UI 与物流方块类型，具体方块和贴图由依赖它的模组定义。

- 最低游戏版本：`160.8`
- 内部名称：`cosmic-out`
- 主类：`mod.CosmicOut`
- 示例模组：[`example/`](example/)（`cosmic-out-example`）

## 新版特性

- 独立 3D 星图预览渲染器：使用与星图太阳方向一致的光照，支持云层、大气，以及独立的辉光合成流程。
- 有效内容自动取景：检测包含大气与辉光在内的可见像素范围，以星球投影中心为中心裁剪并缩放，输出真正透明背景的预览贴图。
- 统一使用 hex 长度作为尺寸单位：`size` 控制星图占用范围，`renderSize` 控制预览纹理在星图上的实际绘制大小；支持可选 2D `sprite` 图标，并用星球相对的 `camScale` 倍率处理星环等超大额外内容。
- 统一星图视图：所有恒星系始终一起显示；左上角星系选择器只负责跳转和居中，不隐藏其他星系。
- 移动端安全的预览尺寸上限与缓存管理。
- 十二种区块与行星物流方块类型，共享配置字段并提供统计界面。

## 简介

| 体系 | 范围 | type 前缀 |
|------|------|-----------|
| 区块物流 | 同行星，区块 → 区块 | `Item` / `Liquid` / `Payload` + `LaunchPad` / `LandingPad` |
| 行星物流 | 星图网络，行星 → 行星 | `Planetary` + 相同后缀 |

同时提供星图 UI 与区块/行星物流统计界面。

## 星图

在模组根目录放置 `starmap.hjson`。内容加载时由 `StarMapScanner` 扫描所有已启用模组，坐标按各行星所属恒星系独立计算。

```hjson
planets: [
  { name: sun, axis0: 0, axis120: 0, size: 3 }
  { name: erekir, axis0: 6, axis120: -1, size: 1 }
  { name: serpulo, axis0: 4, axis120: -12, size: 2 }
  { name: my-ringed-planet, axis0: -14, axis120: 8, size: 2, camScale: 3, renderSize: 4 }
]
```

### 字段

| 字段 | 默认值 | 说明 |
|------|--------|------|
| `name` | 必填 | 行星内容 ID，须已在启用的内容中注册；未知条目会记录警告并跳过 |
| `axis0` | `0` | 六边形坐标轴 0 |
| `axis120` | `0` | 六边形坐标轴 120°（第三轴 = `-(axis0 + axis120)`） |
| `size` | 自动 | 星图占用半径（单位：hex 长度），控制占用范围与默认绘制大小。自动推断时太阳为 `2`，行星按可见半径推导并裁剪到 `0.5–2`；显式值裁剪到 `0.5–4` |
| `renderSize` | 自动 | 预览纹理在星图上的实际绘制半径（单位：hex 长度），不是输出纹理像素。省略时等于 `size`；绘制正方形边长为 `2 × renderSize` 个 hex 长度。内部输出纹理分辨率按绘制尺寸以固定预览密度自动换算，并受移动端/硬件上限约束 |
| `camScale` | `1` | 以星球原始自动取景为基准的预览相机倍率。额外内容（星环、大范围辉光等）远超星球本体时可调大；值 `<= 0` 回退为 `1`，别名为 `cameraScale` |
| `sprite` | — | 可选 atlas region 名称。找到时在星图直接绘制该区域，替代 3D 预览；仅按 atlas region 查找，缺失时回退到 3D 预览 |

### 预览渲染

- 预览按需生成，并按星球、输出分辨率与 `camScale` 缓存；移动端最多缓存 `32` 个预览。
- 渲染先使用最高为目标分辨率两倍的工作缓冲（同样受预览尺寸上限约束），检测包含大气与辉光在内的有效像素范围，再以星球投影中心为中心裁剪并缩放到目标渲染框。
- 预览使用透明背景与直通 alpha 输出；星球朝向与光照方向跟随星图太阳方向。
- `size` 控制星图占用半径与默认绘制大小，`renderSize` 控制预览纹理在星图上的实际绘制半径；两者都不填写像素值，输出纹理分辨率由绘制尺寸在内部自动换算。
- `camScale` 以星球原始自动取景为基准倍乘预览相机距离；如果额外内容仍接触或超出预览边缘，可继续调大该值。

### 星图界面

所有恒星系始终一起显示，选择某个星系不会隐藏其他星系。注册多个恒星系时，左上角显示参考原版星球选择样式的切换列表：最上方为“全部星系”，下方为各星系条目并使用对应星球图标颜色。点击条目会跳转并居中到该星系；只有一个太阳时隐藏该列表。

视图会自动居中并缩放以完整显示全部可见行星，同时保留手动缩放、拖动与重新居中。同一行星被多个模组重复注册时，后加载的条目覆盖先前的条目。只有已注册到星图的行星（太阳除外）可以作为 `Planetary*` 目标。

示例：[`example/starmap.hjson`](example/starmap.hjson)

## 方块类型

在模组的 `mod.hjson` 中添加 `dependencies: [cosmic-out]`。以下十二种 type 已在 `ClassMapRegister` 中注册，示例见 [`example/content/blocks/`](example/content/blocks/)。

### 区块物流（6 种）

发射台目标为 `Sector`，接收台从其他区块接收。

| type | 新增 field |
|------|------------|
| `SectorItemLaunchPad` | `maxPath` |
| `SectorItemLandingPad` | — |
| `SectorLiquidLaunchPad` | `maxPath`, `launchVolume` |
| `SectorLiquidLandingPad` | `landingVolume` |
| `SectorPayloadLaunchPad` | `maxPath`, `payloadCapacity`, `payloadLaunchCount` |
| `SectorPayloadLandingPad` | `payloadSpeed`, `payloadRotateSpeed` |

### 行星物流（6 种）

发射台目标为 `Planet`，接收台从其他行星接收。

| type | 新增 field |
|------|------------|
| `PlanetaryItemLaunchPad` | `maxPath` |
| `PlanetaryItemLandingPad` | — |
| `PlanetaryLiquidLaunchPad` | `maxPath`, `launchVolume` |
| `PlanetaryLiquidLandingPad` | `landingVolume` |
| `PlanetaryPayloadLaunchPad` | `maxPath`, `payloadCapacity`, `payloadLaunchCount` |
| `PlanetaryPayloadLandingPad` | `payloadSpeed`, `payloadRotateSpeed` |

### 共享 field

| field | 默认值 | 说明 |
|-------|--------|------|
| `maxPath` | `0` | 最大路径长度。`0` 不显示限制；`> 0` 时用于路径校验 |
| `launchVolume` | `100` | 单次发射液体量 |
| `landingVolume` | `100` | 单次接收液体量 |
| `payloadCapacity` | `1` | 发射台载荷上限 |
| `payloadLaunchCount` | `1` | 单次发射载荷数 |
| `payloadSpeed` | `0.7` | 接收台输出速度 |
| `payloadRotateSpeed` | `5` | 接收台输出旋转速度 |
| `consumeLiquidAmount` | 原版默认 | 接收台设为 `-1` 可关闭落地液体消耗 |

仍可使用原版 `LaunchPad` / `LandingPad` 的全部 field。载荷类方块需配套贴图（`-pod`、`-preview`、`-light`、`-in`、`-out`），示例见 [`example/sprites/`](example/sprites/)。

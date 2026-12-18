package mod.starmap;

import arc.math.Mathf;
import arc.struct.Seq;
import arc.util.Nullable;
import mindustry.type.Planet;

public class StarMapPlanetData {
    public static final float defaultSize = 1f;
    public static final float defaultSunSize = 2f;
    public static final float minSize = 0.5f;
    public static final float maxAutoSize = 2f;
    public static final float maxSize = 4f;
    public static final int maxHexSize = 4;
    public static final float defaultCamScale = 1f;

    public final Planet planet;
    public final int coord1, coord2, coord3;
    public float size = defaultSize;
    public float renderSize;
    public float camScale = defaultCamScale;
    public int hexSize = 1;
    public @Nullable String sprite;
    public int offsetA, offsetC;
    public Seq<StarMapPlanetData> links = new Seq<>();

    public StarMapPlanetData(Planet planet, int axis0, int axis120) {
        this.planet = planet;
        this.coord1 = axis0;
        this.coord3 = axis120;
        this.coord2 = -axis0 - axis120;
        configure(-1f, 0f, defaultCamScale);
    }

    public StarMapPlanetData configure(float size, float renderSize, float camScale) {
        this.size = resolveSize(planet, size);
        this.hexSize = autoHexSize(this.size);
        this.renderSize = Math.max(0f, renderSize);
        this.camScale = camScale > 0f ? camScale : defaultCamScale;
        return this;
    }

    public static float resolveSize(Planet planet, float size) {
        if (size > 0f) {
            return Mathf.clamp(size, minSize, maxSize);
        }
        return autoSize(planet);
    }

    public static float autoSize(Planet planet) {
        if (planet.parent == null) return defaultSunSize;
        float visualRadius = Math.max(0.05f, planet.radius + Math.max(0f, planet.camRadius) * 0.75f);
        return Mathf.clamp(defaultSize * Mathf.sqrt(visualRadius), minSize, maxAutoSize);
    }

    public static int autoHexSize(float size) {
        return Mathf.clamp((int)Math.ceil((size + 1f) * 0.5f), 1, maxHexSize);
    }

    public Planet solarSystem() {
        return planet.solarSystem != null ? planet.solarSystem : planet;
    }

    public HexCoord localHexCoord() {
        return HexCoord.from0And120(coord1, coord3);
    }

    public HexCoord hexCoord() {
        return HexCoord.from0And120(coord1 + offsetA, coord3 + offsetC);
    }

    public boolean occupies(HexCoord hex) {
        return hex != null && HexCoord.withinSize(hexCoord(), hex, hexSize);
    }
}

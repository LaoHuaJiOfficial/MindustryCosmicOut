package mod.extend.starmap;

import arc.math.Mathf;
import arc.struct.Seq;
import mindustry.type.Planet;

public class StarMapPlanetData {
    public final Planet planet;
    public final int coord1, coord2, coord3;
    public float starmapSize;
    public float camScale;
    public int hexSize;
    public float fadeStartRadius;
    public float fadeEndRadius;
    public float viewPitch;
    public float viewYaw;
    public float viewRotation;
    public Seq<StarMapPlanetData> links = new Seq<>();

    public StarMapPlanetData(Planet planet, int axis0, int axis120) {
        this(planet, axis0, axis120, 1.5f);
    }

    public StarMapPlanetData(Planet planet, int axis0, int axis120, float starmapSize) {
        this(planet, axis0, axis120, starmapSize, 1f);
    }

    public StarMapPlanetData(Planet planet, int axis0, int axis120, float starmapSize, float camScale) {
        this(planet, axis0, axis120, starmapSize, camScale, 1);
    }

    public StarMapPlanetData(Planet planet, int axis0, int axis120, float starmapSize, float camScale, int hexSize) {
        this(planet, axis0, axis120, starmapSize, camScale, hexSize, 1f, 1f, 0f, 0f, 0f);
    }

    public StarMapPlanetData(Planet planet, int axis0, int axis120, float starmapSize, float camScale, int hexSize, float fadeStartRadius, float fadeEndRadius) {
        this(planet, axis0, axis120, starmapSize, camScale, hexSize, fadeStartRadius, fadeEndRadius, 0f, 0f, 0f);
    }

    public StarMapPlanetData(Planet planet, int axis0, int axis120, float starmapSize, float camScale, int hexSize, float fadeStartRadius, float fadeEndRadius, float viewPitch, float viewYaw) {
        this(planet, axis0, axis120, starmapSize, camScale, hexSize, fadeStartRadius, fadeEndRadius, viewPitch, viewYaw, 0f);
    }

    public StarMapPlanetData(Planet planet, int axis0, int axis120, float starmapSize, float camScale, int hexSize, float fadeStartRadius, float fadeEndRadius, float viewPitch, float viewYaw, float viewRotation) {
        this.planet = planet;
        this.coord1 = axis0;
        this.coord3 = axis120;
        this.coord2 = -axis0 - axis120;
        this.starmapSize = starmapSize;
        this.camScale = camScale;
        this.hexSize = Math.max(1, hexSize);
        this.fadeStartRadius = Mathf.clamp(fadeStartRadius, 0f, 1f);
        this.fadeEndRadius = Mathf.clamp(fadeEndRadius, 0f, 1f);
        this.viewPitch = viewPitch;
        this.viewYaw = viewYaw;
        this.viewRotation = viewRotation;
    }

    public HexCoord hexCoord() {
        return HexCoord.from0And120(coord1, coord3);
    }

    public boolean occupies(HexCoord hex) {
        return hex != null && HexCoord.withinSize(hexCoord(), hex, hexSize);
    }

    public boolean hasRadialFade() {
        return PlanetPreviewPostProcess.enabled(fadeStartRadius, fadeEndRadius);
    }
}

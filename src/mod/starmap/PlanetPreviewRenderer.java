package mod.starmap;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.Gl;
import arc.graphics.Mesh;
import arc.graphics.g2d.Draw;
import arc.graphics.g3d.Camera3D;
import arc.graphics.gl.FrameBuffer;
import arc.graphics.gl.Shader;
import arc.math.Mathf;
import arc.math.geom.Mat3D;
import arc.math.geom.Vec3;
import arc.struct.ObjectSet;
import arc.struct.OrderedMap;
import arc.util.Log;
import arc.util.Nullable;
import arc.util.Time;
import arc.util.noise.Simplex;
import mindustry.graphics.Shaders;
import mindustry.graphics.g3d.HexMesh;
import mindustry.graphics.g3d.HexMesher;
import mindustry.graphics.g3d.MeshBuilder;
import mindustry.graphics.g3d.PlanetParams;
import mindustry.graphics.g3d.PlanetRenderer;
import mindustry.maps.generators.BlankPlanetGenerator;
import mindustry.maps.generators.PlanetGenerator;
import mindustry.type.Planet;

import static mindustry.Vars.*;

public class PlanetPreviewRenderer {
    private static final int surfaceDivisionsDesktop = 5;
    private static final int surfaceDivisionsMobile = 4;
    private static final int cloudDivisionsDesktop = 4;
    private static final int cloudDivisionsMobile = 3;
    private static final int maxCachedMeshesDesktop = 6;
    private static final int maxCachedMeshesMobile = 2;

    private final Camera3D cam = new Camera3D();
    private final Mat3D model = new Mat3D();
    private final Mat3D atmosphereModel = new Mat3D();
    private final Vec3 camOffset = new Vec3();
    private final Vec3 previewLight = new Vec3();
    private final Vec3 planetPos = new Vec3();
    private final SurfaceShader surfaceShader;
    private final CloudShader cloudShader;
    private final AtmosphereShader atmosphereShader;
    private final BloomThresholdShader bloomThresholdShader;
    private final BloomBlurShader bloomBlurShader;
    private final Mesh atmosphereMesh;
    private final PlanetParams legacyParams = new PlanetParams();
    private final LegacyState legacyState = new LegacyState();
    private final Vec3 legacySavedPlanetPos = new Vec3();
    private final Vec3 legacySavedStarPos = new Vec3();
    private float legacySavedRotateTime;
    private float legacySavedOrbitTime;
    private final OrderedMap<Planet, PreviewMeshes> meshCache = new OrderedMap<>();
    private final ObjectSet<Planet> failedMeshes = new ObjectSet<>();
    private @Nullable FrameBuffer bloomBuffer1;
    private @Nullable FrameBuffer bloomBuffer2;

    public PlanetPreviewRenderer() {
        cam.fov = 60f;
        cam.far = 150f;
        surfaceShader = new SurfaceShader();
        cloudShader = new CloudShader();
        atmosphereShader = new AtmosphereShader();
        bloomThresholdShader = new BloomThresholdShader();
        bloomBlurShader = new BloomBlurShader();
        atmosphereMesh = MeshBuilder.buildHex(Color.white, 2, 1f);
    }

    public void render(PlanetParams params, float sunAngleDeg, FrameBuffer target) {
        Planet planet = params.planet;
        int width = Math.max(1, params.viewW > 0 ? params.viewW : Core.graphics.getWidth());
        int height = Math.max(1, params.viewH > 0 ? params.viewH : Core.graphics.getHeight());

        Planet star = planet.solarSystem != null ? planet.solarSystem : planet;
        float radius = planet.radius + planet.camRadius;
        camOffset.set(params.camPos).setLength(radius * PlanetRenderer.camLength * (params.zoom - 1f) + radius * 2f);

        PreviewMeshes independentMeshes = useIndependentPath(planet) ? getOrBuildMeshes(planet) : null;
        float rad = sunAngleDeg * Mathf.degRad;
        previewLight.set(Mathf.cos(rad), 0f, -Mathf.sin(rad));
        if (previewLight.len2() < 1e-8f) previewLight.set(0f, 0f, 1f);
        previewLight.nor();
        float rotation = previewRotation(planet);
        model.idt().rotate(Vec3.Y, rotation);
        planetPos.setZero();
        cam.up.set(Vec3.Y);
        cam.resize(width, height);
        cam.position.set(camOffset);
        cam.lookAt(0f, 0f, 0f);
        cam.update();

        Draw.flush();
        Gl.clear(Gl.depthBufferBit);
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Gl.cullFace(Gl.back);
        Gl.disable(Gl.blend);

        if (independentMeshes != null) {
            renderSurface(independentMeshes, planet, star, rotation);
            renderClouds(independentMeshes, star, rotation);
        } else {
            renderLegacySurfaceAndClouds(planet, params, rotation);
        }
        renderAtmosphere(planet, previewLight);
        renderBloom(target, width, height);

        Gl.enable(Gl.blend);
        Gl.disable(Gl.cullFace);
        Gl.disable(Gl.depthTest);
        Gl.depthMask(true);
    }

    public @Nullable FrameBuffer bloomBuffer() {
        return bloomBuffer1;
    }

    public void dispose() {
        meshCache.each((planet, meshes) -> meshes.dispose());
        meshCache.clear();
        failedMeshes.clear();
        if (bloomBuffer1 != null) {
            bloomBuffer1.dispose();
            bloomBuffer1 = null;
        }
        if (bloomBuffer2 != null) {
            bloomBuffer2.dispose();
            bloomBuffer2 = null;
        }
        atmosphereMesh.dispose();
        surfaceShader.dispose();
        cloudShader.dispose();
        atmosphereShader.dispose();
        bloomThresholdShader.dispose();
        bloomBlurShader.dispose();
    }

    private static float previewRotation(Planet planet) {
        if (planet.tidalLock) return -planet.orbitOffset + 90f;
        return Mathf.randomSeed(planet.id + 1L, 360f);
    }

    private static boolean useIndependentPath(Planet planet) {
        if (planet.generator == null) return false;
        if (planet.mesh == null) return !(planet.generator instanceof BlankPlanetGenerator);
        return planet.mesh.getClass() == HexMesh.class;
    }

    private PreviewMeshes getOrBuildMeshes(Planet planet) {
        if (failedMeshes.contains(planet)) return null;

        PreviewMeshes cached = meshCache.get(planet);
        if (cached != null) return cached;

        PreviewMeshes built;
        try {
            built = buildPreviewMeshes(planet);
        } catch (Throwable e) {
            Log.err("[CosmicOut] Failed to build independent preview mesh for '@', using legacy mesh.", planet.name, e);
            failedMeshes.add(planet);
            return null;
        }

        meshCache.put(planet, built);
        int maxCached = mobile ? maxCachedMeshesMobile : maxCachedMeshesDesktop;
        while (meshCache.size > maxCached) {
            Planet oldest = meshCache.orderedKeys().first();
            PreviewMeshes removed = meshCache.remove(oldest);
            if (removed != null) removed.dispose();
        }
        return built;
    }

    private PreviewMeshes buildPreviewMeshes(Planet planet) throws Throwable {
        PreviewMeshes meshes = new PreviewMeshes();
        try {
            meshes.surface = buildSurfaceMesh(planet);
            if (planet.cloudMesh != null) {
                meshes.clouds = buildCloudMeshes(planet);
            }
            return meshes;
        } catch (Throwable e) {
            meshes.dispose();
            throw e;
        }
    }

    private Mesh buildSurfaceMesh(Planet planet) {
        PlanetGenerator generator = planet.generator;
        int savedSeed = generator.seed;
        try {
            return MeshBuilder.buildHex(generator, mobile ? surfaceDivisionsMobile : surfaceDivisionsDesktop, planet.radius, 0.2f);
        } finally {
            generator.seed = savedSeed;
        }
    }

    private Mesh[] buildCloudMeshes(Planet planet) {
        int divisions = mobile ? cloudDivisionsMobile : cloudDivisionsDesktop;
        Color base = new Color(planet.landCloudColor);
        Color firstColor = base.cpy().a(0.72f);
        Color secondColor = base.cpy().lerp(Color.white, 0.4f).a(0.6f);
        Mesh first = null;
        Mesh second = null;
        try {
            first = buildCloudMesh(planet, planet.id * 31 + 11, 0.9f, 0.4f, firstColor, divisions);
            second = buildCloudMesh(planet, planet.id * 17 + 3, 1.05f, 0.42f, secondColor, divisions);
            return new Mesh[]{first, second};
        } catch (Throwable e) {
            if (first != null && !first.isDisposed()) first.dispose();
            if (second != null && !second.isDisposed()) second.dispose();
            if (e instanceof RuntimeException runtime) throw runtime;
            if (e instanceof Error error) throw error;
            throw new RuntimeException(e);
        }
    }

    private Mesh buildCloudMesh(Planet planet, int seed, float scl, float threshold, Color color, int divisions) {
        Color cloudColor = color.cpy();
        HexMesher mesher = new HexMesher() {
            @Override
            public float getHeight(Vec3 position) {
                return 1f;
            }

            @Override
            public void getColor(Vec3 position, Color out) {
                out.set(cloudColor);
            }

            @Override
            public boolean skip(Vec3 position) {
                return Simplex.noise3d(7 + seed, 2, 0.45f, scl, position.x, position.y * 3f, position.z) >= threshold;
            }
        };
        return MeshBuilder.buildHex(mesher, divisions, planet.radius, 0.15f);
    }

    private void renderSurface(PreviewMeshes meshes, Planet planet, Planet star, float rotation) {
        surfaceShader.bind();
        surfaceShader.setUniformMatrix4("u_proj", cam.combined.val);
        surfaceShader.setUniformMatrix4("u_trans", model.val);
        surfaceShader.lightDir.set(previewLight).rotate(Vec3.Y, rotation).nor();
        surfaceShader.ambientColor.set(star.lightColor);
        surfaceShader.camDir.set(cam.direction).rotate(Vec3.Y, rotation);
        surfaceShader.camPos.set(cam.position);
        surfaceShader.emissive = planet.generator != null && planet.generator.isEmissive();
        surfaceShader.apply();
        meshes.surface.render(surfaceShader, Gl.triangles);
    }

    private void renderClouds(PreviewMeshes meshes, Planet star, float rotation) {
        if (meshes.clouds.length == 0) return;

        cloudShader.lightDir.set(previewLight).rotate(Vec3.Y, rotation).nor();
        cloudShader.ambientColor.set(star.lightColor);
        cloudShader.alpha = 1f;

        Gl.enable(Gl.blend);
        Gl.blendFuncSeparate(Gl.srcAlpha, Gl.oneMinusSrcAlpha, Gl.one, Gl.oneMinusSrcAlpha);
        Gl.depthMask(false);
        for (Mesh cloud : meshes.clouds) {
            cloudShader.bind();
            cloudShader.setUniformMatrix4("u_proj", cam.combined.val);
            cloudShader.setUniformMatrix4("u_trans", model.val);
            cloudShader.apply();
            cloud.render(cloudShader, Gl.triangles);
        }
        Gl.disable(Gl.blend);
        Gl.depthMask(true);
    }

    private void renderLegacySurfaceAndClouds(Planet planet, PlanetParams params, float rotation) {
        Planet star = planet.solarSystem != null ? planet.solarSystem : planet;
        captureLegacyState();
        try {
            legacySavedPlanetPos.set(planet.position);
            legacySavedStarPos.set(star.position);
            legacySavedRotateTime = planet.rotateTime;
            legacySavedOrbitTime = planet.orbitTime;

            planet.position.setZero();
            planet.rotateTime = Float.MAX_VALUE;
            planet.orbitTime = Float.MAX_VALUE;
            if (star != planet) {
                star.position.set(previewLight).scl(10f);
            } else {
                star.position.setZero();
            }

            PlanetRenderer shared = renderer.planets;
            shared.cam.position.set(cam.position);
            shared.cam.direction.set(cam.direction);

            legacyParams.planet = planet;
            legacyParams.viewW = params.viewW;
            legacyParams.viewH = params.viewH;
            legacyParams.drawUi = false;
            legacyParams.drawSkybox = false;
            legacyParams.alwaysDrawAtmosphere = true;
            legacyParams.uiAlpha = 0f;
            legacyParams.zoom = params.zoom;
            legacyParams.camPos.set(camOffset);
            legacyParams.camUp.set(cam.up);
            legacyParams.camDir.set(cam.direction);
            legacyParams.otherCamPos = null;
            legacyParams.otherCamAlpha = 0f;
            legacyParams.renderer = null;

            if (planet.mesh != null) {
                Gl.disable(Gl.blend);
                planet.mesh.render(legacyParams, cam.combined, model);
            }
            if (planet.cloudMesh != null) {
                Gl.enable(Gl.blend);
                Gl.blendFuncSeparate(Gl.srcAlpha, Gl.oneMinusSrcAlpha, Gl.one, Gl.oneMinusSrcAlpha);
                planet.cloudMesh.render(legacyParams, cam.combined, model);
                Gl.disable(Gl.blend);
            }
        } finally {
            planet.position.set(legacySavedPlanetPos);
            star.position.set(legacySavedStarPos);
            planet.rotateTime = legacySavedRotateTime;
            planet.orbitTime = legacySavedOrbitTime;
            restoreLegacyState();
        }
    }

    private void renderAtmosphere(Planet planet, Vec3 light) {
        if (planet.parent == null || !planet.hasAtmosphere) return;

        float inner = planet.radius + planet.atmosphereRadIn;
        float outer = planet.radius + planet.atmosphereRadOut;
        if (outer <= inner || outer <= 0f) return;

        float proxyRadius = Math.max(1.5f, outer + 0.2f);
        atmosphereModel.setToTranslationAndScaling(planetPos.x, planetPos.y, planetPos.z, proxyRadius, proxyRadius, proxyRadius);

        atmosphereShader.cameraPos.set(cam.position);
        atmosphereShader.relCameraPos.set(camOffset);
        atmosphereShader.light.set(light);
        atmosphereShader.color.set(planet.atmosphereColor);
        atmosphereShader.innerRadius = inner;
        atmosphereShader.outerRadius = outer;
        atmosphereShader.width = cam.width;
        atmosphereShader.height = cam.height;
        atmosphereShader.model.set(atmosphereModel);
        atmosphereShader.projection.set(cam.combined);
        atmosphereShader.invProjection.set(cam.invProjectionView);

        Gl.depthMask(false);
        Gl.enable(Gl.blend);
        Gl.blendFuncSeparate(Gl.one, Gl.one, Gl.one, Gl.one);
        atmosphereShader.bind();
        atmosphereShader.apply();
        atmosphereMesh.render(atmosphereShader, Gl.triangles);
        Gl.disable(Gl.blend);
        Gl.depthMask(true);
    }

    private void renderBloom(FrameBuffer target, int width, int height) {
        int bloomSize = Math.max(2, Math.min(width, height) / 4);
        if (bloomBuffer1 == null) {
            bloomBuffer1 = new FrameBuffer(bloomSize, bloomSize);
            bloomBuffer2 = new FrameBuffer(bloomSize, bloomSize);
        } else {
            bloomBuffer1.resize(bloomSize, bloomSize);
            bloomBuffer2.resize(bloomSize, bloomSize);
        }

        int passes = Mathf.clamp(Math.round(Math.min(width, height) / 100f), 1, 6);
        bloomThresholdShader.threshold = 0.8f;
        bloomThresholdShader.thresholdScale = 1f / (1f - bloomThresholdShader.threshold);
        bloomBlurShader.size = bloomSize;

        Draw.flush();
        Gl.disable(Gl.blend);
        Gl.disable(Gl.depthTest);
        Gl.depthMask(false);

        bloomBuffer1.begin(Color.clear);
        target.blit(bloomThresholdShader);
        bloomBuffer1.end();

        for (int i = 0; i < passes; i++) {
            bloomBlurShader.dirX = 1f;
            bloomBlurShader.dirY = 0f;
            bloomBuffer2.begin(Color.clear);
            bloomBuffer1.blit(bloomBlurShader);
            bloomBuffer2.end();

            bloomBlurShader.dirX = 0f;
            bloomBlurShader.dirY = 1f;
            bloomBuffer1.begin(Color.clear);
            bloomBuffer2.blit(bloomBlurShader);
            bloomBuffer1.end();
        }
        Draw.flush();
        Gl.depthMask(true);
    }

    private void captureLegacyState() {
        PlanetRenderer shared = renderer.planets;
        legacyState.sharedCamPos.set(shared.cam.position);
        legacyState.sharedCamDir.set(shared.cam.direction);

        if (Shaders.planet != null) {
            legacyState.planetShaderPlanet = Shaders.planet.planet;
            legacyState.planetShaderEmissive = Shaders.planet.emissive;
            legacyState.planetShaderLight.set(Shaders.planet.lightDir);
            legacyState.planetShaderAmbient.set(Shaders.planet.ambientColor);
            legacyState.planetShaderCamDir.set(Shaders.planet.camDir);
            legacyState.planetShaderCamPos.set(Shaders.planet.camPos);
        }
        if (Shaders.clouds != null) {
            legacyState.cloudShaderPlanet = Shaders.clouds.planet;
            legacyState.cloudShaderLight.set(Shaders.clouds.lightDir);
            legacyState.cloudShaderAmbient.set(Shaders.clouds.ambientColor);
            legacyState.cloudShaderCamDir.set(Shaders.clouds.camDir);
            legacyState.cloudShaderAlpha = Shaders.clouds.alpha;
        }
    }

    private void restoreLegacyState() {
        PlanetRenderer shared = renderer.planets;
        shared.cam.position.set(legacyState.sharedCamPos);
        shared.cam.direction.set(legacyState.sharedCamDir);

        if (Shaders.planet != null) {
            Shaders.planet.planet = legacyState.planetShaderPlanet;
            Shaders.planet.emissive = legacyState.planetShaderEmissive;
            Shaders.planet.lightDir.set(legacyState.planetShaderLight);
            Shaders.planet.ambientColor.set(legacyState.planetShaderAmbient);
            Shaders.planet.camDir.set(legacyState.planetShaderCamDir);
            Shaders.planet.camPos.set(legacyState.planetShaderCamPos);
        }
        if (Shaders.clouds != null) {
            Shaders.clouds.planet = legacyState.cloudShaderPlanet;
            Shaders.clouds.lightDir.set(legacyState.cloudShaderLight);
            Shaders.clouds.ambientColor.set(legacyState.cloudShaderAmbient);
            Shaders.clouds.camDir.set(legacyState.cloudShaderCamDir);
            Shaders.clouds.alpha = legacyState.cloudShaderAlpha;
        }
    }

    private static final class PreviewMeshes {
        Mesh surface;
        Mesh[] clouds = {};

        void dispose() {
            if (surface != null && !surface.isDisposed()) surface.dispose();
            for (Mesh cloud : clouds) {
                if (cloud != null && !cloud.isDisposed()) cloud.dispose();
            }
            surface = null;
            clouds = new Mesh[0];
        }
    }

    private static final class LegacyState {
        final Vec3 sharedCamPos = new Vec3();
        final Vec3 sharedCamDir = new Vec3();
        Planet planetShaderPlanet;
        boolean planetShaderEmissive;
        final Vec3 planetShaderLight = new Vec3();
        final Color planetShaderAmbient = new Color();
        final Vec3 planetShaderCamDir = new Vec3();
        final Vec3 planetShaderCamPos = new Vec3();
        Planet cloudShaderPlanet;
        final Vec3 cloudShaderLight = new Vec3();
        final Color cloudShaderAmbient = new Color();
        final Vec3 cloudShaderCamDir = new Vec3();
        float cloudShaderAlpha;
    }

    private static final class SurfaceShader extends Shader {
        final Vec3 lightDir = new Vec3();
        final Color ambientColor = new Color();
        final Vec3 camDir = new Vec3();
        final Vec3 camPos = new Vec3();
        boolean emissive;

        SurfaceShader() {
            super(tree.get("shaders/starmap-planet.vert"), tree.get("shaders/starmap-planet.frag"));
        }

        @Override
        public void apply() {
            setUniformf("u_lightdir", lightDir);
            setUniformf("u_ambientColor", ambientColor.r, ambientColor.g, ambientColor.b);
            setUniformf("u_camdir", camDir);
            setUniformf("u_campos", camPos);
            setUniformf("u_emissive", emissive ? 1f : 0f);
        }
    }

    private static final class CloudShader extends Shader {
        final Vec3 lightDir = new Vec3();
        final Color ambientColor = new Color();
        float alpha = 1f;

        CloudShader() {
            super(tree.get("shaders/starmap-clouds.vert"), tree.get("shaders/starmap-planet.frag"));
        }

        @Override
        public void apply() {
            setUniformf("u_alpha", alpha);
            setUniformf("u_lightdir", lightDir);
            setUniformf("u_ambientColor", ambientColor.r, ambientColor.g, ambientColor.b);
        }
    }

    private static final class AtmosphereShader extends Shader {
        final Vec3 cameraPos = new Vec3();
        final Vec3 relCameraPos = new Vec3();
        final Vec3 light = new Vec3();
        final Color color = new Color();
        final Mat3D model = new Mat3D();
        final Mat3D projection = new Mat3D();
        final Mat3D invProjection = new Mat3D();
        float innerRadius;
        float outerRadius;
        float width;
        float height;

        AtmosphereShader() {
            super(tree.get("shaders/starmap-atmosphere.vert"), tree.get("shaders/starmap-atmosphere.frag"));
        }

        @Override
        public void apply() {
            setUniformf("u_resolution", width, height);
            setUniformf("u_time", Time.globalTime / 10f);
            setUniformf("u_campos", cameraPos);
            setUniformf("u_rcampos", relCameraPos);
            setUniformf("u_light", light);
            setUniformf("u_color", color.r, color.g, color.b);
            setUniformf("u_innerRadius", innerRadius);
            setUniformf("u_outerRadius", outerRadius);
            setUniformMatrix4("u_model", model.val);
            setUniformMatrix4("u_projection", projection.val);
            setUniformMatrix4("u_invproj", invProjection.val);
        }
    }

    private static final class BloomThresholdShader extends Shader {
        float threshold = 0.8f;
        float thresholdScale = 5f;

        BloomThresholdShader() {
            super(Shaders.getShaderFi("screenspace.vert"), tree.get("shaders/starmap-bloom-threshold.frag"));
        }

        @Override
        public void apply() {
            setUniformi("u_texture", 0);
            setUniformf("u_threshold", threshold, thresholdScale);
        }
    }

    private static final class BloomBlurShader extends Shader {
        float dirX = 1f;
        float dirY = 0f;
        float size = 2f;

        BloomBlurShader() {
            super(tree.get("shaders/starmap-bloom-blur.vert"), tree.get("shaders/starmap-bloom-blur.frag"));
        }

        @Override
        public void apply() {
            setUniformi("u_texture", 0);
            setUniformf("dir", dirX, dirY);
            setUniformf("size", size, size);
        }
    }
}

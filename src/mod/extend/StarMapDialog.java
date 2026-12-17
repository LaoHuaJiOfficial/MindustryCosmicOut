package mod.extend;

import arc.Core;
import arc.assets.loaders.TextureLoader.TextureParameter;
import arc.graphics.Color;
import arc.graphics.Texture;
import arc.graphics.Texture.TextureFilter;
import arc.graphics.Texture.TextureWrap;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.gl.FrameBuffer;
import arc.input.KeyCode;
import arc.math.Mathf;
import arc.math.geom.Rect;
import arc.math.geom.Vec3;
import arc.scene.Element;
import arc.scene.Group;
import arc.scene.event.ElementGestureListener;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import arc.scene.event.Touchable;
import arc.scene.ui.Dialog;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;
import arc.math.geom.Vec2;
import arc.util.Align;
import arc.util.Nullable;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.gen.Icon;
import mindustry.graphics.Pal;
import mindustry.graphics.g3d.PlanetParams;
import mindustry.type.Planet;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mod.extend.starmap.HexCoord;
import mod.extend.starmap.HexGrid;
import mod.extend.starmap.HexPlanetMap;
import arc.func.Cons;
import arc.struct.ObjectMap;
import arc.struct.ObjectSet;
import arc.struct.OrderedMap;
import arc.struct.Seq;
import mindustry.type.Sector;
import mod.extend.sector.PlanetLogistics;
import mod.extend.sector.PlanetLogisticsData;
import mod.extend.type.pad.PadDisplayUI;
import mod.ModUI;
import mod.extend.starmap.PlanetPreviewPostProcess;
import mod.extend.starmap.StarMapPlanetData;
import mod.extend.starmap.StarMapPlanets;

import static mindustry.Vars.*;
import static mindustry.graphics.g3d.PlanetRenderer.camLength;

public class StarMapDialog extends BaseDialog {
    public final HexGrid hexGrid = new HexGrid();
    public final HexPlanetMap hexPlanets = new HexPlanetMap();

    public @Nullable Planet currentPlanet;
    public @Nullable HexCoord selectedHex;
    public Table sectorTop = new Table();

    public boolean selectingDestination = false;
    public @Nullable Cons<Sector> onSectorSelected;
    public @Nullable Sector selectFrom;
    public int selectMaxPath = 0;

    public Rect bounds = new Rect();
    public View view;

    public float bgParallax = 0.25f;
    public float bgScrollScale = 2700f;

    public @Nullable Texture spaceTexture;

    static final int maxPlanetPreviewsMobile = 32;
    static final int maxPlanetPreviewBufferSize = 512;
    static final int maxPlanetPreviewBufferSizeMobile = 256;
    static final int minPlanetPreviewBufferSize = 48;

    public static boolean previewDebug = false;
    static final Color previewDebugBorderColor = Color.valueOf("cccccc");

    final OrderedMap<PlanetPreviewKey, FrameBuffer> planetPreviews = new OrderedMap<>();
    final ObjectMap<Planet, Boolean> previewVisibility = new ObjectMap<>();
    final ObjectMap<Planet, Seq<Planet>> previewSavedChildren = new ObjectMap<>();
    final ObjectMap<Planet, Float> previewClipRadii = new ObjectMap<>();
    final ObjectMap<Planet, Vec3> previewPositions = new ObjectMap<>();
    final PlanetParams planetPreview = new PlanetParams();
    final Vec3 previewSavedPlanetPos = new Vec3();
    final Vec3 previewSavedStarPos = new Vec3();
    float previewSavedRootClip = -1f;
    long lastPreviewClearTime;

    final Seq<HexCoord> highlightHexes = new Seq<>();
    final ObjectSet<String> highlightHexKeys = new ObjectSet<>();

    public StarMapDialog() {
        super("", Styles.defaultDialog);

        //scaling/drag input
        addListener(new InputListener(){
            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                view.setScale(Mathf.clamp(view.scaleX - amountY / 10f * view.scaleX, 0.25f, 1f));
                view.setOrigin(Align.center);
                view.setTransform(true);
                return true;
            }

            @Override
            public boolean mouseMoved(InputEvent event, float x, float y){
                view.requestScroll();
                return super.mouseMoved(event, x, y);
            }
        });

        touchable = Touchable.enabled;

        addCaptureListener(new ElementGestureListener(){
            @Override
            public void zoom(InputEvent event, float initialDistance, float distance){
                if(view.lastZoom < 0){
                    view.lastZoom = view.scaleX;
                }

                view.setScale(Mathf.clamp(distance / initialDistance * view.lastZoom, 0.25f, 1f));
                view.setOrigin(Align.center);
                view.setTransform(true);
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                view.lastZoom = view.scaleX;
            }

            @Override
            public void pan(InputEvent event, float x, float y, float deltaX, float deltaY){
                view.panX += deltaX / view.scaleX;
                view.panY += deltaY / view.scaleY;
                view.moved = true;
                view.clamp();
            }
        });

        margin(0f);

        setup();

        rebuildButtons();

        onResize(this::rebuildButtons);

        released(() -> view.moved = false);

        loadSpaceTexture();
    }

    void loadSpaceTexture(){
        if(Core.assets.isLoaded("sprites/space.png", Texture.class)){
            spaceTexture = Core.assets.get("sprites/space.png", Texture.class);
        }else{
            Core.assets.load("sprites/space.png", Texture.class, new TextureParameter(){{
                magFilter = TextureFilter.linear;
                minFilter = TextureFilter.mipMapLinearLinear;
                wrapU = wrapV = TextureWrap.mirroredRepeat;
                genMipMaps = true;
            }}).loaded = t -> spaceTexture = t;
        }
    }

    @Override
    public Dialog show() {
        rebuildButtons();
        if (!selectingDestination) {
            currentPlanet = null;
            selectedHex = null;
        }
        clearPlanetPreviews();
        refreshStarmapLogistics();
        updateSelectedPlanet();

        return super.show();
    }

    void refreshStarmapLogistics() {
        PlanetLogistics.flushAllStats();
        for (Planet planet : content.planets()) {
            if (PlanetLogistics.hasBase(planet)) {
                PlanetLogistics.refreshImportRates(planet);
            }
        }
    }

    public void showSectorSelect(@Nullable Sector from, Cons<Sector> callback) {
        showSectorSelect(from, callback, 0);
    }

    public void showSectorSelect(@Nullable Sector from, Cons<Sector> callback, int maxPath) {
        selectingDestination = true;
        selectFrom = from;
        selectMaxPath = maxPath;
        onSectorSelected = callback;
        currentPlanet = from != null ? from.planet : null;
        show();
        if (from != null) {
            HexCoord hex = hexPlanets.planetCoord(from.planet);
            if (hex != null) selectedHex = new HexCoord(hex.a, hex.b, hex.c);
            view.focusHex(hex);
        }
    }

    public static boolean isStarmapPlanet(Planet planet) {
        return StarMapPlanets.isStarmapPlanet(planet);
    }

    public static boolean isSelectableDestination(Planet planet, @Nullable Sector from) {
        if (!isStarmapPlanet(planet)) return false;
        if (!PlanetLogistics.hasBase(planet)) return false;
        return from == null || from.planet != planet;
    }

    public static @Nullable Sector resolveSector(Planet planet) {
        for (Sector sector : planet.sectors) {
            if (sector.hasBase()) return sector;
        }
        if (planet.startSector >= 0 && planet.startSector < planet.sectors.size) {
            return planet.sectors.get(planet.startSector);
        }
        return planet.sectors.isEmpty() ? null : planet.sectors.first();
    }

    void confirmSectorSelect() {
        if (currentPlanet == null || !isStarmapPlanet(currentPlanet) || onSectorSelected == null) return;
        if (exceedsMaxPath()) return;

        Sector dest = resolveSector(currentPlanet);
        if (dest == null || dest == selectFrom) return;

        onSectorSelected.get(dest);
        hide();
    }

    boolean exceedsMaxPath() {
        if (!selectingDestination || selectMaxPath <= 0 || selectFrom == null || currentPlanet == null) return false;
        if (!isSelectableDestination(currentPlanet, selectFrom)) return false;
        return PadDisplayUI.planetPathSteps(selectFrom.planet, currentPlanet) > selectMaxPath;
    }

    @Override
    public void hide() {
        selectingDestination = false;
        onSectorSelected = null;
        selectFrom = null;
        selectMaxPath = 0;
        super.hide();
    }

    public void setup() {
        clearChildren();
        stack(
                view = new View(),
                buttons
        ).grow();

        hexPlanets.rebuild();
    }

    void resetStarMapView() {
        view.resetView();
    }

    public void rebuildButtons() {
        buttons.clearChildren();
        buttons.bottom();

        if (Core.graphics.isPortrait()) {
            buttons.add(sectorTop).colspan(2).fillX();
            buttons.row();
            buttons.table(t -> {
                t.button("@back", Icon.left, this::hide).size(200f, 54f).pad(2).bottom();
                t.button("@starmap.center", Icon.zoom, this::resetStarMapView).size(200f, 54f).pad(2).bottom();
            }).pad(0).margin(0);
            buttons.row();
        } else {
            buttons.button("@back", Icon.left, this::hide).size(200f, 54f).pad(2).bottom();
            buttons.add().growX();
            buttons.add(sectorTop).minWidth(280f);
            buttons.add().growX();
            buttons.table(t -> {
                t.button("@starmap.center", Icon.zoom, this::resetStarMapView).size(200f, 54f).pad(2).bottom();
            }).bottom().pad(0).margin(0);
        }
    }

    static String formatHexCoord(HexCoord hex) {
        return "<" + hex.a + ", " + hex.b + ", " + hex.c + ">";
    }

    void updateSelectedPlanet() {
        Planet planet = currentPlanet;
        Table stable = sectorTop;

        if (planet == null && selectedHex == null) {
            stable.clear();
            stable.visible = selectingDestination;
            if (selectingDestination) {
                stable.background(Styles.black6);
                stable.add("Select Destination").wrap().width(260f).pad(4f);
            }
            return;
        }

        stable.visible = true;
        stable.clear();
        stable.background(Styles.black6);

        Sector sector = planet != null && isStarmapPlanet(planet) ? resolveSector(planet) : null;
        HexCoord hex = selectedHex != null ? selectedHex : (planet != null ? hexPlanets.planetCoord(planet) : null);

        stable.table(title -> {
            if (planet != null) {
                title.add("[accent]" + planet.localizedName).padLeft(3).row();
                if (sector != null) {
                    title.add(sector.name()).color(Pal.gray).padLeft(3).row();
                }
            } else {
                title.add(Core.bundle.get("starmap.empty")).color(Pal.gray).padLeft(3).row();
            }
            if (hex != null) {
                title.add(formatHexCoord(hex)).color(Pal.gray).padLeft(3).row();
            }
        }).pad(0).row();
        stable.image().color(Pal.accent).fillX().height(3f).pad(3f).row();

        if (sector != null && sector.hasBase()) {
            stable.button("@stats", Icon.info, Styles.cleart, () -> ModUI.planetLogisticsStats.show(planet, sector))
                    .height(40f).fillX().row();
        }

        if (selectingDestination) {
            if (selectFrom != null && selectMaxPath > 0 && currentPlanet != null && isSelectableDestination(currentPlanet, selectFrom)) {
                int steps = PadDisplayUI.planetPathSteps(selectFrom.planet, currentPlanet);
                String stepColor = steps > selectMaxPath ? "[red]" : "[accent]";
                stable.add(Core.bundle.get("stat.maxpath") + ": " + stepColor + steps + "[lightgray] / [accent]" + selectMaxPath).pad(4f).row();
            }
            stable.button("@sectors.launch", Icon.upOpen, this::confirmSectorSelect)
                    .disabled(currentPlanet == null || !isSelectableDestination(currentPlanet, selectFrom) || exceedsMaxPath())
                    .size(200f, 54f).bottom().row();
        } else if (planet != null) {
            stable.button("View Planet", Icon.eye, () -> {
                ui.planet.viewPlanet(planet, false);
                this.hide();
            }).size(200f, 54f).bottom();
        }
    }

    void clearPlanetPreviews() {
        planetPreviews.each((key, buffer) -> buffer.dispose());
        planetPreviews.clear();
    }

    float previewSunAngle(Planet planet) {
        if (planet.parent == null) return 0f;

        StarMapPlanetData data = StarMapPlanets.get(planet);
        StarMapPlanetData starData = StarMapPlanets.get(planet.solarSystem);
        if (data == null || starData == null) return 0f;

        hexGrid.hexToWorld(data.hexCoord(), 0f, 0f, Tmp.v1);
        hexGrid.hexToWorld(starData.hexCoord(), 0f, 0f, Tmp.v2);
        return Mathf.angle(Tmp.v2.x - Tmp.v1.x, Tmp.v2.y - Tmp.v1.y);
    }

    void setPreviewLightPosition(Planet planet, Planet root) {
        StarMapPlanetData data = StarMapPlanets.get(planet);
        StarMapPlanetData starData = StarMapPlanets.get(root);
        if (data == null || starData == null) {
            root.position.set(0f, 0f, -10f);
            return;
        }

        float rad = previewSunAngle(planet) * Mathf.degRad;
        root.position.set(Mathf.cos(rad) * 10f, 0f, -Mathf.sin(rad) * 10f);
    }

    void beginPlanetPreview(Planet planet) {
        previewVisibility.clear();
        previewSavedChildren.clear();
        previewClipRadii.clear();
        previewPositions.clear();

        Planet root = planet.solarSystem;

        Seq<Planet> chain = new Seq<>();
        for (Planet node = planet; node != null; node = node.parent) {
            chain.add(node);
        }
        chain.reverse();

        ObjectSet<Planet> chainSet = new ObjectSet<>();
        chain.each(chainSet::add);

        for (Planet other : content.planets()) {
            if (other.solarSystem != root) continue;

            previewVisibility.put(other, other.visible);
            other.visible = chainSet.contains(other);
        }

        for (int i = 0; i < chain.size; i++) {
            Planet node = chain.get(i);
            previewSavedChildren.put(node, node.children.copy());

            if (i < chain.size - 1) {
                node.children.clear();
                node.children.add(chain.get(i + 1));
            } else {
                node.children.clear();
            }
        }

        previewSavedPlanetPos.set(planet.position);
        previewSavedStarPos.set(root.position);
        previewSavedRootClip = root.clipRadius;
        planet.position.setZero();

        for (int i = 0; i < chain.size - 1; i++) {
            Planet node = chain.get(i);
            if (node == root) continue;
            previewClipRadii.put(node, node.clipRadius);
            previewPositions.put(node, new Vec3().set(node.position));
            node.clipRadius = 0.001f;
            node.position.set(1e6f, 1e6f, 1e6f);
        }

        if (planet == root) {
            root.position.setZero();
        } else {
            setPreviewLightPosition(planet, root);
            root.clipRadius = 0.001f;
        }
    }

    void endPlanetPreview(Planet planet) {
        Planet root = planet.solarSystem;

        previewSavedChildren.each((node, children) -> {
            node.children.clear();
            node.children.addAll(children);
        });
        previewClipRadii.each((node, clip) -> node.clipRadius = clip);
        previewPositions.each((node, pos) -> node.position.set(pos));

        planet.position.set(previewSavedPlanetPos);
        root.position.set(previewSavedStarPos);
        root.clipRadius = previewSavedRootClip;

        previewVisibility.each((other, visible) -> other.visible = visible);

        previewSavedChildren.clear();
        previewClipRadii.clear();
        previewPositions.clear();
        previewVisibility.clear();
    }

    void ensurePlanetMesh(Planet planet) {
        if (planet.mesh == null && planet.meshLoader != null) {
            planet.mesh = planet.meshLoader.get();
        }
    }

    static final Color payloadLogisticsColor = Pal.ammo;
    static final Color itemLogisticsColor = Pal.items;
    static final Color liquidLogisticsColor = Pal.techBlue;

    enum LogisticsLane {
        payload(-1f, payloadLogisticsColor),
        item(0f, itemLogisticsColor),
        liquid(1f, liquidLogisticsColor);

        final float index;
        final Color color;

        LogisticsLane(float index, Color color) {
            this.index = index;
            this.color = color;
        }
    }

    static class LogisticsLink {
        final StarMapPlanetData from, to;
        final LogisticsLane lane;
        final boolean exportFromSelected;

        LogisticsLink(StarMapPlanetData from, StarMapPlanetData to, LogisticsLane lane, boolean exportFromSelected) {
            this.from = from;
            this.to = to;
            this.lane = lane;
            this.exportFromSelected = exportFromSelected;
        }
    }

    void eachLogisticsLink(@Nullable Planet selectedPlanet, Cons<LogisticsLink> cons) {
        ObjectSet<String> seen = new ObjectSet<>();

        if (selectedPlanet != null && PlanetLogistics.hasBase(selectedPlanet)) {
            PlanetLogisticsData selectedData = PlanetLogistics.get(selectedPlanet);
            StarMapPlanetData selectedEntry = StarMapPlanets.get(selectedPlanet);

            for (StarMapPlanetData otherEntry : StarMapPlanets.all) {
                Planet other = otherEntry.planet;
                if (!isStarmapPlanet(other) || other == selectedPlanet) continue;
                if (!PlanetLogistics.hasBase(other)) continue;

                PlanetLogisticsData otherData = PlanetLogistics.get(other);
                String importKey = other.name + "->" + selectedPlanet.name;

                if (otherData.anyExportsTo(selectedPlanet)) {
                    addLink(cons, seen, importKey, otherEntry, selectedEntry, otherData, selectedPlanet, false);
                }

                if (selectedData.anyExportsTo(other)) {
                    addLink(cons, seen, selectedPlanet.name + "->" + other.name, selectedEntry, otherEntry, selectedData, other, true);
                }
            }
            return;
        }

        for (StarMapPlanetData fromEntry : StarMapPlanets.all) {
            Planet from = fromEntry.planet;
            if (!isStarmapPlanet(from)) continue;
            if (!PlanetLogistics.hasBase(from)) continue;

            PlanetLogisticsData fromData = PlanetLogistics.get(from);
            for (StarMapPlanetData toEntry : StarMapPlanets.all) {
                Planet dest = toEntry.planet;
                if (!isStarmapPlanet(dest) || from == dest) continue;

                String key = from.name + "->" + dest.name;
                if (seen.contains(key)) continue;
                if (!fromData.anyExportsTo(dest)) continue;

                addLink(cons, seen, key, fromEntry, toEntry, fromData, dest, true);
            }
        }
    }

    void addLink(Cons<LogisticsLink> cons, ObjectSet<String> seen, String key, StarMapPlanetData from, StarMapPlanetData to, PlanetLogisticsData data, Planet dest, boolean exportFromSelected) {
        if (data.anyPayloadExportsTo(dest)) tryAddLink(cons, seen, key + ":payload", from, to, LogisticsLane.payload, exportFromSelected);
        if (data.anyItemExportsTo(dest)) tryAddLink(cons, seen, key + ":item", from, to, LogisticsLane.item, exportFromSelected);
        if (data.anyLiquidExportsTo(dest)) tryAddLink(cons, seen, key + ":liquid", from, to, LogisticsLane.liquid, exportFromSelected);
    }

    void tryAddLink(Cons<LogisticsLink> cons, ObjectSet<String> seen, String key, StarMapPlanetData from, StarMapPlanetData to, LogisticsLane lane, boolean exportFromSelected) {
        if (seen.contains(key)) return;
        seen.add(key);
        cons.get(new LogisticsLink(from, to, lane, exportFromSelected));
    }

    void drawLogisticsArc(float x1, float y1, float x2, float y2, Color from, Color to, float laneIndex, float alpha, float stroke) {
        float ang = Mathf.angle(x2 - x1, y2 - y1);
        float len = Mathf.dst(x1, y1, x2, y2);
        float pad = hexGrid.size * 0.55f;
        if (len <= pad * 1.2f) return;

        float perpX = Mathf.cosDeg(ang + 90f);
        float perpY = Mathf.sinDeg(ang + 90f);
        float laneSpacing = hexGrid.lineWidth * 2.8f;
        float laneOffset = laneIndex * laneSpacing;

        float sx = x1 + Mathf.cosDeg(ang) * pad + perpX * laneOffset;
        float sy = y1 + Mathf.sinDeg(ang) * pad + perpY * laneOffset;
        float ex = x2 - Mathf.cosDeg(ang) * pad + perpX * laneOffset;
        float ey = y2 - Mathf.sinDeg(ang) * pad + perpY * laneOffset;

        float fin = (Time.globalTime / 90f) % 1f, fout = 1 - fin;
        Tmp.c1.set(from).lerp(to, fout);
        Tmp.v1.set(sx, sy).lerp(ex, ey, fin);
        Draw.alpha(alpha);
        Lines.stroke(stroke);
        Lines.line(sx, sy, Tmp.c1, Tmp.v1.x, Tmp.v1.y, to);
        Lines.line(Tmp.v1.x, Tmp.v1.y, from, ex, ey, Tmp.c1);

        Draw.reset();
    }

    void drawSelectHexPath(HexCoord from, HexCoord to, float offsetX, float offsetY, Color color, float alpha, float stroke) {
        Seq<HexCoord> path = HexCoord.path(from, to);
        if (path.size < 2) return;

        float pad = hexGrid.size * 0.55f;

        Draw.z(0.66f);
        Draw.alpha(alpha);
        Lines.stroke(stroke, color);

        for (int i = 0; i < path.size - 1; i++) {
            hexGrid.hexToWorld(path.get(i), offsetX, offsetY, Tmp.v1);
            hexGrid.hexToWorld(path.get(i + 1), offsetX, offsetY, Tmp.v2);

            float x1 = Tmp.v1.x, y1 = Tmp.v1.y, x2 = Tmp.v2.x, y2 = Tmp.v2.y;
            if (i == 0) {
                float ang = Mathf.angle(x2 - x1, y2 - y1);
                x1 += Mathf.cosDeg(ang) * pad;
                y1 += Mathf.sinDeg(ang) * pad;
            }
            if (i == path.size - 2) {
                float ang = Mathf.angle(x2 - x1, y2 - y1);
                x2 -= Mathf.cosDeg(ang) * pad;
                y2 -= Mathf.sinDeg(ang) * pad;
            }

            if (Mathf.dst(x1, y1, x2, y2) <= 0.001f) continue;
            Lines.line(x1, y1, x2, y2);
        }

        Draw.reset();
    }

    @Nullable FrameBuffer getPlanetPreviewBuffer(Planet planet, int size) {
        if (planet.mesh == null || size < 1) return null;
        if (!selectingDestination && !planet.visible && !StarMapPlanets.has(planet)) return null;

        ensurePlanetMesh(planet);
        if (planet.mesh == null) return null;

        if (mobile && Time.timeSinceMillis(lastPreviewClearTime) > 2000 && planetPreviews.size > maxPlanetPreviewsMobile) {
            Seq<PlanetPreviewKey> keys = planetPreviews.orderedKeys().copy();
            for (int i = 0; i < planetPreviews.size - maxPlanetPreviewsMobile; i++) {
                planetPreviews.remove(keys.get(i)).dispose();
            }
            lastPreviewClearTime = Time.millis();
        }

        PlanetPreviewKey key = new PlanetPreviewKey(planet, size, previewCamScale(planet), previewFadeStart(planet), previewFadeEnd(planet), previewViewPitch(planet), previewViewYaw(planet));
        if (!planetPreviews.containsKey(key)) {
            FrameBuffer buffer = createPlanetPreviewBuffer(planet, size);
            if (buffer != null) {
                planetPreviews.put(key, buffer);
            }
        }

        return planetPreviews.get(key);
    }

    @Nullable FrameBuffer createPlanetPreviewBuffer(Planet planet, int size) {
        size = clampPreviewBufferSize(size);
        if (size < 1) return null;

        Draw.flush();

        FrameBuffer buffer = new FrameBuffer(size, size);
        buffer.begin(Color.clear);

        float savedRotateTime = planet.rotateTime;
        float savedOrbitTime = planet.orbitTime;

        beginPlanetPreview(planet);
        try {
            setupPlanetPreview(planet, size);
            planet.rotateTime = Float.MAX_VALUE;
            planet.orbitTime = Float.MAX_VALUE;
            renderer.planets.render(planetPreview);
        } catch (Exception e) {
            buffer.end();
            buffer.dispose();
            return null;
        } finally {
            planet.rotateTime = savedRotateTime;
            planet.orbitTime = savedOrbitTime;
            endPlanetPreview(planet);
        }

        buffer.end();
        Draw.flush();

        float fadeStart = previewFadeStart(planet);
        float fadeEnd = previewFadeEnd(planet);
        return PlanetPreviewPostProcess.apply(buffer, fadeStart, fadeEnd);
    }

    float previewFadeStart(Planet planet){
        StarMapPlanetData data = StarMapPlanets.get(planet);
        return data == null ? 1f : data.fadeStartRadius;
    }

    float previewFadeEnd(Planet planet){
        StarMapPlanetData data = StarMapPlanets.get(planet);
        return data == null ? 1f : data.fadeEndRadius;
    }

    float previewViewPitch(Planet planet) {
        StarMapPlanetData data = StarMapPlanets.get(planet);
        return data == null ? 0f : data.viewPitch;
    }

    float previewViewYaw(Planet planet) {
        StarMapPlanetData data = StarMapPlanets.get(planet);
        return data == null ? 0f : data.viewYaw;
    }

    void applyPreviewCamPos(Planet planet) {
        Tmp.v33.set(0f, camLength, previewCamTilt);

        float rad = previewSunAngle(planet) * Mathf.degRad;
        Tmp.v31.set(Mathf.cos(rad), 0f, -Mathf.sin(rad)).nor();

        float yaw = previewViewYaw(planet);
        if (!Mathf.zero(yaw)) {
            Tmp.v33.rotate(Tmp.v31, yaw);
        }

        float pitch = previewViewPitch(planet);
        if (!Mathf.zero(pitch)) {
            Tmp.v32.set(Tmp.v31).crs(Vec3.Y).nor();
            if (Tmp.v32.len2() < 1e-4f) Tmp.v32.set(1f, 0f, 0f);
            Tmp.v33.rotate(Tmp.v32, pitch);
        }

        planetPreview.camPos.set(Tmp.v33);
    }

    static final float previewCamTilt = 0.08f;

    float previewCamScale(Planet planet) {
        StarMapPlanetData data = StarMapPlanets.get(planet);
        if (data == null || data.camScale <= 0f) return 1f;
        return data.camScale;
    }

    int clampPreviewBufferSize(float drawPixels) {
        int max = mobile ? maxPlanetPreviewBufferSizeMobile : maxPlanetPreviewBufferSize;
        return Math.max(minPlanetPreviewBufferSize, Math.min(max, Math.round(drawPixels)));
    }

    void setupPlanetPreview(Planet planet, int size) {
        planetPreview.planet = planet;
        planetPreview.viewW = size;
        planetPreview.viewH = size;
        planetPreview.drawUi = false;
        planetPreview.drawSkybox = false;
        planetPreview.alwaysDrawAtmosphere = true;
        planetPreview.uiAlpha = 0f;
        float camScale = previewCamScale(planet);
        planetPreview.zoom = Math.max(0.15f, 1f + camLength * (camScale - 1f) / 2f);
        planetPreview.renderer = null;
        planetPreview.otherCamPos = null;
        planetPreview.otherCamAlpha = 0f;
        applyPreviewCamPos(planet);
    }

    static final class PlanetPreviewKey {
        final Planet planet;
        final int size;
        final float camScale;
        final float fadeStart;
        final float fadeEnd;
        final float viewPitch;
        final float viewYaw;

        PlanetPreviewKey(Planet planet, int size, float camScale, float fadeStart, float fadeEnd, float viewPitch, float viewYaw) {
            this.planet = planet;
            this.size = size;
            this.camScale = camScale;
            this.fadeStart = fadeStart;
            this.fadeEnd = fadeEnd;
            this.viewPitch = viewPitch;
            this.viewYaw = viewYaw;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof PlanetPreviewKey other
                    && other.planet == planet
                    && other.size == size
                    && Float.compare(other.camScale, camScale) == 0
                    && Float.compare(other.fadeStart, fadeStart) == 0
                    && Float.compare(other.fadeEnd, fadeEnd) == 0
                    && Float.compare(other.viewPitch, viewPitch) == 0
                    && Float.compare(other.viewYaw, viewYaw) == 0;
        }

        @Override
        public int hashCode() {
            return planet.hashCode() * 31 + size * 17 + Float.floatToIntBits(camScale) * 13
                    + Float.floatToIntBits(fadeStart) * 7 + Float.floatToIntBits(fadeEnd)
                    + Float.floatToIntBits(viewPitch) * 5 + Float.floatToIntBits(viewYaw) * 3;
        }
    }

    void buildHighlightRegion(HexCoord center, int hexSize) {
        highlightHexes.clear();
        highlightHexKeys.clear();
        HexCoord.eachWithin(center, hexSize, hex -> {
            highlightHexes.add(new HexCoord(hex.a, hex.b, hex.c));
            highlightHexKeys.add(HexCoord.key(hex));
        });
    }

    void buildHighlightRegion(HexCoord single) {
        highlightHexes.clear();
        highlightHexKeys.clear();
        highlightHexes.add(new HexCoord(single.a, single.b, single.c));
        highlightHexKeys.add(HexCoord.key(single));
    }

    void drawHexRegionFill(float offsetX, float offsetY, Color color, float fillAlpha) {
        for (int i = 0; i < highlightHexes.size; i++) {
            HexCoord hex = highlightHexes.get(i);
            hexGrid.hexToWorld(hex, offsetX, offsetY, Tmp.v1);
            Draw.color(color, fillAlpha);
            Fill.poly(Tmp.v1.x, Tmp.v1.y, 6, hexGrid.size, hexGrid.rotation);
        }
    }

    void drawHexRegionOutline(float offsetX, float offsetY) {
        float rot = hexGrid.rotation;
        float r = hexGrid.size;
        for (int h = 0; h < highlightHexes.size; h++) {
            HexCoord hex = highlightHexes.get(h);
            hexGrid.hexToWorld(hex, offsetX, offsetY, Tmp.v1);
            float cx = Tmp.v1.x, cy = Tmp.v1.y;
            for (int i = 0; i < 6; i++) {
                int[] dir = HexCoord.neighbors[HexCoord.edgeNeighbor[i]];
                if (highlightHexKeys.contains(HexCoord.key(hex.a + dir[0], hex.b + dir[1], hex.c + dir[2]))) continue;
                float a1 = (rot + i * 60f) * Mathf.degRad;
                float a2 = (rot + (i + 1) * 60f) * Mathf.degRad;
                Lines.line(
                        cx + Mathf.cos(a1) * r, cy + Mathf.sin(a1) * r,
                        cx + Mathf.cos(a2) * r, cy + Mathf.sin(a2) * r
                );
            }
        }
    }

    void drawPlanetFallback(float px, float py, float drawSize, Planet planet, float alpha){
        float radius = drawSize / 2f;

        Draw.z(1f);
        Draw.color(planet.iconColor, alpha * 0.85f);
        Fill.circle(px, py, radius);

        Lines.stroke(Scl.scl(2f), planet.iconColor);
        Draw.alpha(alpha);
        Lines.circle(px, py, radius);

        float isize = radius * 1.6f;
        Draw.color(Color.white, alpha);
        Draw.rect(Icon.planet.getRegion(), px, py, isize, isize);
    }

    void drawPreviewDebugBorder(float px, float py, float drawSize, float alpha){
        if(!previewDebug) return;

        Draw.z(1.05f);
        Lines.stroke(Scl.scl(1f), previewDebugBorderColor);
        Draw.alpha(alpha);
        Lines.rect(px - drawSize / 2f, py - drawSize / 2f, drawSize, drawSize);
    }

    void drawSpaceBackground(float viewWidth, float viewHeight, float panX, float panY, float scaleX, float scaleY, float alpha){
        if(spaceTexture == null) return;
        if(scaleX <= 0f) scaleX = 1f;
        if(scaleY <= 0f) scaleY = 1f;

        float scrollX = -panX * bgParallax / (bgScrollScale * scaleX) - 0.1f;
        float scrollY = panY * bgParallax / (bgScrollScale * scaleY) - 0.1f;

        Draw.z(-1f);
        Draw.color(1f, 1f, 1f, alpha);
        Tmp.tr1.set(Draw.wrap(spaceTexture));
        Tmp.tr1.scroll(scrollX, scrollY);
        Draw.rect(Tmp.tr1, viewWidth / 2f, viewHeight / 2f, viewWidth / scaleX, viewHeight / scaleY);
        Draw.color();
    }

    public class View extends Group {
        public static final float initialPanX = 0f;
        public static final float initialPanY = -30f;
        public static final float initialScale = 1f;

        public float panX = initialPanX, panY = initialPanY, lastZoom = -1;
        public boolean moved = false;
        public @Nullable HexCoord hoverHex;

        {
            rebuildAll();
        }

        public void resetView() {
            panX = initialPanX;
            panY = initialPanY;
            lastZoom = -1;
            moved = false;
            setScale(initialScale);
            setOrigin(Align.center);
            setTransform(true);
        }

        public void rebuildAll(){
            setOrigin(Align.center);
            setTransform(true);

            clearListeners();

            //add listener to the background rect, so it doesn't get unnecessary touch input
            addListener(new ElementGestureListener(){
                @Override
                public void tap(InputEvent event, float x, float y, int count, KeyCode button){
                    if(moved || button != KeyCode.mouseLeft) return;

                    updateHoverHex(x, y);
                    selectedHex = hoverHex == null ? null : new HexCoord(hoverHex.a, hoverHex.b, hoverHex.c);
                    Planet planet = hexPlanets.planetAt(hoverHex);

                    if (planet != null && StarMapPlanets.has(planet)) {
                        currentPlanet = planet;
                    } else if (!selectingDestination && planet != null) {
                        currentPlanet = planet;
                    } else {
                        currentPlanet = null;
                    }
                    updateSelectedPlanet();
                }

                @Override
                public void touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    super.touchDown(event, x, y, pointer, button);
                }
            });

            addListener(new InputListener(){
                @Override
                public boolean mouseMoved(InputEvent event, float x, float y){
                    updateHoverHex(x, y);
                    return false;
                }

                @Override
                public void exit(InputEvent event, float x, float y, int pointer, Element toActor){
                    hoverHex = null;
                }
            });
        }

        void focusHex(HexCoord hex) {
            panX = -hexGrid.axis0WorldStep() * hex.a;
            panY = -hexGrid.axis120WorldStep() * (hex.c + hex.a * 0.5f);
        }

        @Nullable HexCoord currentSectorHex() {
            Sector sector = selectingDestination ? selectFrom : (state.isCampaign() ? state.rules.sector : null);
            if (sector == null) return null;
            return hexPlanets.planetCoord(sector.planet);
        }

        void updateHoverHex(float localX, float localY){
            hoverHex = hexGrid.localToHex(localX, localY, panX, panY, width, height);
        }

        void clamp(){
        }

        @Override
        public @Nullable Element hit(float x, float y, boolean touchable){
            if(touchable && this.touchable == Touchable.disabled) return null;

            Element[] childrenArray = getChildren().items;
            for(int i = getChildren().size - 1; i >= 0; i--){
                Element child = childrenArray[i];
                if(!child.visible) continue;
                child.parentToLocalCoordinates(Tmp.v2.set(x, y));
                Element childHit = child.hit(Tmp.v2.x, Tmp.v2.y, touchable);
                if(childHit != null) return childHit;
            }

            if(!visible) return null;
            if(touchable && this.touchable != Touchable.enabled) return null;

            float sx = scaleX, sy = scaleY;
            if(sx <= 0f) sx = 1f;
            if(sy <= 0f) sy = 1f;

            float halfW = width * 0.5f / sx;
            float halfH = height * 0.5f / sy;
            float ox = originX + translation.x;
            float oy = originY + translation.y;

            return x >= ox - halfW && x < ox + halfW && y >= oy - halfH && y < oy + halfH ? this : null;
        }

        @Override
        public void act(float delta){
            super.act(delta);
            if(hasMouse()){
                Tmp.v1.set(Core.input.mouseX(), Core.input.mouseY());
                screenToLocalCoordinates(Tmp.v1);
                updateHoverHex(Tmp.v1.x, Tmp.v1.y);
            }
        }

        @Override
        public void draw(){
            clamp();

            float clipW = width;
            float clipH = height;
            float clipX = (width - clipW) / 2f;
            float clipY = (height - clipH) / 2f;
            if(clipBegin(clipX, clipY, clipW, clipH)){
                if(transform) applyTransform(computeTransform());

                drawSpaceBackground(width, height, panX, panY, scaleX, scaleY, parentAlpha);

                float offsetX = panX + width / 2f, offsetY = panY + height / 2f;
                drawPlanetHexGlow(offsetX, offsetY);
                hexGrid.draw(width, height, scaleX, scaleY, offsetX, offsetY, hoverHex, parentAlpha);
                drawCurrentSectorHighlight(offsetX, offsetY);
                drawSelectedHexHighlight(offsetX, offsetY);
                drawPlanets(offsetX, offsetY);
                drawLogisticsArrows(offsetX, offsetY);
                super.drawChildren();

                if(transform) resetTransform();
                clipEnd();
            }
        }

        void drawLogisticsArrows(float offsetX, float offsetY) {
            if (selectingDestination) {
                drawSelectPathPreview(offsetX, offsetY);
                return;
            }

            Draw.z(0.65f);
            Planet selectedPlanet = currentPlanet;

            eachLogisticsLink(selectedPlanet, link -> {
                hexGrid.hexToWorld(hexPlanets.planetCoord(link.from), offsetX, offsetY, Tmp.v1);
                hexGrid.hexToWorld(hexPlanets.planetCoord(link.to), offsetX, offsetY, Tmp.v2);

                boolean highlight = selectedPlanet != null && (selectedPlanet == link.from.planet || selectedPlanet == link.to.planet);
                float alpha = parentAlpha * (highlight ? 0.8f : 0.4f);
                float stroke = hexGrid.lineWidth * (highlight ? 1.5f : 1f);

                if (!highlight && selectedPlanet == null) {
                    Tmp.c2.set(link.lane.color).lerp(Pal.gray, 0.5f);
                    Tmp.c3.set(Pal.gray).a(0.5f);
                } else if (!link.exportFromSelected) {
                    Tmp.c2.set(link.lane.color);
                    Tmp.c3.set(Pal.gray);
                } else {
                    Tmp.c2.set(link.lane.color);
                    Tmp.c3.set(Pal.gray);
                }

                drawLogisticsArc(Tmp.v1.x, Tmp.v1.y, Tmp.v2.x, Tmp.v2.y, Tmp.c2, Tmp.c3, link.lane.index, alpha, stroke);
            });

            Draw.reset();
        }

        void drawSelectPathPreview(float offsetX, float offsetY) {
            if (selectFrom == null || currentPlanet == null) return;
            if (!isSelectableDestination(currentPlanet, selectFrom)) return;

            HexCoord fromHex = hexPlanets.planetCoord(selectFrom.planet);
            HexCoord toHex = hexPlanets.planetCoord(currentPlanet);
            if (fromHex == null || toHex == null) return;

            float stroke = hexGrid.lineWidth * 1.75f;
            drawSelectHexPath(fromHex, toHex, offsetX, offsetY, Color.white, parentAlpha * 0.95f, stroke);
        }

        void drawPlanets(float offsetX, float offsetY){
            drawPlanetOrbits(offsetX, offsetY);
            for(StarMapPlanetData data : StarMapPlanets.all){
                drawPlanet(data, offsetX, offsetY);
            }
        }

        void drawPlanetOrbits(float offsetX, float offsetY){
            Draw.z(0.5f);

            for(StarMapPlanetData childData : StarMapPlanets.all){
                Planet child = childData.planet;
                StarMapPlanetData parentData = StarMapPlanets.get(child.parent);
                if(parentData == null || !child.drawOrbit) continue;

                hexGrid.hexToWorld(hexPlanets.planetCoord(childData), offsetX, offsetY, Tmp.v1);
                hexGrid.hexToWorld(hexPlanets.planetCoord(parentData), offsetX, offsetY, Tmp.v2);

                float orbitRadius = Tmp.v1.dst(Tmp.v2);
                if(orbitRadius < hexGrid.size * 0.25f) continue;
                Lines.stroke(hexGrid.lineWidth);

                Draw.color(Pal.gray);
                Draw.alpha(parentAlpha * 0.4f);
                Lines.circle(Tmp.v2.x, Tmp.v2.y, orbitRadius);

                Draw.color(child.iconColor);
                Draw.alpha(parentAlpha * 0.25f);
                Lines.line(Tmp.v2.x, Tmp.v2.y, Tmp.v1.x, Tmp.v1.y);
            }

            for(StarMapPlanetData fromData : StarMapPlanets.all){
                hexGrid.hexToWorld(hexPlanets.planetCoord(fromData), offsetX, offsetY, Tmp.v1);

                for(StarMapPlanetData linkData : fromData.links){
                    hexGrid.hexToWorld(hexPlanets.planetCoord(linkData), offsetX, offsetY, Tmp.v2);

                    Lines.stroke(hexGrid.lineWidth * 1.25f);
                    Draw.color(Pal.accent);
                    Draw.alpha(parentAlpha * 0.4f);
                    Lines.line(Tmp.v1.x, Tmp.v1.y, Tmp.v2.x, Tmp.v2.y);
                }
            }

            Draw.reset();
        }

        void drawPlanetHexGlow(float offsetX, float offsetY){
            StarMapPlanetData selectedData = selectedHex() == null ? null : hexPlanets.dataAt(selectedHex());
            HexCoord sectorHex = currentSectorHex();

            Draw.z(0.05f);
            for(StarMapPlanetData data : StarMapPlanets.all){
                HexCoord.eachWithin(data.hexCoord(), data.hexSize, hex -> {
                    if(selectedData == data) return;
                    if(sectorHex != null && data.occupies(sectorHex)) return;

                    hexGrid.hexToWorld(hex, offsetX, offsetY, Tmp.v1);
                    Draw.color(Color.white, parentAlpha * 0.08f);
                    Fill.poly(Tmp.v1.x, Tmp.v1.y, 6, hexGrid.size, hexGrid.rotation);
                });
            }
            Draw.reset();
        }

        void drawCurrentSectorHighlight(float offsetX, float offsetY) {
            Sector sector = selectingDestination ? selectFrom : (state.isCampaign() ? state.rules.sector : null);
            if (sector == null) return;

            StarMapPlanetData data = StarMapPlanets.get(sector.planet);
            if (data == null) return;

            StarMapPlanetData selectedData = selectedHex() == null ? null : hexPlanets.dataAt(selectedHex());
            if (selectedData == data) return;

            Draw.z(0.12f);
            buildHighlightRegion(data.hexCoord(), data.hexSize);
            drawHexRegionFill(offsetX, offsetY, Pal.heal, parentAlpha * 0.35f);
            Lines.stroke(hexGrid.lineWidth * 2f, Pal.heal);
            Draw.alpha(parentAlpha * 0.85f);
            drawHexRegionOutline(offsetX, offsetY);
            Draw.reset();
        }

        void drawSelectedHexHighlight(float offsetX, float offsetY){
            HexCoord selectedHex = selectedHex();
            if(selectedHex == null) return;

            StarMapPlanetData data = hexPlanets.dataAt(selectedHex);

            Draw.z(0.15f);
            if(data != null){
                buildHighlightRegion(data.hexCoord(), data.hexSize);
            }else{
                buildHighlightRegion(selectedHex);
            }
            drawHexRegionFill(offsetX, offsetY, Pal.accent, parentAlpha * 0.4f);
            Lines.stroke(hexGrid.lineWidth * 2f, Pal.accent);
            Draw.alpha(parentAlpha);
            drawHexRegionOutline(offsetX, offsetY);
            Draw.reset();
        }

        @Nullable HexCoord selectedHex(){
            return StarMapDialog.this.selectedHex;
        }

        void drawPlanet(StarMapPlanetData data, float offsetX, float offsetY){
            Planet planet = data.planet;
            hexGrid.hexToWorld(hexPlanets.planetCoord(data), offsetX, offsetY, Tmp.v1);
            float px = Tmp.v1.x, py = Tmp.v1.y;
            float size = Scl.scl(planet.radius) * data.starmapSize;
            float drawSize = size * hexGrid.size;
            int texSize = clampPreviewBufferSize(drawSize);
            float drawAlpha = parentAlpha * (selectingDestination && planet == selectFromPlanet() ? 0.55f : 1f);

            Draw.z(1f);
            FrameBuffer preview = getPlanetPreviewBuffer(planet, texSize);
            if (preview != null) {
                Draw.color(Color.white, drawAlpha);
                if (Mathf.zero(data.viewRotation)) {
                    Draw.rect(Draw.wrap(preview.getTexture()), px, py, drawSize, -drawSize);
                } else {
                    Draw.rect(Draw.wrap(preview.getTexture()), px, py, drawSize, -drawSize, data.viewRotation);
                }
            } else {
                drawPlanetFallback(px, py, drawSize, planet, drawAlpha);
            }

            drawPreviewDebugBorder(px, py, drawSize, drawAlpha);
            Draw.reset();
        }

        @Nullable Planet selectFromPlanet() {
            return selectFrom == null ? null : selectFrom.planet;
        }
    }
}

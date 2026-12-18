package mod.ui;

import arc.Core;
import arc.assets.loaders.TextureLoader.TextureParameter;
import arc.graphics.Color;
import arc.graphics.Gl;
import arc.graphics.Texture;
import arc.graphics.Texture.TextureFilter;
import arc.graphics.Texture.TextureWrap;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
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
import arc.scene.ui.Button;
import arc.scene.ui.Dialog;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;
import arc.math.geom.Vec2;
import arc.util.Align;
import arc.util.Log;
import arc.util.Nullable;
import arc.util.Time;
import arc.util.Tmp;
import mindustry.gen.Icon;
import mindustry.gen.Tex;
import mindustry.graphics.Pal;
import mindustry.graphics.g3d.PlanetParams;
import mindustry.type.Planet;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mod.starmap.HexCoord;
import mod.starmap.HexGrid;
import mod.starmap.HexPlanetMap;
import arc.func.Cons;
import arc.struct.ObjectSet;
import arc.struct.OrderedMap;
import arc.struct.Seq;
import mindustry.type.Sector;
import mod.sector.PlanetLogistics;
import mod.sector.PlanetLogisticsData;
import mod.ModUI;
import mod.starmap.PlanetPreviewPostProcess;
import mod.starmap.PlanetPreviewRenderer;
import mod.starmap.StarMapPlanetData;
import mod.starmap.StarMapPlanets;

import static mindustry.Vars.*;
import static mindustry.graphics.g3d.PlanetRenderer.camLength;

public class StarMapDialog extends BaseDialog {
    public final HexGrid hexGrid = new HexGrid();
    public final HexPlanetMap hexPlanets = new HexPlanetMap();

    public @Nullable Planet currentPlanet;
    public @Nullable HexCoord selectedHex;
    public @Nullable Planet focusedSystem;
    public Table sectorTop = new Table();
    public Table systemTabs = new Table();
    final Seq<Planet> systems = new Seq<>();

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
    static final int maxPlanetPreviewBufferSize = 2560;
    static final int maxPlanetPreviewBufferSizeMobile = 256;
    static final int minPlanetPreviewBufferSize = 48;
    static final int maxNewPreviewsPerFrame = 4;
    static final int maxNewPreviewsPerFrameMobile = 1;
    static final float minViewScale = 0.15f;
    static final float maxViewScale = 1f;

    public static boolean previewDebug = false;
    static final Color previewDebugBorderColor = Color.valueOf("cccccc");

    final OrderedMap<PlanetPreviewKey, FrameBuffer> planetPreviews = new OrderedMap<>();
    final ObjectSet<PlanetPreviewKey> failedPreviews = new ObjectSet<>();
    final ObjectSet<Planet> failedMeshLoads = new ObjectSet<>();
    final PlanetParams planetPreview = new PlanetParams();
    @Nullable PlanetPreviewRenderer planetPreviewRenderer;
    long previewFrameId = -1;
    int previewsCreatedThisFrame;

    final Seq<HexCoord> highlightHexes = new Seq<>();
    final ObjectSet<String> highlightHexKeys = new ObjectSet<>();

    public StarMapDialog() {
        super("", Styles.defaultDialog);

        //scaling/drag input
        addListener(new InputListener(){
            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                view.setScale(Mathf.clamp(view.scaleX - amountY / 10f * view.scaleX, minViewScale, maxViewScale));
                view.autoFitPending = false;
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

                view.setScale(Mathf.clamp(distance / initialDistance * view.lastZoom, minViewScale, maxViewScale));
                view.autoFitPending = false;
                view.setOrigin(Align.center);
                view.setTransform(true);
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                view.lastZoom = view.scaleX;
            }

            @Override
            public void pan(InputEvent event, float x, float y, float deltaX, float deltaY){
                view.autoFitPending = false;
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
        focusedSystem = null;
        refreshSystems();
        rebuildButtons();
        if (!selectingDestination) {
            currentPlanet = null;
            selectedHex = null;
        }
        clearPlanetPreviews();
        refreshStarmapLogistics();
        updateSelectedPlanet();
        view.resetView();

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
        focusedSystem = null;
        selectedHex = null;
        show();
        if (from != null) {
            HexCoord hex = hexPlanets.planetCoord(from.planet);
            if (hex != null) {
                selectedHex = new HexCoord(hex.a, hex.b, hex.c);
                view.focusHex(hex);
            }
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
        clearPlanetPreviews();
        super.hide();
    }

    public void setup() {
        clearChildren();
        stack(
                view = new View(),
                buttons,
                systemTabs
        ).grow();

        systemTabs.touchable = Touchable.childrenOnly;
        systemTabs.top().left();
        refreshSystems();
    }

    void refreshSystems() {
        systems.clear();
        for (StarMapPlanetData data : StarMapPlanets.all) {
            Planet system = data.solarSystem();
            if (!systems.contains(system)) systems.add(system);
        }
        if (focusedSystem != null && !systems.contains(focusedSystem)) {
            focusedSystem = null;
        }
        applySystemLayout();
        hexPlanets.rebuild();
        rebuildSystemTabs();
    }

    void applySystemLayout() {
        for (StarMapPlanetData data : StarMapPlanets.all) {
            data.offsetA = 0;
            data.offsetC = 0;
        }
        if (systems.size <= 1) return;

        int gap = 4;
        int cursorA = 0;
        for (Planet system : systems) {
            int minA = Integer.MAX_VALUE, maxA = Integer.MIN_VALUE;
            for (StarMapPlanetData data : StarMapPlanets.all) {
                if (data.solarSystem() != system) continue;
                int radius = Math.max(0, data.hexSize - 1);
                minA = Math.min(minA, data.coord1 - radius);
                maxA = Math.max(maxA, data.coord1 + radius);
            }
            if (minA == Integer.MAX_VALUE) continue;

            int offsetA = cursorA - minA;
            for (StarMapPlanetData data : StarMapPlanets.all) {
                if (data.solarSystem() == system) data.offsetA = offsetA;
            }
            cursorA = maxA + offsetA + gap;
        }

        int minA = Integer.MAX_VALUE, maxA = Integer.MIN_VALUE;
        int minC = Integer.MAX_VALUE, maxC = Integer.MIN_VALUE;
        for (StarMapPlanetData data : StarMapPlanets.all) {
            int radius = Math.max(0, data.hexSize - 1);
            int a = data.coord1 + data.offsetA;
            minA = Math.min(minA, a - radius);
            maxA = Math.max(maxA, a + radius);
            minC = Math.min(minC, data.coord3 - radius);
            maxC = Math.max(maxC, data.coord3 + radius);
        }
        int shiftA = -(minA + maxA) / 2;
        int shiftC = -(minC + maxC) / 2;
        for (StarMapPlanetData data : StarMapPlanets.all) {
            data.offsetA += shiftA;
            data.offsetC = shiftC;
        }
    }

    void rebuildSystemTabs() {
        systemTabs.clearChildren();
        systemTabs.visible = systems.size > 1;
        if (!systemTabs.visible) return;

        systemTabs.top().left();
        ScrollPane pane = new ScrollPane(null, Styles.smallPane);
        systemTabs.add(pane).top().left();
        Table starsTable = new Table(Styles.black);
        pane.setWidget(starsTable);
        pane.setScrollingDisabled(true, false);

        Table planetTable = new Table();
        planetTable.margin(4f);
        starsTable.add(planetTable).left().row();

        Button all = planetTable.button(Core.bundle.get("starmap.all"), Icon.planetSmall, Styles.flatTogglet, () -> selectSystem(null))
                .width(200f).height(40f)
                .update(b -> b.setChecked(focusedSystem == null))
                .with(w -> w.marginLeft(10f)).get();
        all.getChildren().get(1).setColor(Color.white);
        all.setColor(Color.white);
        planetTable.row();

        for (Planet system : systems) {
            Button button = planetTable.button(system.localizedName,
                    Icon.icons.get(system.icon + "Small", Icon.icons.get(system.icon, Icon.commandRallySmall)),
                    Styles.flatTogglet, () -> selectSystem(system))
                    .width(200f).height(40f)
                    .update(b -> b.setChecked(focusedSystem == system))
                    .with(w -> w.marginLeft(10f)).get();
            button.getChildren().get(1).setColor(system.iconColor);
            button.setColor(system.iconColor);
            planetTable.row();
        }
        planetTable.background(Tex.pane);
    }

    void selectSystem(@Nullable Planet system) {
        focusedSystem = system;
        currentPlanet = null;
        selectedHex = null;
        if (system == null) {
            view.resetView();
        } else {
            view.focusSystem(system);
        }
        updateSelectedPlanet();
        rebuildSystemTabs();
    }

    void resetStarMapView() {
        focusedSystem = null;
        view.resetView();
        rebuildSystemTabs();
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
        Draw.flush();
        planetPreviews.each((key, buffer) -> buffer.dispose());
        planetPreviews.clear();
        failedPreviews.clear();
        failedMeshLoads.clear();
    }

    void trimPlanetPreviews(int max) {
        if (planetPreviews.size <= max) return;
        int removeCount = planetPreviews.size - max;
        Seq<PlanetPreviewKey> keys = planetPreviews.orderedKeys().copy();
        Draw.flush();
        for (int i = 0; i < removeCount; i++) {
            FrameBuffer removed = planetPreviews.remove(keys.get(i));
            if (removed != null) removed.dispose();
        }
    }

    static final float previewFallbackSunAngle = 90f;

    float previewSunAngle(Planet planet) {
        if (planet.parent == null) return 0f;

        StarMapPlanetData data = StarMapPlanets.get(planet);
        StarMapPlanetData starData = StarMapPlanets.get(planet.solarSystem);
        if (data == null || starData == null) return previewFallbackSunAngle;

        hexGrid.hexToWorld(data.hexCoord(), 0f, 0f, Tmp.v1);
        hexGrid.hexToWorld(starData.hexCoord(), 0f, 0f, Tmp.v2);
        return Mathf.angle(Tmp.v2.x - Tmp.v1.x, Tmp.v2.y - Tmp.v1.y);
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

        LogisticsLink(StarMapPlanetData from, StarMapPlanetData to, LogisticsLane lane) {
            this.from = from;
            this.to = to;
            this.lane = lane;
        }
    }

    void eachLogisticsLink(@Nullable Planet selectedPlanet, Cons<LogisticsLink> cons) {
        ObjectSet<String> seen = new ObjectSet<>();

        if (selectedPlanet != null && PlanetLogistics.hasBase(selectedPlanet)) {
            PlanetLogisticsData selectedData = PlanetLogistics.get(selectedPlanet);
            StarMapPlanetData selectedEntry = StarMapPlanets.get(selectedPlanet);
            if (selectedEntry == null) return;

            for (StarMapPlanetData otherEntry : StarMapPlanets.all) {
                Planet other = otherEntry.planet;
                if (!isStarmapPlanet(other) || other == selectedPlanet) continue;
                if (!PlanetLogistics.hasBase(other)) continue;

                PlanetLogisticsData otherData = PlanetLogistics.get(other);
                String importKey = other.name + "->" + selectedPlanet.name;

                if (otherData.anyExportsTo(selectedPlanet)) {
                    addLink(cons, seen, importKey, otherEntry, selectedEntry, otherData, selectedPlanet);
                }

                if (selectedData.anyExportsTo(other)) {
                    addLink(cons, seen, selectedPlanet.name + "->" + other.name, selectedEntry, otherEntry, selectedData, other);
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

                addLink(cons, seen, key, fromEntry, toEntry, fromData, dest);
            }
        }
    }

    void addLink(Cons<LogisticsLink> cons, ObjectSet<String> seen, String key, StarMapPlanetData from, StarMapPlanetData to, PlanetLogisticsData data, Planet dest) {
        addLink(cons, seen, key + ":payload", from, to, LogisticsLane.payload, data.anyPayloadExportsTo(dest));
        addLink(cons, seen, key + ":item", from, to, LogisticsLane.item, data.anyItemExportsTo(dest));
        addLink(cons, seen, key + ":liquid", from, to, LogisticsLane.liquid, data.anyLiquidExportsTo(dest));
    }

    void addLink(Cons<LogisticsLink> cons, ObjectSet<String> seen, String key, StarMapPlanetData from, StarMapPlanetData to, LogisticsLane lane, boolean enabled) {
        if (!enabled || seen.contains(key)) return;
        seen.add(key);
        cons.get(new LogisticsLink(from, to, lane));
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
        if (size < 1) return null;
        if (!selectingDestination && !planet.visible && !StarMapPlanets.has(planet)) return null;

        if (failedMeshLoads.contains(planet)) return null;
        try {
            ensurePlanetMesh(planet);
        } catch (Throwable e) {
            Log.err("[CosmicOut] Failed to load planet mesh for '@'.", planet.name, e);
            failedMeshLoads.add(planet);
            return null;
        }
        if (planet.mesh == null) return null;

        int bufferSize = clampPreviewBufferSize(size);
        PlanetPreviewKey key = new PlanetPreviewKey(planet, bufferSize, previewCamScale(planet));
        FrameBuffer cached = planetPreviews.get(key);
        if (cached != null) return cached;
        if (failedPreviews.contains(key)) return null;

        long frameId = Core.graphics.getFrameId();
        if (previewFrameId != frameId) {
            previewFrameId = frameId;
            previewsCreatedThisFrame = 0;
        }
        if (previewsCreatedThisFrame >= (mobile ? maxNewPreviewsPerFrameMobile : maxNewPreviewsPerFrame)) {
            return null;
        }
        previewsCreatedThisFrame++;

        if (mobile && planetPreviews.size >= maxPlanetPreviewsMobile) {
            trimPlanetPreviews(maxPlanetPreviewsMobile - 1);
        }

        FrameBuffer buffer = createPlanetPreviewBuffer(planet, key);
        if (buffer != null) {
            planetPreviews.put(key, buffer);
            return buffer;
        }

        return null;
    }

    @Nullable FrameBuffer createPlanetPreviewBuffer(Planet planet, PlanetPreviewKey key) {
        boolean scissorEnabled = Gl.isEnabled(Gl.scissorTest);
        if (scissorEnabled) Gl.disable(Gl.scissorTest);
        try {
            return createPlanetPreviewBufferInternal(planet, key);
        } finally {
            if (scissorEnabled) Gl.enable(Gl.scissorTest);
        }
    }

    @Nullable FrameBuffer createPlanetPreviewBufferInternal(Planet planet, PlanetPreviewKey key) {
        Draw.flush();

        int workSize = workingPreviewBufferSize(key.size);
        FrameBuffer buffer = new FrameBuffer(workSize, workSize);
        boolean bufferActive = false;
        boolean sourceHandedOff = false;

        try {
            buffer.begin(Color.clear);
            bufferActive = true;

            setupPlanetPreview(planet, key, workSize);
            PlanetPreviewRenderer previewRenderer = previewRenderer();
            previewRenderer.render(planetPreview, previewSunAngle(planet), buffer);

            buffer.end();
            bufferActive = false;
            Draw.flush();

            sourceHandedOff = true;
            FrameBuffer processed = PlanetPreviewPostProcess.apply(buffer, previewRenderer.bloomBuffer(), key.size);
            buffer = null;
            return processed;
        } catch (Throwable e) {
            Log.err("[CosmicOut] Failed to render planet preview for '@'.", planet.name, e);
            failedPreviews.add(key);
            if (bufferActive) buffer.end();
            if (buffer != null && !sourceHandedOff) buffer.dispose();
            return null;
        }
    }

    int workingPreviewBufferSize(int renderSize) {
        int max = previewMaxBufferSize();
        return Math.min(max, Math.max(renderSize, Math.round(renderSize * 2f)));
    }

    int previewMaxBufferSize() {
        int configured = mobile ? maxPlanetPreviewBufferSizeMobile : maxPlanetPreviewBufferSize;
        int hardware = maxTextureSize > 0 ? maxTextureSize : 2048;
        return Math.max(16, Math.min(configured, hardware));
    }

    PlanetPreviewRenderer previewRenderer() {
        if (planetPreviewRenderer == null) {
            planetPreviewRenderer = new PlanetPreviewRenderer();
        }
        return planetPreviewRenderer;
    }

    void applyPreviewCamPos() {
        Tmp.v33.set(0f, camLength, previewCamTilt);
        planetPreview.camPos.set(Tmp.v33);
    }

    static final float previewCamTilt = 0.08f;
    static final float previewFitMargin = 1.75f;
    static final float previewHexPixels = 4f;

    float previewCamScale(Planet planet) {
        StarMapPlanetData data = StarMapPlanets.get(planet);
        if (data == null || data.camScale <= 0f) return StarMapPlanetData.defaultCamScale;
        return data.camScale;
    }

    float previewDistanceFactor(Planet planet) {
        float camRadius = Math.max(0f, planet.camRadius);
        float baseRadius = planet.radius + camRadius;
        float atmosphere = planet.parent != null && planet.hasAtmosphere ? Math.max(0f, planet.atmosphereRadOut) : 0f;
        float visualRadius = planet.radius + Math.max(camRadius, atmosphere);
        float fitFactor = baseRadius > 1e-5f ? visualRadius * previewFitMargin / baseRadius : previewFitMargin;
        return Math.max(fitFactor, baseRadius > 1e-5f ? 1.01f * planet.radius / baseRadius : 0.5f);
    }

    float planetRenderHex(StarMapPlanetData data) {
        return data.renderSize > 0f ? data.renderSize : data.size;
    }

    float planetDisplaySize(StarMapPlanetData data) {
        return planetRenderHex(data) * hexGrid.size * 2f;
    }

    int planetPreviewBufferSize(StarMapPlanetData data) {
        return clampPreviewBufferSize(planetDisplaySize(data) * previewHexPixels);
    }

    int clampPreviewBufferSize(float drawPixels) {
        int max = previewMaxBufferSize();
        int min = Math.min(minPlanetPreviewBufferSize, max);
        return Math.max(min, Math.min(max, Math.round(drawPixels)));
    }

    void setupPlanetPreview(Planet planet, PlanetPreviewKey key, int viewSize) {
        planetPreview.planet = planet;
        planetPreview.viewW = viewSize;
        planetPreview.viewH = viewSize;
        planetPreview.drawUi = false;
        planetPreview.drawSkybox = false;
        planetPreview.alwaysDrawAtmosphere = true;
        planetPreview.uiAlpha = 0f;
        float cameraFactor = previewDistanceFactor(planet) * key.camScale;
        planetPreview.zoom = (cameraFactor + 1f) / 2f;
        planetPreview.renderer = null;
        planetPreview.otherCamPos = null;
        planetPreview.otherCamAlpha = 0f;
        applyPreviewCamPos();
    }

    static final class PlanetPreviewKey {
        final Planet planet;
        final int size;
        final float camScale;

        PlanetPreviewKey(Planet planet, int size, float camScale) {
            this.planet = planet;
            this.size = size;
            this.camScale = camScale;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof PlanetPreviewKey other
                    && other.planet == planet
                    && other.size == size
                    && Float.compare(other.camScale, camScale) == 0;
        }

        @Override
        public int hashCode() {
            return (planet.hashCode() * 31 + size * 17) * 31 + Float.floatToIntBits(camScale);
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
        public boolean autoFitPending = true;
        public @Nullable HexCoord hoverHex;

        {
            rebuildAll();
        }

        public void resetView() {
            panX = 0f;
            panY = 0f;
            lastZoom = -1;
            moved = false;
            setScale(initialScale);
            setOrigin(Align.center);
            setTransform(true);
            autoFitPending = true;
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
            autoFitPending = false;
            panX = -hexGrid.axis0WorldStep() * hex.a;
            panY = -hexGrid.axis120WorldStep() * (hex.c + hex.a * 0.5f);
        }

        void fitToContent() {
            fitBounds(null);
        }

        void focusSystem(Planet system) {
            autoFitPending = false;
            fitBounds(system);
        }

        void fitBounds(@Nullable Planet system) {
            float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
            float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
            boolean any = false;

            for(StarMapPlanetData data : StarMapPlanets.all){
                if(system != null && data.solarSystem() != system) continue;
                hexGrid.hexToWorld(data.hexCoord(), 0f, 0f, Tmp.v1);
                float half = Math.max(hexGrid.size * 0.45f, planetDisplaySize(data) * 0.5f);
                minX = Math.min(minX, Tmp.v1.x - half);
                maxX = Math.max(maxX, Tmp.v1.x + half);
                minY = Math.min(minY, Tmp.v1.y - half);
                maxY = Math.max(maxY, Tmp.v1.y + half);
                any = true;
            }

            if(!any){
                panX = 0f;
                panY = 0f;
                return;
            }

            float padSide = Math.max(Scl.scl(24f), width * 0.05f);
            float padTop = Math.max(Scl.scl(70f), height * 0.11f);
            float padBottom = Math.max(Scl.scl(70f), height * 0.11f);
            float availW = Math.max(1f, width - padSide * 2f);
            float availH = Math.max(1f, height - padTop - padBottom);
            float contentW = Math.max(1f, maxX - minX);
            float contentH = Math.max(1f, maxY - minY);
            float fit = Math.min(availW / contentW, availH / contentH);
            float fitScale = Mathf.clamp(fit, minViewScale, maxViewScale);

            setScale(fitScale);
            setOrigin(Align.center);
            setTransform(true);
            panX = -(minX + maxX) * 0.5f;
            panY = (padBottom - padTop) / (2f * fitScale) - (minY + maxY) * 0.5f;
            lastZoom = -1;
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
            if(autoFitPending && width > 1f && height > 1f){
                fitToContent();
                autoFitPending = false;
            }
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
                hexGrid.hexToWorld(link.from.hexCoord(), offsetX, offsetY, Tmp.v1);
                hexGrid.hexToWorld(link.to.hexCoord(), offsetX, offsetY, Tmp.v2);

                boolean highlight = selectedPlanet != null && (selectedPlanet == link.from.planet || selectedPlanet == link.to.planet);
                float alpha = parentAlpha * (highlight ? 0.8f : 0.4f);
                float stroke = hexGrid.lineWidth * (highlight ? 1.5f : 1f);

                if (!highlight && selectedPlanet == null) {
                    Tmp.c2.set(link.lane.color).lerp(Pal.gray, 0.5f);
                    Tmp.c3.set(Pal.gray).a(0.5f);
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

                hexGrid.hexToWorld(childData.hexCoord(), offsetX, offsetY, Tmp.v1);
                hexGrid.hexToWorld(parentData.hexCoord(), offsetX, offsetY, Tmp.v2);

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
                hexGrid.hexToWorld(fromData.hexCoord(), offsetX, offsetY, Tmp.v1);

                for(StarMapPlanetData linkData : fromData.links){
                    hexGrid.hexToWorld(linkData.hexCoord(), offsetX, offsetY, Tmp.v2);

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

        @Nullable TextureRegion planetSprite(StarMapPlanetData data){
            if (data.sprite == null || data.sprite.isEmpty()) return null;
            TextureRegion region = Core.atlas.find(data.sprite);
            return region.found() ? region : null;
        }

        void drawPlanet(StarMapPlanetData data, float offsetX, float offsetY){
            Planet planet = data.planet;
            hexGrid.hexToWorld(data.hexCoord(), offsetX, offsetY, Tmp.v1);
            float px = Tmp.v1.x, py = Tmp.v1.y;
            float drawSize = planetDisplaySize(data);
            float drawAlpha = parentAlpha * (selectingDestination && planet == selectFromPlanet() ? 0.55f : 1f);

            Draw.z(1f);
            TextureRegion sprite = planetSprite(data);
            if (sprite != null) {
                Draw.color(Color.white, drawAlpha);
                float srcW = sprite.width * sprite.scl();
                float srcH = sprite.height * sprite.scl();
                float scale = drawSize / Math.max(srcW, srcH);
                float rw = srcW * scale;
                float rh = srcH * scale;
                Draw.rect(sprite, px, py, rw, rh);
            } else {
                int texSize = planetPreviewBufferSize(data);
                FrameBuffer preview = getPlanetPreviewBuffer(planet, texSize);
                if (preview != null) {
                    Draw.color(Color.white, drawAlpha);
                    Draw.rect(Draw.wrap(preview.getTexture()), px, py, drawSize, -drawSize);
                } else {
                    drawPlanetFallback(px, py, drawSize * 0.72f, planet, drawAlpha);
                }
            }

            drawPreviewDebugBorder(px, py, drawSize, drawAlpha);
            Draw.reset();
        }

        @Nullable Planet selectFromPlanet() {
            return selectFrom == null ? null : selectFrom.planet;
        }
    }
}

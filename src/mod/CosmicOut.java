package mod;

import arc.Events;
import mindustry.game.EventType;
import mindustry.mod.*;
import mod.sector.PlanetLogistics;
import mod.sector.SectorLogistics;
import mod.starmap.StarMapScanner;

public class CosmicOut extends Mod{

    public CosmicOut(){
        Events.on(EventType.ModContentLoadEvent.class, e -> StarMapScanner.loadAll());
    }

    @Override
    public void init() {
        PlanetLogistics.init();
        SectorLogistics.init();
        ModUI.init();
    }

    @Override
    public void loadContent() {
        ClassMapRegister.load();
    }
}

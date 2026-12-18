package mod;

import mindustry.mod.ClassMap;
import mod.type.cargopad.*;
import mod.type.sectorpad.*;

public class ClassMapRegister {
    public static void load() {
        ClassMap.classes.put("PlanetaryItemLaunchPad", PlanetaryItemLaunchPad.class);
        ClassMap.classes.put("PlanetaryItemLandingPad", PlanetaryItemLandingPad.class);
        ClassMap.classes.put("PlanetaryLiquidLaunchPad", PlanetaryLiquidLaunchPad.class);
        ClassMap.classes.put("PlanetaryLiquidLandingPad", PlanetaryLiquidLandingPad.class);
        ClassMap.classes.put("PlanetaryPayloadLaunchPad", PlanetaryPayloadLaunchPad.class);
        ClassMap.classes.put("PlanetaryPayloadLandingPad", PlanetaryPayloadLandingPad.class);

        ClassMap.classes.put("SectorItemLaunchPad", SectorItemLaunchPad.class);
        ClassMap.classes.put("SectorItemLandingPad", SectorItemLandingPad.class);
        ClassMap.classes.put("SectorLiquidLaunchPad", SectorLiquidLaunchPad.class);
        ClassMap.classes.put("SectorLiquidLandingPad", SectorLiquidLandingPad.class);
        ClassMap.classes.put("SectorPayloadLaunchPad", SectorPayloadLaunchPad.class);
        ClassMap.classes.put("SectorPayloadLandingPad", SectorPayloadLandingPad.class);
    }
}

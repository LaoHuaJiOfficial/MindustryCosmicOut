package mod.type.cargopad;

import mod.sector.PlanetLogistics;
import mod.sector.PlanetLogisticsData;
import mod.type.pad.ModLandingPad;

import static mindustry.Vars.*;

public class CargoLandingPad extends ModLandingPad {
    public CargoLandingPad(String name) {
        super(name);
    }

    public class CargoLandingPadBuild extends ModLandingPadBuild {
        protected PlanetLogisticsData logistics() {
            return PlanetLogistics.get(state.getPlanet());
        }
    }
}

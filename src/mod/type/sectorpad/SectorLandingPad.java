package mod.type.sectorpad;

import mindustry.type.Sector;
import mod.sector.SectorLogistics;
import mod.sector.SectorLogisticsData;
import mod.type.pad.ModLandingPad;
import mod.ui.PadDisplayUI;

import static mindustry.Vars.*;

public class SectorLandingPad extends ModLandingPad {
    public SectorLandingPad(String name) {
        super(name);
    }

    public class SectorLandingPadBuild extends ModLandingPadBuild {
        protected SectorLogisticsData logistics() {
            return SectorLogistics.get(state.getSector());
        }

        @Override
        protected String buildImportDisplayLabel() {
            if (config == null) return null;
            PadDisplayUI.ImportSources sources = PadDisplayUI.sectorItemSources(state.getSector(), config);
            return PadDisplayUI.formatImportWithSectors(config, sources.sectors, sources.perSecond, state.getPlanet());
        }
    }
}

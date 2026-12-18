package mod.type.sectorpad;

import arc.scene.ui.layout.Table;
import mindustry.ctype.UnlockableContent;
import mindustry.type.Sector;
import mod.sector.SectorLogistics;
import mod.type.pad.PayloadLaunchPadBase;
import mod.ui.util.SectorPadDestination;

import static mindustry.Vars.*;

public class SectorPayloadLaunchPad extends PayloadLaunchPadBase {
    public SectorPayloadLaunchPad(String name) {
        super(name);
        rotate = true;
    }

    @Override
    protected void exportPayload(UnlockableContent config, int count) {
        SectorLogistics.handlePayloadExport(state.getSector(), config, count);

        Sector dest = state.isCampaign() && state.rules.sector != null ? state.rules.sector.info.destination : null;
        if (dest != null && dest != state.getSector()) {
            SectorLogistics.refreshImportRates(dest.planet, dest);
        }
    }

    public class SectorPayloadLaunchPadBuild extends PayloadLaunchPadBase.PayloadLaunchPadBuild {
        @Override
        protected void buildDestinationConfig(Table table) {
            SectorPadDestination.addConfigButton(table, this::deselect);
        }

        @Override
        protected Object logisticsDestination() {
            return state.isCampaign() && state.rules.sector != null ? state.rules.sector.info.destination : null;
        }
    }
}

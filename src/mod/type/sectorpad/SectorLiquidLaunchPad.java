package mod.type.sectorpad;

import arc.scene.ui.layout.Table;
import mindustry.type.Liquid;
import mindustry.type.Sector;
import mod.sector.SectorLogistics;
import mod.type.pad.LiquidLaunchPadBase;
import mod.ui.util.SectorPadDestination;

import static mindustry.Vars.*;

public class SectorLiquidLaunchPad extends LiquidLaunchPadBase {
    public SectorLiquidLaunchPad(String name) {
        super(name);
    }

    @Override
    protected void exportLiquid(Liquid liquid, float volume) {
        SectorLogistics.handleLiquidExport(state.getSector(), liquid, volume);

        Sector dest = state.isCampaign() && state.rules.sector != null ? state.rules.sector.info.destination : null;
        if (dest != null && dest != state.getSector()) {
            SectorLogistics.refreshImportRates(dest.planet, dest);
        }
    }

    public class SectorLiquidLaunchPadBuild extends LiquidLaunchPadBase.LiquidLaunchPadBuild {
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

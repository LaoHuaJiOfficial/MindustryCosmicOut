package mod.type;

import mindustry.world.meta.Stat;
import mindustry.world.meta.StatCat;

public final class ModStats {
    public static final Stat
            maxPath = new Stat("maxpath", StatCat.items),
            launchVolume = new Stat("launchvolume", StatCat.liquids),
            landingVolume = new Stat("landingvolume", StatCat.liquids),
            payloadLaunchCount = new Stat("payloadlaunchcount", StatCat.items);

    private ModStats() {}
}

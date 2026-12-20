package cz.kloron.addons.compat;

import cz.kloron.addons.slayer.HelmetPanel;
import net.minecraft.client.Minecraft;

/** REI gets input where the tracker has no foreground controls. */
public final class TrackerReiPriority {
    private static boolean drawnBeforeRei;
    private TrackerReiPriority() {}

    public static boolean reiHasItem() {
        return HelmetPanel.INSTANCE.getReiLoaded() && ReiTrackerWidgets.hasItem();
    }

    public static void markDrawn() {
        drawnBeforeRei = true;
    }

    /** Consume at the end of each inventory render. If REI did not draw, use the original render hook. */
    public static boolean allowLateTracker() {
        boolean allow = !drawnBeforeRei;
        drawnBeforeRei = false;
        return allow;
    }
}

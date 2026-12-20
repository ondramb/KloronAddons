package cz.kloron.addons.compat;

import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.overlay.ScreenOverlay;

/** Optional REI types are kept separate so the mod also works without REI. */
final class ReiTrackerWidgets {
    static boolean hasItem() {
        REIRuntime rei = REIRuntime.getInstance();
        if (!rei.isOverlayVisible()) return false;
        ScreenOverlay overlay = rei.getOverlay().orElse(null);
        if (overlay == null) return false;
        var entries = overlay.getEntryList();
        if (entries != null && !entries.getFocusedStack().isEmpty()) return true;
        var favorites = overlay.getFavoritesList().orElse(null);
        return favorites != null && !favorites.getFocusedStack().isEmpty();
    }
}

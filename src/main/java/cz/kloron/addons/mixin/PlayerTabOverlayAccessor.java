package cz.kloron.addons.mixin;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** The tab list's entries in the order it draws them (Hypixel's widgets rely on that order). */
@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccessor {
    @Invoker("getPlayerInfos")
    List<PlayerInfo> kloron$playerInfos();

    /** The text under the tab list (Hypixel's "Active Effects"). */
    @Accessor("footer")
    net.minecraft.network.chat.Component kloron$footer();
}

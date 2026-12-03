package org.bitwisemadness.dragonminezftb.events;

import com.dragonminez.client.gui.character.PartyStatsCache;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;

/**
 * Client-only bridge wiring (issue #10 defect 3): DMZ clears its party
 * HUD cache, notification HUD and world-boss state from
 * {@code ClientPlayerNetworkEvent.LoggingOut}, but never
 * {@link PartyStatsCache} - a bytecode scan of the DMZ jar shows its
 * {@code clear()} has zero callers - so the static stats map leaks across
 * disconnects, server switches and world switches, rendering the previous
 * session's rows on the next one (and between a screen's init and the
 * first stats reply). This listener clears it from the same event DMZ
 * uses for its own caches.
 *
 * <p>The {@link Dist#CLIENT} subscriber annotation keeps the class off
 * the dedicated server's bus; the reference to DMZ's client class inside
 * the handler is never resolved there.</p>
 */
@Mod.EventBusSubscriber(modid = DragonMineZFtb.MOD_ID, value = Dist.CLIENT)
public final class ClientPartyEvents {

    private ClientPartyEvents() {
    }

    /** Drops the cross-session stats rows at the same moment DMZ drops its HUD cache. */
    @SubscribeEvent
    public static void onClientDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        PartyStatsCache.clear();
    }
}

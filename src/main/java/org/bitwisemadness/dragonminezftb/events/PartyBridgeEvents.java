package org.bitwisemadness.dragonminezftb.events;

import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;
import org.bitwisemadness.dragonminezftb.party.PartyBridge;

/**
 * Server lifecycle wiring for the FTB Teams party bridge (issue #2).
 *
 * <p>The one-shot native import runs at {@link EventPriority#HIGHEST}
 * so migrated parties exist before any other mod's (and DMZ's own)
 * {@code ServerStarted} listeners reconcile parties - a listener running
 * first would see an empty FTB world and could normalize real parties
 * away.</p>
 */
@Mod.EventBusSubscriber(modid = DragonMineZFtb.MOD_ID)
public final class PartyBridgeEvents {

    private PartyBridgeEvents() {
    }

    /** Imports native DMZ parties into FTB Teams, once, before anyone reconciles. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerStarted(ServerStartedEvent event) {
        PartyBridge.migrate(event.getServer());
    }
}

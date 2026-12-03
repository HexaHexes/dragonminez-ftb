package org.bitwisemadness.dragonminezftb.events;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;
import org.bitwisemadness.dragonminezftb.party.PartyBridge;

/**
 * Server lifecycle and player wiring for the FTB Teams party bridge
 * (issues #2 and #11).
 *
 * <p>The one-shot native import runs at {@link EventPriority#HIGHEST}
 * so migrated parties exist before any other mod's (and DMZ's own)
 * {@code ServerStarted} listeners reconcile parties - a listener running
 * first would see an empty FTB world and could normalize real parties
 * away.</p>
 *
 * <p>The login repair runs at {@link EventPriority#LOWEST} so FTB's own
 * login handler has already created the logging-in player's personal
 * team and DMZ's reconcile has already run before effective-team links
 * are re-pointed at their party (issue #11).</p>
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

    /**
     * Repairs effective-team links for the logging-in player's party
     * (issue #11): members added while offline or by the native import
     * never run FTB's join, so their canonical membership link can sit
     * on the personal team until this runs. Idempotent - members already
     * linked by {@code PartyTeam.join} are left untouched.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PartyBridge.repairEffectiveTeamLinks(player);
        }
    }
}

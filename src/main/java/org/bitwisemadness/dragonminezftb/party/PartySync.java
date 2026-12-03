package org.bitwisemadness.dragonminezftb.party;

import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.ProgressionSyncS2C;
import com.dragonminez.common.quest.PlayerQuestData;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsProvider;
import dev.ftb.mods.ftbteams.api.event.PlayerLeftPartyTeamEvent;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The FTB -> DMZ half of the party bridge (issue #10 defect 1): any party
 * change made outside DMZ's own packet handlers - the FTB Teams GUI,
 * {@code /ftbteams}, another mod, or a write this bridge performs through
 * the facade - used to stop at FTB Teams, leaving the client capability
 * the party screen renders its member list from stale until DMZ happened
 * to run its own sync.
 *
 * <p>The listeners mirror DMZ's own {@code syncPartyToOnlineMembers}
 * route call-for-call (verified against {@code javap -c} of the pinned
 * {@code dragonminez} jar): {@link PlayerQuestData#setPartyState} with the
 * party's id, leader, owner, members and PvP flag for every online
 * member, then {@link ProgressionSyncS2C} over DMZ's {@link NetworkHandler}
 * - the same packet and channel DMZ's own syncs use, so the client
 * handler path is identical. Building the loop from DMZ's public API
 * (rather than reflecting into the private route) keeps the coupling
 * compile-time checked.</p>
 *
 * <p>FTB fires these from {@code AbstractTeam.onPlayerChangeTeam} after
 * the rank mutation, so listeners observe the final membership.
 * DMZ-initiated writes fire them too; the extra full-state push is
 * idempotent, and nothing here writes back into FTB Teams, so no event
 * can loop.</p>
 */
public final class PartySync {

    private PartySync() {
    }

    /** Registers the FTB team-change listeners once, at mod init. */
    public static void register() {
        TeamEvent.PLAYER_JOINED_PARTY.register(PartySync::partyChanged);
        TeamEvent.PLAYER_LEFT_PARTY.register(PartySync::partyChanged);
        TeamEvent.OWNERSHIP_TRANSFERRED.register(PartySync::partyChanged);
    }

    /**
     * Pushes the party's state to every online member, and - on a leave -
     * clears the leaver's own state: their screen reads their capability
     * for the member list while the stats list falls back to solo, so an
     * uncleared leaver would render the two sources disagreeing (issue #10
     * defect 2). A disbanded team skips the push (there is no live state
     * to send) but still clears the leaver.
     */
    private static void partyChanged(TeamEvent event) {
        if (!(event.getTeam() instanceof PartyTeam party)) {
            return;
        }
        boolean deleted = event instanceof PlayerLeftPartyTeamEvent left && left.getTeamDeleted();
        if (!deleted) {
            pushPartyState(party);
        }
        if (event instanceof PlayerLeftPartyTeamEvent left && left.getPlayer() != null) {
            clearLeaverState(left.getPlayer());
        }
    }

    /** The bridge-side twin of DMZ's {@code syncPartyToOnlineMembers}. */
    private static void pushPartyState(PartyTeam party) {
        TeamManagerImpl manager = PartyBridge.teams();
        if (manager == null) {
            return;
        }
        MinecraftServer server = manager.getServer();
        PartyInstanceView view = new PartyInstanceView(party);
        List<UUID> members = new ArrayList<>(view.getMembers());
        for (UUID memberId : members) {
            ServerPlayer online = server.getPlayerList().getPlayer(memberId);
            if (online == null) {
                continue;
            }
            StatsProvider.get(StatsCapability.INSTANCE, online).ifPresent(stats -> {
                stats.getPlayerQuestData().setPartyState(view.getPartyId(), view.getLeaderId(),
                        view.getOwnerId(), members, view.isPvpEnabled());
                NetworkHandler.sendToPlayer(new ProgressionSyncS2C(online), online);
            });
        }
    }

    /** The route DMZ's own no-party reconcile path takes for one player. */
    private static void clearLeaverState(ServerPlayer leaver) {
        StatsProvider.get(StatsCapability.INSTANCE, leaver).ifPresent(stats -> {
            PlayerQuestData questData = stats.getPlayerQuestData();
            questData.clearPartyState();
            NetworkHandler.sendToPlayer(new ProgressionSyncS2C(leaver), leaver);
        });
    }
}

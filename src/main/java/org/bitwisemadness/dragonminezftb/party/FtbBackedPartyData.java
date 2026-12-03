package org.bitwisemadness.dragonminezftb.party;

import com.dragonminez.server.world.data.PartySavedData;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

/**
 * The {@link PartySavedData} the mixin returns from {@code get(server)}
 * while the bridge is on: a stateless facade whose eight instance
 * methods resolve and mutate FTB Teams instead of the native
 * {@code parties}/{@code playerPartyMap} fields it inherits.
 *
 * <p>The inherited maps stay empty for a facade instance - safe because
 * every public instance method is overridden here, and DMZ's own
 * same-file direct field access only ever runs on native instances the
 * original {@code get} body loaded (issue #2 verification item #1:
 * no DMZ call site mutates {@code PartyInstance.getMembers()} in
 * place, so the views can serve snapshots).</p>
 */
public final class FtbBackedPartyData extends PartySavedData {

    private final MinecraftServer server;

    FtbBackedPartyData(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public PartyInstance getPartyOf(UUID playerId) {
        PartyTeam party = PartyBridge.partyOf(playerId);
        return party == null ? null : new PartyInstanceView(party);
    }

    @Override
    public PartyInstance getParty(UUID partyId) {
        if (partyId == null || TeamManagerImpl.INSTANCE == null) {
            return null;
        }
        Team team = TeamManagerImpl.INSTANCE.getTeamByID(partyId).orElse(null);
        return team != null && team.isPartyTeam() ? new PartyInstanceView((PartyTeam) team) : null;
    }

    @Override
    public Collection<PartyInstance> getParties() {
        TeamManagerImpl manager = TeamManagerImpl.INSTANCE;
        if (manager == null) {
            // Post-stop degradation (issue #11): FTB nulls its instance in
            // the server-stopped handler; read "no parties" instead of NPE.
            return Collections.emptyList();
        }
        List<PartyInstance> views = new ArrayList<>();
        for (Team team : manager.getTeamMap().values()) {
            if (team.isPartyTeam()) {
                views.add(new PartyInstanceView((PartyTeam) team));
            }
        }
        return Collections.unmodifiableCollection(views);
    }

    @Override
    public PartyInstance createParty(UUID ownerId) {
        // Native createParty evicts the creator from any party first.
        removePlayer(ownerId);
        PartyTeam team = PartyBridge.createPartyTeam(server, ownerId);
        return team == null ? null : new PartyInstanceView(team);
    }

    @Override
    public void addPlayerToParty(UUID partyId, UUID playerId) {
        PartyBridge.joinParty(server, partyId, playerId);
    }

    @Override
    public void removePlayer(UUID playerId) {
        PartyBridge.leaveParty(server, playerId);
    }

    @Override
    public void removeParty(UUID partyId) {
        PartyBridge.disbandParty(server, partyId);
    }

    /**
     * FTB persists itself; the facade is never registered with vanilla's
     * storage, so saving it would only write noise. Overridden anyway
     * (belt and braces) so no path can serialize the empty inherited
     * maps.
     */
    @Override
    public CompoundTag save(CompoundTag tag) {
        return tag;
    }
}

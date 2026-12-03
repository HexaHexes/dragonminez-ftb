package org.bitwisemadness.dragonminezftb.party;

import com.dragonminez.server.world.data.PartySavedData;
import dev.ftb.mods.ftbchunks.api.FTBChunksProperties;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A DMZ {@link PartySavedData.PartyInstance} served live from an FTB
 * team: every read resolves from the team at call time, every setter
 * writes through to it.
 *
 * <p>{@code leaderId} and {@code ownerId} both map onto FTB's single
 * ownership knob (the design's accepted convergence): reads answer from
 * {@link Team#getOwner()}, {@link #setLeaderId} and {@link #setOwnerId}
 * both move FTB ownership. The party PvP flag round-trips through FTB
 * Chunks' {@code ALLOW_PVP} ("Allow PvP Combat") - the maintainer's
 * ruling (issue #17): one flag, one place, in the FTB Chunks section of
 * the team settings.</p>
 *
 * <p>Snapshots ({@link #getMembers()}) are safe because no DMZ call
 * site mutates the returned list in place (verified across the whole
 * DMZ jar - issue #2 verification item #1).</p>
 */
public final class PartyInstanceView extends PartySavedData.PartyInstance {

    private final PartyTeam team;

    PartyInstanceView(PartyTeam team) {
        super(team.getId(), team.getOwner(), team.getOwner(),
                new ArrayList<>(team.getMembers()), isPvpOf(team));
        this.team = team;
    }

    private static boolean isPvpOf(Team team) {
        return Boolean.TRUE.equals(team.getProperty(FTBChunksProperties.ALLOW_PVP));
    }

    @Override
    public UUID getPartyId() {
        return team.getId();
    }

    @Override
    public UUID getOwnerId() {
        return team.getOwner();
    }

    @Override
    public UUID getLeaderId() {
        return team.getOwner();
    }

    @Override
    public List<UUID> getMembers() {
        return new ArrayList<>(team.getMembers());
    }

    @Override
    public boolean isMember(UUID playerId) {
        return playerId != null && team.getMembers().contains(playerId);
    }

    @Override
    public boolean isPvpEnabled() {
        return Boolean.TRUE.equals(team.getProperty(FTBChunksProperties.ALLOW_PVP));
    }

    @Override
    public void setOwnerId(UUID ownerId) {
        PartyBridge.transferOwner(team, ownerId);
    }

    @Override
    public void setLeaderId(UUID leaderId) {
        PartyBridge.transferOwner(team, leaderId);
    }

    @Override
    public void setPvpEnabled(boolean pvpEnabled) {
        team.setProperty(FTBChunksProperties.ALLOW_PVP, pvpEnabled);
        team.markDirty();
    }

    @Override
    public String toString() {
        return "PartyInstanceView[" + team.getId() + "]";
    }
}

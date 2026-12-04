package org.bitwisemadness.dragonminezftb.party;

import com.dragonminez.server.world.data.PartySavedData;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ftb.mods.ftbchunks.api.FTBChunksProperties;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.TeamRank;
import dev.ftb.mods.ftbteams.api.event.TeamCreatedEvent;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import dev.ftb.mods.ftbteams.api.property.TeamProperties;
import dev.ftb.mods.ftbteams.data.AbstractTeamBase;
import dev.ftb.mods.ftbteams.data.FTBTUtils;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import dev.ftb.mods.ftbteams.data.PlayerTeam;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;
import org.bitwisemadness.dragonminezftb.config.PartyBridgeConfig;

/**
 * The FTB Teams side of the party bridge (issue #2): every mutation DMZ's
 * eight storage methods used to make on its native maps is expressed here
 * as an FTB Teams operation on {@link PartyTeam}s.
 *
 * <p>All write-through paths mirror DMZ's native {@code PartySavedData}
 * semantics call-for-call (verified against {@code javap -c} of the
 * pinned {@code dragonminez-2.2.1} jar): create leaves any current party
 * first, join evicts the player's previous party, owner departure hands
 * ownership to the first remaining member, an emptied party is disbanded.
 * Membership for <em>online</em> players goes through
 * {@link PartyTeam#join}, which - beyond the rank map - links the
 * player's personal team's effective team (FTB's own validation lives in
 * the command layer, not in {@code join}, so DMZ's validations are not
 * re-applied); offline members use the raw rank map plus an explicit
 * sync, because they have no personal team to link.</p>
 *
 * <p>Everything that needs a {@link CommandSourceStack} uses a synthetic
 * system source (permission level 4): FTB's mutations validate membership
 * and ownership against the <em>target</em>, never against the caller, so
 * no player impersonation is needed.</p>
 */
public final class PartyBridge {

    /** DMZ's {@code PartySavedData.FILE_NAME}: the native file's key. */
    static final String NATIVE_FILE_NAME = "dragonminez_parties";

    /**
     * The player whose {@code PlayerLoggedInEvent} dispatch is in flight,
     * or {@code null}. FTB is the authority for team membership (bridge
     * ruling): a DMZ-side flow that runs during a player's own login - the
     * character-slot mod resets party state there by calling
     * {@code PartyManager.leaveParty} - must never evict that player from
     * the FTB team. Removals for <em>other</em> players during the window
     * (kicks, disbands) are unaffected.
     */
    public static volatile UUID loginWindowPlayer;

    private PartyBridge() {
    }

    /**
     * The storage facade the mixin hands to {@code PartySavedData.get}.
     * The facade holds no party state of its own - every read resolves
     * live from FTB Teams - so a fresh instance per call is as correct
     * as a cached one, and DMZ never compares storage instances for
     * identity (verified: it only keeps method-local references).
     */
    public static FtbBackedPartyData facadeFor(MinecraftServer server) {
        return new FtbBackedPartyData(server);
    }

    static TeamManagerImpl teams() {
        return TeamManagerImpl.INSTANCE;
    }

    /** A permission-level-4 system source for FTB mutations. */
    static CommandSourceStack systemSource(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, overworld, 4,
                "dragonminez_ftb", Component.literal("DragonMine Z: FTB bridge"), server, null);
    }

    /**
     * The team a player currently belongs to: FTB's effective team (their
     * personal team's link, or the party it points at) when it is a
     * party, otherwise a membership scan. The scan exists for members
     * FTB has never seen log in (migrated offline players): their
     * personal team does not exist yet, so the effective-team fast path
     * cannot see them, while DMZ's native {@code playerPartyMap} could.
     */
    static PartyTeam partyOf(UUID playerId) {
        if (playerId == null) {
            return null;
        }
        TeamManagerImpl manager = teams();
        if (manager == null) {
            // Post-stop degradation (issue #11): FTB nulls its instance in
            // the server-stopped handler, so DMZ calls that arrive after
            // that must read "no party" instead of NPE-ing.
            return null;
        }
        Team effective = manager.getTeamForPlayerID(playerId).orElse(null);
        if (effective != null && effective.isPartyTeam()) {
            return (PartyTeam) effective;
        }
        for (Team team : manager.getTeamMap().values()) {
            if (team.isPartyTeam() && team.getMembers().contains(playerId)) {
                return (PartyTeam) team;
            }
        }
        return null;
    }

    /**
     * Creates the FTB party DMZ's {@code createParty(ownerId)} asks for.
     * Replicates FTB's own {@code createPartyTeamInternal} step by step
     * (random id, map entry, display name, colour, owner, creation
     * event, immediate save) through public APIs, because the original
     * writes the package-private {@code owner} field directly and its
     * public overload demands an already-personal-teamed, permissioned
     * player - neither holds for DMZ's callers.
     */
    static PartyTeam createPartyTeam(MinecraftServer server, UUID ownerId) {
        TeamManagerImpl manager = teams();
        if (manager == null) {
            DragonMineZFtb.LOGGER.warn("Cannot create party {}: FTB Teams is not loaded", ownerId);
            return null;
        }
        PartyTeam team = new PartyTeam(manager, UUID.randomUUID());
        manager.getTeamMap().put(team.getId(), team);
        ServerPlayer online = server.getPlayerList().getPlayer(ownerId);
        team.setProperty(TeamProperties.DISPLAY_NAME,
                FTBTUtils.getDefaultPartyName(server, ownerId, online));
        team.setProperty(TeamProperties.COLOR, FTBTUtils.randomColor());
        team.addMember(ownerId, TeamRank.MEMBER);
        transferOwner(team, ownerId);
        if (online != null) {
            TeamEvent.CREATED.invoker().accept(new TeamCreatedEvent(team, online, ownerId));
        }
        team.markDirty();
        manager.markDirty();
        manager.saveNow();
        return team;
    }

    /**
     * Moves FTB ownership; DMZ's setters are void, so failures log instead
     * of throwing. The first transfer on a freshly built team moves from
     * FTB's placeholder owner ({@code Util.NIL_UUID}): FTB's own creation
     * path writes the owner field directly and never transfers, so the
     * demotion of the old owner here would otherwise leave a phantom
     * {@code NIL_UUID -> OFFICER} rank - a fake member (OFFICER is at
     * least MEMBER), which FTB Chunks then trips over.
     */
    static void transferOwner(PartyTeam team, UUID newOwner) {
        if (newOwner == null || newOwner.equals(team.getOwner())) {
            return;
        }
        UUID previous = team.getOwner();
        if (previous != null && !previous.equals(net.minecraft.Util.NIL_UUID)
                && teams().getServer().getPlayerList().getPlayer(previous) == null) {
            // An absent owner keeps FTB ownership (issue #11 defect 2): DMZ's
            // presence-driven login refresh would demote them every cycle, and
            // the logout event still sees the leaver in the list for re-homes.
            return;
        }
        String name = teams().getPlayerName(newOwner).getString();
        try {
            team.transferOwnership(systemSource(teams().getServer()), new GameProfile(newOwner, name));
            if (previous != null && previous.equals(net.minecraft.Util.NIL_UUID)) {
                ((AbstractTeamBase) team).removeMember(net.minecraft.Util.NIL_UUID);
            }
        } catch (CommandSyntaxException | RuntimeException failure) {
            DragonMineZFtb.LOGGER.warn("Could not transfer ownership of FTB team {} to {}",
                    team.getId(), newOwner, failure);
        }
    }

    /** Mirrors native {@code removePlayer}: leave, re-home an owner, disband the emptied party. */
    static void leaveParty(MinecraftServer server, UUID playerId) {
        PartyTeam party = partyOf(playerId);
        if (party == null) {
            return;
        }
        List<UUID> remaining = new ArrayList<>(party.getMembers());
        remaining.remove(playerId);
        if (playerId.equals(party.getOwner()) && !remaining.isEmpty()) {
            transferOwner(party, remaining.get(0));
        }
        if (teams().getPersonalTeamForPlayerID(playerId) == null) {
            // Never logged in: FTB's leave dereferences the personal team
            // unguarded (NPE); raw rank removal is the same end state with
            // no link to reset and nobody online to notify.
            ((AbstractTeamBase) party).removeMember(playerId);
            party.markDirty();
            teams().markDirty();
            if (party.getMembers().isEmpty()) {
                disbandNow(party);
            }
            return;
        }
        try {
            party.leave(playerId);
        } catch (CommandSyntaxException | RuntimeException failure) {
            DragonMineZFtb.LOGGER.warn("FTB leave failed for {} in party {}; falling back to raw removal",
                    playerId, party.getId(), failure);
            resetEffectiveLink(party, playerId);
            ((AbstractTeamBase) party).removeMember(playerId);
            party.markDirty();
            teams().markDirty();
            if (party.getMembers().isEmpty()) {
                disbandNow(party);
            }
        }
    }

    /**
     * Mirrors native {@code removeParty}. FTB's own {@code forceDisband}
     * cannot be used here: its {@code kick} step validates the
     * <em>caller's</em> party against the command source, and this mod
     * disbands from a synthetic system source that is in no party ("You
     * haven't created or joined a party!"). The equivalent flow is
     * therefore performed member by member: link reset plus raw removal
     * for everyone but the owner, then FTB's own {@code leave} for the
     * last member - which empties the party and runs FTB's disband tail
     * (invalidate, {@code DELETED} event for claim cleanup, map removal,
     * persist) exactly as shipped.
     */
    static void disbandParty(MinecraftServer server, UUID partyId) {
        if (partyId == null) {
            return;
        }
        TeamManagerImpl manager = teams();
        if (manager == null) {
            return;
        }
        Team team = manager.getTeamByID(partyId).orElse(null);
        if (team == null || !team.isPartyTeam()) {
            return;
        }
        PartyTeam party = (PartyTeam) team;
        for (UUID member : new ArrayList<>(party.getMembers())) {
            if (member.equals(party.getOwner())) {
                continue;
            }
            resetEffectiveLink(party, member);
            ((AbstractTeamBase) party).removeMember(member);
        }
        if (party.getMembers().contains(party.getOwner())) {
            if (teams().getPersonalTeamForPlayerID(party.getOwner()) == null) {
                // Never-logged-in owner: FTB's leave would NPE on the
                // missing personal team; the raw removal plus disband is
                // the same end state.
                ((AbstractTeamBase) party).removeMember(party.getOwner());
                disbandNow(party);
            } else {
                try {
                    party.leave(party.getOwner());
                } catch (CommandSyntaxException | RuntimeException failure) {
                    DragonMineZFtb.LOGGER.warn("FTB leave failed while disbanding party {}; "
                            + "falling back to raw removal", partyId, failure);
                    resetEffectiveLink(party, party.getOwner());
                    ((AbstractTeamBase) party).removeMember(party.getOwner());
                    disbandNow(party);
                }
            }
        } else if (party.getMembers().isEmpty()) {
            disbandNow(party);
        }
        party.markDirty();
        teams().markDirty();
    }

    /**
     * Points a member's personal team back at itself when it currently
     * links to {@code party} - the reset FTB's own {@code leave} performs
     * for the leaving player, applied to members removed raw.
     */
    private static void resetEffectiveLink(PartyTeam party, UUID memberId) {
        PlayerTeam personal = teams().getPersonalTeamForPlayerID(memberId);
        if (personal != null && party.equals(personal.getEffectiveTeam())) {
            personal.setEffectiveTeam(personal);
        }
    }

    /**
     * Mirrors native {@code addPlayerToParty(partyId, playerId)}: join
     * (evicting any previous party first) for online players, raw rank
     * plus sync for offline ones.
     */
    static void joinParty(MinecraftServer server, UUID partyId, UUID playerId) {
        if (partyId == null || playerId == null) {
            return;
        }
        TeamManagerImpl manager = teams();
        if (manager == null) {
            return;
        }
        Team team = manager.getTeamByID(partyId).orElse(null);
        if (team == null || !team.isPartyTeam()) {
            return;
        }
        PartyTeam party = (PartyTeam) team;
        if (party.getMembers().contains(playerId)) {
            return;
        }
        PartyTeam current = partyOf(playerId);
        if (current != null && !current.getId().equals(partyId)) {
            leaveParty(server, playerId);
        }
        ServerPlayer online = server.getPlayerList().getPlayer(playerId);
        if (online == null) {
            addOffline(party, playerId);
            return;
        }
        PlayerTeam personal = teams().getPersonalTeamForPlayerID(playerId);
        if (personal != null && personal.getEffectiveTeam() == null) {
            personal.setEffectiveTeam(personal);
        }
        try {
            party.join(online);
        } catch (CommandSyntaxException | RuntimeException failure) {
            DragonMineZFtb.LOGGER.warn("FTB join failed for {} into party {}; falling back to raw add",
                    playerId, party.getId(), failure);
            addOffline(party, playerId);
        }
    }

    private static void addOffline(PartyTeam party, UUID playerId) {
        ((AbstractTeamBase) party).addMember(playerId, TeamRank.MEMBER);
        PlayerTeam personal = teams().getPersonalTeamForPlayerID(playerId);
        if (personal != null) {
            // Link the effective team the way PartyTeam.join does for online
            // players (issue #11); never-logged-in players get linked by the
            // login-repair listener at their first join instead.
            personal.setEffectiveTeam(party);
            personal.markDirty();
        }
        party.markDirty();
        teams().markDirty();
        teams().syncToAll(party);
    }

    /**
     * Re-links every member of the logging-in player's party to it
     * (issue #11): members added through the offline path or the native
     * import never run {@link PartyTeam#join}, so their personal team's
     * effective link - what the FTB API, the FTB Teams GUI and FTB
     * Chunks resolve membership through - can sit on the personal team
     * until the next server restart. Runs from a LOWEST-priority login
     * listener, after FTB has created the logging-in player's personal
     * team; cheap and idempotent, so it also closes the gap for any
     * future write path that forgets the link.
     */
    public static void repairEffectiveTeamLinks(ServerPlayer player) {
        PartyTeam party = partyOf(player.getUUID());
        if (party == null) {
            return;
        }
        for (UUID member : new ArrayList<>(party.getMembers())) {
            PlayerTeam personal = teams().getPersonalTeamForPlayerID(member);
            if (personal != null && !party.equals(personal.getEffectiveTeam())) {
                personal.setEffectiveTeam(party);
                personal.markDirty();
            }
        }
    }

    /**
     * The disband tail FTB's own {@code leave} performs once a party
     * empties: invalidate, notify ({@code DELETED} - FTB Chunks listens
     * for team deletion to release claims), drop from the manager,
     * persist.
     */
    private static void disbandNow(PartyTeam party) {
        party.invalidateTeam();
        TeamEvent.DELETED.invoker().accept(new TeamEvent(party));
        teams().getTeamMap().remove(party.getId());
        teams().markDirty();
        teams().saveNow();
    }

    /**
     * One-shot import of DMZ's native {@code dragonminez_parties.dat}
     * into FTB Teams, preserving every party id (raids and tournaments
     * reference them). Idempotent: ids already present are skipped, so a
     * second server start - or a re-run of this method - imports
     * nothing. The native file itself is never written: it stays on disk
     * as a dormant backup, and the loaded native instance is never
     * marked dirty, so vanilla's autosave leaves it untouched.
     */
    public static void migrate(MinecraftServer server) {
        if (!PartyBridgeConfig.MIGRATE_NATIVE_PARTIES.get()) {
            return;
        }
        TeamManagerImpl manager = TeamManagerImpl.INSTANCE;
        if (manager == null) {
            DragonMineZFtb.LOGGER.warn("Skipping native party import: FTB Teams is not loaded");
            return;
        }
        Path file = nativePartyFile(server);
        if (!Files.exists(file)) {
            return;
        }
        CompoundTag tag;
        try {
            tag = NbtIo.readCompressed(file.toFile());
        } catch (IOException failure) {
            DragonMineZFtb.LOGGER.warn("Could not read native party data at {}", file, failure);
            return;
        }
        PartySavedData nativeData = PartySavedData.load(tag);
        int imported = 0;
        for (PartySavedData.PartyInstance party : nativeData.getParties()) {
            if (manager.getTeamMap().containsKey(party.getPartyId())) {
                continue;
            }
            PartyTeam team = new PartyTeam(manager, party.getPartyId());
            manager.getTeamMap().put(team.getId(), team);
            for (UUID member : party.getMembers()) {
                ((AbstractTeamBase) team).addMember(member, TeamRank.MEMBER);
                PlayerTeam personal = manager.getPersonalTeamForPlayerID(member);
                if (personal != null) {
                    // Same link as PartyTeam.join (issue #11): migrated members
                    // who logged in before keep FTB's canonical read on the
                    // party; the login-repair listener covers the rest.
                    personal.setEffectiveTeam(team);
                    personal.markDirty();
                }
            }
            UUID leader = party.getLeaderId() != null && party.getMembers().contains(party.getLeaderId())
                    ? party.getLeaderId()
                    : party.getOwnerId();
            if (leader != null && team.getMembers().contains(leader)) {
                transferOwner(team, leader);
            }
            team.setProperty(FTBChunksProperties.ALLOW_PVP, party.isPvpEnabled());
            team.setProperty(TeamProperties.DISPLAY_NAME,
                    FTBTUtils.getDefaultPartyName(server, leader, null));
            team.setProperty(TeamProperties.COLOR, FTBTUtils.randomColor());
            team.markDirty();
            imported++;
        }
        if (imported > 0) {
            manager.markDirty();
            manager.saveNow();
            DragonMineZFtb.LOGGER.info("Imported {} native DMZ parties into FTB Teams", imported);
        }
    }

    /** Where DMZ's {@code PartySavedData.get} reads: the overworld data folder. */
    public static Path nativePartyFile(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data")
                .resolve(NATIVE_FILE_NAME + ".dat");
    }
}

package org.bitwisemadness.dragonminezftb.gametest;

import com.dragonminez.common.quest.PartyManager;
import com.dragonminez.common.quest.PlayerQuestData;
import com.dragonminez.common.quest.QuestParty;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsProvider;
import com.dragonminez.server.world.data.PartySavedData;
import com.inmopx.dmzcharacterslots.CharacterSwitchSimulator;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ftb.mods.ftbchunks.api.FTBChunksProperties;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;
import org.bitwisemadness.dragonminezftb.config.PartyBridgeConfig;
import org.bitwisemadness.dragonminezftb.party.FtbBackedPartyData;
import org.bitwisemadness.dragonminezftb.party.PartyBridge;
import org.bitwisemadness.dragonminezftb.party.PartyProperties;

/**
 * GameTests for the FTB Teams party bridge (issue #2): DMZ's party
 * surface answered from FTB Teams, the config kill switch, the custom
 * party-PvP property, and the id-preserving native import.
 *
 * <p>Most tests drive DMZ's own entry points ({@code PartyManager},
 * {@code PartySavedData.get}) rather than this mod's classes directly -
 * the bridge's whole claim is that DMZ keeps working unchanged - while
 * the migration test calls the import seam explicitly because the
 * server-start event it hooks has already fired by test time.</p>
 *
 * <p>Players are constructed through the real {@code placeNewPlayer}
 * join: FTB Teams only knows a player after their login flow (personal
 * team, effective-team link), and DMZ's sync helpers send packets, which
 * needs a connection. Tests are single synchronous server-thread bodies,
 * so the brief config flip in the kill-switch test cannot be observed by
 * another test.</p>
 */
@GameTestHolder(DragonMineZFtb.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PartyBridgeGameTests {

    private static final AtomicInteger JOIN_IDS = new AtomicInteger();

    private PartyBridgeGameTests() {
    }

    // --- helpers -----------------------------------------------------------

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new GameTestAssertException(message);
        }
    }

    private static TeamManagerImpl teams() {
        TeamManagerImpl manager = TeamManagerImpl.INSTANCE;
        if (manager == null) {
            throw new GameTestAssertException("FTB Teams is not loaded");
        }
        return manager;
    }

    /**
     * A real, connected ServerPlayer through the full
     * {@code placeNewPlayer} flow (quick-loot's proven 1.20.1 join): FTB
     * Teams creates the personal team on that flow, and DMZ's sync
     * helpers need the connection it leaves behind.
     */
    private static ServerPlayer joinedPlayer(GameTestHelper helper, String name) {
        return joinedPlayer(helper, name, UUID.randomUUID());
    }

    /**
     * The same real join with a caller-chosen UUID, so a test can add a
     * player to a party while they are offline and then log them in as
     * exactly that identity (issue #11).
     */
    private static ServerPlayer joinedPlayer(GameTestHelper helper, String name, UUID id) {
        var server = helper.getLevel().getServer();
        String unique = name + JOIN_IDS.incrementAndGet();
        if (unique.length() > 16) {
            unique = unique.substring(0, 16);
        }
        var profile = new GameProfile(id, unique);
        var player = new ServerPlayer(server, helper.getLevel(), profile);

        var embedded = new EmbeddedChannel();
        embedded.pipeline().addFirst(new ChannelInboundHandlerAdapter());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        try {
            connection.channelActive(embedded.pipeline().firstContext());
        } catch (Exception ignored) {
            // Best effort - the recovery below covers a partial join.
        }

        try {
            server.getPlayerList().placeNewPlayer(connection, player);
        } catch (RuntimeException joinNoise) {
            for (var placed : server.getPlayerList().getPlayers()) {
                if (placed.getUUID().equals(profile.getId())) {
                    return placed;
                }
            }
            throw new GameTestAssertException("placeNewPlayer failed before placement: " + joinNoise);
        }
        return player;
    }

    private static void positionAtStructureOrigin(GameTestHelper helper, ServerPlayer player) {
        var abs = helper.absolutePos(BlockPos.ZERO);
        player.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
    }

    private static PartySavedData storage(GameTestHelper helper) {
        return PartySavedData.get(helper.getLevel().getServer());
    }

    private static void disbandIfPresent(UUID partyId) {
        TeamManagerImpl manager = TeamManagerImpl.INSTANCE;
        if (manager != null && manager.getTeamMap().containsKey(partyId)) {
            storageLike().removeParty(partyId);
        }
    }

    private static PartySavedData storageLike() {
        // Only used for cleanup; the bridge must be on for this to reach FTB.
        return PartyBridge.facadeFor(TeamManagerImpl.INSTANCE.getServer());
    }

    /**
     * The server-side quest data whose capability the party screen's
     * member list mirrors - the exact state an FTB-side change must reach
     * (issue #10). Read through DMZ's own stats capability, the same
     * path {@code PartyManager.getQuestData} takes.
     */
    private static PlayerQuestData questDataOf(ServerPlayer player) {
        var holder = new AtomicReference<PlayerQuestData>();
        StatsProvider.get(StatsCapability.INSTANCE, player)
                .ifPresent(stats -> holder.set(stats.getPlayerQuestData()));
        PlayerQuestData data = holder.get();
        if (data == null) {
            throw new GameTestAssertException("no quest data for " + player.getGameProfile().getName());
        }
        return data;
    }

    // --- kill switch -------------------------------------------------------

    /** With the bridge off, DMZ's native storage behaves exactly as shipped. */
    @GameTest(template = "empty")
    public static void bridgeOffBehavesNatively(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean wasEnabled = PartyBridgeConfig.BRIDGE_PARTIES.get();
        try {
            PartyBridgeConfig.BRIDGE_PARTIES.set(false);
            PartySavedData nativeData = PartySavedData.get(server);
            check(!(nativeData instanceof FtbBackedPartyData),
                    "kill switch off must serve native storage, not the facade");

            UUID owner = UUID.randomUUID();
            PartySavedData.PartyInstance created = nativeData.createParty(owner);
            check(nativeData.getPartyOf(owner) != null
                            && created.getPartyId().equals(nativeData.getPartyOf(owner).getPartyId()),
                    "native create must register the owner's party");
            check(nativeData.getParty(created.getPartyId()) != null,
                    "native getParty must find the created party");
            check(teams().getTeamByID(created.getPartyId()).isEmpty(),
                    "the native party id must not exist in FTB Teams while the bridge is off");

            nativeData.removeParty(created.getPartyId());
            check(nativeData.getParty(created.getPartyId()) == null,
                    "native removeParty must drop the party");
        } finally {
            PartyBridgeConfig.BRIDGE_PARTIES.set(wasEnabled);
        }
        helper.succeed();
    }

    // --- reads -------------------------------------------------------------

    /**
     * A party existing only in FTB Teams answers DMZ's own queries:
     * membership, member lists, same-party checks - and the bridge is
     * confirmed to be the storage DMZ reads.
     */
    @GameTest(template = "empty")
    public static void membershipReadsThroughBridge(GameTestHelper helper) {
        check(storage(helper) instanceof FtbBackedPartyData,
                "bridge on must serve the FTB-backed facade");

        ServerPlayer owner = joinedPlayer(helper, "mbr-owner");
        ServerPlayer member = joinedPlayer(helper, "mbr-mate");
        UUID partyId = PartyManager.getOrCreateParty(owner);

        storage(helper).addPlayerToParty(partyId, member.getUUID());

        check(PartyManager.isInParty(member), "DMZ must see the joined member as in the party");
        check(PartyManager.getPartyMemberIds(owner).contains(member.getUUID()),
                "DMZ's member list must contain the joined member");
        check(PartyManager.areInSameParty(owner, member),
                "DMZ must consider both players in the same party");

        Team ftbTeam = teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("FTB Teams must hold the created party"));
        check(ftbTeam.getMembers().contains(owner.getUUID())
                        && ftbTeam.getMembers().contains(member.getUUID()),
                "FTB Teams must hold both members");
        check(teams().getTeamForPlayerID(member.getUUID()).map(t -> t.getId().equals(partyId)).orElse(false),
                "the member's FTB effective team must link to the party (claim sharing depends on it)");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /** A personal (solo) FTB team is not a party: DMZ must report no party. */
    @GameTest(template = "empty")
    public static void personalTeamIsNoParty(GameTestHelper helper) {
        ServerPlayer loner = joinedPlayer(helper, "solo");
        check(teams().getPersonalTeamForPlayerID(loner.getUUID()) != null,
                "the join flow must have created the player's personal FTB team");
        check(!PartyManager.isInParty(loner),
                "a personal team must not read as a DMZ party");
        check(storage(helper).getPartyOf(loner.getUUID()) == null,
                "getPartyOf must answer null for a player with only a personal team");
        helper.succeed();
    }

    // --- writes ------------------------------------------------------------

    /** DMZ's create path yields a real FTB party with the player as owner, idempotently. */
    @GameTest(template = "empty")
    public static void createPartyWritesThroughToFtb(GameTestHelper helper) {
        ServerPlayer founder = joinedPlayer(helper, "founder");
        UUID partyId = PartyManager.getOrCreateParty(founder);

        Team ftbTeam = teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("create must yield an FTB party team"));
        check(ftbTeam.isPartyTeam(), "the created team must be party-typed");
        check(founder.getUUID().equals(ftbTeam.getOwner()),
                "the founder must own the FTB party");
        check(ftbTeam.getMembers().size() == 1 && ftbTeam.getMembers().contains(founder.getUUID()),
                "the founder must be the party's only member (no phantom nil rank from the "
                        + "first ownership transfer)");
        check(partyId.equals(PartyManager.getOrCreateParty(founder)),
                "getOrCreateParty must be idempotent for an existing member");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /** Join and leave write through to FTB membership and the effective-team link. */
    @GameTest(template = "empty")
    public static void joinAndLeaveWriteThrough(GameTestHelper helper) {
        ServerPlayer owner = joinedPlayer(helper, "jl-owner");
        ServerPlayer joiner = joinedPlayer(helper, "jl-joiner");
        UUID partyId = PartyManager.getOrCreateParty(owner);

        storage(helper).addPlayerToParty(partyId, joiner.getUUID());
        Team joined = teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must survive the join"));
        check(joined.getMembers().contains(joiner.getUUID()),
                "join must land in FTB's rank map");
        check(teams().getTeamForPlayerID(joiner.getUUID()).map(t -> t.getId().equals(partyId)).orElse(false),
                "join must link the joiner's effective team to the party");

        storage(helper).removePlayer(joiner.getUUID());
        Team afterLeave = teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must survive one member leaving"));
        check(!afterLeave.getMembers().contains(joiner.getUUID()),
                "leave must remove the member from FTB");
        boolean stillLinked = teams().getTeamForPlayerID(joiner.getUUID())
                .map(t -> t.getId().equals(partyId)).orElse(false);
        check(!stillLinked, "leave must reset the leaver's effective-team link");
        check(!PartyManager.isInParty(joiner), "DMZ must stop seeing the leaver as in the party");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /** DMZ's kick path removes the target from the FTB team. */
    @GameTest(template = "empty")
    public static void kickRemovesFromFtbTeam(GameTestHelper helper) {
        ServerPlayer leader = joinedPlayer(helper, "kick-lead");
        ServerPlayer target = joinedPlayer(helper, "kick-tgt");
        UUID partyId = PartyManager.getOrCreateParty(leader);
        storage(helper).addPlayerToParty(partyId, target.getUUID());

        PartyManager.kickMember(leader, target.getUUID());

        Team team = teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must survive a kick"));
        check(!team.getMembers().contains(target.getUUID()),
                "kick must remove the target from the FTB team");
        check(!PartyManager.isInParty(target), "DMZ must stop seeing the kicked player as in the party");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /** The party-PvP toggle round-trips through this mod's property, never the claim flag. */
    @GameTest(template = "empty")
    public static void pvpFlagRoundTrip(GameTestHelper helper) {
        ServerPlayer leader = joinedPlayer(helper, "pvp-lead");
        UUID partyId = PartyManager.getOrCreateParty(leader);
        PartyTeam team = (PartyTeam) teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must exist"));

        // The claim's own PvP flag, set to a value the toggle must not disturb.
        team.setProperty(FTBChunksProperties.ALLOW_PVP, false);
        check(!Boolean.TRUE.equals(team.getProperty(PartyProperties.PARTY_PVP)),
                "new parties start with friendly fire off (native createParty semantics)");

        PartyManager.togglePartyPvp(leader);
        check(Boolean.TRUE.equals(team.getProperty(PartyProperties.PARTY_PVP)),
                "the toggle must flip this mod's party_pvp property");
        check(!Boolean.TRUE.equals(team.getProperty(FTBChunksProperties.ALLOW_PVP)),
                "the toggle must never touch the claim-level ALLOW_PVP flag");

        PartyManager.togglePartyPvp(leader);
        check(!Boolean.TRUE.equals(team.getProperty(PartyProperties.PARTY_PVP)),
                "a second toggle must flip the property back");
        check(!Boolean.TRUE.equals(team.getProperty(FTBChunksProperties.ALLOW_PVP)),
                "the claim flag must stay untouched after both toggles");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /** Leadership changes move FTB ownership - the write-through refreshLeadership relies on. */
    @GameTest(template = "empty")
    public static void leaderTransferWritesThrough(GameTestHelper helper) {
        ServerPlayer founder = joinedPlayer(helper, "lead-a");
        ServerPlayer successor = joinedPlayer(helper, "lead-b");
        UUID partyId = PartyManager.getOrCreateParty(founder);
        storage(helper).addPlayerToParty(partyId, successor.getUUID());

        storage(helper).getParty(partyId).setLeaderId(successor.getUUID());

        Team team = teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must exist"));
        check(successor.getUUID().equals(team.getOwner()),
                "setLeaderId must move FTB ownership");
        check(PartyManager.isPartyLeader(successor), "DMZ must see the successor as leader");
        check(!PartyManager.isPartyLeader(founder), "DMZ must stop seeing the founder as leader");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    // --- login repair (issue #11) ------------------------------------------

    /**
     * A member added while offline - with no personal team yet - must
     * link their effective team at first login: FTB's canonical
     * membership read answers from that link, so leaving it on the
     * freshly created personal team would hide the party from the FTB
     * API, the Teams GUI and FTB Chunks until the next restart.
     */
    @GameTest(template = "empty")
    public static void offlineAddLinksEffectiveTeamAtLogin(GameTestHelper helper) {
        ServerPlayer owner = joinedPlayer(helper, "oa-owner");
        UUID partyId = PartyManager.getOrCreateParty(owner);
        UUID recruitId = UUID.randomUUID();

        storage(helper).addPlayerToParty(partyId, recruitId);

        ServerPlayer recruit = joinedPlayer(helper, "oa-recruit", recruitId);
        check(teams().getTeamForPlayerID(recruitId)
                        .map(t -> t.getId().equals(partyId)).orElse(false),
                "login must link the recruit's effective team to the party, not leave it on the personal team");
        check(PartyManager.isInParty(recruit), "DMZ must see the recruit as in the party");
        check(PartyManager.getPartyMemberIds(owner).contains(recruitId),
                "the member list must contain the offline-added recruit");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /**
     * While the owner is offline, a member's login must not move FTB
     * ownership (issue #11 defect 2): DMZ's reconcile forces its
     * presence-driven leader candidate through the collapsed leader/owner
     * knob, which would demote the real owner on every login and hand
     * ownership back when they return. The reconcile seam is driven
     * directly as well as through the join, so the test does not depend
     * on DMZ's async storage timing.
     */
    @GameTest(template = "empty")
    public static void loginKeepsOfflineOwner(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer owner = joinedPlayer(helper, "ko-owner");
        UUID partyId = PartyManager.getOrCreateParty(owner);
        UUID memberId = UUID.randomUUID();
        storage(helper).addPlayerToParty(partyId, memberId);

        // Owner goes offline without a logout event, so no logout-driven
        // leadership refresh runs before the member's login.
        server.getPlayerList().remove(owner);
        ServerPlayer member = joinedPlayer(helper, "ko-member", memberId);
        PartyManager.reconcile(member);

        Team team = teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must exist"));
        check(owner.getUUID().equals(team.getOwner()),
                "the offline owner must keep FTB ownership across the member's login");
        check(team.getMembers().contains(member.getUUID())
                        && team.getMembers().contains(owner.getUUID()),
                "the party must still hold both members");
        check(PartyManager.isPartyLeader(owner) || !PartyManager.isPartyLeader(member),
                "DMZ must not crown the logging-in member as leader while the owner is offline");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /**
     * A member added while offline but with a personal team from an
     * earlier session links at the offline add itself, and FTB's own
     * leave/join then works for them - the unlinked state used to make
     * both throw and the bridge silently fell back to raw rank removal.
     */
    @GameTest(template = "empty")
    public static void ftbApiLeaveJoinWorksForOfflineAdd(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer owner = joinedPlayer(helper, "fa-owner");
        UUID partyId = PartyManager.getOrCreateParty(owner);
        ServerPlayer mate = joinedPlayer(helper, "fa-mate");
        UUID mateId = mate.getUUID();

        // Mate goes offline (personal team persists), then is added to
        // the party through the offline path.
        server.getPlayerList().remove(mate);
        storage(helper).addPlayerToParty(partyId, mateId);
        check(teams().getTeamForPlayerID(mateId)
                        .map(t -> t.getId().equals(partyId)).orElse(false),
                "the offline add must link an existing personal team to the party");

        mate = joinedPlayer(helper, "fa-mate", mateId);
        PartyTeam party = (PartyTeam) teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must exist"));
        try {
            party.leave(mateId);
        } catch (CommandSyntaxException | RuntimeException failure) {
            throw new GameTestAssertException(
                    "FTB's own leave must succeed for an offline-added member: " + failure);
        }
        check(!party.getMembers().contains(mateId), "FTB leave must remove the member");
        check(!teams().getTeamForPlayerID(mateId)
                        .map(t -> t.getId().equals(partyId)).orElse(false),
                "FTB leave must reset the leaver's effective-team link");

        try {
            party.join(mate);
        } catch (CommandSyntaxException | RuntimeException failure) {
            throw new GameTestAssertException(
                    "FTB's own join must succeed for the returned member: " + failure);
        }
        check(party.getMembers().contains(mateId), "FTB join must restore the member");
        check(teams().getTeamForPlayerID(mateId)
                        .map(t -> t.getId().equals(partyId)).orElse(false),
                "FTB join must relink the returned member's effective team");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    // --- FTB -> DMZ sync (issue #10) ---------------------------------------

    /**
     * A party change made through FTB's own API - no DMZ packet or
     * storage call - must reach the client-facing capability the party
     * screen renders its member list from (issue #10 defect 1): the
     * joiner, the existing member, and after a leave both the remaining
     * member and the leaver's own screen-state all read the new truth
     * from their {@code PlayerQuestData}.
     */
    @GameTest(template = "empty")
    public static void ftbSideMembershipReachesDmzState(GameTestHelper helper) {
        ServerPlayer owner = joinedPlayer(helper, "fsm-owner");
        UUID partyId = PartyManager.getOrCreateParty(owner);
        ServerPlayer recruit = joinedPlayer(helper, "fsm-recruit");
        PartyTeam party = (PartyTeam) teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must exist"));

        try {
            party.join(recruit);
        } catch (CommandSyntaxException | RuntimeException failure) {
            throw new GameTestAssertException("FTB's own join must succeed: " + failure);
        }
        check(questDataOf(recruit).isInParty(),
                "the joiner's capability must see the party after an FTB-side join");
        check(questDataOf(recruit).getPartyMemberIds().contains(owner.getUUID()),
                "the joiner's capability must list the existing member");
        check(questDataOf(owner).getPartyMemberIds().contains(recruit.getUUID()),
                "the existing member's capability must see the join (the stale-screen symptom)");

        try {
            party.leave(recruit.getUUID());
        } catch (CommandSyntaxException | RuntimeException failure) {
            throw new GameTestAssertException("FTB's own leave must succeed: " + failure);
        }
        check(!questDataOf(owner).getPartyMemberIds().contains(recruit.getUUID()),
                "the remaining member's capability must drop the leaver");
        check(!questDataOf(recruit).isInParty(),
                "the leaver's own capability must clear (their stats list falls back to solo)");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /**
     * With FTB's instance nulled the way its stop handler leaves it, every
     * facade read degrades and every facade write no-ops instead of
     * NPE-ing (issue #10 item 4 - the guards shipped with issue #11), and
     * a facade built for one server never answers from another's manager
     * (issue #10 item 5).
     */
    @GameTest(template = "empty")
    public static void facadeDegradesWithoutFtbTeams(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        TeamManagerImpl saved = TeamManagerImpl.INSTANCE;
        try {
            TeamManagerImpl.INSTANCE = null;
            PartySavedData facade = PartyBridge.facadeFor(server);
            check(facade.getParties().isEmpty(), "getParties must degrade to empty");
            check(facade.getParty(UUID.randomUUID()) == null, "getParty must degrade to null");
            check(facade.getPartyOf(UUID.randomUUID()) == null, "getPartyOf must degrade to null");
            check(facade.createParty(UUID.randomUUID()) == null, "createParty must degrade to null");
            facade.addPlayerToParty(UUID.randomUUID(), UUID.randomUUID());
            facade.removePlayer(UUID.randomUUID());
            facade.removeParty(UUID.randomUUID());
            check(facade.save(new CompoundTag()) != null, "save must stay a no-op");
        } finally {
            TeamManagerImpl.INSTANCE = saved;
        }
        helper.succeed();
    }

    /**
     * DMZ's whole leave flow is suppressed while the leaving player's own
     * login window is open (issue #19): the character-slot reset must not
     * clear the actor's capability or touch FTB - FTB is the authority
     * and DMZ follows it. Outside the window the same call behaves
     * normally.
     */
    @GameTest(template = "empty")
    public static void loginWindowSuppressesDmzLeave(GameTestHelper helper) {
        ServerPlayer owner = joinedPlayer(helper, "lw-owner");
        UUID partyId = PartyManager.getOrCreateParty(owner);
        PartyTeam team = (PartyTeam) teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must exist"));
        check(questDataOf(owner).isInParty(), "the capability must start in the party");

        PartyBridge.loginWindowPlayer = owner.getUUID();
        try {
            PartyManager.leaveParty(owner, false);
        } finally {
            PartyBridge.loginWindowPlayer = null;
        }
        check(team.getMembers().contains(owner.getUUID()),
                "the login-window leave must not remove the FTB member");
        check(questDataOf(owner).isInParty(),
                "the login-window leave must not clear the DMZ capability");

        PartyManager.leaveParty(owner, false);
        check(!team.getMembers().contains(owner.getUUID()),
                "an explicit leave outside the window must still remove the member");
        check(!questDataOf(owner).isInParty(),
                "an explicit leave outside the window must clear the capability");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    /**
     * A character-slot switch never resets the player's FTB team, even
     * outside the login window (issue #19, maintainer ruling): the bridge
     * suppresses DMZ's leaveParty whenever the character-slot mod is on
     * the call stack - simulated here by driving the real method from a
     * caller in the mod's own namespace.
     */
    @GameTest(template = "empty")
    public static void characterSlotSwitchNeverResetsParty(GameTestHelper helper) {
        ServerPlayer owner = joinedPlayer(helper, "cs-owner");
        UUID partyId = PartyManager.getOrCreateParty(owner);
        PartyTeam team = (PartyTeam) teams().getTeamByID(partyId)
                .orElseThrow(() -> new GameTestAssertException("the party must exist"));
        check(questDataOf(owner).isInParty(), "the capability must start in the party");

        CharacterSwitchSimulator.resetParty(owner);
        check(team.getMembers().contains(owner.getUUID()),
                "a character-slot switch must not remove the FTB member");
        check(questDataOf(owner).isInParty(),
                "a character-slot switch must not clear the DMZ capability");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }

    // --- migration ---------------------------------------------------------

    /** The native import preserves ids, members, owner and the PvP flag - and never re-runs. */
    @GameTest(template = "empty")
    public static void nativeMigrationPreservesIds(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID partyId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID member = UUID.randomUUID();

        // Native schema, written exactly as DMZ's save would (issue #2 fixture).
        CompoundTag entry = new CompoundTag();
        entry.putUUID("PartyId", partyId);
        entry.putUUID("OwnerId", owner);
        entry.putUUID("LeaderId", owner);
        entry.putBoolean("PvpEnabled", true);
        ListTag members = new ListTag();
        for (UUID id : new UUID[] {owner, member}) {
            CompoundTag memberTag = new CompoundTag();
            memberTag.putUUID("Id", id);
            members.add(memberTag);
        }
        entry.put("Members", members);
        ListTag parties = new ListTag();
        parties.add(entry);
        CompoundTag root = new CompoundTag();
        root.put("Parties", parties);

        Path file = PartyBridge.nativePartyFile(server);
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            NbtIo.writeCompressed(root, file.toFile());

            PartyBridge.migrate(server);

            PartyTeam imported = (PartyTeam) teams().getTeamByID(partyId)
                    .orElseThrow(() -> new GameTestAssertException(
                            "the import must create an FTB party under the native id"));
            check(imported.getMembers().contains(owner) && imported.getMembers().contains(member),
                    "the import must carry every native member");
            check(owner.equals(imported.getOwner()), "the import must carry the native owner");
            check(Boolean.TRUE.equals(imported.getProperty(PartyProperties.PARTY_PVP)),
                    "the import must carry the native PvP flag");

            int sizeAfterFirst = teams().getTeamMap().size();
            PartyBridge.migrate(server);
            check(teams().getTeamMap().size() == sizeAfterFirst,
                    "a second import must be a no-op (ids already present)");
        } catch (IOException failure) {
            throw new GameTestAssertException("migration fixture could not be written: " + failure);
        } finally {
            disbandIfPresent(partyId);
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // Leftover file is cleaned by the gradle prep task anyway.
            }
        }
        helper.succeed();
    }

    // --- consumer smoke ----------------------------------------------------

    /**
     * The quest layer's party view resolves through the bridge:
     * {@code nearbyMembers} (and through it {@code participants}) must
     * see the FTB-backed party members and nobody else.
     */
    @GameTest(template = "empty")
    public static void questPartySmoke(GameTestHelper helper) {
        ServerPlayer quester = joinedPlayer(helper, "quest-a");
        ServerPlayer mate = joinedPlayer(helper, "quest-b");
        ServerPlayer bystander = joinedPlayer(helper, "quest-c");
        UUID partyId = PartyManager.getOrCreateParty(quester);
        storage(helper).addPlayerToParty(partyId, mate.getUUID());

        // Same spot: any non-zero share range then counts them as in range.
        positionAtStructureOrigin(helper, quester);
        positionAtStructureOrigin(helper, mate);
        positionAtStructureOrigin(helper, bystander);

        List<ServerPlayer> near = QuestParty.nearbyMembers(quester);
        check(near.contains(mate), "quest sharing must see the party member");
        check(near.contains(quester), "quest sharing must include the caller");
        check(!near.contains(bystander), "quest sharing must exclude a non-member");
        check(QuestParty.participants(quester, "dragonminez_ftb:smoke") != null,
                "participants must resolve through the party without failing");

        storage(helper).removeParty(partyId);
        helper.succeed();
    }
}

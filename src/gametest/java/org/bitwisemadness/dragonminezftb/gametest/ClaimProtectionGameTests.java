package org.bitwisemadness.dragonminezftb.gametest;

import com.dragonminez.common.init.MainDamageTypes;
import com.dragonminez.common.init.MainGameRules;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ftb.mods.ftbchunks.api.ClaimedChunk;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftbchunks.api.FTBChunksProperties;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.TeamRank;
import dev.ftb.mods.ftbteams.data.AbstractTeamBase;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;
import org.bitwisemadness.dragonminezftb.compat.ClaimProperties;
import org.bitwisemadness.dragonminezftb.config.ProtectionConfig;
import org.bitwisemadness.dragonminezftb.events.ClaimProtectionEvents;

/**
 * GameTests for claim protection (issue #1): the terrain rule at the seam it
 * is written for ({@code MainGameRules.griefGate(...).canGrief(pos)}, exactly
 * what a ki blast consults per block) and the entity rule at
 * {@link ClaimProtectionEvents#onLivingAttack}.
 *
 * <p>Most tests invoke the seam directly rather than posting events: the
 * staged pack's other {@code LivingAttackEvent} listeners (DMZ's evasion and
 * counter logic) would run against the raw, never-joined players these tests
 * construct. Exactly one test posts to the bus - the outsider-mob denial,
 * cancelled at {@link net.minecraftforge.eventbus.api.EventPriority#HIGHEST}
 * by this mod before any other listener runs - to prove the subscriber is
 * registered.</p>
 *
 * <p>Claim setup uses the real FTB APIs (server team + {@code claim}), so
 * flags, membership and bypass are exercised against the staged mods, not
 * mocks. Each test sets the flag it asserts on immediately before asserting,
 * so tests that land in the same chunk stay order-independent; a leftover
 * claim from a previous run is reused or unclaimed rather than trusted.</p>
 */
@GameTestHolder(DragonMineZFtb.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClaimProtectionGameTests {

    private static final float KI_DAMAGE = 5.0F;

    private ClaimProtectionGameTests() {
    }

    // --- helpers -----------------------------------------------------------

    /** Fails the test with Forge's GameTest assertion type. */
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new GameTestAssertException(message);
        }
    }

    /** A raw, never-joined ServerPlayer: enough for identity (UUID) and position. */
    private static ServerPlayer rawPlayer(GameTestHelper helper, String name) {
        var server = helper.getLevel().getServer();
        var profile = new GameProfile(UUID.randomUUID(), name);
        return new ServerPlayer(server, helper.getLevel(), profile);
    }

    private static final AtomicInteger JOIN_IDS = new AtomicInteger();

    /**
     * A real, connected ServerPlayer through the full {@code placeNewPlayer}
     * flow (quick-loot's proven 1.20.1 join): FTB Chunks' bypass flag lives
     * on the player's FTB Teams team, and that team - like the connection its
     * sync packets need - only exists after a real login.
     */
    private static ServerPlayer joinedPlayer(GameTestHelper helper, String name) {
        var server = helper.getLevel().getServer();
        // Mock profile names feed real payload codecs (FTB team names are
        // username-limited to 16), so the generated name must stay within it.
        String unique = name + JOIN_IDS.incrementAndGet();
        if (unique.length() > 16) {
            unique = unique.substring(0, 16);
        }
        var profile = new GameProfile(UUID.randomUUID(), unique);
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

    private static CommandSourceStack commandSource(GameTestHelper helper) {
        var level = helper.getLevel();
        return new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, level, 4,
                "gametest", Component.literal("gametest"), level.getServer(), null);
    }

    private static void positionAtStructureOrigin(GameTestHelper helper, LivingEntity entity) {
        BlockPos abs = helper.absolutePos(BlockPos.ZERO);
        entity.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
    }

    /**
     * A server team owning the chunk at the structure origin. Reuses a claim
     * another test (or a previous run) already put there so the flag written
     * next always lands on the claim the assertions read.
     */
    private static Team claimHere(GameTestHelper helper) {
        var level = helper.getLevel();
        var src = commandSource(helper);
        var manager = FTBChunksAPI.api().getManager();
        ChunkDimPos chunk = new ChunkDimPos(level, helper.absolutePos(BlockPos.ZERO));
        ClaimedChunk existing = manager.getChunk(chunk);
        if (existing != null) {
            return existing.getTeamData().getTeam();
        }
        UUID id = UUID.randomUUID();
        Team team;
        try {
            team = FTBTeamsAPI.api().getManager().createServerTeam(
                    src, "claim-" + id.toString().substring(0, 8), "", Color4I.WHITE, id);
        } catch (CommandSyntaxException failure) {
            throw new IllegalStateException("could not create the test claim team", failure);
        }
        manager.getOrCreateData(team).claim(src, chunk, false);
        check(manager.getChunk(chunk) != null, "the test claim must exist before the assertions");
        return team;
    }

    /** The gate DMZ consults per block, built exactly as a ki blast builds it. */
    private static MainGameRules.KiGriefGate gate(GameTestHelper helper, ServerPlayer source) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(BlockPos.ZERO);
        return MainGameRules.griefGate(level, new BoundingBox(at), source);
    }

    /** Runs this mod's attack listener over a freshly built event (see class javadoc on posting). */
    private static LivingAttackEvent runAttack(LivingEntity victim, DamageSource source) {
        LivingAttackEvent event = new LivingAttackEvent(victim, source, KI_DAMAGE);
        ClaimProtectionEvents.onLivingAttack(event);
        return event;
    }

    /**
     * A DMZ ki source carrying {@code attacker} in both entity slots: DMZ's
     * source names the projectile as its direct entity and the owner as its
     * causing entity, and the message-id lookup instanceof-guards its
     * projectile casts, so a player falls through to DMZ's generic ki
     * message without ever touching stats.
     */
    private static DamageSource kiSource(ServerLevel level, ServerPlayer attacker) {
        return MainDamageTypes.kiblast(level, attacker, attacker);
    }

    // --- terrain (the KiGriefGate seam) ------------------------------------

    /** Baseline: unclaimed terrain keeps DMZ's own answer. */
    @GameTest(template = "empty")
    public static void unclaimedTerrainAllowsKiGrief(GameTestHelper helper) {
        ServerPlayer attacker = rawPlayer(helper, "unclaimed");
        var level = helper.getLevel();
        ChunkDimPos chunk = new ChunkDimPos(level, helper.absolutePos(BlockPos.ZERO));
        ClaimedChunk leftover = FTBChunksAPI.api().getManager().getChunk(chunk);
        if (leftover != null) {
            leftover.getTeamData().unclaim(commandSource(helper), chunk, false);
        }
        check(FTBChunksAPI.api().getManager().getChunk(chunk) == null,
                "the baseline chunk must be unclaimed before the assertion");
        check(gate(helper, attacker).canGrief(helper.absolutePos(BlockPos.ZERO)),
                "unclaimed terrain must stay griefable");
        helper.succeed();
    }

    /** Flag-driven rule: a claim whose ki-grief flag is off stops every attacker. */
    @GameTest(template = "empty")
    public static void claimedTerrainDeniedWhenKiGriefDisabled(GameTestHelper helper) {
        ServerPlayer attacker = rawPlayer(helper, "denied");
        Team team = claimHere(helper);
        team.setProperty(ClaimProperties.KI_GRIEF, false);
        check(!gate(helper, attacker).canGrief(helper.absolutePos(BlockPos.ZERO)),
                "a claim that forbids ki grief must deny ki grief");
        helper.succeed();
    }

    /** ...and a claim whose flag is on allows everyone, members included. */
    @GameTest(template = "empty")
    public static void claimedTerrainAllowedWhenKiGriefEnabled(GameTestHelper helper) {
        ServerPlayer attacker = rawPlayer(helper, "allowed");
        Team team = claimHere(helper);
        team.setProperty(ClaimProperties.KI_GRIEF, true);
        check(gate(helper, attacker).canGrief(helper.absolutePos(BlockPos.ZERO)),
                "a claim that allows ki grief must allow ki grief");
        helper.succeed();
    }

    /**
     * The point of issue #6: ki follows its own team flag, not FTB Chunks'
     * explosion flag - both directions inside one claim, so a team can mix
     * the two settings either way.
     */
    @GameTest(template = "empty")
    public static void kiGriefFlagIndependentOfExplosionsFlag(GameTestHelper helper) {
        ServerPlayer attacker = rawPlayer(helper, "independent");
        Team team = claimHere(helper);
        team.setProperty(FTBChunksProperties.ALLOW_EXPLOSIONS, false);
        team.setProperty(ClaimProperties.KI_GRIEF, true);
        check(gate(helper, attacker).canGrief(helper.absolutePos(BlockPos.ZERO)),
                "explosions off + ki on: ki grief must still be allowed");
        team.setProperty(FTBChunksProperties.ALLOW_EXPLOSIONS, true);
        team.setProperty(ClaimProperties.KI_GRIEF, false);
        check(!gate(helper, attacker).canGrief(helper.absolutePos(BlockPos.ZERO)),
                "explosions on + ki off: ki grief must be denied");
        helper.succeed();
    }

    /** The FTB Chunks bypass permission overrides a denying claim. */
    @GameTest(template = "empty")
    public static void bypassGrantsClaimedGrief(GameTestHelper helper) {
        ServerPlayer attacker = joinedPlayer(helper, "bypass");
        Team team = claimHere(helper);
        team.setProperty(ClaimProperties.KI_GRIEF, false);
        var manager = FTBChunksAPI.api().getManager();
        manager.setBypassProtection(attacker.getUUID(), true);
        try {
            check(gate(helper, attacker).canGrief(helper.absolutePos(BlockPos.ZERO)),
                    "the FTB Chunks bypass must override a denying claim");
        } finally {
            manager.setBypassProtection(attacker.getUUID(), false);
        }
        helper.succeed();
    }

    /** The config kill switch leaves the gate at DMZ's own answer. */
    @GameTest(template = "empty")
    public static void configDisablesTerrainProtection(GameTestHelper helper) {
        ServerPlayer attacker = rawPlayer(helper, "config-off");
        Team team = claimHere(helper);
        team.setProperty(ClaimProperties.KI_GRIEF, false);
        boolean wasEnabled = ProtectionConfig.PROTECT_TERRAIN.get();
        try {
            ProtectionConfig.PROTECT_TERRAIN.set(false);
            check(gate(helper, attacker).canGrief(helper.absolutePos(BlockPos.ZERO)),
                    "with protectTerrain off the gate must keep DMZ's answer");
        } finally {
            ProtectionConfig.PROTECT_TERRAIN.set(wasEnabled);
        }
        helper.succeed();
    }

    // --- entities (the LivingAttackEvent seam) -----------------------------

    /** Player victims follow the claim's allowPVP flag - FTB's own PvP rule. */
    @GameTest(template = "empty")
    public static void kiDamageToPlayerDeniedWhenPvpDisabled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer victim = rawPlayer(helper, "victim-pvp-off");
        ServerPlayer attacker = rawPlayer(helper, "attacker-pvp-off");
        positionAtStructureOrigin(helper, victim);
        Team team = claimHere(helper);
        team.setProperty(FTBChunksProperties.ALLOW_PVP, false);

        LivingAttackEvent event = runAttack(victim, kiSource(level, attacker));
        check(event.isCanceled(),
                "ki damage to a player must be denied when the claim forbids PVP");
        helper.succeed();
    }

    /** ...and lands when the claim allows it. */
    @GameTest(template = "empty")
    public static void kiDamageToPlayerAllowedWhenPvpEnabled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer victim = rawPlayer(helper, "victim-pvp-on");
        ServerPlayer attacker = rawPlayer(helper, "attacker-pvp-on");
        positionAtStructureOrigin(helper, victim);
        Team team = claimHere(helper);
        team.setProperty(FTBChunksProperties.ALLOW_PVP, true);

        LivingAttackEvent event = runAttack(victim, kiSource(level, attacker));
        check(!event.isCanceled(),
                "ki damage to a player must land when the claim allows PVP");
        helper.succeed();
    }

    /**
     * Mob victims follow the membership rule: an outsider's ki cannot hurt
     * mobs inside a claim. The only test that POSTS to the event bus - the
     * denial runs at HIGHEST, before this mod's own subscriber could be
     * skipped, proving registration without handing raw players to the
     * staged mods' other attack listeners.
     */
    @GameTest(template = "empty")
    public static void kiDamageToMobByOutsiderDenied(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer outsider = rawPlayer(helper, "outsider");
        claimHere(helper);
        Zombie victim = new Zombie(level);
        positionAtStructureOrigin(helper, victim);

        LivingAttackEvent event = new LivingAttackEvent(
                victim, kiSource(level, outsider), KI_DAMAGE);
        MinecraftForge.EVENT_BUS.post(event);
        check(event.isCanceled(),
                "ki damage to a mob by an outsider must be denied in a claim (posting this proves the listener is registered)");
        helper.succeed();
    }

    /** The claim's own members may ki-farm mobs inside their claim. */
    @GameTest(template = "empty")
    public static void kiDamageToMobByMemberAllowed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer member = rawPlayer(helper, "member");
        Team team = claimHere(helper);
        ((AbstractTeamBase) team).addMember(member.getUUID(), TeamRank.MEMBER);
        Zombie victim = new Zombie(level);
        positionAtStructureOrigin(helper, victim);

        LivingAttackEvent event = runAttack(victim, kiSource(level, member));
        check(!event.isCanceled(),
                "the claim's own members may ki-farm mobs inside their claim");
        helper.succeed();
    }

    /** Non-DMZ damage is never this mod's business, claims or not. */
    @GameTest(template = "empty")
    public static void nonKiDamageInClaimUntouched(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Zombie victim = new Zombie(level);
        positionAtStructureOrigin(helper, victim);
        Team team = claimHere(helper);
        team.setProperty(FTBChunksProperties.ALLOW_PVP, false);

        LivingAttackEvent event = runAttack(victim, victim.damageSources().generic());
        check(!event.isCanceled(),
                "vanilla damage must pass through even inside a claim with PVP off");
        helper.succeed();
    }

    /** The config kill switch for the entity half. */
    @GameTest(template = "empty")
    public static void configDisablesEntityProtection(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer victim = rawPlayer(helper, "victim-config-off");
        ServerPlayer attacker = rawPlayer(helper, "attacker-config-off");
        positionAtStructureOrigin(helper, victim);
        Team team = claimHere(helper);
        team.setProperty(FTBChunksProperties.ALLOW_PVP, false);
        boolean wasEnabled = ProtectionConfig.PROTECT_ENTITIES.get();
        try {
            ProtectionConfig.PROTECT_ENTITIES.set(false);
            LivingAttackEvent event = runAttack(victim, kiSource(level, attacker));
            check(!event.isCanceled(),
                    "with protectEntities off ki damage must land even in a claiming claim");
        } finally {
            ProtectionConfig.PROTECT_ENTITIES.set(wasEnabled);
        }
        helper.succeed();
    }
}

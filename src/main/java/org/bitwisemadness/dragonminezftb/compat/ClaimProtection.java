package org.bitwisemadness.dragonminezftb.compat;

import dev.ftb.mods.ftbchunks.api.ChunkTeamData;
import dev.ftb.mods.ftbchunks.api.ClaimedChunk;
import dev.ftb.mods.ftbchunks.api.FTBChunksAPI;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.bitwisemadness.dragonminezftb.config.ProtectionConfig;

/**
 * The claim rules (issue #1): everything FTB Chunks decides about a position
 * or a victim, in one place, consulted by the DMZ gate mixin (terrain) and
 * the {@code LivingAttackEvent} handler (entities).
 *
 * <p><b>Terrain</b> ({@link #mayGrief}) is <em>flag-driven</em>, not
 * membership-driven (owner ruling): this mod's own ki-grief team property
 * ({@link ClaimProperties#KI_GRIEF}, issue #6) decides for <em>everyone</em>
 * - the claim's own members included - and FTB Chunks' bypass permission is
 * the admin escape hatch. The property is deliberately independent of FTB
 * Chunks' "explosions can damage terrain" flag, so a team can allow TNT and
 * creeper damage while forbidding ki, or the reverse. DMZ's own gates
 * (gamerules, structure boxes) run before ours; this rule only ever adds a
 * denial.</p>
 *
 * <p><b>Entities</b> ({@link #mayDamage}) keys off the <em>victim's</em>
 * position, because that is where the damage lands: player victims follow
 * FTB Chunks' own {@code allowPVP} flag (an exact mapping), while mob victims
 * use the membership rule - FTB Chunks exposes no "damage mobs" flag
 * ({@code allowMobGriefing} semantically gates mobs damaging terrain, not
 * mobs being hurt), so a mob may be ki-farmed inside a claim by its members
 * and their allies only. <b>Judgment call flagged in issue #1</b>; switch to
 * {@code allowMobGriefing} if the owner prefers the flag mapping.</p>
 *
 * <p>FTB's <em>global</em> PvP mode ({@code dev.ftb.mods.ftbchunks.data.PvPMode})
 * is not public API and is deliberately not consulted - the per-claim flag
 * governs (documented limitation, issue #1).</p>
 */
public final class ClaimProtection {

    private ClaimProtection() {
    }

    /**
     * Whether a ki blast may break the block at {@code pos}: config gates,
     * then unclaimed -> allow, bypass -> allow, otherwise the team's
     * ki-grief property decides ({@link ClaimProperties#KI_GRIEF}).
     *
     * @param level    the server level being griefed
     * @param pos      the block position the gate is asking about
     * @param attacker the entity the blast belongs to (may be null)
     * @return {@code true} when the break is allowed to proceed
     */
    public static boolean mayGrief(ServerLevel level, BlockPos pos, Entity attacker) {
        if (!ProtectionConfig.ENABLED.get() || !ProtectionConfig.PROTECT_TERRAIN.get()) {
            return true;
        }
        ClaimedChunk claim = claimAt(level, pos);
        if (claim == null) {
            return true;
        }
        if (attacker != null && FTBChunksAPI.api().getManager().getBypassProtection(attacker.getUUID())) {
            return true;
        }
        Boolean allowed = claim.getTeamData().getTeam().getProperty(ClaimProperties.KI_GRIEF);
        return !Boolean.FALSE.equals(allowed);
    }

    /**
     * Whether a ki attack may damage {@code victim}: config gates, then the
     * claim at the victim's position decides via {@link ChunkTeamData} - the
     * PvP flag for players, membership (or allyship) of the attacking entity
     * for everything else.
     *
     * @param victim   the entity being damaged
     * @param attacker the entity the damage source points at (may be null)
     * @return {@code true} when the damage may land
     */
    public static boolean mayDamage(LivingEntity victim, Entity attacker) {
        if (!ProtectionConfig.ENABLED.get() || !ProtectionConfig.PROTECT_ENTITIES.get()) {
            return true;
        }
        if (!(victim.level() instanceof ServerLevel level)) {
            return true;
        }
        ClaimedChunk claim = claimAt(level, victim.blockPosition());
        if (claim == null) {
            return true;
        }
        if (attacker != null && FTBChunksAPI.api().getManager().getBypassProtection(attacker.getUUID())) {
            return true;
        }
        ChunkTeamData team = claim.getTeamData();
        if (victim instanceof Player) {
            return team.allowPVP();
        }
        if (attacker == null) {
            return false;
        }
        UUID id = attacker.getUUID();
        return team.isTeamMember(id) || team.isAlly(id);
    }

    /** The claim covering {@code pos}, or null when FTB Chunks has no manager yet (early startup) or the chunk is unclaimed. */
    private static ClaimedChunk claimAt(ServerLevel level, BlockPos pos) {
        if (!FTBChunksAPI.api().isManagerLoaded()) {
            return null;
        }
        return FTBChunksAPI.api().getManager().getChunk(new ChunkDimPos(level, pos));
    }
}

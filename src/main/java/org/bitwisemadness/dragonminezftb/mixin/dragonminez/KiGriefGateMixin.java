package org.bitwisemadness.dragonminezftb.mixin.dragonminez;

import com.dragonminez.common.compat.WorldGuardCompat;
import com.dragonminez.common.init.MainGameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.bitwisemadness.dragonminezftb.compat.ClaimProtection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The one hook claim protection needs in DragonMine Z (issue #1): DMZ's
 * terrain pipeline consults {@code KiGriefGate.canGrief(BlockPos)} per block
 * inside {@code KiTerrainDestruction$Job.visitSection}, after its own
 * gamerule and structure-box checks, and its final step is a static
 * delegation to {@link WorldGuardCompat#canGrief}. This mixin wraps that
 * delegation: DMZ's answer (structure boxes and any WorldGuard region) still
 * stands, and the FTB Chunks claim rule is ANDed onto it - a claim denial
 * turns the gate's {@code false} and the block is skipped while the rest of
 * the blast continues.
 *
 * <p>The redirect shape mirrors quick-loot's proven {@code KiTerrainJobMixin}
 * in the same toolchain (ForgeGradle 6 + Mixin 0.8.5 AP): the annotation
 * processor resolves {@code canGrief} against the target class and passes the
 * mod-class call through the refmap unchanged, which it refuses to do for a
 * descriptor-less {@code @Inject} into a non-Minecraft class. The target is a
 * class literal rather than a string because DragonMine Z is a mandatory
 * dependency here ({@code mods.toml}) - quick-loot's string target exists
 * only because its DMZ dependency is optional. No injection conflict with
 * quick-loot: that mod redirects {@code KiTerrainDestruction$Job.setBlock},
 * a different class.</p>
 */
@Mixin(value = MainGameRules.KiGriefGate.class)
public abstract class KiGriefGateMixin {

    /**
     * Appends the claim rule to DMZ's per-block grief decision. Runs only
     * when DMZ itself would allow the grief (the null-level and
     * structure-box checks return before this call), so the claim rule can
     * only ever add a denial.
     *
     * @param level  the level DMZ was asked about
     * @param pos    the block position the gate is checking
     * @param source the entity the blast belongs to
     * @return whether the break is allowed to proceed
     */
    @Redirect(
            remap = false,
            method = "canGrief",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/dragonminez/common/compat/WorldGuardCompat;canGrief"
                            + "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                            + "Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean dragonminezftb$claimCheck(Level level, BlockPos pos, Entity source) {
        if (!WorldGuardCompat.canGrief(level, pos, source)) {
            return false;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return true;
        }
        return ClaimProtection.mayGrief(serverLevel, pos, source);
    }
}

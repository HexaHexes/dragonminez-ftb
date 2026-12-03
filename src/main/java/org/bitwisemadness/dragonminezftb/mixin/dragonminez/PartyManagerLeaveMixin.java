package org.bitwisemadness.dragonminezftb.mixin.dragonminez;

import com.dragonminez.common.quest.PartyManager;
import net.minecraft.server.level.ServerPlayer;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;
import org.bitwisemadness.dragonminezftb.party.PartyBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels DMZ's whole party-leave flow for a player while that player's
 * own login window is open (issues #14, #15 and #19).
 *
 * <p>The pack's character-slot mod calls {@code PartyManager.leaveParty}
 * from its {@code PlayerLoggedInEvent} handler as a character-state
 * reset. Issue #15 already refuses the FTB eviction at the facade, but
 * this method still ran its DMZ-side half - the "left your party"
 * broadcast, {@code clearPartyState} on the actor (leaving DMZ's party
 * screen desynced from FTB) and the scoreboard cleanup. Under the
 * FTB-authority ruling the entire reset is suppressed instead: FTB is
 * the source of truth, and DMZ must follow it, not wipe its mirror of
 * it.</p>
 *
 * <p>The guard keys off {@link PartyBridge#loginWindowPlayer}, which the
 * bridge opens at {@code HIGHEST} and closes at {@code LOWEST} around
 * the login dispatch, so explicit operations ({@code /party leave},
 * kick, invite flows) and removals of other players are untouched. The
 * class-literal target and {@code remap = false} follow {@code
 * docs/mixin-rules.md} and {@code PartySavedDataMixin}'s precedent: DMZ
 * is a mandatory dependency, and mod-class members keep their names in
 * production.</p>
 */
@Mixin(value = PartyManager.class)
public final class PartyManagerLeaveMixin {

    @Inject(
            method = "leaveParty(Lnet/minecraft/server/level/ServerPlayer;Z)V",
            remap = false,
            at = @At("HEAD"),
            cancellable = true)
    private static void dragonminezftb$blockLoginWindowReset(ServerPlayer player, boolean flag, CallbackInfo ci) {
        if (player != null && player.getUUID().equals(PartyBridge.loginWindowPlayer)) {
            DragonMineZFtb.LOGGER.warn("[bridge] suppressed DMZ party reset for {} during their login window "
                    + "(FTB is the authority for team membership)", player.getGameProfile().getName());
            ci.cancel();
        }
    }
}

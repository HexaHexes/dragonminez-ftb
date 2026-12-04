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
 * Cancels DMZ's party-leave flow for a player in two cases (issues #14,
 * #15, #19): while that player's own login window is open, or whenever
 * the call originates from the pack's character-slot mod
 * ({@code com.inmopx.dmzcharacterslots}) - a character switch may happen
 * outside the login window too, and it must never reset the player's
 * FTB team (maintainer ruling).
 *
 * <p>The character-slot mod calls {@code PartyManager.leaveParty} as a
 * character-state reset. Issue #15 already refuses the FTB eviction at
 * the facade, but this method still ran its DMZ-side half - the "left
 * your party" broadcast, {@code clearPartyState} on the actor (leaving
 * DMZ's party screen desynced from FTB) and the scoreboard cleanup.
 * Under the FTB-authority ruling the entire reset is suppressed instead:
 * FTB is the source of truth, and DMZ must follow it, not wipe its
 * mirror of it.</p>
 *
 * <p>The login-window half keys off {@link PartyBridge#loginWindowPlayer},
 * which the bridge opens at {@code HIGHEST} and closes at {@code LOWEST}
 * around the login dispatch; the character-slot half walks the call
 * stack for the mod's package (leaveParty is rare, so the walk is
 * cheap). Explicit operations ({@code /party leave}, kick, invite flows)
 * carry no such frames and are untouched. The class-literal target and
 * {@code remap = false} follow {@code docs/mixin-rules.md} and {@code
 * PartySavedDataMixin}'s precedent: DMZ is a mandatory dependency, and
 * mod-class members keep their names in production.</p>
 */
@Mixin(value = PartyManager.class)
public final class PartyManagerLeaveMixin {

    /** The character-slot mod whose resets must never touch the party. */
    private static final String CHARACTER_SLOT_PACKAGE = "com.inmopx.dmzcharacterslots";

    @Inject(
            method = "leaveParty(Lnet/minecraft/server/level/ServerPlayer;Z)V",
            remap = false,
            at = @At("HEAD"),
            cancellable = true)
    private static void dragonminezftb$blockLoginWindowReset(ServerPlayer player, boolean flag, CallbackInfo ci) {
        if (player == null) {
            return;
        }
        boolean loginWindow = player.getUUID().equals(PartyBridge.loginWindowPlayer);
        if (loginWindow || isCharacterSlotCall()) {
            DragonMineZFtb.LOGGER.warn("[bridge] suppressed DMZ party reset for {} ({}) "
                    + "(FTB is the authority for team membership)",
                    player.getGameProfile().getName(),
                    loginWindow ? "login window" : "character-slot switch");
            ci.cancel();
        }
    }

    /** Whether the character-slot mod is on the current call stack. */
    private static boolean isCharacterSlotCall() {
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            if (frame.getClassName().startsWith(CHARACTER_SLOT_PACKAGE)) {
                return true;
            }
        }
        return false;
    }
}

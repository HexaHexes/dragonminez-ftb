package com.inmopx.dmzcharacterslots;

import com.dragonminez.common.quest.PartyManager;
import net.minecraft.server.level.ServerPlayer;

/**
 * Simulates the character-slot mod's party-reset call shape (issue #19):
 * the bridge suppresses {@code leaveParty} whenever this package sits on
 * the call stack, so the test drives the real method through a caller in
 * the mod's own namespace without depending on the mod itself - the same
 * simulate-the-mechanism pattern this repo's tests use for Apotheosis
 * and the other integration targets.
 */
public final class CharacterSwitchSimulator {

    private CharacterSwitchSimulator() {
    }

    /** The character-slot reset: {@code leaveParty} from inside its own package. */
    public static void resetParty(ServerPlayer player) {
        PartyManager.leaveParty(player, false);
    }
}

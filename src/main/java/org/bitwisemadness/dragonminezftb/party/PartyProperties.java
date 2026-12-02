package org.bitwisemadness.dragonminezftb.party;

import dev.ftb.mods.ftbteams.api.event.TeamCollectPropertiesEvent;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import dev.ftb.mods.ftbteams.api.property.BooleanProperty;
import net.minecraft.resources.ResourceLocation;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;

/**
 * This mod's FTB Teams property: DMZ's party PvP flag.
 *
 * <p>DMZ's {@code pvpEnabled} means <em>friendly fire between party
 * members</em> - deliberately NOT FTB Chunks' {@code ALLOW_PVP} (claim
 * PvP): same-looking boolean, different semantics, and conflating them
 * would make claim settings silently rewrite party rules. The property
 * therefore lives under this mod's namespace and is registered through
 * {@link TeamEvent#COLLECT_PROPERTIES}, which FTB Teams fires per team
 * property collection (at team construction - well after mod
 * construction, where {@link #register()} runs).</p>
 *
 * <p>Default {@code false} mirrors DMZ's native {@code createParty},
 * which starts parties with friendly fire off.</p>
 */
public final class PartyProperties {

    /** DMZ party friendly-fire flag, persisted on the FTB team. */
    public static final BooleanProperty PARTY_PVP =
            new BooleanProperty(new ResourceLocation(DragonMineZFtb.MOD_ID, "party_pvp"), false);

    private static boolean registered;

    private PartyProperties() {
    }

    /**
     * Subscribes this mod's properties to FTB Teams' collection event.
     * Idempotent; called once from the mod constructor, which FML runs
     * single-threaded, so no lock is needed.
     */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        TeamEvent.COLLECT_PROPERTIES.register(PartyProperties::collect);
    }

    private static void collect(TeamCollectPropertiesEvent event) {
        event.add(PARTY_PVP);
    }
}

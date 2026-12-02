package org.bitwisemadness.dragonminezftb.compat;

import dev.ftb.mods.ftbteams.api.event.TeamCollectPropertiesEvent;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import dev.ftb.mods.ftbteams.api.property.BooleanProperty;
import net.minecraft.resources.ResourceLocation;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;

/**
 * This mod's claim-side FTB Teams property: whether ki may grief terrain
 * inside the team's claimed chunks (issue #6).
 *
 * <p>Deliberately its own flag rather than FTB Chunks'
 * {@code ALLOW_EXPLOSIONS}: a team can now allow TNT and creeper terrain
 * damage while forbidding ki, or the reverse - the two were conflated
 * until issue #6. Default {@code true} matches the behaviour shipped with
 * issue #1, where the explosions flag decided and allowed griefing out of
 * the box.</p>
 *
 * <p>Registered through {@link TeamEvent#COLLECT_PROPERTIES}, which FTB
 * Teams fires per team property collection (at team construction - well
 * after mod construction, where {@link #register()} runs). The label and
 * tooltip live in {@code assets/dragonminez_ftb/lang/en_us.json} under
 * {@code ftbteamsconfig.dragonminez_ftb.*}, the key scheme FTB Teams'
 * settings screen resolves.</p>
 */
public final class ClaimProperties {

    /** Whether ki blasts may damage terrain in this team's claimed chunks. */
    public static final BooleanProperty KI_GRIEF =
            new BooleanProperty(new ResourceLocation(DragonMineZFtb.MOD_ID, "ki_grief"), true);

    private static boolean registered;

    private ClaimProperties() {
    }

    /**
     * Subscribes this mod's claim properties to FTB Teams' collection
     * event. Idempotent; called once from the mod constructor, which FML
     * runs single-threaded, so no lock is needed.
     */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        TeamEvent.COLLECT_PROPERTIES.register(ClaimProperties::collect);
    }

    private static void collect(TeamCollectPropertiesEvent event) {
        event.add(KI_GRIEF);
    }
}

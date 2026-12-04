package org.bitwisemadness.dragonminezftb.compat;

import dev.ftb.mods.ftbteams.api.event.TeamCollectPropertiesEvent;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import dev.ftb.mods.ftbteams.api.property.BooleanProperty;
import net.minecraft.resources.ResourceLocation;

/**
 * Whether ki blasts may damage terrain inside the team's claimed chunks
 * (issues #6 and #17).
 *
 * <p>Registered under the {@code ftbchunks} namespace so the FTB Teams
 * settings screen files it into the FTB Chunks section - the screen keys
 * its subgroups on the property id's namespace - and labelled
 * "Allow Ki Griefing Actions" to match FTB Chunks' own {@code Allow ...}
 * naming. Still deliberately its own flag rather than FTB Chunks'
 * {@code ALLOW_EXPLOSIONS}: a team can allow TNT and creeper terrain
 * damage while forbidding ki, or the reverse (issue #6).</p>
 *
 * <p>Default {@code false} (issue #17): griefing is opt-in. Registered
 * through {@link TeamEvent#COLLECT_PROPERTIES}, which FTB Teams fires per
 * team property collection (at team construction - well after mod
 * construction, where {@link #register()} runs). The label and tooltip
 * live in {@code assets/dragonminez_ftb/lang/en_us.json} under
 * {@code ftbteamsconfig.ftbchunks.*}.</p>
 */
public final class ClaimProperties {

    /** Whether ki blasts may damage terrain in this team's claimed chunks. */
    public static final BooleanProperty KI_GRIEF =
            new BooleanProperty(new ResourceLocation("ftbchunks", "ki_grief"), false);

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

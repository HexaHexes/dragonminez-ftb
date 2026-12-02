package org.bitwisemadness.dragonminezftb.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Server config for the claim-protection feature (issue #1): whether ki
 * terrain destruction and ki damage consult FTB Chunks claims at all, and
 * which half does. The per-claim rules themselves live in
 * {@link org.bitwisemadness.dragonminezftb.compat.ClaimProtection} - these
 * keys are only the on/off switches, so a server can restore fully vanilla
 * DragonMine Z behaviour with one value.
 *
 * <p>Registered as a SERVER config in the mod constructor; the GameTest run
 * flips these values directly, which is why {@code GameTestServerFixes}
 * drops the night-config file watch first (the autosave/reload race would
 * otherwise revert a flip mid-test).</p>
 */
public final class ProtectionConfig {

    private ProtectionConfig() {
    }

    /** Master switch for both halves of the feature. */
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    /** The {@code KiGriefGate.canGrief} rule: claims decide ki terrain destruction. */
    public static final ForgeConfigSpec.BooleanValue PROTECT_TERRAIN;

    /** The {@code LivingAttackEvent} rule: claims decide ki damage to entities. */
    public static final ForgeConfigSpec.BooleanValue PROTECT_ENTITIES;

    /** The built spec, handed to Forge's config loader. */
    public static final ForgeConfigSpec SPEC;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("FTB Chunks claim protection (issue #1).").push("claims");
        ENABLED = builder.define("enabled", true);
        PROTECT_TERRAIN = builder.define("protectTerrain", true);
        PROTECT_ENTITIES = builder.define("protectEntities", true);
        builder.pop();
        SPEC = builder.build();
    }
}

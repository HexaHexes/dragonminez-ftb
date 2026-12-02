package org.bitwisemadness.dragonminezftb.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Server config for the FTB Teams party bridge (issue #2): DMZ's party
 * system reads and writes FTB Teams instead of its native
 * {@code dragonminez_parties} storage.
 *
 * <p>Registered under its own file name
 * ({@code dragonminez_ftb-party-server.toml}) so the claim-protection
 * config keeps its own file and both stay independently reloadable.</p>
 */
public final class PartyBridgeConfig {

    /** Master switch: off = DMZ's native party storage behaves as shipped. */
    public static final ForgeConfigSpec.BooleanValue BRIDGE_PARTIES;

    /** One-shot, id-preserving import of native parties at server start. */
    public static final ForgeConfigSpec.BooleanValue MIGRATE_NATIVE_PARTIES;

    public static final ForgeConfigSpec SPEC;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        BRIDGE_PARTIES = builder
                .comment("Master switch for the FTB Teams party bridge.",
                        "Off = DMZ's native party storage behaves exactly as shipped.")
                .define("bridgeParties", true);
        MIGRATE_NATIVE_PARTIES = builder
                .comment("One-shot, id-preserving import of native DMZ parties",
                        "into FTB Teams at server start. Ids already present in",
                        "FTB Teams are skipped, so the import is idempotent.")
                .define("migrateNativeParties", true);
        SPEC = builder.build();
    }

    private PartyBridgeConfig() {
    }
}

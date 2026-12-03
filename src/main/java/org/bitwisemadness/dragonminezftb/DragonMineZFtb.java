package org.bitwisemadness.dragonminezftb;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.bitwisemadness.dragonminezftb.compat.ClaimProperties;
import org.bitwisemadness.dragonminezftb.config.PartyBridgeConfig;
import org.bitwisemadness.dragonminezftb.config.ProtectionConfig;
import org.bitwisemadness.dragonminezftb.party.PartyProperties;
import org.bitwisemadness.dragonminezftb.party.PartySync;
import org.slf4j.Logger;

/**
 * DragonMine Z: FTB Support - the mod entry point.
 *
 * <p>The mod ships two integrations, each gated behind the mandatory
 * dependencies declared in {@code mods.toml} (DragonMine Z, FTB Chunks, FTB
 * Teams - without them there is nothing to integrate with): claim protection
 * for ki destruction and attacks (issue #1), and the FTB Teams bridge that
 * backs DragonMine Z's party system. This class carries the identity
 * constants every other class references and registers the server config;
 * feature wiring (event subscribers, the DMZ mixin) lives in its own
 * classes.</p>
 */
@Mod(DragonMineZFtb.MOD_ID)
public final class DragonMineZFtb {

    public static final String MOD_ID = "dragonminez_ftb";
    public static final Logger LOGGER = LogUtils.getLogger();

    /**
     * The context is injected by FML rather than fetched through
     * {@code ModLoadingContext.get()} - that accessor is deprecated for
     * removal since 1.21.1 (CodeQL flags it on sight), and the injected
     * instance reaches the very same {@code registerConfig} without it
     * (quick-loot's pattern on this line).
     */
    public DragonMineZFtb(FMLJavaModLoadingContext context) {
        context.registerConfig(ModConfig.Type.SERVER, ProtectionConfig.SPEC);
        context.registerConfig(ModConfig.Type.SERVER, PartyBridgeConfig.SPEC,
                "dragonminez_ftb-party-server.toml");
        PartyProperties.register();
        ClaimProperties.register();
        PartySync.register();
        LOGGER.info("DragonMine Z: FTB Support initialized");
    }
}

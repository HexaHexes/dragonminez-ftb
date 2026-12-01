package org.bitwisemadness.dragonminezftb;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * DragonMine Z: FTB Support - the mod entry point.
 *
 * <p>The mod ships two integrations, each gated behind the mandatory
 * dependencies declared in {@code mods.toml} (DragonMine Z, FTB Chunks, FTB
 * Teams - without them there is nothing to integrate with): claim protection
 * for ki destruction and attacks, and the FTB Teams bridge that backs DragonMine
 * Z's party system. Feature wiring (config, event bus subscribers, the DMZ
 * mixin) lands with each feature; this class only carries the identity
 * constants every other class references.</p>
 */
@Mod(DragonMineZFtb.MOD_ID)
public final class DragonMineZFtb {

    public static final String MOD_ID = "dragonminez_ftb";
    public static final Logger LOGGER = LogUtils.getLogger();

    public DragonMineZFtb() {
        LOGGER.info("DragonMine Z: FTB Support initialized");
    }
}

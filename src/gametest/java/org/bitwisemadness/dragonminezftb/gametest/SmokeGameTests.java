package org.bitwisemadness.dragonminezftb.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;

/**
 * Smoke test: proves the mod loads beside its mandatory dependencies (DragonMine
 * Z, FTB Chunks, FTB Teams - staged into the run by {@code gametestMods}) and
 * the GameTest harness resolves the empty structure template.
 *
 * <p>Keep the {@code expectedTests} count in {@code build.gradle} in sync with
 * the number of {@code @GameTest} methods across this source set, or the
 * harness fails the run.</p>
 */
@GameTestHolder(DragonMineZFtb.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SmokeGameTests {

    private SmokeGameTests() {
    }

    /** The mod is loaded and the empty structure template resolves. */
    @GameTest(template = "empty")
    public static void mod_loads(GameTestHelper helper) {
        helper.succeed();
    }
}

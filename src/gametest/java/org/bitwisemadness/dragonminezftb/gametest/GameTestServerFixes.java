package org.bitwisemadness.dragonminezftb.gametest;

import com.electronwill.nightconfig.core.file.FileWatcher;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Paths;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.Services;
import net.minecraft.server.players.GameProfileCache;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;

/**
 * GameTestServer environment fixes. This class lives only in the gametest
 * source set (the jar packages main alone) but registers like any other
 * subscriber, because the dev runs join both source sets into the mod.
 *
 * <p>Vanilla's {@code GameTestServer} boots with {@code NO_SERVICES} - a
 * {@link Services} whose profile cache is {@code null} by design, since a
 * headless test run never resolves game profiles. Staged mods (FTB Teams'
 * name lookups among them) dereference {@code server.getProfileCache()}
 * unconditionally, so this handler runs at {@link EventPriority#HIGHEST}
 * and swaps in a real, empty profile cache. {@code GameProfileCache.get(UUID)}
 * is a pure map lookup (miss yields an empty {@code Optional}), so the
 * still-null profile repository underneath is never touched.</p>
 *
 * <p>Every config {@code set()} autosaves and the night-config watcher
 * reloads on its own thread: a reload whose file read straddles the server
 * thread's next set replaces the in-memory values with file content,
 * reverting whichever gate a test just flipped - the lost-update storm that
 * failed batches of unrelated tests on CI (neoforge-mod-template#116). A
 * GameTest run only ever touches config from the server thread, so removing
 * the watch makes memory the single writer; production keeps live reload
 * because this class ships only in the gametest source set.</p>
 */
@Mod.EventBusSubscriber(modid = DragonMineZFtb.MOD_ID)
public final class GameTestServerFixes {

    private GameTestServerFixes() {
    }

    /** Gives a profile-cache-less GameTestServer the cache staged mods assume. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        if (server.getProfileCache() != null) {
            return;
        }
        try {
            Field services = MinecraftServer.class.getDeclaredField("services");
            services.setAccessible(true);
            Services current = (Services) services.get(server);
            services.set(server, new Services(
                    current.sessionService(),
                    current.servicesKeySet(),
                    current.profileRepository(),
                    new GameProfileCache(current.profileRepository(), new File("usercache.json"))));
        } catch (ReflectiveOperationException reflectionFailure) {
            throw new IllegalStateException(
                    "GameTest profile-cache setup failed - staged mods assume a real server",
                    reflectionFailure);
        }
    }

    /** Drops the live-reload watches on this mod's server configs before the first test tick. */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        FileWatcher.defaultInstance().removeWatch(
                Paths.get("./world/serverconfig/dragonminez_ftb-server.toml"));
        FileWatcher.defaultInstance().removeWatch(
                Paths.get("./world/serverconfig/dragonminez_ftb-party-server.toml"));
    }
}

package org.bitwisemadness.dragonminezftb.mixin.dragonminez;

import com.dragonminez.server.world.data.PartySavedData;
import net.minecraft.server.MinecraftServer;
import org.bitwisemadness.dragonminezftb.config.PartyBridgeConfig;
import org.bitwisemadness.dragonminezftb.party.PartyBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The single hook the FTB Teams party bridge (issue #2) needs: DMZ's
 * entire party surface funnels through {@code PartySavedData.get(server)}
 * (verified call-site by call-site), so swapping that return value moves
 * every party read and write onto FTB Teams while the config switch is
 * on. With {@code bridgeParties=false} this mixin leaves the native
 * result untouched - the clean kill switch.
 *
 * <p>{@code @Inject} at {@code RETURN} rather than the design's
 * {@code @ModifyReturnValue}: MixinExtras is not shipped by Forge
 * 1.20.1 (it is a NeoForge library - only {@code mixinextras-neoforge}
 * exists in this build's caches), and a cancellable return injection is
 * behaviourally identical for a single swap.</p>
 *
 * <p>{@code remap=false} because the target is DragonMine Z's own
 * method - mod-class members keep their names in production - and the
 * annotation processor refuses to map injection points it cannot find
 * obfuscation data for (the exact lesson from this repo's issue #1).
 * The class-literal target follows {@code docs/mixin-rules.md}: DragonMine
 * Z is a mandatory dependency here, so the annotation processor can
 * resolve the class (quick-loot's string target exists only because its
 * DMZ dependency is optional).</p>
 */
@Mixin(value = PartySavedData.class)
public final class PartySavedDataMixin {

    @Inject(
            method = "get",
            remap = false,
            at = @At("RETURN"),
            cancellable = true)
    private static void dragonminezftb$bridgeToTeams(MinecraftServer server,
            CallbackInfoReturnable<PartySavedData> callback) {
        if (PartyBridgeConfig.BRIDGE_PARTIES.get()) {
            callback.setReturnValue(PartyBridge.facadeFor(server));
        }
    }
}

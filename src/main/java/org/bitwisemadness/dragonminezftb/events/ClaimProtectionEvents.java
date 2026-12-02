package org.bitwisemadness.dragonminezftb.events;

import com.dragonminez.common.init.MainDamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.bitwisemadness.dragonminezftb.DragonMineZFtb;
import org.bitwisemadness.dragonminezftb.compat.ClaimProtection;

/**
 * The entity half of claim protection (issue #1): DMZ's ki damage reaches
 * victims through the normal {@code LivingEntity.hurt} pipeline with DMZ's
 * own damage sources ({@code MainDamageTypes.kiblast} / {@code strikeAttack}),
 * so one {@code LivingAttackEvent} listener covers every ki attack - blasts,
 * strikes and the techniques built on them - without touching DMZ.
 *
 * <p>Runs at {@link EventPriority#HIGHEST}: a denied attack is cancelled
 * before any other mod's listener sees it, so DMZ's own combat listeners
 * (evasion, counters) never process an attack that cannot land. Non-DMZ
 * damage passes straight through - vanilla combat is never this mod's
 * business.</p>
 */
@Mod.EventBusSubscriber(modid = DragonMineZFtb.MOD_ID)
public final class ClaimProtectionEvents {

    private ClaimProtectionEvents() {
    }

    /** Cancels DMZ ki damage that a claim forbids. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(LivingAttackEvent event) {
        DamageSource source = event.getSource();
        if (!MainDamageTypes.isKiblastDamage(source) && !MainDamageTypes.isStrikeAttackDamage(source)) {
            return;
        }
        Entity attacker = source.getEntity();
        if (attacker == null) {
            attacker = source.getDirectEntity();
        }
        if (ClaimProtection.mayDamage(event.getEntity(), attacker)) {
            return;
        }
        event.setCanceled(true);
    }
}

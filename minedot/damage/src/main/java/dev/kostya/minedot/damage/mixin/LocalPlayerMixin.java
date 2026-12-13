package dev.kostya.minedot.damage.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

import dev.kostya.minedot.damage.DamageNumbers;

/** Игра сама вызывает crit(), когда твой удар критический: запоминаем цель для цифры урона. */
@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {
	@Inject(method = "crit", at = @At("HEAD"))
	private void minedot$onCrit(Entity target, CallbackInfo ci) {
		DamageNumbers.markCrit(target);
	}
}

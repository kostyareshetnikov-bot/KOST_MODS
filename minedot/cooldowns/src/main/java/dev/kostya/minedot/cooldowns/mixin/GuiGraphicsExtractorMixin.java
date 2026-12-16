package dev.kostya.minedot.cooldowns.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import dev.kostya.minedot.cooldowns.MineDoTCooldowns;

/**
 * Прячем ванильную белую полосу перезарядки на хотбаре, чтобы не было двух шкал.
 * Это только отрисовка: сама перезарядка (ItemCooldowns) не трогается.
 * В открытых меню (инвентарь, сундук) ванильная полоса остаётся — там нашей шторки нет.
 */
@Mixin(GuiGraphicsExtractor.class)
public class GuiGraphicsExtractorMixin {
	@Inject(method = "itemCooldown", at = @At("HEAD"), cancellable = true)
	private void minedot$hideVanillaCooldown(ItemStack stack, int x, int y, CallbackInfo ci) {
		if (MineDoTCooldowns.enabled && Minecraft.getInstance().gui.screen() == null) {
			ci.cancel();
		}
	}
}

package ru.slaviki.horror.wear.mixin.client;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.wear.WearInit;

@Mixin(Gui.class)
abstract class HudMixin {
	@Unique private static final ResourceLocation ICONS = WearInit.id("textures/gui/armor.png");
	@Unique private static final EquipmentSlot[] ORDER = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	@Unique
	private static int wear$row(ItemStack stack) {
		if (!(stack.getItem() instanceof ArmorItem armor)) return 7;
		var m = armor.getMaterial();
		if (m.equals(ArmorMaterials.LEATHER)) return 0;
		if (m.equals(ArmorMaterials.CHAIN)) return 1;
		if (m.equals(ArmorMaterials.IRON)) return 2;
		if (m.equals(ArmorMaterials.GOLD)) return 3;
		if (m.equals(ArmorMaterials.DIAMOND)) return 4;
		if (m.equals(ArmorMaterials.NETHERITE)) return 5;
		if (m.equals(ArmorMaterials.TURTLE)) return 6;
		return 7;
	}

	@Inject(method = "renderArmor", at = @At("HEAD"), cancellable = true)
	private static void wear$icons(GuiGraphics g, Player player, int bottom, int rows, int spacing, int left, CallbackInfo ci) {
		ci.cancel();
		int y = bottom - (rows - 1) * spacing - 10;
		for (int i = 0; i < ORDER.length; i++) {
			ItemStack stack = player.getItemBySlot(ORDER[i]);
			if (stack.isEmpty()) continue;
			int x = left + i * 10;
			g.blit(ICONS, x, y, i * 9, wear$row(stack) * 9, 9, 9, 36, 72);
			if (stack.isDamageableItem()) {
				g.fill(x, y + 8, x + 9, y + 9, 0xff211d20);
				g.fill(x, y + 8, x + Math.round(9f * stack.getBarWidth() / 13), y + 9, 0xff000000 | stack.getBarColor());
			}
			int shine = (player.tickCount / 3 + i * 3) % 24;
			if (stack.hasFoil() && shine < 7) g.fill(x + shine + 1, y + 1, x + shine + 2, y + 7, 0x90dfbaff);
		}
	}
}

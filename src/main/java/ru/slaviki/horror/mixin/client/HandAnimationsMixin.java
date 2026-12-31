package ru.slaviki.horror.mixin.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Options;
import net.minecraft.server.packs.repository.PackRepository;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Все анимации рук Hold My Items лежат в его встроенном наборе текстур. Без него руки есть, а движений нет. Fabric включает набор
 * только при самом первом запуске, и готовый options.txt сборки его терял. Включаем один раз: выключит человек сам - так и останется.
 */
@Mixin(Options.class)
public abstract class HandAnimationsMixin {
	@Shadow
	public List<String> resourcePacks;

	@Shadow
	public abstract void save();

	@Inject(method = "loadSelectedResourcePacks", at = @At("HEAD"))
	private void slaviki$handAnimations(PackRepository packs, CallbackInfo ci) {
		String pack = "holdmyitems:pack_test";
		Path done = FabricLoader.getInstance().getConfigDir().resolve("slaviki-hands.txt");
		if (!packs.isAvailable(pack) || Files.exists(done)) {
			return;
		}
		if (!resourcePacks.contains(pack)) {
			resourcePacks = new ArrayList<>(resourcePacks);
			resourcePacks.add(pack);
			save();      // сразу на диск: игру могут закрыть силой, а второй раз мы уже не включим
		}
		try {
			Files.writeString(done, "Анимации рук Hold My Items включены. Удалите файл, чтобы включить их снова.\n");
		} catch (IOException e) {
			LogUtils.getLogger().warn("Не записан {}", done, e);
		}
	}
}

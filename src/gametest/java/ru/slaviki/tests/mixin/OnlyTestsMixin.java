package ru.slaviki.tests.mixin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** -Ponly=часть имени: гонять только эти тесты, -Ptimes=N: каждый N раз своей очередью. Для разбора нестабильных сцен, приёмка гоняет всё */
@Mixin(GameTestRegistry.class)
abstract class OnlyTestsMixin {
	@Inject(method = "getAllTestFunctions", at = @At("RETURN"), cancellable = true)
	private static void slavikitests$only(CallbackInfoReturnable<Collection<TestFunction>> info) {
		String only = System.getProperty("slaviki.only");
		if (only == null) {
			return;
		}
		Pattern name = Pattern.compile(only, Pattern.CASE_INSENSITIVE);
		int times = Integer.getInteger("slaviki.times", 1);
		List<TestFunction> chosen = new ArrayList<>();
		for (TestFunction f : info.getReturnValue()) {
			if (name.matcher(f.testName()).find()) {
				for (int i = 0; i < times; i++) {
					chosen.add(new TestFunction(f.batchName() + "_" + i, f.testName() + (times > 1 ? "." + i : ""), f.structureName(), f.rotation(), f.maxTicks(), f.setupTicks(),
							f.required(), f.manualOnly(), f.maxAttempts(), f.requiredSuccesses(), f.skyAccess(), f.function()));
				}
			}
		}
		info.setReturnValue(chosen);
	}
}

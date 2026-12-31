package ru.slaviki.horror.mixin;

import java.util.Queue;
import java.util.function.BooleanSupplier;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Ошибка Minecraft 1.21.1: вышли из мира, пока он достраивается, - и «Сохранение мира» не кончается никогда.
 * Кусок, который ещё нужен генерации, при выгрузке ставит себя в ту же очередь снова, а при закрытии она разбирается
 * без предела времени. Генерация ждёт этот же поток, круг замкнут. За один проход берём только то, что уже стояло в очереди.
 */
@Mixin(ChunkMap.class)
public class ChunkMapMixin {
	@WrapOperation(method = "processUnloads", at = @At(value = "INVOKE", target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
	private Object slaviki$onePass(Queue<?> queue, Operation<Object> poll, BooleanSupplier hasTime, @Share("taken") LocalIntRef taken, @Share("limit") LocalIntRef limit) {
		if (taken.get() == 0) {
			limit.set(queue.size());
		}
		if (taken.get() >= limit.get()) {
			return null;
		}
		taken.set(taken.get() + 1);
		return poll.call(queue);
	}
}

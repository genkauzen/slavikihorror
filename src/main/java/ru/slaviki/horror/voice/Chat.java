package ru.slaviki.horror.voice;

import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Всё, что нужно от голосового чата. Настоящий - chat.ChatPlugin, в тестах подставной. */
public interface Chat {
	/** Сжатие одного голоса: внутри есть память, поэтому каждому потоку звука свой. Кадр - 960 отсчётов, 20 мс. */
	interface Codec {
		byte[] encode(short[] frame);

		short[] decode(byte[] packet);

		void close();
	}

	/** Канал, в который шлют кадры */
	interface Line {
		void send(byte[] packet);

		/** Источник переехал. Для каналов без места ничего не значит. */
		default void move(Vec3 at) {
		}

		void close();
	}

	/** Подключён ли у игрока голос: без этого он ничего не услышит */
	boolean hears(ServerPlayer player);

	Codec codec();

	/** На сколько блоков слышен обычный голос */
	default double reach() {
		return 48;
	}

	/** Звук из точки мира для одного слушателя */
	Line at(ServerLevel level, Vec3 at, float distance, UUID listener);

	/** Прямо в ухо, расстояние не важно */
	Line ear(ServerPlayer listener);

	/** Звук от игрока для тех, кто рядом с ним */
	Line around(ServerPlayer holder, float distance, Predicate<UUID> who);
}

package ru.slaviki.horror.update;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Сверяет версию мода до входа в мир. С чужой версией игра пускала, а потом выкидывала с непонятной ошибкой сети, когда рядом появлялся Intruder.
 * Старая сборка на вопрос не отвечает вовсе, это тоже ответ. Слова простым текстом: перевода в старой сборке может не быть.
 */
public final class Handshake {
	public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("slavikihorror", "version");

	private Handshake() {
	}

	public static String version() {
		return FabricLoader.getInstance().getModContainer("slavikihorror").map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	public static void init() {
		ServerLoginConnectionEvents.QUERY_START.register((handler, server, sender, synchronizer) -> sender.sendPacket(ID, PacketByteBufs.create().writeUtf(version())));
		ServerLoginNetworking.registerGlobalReceiver(ID, (server, handler, understood, buf, synchronizer, sender) -> {
			String theirs = understood ? buf.readUtf(64) : null;
			String why = refuse(version(), theirs);
			if (why != null) {
				org.slf4j.LoggerFactory.getLogger("slavikihorror/version").info("Не пустил {}: {}", handler.getUserName(), why);
				handler.disconnect(Component.literal(why));
			}
		});
	}

	/** null - версии совпали */
	static String refuse(String ours, String theirs) {
		return ours.equals(theirs) ? null : "Разные версии Slavik Horror.\nУ хозяина мира " + ours + ", у вас " + (theirs == null ? "старее" : theirs)
				+ ".\n\nОбновитесь в главном меню, кнопка слева внизу.\nUpdate from the main menu, bottom left.";
	}
}

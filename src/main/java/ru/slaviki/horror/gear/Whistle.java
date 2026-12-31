package ru.slaviki.horror.gear;

import java.util.List;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.intruder.Director;

/** Сигнальный свисток: зовёт своих без батареек и рации, слышно за 128 блоков. Двойник свистеть не умеет, но слышит всё и сам Intruder. */
public final class Whistle extends Item {
	private static final int REST = 60, BREATH = 16;
	/** Громкость звука в игре: 16 блоков на единицу */
	private static final float FAR = 8;
	private static final double HEARD = 96;
	public static final SoundEvent SOUND = Registry.register(BuiltInRegistries.SOUND_EVENT, Things.id("whistle"), SoundEvent.createVariableRangeEvent(Things.id("whistle")));
	public static final Item ITEM = Things.item("whistle", new Whistle(new Properties().stacksTo(1)));

	private Whistle(Properties properties) {
		super(properties);
	}

	static void init() {
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(ITEM));
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level any, Player player, InteractionHand hand) {
		player.startUsingItem(hand);
		player.getCooldowns().addCooldown(this, REST);
		if (any instanceof ServerLevel level && player instanceof ServerPlayer who) {
			Noise.make(level, who.getEyePosition(), who, HEARD);
			Director director = Director.of(level.getServer());
			if (director != null && director.body() == null) {
				director.rumor(who, who.position(), 8);      // его рядом нет, но в лесу запомнили, кто свистел
			}
		}
		return InteractionResultHolder.consume(player.getItemInHand(hand));
	}

	/** Горошина внутри: два тона наперебой, пока хватает дыхания */
	@Override
	public void onUseTick(Level level, LivingEntity who, ItemStack stack, int left) {
		if (!level.isClientSide && left % 2 == 0) {
			level.playSound(null, who, SOUND, SoundSource.PLAYERS, FAR, left % 4 == 0 ? 1 : .94f);
		}
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity who) {
		return BREATH;
	}

	@Override
	public UseAnim getUseAnimation(ItemStack stack) {
		return UseAnim.TOOT_HORN;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		lines.add(Component.translatable(getDescriptionId() + ".hint").withStyle(ChatFormatting.GRAY));
	}
}

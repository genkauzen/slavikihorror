package ru.slaviki.horror.home;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;

/** Две створки: угол каждой 0 (закрыта) .. 1 (WardrobeSpace.WIDE градусов). Решает сервер, клиенты плавно догоняют. */
public class WardrobeEntity extends BlockEntity {
	/** Дальше этого за створку не взяться */
	public static final double REACH = 5.5;
	/** Долей в тик: тянут рукой, щелчок, рывок снаружи */
	private static final float PULL = .2f;
	private static final float CLICK = .1f;
	private static final float BURST = .34f;
	/** Без вестей от клиента столько тиков - отпустил */
	private static final int LOST = 10;

	/** Сейчас, в прошлый тик и куда идёт */
	private final float[] angle = new float[2];
	private final float[] previous = new float[2];
	private final float[] target = new float[2];
	private final float[] speed = {CLICK, CLICK};
	private final ServerPlayer[] holder = new ServerPlayer[2];
	private final Player[] mover = new Player[2];
	private final int[] silent = new int[2];
	private final int[] creak = new int[2];
	/** Клиент: насколько дверцы прозрачны для своего игрока, 0..1 */
	private float clear;
	private float clearBefore;
	private boolean synced;

	public WardrobeEntity(BlockPos pos, BlockState state) {
		super(HomeInit.WARDROBE_ENTITY, pos, state);
	}

	public Direction facing() {
		return getBlockState().getValue(WardrobeBlock.FACING);
	}

	public float open(int side) {
		return angle[side];
	}

	public float open(int side, float partial) {
		return Mth.lerp(partial, previous[side], angle[side]);
	}

	public float clear(float partial) {
		return Mth.lerp(partial, clearBefore, clear);
	}

	/** Обе прикрыты так, что прямого взгляда нет */
	public boolean hides() {
		return angle[0] < WardrobeSpace.HIDES && angle[1] < WardrobeSpace.HIDES;
	}

	private boolean reaches(ServerPlayer player, int side) {
		return player.level() == level && player.isAlive() && !player.isSpectator()
				&& player.getEyePosition().distanceTo(WardrobeSpace.door(worldPosition, facing(), side, angle[side])) <= REACH;
	}

	/** Держит створку и тянет к want. NaN - отпустил: створка остаётся, где есть. false - нельзя: далеко или держит другой */
	public boolean pull(ServerPlayer player, int side, float want) {
		// отпустить можно и чуть отойдя, иначе створка висит на нём до LOST
		if (Float.isNaN(want)) {
			if (holder[side] != player) {
				return false;
			}
			holder[side] = null;
			target[side] = angle[side];
			return true;
		}
		if (!reaches(player, side) || holder[side] != null && holder[side] != player) {
			return false;
		}
		if (holder[side] == null) {
			player.swing(InteractionHand.MAIN_HAND);
		}
		holder[side] = player;
		mover[side] = player;
		silent[side] = 0;
		target[side] = Float.isFinite(want) ? Mth.clamp(want, 0, 1) : angle[side];
		speed[side] = PULL;
		return true;
	}

	/** Короткий щелчок: плавно настежь или до конца */
	public boolean click(ServerPlayer player, int side) {
		if (!reaches(player, side) || holder[side] != null && holder[side] != player) {
			return false;
		}
		player.swing(InteractionHand.MAIN_HAND);
		holder[side] = null;
		mover[side] = player;
		// уже идёт - щелчок разворачивает
		float from = angle[side] == target[side] ? angle[side] : target[side];
		target[side] = from < .5f ? 1 : 0;
		speed[side] = CLICK;
		return true;
	}

	/** Где встать перед дверцами и середина внутри */
	public net.minecraft.world.phys.Vec3 front() {
		return WardrobeSpace.world(worldPosition, facing(), new net.minecraft.world.phys.Vec3(1, 0, -.8));
	}

	public net.minecraft.world.phys.Vec3 middle() {
		return WardrobeSpace.world(worldPosition, facing(), new net.minecraft.world.phys.Vec3(1, WardrobeSpace.FLOOR / 16, .5));
	}

	/** Вытаскивают: обе настежь рывком */
	public void burst() {
		for (int side = 0; side < 2; side++) {
			holder[side] = null;
			mover[side] = null;
			target[side] = 1;
			speed[side] = BURST;
		}
		tick();
		// не ждём, пока угол дойдёт: выход свободен сразу
		shut(0, false);
		shut(1, false);
	}

	/** Для построек и тестов: поставить угол сразу */
	public void set(int side, float open) {
		angle[side] = previous[side] = target[side] = Mth.clamp(open, 0, 1);
		if (level != null && !level.isClientSide) {
			shut(side, angle[side] < WardrobeSpace.SOLID);
			changed();
		}
	}

	void tick() {
		if (level.isClientSide) {
			for (int side = 0; side < 2; side++) {
				previous[side] = angle[side];
				float next = angle[side] + (target[side] - angle[side]) * .6f;
				angle[side] = Math.abs(target[side] - next) < .004f ? target[side] : next;
			}
			return;
		}
		boolean changed = false;
		for (int side = 0; side < 2; side++) {
			ServerPlayer held = holder[side];
			if (held != null && (++silent[side] > LOST || held.hasDisconnected() || !reaches(held, side))) {
				holder[side] = null;
				target[side] = angle[side];
			}
			if (creak[side] > 0) {
				creak[side]--;
			}
			previous[side] = angle[side];
			float step = Mth.clamp(target[side] - angle[side], -speed[side], speed[side]);
			if (step != 0) {
				angle[side] = Math.abs(target[side] - angle[side] - step) < .001f ? target[side] : angle[side] + step;
				changed = true;
				sound(side, Math.abs(step));
			}
			shut(side, angle[side] < WardrobeSpace.SOLID);
		}
		if (changed) {
			changed();
		}
	}

	/** Чем быстрее, тем громче: от 3 до 16 блоков */
	private void sound(int side, float step) {
		boolean closed = angle[side] == 0;
		if (!closed && (creak[side] > 0 || step < .008f)) {
			return;
		}
		creak[side] = 8;
		double loud = Mth.clamp(3 + step * 70, 3, 16);
		Vec3 at = WardrobeSpace.door(worldPosition, facing(), side, angle[side]);
		level.playSound(null, at.x, at.y, at.z, closed ? HomeInit.WARDROBE_CLOSE : HomeInit.WARDROBE_OPEN, SoundSource.BLOCKS,
				(float) loud / 16, .9f + level.random.nextFloat() * .2f);
		Player source = mover[side] != null && !mover[side].isRemoved() ? mover[side] : null;
		Noise.make((ServerLevel) level, at, source, loud, Noise.Kind.DOOR);
	}

	/** Стенка дверцы появляется и пропадает в блоках передней колонки */
	private void shut(int side, boolean shut) {
		Direction facing = facing();
		BlockPos column = WardrobeBlock.part(worldPosition, facing, side, 0);
		BlockState bottom = level.getBlockState(column);
		if (!(bottom.getBlock() instanceof WardrobeBlock) || bottom.getValue(WardrobeBlock.SHUT) == shut) {
			return;
		}
		if (shut) {
			// не прищемить: пока кто-то в проёме, стенки нет
			Vec3 a = WardrobeSpace.world(worldPosition, facing, new Vec3(side == 0 ? .125 : 1, .1, 0));
			Vec3 b = WardrobeSpace.world(worldPosition, facing, new Vec3(side == 0 ? 1 : 1.875, 1.9, .0625));
			if (!level.getEntitiesOfClass(Player.class, new AABB(a, b), p -> !p.isSpectator()).isEmpty()) {
				return;
			}
		}
		for (int y = 0; y < 2; y++) {
			BlockPos at = WardrobeBlock.part(worldPosition, facing, side, y);
			BlockState state = level.getBlockState(at);
			if (state.getBlock() instanceof WardrobeBlock) {
				level.setBlock(at, state.setValue(WardrobeBlock.SHUT, shut), 2 | 16);
			}
		}
	}

	private void changed() {
		setChanged();
		level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
	}

	/** Клиент: плавный переход прозрачности за 0.4 с */
	public void fade(boolean inside) {
		clearBefore = clear;
		clear = Mth.clamp(clear + (inside ? .125f : -.125f), 0, 1);
	}

	private static float whole(float angle) {
		return Float.isFinite(angle) ? Mth.clamp(angle, 0, 1) : 0;
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putFloat("left", angle[0]);
		tag.putFloat("right", angle[1]);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		target[0] = whole(tag.getFloat("left"));
		target[1] = whole(tag.getFloat("right"));
		if (level == null || !level.isClientSide || !synced) {
			synced = true;
			for (int side = 0; side < 2; side++) {
				angle[side] = previous[side] = target[side];
			}
		}
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}

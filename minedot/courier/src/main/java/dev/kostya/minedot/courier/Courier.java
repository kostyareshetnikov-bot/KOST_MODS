package dev.kostya.minedot.courier;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Один курьер: клиентская «витрина предмета» с моделью призрака, которую сервер не видит.
 * Каждый тик сам решает, где ему быть: за плечом хозяина, улетать за вещами, паниковать или лежать.
 */
final class Courier {
	private static final Logger LOGGER = LoggerFactory.getLogger("minedot_courier");
	private static final Random RANDOM = new Random();
	private static int nextId = -1_000_000;

	enum State { FOLLOW, DELIVER_OUT, AWAY, DELIVER_BACK, PANIC, DEAD, GONE }

	private static final int OUT_TICKS = 40;
	private static final int AWAY_TICKS = 120;
	private static final int BACK_TICKS = 50;
	private static final int CARRY_TICKS = 60;
	private static final int PANIC_TICKS = 80;
	private static final int DEAD_TICKS = 60;
	/** Как в доте: курьер возрождается не сразу. */
	static final int RESPAWN_TICKS = 60 * 20;

	final Player owner;
	final boolean mine;
	private Display.ItemDisplay entity;
	private Vec3 pos;
	/** Модель призрака смотрит назад относительно ItemDisplay, разворачиваем её лицом вперёд. */
	private static final float MODEL_YAW_OFFSET = 180F;
	private float yaw;
	private State state = State.FOLLOW;
	private int stateTicks = 0;
	private int carryTicks = 0;
	private int age = RANDOM.nextInt(100);
	private float lastHealth = -1;
	private String frame = "";
	private String skin = "";
	private Vec3 fleeDir = Vec3.ZERO;

	// Наземный режим
	/** Насколько центр модели выше земли: у кота лапки на 5/16 ниже центра, призрак парит низко. */
	private static final double CAT_LIFT = 5.0 / 16.0;
	private static final double GHOST_LIFT = 0.45;
	/** Дальше этого курьер не бежит, а догоняет хозяина прыжком-телепортом. */
	private static final double CATCH_UP_DISTANCE = 12.0;
	private double groundBase = Double.NaN;
	private double hopPhase = 0;
	private double hopHeight = 0;
	private int ownerAirTicks = 0;
	private int stuckTicks = 0;
	private boolean walking = false;

	Courier(Player owner, boolean mine) {
		this.owner = owner;
		this.mine = mine;
		this.pos = followTarget();
		this.yaw = owner.getYRot();
	}

	State state() {
		return state;
	}

	boolean canDeliver() {
		return state == State.FOLLOW && carryTicks == 0;
	}

	void deliver() {
		if (canDeliver()) {
			setState(State.DELIVER_OUT);
		}
	}

	/** @return false, когда курьера нужно убрать совсем (погиб и упал) */
	boolean tick(ClientLevel level) {
		age++;
		stateTicks++;

		// Хозяин погиб — курьер тоже
		if (owner.isDeadOrDying() && state != State.DEAD && state != State.GONE) {
			setState(State.DEAD);
			if (mine) {
				CourierHud.show("Ваш курьер погиб", 0xFFFF5A4A);
			}
		}
		// Хозяина ударили — паника
		float health = owner.getHealth();
		if (lastHealth >= 0 && health < lastHealth - 0.05F && (state == State.FOLLOW)) {
			setState(State.PANIC);
			Vec3 away = pos.subtract(owner.position()).multiply(1, 0, 1);
			fleeDir = away.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : away.normalize();
		}
		lastHealth = health;

		String wanted = "idle_" + ((age / 5) % 2 == 0 ? "a" : "b");
		switch (state) {
			case FOLLOW -> {
				if (groundMode() && !needsFlight(level)) {
					wanted = followOnGround(level);
				} else {
					groundBase = Double.NaN;
					walking = false;
					hopHeight = 0;
					pos = pos.add(followTarget().subtract(pos).scale(0.25));
					yaw = Mth.rotLerp(0.3F, yaw, owner.getYRot());
				}
				if (carryTicks > 0) {
					carryTicks--;
					wanted = "carry";
				}
			}
			case DELIVER_OUT -> {
				// Важно взлетает и уходит вперёд-вверх
				Vec3 forward = Vec3.directionFromRotation(0, yaw);
				pos = pos.add(forward.scale(0.35)).add(0, 0.25 + stateTicks * 0.01, 0);
				if (stateTicks >= OUT_TICKS) {
					setState(State.AWAY);
				}
			}
			case AWAY -> {
				removeEntity(level);
				if (stateTicks >= AWAY_TICKS) {
					setState(State.DELIVER_BACK);
					Vec3 back = Vec3.directionFromRotation(0, owner.getYRot() + 180);
					pos = owner.position().add(back.scale(14)).add(0, 12, 0);
				}
				return true;
			}
			case DELIVER_BACK -> {
				wanted = "carry";
				pos = pos.add(followTarget().subtract(pos).scale(0.08));
				yaw = Mth.rotLerp(0.3F, yaw, owner.getYRot());
				if (stateTicks >= BACK_TICKS) {
					setState(State.FOLLOW);
					carryTicks = CARRY_TICKS;
					if (mine) {
						CourierHud.delivered();
					}
				}
			}
			case PANIC -> {
				wanted = "panic";
				double zig = Math.sin(stateTicks * 0.6) * 1.2;
				Vec3 side = new Vec3(-fleeDir.z, 0, fleeDir.x);
				Vec3 target = owner.position().add(fleeDir.scale(5 + stateTicks * 0.04)).add(side.scale(zig)).add(0, 2.2, 0);
				pos = pos.add(target.subtract(pos).scale(0.2));
				yaw += 25;
				if (stateTicks >= PANIC_TICKS) {
					setState(State.FOLLOW);
				}
			}
			case DEAD -> {
				wanted = "dead";
				// Падает вниз и лежит
				if (stateTicks < 25 && level.getBlockState(net.minecraft.core.BlockPos.containing(pos.x, pos.y - 0.3, pos.z)).isAir()) {
					pos = pos.add(0, -0.12, 0);
				}
				if (stateTicks >= DEAD_TICKS) {
					setState(State.GONE);
				}
			}
			case GONE -> {
				removeEntity(level);
				return false;
			}
		}

		ensureEntity(level);
		if (entity != null) {
			double bob = state == State.DEAD ? 0 : Math.sin(age * 0.15) * 0.08;
			if (walking) {
				// на земле кот не покачивается (он прыгает), призрак покачивается чуть-чуть
				bob = isCat() ? 0 : bob * 0.4;
			}
			entity.setPos(pos.x, pos.y + bob, pos.z);
			entity.setYRot(yaw + MODEL_YAW_OFFSET);
			String wantSkin = mine ? MineDoTCourier.skin : CourierSignal.skinOf(owner.getUUID());
			if (!wantSkin.equals(skin)) {
				skin = wantSkin;
				frame = "";
				brightness(entity, MineDoTCourier.SKIN_GHOST.equals(skin));
			}
			if (!wanted.equals(frame)) {
				frame = wanted;
				setModel(entity, skin, frame);
			}
		}
		return true;
	}

	void remove(ClientLevel level) {
		removeEntity(level);
	}

	private void setState(State s) {
		if (s != State.FOLLOW) {
			walking = false;
			hopHeight = 0;
			groundBase = Double.NaN;
		}
		state = s;
		stateTicks = 0;
	}

	private boolean isCat() {
		String s = mine ? MineDoTCourier.skin : CourierSignal.skinOf(owner.getUUID());
		return MineDoTCourier.SKIN_CAT.equals(s);
	}

	private boolean groundMode() {
		return mine ? MineDoTCourier.ground : CourierSignal.groundOf(owner.getUUID());
	}

	/**
	 * Когда по земле не пройти, курьер сам взлетает: хозяин в воде или лаве, на элитрах, верхом,
	 * давно в воздухе (летит в творческом или падает), или под курьером вода.
	 */
	private boolean needsFlight(ClientLevel level) {
		ownerAirTicks = owner.onGround() ? 0 : ownerAirTicks + 1;
		if (owner.isInWater() || owner.isInLava() || owner.isFallFlying() || owner.isPassenger() || ownerAirTicks > 20) {
			return true;
		}
		BlockPos here = BlockPos.containing(pos.x, pos.y - 0.2, pos.z);
		return !level.getFluidState(here).isEmpty();
	}

	/**
	 * Шаг по земле: идём к месту за спиной хозяина, высоту берём по блокам под курьером
	 * (на ступеньку в блок он запрыгивает). Кот скачет вприпрыжку, призрак плывёт низко над землёй.
	 * @return кадр модели
	 */
	private String followOnGround(ClientLevel level) {
		float ownerYaw = owner.getYRot();
		Vec3 back = Vec3.directionFromRotation(0, ownerYaw + 180);
		Vec3 right = Vec3.directionFromRotation(0, ownerYaw + 90);
		Vec3 target = owner.position().add(back.scale(1.3)).add(right.scale(0.8));

		double dx = target.x - pos.x;
		double dz = target.z - pos.z;
		double dist = Math.sqrt(dx * dx + dz * dz);
		boolean cat = isCat();
		double lift = cat ? CAT_LIFT : GHOST_LIFT;

		// Слишком далеко, сильно выше/ниже или застрял — догоняет прыжком
		stuckTicks = dist > 3.0 ? stuckTicks + 1 : 0;
		if (dist > CATCH_UP_DISTANCE || Math.abs(owner.getY() - (pos.y - lift)) > 5 || stuckTicks > 60) {
			pos = new Vec3(target.x, owner.getY() + lift, target.z);
			groundBase = owner.getY();
			stuckTicks = 0;
			dist = 0;
			dx = 0;
			dz = 0;
		}

		walking = dist > 0.5;
		double x = pos.x;
		double z = pos.z;
		if (dist > 1.0E-3) {
			double step = walking ? Math.min(0.33, dist * 0.22) : dist * 0.08;
			x += dx / dist * step;
			z += dz / dist * step;
		}

		double ground = groundY(level, x, z, owner.getY());
		if (Double.isNaN(ground)) {
			ground = owner.getY();
		}
		if (Double.isNaN(groundBase)) {
			groundBase = pos.y - lift;
		}
		// вверх на ступеньку — быстро, вниз — мягче
		groundBase += (ground - groundBase) * (ground > groundBase ? 0.6 : 0.35);

		if (cat && walking) {
			hopPhase += 0.42;
			hopHeight = Math.abs(Math.sin(hopPhase)) * 0.45;
		} else {
			hopPhase = 0;
			hopHeight *= 0.6;
		}
		pos = new Vec3(x, groundBase + lift + hopHeight, z);

		// смотрит, куда идёт; стоя — туда же, куда хозяин
		if (walking) {
			float moveYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
			yaw = Mth.rotLerp(0.35F, yaw, moveYaw);
		} else {
			yaw = Mth.rotLerp(0.2F, yaw, ownerYaw);
		}

		if (!cat) {
			return "idle_" + ((age / 5) % 2 == 0 ? "a" : "b");
		}
		if (hopHeight > 0.12) {
			return "ground_jump";
		}
		return walking ? "ground_a" : "ground_" + ((age / 12) % 2 == 0 ? "a" : "b");
	}

	/** Верх первого твёрдого блока под точкой, начиная чуть выше ног хозяина; NaN — под ногами пропасть. */
	private static double groundY(ClientLevel level, double x, double z, double ownerY) {
		int top = Mth.floor(ownerY + 1.5);
		for (int y = top; y >= top - 7; y--) {
			BlockPos bp = BlockPos.containing(x, y, z);
			VoxelShape shape = level.getBlockState(bp).getCollisionShape(level, bp);
			if (!shape.isEmpty()) {
				return y + shape.max(Direction.Axis.Y);
			}
		}
		return Double.NaN;
	}

	/** За плечом хозяина: чуть сзади, справа и выше головы. */
	private Vec3 followTarget() {
		float y = owner.getYRot();
		Vec3 back = Vec3.directionFromRotation(0, y + 180);
		Vec3 right = Vec3.directionFromRotation(0, y + 90);
		return owner.position().add(back.scale(0.9)).add(right.scale(0.7)).add(0, owner.getBbHeight() + 0.15, 0);
	}

	// ---------------- клиентская сущность ----------------

	private void ensureEntity(ClientLevel level) {
		if (entity != null && !entity.isRemoved()) {
			return;
		}
		try {
			Display.ItemDisplay e = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
			e.setId(nextId--);
			e.setPos(pos.x, pos.y, pos.z);
			e.setYRot(yaw + MODEL_YAW_OFFSET);
			level.addEntity(e);
			entity = e;
			frame = "";
			skin = "";
		} catch (RuntimeException ex) {
			LOGGER.warn("Не удалось создать курьера", ex);
			entity = null;
		}
	}

	private void removeEntity(ClientLevel level) {
		if (entity != null) {
			level.removeEntity(entity.getId(), Entity.RemovalReason.DISCARDED);
			entity = null;
		}
	}

	// ---------------- приватные поля витрины через отражение ----------------

	private static Method setItemStack;
	private static EntityDataAccessor<Integer> brightnessId;
	private static boolean reflectionReady = false;

	@SuppressWarnings("unchecked")
	private static void prepareReflection() {
		if (reflectionReady) {
			return;
		}
		reflectionReady = true;
		try {
			setItemStack = Display.ItemDisplay.class.getDeclaredMethod("setItemStack", ItemStack.class);
			setItemStack.setAccessible(true);
		} catch (ReflectiveOperationException e) {
			LOGGER.warn("Нет setItemStack у ItemDisplay", e);
		}
		try {
			Field f = Display.class.getDeclaredField("DATA_BRIGHTNESS_OVERRIDE_ID");
			f.setAccessible(true);
			brightnessId = (EntityDataAccessor<Integer>) f.get(null);
		} catch (ReflectiveOperationException e) {
			brightnessId = null;
		}
	}

	private static void setModel(Display.ItemDisplay e, String skin, String frame) {
		prepareReflection();
		if (setItemStack == null) {
			return;
		}
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(MineDoTCourier.MOD_ID,
				(MineDoTCourier.SKIN_CAT.equals(skin) ? "cat_" : "courier_") + frame));
		try {
			setItemStack.invoke(e, stack);
		} catch (ReflectiveOperationException ex) {
			LOGGER.warn("Не удалось поставить модель курьера", ex);
		}
	}

	/** Призрак светится (полная яркость, видно и ночью, и в пещере), кот освещается как всё вокруг. */
	private static void brightness(Display.ItemDisplay e, boolean glow) {
		prepareReflection();
		if (brightnessId != null) {
			e.getEntityData().set(brightnessId, glow ? (15 << 4) | (15 << 20) : -1);
		}
	}
}

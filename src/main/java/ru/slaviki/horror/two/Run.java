package ru.slaviki.horror.two;

import net.minecraft.nbt.CompoundTag;

/** Идущее дело: какой шаг и что в нём уже сделано */
final class Run {
	final Mission mission;
	int step;
	/** Тик мира, в который вошли в шаг */
	long since;
	/** Память всего дела и память шага: вторая стирается при переходе */
	CompoundTag data = new CompoundTag(), here = new CompoundTag();
	boolean entered;

	Run(Mission mission) {
		this.mission = mission;
	}

	String step() {
		return mission.steps.get(step);
	}

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putString("Id", mission.id);
		tag.putString("Step", step());
		tag.putLong("Since", since);
		tag.put("Data", data);
		tag.put("Here", here);
		tag.putBoolean("Entered", entered);
		return tag;
	}

	/** null - такого дела в этой сборке нет */
	static Run load(CompoundTag tag) {
		Mission mission = Missions.get(tag.getString("Id"));
		if (mission == null) {
			return null;
		}
		Run run = new Run(mission);
		run.step = Math.max(0, mission.steps.indexOf(tag.getString("Step")));
		run.since = tag.getLong("Since");
		run.data = tag.getCompound("Data");
		run.here = tag.getCompound("Here");
		run.entered = tag.getBoolean("Entered");
		return run;
	}
}

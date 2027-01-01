package ru.slaviki.horror.story.cases;

/** Номер на странице смены и записки, с которых можно начать. */
public enum Case {
	RYABOV(Gift.TRACKS, 2, 29, 38, 42, 48, 56, 62, 71),
	ARSENYEVA(Gift.FORECAST, 0, 27, 41, 44, 53, 60, 69),
	DOROHOV(Gift.RESERVE, 3, 30, 39, 45, 59, 66),
	GUSHCHIN(Gift.WARNING, 1, 28, 40, 57),
	KLIMOV(Gift.MERCY, 4, 8, 23);

	public final Gift gift;
	public final int who;
	private final int[] notes;

	Case(Gift gift, int who, int... notes) {
		this.gift = gift;
		this.who = who;
		this.notes = notes;
	}

	boolean wrote(int id) {
		for (int note : notes) {
			if (id == note) {
				return true;
			}
		}
		return false;
	}
}

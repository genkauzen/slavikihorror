package ru.slaviki.horror.park;

/** Места второй главы на карте парка. x, z - середина ровной площадки, radius - её размер. Высоту площадки выбирает {@link Atlas}. */
public enum Place {
	KEDROVKA(480, 620, 92),
	AUTOBASE(-430, 660, 64),
	YOLOCHKA(-980, 380, 76),
	SNEZHINKA(-760, -560, 60),
	VERSHINA(-180, -980, 34),
	LESOPILKA(420, -560, 56),
	ZAOZERYE(980, -180, 60),
	RADAR(1180, -900, 64),
	STANCIYA(-1180, 1120, 92),
	NIZHNIE(-260, 1420, 72),
	KARIER(820, 1480, 60),
	ZARYANSK(1420, 760, 168),
	REZIDENCIYA(-1420, -420, 66),
	KONVOY(900, 790, 26),
	MOST(700, 700, 14),
	/** Хутора на краю парка: два-три двора в глуши */
	HUTOR_BOR(-1720, 330, 30),
	HUTOR_KLYUCH(330, -1560, 30),
	HUTOR_DALNIY(1820, -360, 30),
	HUTOR_LOG(1080, 1960, 30),
	HUTOR_GAR(-960, 1820, 30),
	HUTOR_TIHIY(200, 1900, 30);

	public final int x, z, radius;

	Place(int x, int z, int radius) {
		this.x = x;
		this.z = z;
		this.radius = radius;
	}

	public String id() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}
}

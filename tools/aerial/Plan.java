import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.park.Roads;

/** Дороги и места парка строками для подписанной карты */
public class Plan {
	public static void main(String[] a) {
		for (Roads.Road road : Roads.get().all()) {
			var line = new StringBuilder("road " + road.way());
			for (var dot : road.dots()) line.append(' ').append(Math.round(dot.x())).append(',').append(Math.round(dot.z()));
			System.out.println(line);
		}
		for (Place p : Place.values()) System.out.println("place " + p.id() + " " + p.x + " " + p.z + " " + p.radius);
	}
}

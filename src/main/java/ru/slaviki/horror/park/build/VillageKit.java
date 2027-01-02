package ru.slaviki.horror.park.build;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import net.minecraft.world.level.block.Rotation;
import ru.slaviki.horror.park.Place;

import static ru.slaviki.horror.park.Place.*;

public final class VillageKit implements Kit {
	private static final Rotation S = Rotation.NONE, N = Rotation.CLOCKWISE_180,
			W = Rotation.CLOCKWISE_90, E = Rotation.COUNTERCLOCKWISE_90;
	private final Map<String, Draw> plans;
	private final List<String> roads;

	public VillageKit() {
		Map<String, Draw> d = new LinkedHashMap<>();
		Roadside.add(d);
		roads = List.copyOf(d.keySet());
		Yards.add(d);
		Civic.add(d);
		LakeCamp.add(d);
		Holiday.add(d);
		plans = Map.copyOf(d);
	}

	@Override public List<String> roadside() { return roads; }
	@Override public Map<String, Draw> draws() { return plans; }

	@Override
	public Map<Place, List<Lot>> lots() {
		return Map.of(
			KEDROVKA, List.of(
				new Lot("ked_mezzanine", -66,-16,S), new Lot("ked_watch", -41,-19,S),
				new Lot("ked_teacher", 40,-17,S), new Lot("ked_twins", 65,-20,S),
				new Lot("ked_veranda", -64,18,N), new Lot("ked_tailor", -39,16,N),
				new Lot("ked_baker", 40,20,N), new Lot("ked_postman", 66,16,N),
				new Lot("ked_driver", -40,-46,E),
				new Lot("ked_square", -11,-16,S), new Lot("ked_board", 10,-10,S),
				new Lot("ked_club", -14,18,N), new Lot("ked_play", 12,17,N),
				new Lot("ked_shop", 11,-44,S), new Lot("ked_heat", 32,50,W),
				new Lot("ked_bath", -13,49,E), new Lot("road_bus", 15,-23,S),
				new Lot("ked_well", -14,-43,W), new Lot("ked_wire", -52,35,N)),
			ZAOZERYE, List.of(
				new Lot("lake_net", -32,-14,S), new Lot("lake_pike", -11,-18,S),
				new Lot("lake_oar", 11,-14,S), new Lot("lake_smoke", 32,-17,S),
				new Lot("lake_watch", -34,14,N), new Lot("lake_boats", -13,14,N),
				new Lot("lake_dryer", 5,11,N), new Lot("lake_pier", 22,16,N),
				new Lot("lake_light", 37,13,N), new Lot("lake_ice", -22,35,N),
				new Lot("lake_ice", 1,42,N), new Lot("lake_ice", 28,36,N)),
			NIZHNIE, List.of(
				new Lot("fir_reader", -44,-16,S), new Lot("fir_empty", -19,-19,S),
				new Lot("fir_twins", 39,-17,S), new Lot("fir_guard", -41,17,N),
				new Lot("fir_silent", -15,20,N), new Lot("fir_bellman", 40,18,N),
				new Lot("fir_chapel", 11,-16,S), new Lot("fir_graves", 11,-43,W),
				new Lot("fir_school", 12,19,N), new Lot("ked_well", -17,-41,E),
				new Lot("ked_wire", 0,37,N)),
			YOLOCHKA, List.of(
				new Lot("camp_red", -42,-19,S), new Lot("camp_blue", -44,17,N),
				new Lot("camp_gold", 39,-17,S), new Lot("camp_food", 39,19,N),
				new Lot("camp_radio", -5,-40,S), new Lot("camp_flag", -4,-14,S),
				new Lot("camp_horn", -21,-8,E), new Lot("camp_horn", 15,-9,W),
				new Lot("camp_horn", -21,-24,E), new Lot("camp_horn", 15,-22,W),
				new Lot("camp_arbor", -18,19,N), new Lot("camp_gate", 0,52,S)),
			REZIDENCIYA, List.of(
				new Lot("frost_palace", 0,-29,S), new Lot("frost_mail", -34,-12,S),
				new Lot("frost_shop", 34,-15,S), new Lot("frost_stable", 28,17,N),
				new Lot("frost_gate", 0,48,S), new Lot("frost_walk", 0,22,S),
				new Lot("frost_rink", -29,20,N)));
	}

	@Override
	public Map<Place, List<Street>> streets() {
		return Map.of(
			KEDROVKA, List.of(new Street(-87,0,87,0,7,true), new Street(-25,0,-25,-58,5,false),
				new Street(-25,-31,30,-31,5,false), new Street(0,0,0,35,5,false),
				new Street(0,35,13,48,5,false), new Street(13,48,13,64,5,false)),
			ZAOZERYE, List.of(new Street(-54,0,49,0,5,false), new Street(-24,0,-24,25,3,false),
				new Street(-24,25,28,25,3,false), new Street(1,25,1,33,3,false)),
			NIZHNIE, List.of(new Street(-66,0,62,0,5,false), new Street(-5,0,-5,-53,3,false)),
			YOLOCHKA, List.of(new Street(-55,0,55,0,5,false), new Street(0,0,0,45,5,false),
				new Street(0,59,0,71,5,false), new Street(21,0,21,-27,3,false),
				new Street(21,-27,-10,-27,3,false)),
			REZIDENCIYA, List.of(new Street(-45,0,44,0,5,false), new Street(0,-12,0,5,5,true),
				new Street(0,39,0,41,5,true), new Street(0,55,0,61,5,true)));
	}
}

package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class NucleusTest {
	@Test
	void tabLines() {
		assertEquals(Nucleus.State.PLACED, Nucleus.parse(" §aJade: §a✔ Placed", "Jade"));
		assertEquals(Nucleus.State.FOUND, Nucleus.parse("Amber: §e✔ Found", "Amber"));
		assertEquals(Nucleus.State.MISSING, Nucleus.parse("Topaz: §c✖ Not Found", "Topaz"));
		assertNull(Nucleus.parse("Sapphire Crystal (on the AH)", "Sapphire"));
	}

	@Test
	void sidebarArea() {
		assertEquals("Jungle Temple", Nucleus.areaOf("§7⏣ §aJungle Temple"));
		assertEquals("Khazad-dûm", Nucleus.areaOf(" ⏣ Khazad-dûm"));
		assertNull(Nucleus.areaOf("Purse: 1,234"));
	}

	@Test
	void nextStep() {
		Map<String, Nucleus.State> st = new HashMap<>();
		assertEquals("Nucleus run (crystal status not in tab list)", Nucleus.next(st));
		for (String c : new String[]{"Jade", "Amber", "Topaz"}) st.put(c, Nucleus.State.FOUND);
		st.put("Sapphire", Nucleus.State.MISSING);
		st.put("Amethyst", Nucleus.State.PLACED);
		assertEquals("Nucleus run · 4/5 crystals", Nucleus.next(st));
		st.put("Sapphire", Nucleus.State.FOUND);
		assertEquals("All 5 crystals! Place them at the Nucleus", Nucleus.next(st));
	}
}

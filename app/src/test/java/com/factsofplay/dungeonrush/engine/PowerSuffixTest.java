package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.util.List;

import org.junit.Test;

/** A "q" (1e15) read as "g" (2026-12-06, report 2148: "3.01g" on an opponent's row, which lost its chance). */
public class PowerSuffixTest {

    @Test
    public void gIsQ() {
        assertEquals(3.01e15, ProfileParser.suffix("g") * 3.01, 1e3);
        assertEquals(3.01e15, ProfileParser.powerCandidates(new PickParser.Box("3.01g", 0, 0, 90, 35))[0], 1e3);
    }

    @Test
    public void opponentMRowIsRead() {
        List<ChallengeParser.Row> rows = ChallengeParser.parse(Fixtures.boxes("challenge_oppm_3_01g"), 1272);
        ChallengeParser.Row z = null;
        for (ChallengeParser.Row r : rows) if (r.name.equals(Fixtures.name("oppm"))) z = r;
        assertNotNull("rows: " + rows.size(), z);
        assertEquals(3.01e15, z.power, 1e3);
        assertEquals(4, rows.size());
        // four rows left: +4, +3, +2, +1 (the "O+4" over the first row's button and the "3" over the second's are read)
        StringBuilder st = new StringBuilder();
        for (ChallengeParser.Row r : rows) st.append(r.stars);
        assertEquals("4321", st.toString());
    }

    /** "259.10T" read as "259.,10T" (2026-12-09, report 1330: an opponent's row had no chance). */
    @Test
    public void opponentLRowWithACommaIsRead() {
        assertEquals(259.10e12, ProfileParser.powerValue(new PickParser.Box("259.,10T", 0, 0, 90, 35)), 1e6);
        List<ChallengeParser.Row> rows = ChallengeParser.parse(Fixtures.boxes("challenge_oppl_259_comma"), 1272);
        StringBuilder st = new StringBuilder();
        ChallengeParser.Row f = null;
        for (ChallengeParser.Row r : rows) {
            st.append(r.stars);
            if (r.name.equals(Fixtures.name("oppl"))) f = r;
        }
        assertNotNull("rows: " + rows.size(), f);
        assertEquals(259.10e12, f.power, 1e6);
        assertEquals("4321", st.toString());
    }
}

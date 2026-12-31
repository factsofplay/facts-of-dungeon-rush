package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

/** Issue #41: every opening of the Auto Loot popup ends in a notice, and the notice follows the ticks. */
public class LootWatchTest {
    private static final int ANCIENT = 7, IMMORTAL = 8, DIVINE = 9;

    /** The phone: the work and the timers wait until the test runs them. */
    private static final class Phone implements LootWatch.Host {
        Build build = LootGainTest.build();
        int forge = 97;
        boolean broken;
        String saved = "";
        final ArrayDeque<Runnable> work = new ArrayDeque<>(), later = new ArrayDeque<>();
        final List<String> said = new ArrayList<>(), log = new ArrayList<>();

        @Override public Build build() { return build; }
        @Override public DropModel.Settings drops(Build b) { return LootGainTest.settings(); }
        @Override public int forgeLevel() { return forge; }
        @Override public java.util.Map<Integer, double[]> readOdds() { return java.util.Map.of(); }
        @Override public LootPace pace() {
            if (broken) throw new IllegalStateException("no history");
            return LootPace.builtIn();
        }
        @Override public String savedBasis() { return saved; }
        @Override public void saveBasis(String basis) { saved = basis; }
        @Override public void work(Runnable r) { work.add(r); }
        @Override public void later(Runnable r, long ms) { later.add(r); }
        @Override public long cpuNanos() { return 0; }
        @Override public void say(T.Msg notice) { said.add(notice.en()); }
        @Override public void log(String line) { log.add(line); }

        void run() {
            while (!work.isEmpty() || !later.isEmpty()) (work.isEmpty() ? later : work).poll().run();
        }

        String last() { return said.get(said.size() - 1); }
    }

    private Phone phone;
    private LootWatch watch;

    @Before
    public void open() {
        phone = new Phone();
        watch = new LootWatch(phone);
    }

    private static AutoLootParser.Result popup(Integer... ticked) {
        AutoLootParser.Result r = new AutoLootParser.Result();
        Arrays.fill(r.shares, -1);
        r.shares[ANCIENT] = 67.5;
        r.shares[IMMORTAL] = 32;
        r.shares[DIVINE] = 0.5;
        r.keepTiers.addAll(Arrays.asList(ticked));
        r.filterOn = false;
        return r;
    }

    private static final String CHECKING = "Checking your filter...", RIGHT = "Your filter is right for now: Immortal + Divine.";

    @Test
    public void theFirstOpeningWorksItOutTheNextOnesKnow() {
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals(Arrays.asList(CHECKING), phone.said);
        watch.frame(popup(IMMORTAL, DIVINE));   // the same frame again: nothing new to say
        phone.run();
        assertEquals(Arrays.asList(CHECKING, RIGHT), phone.said);
        assertEquals(1, phone.log.size());
        assertTrue(phone.log.get(0), phone.log.get(0).startsWith("Auto Loot advice: ticked Immortal + Divine, recommended Immortal + Divine · forge level 97"));
        assertTrue(phone.log.get(0), phone.log.get(0).contains("worked out in"));

        watch.closed();
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals("at once, and said again in a new opening", Arrays.asList(CHECKING, RIGHT, RIGHT), phone.said);
        assertTrue(phone.work.isEmpty());

        // the app started again: what was kept answers, the same way
        watch = new LootWatch(phone);
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals(RIGHT, phone.last());
        assertTrue(phone.work.isEmpty());
    }

    /** The owner, 2026-12-27: also when nothing is to be changed the popup gets its message; it is never silent. */
    @Test
    public void everyOpeningEndsInAMessageWhateverIsTicked() {
        for (int m = 0; m < 8; m++) {
            List<Integer> ticks = new ArrayList<>();
            for (int i = 0; i < 3; i++) if ((m >> i & 1) == 1) ticks.add(ANCIENT + i);
            for (int again = 0; again < 2; again++) {
                phone.said.clear();
                watch.frame(popup(ticks.toArray(new Integer[0])));
                phone.run();
                watch.closed();
                String last = phone.said.isEmpty() ? "" : phone.last();
                assertTrue(ticks + ": " + last, last.startsWith("Your filter is right") || last.startsWith("Tick ") || last.startsWith("Untick "));
            }
        }
    }

    @Test
    public void theNoticeFollowsTheTicks() {
        watch.frame(popup(IMMORTAL, DIVINE));
        watch.frame(popup(ANCIENT, IMMORTAL, DIVINE));   // ticked while it is worked out: one job, the answer for these ticks
        assertEquals(1, phone.work.size());
        phone.run();
        assertEquals(CHECKING, phone.said.get(1));
        assertTrue(phone.last(), phone.last().startsWith("Untick Ancient: "));
        watch.frame(popup(DIVINE));
        assertEquals("Tick Immortal: it brings most of your upgrades.", phone.last());
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals(RIGHT, phone.last());
        int n = phone.said.size();
        AutoLootParser.Result off = popup(IMMORTAL, DIVINE);
        off.filterOn = true;   // the switch was read: said again, or it looks unread
        watch.frame(off);
        assertEquals(n + 1, phone.said.size());
        assertTrue(phone.log.get(phone.log.size() - 1).contains("sub stat Filter on, not counted"));
        off = popup(IMMORTAL, DIVINE);
        off.filterOn = true;
        off.shares[DIVINE] = 0.51;   // read a little differently: the same answer is not said twice
        watch.frame(off);
        assertEquals(n + 1, phone.said.size());
    }

    @Test
    public void closedBeforeTheAnswerItStillComes() {
        watch.frame(popup(IMMORTAL, DIVINE));
        watch.closed();
        phone.run();
        assertEquals(RIGHT, phone.last());
    }

    /** The game was left while it was worked out: that notice is not seen, so the popup still open afterwards gets it again. */
    @Test
    public void backInTheGameThePopupIsAnsweredAnew() {
        watch.frame(popup(IMMORTAL, DIVINE));
        watch.closed();
        phone.run();
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals(Arrays.asList(CHECKING, RIGHT, RIGHT), phone.said);
        assertTrue(phone.work.isEmpty());
    }

    @Test
    public void openAgainAndNotReadYetWhenTheAnswerComes() {
        watch.frame(popup(IMMORTAL, DIVINE));
        watch.closed();
        watch.frame(null);
        phone.work.poll().run();
        phone.later.pollLast().run();
        assertEquals(Arrays.asList(CHECKING), phone.said);
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals(Arrays.asList(CHECKING, RIGHT), phone.said);
    }

    @Test
    public void aNewForgeLevelTakesTheGainsOver() {
        watch.frame(popup(IMMORTAL, DIVINE));
        phone.run();
        double[] gain = LootAdvice.Basis.load(phone.saved).gain;
        watch.closed();
        phone.forge = 98;
        AutoLootParser.Result r = popup(IMMORTAL, DIVINE);
        r.shares[ANCIENT] = 59.37;
        r.shares[IMMORTAL] = 40;
        r.shares[DIVINE] = 0.63;
        watch.frame(r);
        phone.run();
        assertEquals(RIGHT, phone.last());
        assertEquals(98, LootAdvice.Basis.load(phone.saved).forge);
        assertEquals(gain[IMMORTAL], LootAdvice.Basis.load(phone.saved).gain[IMMORTAL], 0);
    }

    @Test
    public void anotherBuildStopsTheWorkForTheOldOne() {
        watch.frame(popup(IMMORTAL, DIVINE));
        watch.closed();
        phone.build = LootGainTest.build();
        phone.build.items.get(Slot.RING).level = 90;
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals(2, phone.work.size());
        phone.work.poll().run();   // the old one: stopped, says nothing
        assertTrue(phone.later.isEmpty());
        phone.run();
        assertEquals(Arrays.asList(CHECKING, CHECKING, RIGHT), phone.said);
    }

    @Test
    public void theAppStopsTheWorkStops() {
        watch.frame(popup(IMMORTAL, DIVINE));
        watch.stop();
        phone.run();
        assertEquals(Arrays.asList(CHECKING), phone.said);
        assertEquals("", phone.saved);
    }

    @Test
    public void noAdviceSaysWhy() {
        phone.forge = 0;
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals("Can't check your filter yet: forge level not read.", phone.last());
        watch.closed();
        phone.forge = 97;
        phone.build = null;
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals("Can't check your filter yet: equipment not read (Weapon), its next Pick One reads it.", phone.last());
        watch.closed();
        phone.build = LootGainTest.build();
        phone.build.items.put(Slot.GLOVES, Build.defaults().items.get(Slot.GLOVES));
        watch.frame(popup(IMMORTAL, DIVINE));
        assertEquals("Can't check your filter yet: equipment not read (Gloves), its next Pick One reads it.", phone.last());
        watch.closed();
        phone.build = LootGainTest.build();
        AutoLootParser.Result r = popup(IMMORTAL, DIVINE);
        r.shares[IMMORTAL] = 23;
        watch.frame(r);
        assertEquals("Can't check your filter yet: the shares of the rarities not read.", phone.last());
        assertTrue(phone.work.isEmpty());
        for (int l = 0; l < T.CODES.length; l++) assertFalse(LootAdvice.no("loot.no.item", T.m("slot.RING")).in(l).contains("{"));
    }

    @Test
    public void aFailedCalculationIsSaidToo() {
        phone.broken = true;
        watch.frame(popup(IMMORTAL, DIVINE));
        phone.run();
        assertEquals("Can't check your filter yet: the calculation failed.", phone.last());
        assertTrue(phone.log.get(0), phone.log.get(0).contains("no history"));
    }

    @Test
    public void aPopupThatIsNotRead() {
        watch.frame(null);   // the opening animation
        watch.frame(null);
        assertEquals("one timer", 1, phone.later.size());
        phone.run();
        assertEquals(Arrays.asList("Can't check your filter yet: the Auto Loot popup not read."), phone.said);
        watch.frame(null);
        phone.run();
        assertEquals(1, phone.said.size());
        watch.frame(popup(IMMORTAL, DIVINE));   // read after all
        phone.run();
        assertEquals(RIGHT, phone.last());

        watch.closed();
        int n = phone.said.size();
        watch.frame(null);
        watch.frame(popup(IMMORTAL, DIVINE));   // read in time: no "not read"
        phone.run();
        assertEquals(n + 1, phone.said.size());
        assertEquals(RIGHT, phone.last());
    }
}

package com.factsofplay.dungeonrush.engine;

import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The Auto Loot popup from opening to closing: every opening ends in one notice that says whether the ticked rarities
 * are the right ones (LootAdvice), or why that cannot be told, and a new one each time the ticks or the Filter switch
 * change while it is open (2026-12-10: with no notice a change that was read looked unread).
 *
 * The first opening after the build or the forge level changed works the advice out in the background (LootGain) and
 * keeps what it rests on, so the next openings answer at once and the same way.
 *
 * Every call comes on one thread (the host's), also what the host is given to run later; only the work, and what it
 * asks for (pace, cpuNanos), runs on the background thread.
 */
public final class LootWatch {
    /** What the app gives: its stored state, its threads, the screen. */
    public interface Host {
        /** The equipment; null while none was stored yet. */
        Build build();
        /** The drop model's settings for it. */
        DropModel.Settings drops(Build b);
        /** The forge level read from the game, 0 when it was not. */
        int forgeLevel();
        /** The odds this phone read above the drop model's table (DropModel.readRows). */
        java.util.Map<Integer, double[]> readOdds();
        LootPace pace();
        String savedBasis();
        void saveBasis(String basis);
        /** Runs the work on a background thread, one after another. */
        void work(Runnable r);
        /** Runs it on the host's thread after so many ms. */
        void later(Runnable r, long ms);
        /** CPU time of the calling thread, ns. */
        long cpuNanos();
        void say(T.Msg notice);
        void log(String line);
    }

    /**
     * The popup opens with an animation: "not read" only when no frame of this opening reads within this time (frames
     * stop while the screen is still, so a timer checks, not the next frame).
     */
    static final long OPENING_MS = 1500;

    private final Host host;
    private boolean open, waiting;
    /** The last reading of this opening. */
    private AutoLootParser.Result now;
    /** What this opening's last answer was for: the ticks, the switch and the shares. */
    private String answered;
    /** The last notice of this opening with the ticks and the switch it was for. */
    private String said;
    private LootAdvice.Basis basis;
    private boolean basisLoaded;
    /** The advice being worked out, null when none is (the app may stop from another thread). */
    private volatile Job job;

    public LootWatch(Host host) {
        this.host = host;
    }

    private static final class Job implements BooleanSupplier {
        final String key;
        final int forge;
        final Set<Integer> tiers;
        volatile boolean stopped;

        Job(String key, int forge, Set<Integer> tiers) {
            this.key = key;
            this.forge = forge;
            this.tiers = tiers;
        }

        boolean same(String key, int forge, Set<Integer> tiers) {
            return this.key.equals(key) && this.forge == forge && this.tiers.equals(tiers);
        }

        @Override
        public boolean getAsBoolean() { return stopped; }
    }

    /** A frame with the popup on it; r null: it could not be read. */
    public void frame(AutoLootParser.Result r) {
        if (!open) {
            open = true;
            answered = null;
            said = null;
            now = null;
        }
        if (r == null) {
            if (answered != null || waiting) return;
            waiting = true;
            host.later(() -> {
                waiting = false;
                if (open && answered == null) {
                    answered = "";
                    say(LootAdvice.no("loot.no.popup"));
                }
            }, OPENING_MS);
            return;
        }
        String state = r.keepTiers + " " + r.filterOn + " " + java.util.Arrays.toString(r.shares) + " " + r.exceptional;
        if (state.equals(answered)) return;
        answered = state;
        now = r;
        answer();
    }

    /** A frame without the popup. What is being worked out goes on: its notice still comes, and is kept for next time. */
    public void closed() {
        open = false;
    }

    /** The app stops: so does the work. */
    public void stop() {
        open = false;
        if (job != null) job.stopped = true;
        job = null;
    }

    private void answer() {
        int forge = host.forgeLevel();
        Build b = host.build();
        Slot unread = b == null ? Slot.WEAPON : LootAdvice.unread(b);
        double[] shares = LootAdvice.shares(now.shares, forge, host.readOdds());
        T.Msg why = forge <= 0 ? LootAdvice.no("loot.no.forge")
                : unread != null ? LootAdvice.no("loot.no.item", T.m("slot." + unread.name()))
                : shares == null ? LootAdvice.no("loot.no.shares") : null;
        if (why != null) {
            stopJob();
            say(why);
            return;
        }
        DropModel.Settings s = host.drops(b);
        String key = LootAdvice.key(b, s);
        Set<Integer> tiers = LootAdvice.tiers(shares);
        if (!basisLoaded) {
            basis = LootAdvice.Basis.load(host.savedBasis());
            basisLoaded = true;
        }
        if (basis != null && basis.fits(key, forge, tiers)) {
            stopJob();
            advise(shares, "");
            return;
        }
        say(T.m("loot.checking"));
        if (job != null && job.same(key, forge, tiers)) return;   // only the ticks changed: the answer is on its way
        stopJob();
        Job j = job = new Job(key, forge, tiers);
        LootAdvice.Basis before = basis;
        host.work(() -> {
            if (j.stopped) return;
            long wall = System.nanoTime(), cpu = host.cpuNanos();
            LootAdvice.Basis made = null;
            String failed = "";
            try {
                made = LootAdvice.work(b, s, forge, tiers, host.pace(), before, j);
            } catch (RuntimeException | Error e) {   // an Error too: without an answer every later opening would wait for this one
                failed = e.toString();
            }
            String took = String.format(java.util.Locale.US, " · worked out in %d ms, %d ms CPU", (System.nanoTime() - wall) / 1_000_000, (host.cpuNanos() - cpu) / 1_000_000);
            LootAdvice.Basis done = made;
            String error = failed;
            host.later(() -> finished(j, done, shares, took, error), 0);
        });
    }

    /** Not twice the same for the same ticks: a share read a little differently changes nothing. */
    private void say(T.Msg notice) {
        String one = (now == null ? "" : now.keepTiers + " " + now.filterOn + " ") + notice.en();
        if (one.equals(said)) return;
        said = one;
        host.say(notice);
    }

    private void stopJob() {
        if (job != null) job.stopped = true;
        job = null;
    }

    private void finished(Job j, LootAdvice.Basis made, double[] shares, String took, String error) {
        if (j != job) return;   // stopped, or another one took its place
        job = null;
        if (made == null) {
            host.log("Auto Loot advice failed: " + error);
            if (now != null) say(LootAdvice.no("loot.no.failed"));
            return;
        }
        basis = made;
        host.saveBasis(made.save());
        if (now != null) advise(shares, took);   // else open again and not read yet: its first reading gets the answer
    }

    private void advise(double[] shares, String took) {
        LootAdvice a = new LootAdvice(basis, shares, now.keepTiers);
        host.log("Auto Loot advice: " + a.describe() + (Boolean.FALSE.equals(now.filterOn) ? "" : " · sub stat Filter "
                + (now.filterOn == null ? "not read" : "on") + ", not counted") + took);
        say(a.notice());
    }
}

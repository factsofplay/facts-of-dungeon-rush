package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Weapon and pet icons learned on the phone from the player's own screens (IconLearner), for WeaponMatcher and
 * PetMatcher. Nothing is shipped: the bank starts empty. A weapon is learned from an item popup or a Pick One card
 * (its picture next to its name, rarity word and [Melee] / [Range] tag), a pet from an opponent's pet popup (its name)
 * and the pet's circle on his profile.
 *
 * The bank is saved in the app's private storage (save / load). Only counts leave it (summary, counts): the
 * templates never go into a report.
 */
public final class IconBank {
    /** Templates kept per weapon or pet: one is enough to match, a few more cover other phones' scales. */
    static final int MAX_SAMPLES = 4;
    /** Pets in the game's list (Pets.DEFS): the denominator of the pet count. */
    static final int PET_COUNT = Pets.DEFS.length;

    static final class Entry {
        final boolean weapon;
        final String name;
        /** Weapon rarity index (ProfileParser.RARITY_NAMES), -1 for a pet. */
        final int rarity;
        /** Weapons: ranged (true) or melee (false). */
        final boolean ranged;
        final List<WeaponMatcher.Icon> samples = new ArrayList<>();

        Entry(boolean weapon, String name, int rarity, boolean ranged) {
            this.weapon = weapon; this.name = name; this.rarity = rarity; this.ranged = ranged;
        }
    }

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private int lessons;
    private boolean changed;
    private volatile List<WeaponMatcher.Icon> weapons = new ArrayList<>(), pets = new ArrayList<>();

    private static volatile IconBank current = new IconBank();

    /** The bank the matchers read. */
    public static IconBank current() { return current; }

    public static void use(IconBank b) { current = b; }

    static String key(boolean weapon, String name, int rarity) {
        return (weapon ? "W|" + rarity + "|" : "P|") + name;
    }

    /** Whether this weapon or pet has all the samples it keeps. */
    synchronized boolean full(boolean weapon, String name, int rarity) {
        Entry e = entries.get(key(weapon, name, rarity));
        return e != null && e.samples.size() >= MAX_SAMPLES;
    }

    synchronized void addWeapon(String name, int rarity, boolean ranged, WeaponMatcher.Icon icon) {
        add(new Entry(true, name, rarity, ranged), icon);
    }

    synchronized void addPet(String name, WeaponMatcher.Icon icon) {
        add(new Entry(false, name, -1, false), icon);
    }

    private void add(Entry fresh, WeaponMatcher.Icon icon) {
        Entry e = entries.computeIfAbsent(key(fresh.weapon, fresh.name, fresh.rarity), k -> fresh);
        if (e.samples.size() >= MAX_SAMPLES || icon.x.length == 0) return;
        icon.name = e.name;
        icon.rarity = e.rarity;
        icon.ranged = e.ranged;
        e.samples.add(icon);
        lessons++;
        changed = true;
        rebuild();
    }

    private void rebuild() {
        List<WeaponMatcher.Icon> w = new ArrayList<>(), p = new ArrayList<>();
        for (Entry e : entries.values()) (e.weapon ? w : p).addAll(e.samples);
        weapons = w;
        pets = p;
    }

    /** The learned weapon templates (a new list after each change). */
    List<WeaponMatcher.Icon> weapons() { return weapons; }

    /** The learned pet templates. */
    List<WeaponMatcher.Icon> pets() { return pets; }

    /** Whether something was learned since the last call (for saving). */
    public synchronized boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }

    /** {weapons learned, pets learned, pets in the game, templates, lessons}. */
    public synchronized int[] counts() {
        int w = 0, p = 0, t = 0;
        for (Entry e : entries.values()) {
            if (e.weapon) w++; else p++;
            t += e.samples.size();
        }
        return new int[]{w, p, PET_COUNT, t, lessons};
    }

    /** Weapons learned per rarity, rarity index -> count. */
    public synchronized int[] weaponsPerRarity() {
        int[] n = new int[ProfileParser.RARITY_NAMES.length];
        for (Entry e : entries.values()) if (e.weapon && e.rarity >= 0 && e.rarity < n.length) n[e.rarity]++;
        return n;
    }

    /** Counts only, for the log and the report: no template data. */
    public synchronized String summary() {
        int[] c = counts(), per = weaponsPerRarity();
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < per.length; i++)
            if (per[i] > 0) r.append(r.length() > 0 ? ", " : "").append(ProfileParser.RARITY_NAMES[i]).append(' ').append(per[i]);
        return String.format(Locale.US, "%d weapons learned%s; %d/%d pets learned (%d templates from %d lessons)",
                c[0], r.length() == 0 ? "" : " (" + r + ")", c[1], c[2], c[3], c[4]);
    }

    /** The bank as text, for the app's private storage only. */
    public synchronized String save() {
        StringBuilder sb = new StringBuilder("icons 1\nlessons\t").append(lessons).append('\n');
        for (Entry e : entries.values())
            for (WeaponMatcher.Icon ic : e.samples)
                sb.append(e.weapon ? 'W' : 'P').append('\t').append(e.name).append('\t').append(e.rarity).append('\t')
                        .append(e.ranged ? 'R' : 'M').append('\t').append(String.format(Locale.US, "%.4f", ic.scale))
                        .append('\t').append(encode(ic)).append('\n');
        return sb.toString();
    }

    /** A bank saved before; an empty one when the text is missing or not readable. */
    public static IconBank load(String text) {
        IconBank b = new IconBank();
        if (text == null || !text.startsWith("icons 1\n")) return b;
        try {
            for (String line : text.split("\n")) {
                String[] f = line.split("\t");
                if (f.length == 2 && f[0].equals("lessons")) { b.lessons = Integer.parseInt(f[1]); continue; }
                if (f.length != 6) continue;
                boolean weapon = f[0].equals("W");
                if (!weapon && !f[0].equals("P")) continue;
                WeaponMatcher.Icon ic = decode(f[5]);
                ic.scale = Double.parseDouble(f[4]);
                Entry fresh = new Entry(weapon, f[1], Integer.parseInt(f[2]), f[3].equals("R"));
                Entry e = b.entries.computeIfAbsent(key(weapon, fresh.name, fresh.rarity), k -> fresh);
                if (e.samples.size() >= MAX_SAMPLES || ic.x.length == 0) continue;
                ic.name = e.name;
                ic.rarity = e.rarity;
                ic.ranged = e.ranged;
                e.samples.add(ic);
            }
        } catch (RuntimeException ex) {
            return new IconBank();
        }
        synchronized (b) { b.rebuild(); }
        return b;
    }

    /** "xxyyrrggbb" per pixel: x, y as 0..255 of the template's frame. */
    static String encode(WeaponMatcher.Icon ic) {
        StringBuilder sb = new StringBuilder(ic.x.length * 10);
        for (int i = 0; i < ic.x.length; i++)
            sb.append(String.format(Locale.US, "%02x%02x%06x", Math.round(ic.x[i] * 255), Math.round(ic.y[i] * 255), ic.rgb[i] & 0xffffff));
        return sb.toString();
    }

    static WeaponMatcher.Icon decode(String p) {
        WeaponMatcher.Icon ic = new WeaponMatcher.Icon();
        int n = p.length() / 10;
        ic.aspect = 1;
        ic.x = new float[n];
        ic.y = new float[n];
        ic.rgb = new int[n];
        for (int i = 0; i < n; i++) {
            ic.x[i] = Integer.parseInt(p.substring(i * 10, i * 10 + 2), 16) / 255f;
            ic.y[i] = Integer.parseInt(p.substring(i * 10 + 2, i * 10 + 4), 16) / 255f;
            ic.rgb[i] = Integer.parseInt(p.substring(i * 10 + 4, i * 10 + 10), 16);
        }
        return ic;
    }
}

package com.factsofplay.dungeonrush;

import android.content.Context;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.Labels;
import com.factsofplay.dungeonrush.engine.Slot;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The app's report as data (report.json in the bug report, BugReport): build, Pick One history, log, the raw OCR and
 * pixel evidence behind the log lines, the names of the failure screenshots, Android's records of recent native
 * crashes.
 *
 * Until v244 it was a file sent through Android's share sheet (RAPORU PAYLAŞ); since the bug report (2026-12-15) it
 * only goes out inside the encrypted file. Since 2026-11-29 no Pick One screenshots: what each reader looked at is in
 * the report as light masks (Evidence), and a half size screenshot only of the last 5 frames whose reading failed
 * (Store.endFrame).
 */
public final class Share {
    private Share() {}

    static String rarity(JSONObject o, String key) {
        JSONObject it = o.optJSONObject(key);
        if (it == null) {
            try { it = new JSONObject(o.optString(key, "{}")); } catch (Exception e) { return null; }
        }
        return it.optString("rarity", null);
    }

    /** The found weapon lost only because of the explicit focus (Evaluator's note "odak: ranged"). */
    static boolean offFocus(JSONObject o) {
        return o.optString("note").startsWith("odak:");
    }

    /** What was picked: the auto pick or the user's confirmation when known, otherwise the verdict. */
    static boolean tookRight(JSONObject o) {
        if (o.has("chosen")) return "R".equals(o.optString("chosen"));
        return "RIGHT".equals(o.optString("verdict"));
    }

    /** The phone: model, Android, the screen as captured (real size, dpi) and its refresh rate. */
    /**
     * The game's installed version ("1.2.3 (60)"), "" when it cannot be seen. The item names, drop odds and sub stat
     * data match game version 60; a new version can change them (2026-12-09: noticed, not waited for).
     */
    static String gameVersion(Context c) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(ForegroundTracker.DEFAULT_GAME, 0);
            long code = android.os.Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            return pi.versionName + " (" + code + ")";
        } catch (Exception e) {
            return "";
        }
    }

    /** This app's version ("1.1.15 (260)"), "" when it cannot be seen. */
    static String appVersion(Context c) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            long code = android.os.Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            return pi.versionName + " (" + code + ")";
        } catch (Exception e) {
            return "";
        }
    }

    static JSONObject device(Context c) {
        JSONObject d = new JSONObject();
        try {
            d.put("manufacturer", android.os.Build.MANUFACTURER);
            d.put("model", android.os.Build.MODEL);
            d.put("android", android.os.Build.VERSION.RELEASE);
            d.put("api", android.os.Build.VERSION.SDK_INT);
            android.view.WindowManager wm = (android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            android.graphics.Point size = new android.graphics.Point();
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            wm.getDefaultDisplay().getRealSize(size);
            wm.getDefaultDisplay().getRealMetrics(dm);
            d.put("width", size.x);
            d.put("height", size.y);
            d.put("dpi", dm.densityDpi);
            d.put("density", dm.density);
            d.put("fontScale", dm.density > 0 ? dm.scaledDensity / dm.density : 1);
            d.put("refreshHz", wm.getDefaultDisplay().getRefreshRate());
        } catch (Exception ignored) {
        }
        return d;
    }

    static Object json(String s) {
        if (s == null || s.isEmpty()) return JSONObject.NULL;
        try {
            return s.trim().startsWith("[") ? new JSONArray(s) : new JSONObject(s);
        } catch (Exception e) {
            return s;
        }
    }

    static JSONArray lines(String s) {
        JSONArray a = new JSONArray();
        if (s != null) for (String l : s.split("\n")) if (!l.trim().isEmpty()) a.put(l);
        return a;
    }

    /**
     * The report as data (2026-11-28). Values are as stored: OCR text ("raw", item names like "lce Javelin [(Range]")
     * is kept as read, so reading mistakes stay visible; only the layout is fixed.
     */
    static JSONObject reportJson(Context c, JSONArray hist) {
        JSONObject o = new JSONObject();
        try {
            o.put("format", 1);
            o.put("time", System.currentTimeMillis());
            try {
                o.put("app", c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName);
            } catch (Exception ignored) {
            }
            o.put("device", device(c));
            Build b = Store.load(c);
            JSONObject game = new JSONObject();
            game.put("forgeLevel", Store.forgeLevel(c));
            game.put("forgeOdds", Store.forgeOdds(c));
            JSONObject read = new JSONObject();
            for (java.util.Map.Entry<String, Long> e : Store.readingTimes(c).entrySet()) read.put(e.getKey(), TF.format(new Date(e.getValue())));
            game.put("read", read);
            game.put("maxItemLevel", Store.maxItemLevel(c));
            game.put("moveMastery", Store.moveMastery(c));
            game.put("focus", b.focus);
            game.put("weaponType", b.weaponType());
            game.put("autoPick", Store.autoPick(c));
            com.factsofplay.dungeonrush.engine.GearWait wait = Store.gearWait(c);
            game.put("autoPickWaits", wait == null ? false : wait.json());
            game.put("oppMovementMastery", com.factsofplay.dungeonrush.engine.PvpSim.OPP_MASTERY);
            game.put("version", gameVersion(c));
            o.put("game", game);
            Build.Stats s = b.stats();
            JSONObject ex = new JSONObject();
            ex.put("hit", s.hit).put("dps", s.dps).put("hp", s.hp).put("heal", s.heal).put("attackSpeed", s.attackSpeed)
                    .put("doubleHit", s.doubleHit).put("critChance", s.critChance).put("critDamage", s.critDamage)
                    .put("lifesteal", s.lifesteal).put("block", s.block).put("regen", s.regen);
            o.put("expected", ex);
            o.put("dropModel", com.factsofplay.dungeonrush.engine.DropModel.describe(Store.dropSettings(c, b)));
            JSONObject eq = new JSONObject();
            for (Slot sl : Slot.values()) {
                Item it = b.items.get(sl);
                eq.put(Labels.slotName(sl), "+" + b.rune(sl) + "  " + (it == null ? "-" : it.describe()));
            }
            o.put("equipment", eq);
            o.put("equipmentTrail", com.factsofplay.dungeonrush.engine.GearTrail.parse(Store.gearTrail(c)));
            JSONArray pets = new JSONArray();
            for (java.util.Map.Entry<String, double[]> e : b.pets.entrySet()) {
                double[] v = e.getValue();
                JSONObject pj = new JSONObject();
                pj.put("name", e.getKey());
                pj.put("damage", v[0]);
                pj.put("health", v.length > 1 ? v[1] : 0);
                if (v.length > 2) pj.put("equipped", v[2] > 0);
                if (v.length > 3 && v[3] > 0) pj.put("read", TF.format(new Date((long) v[3])));
                pets.put(pj);
            }
            o.put("pets", pets);
            o.put("build", json(Store.rawBuild(c)));
            JSONArray h = new JSONArray();
            for (int i = 0; i < hist.length(); i++) {
                JSONObject e = hist.optJSONObject(i);
                if (e == null) continue;
                JSONObject x = new JSONObject(e.toString());
                x.put("when", TF.format(new Date(e.optLong("t"))));
                String tag = com.factsofplay.dungeonrush.engine.ShotOrder.tag("OK".equals(e.optString("status")), rarity(e, "lItem"), rarity(e, "rItem"),
                        tookRight(e), offFocus(e)).trim();
                if (!tag.isEmpty()) x.put("tag", tag);
                // the two items are stored as JSON text: as objects here
                for (String key : new String[]{"lItem", "rItem"}) if (x.has(key)) x.put(key, json(x.optString(key)));
                h.put(x);
            }
            o.put("pickHistory", h);
            // the build and the opponents' profiles each decision was made with (pickHistory's "b" / "o")
            JSONObject snaps = new JSONObject(), sb = new JSONObject(), so = new JSONObject();
            for (int i = 0; i < h.length(); i++) {
                JSONObject e = h.optJSONObject(i);
                if (e == null) continue;
                String bh = e.optString("b", null), oh = e.optString("o", null);
                if (bh != null && !sb.has(bh)) { String t = Store.snapshotText(c, "b", bh); if (t != null) sb.put(bh, t); }
                if (oh != null && !so.has(oh)) { String t = Store.snapshotText(c, "o", oh); if (t != null) so.put(oh, t); }
            }
            snaps.put("builds", sb);
            snaps.put("opponents", so);
            o.put("snapshots", snaps);
            JSONObject ops = Store.opponents(c), opj = new JSONObject();
            for (java.util.Iterator<String> it = ops.keys(); it.hasNext(); ) {
                String n = it.next();
                JSONObject raw = ops.optJSONObject(n);
                if (raw == null) continue;
                JSONObject x = new JSONObject(raw.toString());
                try {
                    com.factsofplay.dungeonrush.engine.PvpSim.Fighter pf = Store.fighterFrom(raw.optString("name", n), raw);
                    StringBuilder sm = new StringBuilder(pf.summary());
                    for (int pi = 0; pi < pf.pets.size(); pi++)
                        sm.append(pi == 0 ? " · petler: " : ", ").append(pf.pets.get(pi).def.name)
                                .append(String.format(Locale.US, " Lv %.0f", pf.pets.get(pi).level));
                    x.put("summary", sm.toString());
                } catch (Exception ignored) {
                }
                x.put("when", TF.format(new Date(raw.optLong("t"))));
                opj.put(n, x);
            }
            o.put("opponents", opj);
            o.put("fights", lines(Store.fightsText(c)));
            // digit templates learned on this phone: counts only, the templates stay on the phone
            com.factsofplay.dungeonrush.engine.GlyphBank gb = com.factsofplay.dungeonrush.engine.GlyphBank.current();
            com.factsofplay.dungeonrush.engine.GlyphBank saved = com.factsofplay.dungeonrush.engine.GlyphBank.load(Store.glyphBankText(c));
            int[] gc = gb.counts()[3] >= saved.counts()[3] ? gb.counts() : saved.counts();
            o.put("glyphLearning", new JSONObject().put("charactersLearned", gc[0]).put("characters", gc[1])
                    .put("samples", gc[2]).put("frames", gc[3]));
            // weapon and pet icons learned on this phone: counts only, the templates stay on the phone
            com.factsofplay.dungeonrush.engine.IconBank ib = com.factsofplay.dungeonrush.engine.IconBank.current();
            com.factsofplay.dungeonrush.engine.IconBank ibSaved = com.factsofplay.dungeonrush.engine.IconBank.load(Store.iconBankText(c));
            com.factsofplay.dungeonrush.engine.IconBank ibUse = ib.counts()[4] >= ibSaved.counts()[4] ? ib : ibSaved;
            int[] ic = ibUse.counts(), per = ibUse.weaponsPerRarity();
            JSONObject perRarity = new JSONObject();
            for (int i = 0; i < per.length; i++)
                if (per[i] > 0) perRarity.put(com.factsofplay.dungeonrush.engine.ProfileParser.RARITY_NAMES[i], per[i]);
            o.put("iconLearning", new JSONObject().put("weaponsLearned", ic[0]).put("weaponsPerRarity", perRarity)
                    .put("petsLearned", ic[1]).put("pets", ic[2]).put("templates", ic[3]).put("lessons", ic[4]));
            // the raw OCR behind the log lines (Store.ocrForLog), newest first, with their pixels
            JSONArray frames = new JSONArray();
            for (String line : Store.ocrFramesText(c).split("\n")) {
                if (line.trim().isEmpty()) continue;
                try {
                    JSONObject f = new JSONObject(line);
                    f.put("when", TF.format(new Date(f.optLong("t"))));
                    // what the pixel readers looked at (masks given back by Evidence.pixels), and the screenshot of a
                    // frame whose reading failed
                    String ev = Store.evidenceOf(c, f.optLong("t"));
                    if (ev != null) f.put("pixels", new JSONArray(ev));
                    // the file itself is next to report.json in the bug report (BugReport)
                    if (new File(Store.failShotDir(c), f.optLong("t") + ".jpg").exists())
                        f.put("screenshot", "failshots/" + f.optLong("t") + ".jpg");
                    frames.put(f);
                } catch (Exception ignored) {
                }
            }
            o.put("ocrFrames", frames);
            o.put("crashTraces", ExitLog.json(c));
            o.put("log", lines(Store.logText(c)));
        } catch (Exception ignored) {
        }
        return o;
    }

    private static final SimpleDateFormat TF = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US);

    private static String k(double v) {
        return String.format(Locale.US, "%.2fK", v / 1000);
    }
}

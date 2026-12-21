package com.factsofplay.dungeonrush;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;

import com.factsofplay.dungeonrush.engine.BugBundle;
import com.factsofplay.dungeonrush.engine.IssueLink;
import com.factsofplay.dungeonrush.engine.Journal;
import com.factsofplay.dungeonrush.engine.PhotoScale;
import com.factsofplay.dungeonrush.engine.ReportCipher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * "Hata bildir": the whole report (report.json, the 7-day journal, the user's message and photos) in one zip,
 * encrypted for the maintainer (BugBundle, ReportCipher), saved by the user through Android's save dialog and
 * attached to a GitHub issue the browser opens with the versions and the phone filled in. The app itself sends
 * nothing: it has no internet permission.
 *
 * The screen calls, in order:
 * <ol>
 *   <li>{@link #build} on a background thread: the file, in the app's cache;</li>
 *   <li>{@code startActivityForResult(BugReport.saveIntent(file), ...)}, then {@link #saveTo} with the Uri it returns;</li>
 *   <li>{@code startActivity(BugReport.issueIntent(context))}.</li>
 * </ol>
 */
public final class BugReport {
    private BugReport() {}

    static final String PUBLIC_KEY_ASSET = "bugreport_public.pem";
    static final String MIME = "application/zip";

    /**
     * Builds the encrypted report file. Slow (reads up to 50 MB of journal, encodes the photos, encrypts): never on
     * the main thread. Throws BugBundle.TooLargeException when the photos alone go over the 24 MB a GitHub
     * attachment allows.
     */
    public static File build(Context c, String message, List<Uri> photos) throws Exception {
        Store.flush(c);   // the report reads the newest state either way; this keeps it if the app is gone before the next write
        Journal journal = Store.journal(c);
        journal.flush(5000);
        PublicKey key = ReportCipher.publicKey(asset(c, PUBLIC_KEY_ASSET));

        File dir = new File(c.getCacheDir(), "bugreport");
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
        File out = new File(dir, "factsofplay_bugreport_" + stamp + ".zip");
        File inner = new File(dir, "inner.zip.tmp");

        JSONObject report = Share.reportJson(c, Store.history(c));
        List<BugBundle.Part> fixed = new ArrayList<>();
        fixed.add(BugBundle.Part.of("message.txt", message == null ? "" : message));
        int n = 0;
        JSONArray photoErrors = new JSONArray();
        if (photos != null)
            for (Uri u : photos) {
                n++;
                try {
                    fixed.add(BugBundle.Part.of(String.format(Locale.US, "photos/%02d.jpg", n), photo(c.getContentResolver(), u)));
                } catch (Exception e) {
                    photoErrors.put(String.format(Locale.US, "%02d: %s", n, e));
                }
            }
        File[] shots = Store.failShotDir(c).listFiles((d, name) -> name.endsWith(".jpg"));
        if (shots != null) for (File f : shots) fixed.add(BugBundle.Part.of("failshots/" + f.getName(), f));
        // the frame gate's input (engine/GateRecorder; replay: engine/GateReplay), with the minute still open while the
        // service runs
        CaptureService.flushGate(5000);
        // the newest within a budget, so that the chunks never make the report too large (the oldest go first)
        long otherBytes = 0;
        for (BugBundle.Part p : fixed) otherBytes += p.bytes();
        com.factsofplay.dungeonrush.engine.GateFiles.Selection gate = com.factsofplay.dungeonrush.engine.GateFiles.newestWithin(
                com.factsofplay.dungeonrush.engine.GateFiles.files(Store.gateDir(c)),
                com.factsofplay.dungeonrush.engine.GateFiles.reportBudget(otherBytes, BugBundle.MAX_BYTES));
        for (File f : gate.kept) fixed.add(BugBundle.Part.of("gate/" + f.getName(), f));

        Map<String, List<File>> hours = journal.hours();
        final int photoCount = n;
        android.content.pm.PackageInfo pkgInfo = null;
        try {
            pkgInfo = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (Exception ignored) {
        }
        final android.content.pm.PackageInfo pkg = pkgInfo;
        BugBundle.fit(BugBundle.dropSteps(hours.keySet()), BugBundle.MAX_BYTES, (kept, dropped) -> {
            JSONObject meta = new JSONObject();
            // 2: gate/<start epoch ms>.xz, the frame gate's recording (1.1.15)
            meta.put("format", 2);
            meta.put("gateChunks", gate.kept.size());
            meta.put("gateMinutes", gate.minutes());
            meta.put("gateBytes", gate.bytes);
            // older chunks left out to stay within the budget (GateFiles.REPORT_BUDGET)
            meta.put("gateChunksDropped", gate.dropped);
            // days ("2026-12-14") and hours of the newest day ("2026-12-15.08"); the oldest ones were left out so
            // the file fits a GitHub attachment
            meta.put("journalKept", new JSONArray(kept));
            meta.put("journalDropped", new JSONArray(dropped));
            meta.put("photos", photoCount);
            if (photoErrors.length() > 0) meta.put("photoErrors", photoErrors);
            // a reinstall deletes the app's data and journal: the install and update times show it
            if (pkg != null) {
                java.time.ZoneId zone = java.time.ZoneId.systemDefault();
                meta.put("firstInstallTime", pkg.firstInstallTime);
                meta.put("lastUpdateTime", pkg.lastUpdateTime);
                meta.put("firstInstall", BugBundle.isoTime(pkg.firstInstallTime, zone));
                meta.put("lastUpdate", BugBundle.isoTime(pkg.lastUpdateTime, zone));
            }
            report.put("bugReport", meta);
            List<BugBundle.Part> parts = new ArrayList<>();
            parts.add(BugBundle.Part.of("report.json", report.toString(1)));
            parts.addAll(fixed);
            for (Map.Entry<String, List<File>> h : hours.entrySet())
                if (kept.contains(h.getKey()) || kept.contains(h.getKey().substring(0, 10)))
                    for (File f : h.getValue()) parts.add(BugBundle.Part.of("journal/" + f.getName(), f));
            BugBundle.writeInner(parts, inner);
            BugBundle.writeOuter(inner, key, out);
            inner.delete();
            return out.length();
        });
        return out;
    }

    /** The GitHub "new issue" page, bug report form, with the app version, game version and phone filled in. */
    public static String issueUrl(Context c) {
        String app = "";
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            long code = android.os.Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            app = pi.versionName + " (" + code + ")";
        } catch (Exception ignored) {
        }
        String device = android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", Android "
                + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")";
        return IssueLink.url(app, Share.gameVersion(c), device);
    }

    /** Opens the issue page in the browser: the browser goes online, the app does not. */
    public static Intent issueIntent(Context c) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(issueUrl(c))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Android's save dialog for the built file (ACTION_CREATE_DOCUMENT); its result's Uri goes to {@link #saveTo}. */
    public static Intent saveIntent(File report) {
        return new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(MIME)
                .putExtra(Intent.EXTRA_TITLE, report.getName());
    }

    /** Copies the built file to where the user chose to save it. */
    public static void saveTo(Context c, File report, Uri dest) throws IOException {
        try (InputStream in = new FileInputStream(report); OutputStream o = c.getContentResolver().openOutputStream(dest, "w")) {
            if (o == null) throw new IOException("cannot write " + dest);
            byte[] buf = new byte[1 << 16];
            for (int r; (r = in.read(buf)) > 0; ) o.write(buf, 0, r);
        }
    }

    /** A photo from the picker: upright (EXIF orientation applied), long edge at most 1920 px, JPEG quality 85. */
    static byte[] photo(ContentResolver cr, Uri u) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = cr.openInputStream(u)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("not an image");
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = PhotoScale.sampleSize(bounds.outWidth, bounds.outHeight, PhotoScale.MAX_EDGE);
        Bitmap b;
        try (InputStream in = cr.openInputStream(u)) {
            b = BitmapFactory.decodeStream(in, null, o);
        }
        if (b == null) throw new IOException("not an image");
        int[] size = PhotoScale.target(b.getWidth(), b.getHeight(), PhotoScale.MAX_EDGE);
        Matrix m = new Matrix();
        m.postScale(size[0] / (float) b.getWidth(), size[1] / (float) b.getHeight());
        int degrees = rotation(cr, u);
        if (degrees != 0) m.postRotate(degrees);
        Bitmap s = m.isIdentity() ? b : Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        ByteArrayOutputStream jpg = new ByteArrayOutputStream();
        s.compress(Bitmap.CompressFormat.JPEG, PhotoScale.JPEG_QUALITY, jpg);
        if (s != b) s.recycle();
        b.recycle();
        return jpg.toByteArray();
    }

    private static int rotation(ContentResolver cr, Uri u) {
        try (InputStream in = cr.openInputStream(u)) {
            if (in == null) return 0;
            int o = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL);
            switch (o) {
                case android.media.ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case android.media.ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case android.media.ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    private static String asset(Context c, String name) throws IOException {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int r; (r = in.read(buf)) > 0; ) b.write(buf, 0, r);
            return b.toString(StandardCharsets.UTF_8.name());
        }
    }
}

package com.factsofplay.dungeonrush.engine;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.SoftReference;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.Inflater;

/**
 * Test screenshots without java.awt / ImageIO (not available to Android unit tests): a small PNG reader for 8-bit
 * RGB / RGBA, non-interlaced images. The screenshots are stored as crops of the regions the tests read; the PNG's
 * "crop" text chunk ("fullWidth,fullHeight,x,y") puts them back at their place on the full screen, and pixels
 * outside the crop are black.
 */
final class TestImage {
    private TestImage() {}

    /**
     * Decoded screenshots by resource name. The pixels are read-only and several tests read the same screenshots (the
     * glyph templates are learned from all of them for every held-out case), so each is decoded once per test JVM. Soft
     * references let the collector drop them when the heap runs short.
     */
    private static final Map<String, SoftReference<BadgeSampler.Pixels>> DECODED = new ConcurrentHashMap<>();

    static BadgeSampler.Pixels load(String resource) throws IOException {
        SoftReference<BadgeSampler.Pixels> ref = DECODED.get(resource);
        BadgeSampler.Pixels px = ref == null ? null : ref.get();
        if (px == null) {
            px = decode(resource);
            DECODED.put(resource, new SoftReference<>(px));
        }
        return px;
    }

    private static BadgeSampler.Pixels decode(String resource) throws IOException {
        try (InputStream raw = TestImage.class.getClassLoader().getResourceAsStream(resource)) {
            // The game screenshots are not published; tests that need them skip without them.
            org.junit.Assume.assumeTrue("no resource " + resource, raw != null);
            DataInputStream in = new DataInputStream(raw);
            byte[] sig = new byte[8];
            in.readFully(sig);
            int w = 0, h = 0, channels = 0, fullW = -1, fullH = -1, ox = 0, oy = 0;
            ByteArrayOutputStream idat = new ByteArrayOutputStream();
            while (true) {
                int len = in.readInt();
                byte[] type = new byte[4];
                in.readFully(type);
                byte[] data = new byte[len];
                in.readFully(data);
                in.readInt();   // CRC
                String t = new String(type, StandardCharsets.US_ASCII);
                if (t.equals("IHDR")) {
                    w = be(data, 0);
                    h = be(data, 4);
                    int depth = data[8] & 255, colour = data[9] & 255, interlace = data[12] & 255;
                    if (depth != 8 || interlace != 0 || (colour != 2 && colour != 6))
                        throw new IOException(resource + ": only 8-bit RGB/RGBA non-interlaced PNG");
                    channels = colour == 2 ? 3 : 4;
                } else if (t.equals("IDAT")) {
                    idat.write(data);
                } else if (t.equals("tEXt")) {
                    String s = new String(data, StandardCharsets.ISO_8859_1);
                    if (s.startsWith("crop\0")) {
                        String[] f = s.substring(5).split(",");
                        fullW = Integer.parseInt(f[0]); fullH = Integer.parseInt(f[1]);
                        ox = Integer.parseInt(f[2]); oy = Integer.parseInt(f[3]);
                    }
                } else if (t.equals("IEND")) {
                    break;
                }
            }
            int stride = w * channels;
            byte[] packed = inflate(idat.toByteArray(), (stride + 1) * h);
            int[] rgb = new int[w * h];
            byte[] prev = new byte[stride], cur = new byte[stride];
            for (int y = 0; y < h; y++) {
                int f = packed[y * (stride + 1)] & 255;
                System.arraycopy(packed, y * (stride + 1) + 1, cur, 0, stride);
                for (int i = 0; i < stride; i++) {
                    int a = i >= channels ? cur[i - channels] & 255 : 0, b = prev[i] & 255, c = i >= channels ? prev[i - channels] & 255 : 0;
                    int x = cur[i] & 255;
                    switch (f) {
                        case 1: x += a; break;
                        case 2: x += b; break;
                        case 3: x += (a + b) / 2; break;
                        case 4: x += paeth(a, b, c); break;
                        default: break;
                    }
                    cur[i] = (byte) x;
                }
                for (int x = 0; x < w; x++)
                    rgb[y * w + x] = (cur[x * channels] & 255) << 16 | (cur[x * channels + 1] & 255) << 8 | (cur[x * channels + 2] & 255);
                byte[] tmp = prev; prev = cur; cur = tmp;
            }
            final int W = w, H = h, OX = ox, OY = oy;
            final int fw = fullW < 0 ? w : fullW, fh = fullH < 0 ? h : fullH;
            return new BadgeSampler.Pixels() {
                @Override public int width() { return fw; }
                @Override public int height() { return fh; }
                @Override public int rgb(int x, int y) {
                    int cx = x - OX, cy = y - OY;
                    return cx < 0 || cy < 0 || cx >= W || cy >= H ? 0 : rgb[cy * W + cx];
                }
            };
        }
    }

    static int be(byte[] d, int o) {
        return (d[o] & 255) << 24 | (d[o + 1] & 255) << 16 | (d[o + 2] & 255) << 8 | (d[o + 3] & 255);
    }

    static int paeth(int a, int b, int c) {
        int p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
        return pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
    }

    static byte[] inflate(byte[] z, int size) throws IOException {
        Inflater inf = new Inflater();
        inf.setInput(z);
        byte[] out = new byte[size];
        int n = 0;
        try {
            while (n < size && !inf.finished()) {
                int k = inf.inflate(out, n, size - n);
                if (k == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                n += k;
            }
        } catch (java.util.zip.DataFormatException e) {
            throw new IOException(e);
        } finally {
            inf.end();
        }
        if (n != size) throw new IOException("PNG data short: " + n + " of " + size);
        return out;
    }
}

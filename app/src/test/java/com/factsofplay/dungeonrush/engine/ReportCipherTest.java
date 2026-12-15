package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.util.Arrays;
import java.util.Random;

import javax.crypto.AEADBadTagException;

import org.junit.BeforeClass;
import org.junit.Test;

/** The encrypted report format (report.enc): what goes in comes out with the private key, and nothing else opens it. */
public class ReportCipherTest {
    static KeyPair pair;

    @BeforeClass
    public static void keys() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        pair = g.generateKeyPair();
    }

    static byte[] encrypt(PublicKey key, byte[] plain) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ReportCipher.encrypt(key, new ByteArrayInputStream(plain), out);
        return out.toByteArray();
    }

    @Test
    public void roundTripAndLayout() throws Exception {
        byte[] plain = new byte[200_000];
        new Random(1).nextBytes(plain);
        byte[] enc = encrypt(pair.getPublic(), plain);
        assertArrayEquals(plain, ReportCipher.decrypt(pair.getPrivate(), enc));
        assertEquals(plain.length + ReportCipher.overhead(pair.getPublic()), enc.length);
        assertArrayEquals("FDRE".getBytes(StandardCharsets.US_ASCII), Arrays.copyOf(enc, 4));
        assertEquals(1, enc[4]);
        assertArrayEquals(ReportCipher.keyId(pair.getPublic()), ReportCipher.keyIdOf(enc));
        assertEquals(256, ((enc[13] & 0xff) << 8) | (enc[14] & 0xff));   // RSA-2048: 256-byte wrapped key
        // a fresh key and nonce every time
        assertFalse(Arrays.equals(enc, encrypt(pair.getPublic(), plain)));
        assertArrayEquals(new byte[0], ReportCipher.decrypt(pair.getPrivate(), encrypt(pair.getPublic(), new byte[0])));
    }

    @Test
    public void aChangedByteOrAnotherKeyFails() throws Exception {
        byte[] enc = encrypt(pair.getPublic(), "report".getBytes(StandardCharsets.UTF_8));
        for (int at : new int[]{6, 20, enc.length - 20, enc.length - 1}) {   // key id (authenticated), wrapped key, nonce, tag
            byte[] bad = enc.clone();
            bad[at] ^= 1;
            try {
                ReportCipher.decrypt(pair.getPrivate(), bad);
                fail("changed byte " + at + " was accepted");
            } catch (GeneralSecurityException expected) {
            }
        }
        byte[] tail = enc.clone();
        tail[enc.length - 3] ^= 1;
        assertThrows(AEADBadTagException.class, () -> ReportCipher.decrypt(pair.getPrivate(), tail));
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        assertThrows(GeneralSecurityException.class, () -> ReportCipher.decrypt(g.generateKeyPair().getPrivate(), enc));
    }

    @Test
    public void notAReport() {
        assertThrows(GeneralSecurityException.class, () -> ReportCipher.decrypt(pair.getPrivate(), new byte[5]));
        byte[] wrongMagic = new byte[100];
        assertThrows(GeneralSecurityException.class, () -> ReportCipher.decrypt(pair.getPrivate(), wrongMagic));
        byte[] v2 = new byte[100];
        System.arraycopy(ReportCipher.MAGIC, 0, v2, 0, 4);
        v2[4] = 2;
        GeneralSecurityException e = assertThrows(GeneralSecurityException.class, () -> ReportCipher.decrypt(pair.getPrivate(), v2));
        assertTrue(e.getMessage().contains("version 2"));
        byte[] shortKey = new byte[30];
        System.arraycopy(ReportCipher.MAGIC, 0, shortKey, 0, 4);
        shortKey[4] = 1;
        shortKey[13] = 2;   // claims a 512-byte wrapped key in a 30-byte file
        assertThrows(GeneralSecurityException.class, () -> ReportCipher.decrypt(pair.getPrivate(), shortKey));
    }

    /** The key the app ships (assets/bugreport_public.pem) is an RSA-4096 public key. */
    @Test
    public void shippedPublicKey() throws Exception {
        File pem = new File("src/main/assets/bugreport_public.pem");
        assertTrue(pem.getAbsolutePath(), pem.exists());
        String text = new String(Files.readAllBytes(pem.toPath()), StandardCharsets.US_ASCII);
        assertTrue(text.startsWith("-----BEGIN PUBLIC KEY-----"));
        assertFalse(text.contains("PRIVATE"));
        PublicKey k = ReportCipher.publicKey(text);
        assertEquals(4096, ((java.security.interfaces.RSAPublicKey) k).getModulus().bitLength());
        assertEquals(4 + 1 + 8 + 2 + 512 + 12 + 16, ReportCipher.overhead(k));
    }
}

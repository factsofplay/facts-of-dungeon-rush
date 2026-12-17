package com.factsofplay.dungeonrush.engine;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;

/**
 * The bug report's encryption (report.enc), platform crypto only. A fresh AES-256-GCM key encrypts the report; the
 * maintainer's RSA public key wraps that key (RSA-OAEP, SHA-256, MGF1 SHA-256). Only the maintainer's private key opens it.
 *
 * <pre>
 * offset  size  field
 * 0       4     magic "FDRE" (Facts of Dungeon Rush, Encrypted report)
 * 4       1     format version, 1
 * 5       8     key id: the first 8 bytes of SHA-256 over the public key's DER (SubjectPublicKeyInfo)
 * 13      2     n: length of the wrapped key, big-endian (512 for RSA-4096)
 * 15      n     the AES key, RSA-OAEP wrapped
 * 15+n    12    the GCM nonce
 * 27+n    ...   AES-256-GCM ciphertext, its 16-byte tag at the end
 * </pre>
 *
 * The header (bytes 0 to 27+n) is the GCM additional data, so a changed header fails like a changed ciphertext.
 * The format does not depend on how the file travels (a GitHub attachment today, an upload later).
 * tools/decrypt_report.py reads it; docs: docs/bug-report-format.md.
 */
public final class ReportCipher {
    private ReportCipher() {}

    public static final byte[] MAGIC = {'F', 'D', 'R', 'E'};
    public static final int VERSION = 1;
    static final int KEY_ID_BYTES = 8, NONCE_BYTES = 12, TAG_BITS = 128;

    private static final OAEPParameterSpec OAEP = new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT);

    /** An RSA public key from PEM text ("-----BEGIN PUBLIC KEY-----", SubjectPublicKeyInfo). */
    public static PublicKey publicKey(String pem) throws GeneralSecurityException {
        String b64 = pem.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(b64)));
    }

    public static byte[] keyId(PublicKey key) throws GeneralSecurityException {
        return Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(key.getEncoded()), KEY_ID_BYTES);
    }

    /** Bytes the encryption adds to the plain text: header and tag. */
    public static int overhead(PublicKey key) throws GeneralSecurityException {
        return MAGIC.length + 1 + KEY_ID_BYTES + 2 + wrappedLength(key) + NONCE_BYTES + TAG_BITS / 8;
    }

    private static int wrappedLength(PublicKey key) {
        return (((java.security.interfaces.RSAPublicKey) key).getModulus().bitLength() + 7) / 8;
    }

    /** Encrypts all of {@code plain} into {@code out} (not closed), in 64 KB steps. */
    public static void encrypt(PublicKey key, InputStream plain, OutputStream out) throws GeneralSecurityException, IOException {
        SecureRandom rnd = new SecureRandom();
        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256, rnd);
        SecretKey aes = kg.generateKey();
        byte[] nonce = new byte[NONCE_BYTES];
        rnd.nextBytes(nonce);

        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(Cipher.ENCRYPT_MODE, key, OAEP, rnd);
        byte[] wrapped = rsa.doFinal(aes.getEncoded());

        ByteArrayOutputStream hb = new ByteArrayOutputStream();
        DataOutputStream h = new DataOutputStream(hb);
        h.write(MAGIC);
        h.writeByte(VERSION);
        h.write(keyId(key));
        h.writeShort(wrapped.length);
        h.write(wrapped);
        h.write(nonce);
        byte[] header = hb.toByteArray();
        out.write(header);

        Cipher gcm = Cipher.getInstance("AES/GCM/NoPadding");
        gcm.init(Cipher.ENCRYPT_MODE, aes, new GCMParameterSpec(TAG_BITS, nonce));
        gcm.updateAAD(header);
        byte[] buf = new byte[1 << 16];
        for (int n; (n = plain.read(buf)) > 0; ) {
            byte[] c = gcm.update(buf, 0, n);
            if (c != null) out.write(c);
        }
        out.write(gcm.doFinal());
    }

    /** The format's reader (tests, a later server): the plain text, or an exception for a wrong key or a changed byte. */
    public static byte[] decrypt(PrivateKey key, byte[] file) throws GeneralSecurityException {
        ByteBuffer b = ByteBuffer.wrap(file);
        byte[] magic = new byte[MAGIC.length];
        if (file.length < MAGIC.length + 3 + KEY_ID_BYTES) throw new GeneralSecurityException("too short");
        b.get(magic);
        if (!Arrays.equals(magic, MAGIC)) throw new GeneralSecurityException("not an encrypted report");
        int version = b.get() & 0xff;
        if (version != VERSION) throw new GeneralSecurityException("unknown format version " + version);
        b.position(b.position() + KEY_ID_BYTES);
        int n = b.getShort() & 0xffff;
        if (b.remaining() < n + NONCE_BYTES + TAG_BITS / 8) throw new GeneralSecurityException("too short");
        byte[] wrapped = new byte[n];
        b.get(wrapped);
        byte[] nonce = new byte[NONCE_BYTES];
        b.get(nonce);
        int headerLen = b.position();

        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(Cipher.DECRYPT_MODE, key, OAEP);
        SecretKeySpec aes = new SecretKeySpec(rsa.doFinal(wrapped), "AES");
        Cipher gcm = Cipher.getInstance("AES/GCM/NoPadding");
        gcm.init(Cipher.DECRYPT_MODE, aes, new GCMParameterSpec(TAG_BITS, nonce));
        gcm.updateAAD(file, 0, headerLen);
        return gcm.doFinal(file, headerLen, file.length - headerLen);
    }

    /** The key id written in a file's header. */
    public static byte[] keyIdOf(byte[] file) {
        return Arrays.copyOfRange(file, MAGIC.length + 1, MAGIC.length + 1 + KEY_ID_BYTES);
    }
}

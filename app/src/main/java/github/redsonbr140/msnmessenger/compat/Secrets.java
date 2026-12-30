package github.redsonbr140.msnmessenger.compat;

import android.annotation.TargetApi;
import android.content.Context;
import android.security.KeyPairGeneratorSpec;
import android.util.Base64;
import android.util.Log;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.util.Calendar;

import javax.crypto.Cipher;
import javax.security.auth.x500.X500Principal;

/**
 * Encrypts short texts with a key kept by Android's key store, which even this application cannot read. Android 4.3 or newer.
 * Changing the phone's screen lock may erase the key on old versions; what was encrypted is lost then. Slow: up to a few seconds
 * the first time.
 */
public final class Secrets {
    private static final String STORE = "AndroidKeyStore", ALIAS = "accounts", CIPHER = "RSA/ECB/PKCS1Padding";

    private Secrets() { }

    public static boolean available() { return Compat.atLeast(18); }

    /** Null if this phone cannot do it. */
    public static synchronized String seal(Context context, String text) {
        if (!available()) return null;
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, entry(context, true).getCertificate().getPublicKey());
            String sealed = Base64.encodeToString(cipher.doFinal(text.getBytes("UTF-8")), Base64.NO_WRAP);
            return text.equals(open(context, sealed)) ? sealed : null;
        } catch (Exception e) {   // key stores of some phones fail with runtime exceptions
            Log.w("Secrets", "Cannot encrypt", e);
            return null;
        }
    }

    /** Null if the key is gone. */
    public static synchronized String open(Context context, String sealed) {
        if (!available()) return null;
        try {
            KeyStore.PrivateKeyEntry entry = entry(context, false);
            if (entry == null) return null;
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, entry.getPrivateKey());
            return new String(cipher.doFinal(Base64.decode(sealed, Base64.NO_WRAP)), "UTF-8");
        } catch (Exception e) {
            Log.w("Secrets", "Cannot decrypt", e);
            return null;
        }
    }

    @TargetApi(18) @SuppressWarnings("deprecation")
    private static KeyStore.PrivateKeyEntry entry(Context context, boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        KeyStore.Entry entry = store.getEntry(ALIAS, null);
        if (entry == null && create) {
            Calendar from = Calendar.getInstance(), to = Calendar.getInstance();
            to.add(Calendar.YEAR, 20);
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", STORE);
            generator.initialize(new KeyPairGeneratorSpec.Builder(context).setAlias(ALIAS).setSubject(new X500Principal("CN=" + ALIAS))
                    .setSerialNumber(BigInteger.ONE).setStartDate(from.getTime()).setEndDate(to.getTime()).build());
            generator.generateKeyPair();
            entry = store.getEntry(ALIAS, null);
            if (entry == null) throw new GeneralSecurityException("No key was made");
        }
        return (KeyStore.PrivateKeyEntry) entry;
    }
}

package app.qrierr.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class AppLock {
    private static final String FILE = "qrierr_app_lock";
    private static final int ITERATIONS = 120000;
    private static final int KEY_BITS = 256;
    private final SharedPreferences store;

    AppLock(Context context) {
        store = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    boolean hasPin() { return store.contains("pin_hash") && store.contains("pin_salt"); }

    void setPin(char[] pin) throws Exception {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] hash = derive(pin, salt);
        store.edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply();
    }

    boolean verify(char[] pin) {
        try {
            String saltText = store.getString("pin_salt", null);
            String hashText = store.getString("pin_hash", null);
            if (saltText == null || hashText == null) return false;
            byte[] expected = Base64.decode(hashText, Base64.NO_WRAP);
            byte[] actual = derive(pin, Base64.decode(saltText, Base64.NO_WRAP));
            if (expected.length != actual.length) return false;
            int diff = 0;
            for (int i = 0; i < expected.length; i++) diff |= expected[i] ^ actual[i];
            return diff == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private byte[] derive(char[] pin, byte[] salt) throws Exception {
        KeySpec spec = new PBEKeySpec(pin, salt, ITERATIONS, KEY_BITS);
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    }
}

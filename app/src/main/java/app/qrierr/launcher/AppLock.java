package app.qrierr.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class AppLock {
    private static final String FILE = "qrierr_app_lock";
    private static final int ITERATIONS = 120000;
    private static final int KEY_BITS = 256;
    private static final int MIN_PIN_LENGTH = 4;
    private static final int MAX_PIN_LENGTH = 64;
    private static final int MAX_FAILED_ATTEMPTS = Integer.MAX_VALUE;
    private static final long MAX_LOCKOUT_MILLIS = 30L * 60L * 1000L;
    private final SharedPreferences store;

    AppLock(Context context) {
        store = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    boolean hasPin() { return store.contains("pin_hash") && store.contains("pin_salt"); }

    boolean clearCredentials() { return store.edit().clear().commit(); }

    void setPin(char[] pin) throws Exception {
        if (!isNumericPin(pin) || pin.length < MIN_PIN_LENGTH || pin.length > MAX_PIN_LENGTH) {
            throw new IllegalArgumentException("PIN must contain between 4 and 64 digits.");
        }
        byte[] salt = new byte[16];
        byte[] hash = null;
        try {
            new SecureRandom().nextBytes(salt);
            hash = derive(pin, salt);
            boolean saved = store.edit()
                .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
                .putInt("failed_attempts", 0)
                .putLong("locked_until", 0L)
                .commit();
            if (!saved) throw new IllegalStateException("Could not save App Lock credentials.");
        } finally {
            java.util.Arrays.fill(salt, (byte) 0);
            if (hash != null) java.util.Arrays.fill(hash, (byte) 0);
        }
    }

    boolean isLockedOut() {
        return System.currentTimeMillis() < store.getLong("locked_until", 0L);
    }

    long lockoutRemainingMillis() {
        return Math.max(0L, store.getLong("locked_until", 0L) - System.currentTimeMillis());
    }

    boolean verify(char[] pin) {
        if (isLockedOut()) return false;
        boolean valid = false;
        try {
            String saltText = store.getString("pin_salt", null);
            String hashText = store.getString("pin_hash", null);
            if (isNumericPin(pin) && pin.length >= MIN_PIN_LENGTH && pin.length <= MAX_PIN_LENGTH
                    && saltText != null && hashText != null) {
                byte[] expected = Base64.decode(hashText, Base64.NO_WRAP);
                byte[] salt = Base64.decode(saltText, Base64.NO_WRAP);
                byte[] actual = null;
                try {
                    if (salt.length == 16 && expected.length == KEY_BITS / 8) {
                        actual = derive(pin, salt);
                        int diff = 0;
                        for (int i = 0; i < expected.length; i++) diff |= expected[i] ^ actual[i];
                        valid = diff == 0;
                    }
                } finally {
                    java.util.Arrays.fill(expected, (byte) 0);
                    java.util.Arrays.fill(salt, (byte) 0);
                    if (actual != null) java.util.Arrays.fill(actual, (byte) 0);
                }
            }
        } catch (Exception ignored) {
            valid = false;
        }
        if (valid) {
            store.edit().putInt("failed_attempts", 0).putLong("locked_until", 0L).commit();
            return true;
        }

        int previous = Math.max(0, store.getInt("failed_attempts", 0));
        int attempts = previous == MAX_FAILED_ATTEMPTS ? MAX_FAILED_ATTEMPTS : previous + 1;
        SharedPreferences.Editor editor = store.edit().putInt("failed_attempts", attempts);
        if (attempts >= 5) {
            int lockoutLevel = Math.min(6, attempts - 4);
            long duration = Math.min(MAX_LOCKOUT_MILLIS, 30_000L << (lockoutLevel - 1));
            long now = System.currentTimeMillis();
            long lockedUntil = now > Long.MAX_VALUE - duration ? Long.MAX_VALUE : now + duration;
            editor.putLong("locked_until", lockedUntil);
        }
        editor.commit();
        return false;
    }

    private static boolean isNumericPin(char[] pin) {
        if (pin == null || pin.length == 0) return false;
        for (char digit : pin) if (digit < '0' || digit > '9') return false;
        return true;
    }

    private byte[] derive(char[] pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin, salt, ITERATIONS, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }
}

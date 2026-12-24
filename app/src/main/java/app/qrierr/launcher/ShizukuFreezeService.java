package app.qrierr.launcher;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Minimal Shizuku UserService endpoint used only for package suspend/unsuspend.
 * It deliberately accepts a package name and a boolean, never an arbitrary shell command.
 */
public final class ShizukuFreezeService extends Binder {
    public static final String DESCRIPTOR = "app.qrierr.launcher.IQRierrFreezeService";
    public static final int TRANSACTION_SET_SUSPENDED = IBinder.FIRST_CALL_TRANSACTION;

    public ShizukuFreezeService() {
        attachInterface(null, DESCRIPTOR);
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (code == INTERFACE_TRANSACTION) {
            reply.writeString(DESCRIPTOR);
            return true;
        }
        if (code != TRANSACTION_SET_SUSPENDED) return super.onTransact(code, data, reply, flags);
        data.enforceInterface(DESCRIPTOR);
        String packageName = data.readString();
        boolean suspended = data.readInt() != 0;
        int result = 1;
        String output = "Invalid package name.";
        if (packageName != null && packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) {
            Process process = null;
            try {
                process = new ProcessBuilder("/system/bin/pm", suspended ? "suspend" : "unsuspend", packageName)
                    .redirectErrorStream(true).start();
                StringBuilder response = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (response.length() < 4000) response.append(line).append('\\n');
                    }
                }
                result = process.waitFor();
                output = response.length() == 0 ? (result == 0 ? "OK" : "Package Manager rejected the request.") : response.toString().trim();
            } catch (Exception error) {
                output = error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
                result = 1;
                if (process != null) process.destroy();
            }
        }
        reply.writeNoException();
        reply.writeInt(result);
        reply.writeString(output);
        return true;
    }
}

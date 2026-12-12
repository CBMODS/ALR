package org.alr.util;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

/**
 * Shared "all files access" handling.
 *
 * <p>Android 11+ only exposes {@code /sdcard} through
 * {@link Environment#isExternalStorageManager()}, which is not a runtime permission:
 * it must be granted from the system settings screen. Older releases use the
 * classic READ/WRITE_EXTERNAL_STORAGE runtime permission.</p>
 */
public final class StorageHelper {
    public static final int REQUEST_STORAGE = 1001;

    /** Guards the automatic prompt so it appears once per process, not on every onResume. */
    private static boolean prompted;

    private final Activity activity;

    public StorageHelper(Activity activity) {
        this.activity = activity;
    }

    public boolean hasAccess() {
        if (check(Manifest.permission.READ_EXTERNAL_STORAGE)
                && check(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            return true;
        }
        return Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager();
    }

    /**
     * Asks for storage access. On Android 11+ this opens the app's "all files
     * access" screen; older versions show the runtime permission dialog.
     */
    public void request() {
        if (Build.VERSION.SDK_INT >= 30) {
            openSettings();
        } else {
            activity.requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_STORAGE);
        }
    }

    public void openSettings() {
        try {
            Intent intent;
            if (Build.VERSION.SDK_INT >= 30) {
                intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + activity.getPackageName()));
            } else {
                intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + activity.getPackageName()));
            }
            activity.startActivity(intent);
        } catch (Exception e) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + activity.getPackageName())));
            } catch (Exception ignored) {
            }
        }
    }

    /** @return true when {@code requestCode} belongs to this helper. */
    public boolean handles(int requestCode) {
        return requestCode == REQUEST_STORAGE;
    }

    /**
     * Requests access the first time the app is opened in a process.
     * Never interrupts an existing grant.
     */
    public static void promptOnLaunch(Activity activity) {
        if (prompted) return;
        StorageHelper helper = new StorageHelper(activity);
        if (helper.hasAccess()) return;
        prompted = true;
        helper.request();
    }

    private boolean check(String permission) {
        return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }
}

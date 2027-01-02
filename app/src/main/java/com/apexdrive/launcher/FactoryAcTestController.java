package com.apexdrive.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.apexdrive.launcher.services.AcOverlayService;
import com.apexdrive.launcher.ui.Skin;
import com.apexdrive.launcher.utils.Notifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Interactive car-test helper for disabling Topway's factory AC popup (com.tw.service AirPanel).
 *
 * Uses only standard Android Settings intents and reversible Settings.System writes (with explicit
 * user action and Restore) while showing the live Topway packages and AC-related system keys
 * discovered on the head unit.
 */
final class FactoryAcTestController {

    private static final String PREF_BACKUP = "ad_factory_ac_test";
    private static final String[] TOPWAY_AC_PACKAGES = {
            "com.tw.service",
            "com.tw.carinfoservice",
            "com.tw.canbus",
            "com.syu.canbus",
            "com.ts.canbus"
    };
    private static final String[] CAR_SETTINGS_PACKAGES = {
            "com.tw.carsettings",
            "com.tw.settings",
            "com.ts.factory",
            "com.syu.settings"
    };
    private static final Pattern AC_KEY_PATTERN = Pattern.compile(
            "(?i).*(air|ac_show|ac_disp|ac_pop|ac_ui|ac_info|hvac|climate|canbus.*air|air.*show|air.*disp|air.*pop|air.*panel).*");
    private static final Pattern AC_TOGGLE_PATTERN = Pattern.compile(
            "(?i).*(air|ac|hvac|climate).*(show|disp|pop|ui|panel|info|enable|switch).*|.*(show|disp|pop).*(air|ac|hvac|climate).*");

    private FactoryAcTestController() {}

    static void showDialog(Activity activity, Skin skin, Notifier notifier) {
        if (activity == null || activity.isFinishing()) return;

        final List<String> foundAcPkgs = installedPackages(activity, TOPWAY_AC_PACKAGES);
        final List<String> foundSettingsPkgs = installedPackages(activity, CAR_SETTINGS_PACKAGES);
        final Map<String, String> acKeys = scanAcSystemKeys(activity);
        final SharedPreferences backup = activity.getSharedPreferences(PREF_BACKUP, Activity.MODE_PRIVATE);
        final boolean hasBackup = !backup.getAll().isEmpty();

        float d = activity.getResources().getDisplayMetrics().density;
        int p20 = Math.round(20 * d);
        int p12 = Math.round(12 * d);
        int h56 = Math.round(56 * d);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(p20, p20, p20, p20);
        root.setBackground(skin.background(R.drawable.ad_bg_glass_sheet));

        TextView title = new TextView(activity);
        title.setText(R.string.ad_test_disable_factory_ac);
        title.setTextSize(22);
        title.setTextColor(skin.color(R.color.ad_label_1));
        root.addView(title);

        TextView info = new TextView(activity);
        info.setTextSize(15);
        info.setTextColor(skin.color(R.color.ad_label_2));
        info.setPadding(0, p12 / 2, 0, p12);
        info.setText(buildSummary(activity, foundAcPkgs, foundSettingsPkgs, acKeys, hasBackup));
        root.addView(info);

        final AlertDialog[] holder = new AlertDialog[1];

        String primaryPkg = foundAcPkgs.isEmpty() ? "com.tw.service" : foundAcPkgs.get(0);
        addButton(activity, root, skin, h56, p12,
                "1. Disable " + primaryPkg + " overlay permission", true, v -> {
                    if (!openOverlayPermission(activity, primaryPkg)) {
                        openAppInfo(activity, primaryPkg, notifier);
                    }
                });

        addButton(activity, root, skin, h56, p12,
                "2. Open " + primaryPkg + " App Info (Force stop / Permissions)", false,
                v -> openAppInfo(activity, primaryPkg, notifier));

        addButton(activity, root, skin, h56, p12,
                hasBackup ? "3. Restore factory AC Settings.System keys"
                        : "3. Test toggling Settings.System AC keys to 0", false, v -> {
                    if (hasBackup) {
                        int restored = restoreKeys(activity, backup);
                        notifier.show(Notifier.Kind.INFO, "Restored " + restored + " system key(s)",
                                "Spin the A/C dial to check factory popup");
                    } else {
                        testDisableViaSystemKeys(activity, acKeys, backup, notifier);
                    }
                    if (holder[0] != null) holder[0].dismiss();
                });

        addButton(activity, root, skin, h56, p12,
                "4. Open head-unit Car Settings (Canbus / AC Display)", false, v -> {
                    if (!openFirstPackage(activity, foundSettingsPkgs)) {
                        try {
                            activity.startActivity(new Intent(Settings.ACTION_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Exception e) {
                            notifier.show(Notifier.Kind.ALERT, "Can't open Android Settings");
                        }
                    }
                });

        addButton(activity, root, skin, h56, p12,
                "5. Preview ApexDrive AC HUD (3 s test)", false, v -> {
                    if (!AcOverlayService.canDrawOverlays(activity)) {
                        notifier.show(Notifier.Kind.INFO, "Overlay permission needed for ApexDrive preview");
                        Intent perm = AcOverlayService.createOverlayPermissionIntent(activity);
                        if (perm != null) {
                            try { activity.startActivity(perm); } catch (Exception ignored) {}
                        }
                    } else if (AcOverlayService.showTestPreview(activity)) {
                        notifier.show(Notifier.Kind.INFO, "Showing ApexDrive AC HUD preview");
                    } else {
                        notifier.show(Notifier.Kind.ALERT, "Preview failed: " + AcOverlayService.getLastError());
                    }
                });

        addButton(activity, root, skin, h56, p12, "Close", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
        });

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(root);
        AlertDialog dialog = new AlertDialog.Builder(activity).setView(scroll).create();
        holder[0] = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setDimAmount(0.55f);
        }
        dialog.show();
    }

    private static void addButton(Activity activity, LinearLayout parent, Skin skin,
                                  int heightPx, int topMarginPx, String label, boolean primary,
                                  android.view.View.OnClickListener click) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(skin.color(primary ? R.color.ad_on_accent : R.color.ad_label_1));
        b.setBackground(skin.background(primary ? R.drawable.ad_bg_btn_primary : R.drawable.ad_bg_btn_secondary));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, heightPx);
        lp.topMargin = topMarginPx;
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        parent.addView(b);
    }

    private static String buildSummary(Activity activity, List<String> acPkgs,
                                       List<String> settingsPkgs, Map<String, String> keys,
                                       boolean hasBackup) {
        StringBuilder sb = new StringBuilder();
        sb.append("Topway's factory AC popup comes from a system window overlay (not a notification). ")
                .append("Test steps 1–4 below, then turn an A/C dial to see if the factory popup stops.\n\n");
        sb.append("Detected AC/CAN apps: ")
                .append(acPkgs.isEmpty() ? "none found" : join(acPkgs)).append('\n');
        sb.append("Car Settings apps: ")
                .append(settingsPkgs.isEmpty() ? "none found" : join(settingsPkgs)).append('\n');
        boolean canWrite = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.System.canWrite(activity);
        sb.append("WRITE_SETTINGS: ").append(canWrite ? "granted" : "not granted")
                .append(" · Backup saved: ").append(hasBackup ? "yes" : "no").append('\n');
        sb.append("Matching Settings.System keys (").append(keys.size()).append("): ");
        if (keys.isEmpty()) {
            sb.append("none matched");
        } else {
            int shown = 0;
            for (Map.Entry<String, String> e : keys.entrySet()) {
                if (shown++ > 0) sb.append(", ");
                if (shown > 8) { sb.append("…"); break; }
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
        }
        return sb.toString();
    }

    private static void testDisableViaSystemKeys(Activity activity, Map<String, String> keys,
                                                 SharedPreferences backup, Notifier notifier) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(activity)) {
            notifier.show(Notifier.Kind.INFO, "Allow 'Modify system settings' first, then tap again");
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        Uri.parse("package:" + activity.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(i);
            } catch (Exception e) {
                notifier.show(Notifier.Kind.ALERT, "Can't open Modify System Settings");
            }
            return;
        }

        List<String> targets = new ArrayList<>();
        for (Map.Entry<String, String> e : keys.entrySet()) {
            if (AC_TOGGLE_PATTERN.matcher(e.getKey()).matches()) {
                targets.add(e.getKey());
            }
        }
        if (targets.isEmpty()) {
            notifier.show(Notifier.Kind.INFO, "No AC display keys found in Settings.System",
                    "Try step 1 (overlay permission) or step 4 (Car Settings)");
            return;
        }

        SharedPreferences.Editor ed = backup.edit();
        int changed = 0;
        for (String key : targets) {
            String prev = keys.get(key);
            try {
                ed.putString(key, prev != null ? prev : "");
                Settings.System.putInt(activity.getContentResolver(), key, 0);
                changed++;
            } catch (Exception ignored) {}
        }
        ed.apply();
        notifier.show(Notifier.Kind.INFO, "Set " + changed + " AC key(s) to 0",
                "Turn an A/C dial now to test (tap again to restore)");
    }

    private static int restoreKeys(Activity activity, SharedPreferences backup) {
        int count = 0;
        for (Map.Entry<String, ?> e : backup.getAll().entrySet()) {
            try {
                Settings.System.putString(activity.getContentResolver(), e.getKey(), String.valueOf(e.getValue()));
                count++;
            } catch (Exception ignored) {}
        }
        backup.edit().clear().apply();
        return count;
    }

    private static List<String> installedPackages(Activity activity, String[] candidates) {
        PackageManager pm = activity.getPackageManager();
        List<String> found = new ArrayList<>();
        for (String pkg : candidates) {
            try {
                pm.getPackageInfo(pkg, 0);
                found.add(pkg);
            } catch (Exception ignored) {}
        }
        return found;
    }

    private static Map<String, String> scanAcSystemKeys(Activity activity) {
        Map<String, String> out = new LinkedHashMap<>();
        Cursor c = null;
        try {
            c = activity.getContentResolver().query(
                    Settings.System.CONTENT_URI, new String[]{"name", "value"}, null, null, null);
            if (c == null) return out;
            while (c.moveToNext()) {
                String name = c.getString(0);
                if (name != null && AC_KEY_PATTERN.matcher(name).matches()) {
                    out.put(name, c.getString(1));
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return out;
    }

    private static boolean openOverlayPermission(Activity activity, String pkg) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (i.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(i);
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static void openAppInfo(Activity activity, String pkg, Notifier notifier) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(i);
        } catch (Exception e) {
            notifier.show(Notifier.Kind.ALERT, "Can't open App Info for " + pkg);
        }
    }

    private static boolean openFirstPackage(Activity activity, List<String> pkgs) {
        PackageManager pm = activity.getPackageManager();
        for (String pkg : pkgs) {
            try {
                Intent launch = pm.getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(launch);
                    return true;
                }
            } catch (Exception ignored) {}
        }
        return false;
    }

    private static String join(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(items.get(i));
        }
        return sb.toString();
    }
}

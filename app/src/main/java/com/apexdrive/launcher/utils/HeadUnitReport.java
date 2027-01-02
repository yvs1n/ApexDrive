package com.apexdrive.launcher.utils;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

/** Only numeric measurements and capability flags may cross the share boundary. */
public final class HeadUnitReport {
    private HeadUnitReport() {}
    public static final String FILE_NAME = "headunit-report.txt";
    public static final String RAW = "vehicle-local.txt";
    public static final String EXPORT_ZIP = "vendor-apps.zip";
    private static final long LIMIT = 25L * 1024 * 1024;

    public static String summary(int sdk, int version, boolean bus, boolean connected, int paired,
                                 boolean overlay, boolean temperature) {
        return "ApexDrive diagnostics\nAndroid API " + sdk + "\nBuild " + version
                + "\nVehicle interface available " + bus + "\nBluetooth connected " + connected
                + "\nPaired device count " + paired + "\nOverlay allowed " + overlay
                + "\nTemperature reading available " + temperature + "\n";
    }

    public static void save(Context context, String name, String report) throws IOException {
        android.util.AtomicFile file = new android.util.AtomicFile(new File(context.getFilesDir(), name));
        FileOutputStream out = file.startWrite();
        try {
            out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException | RuntimeException e) {
            file.failWrite(out);
            throw e;
        }
    }

    public static void deleteReports(Context context) throws IOException {
        for (File dir : new File[]{context.getFilesDir(), context.getExternalFilesDir(null)}) {
            if (dir == null) continue;
            for (String name : new String[]{FILE_NAME, RAW, EXPORT_ZIP}) {
                File file = new File(dir, name);
                new android.util.AtomicFile(file).delete();
                if (file.exists()) throw new IOException("Could not delete report");
            }
        }
    }

    public static final class Plan {
        private final Map<String, File> files = new TreeMap<>();
        private final Map<String, Long> versions = new TreeMap<>();
        public long bytes;
        public int count() { return files.size(); }
    }

    public static Plan plan(Context context) throws IOException {
        Plan plan = new Plan();
        PackageManager pm = context.getPackageManager();
        for (ApplicationInfo app : pm.getInstalledApplications(0)) {
            String pkg = app.packageName;
            if (!pkg.startsWith("com.tw.") && !"com.android.systemui".equals(pkg)
                    && !"com.dofun.variety".equals(pkg)) continue;
            try {
                plan.versions.put(pkg, pm.getPackageInfo(pkg, 0).lastUpdateTime);
            } catch (PackageManager.NameNotFoundException e) { throw new IOException(e); }
            List<String> paths = new ArrayList<>();
            paths.add(app.sourceDir);
            if (app.splitSourceDirs != null) Collections.addAll(paths, app.splitSourceDirs);
            int i = 0;
            for (String path : paths) {
                File apk = new File(path);
                if (!apk.canRead() || apk.length() <= 0 || apk.length() > LIMIT) continue;
                plan.files.put(pkg + "-" + i++ + ".apk", apk);
                plan.bytes += apk.length();
            }
        }
        if (plan.bytes == 0 || plan.bytes > LIMIT) throw new IOException("No readable APKs or total exceeds 25 MiB");
        return plan;
    }

    public static File exportVendorApps(Context context, Plan plan) throws IOException {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) throw new IOException("Storage unavailable");
        File target = new File(dir, EXPORT_ZIP);
        File tmp = File.createTempFile("vendor-", ".tmp", dir);
        try {
            long total = 0;
            byte[] buf = new byte[32768];
            try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(tmp))) {
                for (Map.Entry<String, File> item : plan.files.entrySet()) {
                    out.putNextEntry(new ZipEntry(item.getKey()));
                    try (InputStream in = new FileInputStream(item.getValue())) {
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            total += n;
                            if (total > LIMIT || Thread.currentThread().isInterrupted()) throw new IOException();
                            out.write(buf, 0, n);
                        }
                    }
                    out.closeEntry();
                }
            }
            if (total != plan.bytes || tmp.length() > LIMIT) throw new IOException();
            try (ZipFile zip = new ZipFile(tmp)) {
                if (zip.size() != plan.count()) throw new IOException();
                for (String key : plan.files.keySet()) {
                    ZipEntry entry = zip.getEntry(key);
                    CRC32 crc = new CRC32();
                    try (InputStream in = zip.getInputStream(entry)) {
                        int n;
                        while ((n = in.read(buf)) != -1) crc.update(buf, 0, n);
                    }
                    if (crc.getValue() != entry.getCrc()) throw new IOException();
                }
            }
            Plan current = plan(context);
            if (!plan.versions.equals(current.versions) || !plan.files.equals(current.files)
                    || Thread.currentThread().isInterrupted() || !tmp.renameTo(target)) throw new IOException();
            return target;
        } finally { if (tmp.exists()) tmp.delete(); }
    }

    public static String readInputDevices() {
        File f = new File("/proc/bus/input/devices");
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(f)))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("I:") || line.startsWith("N:") || line.startsWith("H:") || line.startsWith("B: KEY=")) {
                    sb.append(line).append('\n');
                }
            }
        } catch (Exception e) {
            return "not readable: " + e.getClass().getSimpleName() + "\n";
        }
        return sb.length() == 0 ? "(none)\n" : sb.toString();
    }

}

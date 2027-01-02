package com.apexdrive.launcher;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.appcompat.app.AlertDialog;
import com.apexdrive.launcher.services.AcOverlayService;
import com.apexdrive.launcher.services.TopwayBtManager;
import com.apexdrive.launcher.services.TwCarData;
import com.apexdrive.launcher.utils.HeadUnitReport;
import com.apexdrive.launcher.utils.Notifier;

/** Activity-scoped local diagnostics. Only the typed summary has a share action. */
final class ReportController {
    private final MainActivity activity;
    private final Notifier notifier;
    private final java.util.concurrent.ExecutorService reports =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private boolean reportInFlight;
    private android.app.Dialog reportDialog;

    ReportController(MainActivity activity, Notifier notifier) {
        this.activity = activity;
        this.notifier = notifier;
    }

    void close() {
        reports.shutdownNow();
        if (reportDialog != null) reportDialog.dismiss();
    }

    void show(boolean temperature) {
        if (reportInFlight) return;
        TopwayBtManager bt = TopwayBtManager.getInstance();
        String summary = HeadUnitReport.summary(Build.VERSION.SDK_INT, BuildConfig.VERSION_CODE,
                TwCarData.isAvailable(), bt.isConnected(), bt.getPairedDevices().size(),
                AcOverlayService.canDrawOverlays(activity), temperature);
        runReport(() -> {
            HeadUnitReport.save(activity.getApplicationContext(), HeadUnitReport.FILE_NAME, summary);
            return () -> reportDialog = new AlertDialog.Builder(activity)
                    .setTitle("Private copy saved")
                    .setMessage(summary)
                    .setNegativeButton("Close", null)
                    .setNeutralButton("Local tools", (d, w) -> localReportTools())
                    .setPositiveButton("Share summary", (d, w) -> {
                        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, summary);
                        try { activity.startActivity(Intent.createChooser(share, "Send summary")); }
                        catch (RuntimeException e) { notifier.show(Notifier.Kind.ALERT, "No sharing app available"); }
                    }).show();
        });
    }

    private void runReport(java.util.concurrent.Callable<Runnable> work) {
        if (reportInFlight || reports.isShutdown()) return;
        reportInFlight = true;
        reports.execute(() -> {
            try {
                Runnable result = work.call();
                finishReport(result);
            } catch (Exception e) {
                finishReport(() -> notifier.show(Notifier.Kind.ALERT, "Report operation failed",
                        "Check storage, permissions and the 25 MiB export limit"));
            }
        });
    }

    private void finishReport(Runnable result) {
        activity.runOnUiThread(() -> {
            reportInFlight = false;
            if (!activity.isFinishing() && !activity.isDestroyed() && activity.getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) result.run();
        });
    }

    private void localReportTools() {
        Context app = activity.getApplicationContext();
        reportDialog = new AlertDialog.Builder(activity).setTitle("Local files may contain private data")
                .setItems(new String[]{"Listen to car for 20 s (private raw data)",
                        "Review vendor APK export", "Delete reports and vendor archive"}, (d, choice) -> {
                    if (choice == 0) {
                        if (!TwCarData.isAvailable()) {
                            notifier.show(Notifier.Kind.ALERT, "Vehicle interface unavailable");
                            return;
                        }
                        notifier.show(Notifier.Kind.INFO, "Listening for 20 seconds");
                        runReport(() -> {
                            String raw = TwCarData.capture(20000);
                            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                            HeadUnitReport.save(app, HeadUnitReport.RAW, raw);
                            return () -> reportDialog = new AlertDialog.Builder(activity)
                                    .setTitle("Private vehicle capture").setMessage(raw)
                                    .setPositiveButton("Close", null).show();
                        });
                    } else if (choice == 1) {
                        runReport(() -> {
                            HeadUnitReport.Plan plan = HeadUnitReport.plan(app);
                            return () -> reportDialog = new AlertDialog.Builder(activity)
                                    .setTitle("Export vendor software?")
                                    .setMessage("Copy eligible Topway, SystemUI and Dofun APKs to app storage. "
                                            + plan.count() + " files, " + plan.bytes + " bytes. Replaces the previous ZIP. Keep private.")
                                    .setNegativeButton("Cancel", null)
                                    .setPositiveButton("Export", (dialog, which) -> runReport(() -> {
                                        java.io.File zip = HeadUnitReport.exportVendorApps(app, plan);
                                        return () -> notifier.show(Notifier.Kind.OK, "Archive saved", zip.getAbsolutePath());
                                    })).show();
                        });
                    } else {
                        reportDialog = new AlertDialog.Builder(activity).setTitle("Delete all local head unit reports and exports?")
                                .setNegativeButton("Cancel", null).setPositiveButton("Delete", (dialog, which) ->
                                        runReport(() -> {
                                            HeadUnitReport.deleteReports(app);
                                            return () -> notifier.show(Notifier.Kind.OK, "Reports deleted");
                                        })).show();
                    }
                }).show();
    }

}

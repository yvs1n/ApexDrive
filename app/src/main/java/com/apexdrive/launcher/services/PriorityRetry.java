package com.apexdrive.launcher.services;

public final class PriorityRetry {
    public static final long INTERVAL_MS = 6000L;
    private String target = "";
    private long deadline;
    private int attempts;

    public boolean acquire(String mac, long now) {
        String key = TopwayBtManager.canonicalMac(mac);
        if (key.isEmpty()) return false;
        if (!key.equals(target)) {
            reset();
            target = key;
        }
        if (attempts >= 3 || now < deadline) return false;
        attempts++;
        deadline = now + INTERVAL_MS;
        return true;
    }

    public void reset() {
        target = "";
        deadline = 0;
        attempts = 0;
    }
}

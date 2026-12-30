package com.apexdrive.launcher.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds the ordered list of choices for CarPlay, Radio, and Map app pickers (B-07).
 *
 * Keeps parallel {@code displayLabel}, {@code cleanName}, and {@code packageName} fields so
 * names containing parentheses (e.g. "Maps (Go)") are never truncated by string splitting, and
 * prioritizes apps actually installed on the head unit ahead of uninstalled presets.
 *
 * Pure Java (no Android classes) so ordering and label preservation can be unit-tested.
 */
public final class AppPickerList {

    public static final class Entry {
        public final String name;
        public final String packageName;

        public Entry(String name, String packageName) {
            this.name = name != null ? name : "";
            this.packageName = packageName != null ? packageName : "";
        }
    }

    public static final class Item {
        public final String displayLabel;
        public final String cleanName;
        public final String packageName;
        public final boolean installed;

        public Item(String displayLabel, String cleanName, String packageName, boolean installed) {
            this.displayLabel = displayLabel;
            this.cleanName = cleanName;
            this.packageName = packageName;
            this.installed = installed;
        }
    }

    private AppPickerList() {}

    /**
     * Merges known presets with installed launcher apps:
     * 1. Known presets that are installed on this unit (in preset order).
     * 2. Other installed apps (sorted alphabetically, case-insensitive).
     * 3. Known presets that are not installed (in preset order, tagged "(not installed)").
     */
    public static List<Item> build(List<Entry> knownPresets, List<Entry> installedApps) {
        Map<String, String> installedByPkg = new HashMap<>();
        List<Entry> sortedInstalled = new ArrayList<>();
        if (installedApps != null) {
            for (Entry e : installedApps) {
                if (e == null || e.packageName.isEmpty()) continue;
                if (!installedByPkg.containsKey(e.packageName)) {
                    installedByPkg.put(e.packageName, e.name);
                    sortedInstalled.add(e);
                }
            }
        }
        Collections.sort(sortedInstalled, (a, b) -> {
            int cmp = a.name.compareToIgnoreCase(b.name);
            return cmp != 0 ? cmp : a.packageName.compareTo(b.packageName);
        });

        List<Item> result = new ArrayList<>();
        Set<String> added = new HashSet<>();
        List<Entry> missingKnown = new ArrayList<>();

        if (knownPresets != null) {
            for (Entry k : knownPresets) {
                if (k == null || k.packageName.isEmpty() || added.contains(k.packageName)) continue;
                if (installedByPkg.containsKey(k.packageName)) {
                    String clean = !k.name.isEmpty() ? k.name : installedByPkg.get(k.packageName);
                    result.add(new Item(clean + " (" + k.packageName + ")", clean, k.packageName, true));
                    added.add(k.packageName);
                } else {
                    missingKnown.add(k);
                }
            }
        }

        for (Entry app : sortedInstalled) {
            if (added.contains(app.packageName)) continue;
            String clean = !app.name.isEmpty() ? app.name : app.packageName;
            result.add(new Item(clean + " (" + app.packageName + ")", clean, app.packageName, true));
            added.add(app.packageName);
        }

        for (Entry k : missingKnown) {
            if (added.contains(k.packageName)) continue;
            String clean = !k.name.isEmpty() ? k.name : k.packageName;
            result.add(new Item(clean + " (not installed)", clean, k.packageName, false));
            added.add(k.packageName);
        }

        return result;
    }

    public static String[] displayLabels(List<Item> items) {
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            labels[i] = items.get(i).displayLabel;
        }
        return labels;
    }
}

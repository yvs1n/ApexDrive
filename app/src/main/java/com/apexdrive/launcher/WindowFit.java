package com.apexdrive.launcher;

/** Window dimensions are usable dp, independent of display density. Tuned for 1024x600 first. */
final class WindowFit {
    /**
     * Standard head units (1024x600, 800x480) and portrait screens use the full-width bottom OEM dock.
     * Ultrawide displays (>= 1280dp wide and >= 2:1 aspect) move navigation to a slim left rail.
     */
    static boolean bottomRail(int width, int height) {
        return !(width >= 1280 && height > 0 && width >= height * 2);
    }

    /** Horizontal icon + label dock items when bottom dock has enough width per tab. */
    static boolean horizontalDockItems(int width, int height) {
        return bottomRail(width, height) && width >= 640;
    }

    static int columns(int width) {
        return Math.max(1, Math.min(10, Math.max(1, width - 32) / 184));
    }

    /** Stack 2-column cockpits vertically on narrow or tall portrait windows. */
    static boolean stack(int width, int height) {
        return width < 720 || (width > 0 && height > width * 1.15f);
    }

    static int rowHeight(int available, int count, int gap) {
        int minimum = count == 2 && gap == 12 ? 202 : 222;
        return Math.max(minimum, (available - gap * (count - 1)) / Math.max(1, count));
    }
}

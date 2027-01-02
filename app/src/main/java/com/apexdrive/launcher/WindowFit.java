package com.apexdrive.launcher;

/** Window dimensions are usable dp, independent of display density. */
final class WindowFit {
    static boolean bottomRail(int width, int height) {
        return (height > width && width < 960) || (height < 316 && width >= 340);
    }

    static int columns(int width) {
        return Math.max(1, Math.min(10, width / 166));
    }

    static boolean stack(int width, int height) {
        return width < 630 || height > width * 1.2f;
    }

    static int rowHeight(int available, int count, int gap) {
        int minimum = count == 2 && gap == 12 ? 202 : 222;
        return Math.max(minimum, (available - gap * (count - 1)) / Math.max(1, count));
    }
}

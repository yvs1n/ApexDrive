package com.apexdrive.launcher.services;

/** One transport owner per tap. Paused background metadata cannot take the tuner. */
public final class PlaybackPolicy {
    private PlaybackPolicy() {}
    public enum Route { CONTROLLER, TOPWAY, SYSTEM }

    public static boolean keepRadio(boolean radioSelected, boolean otherPlaying) {
        return radioSelected && !otherPlaying;
    }

    static Route route(String displayed, String controller, boolean sessionPlaying, boolean bridge) {
        if (sessionPlaying && controller != null) return Route.CONTROLLER;
        if (bridge && "com.tw.bt".equals(displayed)) return Route.TOPWAY;
        if (controller != null && controller.equals(displayed)) return Route.CONTROLLER;
        return Route.SYSTEM;
    }
}

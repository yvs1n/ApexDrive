# R8 is on for release builds. Most reflection targets framework classes (Bluetooth,
# system properties, the status bar service), which R8 does not rename.
# Keep EmojiCompatInitializer + AppInitializer entry points for deferred post-first-frame init.
-keep class androidx.startup.AppInitializer {
    public static androidx.startup.AppInitializer getInstance(android.content.Context);
    public java.lang.Object initializeComponent(java.lang.Class);
}
-keep class androidx.emoji2.text.EmojiCompatInitializer {
    public <init>();
}

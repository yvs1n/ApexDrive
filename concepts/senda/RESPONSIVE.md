# Senda · proposed Android layout contract

This is a visual prototype. No Android code changes have been made. The launcher currently requests landscape in app/src/main/AndroidManifest.xml and handles screen size and orientation changes itself.

## Before shipping an adaptive APK

- Remove the landscape lock. Handle both Activity recreation and changes to a running window. Recalculate the usable bounds from the current window after system bars, cutouts and any reserved OEM controls. Use dp for available space, sp for text and the actual aspect ratio for instrument geometry. Avoid relying on a device model or pixel resolution.
- Keep the same action order and shared playback, route, call, selected tab and trip state when switching layouts. Keep services and listeners independent of layout changes.
- Start with the three arrangements below. The browser uses illustrative frames. On Android choose the layout by measured fit, including font scale. Use remaining space for the map. Hide secondary trip details before shrinking essential controls. For a short or narrow window where the combined view cannot fit, prioritise turn guidance and media controls and move the full dial to Trip.
- Standard landscape (1024 × 600) uses bottom navigation and a two-column home. Extra-wide (1920 × 720) moves navigation to a side rail. Portrait (720 × 1280) places trip data beside the speedometer, stacks the map and media and uses two rows of three shortcuts.
- Keep touch targets at least 48 dp and aim for 64 dp on primary driving controls. Verify contrast in daylight and at night. Verify labels with enlarged fonts, long translations and right-to-left layouts. Do not use the browser's scaled mockup to infer actual touch sizes.
- Test intermediate formats including square, 800 × 480 and 1280 × 480, multiple densities and live resize while playing audio. Check clipping, focus, steering-wheel actions and saved state. Measure frame times on the original T3L hardware and a portrait device before claiming smoothness. Cache static dial artwork and update only moving elements.

The map, speed, limit, contacts and media in this study are illustrative. No real navigation, telephony or vehicle integration is implied.
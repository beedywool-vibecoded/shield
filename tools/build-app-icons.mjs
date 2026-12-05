// Shield's icons, in the style of every app (the kit's design.md §4): the 12-wave "sunny" shape in
// #4f378b with the glyph in #eaddff. Writes the browser's favicon (web/public/favicon.svg, for
// development) and the Android adaptive icon (vector drawables: foreground, monochrome for themed
// icons, and the #eaddff background). No PNGs: minSdk 26 always uses the adaptive icon.
// The glyph is Material Symbols Rounded "shield", filled (the app glyph is filled, design.md §13): the
// outer contour of the FILL=1 instance (kit tools/glyph.py prints the FILL=0 outline; instantiate the
// font with fontTools' instancer at FILL 1 first). Also writes drawable/ic_shield_glyph.xml, the
// glyph alone for the native "Reels blocked" card (tinted there with the primary role).
// Run: node tools/build-app-icons.mjs
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';

const root = join(import.meta.dirname, '..');
const res = join(root, 'android/app/src/main/res');
// The 12-wave "sunny" shape (0..100 coordinates)
const SHAPE =
    'M99.2,50.0 L98.6,53.2 L96.8,56.2 L94.5,58.9 L92.2,61.3 L90.6,63.8 L89.8,66.5 L89.7,69.6 L89.8,73.0 L89.7,76.6 L88.9,79.8 L87.0,82.4 L84.1,84.1 L80.7,85.1 L77.3,85.5 L74.1,86.0 L71.4,87.0 L69.2,88.9 L67.1,91.4 L65.0,94.2 L62.5,96.6 L59.6,98.2 L56.4,98.6 L53.1,97.7 L50.0,96.0 L47.1,94.1 L44.4,92.7 L41.6,92.0 L38.7,92.2 L35.4,93.0 L31.9,93.6 L28.5,93.7 L25.4,92.6 L23.0,90.5 L21.2,87.5 L20.1,84.1 L19.1,80.9 L17.8,78.2 L15.9,76.2 L13.2,74.6 L10.2,73.0 L7.1,71.1 L4.8,68.7 L3.5,65.8 L3.4,62.5 L4.3,59.1 L5.6,55.8 L6.8,52.8 L7.2,50.0 L6.8,47.2 L5.6,44.2 L4.3,40.9 L3.4,37.5 L3.5,34.2 L4.8,31.3 L7.1,28.9 L10.2,27.0 L13.2,25.4 L15.9,23.8 L17.8,21.8 L19.1,19.1 L20.1,15.9 L21.2,12.5 L23.0,9.5 L25.4,7.4 L28.5,6.3 L31.9,6.4 L35.4,7.0 L38.7,7.8 L41.6,8.0 L44.4,7.3 L47.1,5.9 L50.0,4.0 L53.1,2.3 L56.4,1.4 L59.6,1.8 L62.5,3.4 L65.0,5.8 L67.1,8.6 L69.2,11.1 L71.4,13.0 L74.1,14.0 L77.3,14.5 L80.7,14.9 L84.1,15.9 L87.0,17.6 L88.9,20.2 L89.7,23.4 L89.8,27.0 L89.7,30.4 L89.8,33.5 L90.6,36.2 L92.2,38.7 L94.5,41.1 L96.8,43.8 L98.6,46.8 Z';
// Font units, 960 per em, y up
const GLYPH =
    'M455 88Q320 133 240.0 254.5Q160 376 160 516V705Q160 730 174.5 750.0Q189 770 212 779L452 869Q466 874 480.0 874.0Q494 874 508 869L748 779Q771 770 785.5 750.0Q800 730 800 705V516Q800 376 720.0 254.5Q640 133 505 88Q499 86 493.0 85.0Q487 84 480.0 84.0Q473 84 467.0 85.0Q461 86 455 88Z';

const PURPLE = '#4f378b';
const LAVENDER = '#eaddff';

const svgGlyph = `<g transform="translate(50 50) scale(0.05625) translate(-480 480) scale(1 -1)"><path d="${GLYPH}" fill="${LAVENDER}"/></g>`;
writeFileSync(
    join(root, 'web/public/favicon.svg'),
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><path d="${SHAPE}" fill="${PURPLE}"/>${svgGlyph}</svg>`
);

// Android vector groups apply one transform each, nested like the SVG's chain above
const glyphGroups = (color) => `
        <group android:translateX="50" android:translateY="50">
            <group android:scaleX="0.05625" android:scaleY="0.05625">
                <group android:translateX="-480" android:translateY="480">
                    <group android:scaleY="-1">
                        <path android:fillColor="${color}" android:pathData="${GLYPH}" />
                    </group>
                </group>
            </group>
        </group>`;

/** The 100-unit mark placed on the 108 dp adaptive canvas at `frac` of its width, centred. */
function vector(inner, frac) {
    const k = (108 * frac) / 100;
    const off = (108 - 100 * k) / 2;
    return `<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/build-app-icons.mjs -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group android:translateX="${off.toFixed(3)}" android:translateY="${off.toFixed(3)}">
        <group android:scaleX="${k.toFixed(5)}" android:scaleY="${k.toFixed(5)}">${inner}
        </group>
    </group>
</vector>
`;
}

// 55 % of the canvas, like the PWAs' maskable icons (the template's 0.72 of the 80 % safe zone)
writeFileSync(
    join(res, 'drawable/ic_launcher_foreground.xml'),
    vector(
        `
        <path android:fillColor="${PURPLE}" android:pathData="${SHAPE}" />${glyphGroups(LAVENDER)}`,
        0.55
    )
);
writeFileSync(join(res, 'drawable/ic_launcher_monochrome.xml'), vector(glyphGroups('#FFFFFFFF'), 0.55));
writeFileSync(
    join(res, 'drawable/ic_shield_glyph.xml'),
    `<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/build-app-icons.mjs -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="960"
    android:viewportHeight="960">
    <group android:translateY="960">
        <group android:scaleY="-1">
            <path android:fillColor="#FFFFFFFF" android:pathData="${GLYPH}" />
        </group>
    </group>
</vector>
`
);
writeFileSync(
    join(res, 'values/ic_launcher_background.xml'),
    `<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#EADDFF</color>\n</resources>\n`
);
const adaptive = `<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
`;
writeFileSync(join(res, 'mipmap-anydpi/ic_launcher.xml'), adaptive);
writeFileSync(join(res, 'mipmap-anydpi/ic_launcher_round.xml'), adaptive);
console.log('favicon.svg, adaptive icon written');

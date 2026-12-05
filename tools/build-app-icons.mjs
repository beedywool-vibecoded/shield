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

// The key tag's confirmation screen (KeyActivity) and the wait screen (FrictionActivity: the breathing
// figure, Open, Not now): Material Symbols Rounded, filled, in font units (the same FILL=1 instance as GLYPH)
const SCREEN_GLYPHS = {
    ic_lock_glyph:
        'M240 80Q207 80 183.5 103.5Q160 127 160 160V560Q160 593 183.5 616.5Q207 640 240 640H280V720Q280 803 338.5 861.5Q397 920 480.0 920.0Q563 920 621.5 861.5Q680 803 680 720V640H720Q753 640 776.5 616.5Q800 593 800 560V160Q800 127 776.5 103.5Q753 80 720 80ZM240 160H720Q720 160 720.0 160.0Q720 160 720 160V560Q720 560 720.0 560.0Q720 560 720 560H240Q240 560 240.0 560.0Q240 560 240 560V160Q240 160 240.0 160.0Q240 160 240 160ZM560 360Q560 393 536.5 416.5Q513 440 480.0 440.0Q447 440 423.5 416.5Q400 393 400 360Q400 327 423.5 303.5Q447 280 480.0 280.0Q513 280 536.5 303.5Q560 327 560 360ZM360 640H600V720Q600 770 565.0 805.0Q530 840 480.0 840.0Q430 840 395.0 805.0Q360 770 360 720ZM240 160Q240 160 240.0 160.0Q240 160 240 160V560Q240 560 240.0 560.0Q240 560 240 560H720Q720 560 720.0 560.0Q720 560 720 560V160Q720 160 720.0 160.0Q720 160 720 160Z',
    ic_lock_open_glyph:
        'M240 160H720Q720 160 720.0 160.0Q720 160 720 160V560Q720 560 720.0 560.0Q720 560 720 560H240Q240 560 240.0 560.0Q240 560 240 560V160Q240 160 240.0 160.0Q240 160 240 160ZM560 360Q560 393 536.5 416.5Q513 440 480.0 440.0Q447 440 423.5 416.5Q400 393 400 360Q400 327 423.5 303.5Q447 280 480.0 280.0Q513 280 536.5 303.5Q560 327 560 360ZM240 160Q240 160 240.0 160.0Q240 160 240 160V560Q240 560 240.0 560.0Q240 560 240 560H720Q720 560 720.0 560.0Q720 560 720 560V160Q720 160 720.0 160.0Q720 160 720 160ZM240 80Q207 80 183.5 103.5Q160 127 160 160V560Q160 593 183.5 616.5Q207 640 240 640H520V720Q520 803 578.5 861.5Q637 920 720 920Q795 920 850.5 871.5Q906 823 917 752Q919 739 908.0 729.5Q897 720 880 720Q863 720 852.0 727.0Q841 734 836 750Q825 788 793.5 814.0Q762 840 720 840Q670 840 635.0 805.0Q600 770 600 720V640H720Q753 640 776.5 616.5Q800 593 800 560V160Q800 127 776.5 103.5Q753 80 720 80Z',
    ic_key_glyph:
        'M280.0 360.0Q230 360 195.0 395.0Q160 430 160.0 480.0Q160 530 195.0 565.0Q230 600 280.0 600.0Q330 600 365.0 565.0Q400 530 400.0 480.0Q400 430 365.0 395.0Q330 360 280.0 360.0ZM280 480Q280 480 280.0 480.0Q280 480 280.0 480.0Q280 480 280.0 480.0Q280 480 280 480Q280 480 280.0 480.0Q280 480 280 480H805Q805 480 805.0 480.0Q805 480 805 480Q805 480 805.0 480.0Q805 480 805.0 480.0Q805 480 805.0 480.0Q805 480 805 480Q800 480 793.0 480.0Q786 480 779.0 480.0Q772 480 765.0 480.0Q758 480 752 480H700H643Q638 480 632.0 480.0Q626 480 620.0 480.0Q614 480 607.5 480.0Q601 480 596 480H280Q280 480 280.0 480.0Q280 480 280 480ZM280 240Q357 240 419.0 284.0Q481 328 506 400H520L572 348Q578 342 585.0 339.5Q592 337 600 337Q608 337 615.0 339.5Q622 342 628 348L680 400L750 345Q756 340 763.5 337.5Q771 335 779 336Q787 337 793.5 340.5Q800 344 805 350L895 453Q900 459 902.5 466.0Q905 473 905 481Q905 489 902.0 495.5Q899 502 894 507L853 548Q847 554 839.5 557.0Q832 560 824 560H506Q482 628 421.5 674.0Q361 720 280 720Q180 720 110.0 650.0Q40 580 40 480Q40 380 110.0 310.0Q180 240 280 240Z',
    ic_breath_glyph:
        'M272 160Q242 160 221.0 181.0Q200 202 200 232Q200 253 212.0 271.5Q224 290 244 298L400 360V450Q352 395 292.0 362.5Q232 330 162 322Q145 320 132.5 331.5Q120 343 120 360Q120 377 131.0 389.0Q142 401 159 403Q214 411 260.0 437.0Q306 463 344 508L398 572Q410 586 426.0 593.0Q442 600 460 600H500Q518 600 534.0 593.0Q550 586 562 572L616 508Q654 463 700.0 437.0Q746 411 801 403Q818 401 829.0 389.0Q840 377 840 360Q840 343 827.5 331.5Q815 320 798 322Q728 330 668.0 362.5Q608 395 560 450V360L716 298Q736 290 748.0 271.5Q760 253 760 232Q760 202 739.0 181.0Q718 160 688 160H400V180Q400 206 417.0 223.0Q434 240 460 240H580Q589 240 594.5 245.5Q600 251 600.0 260.0Q600 269 594.5 274.5Q589 280 580 280H460Q418 280 389.0 251.0Q360 222 360 180V160ZM480.0 640.0Q447 640 423.5 663.5Q400 687 400.0 720.0Q400 753 423.5 776.5Q447 800 480.0 800.0Q513 800 536.5 776.5Q560 753 560.0 720.0Q560 687 536.5 663.5Q513 640 480.0 640.0Z',
    ic_open_glyph:
        'M200 120Q167 120 143.5 143.5Q120 167 120 200V760Q120 793 143.5 816.5Q167 840 200 840H440Q457 840 468.5 828.5Q480 817 480.0 800.0Q480 783 468.5 771.5Q457 760 440 760H200Q200 760 200.0 760.0Q200 760 200 760V200Q200 200 200.0 200.0Q200 200 200 200H760Q760 200 760.0 200.0Q760 200 760 200V440Q760 457 771.5 468.5Q783 480 800.0 480.0Q817 480 828.5 468.5Q840 457 840 440V200Q840 167 816.5 143.5Q793 120 760 120ZM760 704 416 360Q405 349 388.0 349.0Q371 349 360.0 360.0Q349 371 349.0 388.0Q349 405 360 416L704 760H600Q583 760 571.5 771.5Q560 783 560.0 800.0Q560 817 571.5 828.5Q583 840 600 840H800Q817 840 828.5 828.5Q840 817 840 800V600Q840 583 828.5 571.5Q817 560 800.0 560.0Q783 560 771.5 571.5Q760 583 760 600Z',
    ic_home_glyph:
        'M240 200H360V400Q360 417 371.5 428.5Q383 440 400 440H560Q577 440 588.5 428.5Q600 417 600 400V200H720V560Q720 560 720.0 560.0Q720 560 720 560L480 740Q480 740 480.0 740.0Q480 740 480 740L240 560Q240 560 240.0 560.0Q240 560 240 560ZM160 200V560Q160 579 168.5 596.0Q177 613 192 624L432 804Q453 820 480.0 820.0Q507 820 528 804L768 624Q783 613 791.5 596.0Q800 579 800 560V200Q800 167 776.5 143.5Q753 120 720 120H600Q583 120 571.5 131.5Q560 143 560 160V360Q560 377 548.5 388.5Q537 400 520 400H440Q423 400 411.5 388.5Q400 377 400 360V160Q400 143 388.5 131.5Q377 120 360 120H240Q207 120 183.5 143.5Q160 167 160 200ZM240 200V560L480 740Q480 740 480.0 740.0Q480 740 480 740L720 560V200H600V400Q600 417 588.5 428.5Q577 440 560 440H400Q383 440 371.5 428.5Q360 417 360 400V200Z',
};
for (const [name, d] of Object.entries(SCREEN_GLYPHS)) {
    writeFileSync(
        join(res, `drawable/${name}.xml`),
        `<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/build-app-icons.mjs -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="960"
    android:viewportHeight="960">
    <group android:translateY="960">
        <group android:scaleY="-1">
            <path android:fillColor="#FFFFFFFF" android:pathData="${d}" />
        </group>
    </group>
</vector>
`
    );
}
console.log('favicon.svg, adaptive icon, screen glyphs written');

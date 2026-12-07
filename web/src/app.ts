// Shield's identity on the web side: main.ts hands it to the kit (`app.use(kit, { app: APP, mark: MARK })`)
// and the pages read it here.
import type { KitApp, KitMark, ThemeConfig } from '@beedywool/kit';
import type { NavItem } from '@beedywool/kit/components/AppShell.vue';

export const APP = {
    /** Shown in the tab title and texts */
    name: 'Shield',
    /** The wordmark at the top of every page */
    brand: 'SHIELD',
    /** Prefix of everything the kit keeps in localStorage ("shield.seed"…) */
    id: 'shield',
} as const satisfies KitApp;

/** The GitHub repository whose releases carry the APK (Settings → About checks it) */
export const REPO = 'beedywool-vibecoded/shield';

/** The mark: the cookie with this filled glyph (the same glyph as the app icon) */
export const MARK: KitMark = { glyph: 'guard' };

/** Four sections: they all fit the phone's bottom bar, no hub. */
export const NAV: NavItem[] = [
    { to: '/', label: 'Shield', icon: 'guard' },
    { to: '/limits', label: 'Limits', icon: 'limits' },
    { to: '/stats', label: 'Stats', icon: 'stats' },
    { to: '/settings', label: 'Settings', icon: 'settings' },
];

/**
 * With the screen-time report on, a fifth section after Stats. Five don't fit the phone's bottom bar
 * (four at most): Settings, the one opened least, goes in the hub's menu there; the rail shows all five.
 */
export function nav(report: boolean): NavItem[] {
    if (!report) return NAV;
    return [
        ...NAV.slice(0, 3),
        { to: '/report', label: 'Report', icon: 'report' },
        { to: '/settings', label: 'Settings', icon: 'settings', mobile: false },
    ];
}

/** No notifications, nothing to tell the Launcher: the kit's defaults, under Shield's own keys */
export const THEME: ThemeConfig = { storageKey: 'shield' };

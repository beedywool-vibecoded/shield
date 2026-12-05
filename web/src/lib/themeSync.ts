// Shield's native screens (the block screen, the wait screen) wear the same colors as the UI. The
// service draws them while the WebView is closed, in whatever mode the phone is in then, so both
// palettes of the current seed are sent (the kit's own scheme, light and dark), with the person's mode
// ("shield.mode" in the kit's storage). Sent again whenever the theme changes (seed, mode, Launcher).
import { MaterialDynamicColors as C } from '@material/material-color-utilities';
import { external, mode, schemeFor, seed, tone } from '@beedywool/kit/lib/theme';
import { Shield } from './shield';

const ROLES = {
    surface: C.surface,
    sc: C.surfaceContainer,
    sch: C.surfaceContainerHigh,
    schh: C.surfaceContainerHighest,
    onSurface: C.onSurface,
    onSv: C.onSurfaceVariant,
    primary: C.primary,
    onPrimary: C.onPrimary,
    pc: C.primaryContainer,
    onPc: C.onPrimaryContainer,
    secc: C.secondaryContainer,
    tc: C.tertiaryContainer,
};

let last = '';

/** The roles of a seed's scheme, light or dark, as #rrggbb */
export function rolesFor(hex: string, dark: boolean): Record<string, string> {
    const scheme = schemeFor(hex, dark);
    return Object.fromEntries(Object.entries(ROLES).map(([k, role]) => [k, tone(scheme, role)]));
}

function send() {
    const hex = external.value?.seed ?? seed.value;
    const m = external.value?.mode ?? mode.value;
    const key = JSON.stringify([hex, m]);
    if (key === last) return;
    last = key;
    void Shield.setTheme({ mode: m, light: rolesFor(hex, false), dark: rolesFor(hex, true) }).catch(() => {});
}

export function syncTheme() {
    send();
    let timer = 0;
    new MutationObserver(() => {
        clearTimeout(timer);
        timer = window.setTimeout(send, 300);
    }).observe(document.documentElement, { attributes: true, attributeFilter: ['style', 'data-theme', 'class'] });
}

// Shield's native screens (the "Reels blocked" card, the wait screen) wear the same colors as the UI:
// the kit's roles as the page shows them are sent to the native side whenever the theme changes
// (seed, mode, the phone's dark mode). The person's mode comes from the kit's storage ("shield.mode").
import { Shield } from './shield';

const ROLES: Record<string, string> = {
    surface: '--surface',
    sc: '--sc',
    sch: '--sch',
    onSurface: '--on-surface',
    onSv: '--on-sv',
    primary: '--primary',
    onPrimary: '--on-primary',
    pc: '--pc',
    onPc: '--on-pc',
};

let last = '';

function send() {
    const css = getComputedStyle(document.documentElement);
    const roles = Object.fromEntries(Object.entries(ROLES).map(([k, v]) => [k, css.getPropertyValue(v).trim()]));
    const dark = document.documentElement.dataset.theme !== 'light';
    const mode = localStorage.getItem('shield.mode') ?? 'system';
    const key = JSON.stringify([roles, dark, mode]);
    if (key === last) return;
    last = key;
    void Shield.setTheme({ mode, dark, roles }).catch(() => {});
}

export function syncTheme() {
    send();
    let timer = 0;
    new MutationObserver(() => {
        clearTimeout(timer);
        timer = window.setTimeout(send, 300);
    }).observe(document.documentElement, { attributes: true, attributeFilter: ['style', 'data-theme', 'class'] });
}

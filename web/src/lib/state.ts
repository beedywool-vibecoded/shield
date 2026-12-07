// Shield's status as the native side reports it (lib/shield.ts), read at start, when Shield comes back
// to the front and after every change. Changes go through `change()`: in strict mode the native side
// asks for the PIN first (the PIN dialog opens, then the change is sent again) and refuses anything
// that would loosen a rule (said in the snackbar).
import { reactive } from 'vue';
import { toast } from '@beedywool/kit/lib/ui';
import { cloneConfig, type Config } from './config';
import { Shield, bridgeError, type Status } from './shield';

export const state = reactive({
    loaded: false,
    status: null as Status | null,
});

/** What a key tag couldn't do with Shield closed: strict mode didn't turn on, this is missing ('pin', 'admin', 'service') */
export const tagNote = reactive({ missing: '' });

/** Reads where a key tag sent Shield (KeyActivity), and goes there */
export async function takeLaunch(go: (path: string) => void) {
    try {
        const l = await Shield.takeLaunch();
        if (l.path) return go(l.path);
        if (!l.tab) return;
        tagNote.missing = l.missing ?? '';
        go(`/settings/${l.tab}`);
    } catch {
        // An older native side: nothing to take
    }
}

export async function refresh() {
    try {
        state.status = await Shield.status();
    } finally {
        state.loaded = true;
    }
}

/** The PIN dialog (components/PinDialog.vue): open, and how it ended. */
export const pinAsk = reactive({
    open: false,
    done: null as null | ((ok: boolean) => void),
});

export function askPin(): Promise<boolean> {
    return new Promise((resolve) => {
        pinAsk.done = (ok) => {
            pinAsk.open = false;
            pinAsk.done = null;
            resolve(ok);
        };
        pinAsk.open = true;
    });
}

/**
 * Runs a bridge call that may need the PIN (strict mode): asks once and tries again. Resolves with the
 * new status, or null when it didn't happen (cancelled, or refused: already said in the snackbar).
 */
export async function guarded(fn: () => Promise<Status>, done?: string): Promise<Status | null> {
    for (let tries = 0; tries < 2; tries++) {
        try {
            const s = await fn();
            state.status = s;
            if (done) toast(done);
            return s;
        } catch (e) {
            const err = bridgeError(e);
            if (err.code === 'pin' && tries === 0) {
                if (await askPin()) continue;
                return null;
            }
            toast(err.message, true);
            void refresh();
            return null;
        }
    }
    return null;
}

/** Changes the config: `edit` works on a copy, the native side keeps it. */
export function change(edit: (c: Config) => void, done?: string) {
    const s = state.status;
    if (!s) return Promise.resolve(null);
    const next = cloneConfig(s.config);
    edit(next);
    return guarded(() => Shield.setConfig({ config: next }), done);
}

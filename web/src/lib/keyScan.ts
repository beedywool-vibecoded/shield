// One key scan at a time: a page asks for a tag (`holdKey`), HoldKeyDialog shows "Hold your key tag…"
// while the native side waits, and the promise settles with the answer, or null (cancelled, or a
// failure already said in the snackbar).
import { reactive } from 'vue';
import { toast } from '@beedywool/kit/lib/ui';
import { Shield, bridgeError, type ScanOp } from './shield';
import { state } from './state';

export const keyScan = reactive({ open: false, title: '', hint: '' });

void Shield.addListener('scanNote', (e) => {
    if (keyScan.open) keyScan.hint = e.message;
}).catch(() => {});

export async function holdKey(op: ScanOp, title: string, hint: string) {
    keyScan.title = title;
    keyScan.hint = hint;
    keyScan.open = true;
    try {
        const r = await Shield.scan(op);
        state.status = r.status;
        return r;
    } catch (e) {
        const err = bridgeError(e);
        if (err.code !== 'cancelled') toast(err.message, true);
        return null;
    } finally {
        keyScan.open = false;
    }
}

export function cancelKey() {
    void Shield.cancel();
}

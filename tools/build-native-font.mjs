// The kit's typeface for Shield's native screens (the block screen): the kit's Google Sans Flex latin
// file (design.md §3) turned into TrueType (Android doesn't read WOFF2) and cut to printable ASCII,
// the weight axis kept (400 to 700 from one file). Writes android/app/src/main/assets/fonts/.
// Needs Python's fontTools with brotli (pip install fonttools brotli). Run again after a kit update
// that changes the font: node tools/build-native-font.mjs
import { execFileSync } from 'node:child_process';
import { mkdirSync, statSync } from 'node:fs';
import { join } from 'node:path';

const root = join(import.meta.dirname, '..');
const src = join(root, 'web/node_modules/@beedywool/kit/web/fonts/google-sans-flex-latin.woff2');
const dir = join(root, 'android/app/src/main/assets/fonts');
const out = join(dir, 'google-sans-flex.ttf');
mkdirSync(dir, { recursive: true });
// fontTools' subsetter keeps the input's WOFF2 flavor: the font is saved again as plain TrueType
const py = `
import sys
from fontTools import subset
from fontTools.ttLib import TTFont
opts = subset.Options()
opts.layout_features = ['kern', 'liga', 'calt', 'tnum']
opts.hinting = False
opts.desubroutinize = True
opts.name_IDs = [1, 2, 4, 6]
font = TTFont(sys.argv[1])
s = subset.Subsetter(opts)
s.populate(unicodes=list(range(0x20, 0x7f)) + [0xa0, 0x2019, 0x2026])
s.subset(font)
font.flavor = None
font.save(sys.argv[2])
`;
execFileSync('python3', ['-c', py, src, out], { stdio: 'inherit' });
console.log(`${out}: ${statSync(out).size} bytes`);

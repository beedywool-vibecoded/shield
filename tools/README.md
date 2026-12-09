# Tools

Shield's own tools. The shared ones ship in the kit (`node_modules/@beedywool/kit/tools`): the icon
font subset (`bun run icons` in `web/`), the jump scan and the alignment check (`bun run jumpscan` /
`bun run aligncheck` at the root).

| Script                | What it does                                                                                                                                        |
| --------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------- |
| `scan.config.mjs`     | Shield's part of the kit's scans: port 4173 (`vite preview`, fake bridge), the pages and dialogs to play and measure.                               |
| `build-app-icons.mjs` | Writes `web/public/favicon.svg` and the Android adaptive icon (vector drawables, monochrome layer, the block card's glyph) from the `shield` glyph. |
| `screenshots.mjs`     | Screenshots of every page and dialog with the fake bridge: `PW_MODULES=<dir with playwright-core> node tools/screenshots.mjs <url> <out dir>`.      |

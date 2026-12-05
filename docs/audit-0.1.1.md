# Audit 0.1.1: spacing on every page and dialog, the block screen, videos you open

Checked against the kit's `docs/design.md` (kit 0.3.11), with a focus on spacing (§4 linked rows,
§5 gaps, paddings, rows, columns) at the owner's request. **Measured, not judged by eye**:
`tools/spacing.mjs` runs on every shot of `tools/screenshots.mjs` (31 shots: 360 px and 1200 px,
light and dark, strict mode on and off, every dialog) and reads computed styles and bounding boxes:
the main column's padding, the gaps between a page's blocks, between columns and between cards,
each card's padding, head gap and space under the head, sibling margins, settings rows (padding,
gap, line), linked lists (corners, 2 px apart, one row height), list rows (height, padding, gap, icon
centred), dialogs (fields 16 apart, actions 8 apart), and whether a card is stretched (its last
block must end where its padding starts). Every check lands in `screenshots/0.1.1/after/spacing.json`;
the tables below are made from it. **Final run: 1,686 measures, 0 off.**

Side by side: the kit's own cards (Appearance, About, measured inside Shield's Settings with the
same rules: 0 off) and the kit demo's Settings page (`kit/demo/dist`, 61 measures, 1 off in the
demo's own "View as" row). Lock, Escale and Lights stop at their sign-in without a server, so they
were compared through their reference screenshots (Lights' `settings-tabs`, Lock's
`kit-migration`): same Settings anatomy (head, 12 px, rows 14 px with a line, buttons under the
text on a phone), same linked rows.

**Fix** = found by the measures (or the owner's request) and fixed in 0.1.1. **Pass** = already right.

## What the first run found

| Page                   | Result | What                                                                                                                                                                                                                                                                                                                                                   |
| ---------------------- | ------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Limits, When           | Fix    | The card ended 12 px too low with "Set hours" shut: the folded hours (`M3Reveal`, 0 px high) still took the card's 12 px gap. The choice and the fold are now one block (`.when`), the hours keep their own 16 px inside the fold.                                                                                                                     |
| Limits, Wait           | Fix    | "Wait" and its 5 / 10 / 20 / 30 s choice broke onto two lines even at 1200 px (the kit's 240 px text basis in a 411 px row). The one-word label keeps its own width: one line at 360 px and 1200 px.                                                                                                                                                   |
| Settings, Strict mode  | Fix    | The card spaced its blocks 4 px apart (`gap: 4px`), so the lead line sat 4 px under the head (12 everywhere else) and the folded emergency note left 4 px at the bottom. Now 12 px like every card; the PIN and Key tags rows are one group with a line between them and none under the lead (4 px, as under a head); the note folds with the actions. |
| Settings, Block screen | Fix    | New row in Appearance (the kit's `appearance` slot); its icon pushed its text 36 px right of the kit's Theme and Seed color rows. No icon: the texts line up.                                                                                                                                                                                          |
| Linked rows            | Fix    | Stats' app rows and Settings' key rows each copied SwitchRow's anatomy in their own CSS. One `.list-row` in `styles.css` (64 px, 8 14, gap 14, `--sch`), used by them and by the new Videos you open rows; key rows keep 8 px on the right so the remove icon lines up with the switches.                                                              |
| Shield (home)          | Pass   | Paddings, gaps, linked lists, heads, the pause row: as design.md. The new "Videos you open" card goes under What to block (phone order: on/off, apps, then the choice).                                                                                                                                                                                |
| Stats                  | Pass   | Tiles, bars, by app.                                                                                                                                                                                                                                                                                                                                   |
| Dialogs                | Pass   | PIN, new PIN, add a key tag: fields 16 apart; actions 8 apart; the kit's `M3Dialog` paddings.                                                                                                                                                                                                                                                          |
| §5 no sibling margins  | Pass   | No margin between blocks on any page (each measured).                                                                                                                                                                                                                                                                                                  |
| §5 cards keep height   | Pass   | `.page-cols` and the kit's `.cols` align cards to the top: no stretched card at 1200 px; stacked columns, no hole.                                                                                                                                                                                                                                     |
| Icons and text         | Pass   | Card head icons centred on the title (0 px), row icons centred on their two lines (0 px).                                                                                                                                                                                                                                                              |

## New in 0.1.1

| What                    | Result | What                                                                                                                                                                                                                                                                                                                                                                                  |
| ----------------------- | ------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Block screen (native)   | New    | Full screen for about 1 s: `--surface` fades in, the kit's cookie in `--pc` with the glyph in `--on-pc` comes in from the right edge and morphs into the clover while it slides and turns, the words rise in (Google Sans Flex, 30 / 15 sp), everything fades. Kit springs (slowSpatial, defaultSpatial, defaultEffects) and curves; animations removed: a still picture with a fade. |
| Videos you open         | New    | Home card: Instagram, TikTok, Facebook each "Play" (one video opened on purpose plays, the swipe and the feed are blocked) or "Block" (every short video). `.segmented.sm` in a `.list-row`; in strict mode "Play" is disabled once "Block" is chosen, and refused natively.                                                                                                          |
| Settings → Block screen | New    | "Show" plays the real native block screen over the app (the service's overlay, or Shield's own window when accessibility is off).                                                                                                                                                                                                                                                     |

## Spacing, page by page

Values in px; several values in a cell are the different cases measured (phone and desktop, first,
middle and last row). "Not stretched" and "centred" are differences (0 = exact).

### Shield (home) (6 shots, 490 measures)

| Where                             | What                                           | design.md                       | Measured                        |      |
| --------------------------------- | ---------------------------------------------- | ------------------------------- | ------------------------------- | ---- |
| page                              | main column padding                            | 16 16 96 16 / 24 32 48 32       | 16 16 96 16 / 24 32 48 32       | Pass |
| page                              | gap between blocks (computed)                  | 16                              | 16                              | Pass |
| page                              | blocks                                         | 16                              | 16                              | Pass |
| columns                           | gap                                            | 16                              | 16                              | Pass |
| columns                           | What to block to Videos you open               | 16                              | 16                              | Pass |
| card Shield needs accessibility a | padding                                        | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card Shield needs accessibility a | not stretched (last block to padding)          | <= 1                            | 0                               | Pass |
| card Blocking                     | padding                                        | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card Blocking                     | not stretched (last block to padding)          | <= 1                            | 0                               | Pass |
| card Blocking                     | head gap                                       | 12                              | 12                              | Pass |
| card Blocking                     | space under the head                           | 12                              | 12                              | Pass |
| card Blocking                     | head icon centred on the title                 | <= 1                            | 0                               | Pass |
| card Blocking                     | setting Need a break? padding                  | 14 0 14 0                       | 14 0 14 0                       | Pass |
| card Blocking                     | setting Need a break? gap                      | 16                              | 16                              | Pass |
| card Blocking                     | setting Need a break? line                     | 1                               | 1                               | Pass |
| card Blocking                     | setting Need a break? icon centred on its text | <= 1                            | 0                               | Pass |
| card What to block                | padding                                        | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card What to block                | not stretched (last block to padding)          | <= 1                            | 0                               | Pass |
| card What to block                | head gap                                       | 12                              | 12                              | Pass |
| card What to block                | space under the head                           | 12                              | 12                              | Pass |
| card What to block                | head icon centred on the title                 | <= 1                            | 0                               | Pass |
| card Videos you open              | padding                                        | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card Videos you open              | not stretched (last block to padding)          | <= 1                            | 0                               | Pass |
| card Videos you open              | head gap                                       | 12                              | 12                              | Pass |
| card Videos you open              | space under the head                           | 12                              | 12                              | Pass |
| card Videos you open              | head icon centred on the title                 | <= 1                            | 0                               | Pass |
| linked Blocking                   | rows apart                                     | 2                               | 2                               | Pass |
| linked Blocking                   | row corners                                    | 20 20 20 20                     | 20 20 20 20                     | Pass |
| linked Blocking                   | row heights                                    | one height                      | 64                              | Pass |
| linked What to block              | rows apart                                     | 2                               | 2                               | Pass |
| linked What to block              | rows                                           | 2                               | 2                               | Pass |
| linked What to block              | row corners                                    | 20 20 6 6 / 6 6 20 20 / 6 6 6 6 | 20 20 6 6 / 6 6 20 20 / 6 6 6 6 | Pass |
| linked What to block              | row heights                                    | one height                      | 64                              | Pass |
| linked Videos you open            | rows apart                                     | 2                               | 2                               | Pass |
| linked Videos you open            | rows                                           | 2                               | 2                               | Pass |
| linked Videos you open            | row corners                                    | 20 20 6 6 / 6 6 20 20 / 6 6 6 6 | 20 20 6 6 / 6 6 20 20 / 6 6 6 6 | Pass |
| linked Videos you open            | row heights                                    | one height                      | 64                              | Pass |
| row Shield                        | height                                         | >= 64                           | 64                              | Pass |
| row Shield                        | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row Shield                        | gap                                            | 14                              | 14                              | Pass |
| row Shield                        | icon centred on the row                        | <= 1                            | 0                               | Pass |
| row Instagram Reels               | height                                         | >= 64                           | 64                              | Pass |
| row Instagram Reels               | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row Instagram Reels               | gap                                            | 14                              | 14                              | Pass |
| row Instagram Reels               | icon centred on the row                        | <= 1                            | 0                               | Pass |
| row YouTube Shorts                | height                                         | >= 64                           | 64                              | Pass |
| row YouTube Shorts                | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row YouTube Shorts                | gap                                            | 14                              | 14                              | Pass |
| row YouTube Shorts                | icon centred on the row                        | <= 1                            | 0                               | Pass |
| row TikTok video feeds            | height                                         | >= 64                           | 64                              | Pass |
| row TikTok video feeds            | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row TikTok video feeds            | gap                                            | 14                              | 14                              | Pass |
| row TikTok video feeds            | icon centred on the row                        | <= 1                            | 0                               | Pass |
| row Facebook Reels                | height                                         | >= 64                           | 64                              | Pass |
| row Facebook Reels                | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row Facebook Reels                | gap                                            | 14                              | 14                              | Pass |
| row Facebook Reels                | icon centred on the row                        | <= 1                            | 0                               | Pass |
| row Snapchat Spotlight            | height                                         | >= 64                           | 64                              | Pass |
| row Snapchat Spotlight            | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row Snapchat Spotlight            | gap                                            | 14                              | 14                              | Pass |
| row Snapchat Spotlight            | icon centred on the row                        | <= 1                            | 0                               | Pass |
| row Instagram                     | height                                         | >= 64                           | 64                              | Pass |
| row Instagram                     | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row Instagram                     | gap                                            | 14                              | 14                              | Pass |
| row Instagram                     | icon centred on the row                        | <= 1                            | 0                               | Pass |
| row TikTok                        | height                                         | >= 64                           | 64                              | Pass |
| row TikTok                        | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row TikTok                        | gap                                            | 14                              | 14                              | Pass |
| row TikTok                        | icon centred on the row                        | <= 1                            | 0                               | Pass |
| row Facebook                      | height                                         | >= 64                           | 64                              | Pass |
| row Facebook                      | padding (top left)                             | 8 14                            | 8 14                            | Pass |
| row Facebook                      | gap                                            | 14                              | 14                              | Pass |
| row Facebook                      | icon centred on the row                        | <= 1                            | 0                               | Pass |
| card Blocking                     | setting Paused padding                         | 14 0 14 0                       | 14 0 14 0                       | Pass |
| card Blocking                     | setting Paused gap                             | 16                              | 16                              | Pass |
| card Blocking                     | setting Paused line                            | 1                               | 1                               | Pass |
| card Blocking                     | setting Paused icon centred on its text        | <= 1                            | 0                               | Pass |
| columns                           | cards keep their height (align-items)          | flex-start                      | flex-start                      | Pass |

### Limits (5 shots, 271 measures)

| Where                      | What                                  | design.md                       | Measured                        |      |
| -------------------------- | ------------------------------------- | ------------------------------- | ------------------------------- | ---- |
| page                       | main column padding                   | 16 16 96 16 / 24 32 48 32       | 16 16 96 16 / 24 32 48 32       | Pass |
| page                       | gap between blocks (computed)         | 16                              | 16                              | Pass |
| page                       | blocks                                | 16                              | 16                              | Pass |
| columns                    | gap                                   | 16                              | 16                              | Pass |
| columns                    | When to Wait before opening           | 16                              | 16                              | Pass |
| card Time each day         | padding                               | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card Time each day         | not stretched (last block to padding) | <= 1                            | 0                               | Pass |
| card Time each day         | head gap                              | 12                              | 12                              | Pass |
| card Time each day         | space under the head                  | 12                              | 12                              | Pass |
| card Time each day         | head icon centred on the title        | <= 1                            | 0                               | Pass |
| card When                  | padding                               | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card When                  | not stretched (last block to padding) | <= 1                            | 0                               | Pass |
| card When                  | head gap                              | 12                              | 12                              | Pass |
| card When                  | space under the head                  | 12                              | 12                              | Pass |
| card When                  | head icon centred on the title        | <= 1                            | 0                               | Pass |
| card Wait before opening   | padding                               | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card Wait before opening   | not stretched (last block to padding) | <= 1                            | 0                               | Pass |
| card Wait before opening   | head gap                              | 12                              | 12                              | Pass |
| card Wait before opening   | space under the head                  | 12                              | 12                              | Pass |
| card Wait before opening   | head icon centred on the title        | <= 1                            | 0                               | Pass |
| card Wait before opening   | setting setting wait padding          | 14 0 14 0                       | 14 0 14 0                       | Pass |
| card Wait before opening   | setting setting wait gap              | 16                              | 16                              | Pass |
| card Wait before opening   | setting setting wait line             | 1                               | 1                               | Pass |
| linked Wait before opening | rows apart                            | 2                               | 2                               | Pass |
| linked Wait before opening | rows                                  | 2                               | 2                               | Pass |
| linked Wait before opening | row corners                           | 20 20 6 6 / 6 6 20 20 / 6 6 6 6 | 20 20 6 6 / 6 6 20 20 / 6 6 6 6 | Pass |
| linked Wait before opening | row heights                           | one height                      | 64                              | Pass |
| row Instagram              | height                                | >= 64                           | 64                              | Pass |
| row Instagram              | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row Instagram              | gap                                   | 14                              | 14                              | Pass |
| row Instagram              | icon centred on the row               | <= 1                            | 0                               | Pass |
| row YouTube                | height                                | >= 64                           | 64                              | Pass |
| row YouTube                | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row YouTube                | gap                                   | 14                              | 14                              | Pass |
| row YouTube                | icon centred on the row               | <= 1                            | 0                               | Pass |
| row TikTok                 | height                                | >= 64                           | 64                              | Pass |
| row TikTok                 | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row TikTok                 | gap                                   | 14                              | 14                              | Pass |
| row TikTok                 | icon centred on the row               | <= 1                            | 0                               | Pass |
| row Facebook               | height                                | >= 64                           | 64                              | Pass |
| row Facebook               | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row Facebook               | gap                                   | 14                              | 14                              | Pass |
| row Facebook               | icon centred on the row               | <= 1                            | 0                               | Pass |
| row Snapchat               | height                                | >= 64                           | 64                              | Pass |
| row Snapchat               | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row Snapchat               | gap                                   | 14                              | 14                              | Pass |
| row Snapchat               | icon centred on the row               | <= 1                            | 0                               | Pass |
| columns                    | cards keep their height (align-items) | flex-start                      | flex-start                      | Pass |

### Stats (4 shots, 205 measures)

| Where          | What                                  | design.md                       | Measured                        |      |
| -------------- | ------------------------------------- | ------------------------------- | ------------------------------- | ---- |
| page           | main column padding                   | 16 16 96 16 / 24 32 48 32       | 16 16 96 16 / 24 32 48 32       | Pass |
| page           | gap between blocks (computed)         | 16                              | 16                              | Pass |
| page           | blocks                                | 16                              | 16                              | Pass |
| columns        | gap                                   | 16                              | 16                              | Pass |
| columns        | In all to This week                   | 16                              | 16                              | Pass |
| card In all    | padding                               | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card In all    | not stretched (last block to padding) | <= 1                            | 0                               | Pass |
| card In all    | head gap                              | 12                              | 12                              | Pass |
| card In all    | space under the head                  | 12                              | 12                              | Pass |
| card In all    | head icon centred on the title        | <= 1                            | 0                               | Pass |
| card This week | padding                               | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card This week | not stretched (last block to padding) | <= 1                            | 0                               | Pass |
| card This week | head gap                              | 12                              | 12                              | Pass |
| card This week | space under the head                  | 12                              | 12                              | Pass |
| card This week | head icon centred on the title        | <= 1                            | 0                               | Pass |
| card By app    | padding                               | 20 22 20 22                     | 20 22 20 22                     | Pass |
| card By app    | not stretched (last block to padding) | <= 1                            | 0                               | Pass |
| card By app    | head gap                              | 12                              | 12                              | Pass |
| card By app    | space under the head                  | 12                              | 12                              | Pass |
| card By app    | head icon centred on the title        | <= 1                            | 0                               | Pass |
| linked By app  | rows apart                            | 2                               | 2                               | Pass |
| linked By app  | rows                                  | 2                               | 2                               | Pass |
| linked By app  | row corners                           | 20 20 6 6 / 6 6 20 20 / 6 6 6 6 | 20 20 6 6 / 6 6 20 20 / 6 6 6 6 | Pass |
| linked By app  | row heights                           | one height                      | 64                              | Pass |
| row Instagram  | height                                | >= 64                           | 64                              | Pass |
| row Instagram  | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row Instagram  | gap                                   | 14                              | 14                              | Pass |
| row Instagram  | icon centred on the row               | <= 1                            | 0                               | Pass |
| row YouTube    | height                                | >= 64                           | 64                              | Pass |
| row YouTube    | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row YouTube    | gap                                   | 14                              | 14                              | Pass |
| row YouTube    | icon centred on the row               | <= 1                            | 0                               | Pass |
| row TikTok     | height                                | >= 64                           | 64                              | Pass |
| row TikTok     | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row TikTok     | gap                                   | 14                              | 14                              | Pass |
| row TikTok     | icon centred on the row               | <= 1                            | 0                               | Pass |
| row Facebook   | height                                | >= 64                           | 64                              | Pass |
| row Facebook   | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row Facebook   | gap                                   | 14                              | 14                              | Pass |
| row Facebook   | icon centred on the row               | <= 1                            | 0                               | Pass |
| row Snapchat   | height                                | >= 64                           | 64                              | Pass |
| row Snapchat   | padding (top left)                    | 8 14                            | 8 14                            | Pass |
| row Snapchat   | gap                                   | 14                              | 14                              | Pass |
| row Snapchat   | icon centred on the row               | <= 1                            | 0                               | Pass |
| columns        | cards keep their height (align-items) | flex-start                      | flex-start                      | Pass |

### Settings (7 shots, 599 measures)

| Where                   | What                                                  | design.md                           | Measured                            |      |
| ----------------------- | ----------------------------------------------------- | ----------------------------------- | ----------------------------------- | ---- |
| page                    | main column padding                                   | 16 16 96 16 / 24 32 48 32           | 16 16 96 16 / 24 32 48 32           | Pass |
| page                    | gap between blocks (computed)                         | 16                                  | 16                                  | Pass |
| page                    | blocks                                                | 16                                  | 16                                  | Pass |
| columns                 | gap                                                   | 16                                  | 16                                  | Pass |
| columns                 | Strict mode to Phone access                           | 16                                  | 16                                  | Pass |
| columns                 | Phone access to Backup                                | 16                                  | 16                                  | Pass |
| columns                 | Backup to About                                       | 16                                  | 16                                  | Pass |
| card Appearance         | padding                                               | 20 22 20 22                         | 20 22 20 22                         | Pass |
| card Appearance         | not stretched (last block to padding)                 | <= 1                                | 0                                   | Pass |
| card Appearance         | head gap                                              | 12                                  | 12                                  | Pass |
| card Appearance         | space under the head                                  | 12                                  | 12                                  | Pass |
| card Appearance         | head icon centred on the title                        | <= 1                                | 0                                   | Pass |
| card Appearance         | setting Theme padding                                 | 4 0 14 0                            | 4 0 14 0                            | Pass |
| card Appearance         | setting Theme gap                                     | 16                                  | 16                                  | Pass |
| card Appearance         | setting Theme line                                    | 0                                   | 0                                   | Pass |
| card Appearance         | setting setting col padding                           | 14 0 14 0                           | 14 0 14 0                           | Pass |
| card Appearance         | setting setting col gap                               | 16                                  | 16                                  | Pass |
| card Appearance         | setting setting col line                              | 1                                   | 1                                   | Pass |
| card Appearance         | setting Block screen padding                          | 14 0 14 0                           | 14 0 14 0                           | Pass |
| card Appearance         | setting Block screen gap                              | 16                                  | 16                                  | Pass |
| card Appearance         | setting Block screen line                             | 1                                   | 1                                   | Pass |
| card Strict mode        | padding                                               | 20 22 20 22                         | 20 22 20 22                         | Pass |
| card Strict mode        | not stretched (last block to padding)                 | <= 1                                | 0                                   | Pass |
| card Strict mode        | head gap                                              | 12                                  | 12                                  | Pass |
| card Strict mode        | space under the head                                  | 12                                  | 12                                  | Pass |
| card Strict mode        | head icon centred on the title                        | <= 1                                | 0                                   | Pass |
| card Strict mode        | setting PIN padding                                   | 4 0 14 0                            | 4 0 14 0                            | Pass |
| card Strict mode        | setting PIN gap                                       | 16                                  | 16                                  | Pass |
| card Strict mode        | setting PIN line                                      | 0                                   | 0                                   | Pass |
| card Strict mode        | setting PIN icon centred on its text                  | <= 1                                | 0                                   | Pass |
| card Strict mode        | setting Key tags padding                              | 14 0 14 0                           | 14 0 14 0                           | Pass |
| card Strict mode        | setting Key tags gap                                  | 16                                  | 16                                  | Pass |
| card Strict mode        | setting Key tags line                                 | 1                                   | 1                                   | Pass |
| card Strict mode        | setting Key tags icon centred on its text             | <= 1                                | 0                                   | Pass |
| card Phone access       | padding                                               | 20 22 20 22                         | 20 22 20 22                         | Pass |
| card Phone access       | not stretched (last block to padding)                 | <= 1                                | 0                                   | Pass |
| card Phone access       | head gap                                              | 12                                  | 12                                  | Pass |
| card Phone access       | space under the head                                  | 12                                  | 12                                  | Pass |
| card Phone access       | head icon centred on the title                        | <= 1                                | 0                                   | Pass |
| card Phone access       | setting Accessibility padding                         | 4 0 14 0                            | 4 0 14 0                            | Pass |
| card Phone access       | setting Accessibility gap                             | 16                                  | 16                                  | Pass |
| card Phone access       | setting Accessibility line                            | 0                                   | 0                                   | Pass |
| card Phone access       | setting Accessibility icon centred on its text        | <= 1                                | 0                                   | Pass |
| card Phone access       | setting Uninstall protection padding                  | 14 0 14 0                           | 14 0 14 0                           | Pass |
| card Phone access       | setting Uninstall protection gap                      | 16                                  | 16                                  | Pass |
| card Phone access       | setting Uninstall protection line                     | 1                                   | 1                                   | Pass |
| card Phone access       | setting Uninstall protection icon centred on its text | <= 1                                | 0                                   | Pass |
| card Phone access       | setting NFC padding                                   | 14 0 14 0                           | 14 0 14 0                           | Pass |
| card Phone access       | setting NFC gap                                       | 16                                  | 16                                  | Pass |
| card Phone access       | setting NFC line                                      | 1                                   | 1                                   | Pass |
| card Phone access       | setting NFC icon centred on its text                  | <= 1                                | 0                                   | Pass |
| card Backup             | padding                                               | 20 22 20 22                         | 20 22 20 22                         | Pass |
| card Backup             | not stretched (last block to padding)                 | <= 1                                | 0                                   | Pass |
| card Backup             | head gap                                              | 12                                  | 12                                  | Pass |
| card Backup             | space under the head                                  | 12                                  | 12                                  | Pass |
| card Backup             | head icon centred on the title                        | <= 1                                | 0                                   | Pass |
| card Backup             | setting Settings padding                              | 4 0 14 0                            | 4 0 14 0                            | Pass |
| card Backup             | setting Settings gap                                  | 16                                  | 16                                  | Pass |
| card Backup             | setting Settings line                                 | 0                                   | 0                                   | Pass |
| card Backup             | buttons side by side                                  | 8                                   | 8                                   | Pass |
| card About              | padding                                               | 20 22 20 22                         | 20 22 20 22                         | Pass |
| card About              | not stretched (last block to padding)                 | <= 1                                | 0                                   | Pass |
| card About              | head gap                                              | 12                                  | 12                                  | Pass |
| card About              | space under the head                                  | 12                                  | 12                                  | Pass |
| card About              | head icon centred on the title                        | <= 1                                | 0                                   | Pass |
| card About              | setting Shield padding                                | 4 0 14 0                            | 4 0 14 0                            | Pass |
| card About              | setting Shield gap                                    | 16                                  | 16                                  | Pass |
| card About              | setting Shield line                                   | 0                                   | 0                                   | Pass |
| card About              | setting Kit padding                                   | 14 0 14 0                           | 14 0 14 0                           | Pass |
| card About              | setting Kit gap                                       | 16                                  | 16                                  | Pass |
| card About              | setting Kit line                                      | 1                                   | 1                                   | Pass |
| card About              | setting Updates padding                               | 14 0 14 0                           | 14 0 14 0                           | Pass |
| card About              | setting Updates gap                                   | 16                                  | 16                                  | Pass |
| card About              | setting Updates line                                  | 1                                   | 1                                   | Pass |
| linked Strict mode      | rows apart                                            | 2                                   | 2                                   | Pass |
| linked Strict mode      | row corners                                           | 20 20 20 20 / 20 20 6 6 / 6 6 20 20 | 20 20 20 20 / 20 20 6 6 / 6 6 20 20 | Pass |
| linked Strict mode      | row heights                                           | one height                          | 64                                  | Pass |
| row Keyring             | height                                                | >= 64                               | 64                                  | Pass |
| row Keyring             | padding (top left)                                    | 8 14                                | 8 14                                | Pass |
| row Keyring             | gap                                                   | 14                                  | 14                                  | Pass |
| row Keyring             | icon centred on the row                               | <= 1                                | 0                                   | Pass |
| linked Strict mode      | rows                                                  | 2                                   | 2                                   | Pass |
| row Spare in the drawer | height                                                | >= 64                               | 64                                  | Pass |
| row Spare in the drawer | padding (top left)                                    | 8 14                                | 8 14                                | Pass |
| row Spare in the drawer | gap                                                   | 14                                  | 14                                  | Pass |
| row Spare in the drawer | icon centred on the row                               | <= 1                                | 0                                   | Pass |
| columns                 | cards keep their height (align-items)                 | flex-start                          | flex-start                          | Pass |

### Dialogs (8 shots, 13 measures)

| Where  | What                 | design.md | Measured |      |
| ------ | -------------------- | --------- | -------- | ---- |
| dialog | form gap             | 16        | 16       | Pass |
| dialog | fields               | 16        | 16       | Pass |
| dialog | actions side by side | 8         | 8        | Pass |

## On the phone (Pixel, Instagram 457 in Spanish, YouTube), release build 0.1.1

Recordings and frames in `screenshots/0.1.1/phone/` (ignored by git).

| Check                                | Result | What                                                                                                                                                                                                                          |
| ------------------------------------ | ------ | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| YouTube, Shorts tab                  | Pass   | Blocked within a few frames; the block screen fades in on the surface, the cookie slides in from the right turning into the clover, "Shorts blocked" / "YouTube", fades out on YouTube's Home (`shorts-*.png`, `full-*.png`). |
| Instagram, a reel opened from Search | Pass   | Plays (still playing after 10 s, `ig-1-reel-from-search.png`, `ig-2-still-playing-7s.png`).                                                                                                                                   |
| Instagram, swipe to the next reel    | Pass   | The next item shows for a moment, then "Reels blocked" and back on the Search grid (`ig-swipe-*.png`).                                                                                                                        |
| Instagram, Reels tab                 | Pass   | Blocked, lands on Messages behind the block screen (`ig-reels-tab-*.png`).                                                                                                                                                    |
| Install over 0.1.0                   | Pass   | `adb install -r` (same key); the accessibility service stayed on.                                                                                                                                                             |

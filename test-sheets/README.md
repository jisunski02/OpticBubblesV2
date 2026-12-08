# Partial-shading test sheet

Two copies of the same sheet (20 items, A–D):

- `partial-shading-test-sheet.pdf` – print at 100% / "Actual size", not "Fit to page".
- `partial-shading-test-sheet.png` – put it in the phone's gallery and use **Scan from a photo**, or show it full-screen on another device.

Every mark on it is deliberately awkward. To score it, make a 20-item, A–D answer key with these answers:

    BCADBCADBCABAADAAAAB

(items 14, 16, 17, 18 and 19 have no single intended answer, so they are keyed A.)

## The rule

The sheet says "shade the circle completely", so a bubble only counts as an answer when it is properly filled. A bubble that is only **partly shaded** (half filled, a tick, a cross, hatching, a small dot) reads as *partly shaded*, and **a row with even one partly shaded bubble is wrong, even if another bubble in it is fully shaded**. It **never scores as correct**, is marked amber, and is listed in the review screen's "lightly or partly shaded" notice. On the live camera it shows as a dotted amber ring on the key's bubble, and the reading has to hold for a few pictures before it changes, so it no longer flickers between right and wrong.

## What the scanner reads (checked on a real render of this sheet, and on 40 noisy live frames of it)

| Item | What is drawn | Read as | Scores |
|---|---|---|---|
| 1 | B fully shaded, dark pen | B | right |
| 2 | C fully shaded, light pencil | C | right |
| 3 | A, bottom half shaded | partly shaded | wrong |
| 4 | D, top half shaded | partly shaded | wrong |
| 5 | B, one quarter shaded | partly shaded | wrong |
| 6 | C, a tick over the bubble | partly shaded | wrong |
| 7 | A, a cross over the bubble | partly shaded | wrong |
| 8 | D, a small dot | partly shaded | wrong |
| 9 | B, one diagonal stroke | partly shaded | wrong |
| 10 | C, diagonal hatching | partly shaded | wrong |
| 11 | A, small solid dot (a third of the bubble) | partly shaded | wrong |
| 12 | B, solid blob drifting off the bubble | partly shaded | wrong |
| 13 | A fully shaded + B half shaded | partly shaded | wrong |
| 14 | C and D both fully shaded | 2+ shaded | wrong |
| 15 | D fully shaded + a small dot on A | partly shaded | wrong |
| 16 | B and C both half shaded | partly shaded | wrong |
| 17–19 | nothing | blank | wrong |
| 20 | B, **very faint** pencil | blank | wrong |

So against the key above, a correct reading is **2 of 20**: items 1 and 2. Items 13 and 15 have the right bubble fully shaded but a partly shaded one beside it, so they are wrong.

## Known gap

Item 20 is a very faint pencil mark. The scanner only counts ink darker than a fixed level, so it sees nothing there and does not flag it. It is on the sheet so the gap stays visible; fixing it needs a second, more sensitive ink measurement.

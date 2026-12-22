# Samples that read and write the same

| File | What it covers |
| --- | --- |
| `2x2t.wif` | The smallest useful draft |
| `twill_repeats.wif` | Warp spacing |
| `Classic color N weave.wif` | Color and weave, notes |
| `Checker.wif` | Double weave |
| `Overshot.wif` | Overshot |
| `2shaft warp rep.wif` | Warp rep with per-end spacing |
| `Huck.wif` | Lift plan only, no treadle count, no date |
| `Network2.wif` | Network draft with a lift plan |
| `Diamond.wif` | Per-end spacing |
| `blackWatch.wif` | A tartan with many colors |
| `24 shaft twill.wif` | 24 shafts, with both treadling and a lift plan |
| `swpolychrome.wif` | Duplicate keys, a real defect readers must survive |
| `twill-color-and-weave.wif` | The example file from the [WIF guide](https://github.com/WIF-Format/WIFStandard) |
| `edge-cases.wif` | Written by hand: Latin-1 text, CR line endings, version 1.0, missing values, obsolete and unknown sections, zoom, decipoints, symbols (ignored), an e-mail address in `Developers` |

Every file but the last two has a made-up private section, `[PRIVATE AWESOME APP]` with `Sparkles=1`, in place of
the writing program's own sections.

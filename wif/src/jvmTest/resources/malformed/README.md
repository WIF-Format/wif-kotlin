# Badly formed WIF files

Each `.wif` file here has one kind of mistake, made on the same small 4-shaft twill so the results
are easy to check by hand. Next to each one are its expected results:

- `name.expected.json` — what the file means once read: the loom, the colors (0–255), every end
  and pick with defaults applied, and every diagnostic from reading and from writing.
- `name.written.wif` — exactly what the writer produces from it.

[`expected.schema.json`](expected.schema.json) is a JSON Schema (2020-12) that describes the
`.expected.json` files field by field, including what `null` means for each one. Each file names
it in its `$schema` line, so most editors check the file as you open it. GitHub checks every
file against the schema on each pull request; to check them on your own computer:

```sh
pip install jsonschema
python3 tools/check-expected-schema.py
```

`WifMalformedTest` fails if either changes. After a deliberate change, regenerate them and review
the differences before committing:

```sh
./gradlew :wif:jvmTest -Pwif.updateExpected
```

**For other WIF libraries:** these files and their expected results do not depend on Kotlin. A port can
read each file, produce the same values in the format the schema describes, and compare. The
diagnostic messages are this library's own wording, so compare the values and the severities, not
the messages.

## The cases

| File | What is wrong | What happens | Why |
| --- | --- | --- | --- |
| `01-non-positive-counts` | `Shafts=0`, `Treadles=-2`, `Threads=0`, `Entries=0` | Each is reported and treated as missing. The writer works the counts out from the draft. | The format requires these to be above 0. The draft itself shows the real counts. |
| `02-bad-color-range` | `Range=0`, with one number | Reported and ignored; colors are read as 0–255. | 0–255 is what nearly every file uses. |
| `03-color-index-missing` | An end uses color 3, and the weft default is color 5, but the table has 2 colors | Kept, and reported when reading and writing. | There is no right color to put in their place, so the program decides. |
| `04-rows-past-threads` | `Threads=2`, but 4 threading rows | Reading gives 2 ends. The writer leaves out rows 3 and 4. | The format says to ignore rows past `Threads`. Some programs add every row they find, so writing them would make programs disagree. |
| `05-numbers-above-loom` | Shaft 6 on a 4-shaft loom, and treadle 6 of 4 | Kept, and reported when reading and writing. | Programs disagree on what these mean; dropping them would change the draft. |
| `06-decimal-comma` | `Spacing=0,25`, written with a decimal comma | Read as 0.25, with a note. Written as `0.25`. | WIF requires a period, but some programs write their language's decimal comma. Reading `0,25` as 0 would be wrong. |
| `07-unreadable-values` | `Shafts=four`, `Rising Shed=maybe`, a threading row `x`, a color row with only two parts, a warp color `red` | Each is reported and skipped. The writer works out the shaft count, writes `Rising Shed=1`, and gives the palette the size of what is left. | A value that cannot be read is treated as missing. A missing `Rising Shed` means a rising shed. |
| `08-duplicates` | `[WEAVING]` appears twice, and threading row 2 twice | Reported. The sections are merged, and the last value is used: 8 shafts, end 2 on shaft 3. | The format allows keeping the first or the last; this library keeps the last, always. |
| `09-wrong-contents` | `[CONTENTS]` lists sections that are missing, leaves out others, and has `TREADLING=maybe` | Noted. The sections actually in the file are used, and the writer writes a correct `[CONTENTS]`. | `[CONTENTS]` is only a hint, but a wrong one is a common reason other programs reject a file. |
| `10-liftplan-disagrees` | The lift plan differs from the tie-up and treadling at pick 3 | Both are kept and written, with a note. | The format allows both, and readers are told to prefer the tie-up and treadling. A program may still want the lift plan. |
| `11-bracket-in-private-section` | Lines starting with `[` inside a private section | `[copied] from a book` starts a new section, so the rows after it belong to that section. `[unclosed note` is not written. | Every WIF reader treats a line starting with `[` as a new section, so this is how all programs see the file. The writer never writes such a line. |
| `12-missing-required` | No `[WIF]` section, no weft `Threads`, no `Treadles`, and `Spacing` without `Units` | Reported. The writer adds `[WIF]` and the counts it can work out. It cannot know the units, so it warns and leaves them out. | Fill in what the draft shows; never guess anything else. |
| `13-empty-sections` | An empty `[TIEUP]` and `[TEXT]`, and notes lines 1 and 3 only | Empty sections are treated as absent. The lift plan is used. Note line 2 stays missing. | The format says an empty section is the same as a missing one. |
| `14-negative-measures` | `Spacing=-0.05`, `Thickness=thin`, and an end with thickness -0.5 | Each is reported and skipped. | Spacing and thickness cannot be below 0. |
| `15-not-a-wif-file` | Plain text, with no sections | Reported as not a WIF file. | A program can show the person a clear message. |
| `16-odd-but-valid` | Lower-case names, spaces around `=`, inline comments, rows out of order, a missing treadling row | Read with no problems. Written in the usual form, in order. | All of this is allowed. |
| `17-text-with-special-characters` | A `;` in the title, an `=` in the author, a note starting with `[` | Read and written exactly. | After text, `;` is part of the text, and only the first `=` separates the key from the value. A value can start with `[`, because the line starts with its key. |

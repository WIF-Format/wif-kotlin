# wif-kotlin

Three Kotlin Multiplatform libraries for weaving files:

- **`wif`** reads and writes WIF 1.1 files (`.wif`). Most of this page is about it.
- **`wif2`** reads and writes the proposed [WIF 2](#wif-2) drafts (`.wif2`).
- **`wifyarn`** reads and writes the proposed [yarn collections](#yarn-collections) (`.wifyarn`).

A fourth, `wif-json`, holds the code that `wif2` and `wifyarn` share. It comes with them, and is not for use
on its own.

## The `wif` library

A Kotlin Multiplatform library that **reads and writes** WIF weaving draft files (`.wif`), and
lets a program read and write its own `[PRIVATE ...]` sections.

- **WIF 1.1.** It models every section the 1.1 format defines. For the format itself, see the
  [WIF guide](https://github.com/WIF-Format/WIFStandard).
- **Follows the guide's rules for writers**, so your program does not have to know them.
- **Lenient.** Real WIF files are often slightly malformed, so reading and writing never fail
  because of what is in a file. Anything skipped, changed or missing is listed as a diagnostic.
- **No dependencies** beyond the Kotlin standard library.
- **Targets:** JVM, Android, iOS (arm64 and simulator), macOS (Apple silicon and Intel), and
  JavaScript. Also ships as an `.xcframework` for Swift.
- **License:** [Apache 2.0](LICENSE).

## Reading a file

```kotlin
val doc: WifDocument = WifReader().read(bytes)   // UTF-8, falling back to Latin-1

doc.text?.title
doc.weaving?.shafts                               // Int?
doc.threading[1]                                  // shafts for end 1: List<Int>?
doc.tieup[3]                                      // shafts tied to treadle 3
doc.rgb(2)                                        // color 2 scaled to 0–255
doc.diagnostics.forEach(::println)
```

The typed sections are exactly what the file says. Data sections like `[THREADING]` or
`[WARP COLORS]` are **sparse** `WifRows` maps, because a writer may leave out any row that
equals the default. To get the per-thread view the spec describes, with defaults applied,
use:

```kotlin
val ends: List<WarpEnd> = doc.warpEnds()     // shafts, color, spacing, thickness per end
val picks: List<WeftPick> = doc.weftPicks()  // treadles, lift shafts, color, ... per pick
```

Some choices are left to your program:

- `weaving.risingShed` is `null` when the file leaves it out. The 1997 text says to treat a missing
  value as false; most current software treats it as true.
- When a file has both a tie-up with treadling and a lift plan, decide which one to use.
  The guide recommends the tie-up and treadling.

Contact keylines in `[TEXT]` (address, e-mail, phone, fax) and the suspended `[TRANSLATIONS]`,
`[BITMAP ...]` and `[DESIGN]` sections are not typed fields. They can still be read through
`doc.file`. `[WIF] Developers=` is read as a company name, but never when it holds an e-mail address.

## Writing a file

Build a `WifDocument` (every argument is optional) and pass it to a `WifWriter`:

```kotlin
val doc = WifDocument(
    header = WifHeader(sourceProgram = "My Loom App", sourceVersion = "2.0", date = "March 3, 2026"),
    weaving = WifWeaving(shafts = 4, treadles = 4, risingShed = true),
    colorTable = WifRows.of(1 to WifColor(0, 0, 128), 2 to WifColor(255, 255, 255)),
    warp = WifThreads(
        settings = WifThreadSettings(threads = 4, color = 1, units = WifUnits.INCHES, spacing = 1.0 / 24),
        colors = WifRows.fromList(listOf(1, 2, 1, 2), omit = 1),   // only rows that differ from Color=1
    ),
    weft = WifThreads(settings = WifThreadSettings(threads = 4, color = 2)),
    threading = WifRows.fromList(listOf(listOf(1), listOf(2), listOf(3), listOf(4))),
    tieup = WifRows.fromList(listOf(listOf(1, 2), listOf(2, 3), listOf(3, 4), listOf(1, 4))),
    treadling = WifRows.fromList(listOf(listOf(1), listOf(2), listOf(3), listOf(4))),
)

val result = WifWriter().write(doc)
file.writeBytes(result.bytes)            // UTF-8
result.diagnostics.forEach(::println)    // anything changed, left out or missing
```

To change a file, read it, change it with `copy`, and write it again:

```kotlin
val renamed = doc.copy(text = WifText(title = "Rosepath"))
```

The writer applies the guide's rules for writers:

- It always writes `Version=1.1`, a `[CONTENTS]` that lists the sections actually written, and
  `Rising Shed` (as `1` when the document leaves it out).
- It writes a `[LIFTPLAN]` for every draft. When there is a tie-up and treadling but no lift plan,
  it works one out from them. Turn this off with `WifWriter(deriveLiftplan = false)`.
- It leaves out what the guide says not to write: e-mail addresses, the zoom sections and
  keylines, and the obsolete sections. `Units=Decipoints` is written as `Inches`.
- It warns when something the format requires is missing, such as `Source Program` or `Date`, and
  fills in counts it can work out, such as `Threads`.
- Text is UTF-8, lines end with CRLF (`WifWriter(lineEnding = "\n")` for LF), rows are in order,
  and numbers are written in full with a period, for example `0.041666666666666664`.
- It keeps your program's own [private sections](#private-sections) and leaves out other programs',
  with an INFO note for each. The guide does not ask a program to keep them, and if the draft was
  changed they might not match it any more. To copy them unchanged, use
  `WifWriter(keepUnknownSections = true)`.

### Not supported: symbols

WIF 1.1 describes symbols: a character drawn on each end or pick (`[WARP SYMBOL PALETTE]`,
`[WARP SYMBOL TABLE]`, `[WARP SYMBOLS]`, the same for the weft, and the `Symbol=` and
`Symbol Number=` keylines). Weaving programs do not use them, so this library does not either. The
reader skips them, with an INFO note for each, and the writer never writes them. They are not copied
on a save either: if the threads changed, copied symbol rows would no longer match them. A program
that wants symbols can read and write them in its own [extension](#private-sections).

## Private sections

WIF 1.1 lets a program store its own data in `[PRIVATE <SourceID> <SectionName>]` sections.
To read and write yours, write an extension:

```kotlin
object MyYarns : WifPrivateSection<List<Yarn>>("MYAPP", "YARNS") {
    override fun decode(section: WifSection, document: WifDocument): List<Yarn> =
        section.rows { row -> Yarn.parse(WifValues.fields(row)) }.toList(default = Yarn.NONE)

    override fun encode(value: List<Yarn>, section: WifSectionBuilder, document: WifDocument) {
        value.forEachIndexed { i, yarn -> section.row(i + 1, yarn.format()) }
    }
}

val doc = WifReader(listOf(MyYarns)).read(bytes)
val yarns: List<Yarn>? = doc[MyYarns]

val saved = WifWriter().write(doc.with(MyYarns, yarns.orEmpty() + newYarn))
```

- `WifSection` gives case-insensitive keyed access (`string`, `int`, `double`, `boolean`,
  `intList`) and row access (`rows`, `intRows`, `intListRows`, ...). It also exposes the raw
  `lines` with their line numbers.
- `WifSectionBuilder` writes keys (`put`) and rows (`row`). A key that could not be read back
  throws; a line break in a value becomes a space.
- `WifValues` is the value grammar the standard sections use, for reading and for writing
  (`format`).
- Extensions run after the standard sections, so `decode` can use the decoded document. For
  example, a yarn table can refer to `document.colorTable`.
- For data that spans several sections, or extra keylines in a standard section, implement
  `WifExtension<T>` directly and return the sections to write from `encode`. List your program's
  `<SourceID>`s in `sourceIds`.
- **Register your extensions with the reader**, even if you only want to save the file again. The
  writer keeps every private section with the `<SourceID>` of a registered extension, including ones
  that no extension reads, such as those from a newer version of your program. Without any
  extensions, it leaves out every private section.
- An extension that does not override `encode` only reads. The writer then keeps its section
  exactly as it was read.
- `WifPrivateSection.of("MYAPP", "YARNS") { section, doc -> ... }` builds an extension from a
  lambda; pass `encode = { value, section, doc -> ... }` to make it writable.
- An extension that throws does not fail the read or the write. It is recorded as an `ERROR`
  diagnostic; on writing, its sections are kept as they were read.
- `doc.unclaimedPrivateSections` lists private sections that no extension read.

Look up a value with the same extension instance you registered, so declare extensions as
`object`s.

## Swift

```sh
./gradlew :wif:assembleWIFXCFramework
# -> wif/build/XCFrameworks/release/WIF.xcframework
```

```swift
import WIF

let doc = WifReader(extensions: []).read(data: data)   // Foundation Data / NSData
let title = doc.text?.title
try WifWriter(lineEnding: "\r\n", keepUnknownSections: false, deriveLiftplan: true)
    .write(document: doc).data.write(to: url)
```

## WIF 2

WIF 2 is a **proposal**, not a standard, and may still change. The
[guide](https://developer.wif-format.org/v2/wif-format_v2_guide.html) explains the format. The `wif2`
library has one class for each part of it:

```kotlin
val draft: Draft = Wif2.readDraft(text)

draft.title
for (entry in draft.warp.threading) when (entry) {
    is ThreadingEntry.Ends -> entry.shafts            // [1, 2, 3, 4]
    is ThreadingEntry.Repeat -> entry.times           // the brackets are kept, not written out
    // ...
}

val text = Wif2.write(draft.copy(title = "New title"))
```

- A field it does not know is ignored. An entry whose `type` it does not know is an error, because
  the cloth would come out wrong without it. `Wif2Exception` says what was wrong.
- `draft.diagnostics()` lists the mistakes in a draft, such as a yarn that is not in the list, and where
  each one is. Reading does not check for these.
- It keeps repeats and blocks as they are. A program that needs every end and pick works them out by the
  guide's [rules](https://developer.wif-format.org/v2/wif-format_v2_guide.html#the-rules).
- `draft.withOnlyExtension("my-program")` leaves out other programs' data before saving.
- It uses [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization), and has the same
  targets as `wif`. There is no `.xcframework` for it yet.

## Yarn collections

A yarn collection is a file that a mill or shop can share, with its yarns and their colors. It is a
**proposal** too, separate from WIF 2, and has its own
[guide](https://developer.wif-format.org/yarns/v1/wifyarn_v1_guide.html). The `wifyarn` library does not
need the other two:

```kotlin
val collection: YarnCollection = WifYarn.read(text)

for (list in collection.colorLists) for (yarn in list.yarns) println(yarn.name)

val text = WifYarn.write(collection)
```

It ignores a field it does not know. It does not check that every mill and color id is listed.

## Building

```sh
./gradlew allTests
```

The JVM tests include two that run over the sample drafts in `wif/src/jvmTest/resources/samples`:
`WifCorpusTest` reads every sample, and `WifRoundTripCorpusTest` reads, writes and reads every
sample again, and checks that nothing changed. The [samples README](wif/src/jvmTest/resources/samples/README.md)
says what each file covers. To run them over a larger folder of drafts as well:

```sh
./gradlew :wif:jvmTest -Pwif.corpus=/path/to/drafts
```

`WifMalformedTest` checks badly formed files: each one in `wif/src/jvmTest/resources/malformed`
has one kind of mistake, with the expected reading and the expected written file next to it. The
[malformed README](wif/src/jvmTest/resources/malformed/README.md) says what each file tests and why
its result is the right one. These files do not depend on Kotlin, so another WIF library can test
itself against them too.

## License

Apache License 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE). The WIF format itself is the work
of Ravi Nielsen and the 1996–97 WIF developer groups, and is not owned by anyone; this license
covers only this library's code.

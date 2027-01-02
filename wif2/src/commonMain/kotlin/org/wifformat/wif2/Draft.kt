package org.wifformat.wif2

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Required
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import org.wifformat.json.WordOrUnknown

/**
 * A WIF 2 draft, as it is in a `.wif2` file. The
 * [guide](https://developer.wif-format.org/v2/wif-format_v2_guide.html) explains each part.
 *
 * Read one with [Wif2.readDraft] and write it with [Wif2.write]. To make one, name the arguments: they are
 * in the order the file is written in.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class Draft(
    /** The address of the schema that the file named. [Wif2.write] always writes its own. */
    @SerialName($$"$schema") val schema: String? = null,
    /** The version of the format, such as `2.0`. [Wif2.write] always writes its own. */
    @Required val wif: String = Wif2.VERSION,
    val title: String? = null,
    val author: String? = null,
    /** The date the draft was made, as `YYYY-MM-DD`. */
    val created: String? = null,
    val source: SourceProgram? = null,
    val importedFrom: String? = null,
    val rights: String? = null,
    val basedOn: String? = null,
    val structure: String? = null,
    @EncodeDefault
    @Serializable(with = WeaveTypeOrUnknown::class)
    val weaveType: WeaveType = WeaveType.BALANCED,
    val notes: String? = null,
    /** The unit of every length and sett in the draft. */
    @EncodeDefault val units: LengthUnit = LengthUnit.INCH,
    val loom: Loom,
    /** The yarns, in the order of the yarn list on the page. No two have the same [Yarn.id]. */
    val yarns: List<Yarn>,
    val colorways: List<Colorway> = emptyList(),
    val warp: Warp,
    /** For each treadle in turn, the shafts tied to it. */
    val tieup: List<List<Int>>? = null,
    val blocks: Blocks? = null,
    val pickups: List<PickupStick> = emptyList(),
    val weft: Weft,
    /** Programs' own data, by program. A program does not have to keep another program's: see [withOnlyExtension]. */
    val extensions: JsonObject? = null,
) {
    /** A copy that keeps only [program]'s own data in [extensions]. */
    public fun withOnlyExtension(program: String): Draft =
        copy(extensions = extensions?.get(program)?.let { JsonObject(mapOf(program to it)) })
}

/** The kind of cloth: which threads show. It does not change how the draft is woven. */
@Serializable
public enum class WeaveType {
    /** Both the warp and the weft show. */
    @SerialName("balanced") BALANCED,
    /** The ends are packed so closely that they hide the weft. */
    @SerialName("warp-faced") WARP_FACED,
    /** The picks are packed so closely that they hide the warp. */
    @SerialName("weft-faced") WEFT_FACED,
    /** Two layers of cloth, of which the top one shows. The ends and picks of the two take turns. */
    @SerialName("double-weave") DOUBLE_WEAVE,
    /** Double weave with the layers joined along one edge, so that it opens out to twice the width of the loom. */
    @SerialName("double-width") DOUBLE_WIDTH,
    /** A word that this library does not know, from a later version of the format. */
    @SerialName("unknown") UNKNOWN,
}

internal object WeaveTypeOrUnknown :
    WordOrUnknown<WeaveType>(WeaveType.serializer(), WeaveType.entries, WeaveType.UNKNOWN)

@Serializable
public enum class LengthUnit {
    @SerialName("inch") INCH,
    @SerialName("cm") CENTIMETER,
}

/** The program that wrote a file. */
@Serializable
public data class SourceProgram(val program: String? = null, val version: String? = null)

@Serializable
public sealed interface Loom {
    /** A loom with shafts, used with a tie-up or a lift plan. */
    @Serializable
    @SerialName("shaft")
    @OptIn(ExperimentalSerializationApi::class)
    public data class Shaft(val shafts: Int, val treadles: Int? = null, @EncodeDefault val shed: Shed = Shed.RISING) : Loom

    @Serializable
    @SerialName("rigid-heddle")
    @OptIn(ExperimentalSerializationApi::class)
    public data class RigidHeddle(@EncodeDefault val heddles: Int = 1) : Loom
}

/** Whether the shafts that are tied or lifted rise or sink. */
@Serializable
public enum class Shed {
    @SerialName("rising") RISING,
    @SerialName("sinking") SINKING,
}

/** A yarn in one color, or two or more strands held together as one thread. */
@Serializable
public data class Yarn(
    /** A short name that is used only inside this draft, such as `navy`. The color orders use it to say which yarn they mean. */
    val id: String,
    /** What stands for the yarn in a chart. */
    val letter: String? = null,
    /** The color of the real yarn, as close as a screen can show it, as `#rrggbb`. */
    val color: String? = null,
    /**
     * A stand-in color for the screen, as `#rrggbb`, so that the weaver can see which thread is which. If this and
     * [color] are both `null`, the designer leaves the color to the weaver.
     */
    val screenColor: String? = null,
    /**
     * Only for strands that are held together as one thread: the id of the yarn of each. A yarn that is used doubled
     * is there twice. These yarns have no strands of their own.
     */
    val strands: List<String>? = null,
    val colorName: String? = null,
    val colorNumber: String? = null,
    val maker: String? = null,
    val line: String? = null,
    /** The size as a weaver writes it, such as `8/2`. */
    val size: String? = null,
    val fiber: String? = null,
    val wrapsPerInch: Double? = null,
    val yardsPerPound: Double? = null,
    val metersPerKilogram: Double? = null,
    /**
     * An id that an app can use to find the yarn in its own database, its private extension, or a yarn
     * collection. There is no rule for how it is made.
     */
    val collectionId: String? = null,
    val notes: String? = null,
)

/** The same draft in other colors. [yarns] has only the yarns that change, with the ids of the ones they replace. */
@Serializable
public data class Colorway(val name: String, val yarns: List<Yarn>)

@Serializable
public data class Warp(
    /** Ends per unit. */
    val sett: Double? = null,
    val reeds: List<Reed> = emptyList(),
    /** Extra warp for take-up: what bending over and under the weft uses up. */
    val takeUp: Double? = null,
    /** Extra warp that cannot be woven, and any for sampling. */
    val loomWaste: Double? = null,
    val threading: List<ThreadingEntry>,
    val colorOrder: List<ColorEntry>,
)

/** A reed with [dents] to the inch or centimeter. [sley] starts over until all the ends are in the reed. */
@Serializable
public data class Reed(val dents: Double, val sley: List<SleyEntry>)

@Serializable
public sealed interface SleyEntry {
    /** Dents in a row: how many ends go in each. `0` is an empty dent. */
    @Serializable
    @SerialName("dents")
    public data class Dents(val ends: List<Int>) : SleyEntry

    @Serializable
    @SerialName("repeat")
    public data class Repeat(val times: Int, val of: List<SleyEntry>, val label: String? = null) : SleyEntry
}

@Serializable
public sealed interface ThreadingEntry {
    /** Ends in a row: the shaft of each. */
    @Serializable
    @SerialName("ends")
    public data class Ends(val shafts: List<Int>) : ThreadingEntry

    /** One end that is on several shafts. */
    @Serializable
    @SerialName("multi-shaft-end")
    public data class MultiShaftEnd(val shafts: List<Int>) : ThreadingEntry

    /** Ends in a row on a rigid heddle: for each end, where it goes in each heddle, back to front. */
    @Serializable
    @SerialName("heddle-ends")
    public data class HeddleEnds(val through: List<List<HeddlePlace>>) : ThreadingEntry

    /**
     * A thread at the edge of the warp that goes through the reed but not through a heddle. It is the first or the
     * last entry of [Warp.threading]. The color order skips it, so it has its own [yarn].
     */
    @Serializable
    @SerialName("floating-selvedge")
    public data class FloatingSelvedge(val yarn: String) : ThreadingEntry

    /**
     * A mark that the weaver left, such as between two groups of ends. It is not a thread, so it has no yarn.
     * [color] is the color of the mark, as `#rrggbb`.
     */
    @Serializable
    @SerialName("marker")
    public data class Marker(val label: String? = null, val color: String? = null) : ThreadingEntry

    /** A block from [Blocks.threading]. */
    @Serializable
    @SerialName("block")
    public data class Block(val name: String) : ThreadingEntry

    @Serializable
    @SerialName("repeat")
    public data class Repeat(val times: Int, val of: List<ThreadingEntry>, val label: String? = null) : ThreadingEntry
}

@Serializable
public enum class HeddlePlace {
    @SerialName("hole") HOLE,
    @SerialName("slot") SLOT,
}

@Serializable
public sealed interface ColorEntry {
    /**
     * [count] threads in a row of the same [yarn], which is an id. They have their own [sett] if they are closer
     * together or farther apart than the rest.
     */
    @Serializable
    @SerialName("threads")
    public data class Threads(val yarn: String, val count: Int = 1, val sett: Double? = null) : ColorEntry

    @Serializable
    @SerialName("repeat")
    public data class Repeat(val times: Int, val of: List<ColorEntry>, val label: String? = null) : ColorEntry
}

@Serializable
public sealed interface PickEntry {
    /** Picks in a row: the treadles to press for each. */
    @Serializable
    @SerialName("treadles")
    public data class Treadles(val picks: List<List<Int>>) : PickEntry

    /** Picks in a row: the shafts to lift for each. */
    @Serializable
    @SerialName("lift")
    public data class Lift(val picks: List<List<Int>>) : PickEntry

    /** Picks in a row on a rigid heddle: the position of each heddle, back to front, for each pick. */
    @Serializable
    @SerialName("heddles")
    public data class Heddles(val picks: List<List<HeddlePosition>>, val pickup: String? = null) : PickEntry

    /** A mark that the weaver left. It is not a pick, so it has no yarn. [color] is the color of the mark, as `#rrggbb`. */
    @Serializable
    @SerialName("marker")
    public data class Marker(val label: String? = null, val color: String? = null) : PickEntry

    /** A block from [Blocks.weaving]. */
    @Serializable
    @SerialName("block")
    public data class Block(val name: String) : PickEntry

    @Serializable
    @SerialName("repeat")
    public data class Repeat(val times: Int, val of: List<PickEntry>, val label: String? = null) : PickEntry
}

@Serializable
public enum class HeddlePosition {
    @SerialName("up") UP,
    @SerialName("down") DOWN,
    @SerialName("neutral") NEUTRAL,
}

/** A pick-up stick. Picks use it by its [name], and no two have the same one. [of] is its pattern. */
@Serializable
public data class PickupStick(val name: String, val of: List<PickupEntry>)

@Serializable
public sealed interface PickupEntry {
    /** Slot ends in a row: whether each goes over or under the stick. */
    @Serializable
    @SerialName("slots")
    public data class Slots(val stick: List<StickSide>) : PickupEntry

    @Serializable
    @SerialName("repeat")
    public data class Repeat(val times: Int, val of: List<PickupEntry>, val label: String? = null) : PickupEntry
}

@Serializable
public enum class StickSide {
    @SerialName("over") OVER,
    @SerialName("under") UNDER,
}

/** The blocks of a profile draft. They are used by name, so no two in the same list have the same one. */
@Serializable
public data class Blocks(
    val threading: List<Threading> = emptyList(),
    val weaving: List<Weaving> = emptyList(),
) {
    @Serializable
    public data class Threading(val name: String, val of: List<ThreadingEntry>)

    @Serializable
    public data class Weaving(val name: String, val of: List<PickEntry>)
}

@Serializable
public data class Weft(
    /** Picks per unit. */
    val sett: Double? = null,
    /**
     * How much warp to leave between one piece and the next, counting each piece that [Piece.make] repeats. It uses
     * up warp, but has no picks.
     */
    val spaceBetween: Double? = null,
    /** Everything woven on the warp, in order. */
    val pieces: List<Piece>,
)

/** One thing cut from the warp, such as a towel. */
@Serializable
public data class Piece(
    val name: String? = null,
    /** How many to weave just like this. */
    val make: Int = 1,
    /** This piece's own tie-up, if it is not the draft's. */
    val tieup: List<List<Int>>? = null,
    /** This piece's own picks per unit, if they are not the weft's. */
    val sett: Double? = null,
    val sections: List<Section>,
    val notes: String? = null,
)

/** A part of a piece, such as a hem or the body. */
@Serializable
public data class Section(
    val name: String? = null,
    val picks: List<PickEntry>,
    val colorOrder: List<ColorEntry>,
    val tabby: Tabby? = null,
    /**
     * How many times to weave all of [picks]. With a [length], it is an estimate. If it is `null`, the picks are
     * woven once, or start over until the color order ends.
     */
    val times: Int? = null,
    /**
     * A hint for the weaver: about how long to weave, measured on the loom and ending with a full repeat.
     * To count the picks, use [times], which a section with a length always has.
     */
    val length: Double? = null,
    /** Picks per unit, if it differs from the piece's. */
    val sett: Double? = null,
    val notes: String? = null,
)

/** "Use tabby": a tabby pick with each pick of the section. The picks here take turns. */
@Serializable
public data class Tabby(
    val picks: List<PickEntry>,
    val colorOrder: List<ColorEntry>,
    /** Whether the tabby pick comes before the pattern pick, not after it. */
    val first: Boolean = false,
)

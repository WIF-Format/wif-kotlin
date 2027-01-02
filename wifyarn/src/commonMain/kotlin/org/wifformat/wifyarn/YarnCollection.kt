package org.wifformat.wifyarn

import kotlinx.serialization.Required
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import org.wifformat.json.WordOrUnknown

/**
 * The yarns that a mill makes or a shop sells, as they are in a `.wifyarn` file. Read one with
 * [WifYarn.read] and write it with [WifYarn.write].
 */
@Serializable
public data class YarnCollection(
    /** The address of the schema that the file named. [WifYarn.write] always writes its own. */
    @SerialName($$"$schema") val schema: String? = null,
    /** The version of the format, such as `1.0`. [WifYarn.write] always writes its own. */
    @Required val wifYarns: String = WifYarn.VERSION,
    val title: String? = null,
    val publisher: Publisher? = null,
    /** The date of this edition, as `YYYY-MM-DD`. */
    val updated: String? = null,
    val rights: String? = null,
    val source: SourceProgram? = null,
    val notes: String? = null,
    val mills: List<Mill>,
    val colorLists: List<ColorList>,
    val extensions: JsonObject? = null,
)

/** The program that wrote a file. */
@Serializable
public data class SourceProgram(val program: String? = null, val version: String? = null)

@Serializable
public data class Publisher(val name: String? = null, val website: String? = null)

@Serializable
public data class Mill(val id: String, val name: String, val country: String? = null, val website: String? = null)

/** One list of colors from a mill, and the yarns that come in them. */
@Serializable
public data class ColorList(
    val id: String,
    /** The [Mill.id]. */
    val mill: String,
    val name: String? = null,
    val source: String? = null,
    /** The colors, in the order to show them. */
    val colors: List<YarnColor>,
    val yarns: List<CollectionYarn>,
)

@Serializable
public data class YarnColor(
    val id: String,
    val name: String? = null,
    /** The mill's number for the color, if it is not the [id]. */
    val number: String? = null,
    /** The color on screen, as `#rrggbb`. */
    val color: String? = null,
    @Serializable(with = ColorBasisOrUnknown::class) val basis: ColorBasis? = null,
    /** The same for every color that the mill sells as the same color, in any of its lists. */
    val dye: String? = null,
    val discontinued: Boolean = false,
    val notes: String? = null,
)

/** How a screen color was found. */
@Serializable
public enum class ColorBasis {
    @SerialName("measured") MEASURED,
    @SerialName("from-mill") FROM_MILL,
    @SerialName("matched-to-card") MATCHED_TO_CARD,
    @SerialName("from-photo") FROM_PHOTO,
    /** Nobody knows, or the file has a word that this library does not know. */
    @SerialName("unknown") UNKNOWN,
}

internal object ColorBasisOrUnknown :
    WordOrUnknown<ColorBasis>(ColorBasis.serializer(), ColorBasis.entries, ColorBasis.UNKNOWN)

/** One yarn, in some or all of the colors in its [ColorList]. */
@Serializable
public data class CollectionYarn(
    val id: String,
    val name: String,
    val size: String? = null,
    val count: YarnCount? = null,
    val fiber: String? = null,
    val finish: String? = null,
    val knittingWeight: String? = null,
    val wrapsPerInch: Double? = null,
    val yardsPerPound: Double? = null,
    val metersPerKilogram: Double? = null,
    /** The ids of the colors it comes in, or `null` for every color in the list. */
    val colors: List<String>? = null,
    /** The ids of colors it no longer comes in. */
    val discontinued: List<String> = emptyList(),
    /** By color id: how the color looks on this yarn only. */
    val screenColors: Map<String, ScreenColor> = emptyMap(),
    /** By color id: what to order by, where that is not the color number. */
    val orderCodes: Map<String, String> = emptyMap(),
    /** What it is sold for, such as [Crafts.WEAVING]. It can have other words too. Empty if nobody has said. */
    val crafts: List<String> = emptyList(),
    val setts: List<SuggestedSett> = emptyList(),
    val putUps: List<PutUp> = emptyList(),
    val notes: String? = null,
)

/**
 * The usual words for [CollectionYarn.crafts]. This is not an enum, because a file can have a craft that is not
 * here, and it must still be possible to read it.
 */
public object Crafts {
    public const val WEAVING: String = "weaving"
    public const val KNITTING: String = "knitting"
    public const val CROCHET: String = "crochet"
    public const val EMBROIDERY: String = "embroidery"
    public const val SPINNING: String = "spinning"
}

/** What a size means: 8/2 cotton is [size] 8 and [plies] 2 in the cotton count. */
@Serializable
public data class YarnCount(
    @Serializable(with = CountSystemOrUnknown::class) val system: CountSystem,
    val size: Double,
    val plies: Int = 1,
)

@Serializable
public enum class CountSystem {
    @SerialName("cotton") COTTON,
    @SerialName("linen") LINEN,
    @SerialName("worsted") WORSTED,
    @SerialName("woolen-run") WOOLEN_RUN,
    @SerialName("metric") METRIC,
    /** A word that this library does not know, from a later version of the format. Show [CollectionYarn.size]. */
    @SerialName("unknown") UNKNOWN,
}

internal object CountSystemOrUnknown :
    WordOrUnknown<CountSystem>(CountSystem.serializer(), CountSystem.entries, CountSystem.UNKNOWN)

@Serializable
public data class ScreenColor(val color: String, @Serializable(with = ColorBasisOrUnknown::class) val basis: ColorBasis? = null)

/** A sett that the mill suggests, in ends per inch or per centimeter. `UpTo` is the top of a range. */
@Serializable
public data class SuggestedSett(
    val endsPerInch: Double? = null,
    val endsPerInchUpTo: Double? = null,
    val endsPerCentimeter: Double? = null,
    val endsPerCentimeterUpTo: Double? = null,
    val structure: String? = null,
)

/** How a yarn is sold, such as a cone of 227 grams. */
@Serializable
public data class PutUp(
    val kind: String,
    val grams: Double? = null,
    val yards: Double? = null,
    val meters: Double? = null,
)

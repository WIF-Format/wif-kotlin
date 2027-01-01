package org.wifformat.wifyarn

import kotlinx.serialization.Required
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * The yarns that a mill makes or a shop sells, as they are in a `.wifyarn` file. Read one with
 * [WifYarn.read] and write it with [WifYarn.write].
 */
@Serializable
public data class YarnCollection(
    @SerialName("\$schema") val schema: String? = null,
    /** The version of the format. */
    @Required val wifYarns: Int = WifYarn.VERSION,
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
    val basis: ColorBasis? = null,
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
    @SerialName("unknown") UNKNOWN,
}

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
    val setts: List<SuggestedSett> = emptyList(),
    val putUps: List<PutUp> = emptyList(),
    val notes: String? = null,
)

/** What a size means: 8/2 cotton is [size] 8 and [plies] 2 in the cotton count. */
@Serializable
public data class YarnCount(val system: CountSystem, val size: Double, val plies: Int = 1)

@Serializable
public enum class CountSystem {
    @SerialName("cotton") COTTON,
    @SerialName("linen") LINEN,
    @SerialName("worsted") WORSTED,
    @SerialName("woolen-run") WOOLEN_RUN,
    @SerialName("metric") METRIC,
}

@Serializable
public data class ScreenColor(val color: String, val basis: ColorBasis? = null)

@Serializable
public data class SuggestedSett(
    val endsPerInch: Double,
    val endsPerInchUpTo: Double? = null,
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

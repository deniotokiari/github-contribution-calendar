package pl.deniotokiari.githubcontributioncalendar.data.model

import android.graphics.Color
import java.time.LocalDateTime

@JvmInline
value class DataError(
    val throwable: Throwable,
)

@JvmInline
value class UserName(
    val value: String,
)

@JvmInline
value class Year(
    val value: Int,
)

@JvmInline
value class WidgetId(
    val value: Int,
)

@JvmInline
value class Contributions(
    val colors: List<String>,
) {
    fun isEmpty(): Boolean = colors.isEmpty()

    fun asIntColors(): List<Int> = colors.map(Color::parseColor)

    fun toLocalModel(): String = colors.joinToString(separator = ",")

    companion object {
        private val HEX_COLOR = Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")

        /** Returns null when there is no stored model or an entry is not a hex color. */
        fun fromLocalModel(model: String?): Contributions? {
            if (model == null) return null
            if (model.isEmpty()) return Contributions(emptyList())

            val colors = model.split(",")

            return if (colors.all(HEX_COLOR::matches)) Contributions(colors) else null
        }
    }
}

data class DateRange(
    val from: LocalDateTime,
    val to: LocalDateTime,
)

data class UserContributions(
    val userName: UserName,
    val contributions: Contributions,
)

data class WidgetUser(
    val widgetId: WidgetId,
    val userName: UserName,
)

@JvmInline
value class Padding(
    val value: Int,
)

@JvmInline
value class Opacity(
    val value: Int,
)

@JvmInline
value class BlockSize(
    val value: Int,
)

data class WidgetConfiguration(
    val padding: Padding,
    val opacity: Opacity,
    val blockSize: BlockSize,
) {
    fun toLocalModel(): String = "${padding.value}:${opacity.value}:${blockSize.value}"

    companion object {
        const val BLOCK_SIZE_MIN = 20
        const val BLOCK_SIZE_MAX = 60

        const val PADDING_MIN = 0
        const val PADDING_MAX = 4

        const val OPACITY_MIN = 90
        const val OPACITY_MAX = 255

        const val DEFAULT_BLOCK_SIZE = 40
        const val DEFAULT_PADDING = 2
        const val DEFAULT_OPACITY = 255

        /** Returns null when the model is missing or malformed. */
        fun fromLocalModel(model: String?): WidgetConfiguration? {
            val parts = model?.split(":") ?: return null
            if (parts.size != 3) return null

            val padding = parts[0].toIntOrNull() ?: return null
            val opacity = parts[1].toIntOrNull() ?: return null
            val blockSize = parts[2].toIntOrNull() ?: return null

            return WidgetConfiguration(Padding(padding), Opacity(opacity), BlockSize(blockSize))
        }

        fun default(): WidgetConfiguration =
            WidgetConfiguration(
                padding = Padding(DEFAULT_PADDING),
                opacity = Opacity(DEFAULT_OPACITY),
                blockSize = BlockSize(DEFAULT_BLOCK_SIZE),
            )
    }
}

data class StoredWidgetConfiguration(
    val userName: UserName,
    val widgetId: WidgetId,
    val configuration: WidgetConfiguration,
)

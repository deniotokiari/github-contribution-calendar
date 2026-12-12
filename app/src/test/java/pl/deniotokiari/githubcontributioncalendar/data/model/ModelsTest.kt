package pl.deniotokiari.githubcontributioncalendar.data.model

import android.graphics.Color
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    @Test
    fun `given colors, when Contributions toLocalModel, then they are joined with commas`() {
        // Given
        val contributions = Contributions(listOf("#000000", "#ffffff", "#ff0000"))

        // When
        val model = contributions.toLocalModel()

        // Then
        assertEquals("#000000,#ffffff,#ff0000", model)
    }

    @Test
    fun `given a comma separated model, when Contributions fromLocalModel, then colors are split in order`() {
        // When
        val contributions = Contributions.fromLocalModel("#000000,#ffffff,#ff0000")

        // Then
        assertEquals(listOf("#000000", "#ffffff", "#ff0000"), contributions?.colors)
    }

    @Test
    fun `given empty contributions, when round-tripped through the local model, then they stay empty`() {
        // Given
        val empty = Contributions(emptyList())

        // When
        val restored = Contributions.fromLocalModel(empty.toLocalModel())

        // Then
        assertTrue(restored!!.isEmpty())
        assertEquals(emptyList<String>(), restored.colors)
    }

    @Test
    fun `given a null model, when Contributions fromLocalModel, then it returns null`() {
        // Then
        assertNull(Contributions.fromLocalModel(null))
    }

    @Test
    fun `given a malformed entry, when Contributions fromLocalModel, then it returns null`() {
        // Then
        assertNull(Contributions.fromLocalModel("#000000,notacolor"))
        assertNull(Contributions.fromLocalModel("#000000,,#ffffff"))
        assertNull(Contributions.fromLocalModel("#a"))
    }

    @Test
    fun `given hex colors, when asIntColors, then each is parsed by Color parseColor`() {
        // Given
        mockkStatic(Color::class)
        every { Color.parseColor("#000000") } returns 1
        every { Color.parseColor("#ffffff") } returns 2

        try {
            // When
            val colors = Contributions(listOf("#000000", "#ffffff")).asIntColors()

            // Then
            assertEquals(listOf(1, 2), colors)
        } finally {
            unmockkStatic(Color::class)
        }
    }

    @Test
    fun `given colors or none, when isEmpty, then it reflects the list`() {
        // Then
        assertTrue(Contributions(emptyList()).isEmpty())
        assertFalse(Contributions(listOf("#000000")).isEmpty())
    }

    @Test
    fun `given a configuration, when round-tripped through the local model, then it is unchanged`() {
        // Given
        val config = WidgetConfiguration(padding = Padding(1), opacity = Opacity(120), blockSize = BlockSize(33))

        // When
        val model = config.toLocalModel()
        val restored = WidgetConfiguration.fromLocalModel(model)

        // Then
        assertEquals("1:120:33", model)
        assertEquals(config, restored)
    }

    @Test
    fun `given a model with missing parts, when WidgetConfiguration fromLocalModel, then it returns null`() {
        // Then
        assertNull(WidgetConfiguration.fromLocalModel("1:120"))
    }

    @Test
    fun `given a non-numeric model, when WidgetConfiguration fromLocalModel, then it returns null`() {
        // Then
        assertNull(WidgetConfiguration.fromLocalModel("a:b:c"))
    }

    @Test
    fun `given a null model, when WidgetConfiguration fromLocalModel, then it returns null`() {
        // Then
        assertNull(WidgetConfiguration.fromLocalModel(null))
    }

    @Test
    fun `given nothing, when WidgetConfiguration default, then it uses the default constants within bounds`() {
        // When
        val config = WidgetConfiguration.default()

        // Then
        assertEquals(WidgetConfiguration(Padding(2), Opacity(255), BlockSize(40)), config)
        assertTrue(config.padding.value in WidgetConfiguration.PADDING_MIN..WidgetConfiguration.PADDING_MAX)
        assertTrue(config.opacity.value in WidgetConfiguration.OPACITY_MIN..WidgetConfiguration.OPACITY_MAX)
        assertTrue(config.blockSize.value in WidgetConfiguration.BLOCK_SIZE_MIN..WidgetConfiguration.BLOCK_SIZE_MAX)
    }
}

package pl.deniotokiari.githubcontributioncalendar.data.repository

import android.graphics.Bitmap
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success
import pl.deniotokiari.githubcontributioncalendar.data.datasource.BitmapDataSource
import pl.deniotokiari.githubcontributioncalendar.data.model.DataError

class AndroidBitmapRepositoryTest {
    private val bitmapDataSource: BitmapDataSource = mockk()
    private val repository = AndroidBitmapRepository(bitmapDataSource)

    private val metaData = BitmapDataSource.MetaData(hCount = 2, wCount = 2, hOffset = 0, wOffset = 0)

    @Test
    fun `given more colors than blocks, when getBitmap, then only the most recent colors are drawn`() {
        // Given
        val bitmap: Bitmap = mockk()
        every { bitmapDataSource.calculateMetaData(100, 80, 40, 6) } returns Success(metaData)
        every {
            bitmapDataSource.getBitmap(metaData, 100, 80, 40, 2, listOf(3, 4, 5, 6), 200)
        } returns Success(bitmap)

        // When
        val result =
            repository.getBitmap(
                width = 100,
                height = 80,
                blockSize = 40,
                padding = 2,
                colors = listOf(1, 2, 3, 4, 5, 6),
                opacity = 200,
            )

        // Then
        assertEquals(Success(bitmap), result)
    }

    @Test
    fun `given the grid cannot be calculated, when getBitmap, then nothing is drawn and the error is returned`() {
        // Given
        val error = DataError(ArithmeticException("/ by zero"))
        every { bitmapDataSource.calculateMetaData(any(), any(), any(), any()) } returns Failed(error)

        // When
        val result = repository.getBitmap(10, 80, 40, 2, listOf(1, 2), 200)

        // Then
        assertEquals(Failed(error), result)
        verify(exactly = 0) { bitmapDataSource.getBitmap(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `given widget dimensions, when getMetaData, then the data source calculates it`() {
        // Given
        every { bitmapDataSource.calculateMetaData(100, 80, 40, 6) } returns Success(metaData)

        // When
        val result = repository.getMetaData(width = 100, height = 80, blockSize = 40, colorsSize = 6)

        // Then
        assertEquals(Success(metaData), result)
    }
}

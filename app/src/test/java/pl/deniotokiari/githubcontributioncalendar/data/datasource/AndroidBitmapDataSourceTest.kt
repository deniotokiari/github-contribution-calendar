package pl.deniotokiari.githubcontributioncalendar.data.datasource

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.deniotokiari.githubcontributioncalendar.core.Failed
import pl.deniotokiari.githubcontributioncalendar.core.Success

/** Only the grid maths: drawing in getBitmap needs a real Canvas (Robolectric or a device). */
class AndroidBitmapDataSourceTest {

    private val dataSource = AndroidBitmapDataSource()

    @Test
    fun `given a year of colors, when calculateMetaData, then the grid fits the widget with half-block margins`() {
        // When
        val result = dataSource.calculateMetaData(width = 400, height = 200, blockSize = 40, colorsSize = 365)

        // Then
        assertEquals(Success(BitmapDataSource.MetaData(hCount = 4, wCount = 9, hOffset = 20, wOffset = 20)), result)
        assertEquals(36, (result as Success).value.blocksCount)
    }

    @Test
    fun `given a size that is not a multiple of the block, when calculateMetaData, then the leftover space is centered`() {
        // When
        val result = dataSource.calculateMetaData(width = 410, height = 205, blockSize = 40, colorsSize = 365)

        // Then
        assertEquals(Success(BitmapDataSource.MetaData(hCount = 4, wCount = 9, hOffset = 22, wOffset = 25)), result)
    }

    @Test
    fun `given fewer colors than fit in a row, when calculateMetaData, then one centered row of those colors is used`() {
        // When
        val result = dataSource.calculateMetaData(width = 400, height = 400, blockSize = 40, colorsSize = 5)

        // Then
        assertEquals(Success(BitmapDataSource.MetaData(hCount = 1, wCount = 5, hOffset = 180, wOffset = 100)), result)
    }

    @Test
    fun `given colors for only part of the rows, when calculateMetaData, then rows are capped by the colors`() {
        // When
        val result = dataSource.calculateMetaData(width = 400, height = 400, blockSize = 40, colorsSize = 20)

        // Then
        assertEquals(Success(BitmapDataSource.MetaData(hCount = 2, wCount = 9, hOffset = 160, wOffset = 20)), result)
    }

    @Test
    fun `given a non-positive dimension or no colors, when calculateMetaData, then an empty grid is returned`() {
        // Given
        val empty = Success(BitmapDataSource.MetaData(hCount = 0, wCount = 0, hOffset = 0, wOffset = 0))

        // Then
        assertEquals(empty, dataSource.calculateMetaData(width = 0, height = 200, blockSize = 40, colorsSize = 365))
        assertEquals(empty, dataSource.calculateMetaData(width = 400, height = -1, blockSize = 40, colorsSize = 365))
        assertEquals(empty, dataSource.calculateMetaData(width = 400, height = 200, blockSize = 0, colorsSize = 365))
        assertEquals(empty, dataSource.calculateMetaData(width = 400, height = 200, blockSize = 40, colorsSize = 0))
    }

    @Test
    fun `given a widget narrower than two blocks, when calculateMetaData, then an empty grid is returned`() {
        // When
        val result = dataSource.calculateMetaData(width = 50, height = 200, blockSize = 40, colorsSize = 365)

        // Then
        assertEquals(Success(BitmapDataSource.MetaData(hCount = 0, wCount = 0, hOffset = 0, wOffset = 0)), result)
    }
}

package app.kodopocket

import app.kodopocket.scan.Crop
import app.kodopocket.scan.CropBox
import app.kodopocket.scan.CropHandle
import app.kodopocket.scan.PictureSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureMathTest {

    private fun read(width: Int, height: Int) =
        PictureSize.fit(width, height, PictureSize.READ_MAX_SIDE, PictureSize.READ_MAX_PIXELS)

    @Test
    fun phonePhotosAndScreenshotsAreReadWhole() {
        assertEquals(4000 to 3000, read(4000, 3000))
        assertEquals(1080 to 2400, read(1080, 2400))
        // A long scrolled screenshot keeps its width, so a small code in it stays readable.
        assertEquals(1080 to 8000, read(1080, 8000))
    }

    @Test
    fun bigPicturesShrinkWithinBothLimitsKeepingTheirShape() {
        val (width, height) = read(8160, 6120)
        assertTrue(width.toLong() * height <= PictureSize.READ_MAX_PIXELS)
        assertEquals(8160.0 / 6120, width.toDouble() / height, 0.01)

        val (narrow, tall) = read(1080, 20_000)
        assertEquals(PictureSize.READ_MAX_SIDE, tall)
        assertEquals(442, narrow)
    }

    @Test
    fun keptPicturesAreAtMost2000PixelsOnTheLongerSide() {
        assertEquals(2000 to 1500, PictureSize.fit(4000, 3000, PictureSize.KEEP_MAX_SIDE))
        assertEquals(900 to 2000, PictureSize.fit(1080, 2400, PictureSize.KEEP_MAX_SIDE))
        assertEquals(600 to 400, PictureSize.fit(600, 400, PictureSize.KEEP_MAX_SIDE))
    }

    @Test
    fun oldPhonesHalveAPictureUntilItFits() {
        fun sample(width: Int, height: Int) =
            PictureSize.sampleSize(width, height, PictureSize.READ_MAX_SIDE, PictureSize.READ_MAX_PIXELS)
        assertEquals(1, sample(1080, 2400))
        // Half of 8160 × 6120 is still 12.5 MP.
        assertEquals(4, sample(8160, 6120))
        // A picture that claims to be huge does not take the memory it claims.
        assertEquals(16, sample(50_000, 50_000))
    }

    @Test
    fun theCropBoxBecomesWholePixelsInsideThePicture() {
        assertEquals(listOf(10, 20, 90, 60), CropBox(10.4f, 19.6f, 100.2f, 80f).pixels(200, 100).toList())
        assertEquals(listOf(0, 0, 200, 100), CropBox(-3f, -1f, 250f, 120f).pixels(200, 100).toList())
        assertTrue(Crop.isWhole(CropBox.whole(200, 100), 200, 100))
        assertFalse(Crop.isWhole(CropBox(0f, 0f, 199f, 100f), 200, 100))
    }

    @Test
    fun aTouchTakesTheNearestCornerOrTheWholeBox() {
        val box = CropBox(100f, 100f, 300f, 200f)
        assertEquals(CropHandle.TOP_LEFT, Crop.handleAt(box, 110f, 95f, reach = 30f))
        assertEquals(CropHandle.BOTTOM_RIGHT, Crop.handleAt(box, 290f, 210f, reach = 30f))
        assertEquals(CropHandle.MOVE, Crop.handleAt(box, 200f, 150f, reach = 30f))
        assertNull(Crop.handleAt(box, 20f, 20f, reach = 30f))
        // A box smaller than the reach: still the corner nearest the finger.
        val small = CropBox(100f, 100f, 120f, 110f)
        assertEquals(CropHandle.BOTTOM_RIGHT, Crop.handleAt(small, 119f, 109f, reach = 30f))
    }

    @Test
    fun theBoxMovesButStaysInsideThePicture() {
        val start = CropBox(100f, 100f, 300f, 200f)
        fun move(dx: Float, dy: Float) = Crop.drag(start, CropHandle.MOVE, dx, dy, 400, 300, minSize = 40f)
        assertEquals(CropBox(150f, 120f, 350f, 220f), move(50f, 20f))
        // Against the edges it stops, the same size.
        assertEquals(CropBox(200f, 0f, 400f, 100f), move(500f, -500f))
    }

    @Test
    fun cornersStopAtTheEdgesAndAtTheSmallestSize() {
        val start = CropBox(100f, 100f, 300f, 200f)
        fun drag(handle: CropHandle, dx: Float, dy: Float) = Crop.drag(start, handle, dx, dy, 400, 300, minSize = 40f)
        assertEquals(CropBox(0f, 0f, 300f, 200f), drag(CropHandle.TOP_LEFT, -500f, -500f))
        assertEquals(CropBox(260f, 160f, 300f, 200f), drag(CropHandle.TOP_LEFT, 500f, 500f))
        assertEquals(CropBox(100f, 100f, 400f, 300f), drag(CropHandle.BOTTOM_RIGHT, 500f, 500f))
        assertEquals(CropBox(100f, 50f, 250f, 200f), drag(CropHandle.TOP_RIGHT, -50f, -50f))
        assertEquals(CropBox(130f, 100f, 300f, 250f), drag(CropHandle.BOTTOM_LEFT, 30f, 50f))
        // Measured from where the drag began: back past the edge, the corner is under the finger again.
        assertEquals(start, drag(CropHandle.BOTTOM_RIGHT, 0f, 0f))
    }

    @Test
    fun aPictureSmallerThanTheSmallestBoxCanStillBeCropped() {
        val tiny = CropBox.whole(30, 20)
        val dragged = Crop.drag(tiny, CropHandle.TOP_LEFT, 10f, 10f, 30, 20, minSize = 40f)
        assertEquals(tiny, dragged)
    }
}

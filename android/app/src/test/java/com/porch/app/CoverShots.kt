package com.porch.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.porch.app.ui.components.COVER_RATIO
import com.porch.app.ui.components.PhotoCropDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Positioning a cover: the wide frame, and the picture that comes out of it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class CoverShots {
    @get:Rule val rule = createComposeRule()

    @Test fun aCoverIsCutToItsWideFrame() {
        val photo = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888).also { b ->
            Canvas(b).apply { drawColor(Color.rgb(39, 64, 94)); drawCircle(600f, 300f, 150f, Paint().apply { color = Color.rgb(242, 198, 109) }); drawRect(0f, 640f, 900f, 1200f, Paint().apply { color = Color.rgb(201, 138, 75) }) }
        }
        val file = File(RuntimeEnvironment.getApplication().cacheDir, "tall.jpg")
        file.outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        var out: Uri? = null
        var cancelled = false
        rule.setContent { com.porch.app.ui.theme.PorchTheme { PhotoCropDialog(Uri.fromFile(file), cover = true, onDone = { out = it }, onCancel = { cancelled = true }) } }
        rule.waitUntil(30_000) { runCatching { rule.onNodeWithText("Use cover").assertExistsEnabled() }.isSuccess || cancelled }
        assertEquals("the photo could be read", false, cancelled)
        rule.onNode(isDialog()).captureToImage().asAndroidBitmap().let { b -> File("build/shots").mkdirs(); File("build/shots/cover-crop.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        rule.onNodeWithText("Use cover").performClick()
        rule.waitUntil(30_000) { out != null }
        val cut = BitmapFactory.decodeFile(out!!.path)
        assertEquals(COVER_RATIO, cut.width.toFloat() / cut.height, 0.02f)
        assertEquals(900, cut.width)
        // the middle of the photo: blue above, sand below
        assertEquals(39f, Color.red(cut.getPixel(450, 10)).toFloat(), 8f)
        assertEquals(201f, Color.red(cut.getPixel(450, cut.height - 10)).toFloat(), 8f)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsEnabled() = assert(androidx.compose.ui.test.isEnabled())
}

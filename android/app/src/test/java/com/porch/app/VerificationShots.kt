package com.porch.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import com.porch.app.data.VerificationRequest
import com.porch.app.data.VerifiedProfile
import com.porch.app.data.VerifyQueueItem
import com.porch.app.ui.components.verifiedWords
import com.porch.app.ui.settings.IdLook
import com.porch.app.ui.settings.RecheckBody
import com.porch.app.ui.settings.RequestCard
import com.porch.app.ui.settings.VerificationBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the verification screens (update 127), with made-up people. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class VerificationShots {
    private val t = "2026-12-24T09:00:00+00:00"

    @Test fun words() {
        assertEquals("ID verified", verifiedWords("identity"))
        assertEquals("Verified creator", verifiedWords("creator"))
        assertEquals("Porch Staff", verifiedWords("staff"))
    }

    @Test fun asking() {
        shot("verify-id", true) { Column { VerificationBody("Nadia Rahman", null, false, null, {}, { _, _, _ -> }, {}, startWith = "identity", username = "nadia") } }
        shot("verify-blue") { Column { VerificationBody("Nadia Rahman", null, false, VerificationRequest(1, "creator", "declined", t, declineReason = "The link didn't open"), {}, { _, _, _ -> }, {}, startWith = "creator", username = "nadia") } }
        shot("verify-kinds", true) { Column { listOf("creator", "figure", "business", "media", "organization", "government", "official", "identity").forEach { com.porch.app.ui.settings.ProfilePreview("Nadia Rahman", "nadia", null, it) } } }
        shot("verify-staff", true) { Column { listOf("official", "staff").forEach { com.porch.app.ui.settings.ProfilePreview("Nadia Rahman", "nadia", null, it) } } }
        shot("verify-pick", true) { Column { VerificationBody("Nadia Rahman", null, false, null, {}, { _, _, _ -> }, {}, username = "nadia") } }
        shot("verify-has", true) { Column { VerificationBody("Nadia Rahman", "identity", false, null, {}, { _, _, _ -> }, {}) } }
        shot("verify-wait", true) { Column { VerificationBody("Nadia Rahman", null, false, VerificationRequest(1, "identity", "pending", t), {}, { _, _, _ -> }, {}) } }
    }

    @Test fun staff() {
        val r = VerifyQueueItem(1, "identity", createdAt = t, username = "rafi", displayName = "Rafi Ahmed", profileCreatedAt = t, followers = 12, posts = 4)
        shot("verify-queue", true) { Column {
            RequestCard(r, true, false, {}, {}, {}, {})
            RequestCard(r.copy(id = 2, kind = "creator", username = "mim", displayName = "Mim Akter", note = "I draw comics about Dhaka traffic", link = "https://example.com/mim"), true, false, {}, {}, {}, {})
            RequestCard(r.copy(id = 3, kind = "person", username = "tania", displayName = "Tania", note = "please verify"), false, false, {}, {}, {}, {})
            RequestCard(r.copy(id = 4, kind = "government", username = "office", displayName = "City Office", note = "We run the city office"), false, false, {}, {}, {}, {})
        } }
        shot("verify-recheck", true) { Column { RecheckBody(listOf(
            VerifiedProfile("1", "nadia", "Nadia Rahman", null, "person", 9, 3, "It's me"),
            VerifiedProfile("2", "mim", "Mim Akter", null, "creator", 840, 120, "I draw comics", "https://example.com/mim"),
            VerifiedProfile("3", "rafi", "Someone Famous", null, "identity", 12, 4, oldName = "Rafi Ahmed"),
        ), false, null, true, {}, {}, {}, {}) } }
        val card = Bitmap.createBitmap(600, 380, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(150, 190, 170)) }
        val bytes = java.io.ByteArrayOutputStream().also { card.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        shot("verify-look", true) { IdLook(r, listOf(bytes), false, {}, {}) }
    }
}

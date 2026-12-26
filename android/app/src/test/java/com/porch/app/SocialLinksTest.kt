package com.porch.app

import com.porch.app.ui.profile.linkHandle
import com.porch.app.ui.profile.linkLabels
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The website has the same examples in tests/social-links.test.mjs. */
@RunWith(RobolectricTestRunner::class)
class SocialLinksTest {
    @Test fun names() = mapOf(
        "https://www.instagram.com/ann.b/?igsh=x1" to "@ann.b",
        "https://www.tiktok.com/@ann" to "@ann",
        "https://facebook.com/share/1HS9r/" to null,
        "https://facebook.com/ann.b" to "@ann.b",
        "https://facebook.com/profile.php?id=5" to null,
        "https://youtube.com/@ann" to "@ann",
        "https://youtube.com/watch?v=1" to null,
        "https://www.instagram.com/p/Abc/" to null,
        "https://snapchat.com/add/ann" to "@ann",
        "https://linkedin.com/in/ann-b/" to "@ann-b",
        "https://ann.com/me" to null,
    ).forEach { (url, name) -> assertEquals(url, name, linkHandle(url)) }

    @Test fun labels() = assertEquals(listOf("@ann", "@ann_b", "Facebook", "Facebook 2", "ann.com"),
        linkLabels(listOf("https://instagram.com/ann", "https://instagram.com/ann/", "https://instagram.com/ann_b", "https://facebook.com/share/1/", "https://facebook.com/share/2/", "https://ann.com/me")).map { it.second })
}

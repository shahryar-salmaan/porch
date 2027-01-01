package com.porch.app

import com.porch.app.data.PostMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A post's page starts with the post that was tapped, and with no other. */
class TappedPostTest {
    @Test fun once() {
        val p = Fake.posts[1]
        PostMemory.tapped(p); assertEquals(p, PostMemory.takeTapped(p.id)); assertNull(PostMemory.takeTapped(p.id))
        PostMemory.tapped(p); assertNull(PostMemory.takeTapped(p.id + 1)); assertNull(PostMemory.takeTapped(p.id))
    }
}

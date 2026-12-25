package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.text.LinkAnnotation
import com.porch.app.data.MiniProfile
import com.porch.app.data.NotificationRow
import com.porch.app.ui.people.NotificationItem
import com.porch.app.ui.people.PeopleOfRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Rafi, Mim and 5 others": each name opens its own person, the others show everyone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class NotificationPeopleTest {
    @get:Rule val rule = createComposeRule()
    private fun rows(n: Int, kind: String = "follow") = listOf("Rafi", "Mim", "Nadia", "Tuhin", "Sadia", "Omar", "Joya").take(n).mapIndexed { i, name ->
        NotificationRow(id = i + 1L, kind = kind, read = true, createdAt = java.time.OffsetDateTime.now().minusHours(i + 1L).toString(), postId = if (kind == "follow") null else 5,
            reaction = if (kind == "like") listOf("love", "haha", "sad")[i % 3] else null, actor = MiniProfile(id = "p$i", username = name.lowercase(), displayName = name)) }

    @Test fun everyNameOpensItsOwnPerson() {
        Fake.signIn()
        val heard = mutableListOf<String>(); val g = rows(7)
        rule.setContent { NotificationItem(g[0], Modifier, { heard += "row" }, { heard += "first" }, {}, others = g.drop(1), onOpenPerson = { heard += it.username }, onPeople = { heard += "everyone" }) }
        val text = rule.onNodeWithText("Rafi, Mim and 5 others", substring = true)
        listOf("who:p0", "who:p1", "others").forEach { tag -> text.performFirstLinkClick { (it.item as? LinkAnnotation.Clickable)?.tag == tag } }
        rule.onNodeWithText("started following you", substring = true).assertExists()
        assertEquals(listOf("rafi", "mim", "everyone"), heard)
    }

    @Test fun thePeopleSheet() {
        Fake.signIn()
        val opened = mutableListOf<String>()
        rule.setContent { PeopleOfRow(rows(7), setOf("p1"), { opened += it }, { opened += "back " + it.username }, null) }
        rule.onNodeWithText("Tuhin").performClick(); rule.onNodeWithText("Follow back").performClick()
        assertEquals(listOf("tuhin", "back mim"), opened)
    }

    @Test fun pictures() { Fake.signIn(); shot("note-people", true) { Column {
        listOf(rows(7), rows(2), rows(3, "like"), rows(1)).forEach { g -> NotificationItem(g[0], Modifier, {}, {}, {}, others = g.drop(1)) }
        PeopleOfRow(rows(5, "like"), emptySet(), {}, {}, {}); PeopleOfRow(rows(3), setOf("p1"), {}, {}, null)
    } } }
}

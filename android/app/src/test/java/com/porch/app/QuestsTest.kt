package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.createComposeRule
import com.porch.app.data.CoinSupply
import com.porch.app.data.Coins
import com.porch.app.data.OwnerQuest
import com.porch.app.data.OwnerQuests
import com.porch.app.data.Quest
import com.porch.app.data.Quests
import com.porch.app.ui.apps.CoinsBody
import com.porch.app.ui.apps.weekEnds
import com.porch.app.ui.settings.GiftForm
import com.porch.app.ui.settings.GiftsSoFar
import com.porch.app.ui.settings.QuestFields
import com.porch.app.ui.settings.QuestsList
import com.porch.app.ui.settings.SupplyBody
import com.porch.app.ui.settings.endsIn
import com.porch.app.ui.settings.supplySays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** Collecting coins (190). The same examples as tests/quests.test.mjs. */
class QuestsTest {
    private fun at(d: Int, h: Int = 12) = java.time.ZonedDateTime.of(2027, 1, d, h, 0, 0, 0, ZoneOffset.UTC)

    @Test fun whenTheWeekEnds() {
        val end = at(4, 0).toInstant().toString()
        assertEquals("until Sunday", weekEnds(end, at(1)))
        assertEquals("until tomorrow", weekEnds(end, at(2)))
        assertEquals("until tonight", weekEnds(end, at(3)))
        assertEquals("", weekEnds(null, at(1)))
    }

    @Test fun howLongAGiftLasts() {
        val now = at(1).toInstant()
        fun says(t: Instant) = endsIn(t.toString(), now)
        assertEquals("ends in 2 days", says(at(3).toInstant()))
        assertEquals("ends in 24 hours", says(at(2).toInstant()))
        assertEquals("ends in 1 hour", says(at(1, 13).toInstant()))
        assertEquals("ends within the hour", says(now.plusSeconds(60)))
        assertEquals("over", says(now))
    }

    @Test fun whetherCoinsPileUp() {
        fun says(made: Long, shop: Long, taken: Long) = supplySays(CoinSupply(month = CoinSupply.Month(made = made, shop = shop, taken = taken)))
        assertTrue(says(0, 0, 0).startsWith("No coins"))
        assertTrue(says(5000, 900, 100).startsWith("Many more"))
        assertTrue(says(900, 100, 0).startsWith("A few more"))
        assertTrue(says(500, 600, 0).startsWith("People spend"))
    }
}

/** How it looks, and that a tap collects the right one. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], qualifiers = "w411dp-h1100dp-420dpi")
class QuestsShots {
    @get:org.junit.Rule val rule = createComposeRule()
    private val soon = Instant.now().plusSeconds(47 * 3600 + 600).toString()
    private val week = Instant.now().plusSeconds(3 * 86400).toString()
    private val quests = Quests(true, week, listOf(
        Quest(9, "gift", "once", "Happy New Year", 1, 500, 1, endsAt = soon), Quest(1, "daily", "day", "Today's coins", 1, 5, 1),
        Quest(2, "talk", "week", "Talk with 3 friends", 3, 20, 3), Quest(3, "play", "week", "Finish a game with 3 different people", 3, 20, 2),
        Quest(4, "comment", "week", "Comment on posts by 5 people", 5, 20, 5, collected = true), Quest(5, "follow", "once", "Follow 5 people", 5, 20, 1), Quest(6, "post", "once", "Write your first post", 1, 30)))

    private fun picture(name: String, dark: Boolean, scroll: Boolean = true, body: @androidx.compose.runtime.Composable () -> Unit) =
        shot(name, dark) { if (scroll) Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) { body() } else body() }

    @Test fun collect() { picture("quests-collect", true, scroll = false) { CoinsBody(Coins(145), null, null, {}, {}, quests = quests) } }
    @Test fun collectLight() { picture("quests-collect", false, scroll = false) { CoinsBody(Coins(145), null, null, {}, {}, quests = quests) } }
    @Test fun supply() { picture("coins-supply", true) { SupplyBody(CoinSupply(48210, 131, 240, 120, listOf(CoinSupply.Group(0, 0, 109), CoinSupply.Group(1, 99, 30), CoinSupply.Group(100, 499, 78),
        CoinSupply.Group(500, 999, 14), CoinSupply.Group(1000, 4999, 7), CoinSupply.Group(5000, null, 2)),
        listOf(0L to 0L, 3000L to 400L, 2200L to 900L, 1800L to 1500L, 2600L to 1200L, 4100L to 2300L, 3900L to 2100L, 1200L to 300L).mapIndexed { n, (a, b) -> CoinSupply.Week(java.time.LocalDate.of(2026, 11, 9).plusWeeks(n.toLong()).toString(), a, b) },
        CoinSupply.Month(11800, 4200, 5000, 1300, 5700, 200))) } }
    @Test fun people() { picture("coins-people", true) { com.porch.app.ui.settings.PeopleBody(listOf("Nadia Rahman" to 9200L, "Rafi Ahmed" to 5400L, "Mina Das" to 2100L, "Tania Islam" to 900L).mapIndexed { n, (name, c) -> CoinSupply.Top("$n", name.substringBefore(' ').lowercase(), name, coins = c) }, false, true, false, null, {}, {}) {} } }
    @Test fun list() { picture("coins-quests", true) { QuestsList(OwnerQuests(true, 240, 1860, 74, listOf(OwnerQuest(1, "daily", "day", 1, 5, words = "Today's coins", now = 41), OwnerQuest(2, "talk", words = "Talk with 3 friends", now = 33),
        OwnerQuest(3, "play", words = "Finish a game with 3 different people", now = 12, live = false), OwnerQuest(4, "follow", "once", 5, words = "Follow 5 people", total = 96))), {}, {}) {} } }
    @Test fun form() { picture("coins-quest-form", true) { QuestFields(OwnerQuest(), false) { _, _, _ -> } } }
    @Test fun gift() { picture("coins-gift", true) { Column { GiftForm(240, 48210, false) { _, _, _, _ -> }
        GiftsSoFar(OwnerQuests(people = 240, quests = listOf(OwnerQuest(9, "gift", "once", 1, 500, words = "Happy New Year", endsAt = soon, total = 88)))) {} } } }

    @Test fun aTapCollectsThatOne() {
        fakeApp()
        var got: Quest? = null
        rule.setContent { com.porch.app.ui.theme.PorchTheme { CoinsBody(Coins(145), null, null, {}, {}, quests = quests, onCollect = { got = it }) } }
        rule.onNode(androidx.compose.ui.test.hasText("Collect 500")).performClickNow()
        rule.runOnIdle { assertEquals(9L, got?.id) }
    }
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performClickNow() { performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
}

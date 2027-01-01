package com.porch.app

import com.porch.app.ui.components.drawEffect
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.InvestigatedMessage
import com.porch.app.data.InvestigatedReaction
import com.porch.app.data.Note
import com.porch.app.ui.chats.FriendNoteBody
import com.porch.app.ui.chats.MyNoteBody
import com.porch.app.ui.profile.MessagesFound
import com.porch.app.ui.profile.ReasonStep
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Test
import com.porch.app.ui.settings.PowersBody as powersBodyOf
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the note windows and the owner's tools. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h800dp-xxhdpi")
class OwnerShots {
    @Before fun signIn() = Fake.signIn()
    private val nadia get() = Fake.me.copy(id = "9", username = "nadia", displayName = "Nadia Rahman")

    /** Porch's own emoji in names, last lines, chips and badges. The pictures are fetched first, or the photo is taken too early. */
    /** The chat with yourself: first in New chat, and how it starts. */
    @Test @Config(sdk = [35], qualifiers = "w360dp-h520dp-xxhdpi") fun messageYourself() {
        Fake.signIn()
        val me = com.porch.app.data.AppState.me!!
        val row = com.porch.app.data.ChatSummary(id = "c", kind = "direct", otherId = me.id, otherName = "Nadia Rahman")
        org.junit.Assert.assertTrue(row.withMe); assertEquals("Nadia Rahman (You)", row.title)
        org.junit.Assert.assertFalse(row.copy(otherId = "someone").withMe)
        val people = listOf(com.porch.app.ui.chats.PickedPerson(me.id, "Nadia Rahman (You)", null, "nadia"), com.porch.app.ui.chats.PickedPerson("r", "Rafi Ahmed", null, "rafi"))
        shot("message-yourself-new") { Column(Modifier.padding(top = 12.dp)) { com.porch.app.ui.chats.NewChatBody("", {}, com.porch.app.ui.chats.PeopleFound(people, false, null), null, {}) {} } }
        shot("message-yourself") { Column(Modifier.padding(top = 60.dp)) { com.porch.app.ui.chats.ChatIntro(me.id, "Nadia Rahman (You)", null, "nadia", null, false, null, null, myself = true) } }
    }

    /** Somebody opened a group chat's secret link. */
    @Test @Config(sdk = [35], qualifiers = "w360dp-h420dp-xxhdpi") fun groupLink() {
        val g = com.porch.app.data.LinkedChat("ab12ab12ab12ab12ab12", "Weekend trips", null, false, 12)
        for (dark in listOf(false, true)) shot("group-link", dark) { androidx.compose.foundation.layout.Box(Modifier.padding(top = 24.dp)) { com.porch.app.ui.chats.JoinChatBody(g, false, false) {} } }
        shot("group-link-in", true) { androidx.compose.foundation.layout.Box(Modifier.padding(top = 24.dp)) { com.porch.app.ui.chats.JoinChatBody(g.copy(approval = true, chat = "c1"), false, false) {} } }
        fakeApp(); Fake.signIn()
        val l = com.porch.app.ui.PorchWebLink("j", "ab12ab12ab12ab12ab12"); val mineToo = l.copy(id = "cd12ab12ab12ab12ab12"); val page = com.porch.app.ui.PorchWebLink("g", "old-dhaka-walks")
        val known = com.porch.app.ui.components.GroupCards
        known.remember(l, com.porch.app.ui.components.GroupCardFacts("Weekend trips", null, 12, false)); known.remember(mineToo, com.porch.app.ui.components.GroupCardFacts("Cousins", null, 8, false, chat = "other")); known.remember(page, com.porch.app.ui.components.GroupCardFacts("Old Dhaka walks", null, 214, true))
        for (dark in listOf(false, true)) shot("group-card-chat", dark) { androidx.compose.foundation.layout.Column(Modifier.padding(12.dp)) {
            listOf("u2" to l, Fake.me.id to mineToo).forEachIndexed { i, (who, x) -> com.porch.app.ui.chats.MessageBubble(com.porch.app.data.Message(i + 1L, "c", who, "https://porch.bd/j/${x.id}", createdAt = "2026-12-26T10:00:00Z"), who == Fake.me.id, true, true, null, null, false, null, null, emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}) }
        } }
        for (dark in listOf(false, true)) shot("group-card-post", dark) { androidx.compose.foundation.layout.Column {
            com.porch.app.ui.components.PostCard(Fake.posts[1].copy(body = "We walk every Friday morning, come along! https://porch.bd/g/old-dhaka-walks", imageUrl = null, quoteOf = null, poll = null), {}, {}, {})
            com.porch.app.ui.components.PostCard(Fake.posts[0].copy(body = "https://porch.bd/j/${l.id}", imageUrl = null, quoteOf = null, poll = null), {}, {}, {})
        } }
        shot("group-link-ask") { androidx.compose.foundation.layout.Box(Modifier.padding(top = 24.dp)) { com.porch.app.ui.chats.JoinChatBody(g.copy(approval = true), false, false) {} } }
    }

    @Test fun emojiEverywhere() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        kotlinx.coroutines.runBlocking { listOf("📚", "😊", "🍛", "🔥").forEach { e ->
            coil3.SingletonImageLoader.get(app).execute(coil3.request.ImageRequest.Builder(app).data(com.porch.app.ui.components.EmojiImages.url(com.porch.app.ui.components.EmojiImages.code(app, e)!!)).build()) } }
        listOf(false, true).forEach { dark -> shot("emoji-everywhere", dark) { Column {
            com.porch.app.ui.chats.ChatRow(com.porch.app.data.ChatSummary("1", "direct", otherId = "nadia", otherName = "Nadia 🔥 Rahman", lastBody = "Book fair! 📚😊", lastSender = "a", unread = 2, lastMessageAt = "2026-12-17T10:50:00Z"), "me", {}, {})
            com.porch.app.ui.chats.ChatRow(com.porch.app.data.ChatSummary("2", "group", name = "Dhaka foodies 🍛", lastBody = "Chess ♟ and tea ™ on Friday 😊", lastSender = "me", memberCount = 8, lastMessageAt = "2026-12-17T08:00:00Z"), "me", {}, {})
        } } }
    }

    @Test fun notes() = listOf(false, true).forEach { dark ->
        shot("note-friend", dark) { FriendNoteBody(nadia, Note("9", "exam finally over, who's up for tea? ☕", createdAt = "2026-12-20T10:00:00Z"), "", {}, false, {}, {}, {}, {}, {}) }
        shot("note-mine", dark) { MyNoteBody(Fake.me, null, "", {}, "friends", {}, false, {}, {}) }
    }

    private val stats = com.porch.app.data.PersonStats("very", false, java.time.Instant.now().minusSeconds(7300).toString(), 2700, 18720, 41000, 6, 9, 3,
        listOf(0, 0, 0, 0, 12, 35, 0, 48, 90, 22, 64, 15, 71, 45).mapIndexed { i, m -> com.porch.app.data.AppTimeDay("2026-12-${12 + i}", m) }, 1240, 9, 14, 86, 312, 0, 1240)

    @Test fun staffSheet() = listOf(false, true).forEach { dark ->
        shot("staff", dark) {
            com.porch.app.ui.components.SheetBody("Staff tools", "Everything you do here is logged", scroll = false) {
                com.porch.app.ui.profile.StaffBody(nadia.copy(createdAt = "2026-11-03T09:00:00+00:00"), dark, listOf(com.porch.app.data.LinkedProfile(id = "2", username = "nadia_cooks")),
                    "creator", 1f, 1240, false, true, { true }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, role = "moderator", stats = stats)
            }
        }
        shot("glance", dark) { Column(Modifier.padding(16.dp)) {
            com.porch.app.ui.profile.GlancePill("Very active", stats) {}
            com.porch.app.ui.profile.TopChats("Who they chat with most", listOf(com.porch.app.ui.profile.TopChat("Rafi Ahmed", "@rafi", null, 420, 388), com.porch.app.ui.profile.TopChat("Tisha", "@tisha", null, 96, 4)))
        } }
    }

    @Test fun dashboard() = listOf(false, true).forEach { dark -> shot("dashboard", dark) {
        fun r(n: String, a: Long, s: String, u: String) = com.porch.app.ui.settings.Ranked(n.lowercase(), n, null, null, a, s, u)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            com.porch.app.ui.settings.PartsBar(listOf("Now", "Who uses Porch"), 0) {}
            com.porch.app.ui.settings.FindPerson {}
            com.porch.app.ui.settings.ToolGrid(listOf("People", "Reports", "Verification", "Posts", "Announce", "Staff", "Videos", "Bots", "Problems", "Rules", "Audit log"), if (dark) emptyMap() else mapOf("Reports" to 1, "Verification" to 22)) {}
            com.porch.app.ui.settings.TodayCard(com.porch.app.data.AdminDay("2026-12-25", signups = 4, posts = 31, comments = 120, messages = 2412), com.porch.app.data.AdminDay("2026-12-24", signups = 9, posts = 44, comments = 201, messages = 5100))
            com.porch.app.ui.settings.TopPeopleBody(if (dark) "calls" else "time", {}, 7, {}, listOf(r("Nadia Rahman", 18720, "5h 12m", "6 days"), r("Rafi", 9000, "2h 30m", "5 days"), r("Mim", 900, "15m", "1 day")),
                (1..14).map { com.porch.app.data.AppTimeDay("2026-12-$it", it * 17 % 90 + 20) }, null, {})
            com.porch.app.ui.settings.Totals(listOf("Accounts" to 195, "New this week" to 60, "Here this week" to 140, "Posts" to 1204, "Banned" to 1))
        }
    } }

    @Test fun staffTeam() = listOf(false, true).forEach { dark ->
        fun s(n: String, role: String) = com.porch.app.data.StaffMember(n, n.lowercase(), n, role = role, grantedBy = if (role == "owner") null else "samir")
        shot("staff-team", dark) { com.porch.app.ui.settings.StaffTeamBody(listOf(s("Samir", "owner"), s("Nadia Rahman", "admin"), s("Rafi", "safety"), s("Mim", "community").copy(custom = true), s("Tisha", "support")), null, "Samir", { true }, {}, {}, {}, {}) }
    }

    @androidx.compose.runtime.Composable
    private fun androidx.compose.foundation.layout.ColumnScope.powersShot(p: com.porch.app.data.StaffMember, on: Set<String>, open: String?) {
        androidx.compose.material3.Text(p.displayName.orEmpty(), style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
        powersBodyOf(p, on, if (open == null) 30 else 7, false, open, {}, {}, {})
    }

    @Test fun staffPowers() = listOf(false to null, true to "People").forEach { (dark, open) -> shot("staff-powers-" + (open ?: "closed"), dark) {
        val usual = listOf("stats.view", "users.view", "roles.view", "reports.view", "reports.messages", "reports.resolve", "content.remove", "comments.remove", "stories.remove", "messages.remove", "users.restrict", "users.suspend", "notice.send")
        androidx.compose.foundation.layout.Column { powersShot(com.porch.app.data.StaffMember("m", "mim", "Mim Akter", role = "moderator", permissions = usual, usual = usual), usual.toSet() - "stories.remove" + "appeals.handle", open) }
    } }

    /** The same examples as in tests/staff-powers.test.mjs. */
    @Test fun powersThatNeedEachOther() {
        fun f(on: Set<String>, key: String, yes: Boolean) = com.porch.app.ui.settings.turnPower(on, key, yes)
        org.junit.Assert.assertEquals(setOf("users.view", "users.suspend"), f(emptySet(), "users.suspend", true))
        org.junit.Assert.assertEquals(setOf("appeals.handle"), f(setOf("users.view", "users.ban", "users.email", "appeals.handle"), "users.view", false))
        org.junit.Assert.assertEquals(setOf("reports.view"), f(setOf("reports.view", "messages.remove"), "messages.remove", false))
        org.junit.Assert.assertEquals(setOf("appeals.handle"), f(emptySet(), "appeals.handle", true))
    }

    @Test fun whoMayGiveWhichRole() {
        val owner = { _: String -> true }; val admin = { p: String -> p == "roles.manage" }; val mod = { _: String -> false }
        fun keys(now: String?, can: (String) -> Boolean) = com.porch.app.ui.settings.rolesToGive(now, can).map { it.key }
        org.junit.Assert.assertEquals(listOf("", "support", "moderator", "safety", "reviewer", "verifier", "appeals", "community", "bots", "admin"), keys(null, owner))
        org.junit.Assert.assertEquals(listOf("", "support", "moderator", "safety", "reviewer", "verifier", "appeals", "community", "bots"), keys("support", admin))
        org.junit.Assert.assertEquals("an admin can't change an admin", emptyList<String>(), keys("admin", admin))
        org.junit.Assert.assertEquals("nobody can change the owner", emptyList<String>(), keys("owner", owner))
        org.junit.Assert.assertEquals(emptyList<String>(), keys(null, mod))
    }

    @Test fun activeNow() = shot("active-now", true) {
        fun p(n: String, here: Boolean, s: Int, d: Int = 1) = com.porch.app.data.ActivePerson(n, n.lowercase(), n, here = here, seenAt = java.time.Instant.now().minusSeconds(700).toString(), today = s, seconds = s, days = d)
        val some = listOf(p("Nadia", true, 7500, 6), p("Rafi", true, 2400, 5), p("Tisha", true, 30).copy(hidden = true), p("Junayed", false, 900, 3), p("Mim", false, 660, 2), p("Sami", false, 300))
        Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            com.porch.app.ui.settings.ActiveNow(kotlinx.serialization.json.Json.parseToJsonElement("""{"now":4,"hour":9,"day":48}""") as kotlinx.serialization.json.JsonObject, some)
        }
    }

    @Test fun viewedApp() = shot("view-app", true) {
        com.porch.app.ui.profile.ViewedAppFrame("wallet", "2025-12-23T09:00:00+00:00", null, {}, {}) { com.porch.app.ui.apps.WalletScreen {} }
    }

    @Test fun owner() {
        shot("owner-reason", true) { ReasonStep(nadia) {} }
        shot("owner-messages", true) {
            MessagesFound(listOf(InvestigatedMessage(2, "nadia", "Nadia Rahman", "Send me the code you got", createdAt = "2026-12-20T10:05:00Z"),
                InvestigatedMessage(1, "rafi", "Rafi Ahmed", "", createdAt = "2026-12-20T10:00:00Z", deletedAt = "x")), true, listOf(InvestigatedReaction(2, "3", "rafi", "haha")), {}, {}, {}, {})
        }
        shot("view-bar", true) {
            Column {
                com.porch.app.ui.profile.ViewBar(com.porch.app.data.Profile(id = "1", username = "nadia", displayName = "Nadia Rahman")) {}
                com.porch.app.ui.apps.AppsBody(java.time.LocalDate.of(2026, 12, 23), listOf(com.porch.app.ui.apps.DayLine("private", com.porch.app.ui.apps.MiniApp.Calendar, "Their day", "Open Calendar")), { com.porch.app.ui.apps.viewLine(it) }, emptySet(), {}, {})
            }
        }
    }

    @Test fun bangla() = shot("bangla", true) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.material3.Text("শুভ সকাল বন্ধুরা। মাকে ভালোবাসলে লাইক দিন।", style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
            androidx.compose.material3.Text("তুমি অন্যদের \"না\" বলতে পারো না। Porch আর ২০২৬: প্রবৃত্তি গোষ্ঠীর পরামর্শ আর ভয়ংকর আদেশের মধ্যে পার্থক্য করতে পারে, মস্তিষ্ক।", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
        }
    }

    @Test fun coins() {
        val rows = listOf(com.porch.app.data.CoinRow(3, -30, "sent", "for tea ☕", "2026-12-22T10:00:00Z", "rafi", "Rafi Ahmed"), com.porch.app.data.CoinRow(2, 12, "received", "", "2026-12-21T10:00:00Z", "nadia", "Nadia Rahman"),
            com.porch.app.data.CoinRow(1, 500, "given", "Welcome", "2026-12-20T10:00:00Z"))
        shot("coins", true) { com.porch.app.ui.apps.CoinsBody(com.porch.app.data.Coins(482, rows), null, 12500L to 25L, {}, {}) }
        shot("coins-send", true) { com.porch.app.ui.apps.CoinAmount(com.porch.app.ui.chats.PickedPerson("9", "Nadia Rahman", null, "nadia", "person"), 482, false) { _, _ -> } }
        shot("coins-owner", true) { com.porch.app.ui.apps.CoinAmount(com.porch.app.ui.chats.PickedPerson("9", "Nadia Rahman", null, "nadia", "person"), null, false, com.porch.app.ui.apps.OwnerSide(482, true) {}) { _, _ -> } }
    }

    /** The things in the shop, straight from the database update, so a style the app can't draw is noticed here. */
    private fun updates(vararg names: String) = names.joinToString("\n") { java.io.File("../../supabase/migrations/$it.sql").readText() }
    private val art by lazy { Regex("set art = '(.*)' where id = '(\\w+)'").findAll(updates("111_shop_frame_art", "114_hats_and_animals", "115_shop_collections", "121_more_effects", "122_palestine_frame", "138_chat_bubbles"))
        .associate { it.groupValues[2] to kotlinx.serialization.json.Json.decodeFromString<List<com.porch.app.data.ArtLayer>>(it.groupValues[1]) } }
    private val packs by lazy { Regex("set pack = '(\\w+)' where id in \\((.*)\\)").findAll(updates("115_shop_collections")).groupBy({ it.groupValues[1] }, { it.groupValues[2] })
        .mapValues { (_, v) -> v.flatMap { l -> l.split(", ").map { it.trim('\'') } }.toSet() } }
    private fun shopItems(vararg owned: String) = Regex("""\('(\w+)', '(\w+)', '([^']+)', (\d+), '([^']*)', '\{([^}]*)\}', -?\d+(?:, '(\w+)')?\)""")
        .findAll(updates("138_chat_bubbles", "122_palestine_frame", "121_more_effects", "115_shop_collections", "114_hats_and_animals", "109_coin_shop"))
        .map { it.groupValues }.map { g -> val (_, id, kind, name, price, style, c) = g; com.porch.app.data.ShopItem(id, kind, name, price.toLong(), style, c.split(',').filter { it.isNotBlank() }, true, id in owned, art = art[id], pack = g[7].ifEmpty { null } ?: packs.entries.firstOrNull { id in it.value }?.key ?: "Classics") }.toList()
    private operator fun List<String>.component6() = get(5)
    private operator fun List<String>.component7() = get(6)

    @Test fun shop() {
        val items = shopItems("aurora", "nebula", "script", "dusk", "fireflies")
        assertEquals(159, items.size)
        val shop = com.porch.app.data.Shop(140, true, mapOf("frame" to "aurora", "name" to "nebula", "font" to "script", "profile" to "dusk", "effect" to "fireflies"), items)
        val me = com.porch.app.ui.apps.Wearer("Nadia Rahman", "nadia", null)
        listOf("frame", "font", "name", "profile", "effect", "theme", "bubble").forEach { k ->
            shot("shop-$k", k != "name") { com.porch.app.ui.apps.ShopBody(shop, null, me, k, {}, false, {}, {}) }
        }
        shot("shop-item", true) { com.porch.app.ui.apps.ShopSheetBody(items.first { it.id == "starlight" }, shop, me, null, false, true, {}, {}, {}, { _, _ -> }) }
        shot("shop-buying", true) { com.porch.app.ui.apps.ShopSheetBody(items.first { it.id == "bengaltiger" }, shop.copy(balance = 900), me, null, true, true, {}, {}, {}, { _, _ -> }) }
        shot("shop-bought", true) { com.porch.app.ui.apps.ShopSheetBody(items.first { it.id == "bengaltiger" }, shop, me, null, false, true, {}, {}, {}, { _, _ -> }, bought = "Bengal tiger is yours") }
        shot("shop-theme") { com.porch.app.ui.apps.ShopSheetBody(items.first { it.id == "dusk" }, shop.copy(wears = emptyMap()), me, null, false, false, {}, {}, {}, { _, _ -> }) }
        shot("shop-chat-theme", true) { com.porch.app.ui.apps.ShopSheetBody(items.first { it.kind == "theme" }, shop, me, null, false, false, {}, {}, {}, { _, _ -> }) }
        shot("shop-tiles", true) { com.porch.app.ui.apps.ShopBody(shop.copy(items = items.filter { it.kind == "profile" }), null, me, "profile", {}, false, {}, {}) }
        shot("shop-free", true) { com.porch.app.ui.apps.ShopSheetBody(items.first { it.id == "palestine" }, shop, me, null, false, false, {}, {}, {}, { _, _ -> }) }
        assertEquals(true, shop.wears(items.first { it.id == "aurora" })); assertEquals(false, shop.wears(items.first { it.id == "river" }))
        // every layer of every drawing can be read, and has a colour the app knows
        assertEquals(87, art.size)
        items.filter { it.kind == "bubble" }.forEach { i -> val b = com.porch.app.ui.components.BubbleArt.of(i)!!; assertEquals(i.id, 0, b.places.count { it.art.isEmpty() }) }
        shot("shop-bubble-sheet", true) { com.porch.app.ui.apps.ShopSheetBody(items.first { it.id == "bengaltiger" }, shop, me, null, false, false, {}, {}, {}, { _, _ -> }) }
        com.porch.app.ui.components.Looks.learn(items)
        com.porch.app.ui.components.Looks.set("bub", com.porch.app.data.ProfileLook("bub", mapOf("bubble" to "panda"))); com.porch.app.ui.components.Looks.set("bub2", com.porch.app.data.ProfileLook("bub2", mapOf("bubble" to "bengaltiger")))
        shot("bubble-chat", true) { Column(androidx.compose.ui.Modifier.padding(horizontal = 12.dp)) {
            val words = listOf("bub" to "The bus leaves at 7", "bub2" to "Ok", "bub2" to "Should I bring anything? I can stop at the shop on my way home from work", "bub" to "Just yourself")
            words.forEachIndexed { i, (who, w) -> com.porch.app.ui.chats.MessageBubble(com.porch.app.data.Message(i + 1L, "c", who, w, createdAt = "2026-12-26T10:00:00Z"), who == "bub2", first = i != 2, last = i != 1,
                senderName = null, senderAvatar = null, showAvatar = who == "bub", quoted = null, quotedName = "", reactions = if (i == 2) listOf(com.porch.app.data.MessageReaction(3, "a", "love")) else emptyList(),
                onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}) }
        } }
        shot("new-messages", true) { Column(androidx.compose.ui.Modifier.padding(12.dp)) { com.porch.app.ui.chats.NewPillBody("12 new messages") {}; com.porch.app.ui.chats.NewLine() } }
        shot("story-over", true) { Column(androidx.compose.ui.Modifier.padding(horizontal = 12.dp)) {
            listOf("Story" to "So beautiful!", "Eid Mubarak everyone, see you all at the mela tomorrow" to "Same to you").forEachIndexed { i, (story, w) -> com.porch.app.ui.chats.MessageBubble(
                com.porch.app.data.Message(i + 1L, "c", "p$i", w, createdAt = "2026-01-02T10:00:00Z", storyRef = com.porch.app.data.StoryRef(4, text = story)), i == 1, first = true, last = true,
                senderName = null, senderAvatar = null, showAvatar = i == 0, quoted = null, quotedName = "", reactions = emptyList(),
                onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}) }
        } }
        listOf(true, false).forEach { dark -> shot("bubbles-all", dark) { Column { items.filter { it.kind == "bubble" }.chunked(3).take(6).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { com.porch.app.ui.components.BubbleWords(it, "Cha at 5?", small = 0.8f) } } } } } }
        items.filter { it.art != null }.forEach { i ->
            val layers = com.porch.app.ui.components.frameArt(i)
            assertEquals(i.id, i.art!!.size, layers.count { it.fill != null || it.line != null })
        }
        val byId = items.associateBy { it.id }
        assertEquals("Rickshaw", com.porch.app.ui.chats.ChatStyle.of("rickshaw", byId)?.name)
        assertEquals(null, com.porch.app.ui.chats.ChatStyle.of("sunrise", byId))
        assertEquals(emptyList<String>(), items.filter { it.kind != "font" && it.shades.isEmpty() }.map { it.id })
    }

    /** Hats and animals (update 114), and putting them on from your own profile. */
    @Test fun myStyle() {
        val items = shopItems("santahat", "sleepycat", "crown", "kitty", "aurora", "nebula", "lagoon", "script", "dusk", "fireflies")
        val shop = com.porch.app.data.Shop(140, false, mapOf("frame" to "santahat", "name" to "nebula", "profile" to "dusk"), items)
        val me = com.porch.app.ui.apps.Wearer("Nadia Rahman", "nadia", null)
        listOf(false, true).forEach { dark -> shot("my-style", dark) { com.porch.app.ui.apps.MyStyleBody(shop, null, me, { _, _ -> }, {}) } }
        shot("my-style-none", true) { com.porch.app.ui.apps.MyStyleBody(shop.copy(wears = emptyMap(), items = shopItems()), null, me, { _, _ -> }, {}) }
        com.porch.app.ui.components.Looks.learn(items)
        fun wear(id: String, vararg w: Pair<String, String>) = com.porch.app.ui.components.Looks.set(id, com.porch.app.data.ProfileLook(id, w.toMap()))
        wear(Fake.me.id, "frame" to "sleepycat"); wear(Fake.posts[0].authorId, "frame" to "santahat"); wear(Fake.posts[2].authorId, "frame" to "kitty")
        try {
            listOf(false, true).forEach { dark -> shot("my-style-profile", dark) { Column {
                com.porch.app.ui.profile.ProfileHeader(Fake.me, com.porch.app.data.FollowCounts(10, 11), null, onOpenProfile = {}, mine = true, corner = { com.porch.app.ui.profile.OwnProfileButtons({}, {}) {} }, actions = {})
                com.porch.app.ui.components.PostCard(Fake.posts[0], {}, {}, {}); com.porch.app.ui.components.PostCard(Fake.posts[2], {}, {}, {})
            } } }
        } finally { wear(Fake.me.id); wear(Fake.posts[0].authorId); wear(Fake.posts[2].authorId) }
    }

    /** Every font and new effect from update 115, in both alphabets. */
    @Test fun collections() {
        val items = shopItems()
        listOf(false, true).forEach { dark -> shot("shop-all-fonts", dark) { Column(androidx.compose.ui.Modifier.padding(16.dp)) {
            items.filter { it.kind == "font" }.forEach { f -> androidx.compose.material3.Text("Nadia Rahman 27 নাদিয়া রহমান", maxLines = 1,
                style = com.porch.app.ui.components.nameStyle(androidx.compose.material3.MaterialTheme.typography.titleLarge, mapOf("font" to f, "name" to items.first { it.id == "sakurapink" }))) }
        } } }
        items.filter { it.kind == "effect" && it.art != null }.chunked(8).forEachIndexed { at, some -> shot("shop-all-effects-$at", true) { Column {
            some.forEach { e -> val art = com.porch.app.ui.components.frameArt(e).groupBy { it.group }.values.toList()
                androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.fillMaxWidth().height(96.dp).padding(2.dp).background(androidx.compose.ui.graphics.Color(0xFF26304A)).clipToBounds()) { drawEffect(e, 7.3f, false, art) } }
        } } }
    }

    /** Looks from the shop on a real profile and on posts. */
    @Test fun looks() {
        com.porch.app.ui.components.Looks.learn(shopItems())
        fun wear(id: String, vararg w: Pair<String, String>) = com.porch.app.ui.components.Looks.set(id, com.porch.app.data.ProfileLook(id, w.toMap()))
        wear(Fake.me.id, "frame" to "shiuli", "name" to "lagoon", "font" to "elegant", "profile" to "rosewater", "effect" to "petalfall")
        wear(Fake.posts[0].authorId, "frame" to "nakshi", "name" to "lava", "font" to "bubbly")
        try {
            listOf(false, true).forEach { dark -> shot("looks-profile", dark) {
                com.porch.app.ui.profile.ProfileHeader(Fake.me, com.porch.app.data.FollowCounts(10, 11), null, onOpenProfile = {}, mine = true, corner = {}, actions = {})
            } }
            wear(Fake.me.id, "frame" to "foxspirit", "name" to "sakurapink", "font" to "pixelfont", "profile" to "dusk", "effect" to "sakurafall")
            listOf(false, true).forEach { dark -> shot("looks-fox", dark) {
                com.porch.app.ui.profile.ProfileHeader(Fake.me, com.porch.app.data.FollowCounts(10, 6), null, onOpenProfile = {}, actions = {})
            } }
            shot("looks-feed", true) { androidx.compose.foundation.layout.Column {
                com.porch.app.ui.home.BackAgain(); com.porch.app.ui.components.PostCard(Fake.posts[0], {}, {}, {}); com.porch.app.ui.home.CaughtUp(); com.porch.app.ui.components.PostCard(Fake.posts[2], {}, {}, {})
            } }
        } finally { wear(Fake.me.id); wear(Fake.posts[0].authorId) }
    }

    /** One quiet line under a post (183): a comment, never who liked it, and never with a muted word. */
    @Test fun talk() {
        val peek = com.porch.app.data.CommentPeek(1, "s1", "riya", "Riya Sen", text = "Save me a cup, I'm ten minutes away and the traffic is terrible")
        val posts = listOf(Fake.posts[0].copy(peek = peek), Fake.posts[1], Fake.posts[2])
        val first = Fake.posts[1].copy(id = 91, commentCount = 0); val wrote = Fake.posts[0].copy(id = 92, peek = peek)
        com.porch.app.data.PostMemory.reacted("me", 91, "love"); com.porch.app.data.PostMemory.said("me", 92, "I'm coming too, keep a chair")
        listOf(false, true).forEach { dark -> shot("feed-say", dark) { Column { listOf(first, wrote).forEach { com.porch.app.ui.components.PostCard(it, {}, {}, {}, onHide = {}) } } } }
        listOf(false, true).forEach { dark -> shot("feed-talk", dark) { Column { posts.forEach { com.porch.app.ui.components.PostCard(it, {}, {}, {}) } } } }
        val many = List(8) { Fake.posts[0].copy(id = 100L + it, fewFollowed = it == 0) }
        val rest = com.porch.app.ui.home.PeopleRest
        fun above(p: List<com.porch.app.data.FeedPost>, may: Boolean = true) = rest.above(p, "me") { may }
        org.junit.Assert.assertEquals(listOf(null, null, null, null, 105L), listOf(above(many.take(3)), above(many.drop(1)), above(many.map { it.copy(again = it.id > 102) }), above(many, false), above(many)))
    }

    /** For You: the question under a post, the answer, and people to follow where the new posts end (112). */
    @Test fun interest() {
        val people = listOf(
            com.porch.app.data.Suggestion("s1", "riya", "Riya Sen", reason = "follows_you"),
            com.porch.app.data.Suggestion("s2", "tanvir", "Tanvir Ahmed", reason = "mutual", reasonName = "Nadia Rahman", mutualCount = 3),
            com.porch.app.data.Suggestion("s3", "mehedi", "Mehedi Hasan Chowdhury", reason = "new"))
        listOf(false, true).forEach { dark -> shot("feed-interest", dark) { Column {
            com.porch.app.ui.components.PostCard(Fake.posts[0], {}, {}, {})
            com.porch.app.ui.home.AskInterest(Fake.posts[0].authorName, null) {}
            com.porch.app.ui.home.AskInterest(Fake.posts[0].authorName, 1) {}
            com.porch.app.ui.home.CaughtUp()
            com.porch.app.ui.home.SomePeopleCard(people, mapOf("s3" to "following"), {}, {}, {}, {})
        } } }
        fun posts(n: Int) = List(n) { Fake.posts[0].copy(id = it + 1L, ask = true) }
        assertEquals(setOf(4L, 16L), com.porch.app.ui.home.pickAsk(posts(60), emptySet()))
        assertEquals(setOf(4L, 16L), com.porch.app.ui.home.pickAsk(posts(40), com.porch.app.ui.home.pickAsk(posts(10), emptySet())))
        assertEquals(emptySet<Long>(), com.porch.app.ui.home.pickAsk(posts(3), emptySet()))
    }

    /** For You: pages belong to one visit; pulling or 15 minutes away starts a new one. */
    @Test fun visits() {
        var now = 0L
        val v = com.porch.app.ui.home.FeedVisit { now }
        assertEquals("infinity", v.start)
        v.seen(listOf(Fake.posts[0].copy(rankedAt = "2026-12-23T10:00:00+00:00")))
        assertEquals("2026-12-23T10:00:00+00:00", v.start)
        now += 16 * 60_000; assertEquals("infinity", v.start)
        v.seen(listOf(Fake.posts[0].copy(rankedAt = "b"))); v.seen(emptyList()); assertEquals("b", v.start)
        v.asks[1L] = 1; v.seen(listOf(Fake.posts[0].copy(rankedAt = "b"))); assertEquals(1, v.asks.size)
        v.seen(listOf(Fake.posts[0].copy(rankedAt = "c"))); assertEquals(0, v.asks.size)
        v.end(); assertEquals("infinity", v.start)
    }

    @Test fun poll() {
        val p = @androidx.compose.runtime.Composable { q: String, c: List<String>, d: Int -> Column(Modifier.padding(16.dp)) { com.porch.app.ui.home.PollMaker(q, c, {}, d, {}, false, {}, {}) } }
        shot("poll-new", true) { p("", listOf("", ""), 7) }
        shot("poll-full", false) { p("Where next?", listOf("Cox's Bazar", "সাজেক ভ্যালি", "Sylhet"), 1) }
    }

    @Test fun pollNeeds() {
        val needs = { q: String, c: List<String> -> com.porch.app.ui.home.pollNeeds(q, c) }
        org.junit.Assert.assertNotNull(needs(" ", listOf("a", "b")))
        org.junit.Assert.assertNotNull(needs("q", listOf("a", " ")))
        org.junit.Assert.assertNotNull(needs("q", listOf("a", "b", "B ")))
        org.junit.Assert.assertNull(needs("q", listOf("a", "b", "")))
    }

    private fun audit(id: Long, action: String, target: String?, json: String, at: String = java.time.Instant.now().toString()) = com.porch.app.data.AuditRow(id, at, "1", "owner", action, target,
        kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject)

    @Test fun auditLog() {
        val old = java.time.Instant.now().minusSeconds(86400).toString()
        val rows = listOf(audit(9, "chat.investigate_read", null, """{"chat":"ca7b","before":null,"reason":"Reports of a scam or fraud"}"""),
            audit(8, "chat.investigate_read", null, """{"chat":"aaa0","before":null,"reason":"Reports of a scam or fraud"}"""),
            audit(7, "account.investigate_activity", "2", """{"reason":"Reports of a scam or fraud"}"""), audit(6, "verification.approved", "3", """{"kind":"creator","self":false,"reason":"","request_id":33}"""),
            audit(5, "staff.role_changed", "3", """{"from":null,"to":"moderator"}""", old), audit(4, "user.suspended", "2", """{"days":7,"reason":"Spam"}""", old), audit(3, "coins.given", "3", """{"amount":50,"note":""}""", old),
            audit(2, "verification.removed", "2", """{"kind":"creator","reason":"please check ur dm"}""", old), audit(1, "user.unbanned", "3", "{}", old).copy(undoneAt = old))
        val names = mapOf("1" to "shahryar", "2" to "rafi", "3" to "nadia")
        org.junit.Assert.assertEquals("the same look twice is one line", 8, com.porch.app.ui.settings.auditFold(rows).size)
        org.junit.Assert.assertEquals("None → moderator", com.porch.app.ui.settings.auditDetail(rows[4]).replaceFirstChar { it.uppercase() })
        org.junit.Assert.assertEquals("7 days", com.porch.app.ui.settings.auditDetail(rows[5]))
        org.junit.Assert.assertEquals("Something new", com.porch.app.ui.settings.auditKind("something.new").words)
        shot("audit", true) { com.porch.app.ui.settings.AuditBody(rows, names, null, true, false, 40, "", {}, "all", {}, {}, {}, onUndone = {}) }
        shot("audit-details", true) { com.porch.app.ui.settings.AuditDetails(rows.take(2), names) {} }
    }

    @Test @Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi") fun gifts() {
        val info = com.porch.app.data.GiftInfo(85, 10, 42, listOf(com.porch.app.data.Giver("2", "rafi", "Rafi Ahmed", amount = 60), com.porch.app.data.Giver("9", "nadia", "Nadia Rahman", null, "person", 25)))
        shot("gift-posts", true) { Column {
            com.porch.app.ui.components.PostCard(Fake.posts[0].copy(giftCoins = 1250, likeCount = 1240, commentCount = 118, repostCount = 34, topReactions = listOf("love", "haha", "wow", "sad")), {}, {}, {})
            com.porch.app.ui.components.PostCard(Fake.posts[1], {}, {}, {})
            com.porch.app.ui.components.PostCard(Fake.posts[2].copy(giftCoins = 85), {}, {}, {})
        } }
        shot("gift-give", true) { com.porch.app.ui.components.GiftBody(info, null, false) {} }
        shot("gift-steady", true) { Column {   // the same height before and after the answer
            com.porch.app.ui.components.GiftBody(null, null, false) {}
            com.porch.app.ui.components.GiftBody(com.porch.app.data.GiftInfo(), null, false) {}
        } }
        shot("gift-givers", true) { Column { com.porch.app.ui.components.Givers(info, null) {} } }
    }

    @Test fun apps() {
        val at = java.time.LocalDateTime.of(2026, 12, 23, 9, 21)
        org.junit.Assert.assertEquals("in 2 h 36 min", com.porch.app.ui.apps.untilText(at.withSecond(40), at.withHour(11).withMinute(57)))
        org.junit.Assert.assertEquals("in 1 min", com.porch.app.ui.apps.untilText(at.withSecond(40), at.plusMinutes(1)))
        org.junit.Assert.assertEquals("now", com.porch.app.ui.apps.untilText(at, at))
        val m = com.porch.app.ui.apps.MiniApp.entries.associateBy { it.name }
        val lines = mapOf("Notes" to "1 note", "Tasks" to "4 to do", "Calendar" to "Next: Fri", "Wallet" to "See this month", "Prayer" to "Dhaka", "Streaks" to "Only you see it", "Games" to "Your move in 2 games", "Coins" to "You have 482", "Shop" to "Frames, names and themes", "Trip" to "Wakes you near your stop")
        val prayer = com.porch.app.ui.apps.DayLine("p", m.getValue("Prayer"), "Dhuhr", "11:57 AM · in 2 h 36 min")
        val full = listOf(prayer, com.porch.app.ui.apps.DayLine("b", m.getValue("Calendar"), "Nadia Rahman's birthday", "Today"),
            com.porch.app.ui.apps.DayLine("1", m.getValue("Tasks"), "Pay the electricity bill before the office closes", "Due yesterday", false, true),
            com.porch.app.ui.apps.DayLine("2", m.getValue("Tasks"), "Buy tea", "Today", true),
            com.porch.app.ui.apps.DayLine("3", m.getValue("Tasks"), "Call Ma", "8:00 PM", false), com.porch.app.ui.apps.DayLine("4", m.getValue("Tasks"), "Read", "Today", false))
        listOf(false, true).forEach { dark -> shot("apps", dark) {
            com.porch.app.ui.apps.AppsBody(at.toLocalDate(), full, { lines.getValue(it.name) }, setOf(m.getValue("Games")), {}, {}) } }
        shot("apps-empty", true) { com.porch.app.ui.apps.AppsBody(at.toLocalDate(), listOf(prayer), { lines.getValue(it.name) }, emptySet(), {}, {}) }
        shot("apps-new", true) { com.porch.app.ui.apps.AppsBody(at.toLocalDate(), full.take(1), { lines.getValue(it.name) }, emptySet(), {}, {}, look = com.porch.app.ui.apps.AppsLook(
            listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha").mapIndexed { i, n -> com.porch.app.ui.apps.PrayerSpot(n, "5:1$i", i == 1, i == 0) }, "Dhuhr in 1 h 49 min", noteCount = 2, open = 3, dueToday = 1, doneToday = 1, event = at.toLocalDate().plusDays(1) to com.porch.app.data.MiniEvent(id = "e", profileId = "1", title = "Never shown here", startsOn = "2026-12-28", startTime = "17:00")), onNew = {}) }
    }
}

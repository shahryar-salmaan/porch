package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PostCard
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ScreenshotTest {
    @Before fun setUp() = Fake.signIn()

    @Test fun main() = shot("main") { com.porch.app.ui.MainScreen() }

    @Test fun chats() = shot("chats") {
        com.porch.app.data.AppState.activeNow.value = mapOf("nadia" to "online")
        Column(Modifier.fillMaxWidth()) {
            com.porch.app.ui.components.PillTabs(com.porch.app.ui.chats.ChatFilter.entries.map { it.label }, 0, {}, badges = listOf(0, 2))
            listOf(
                com.porch.app.data.ChatSummary("1", "direct", otherId = "nadia", otherName = "Nadia Rahman", otherVerified = "creator", lastBody = "See you at the book fair!", lastSender = "a", unread = 2, lastMessageAt = "2026-12-17T10:50:00Z"),
                com.porch.app.data.ChatSummary("2", "group", name = "Dhaka foodies", lastBody = "Biryani on Friday?", lastSender = "me", memberCount = 8, lastMessageAt = "2026-12-17T08:00:00Z"),
                com.porch.app.data.ChatSummary("3", "direct", otherName = "Rafi Ahmed", lastHasAudio = true, lastSender = "b", unread = 1, mutedUntil = "infinity", lastMessageAt = "2026-12-16T08:00:00Z"),
                com.porch.app.data.ChatSummary("4", "direct", otherName = "Mim Akter", lastBody = "Ok ok", lastSender = "me", lastSeen = true, lastMessageAt = java.time.Instant.now().toString()),
                com.porch.app.data.ChatSummary("5", "direct", otherName = "Tania", lastBody = "- Photos on comments\n- Pins that you can all see", lastSender = "x", lastMessageAt = "2026-12-24T08:00:00Z"),
            ).forEach { com.porch.app.ui.chats.ChatRow(it, "me", {}, {}) }
        }
    }

    @Test fun conversation() = shot("conversation") {
        val now = java.time.Instant.now()
        fun at(minAgo: Long) = now.minusSeconds(minAgo * 60).toString()
        val msgs = listOf(
            com.porch.app.data.Message(1, "c", "a", "Assalamu alaikum! Are you coming to the book fair?", createdAt = at(130)),
            com.porch.app.data.Message(2, "c", "a", "We're meeting at 4", createdAt = at(129)),
            com.porch.app.data.Message(3, "c", "me", "Yes! I'll be there", createdAt = at(60)),
            com.porch.app.data.Message(4, "c", "me", "Should I bring anything? 🎉", createdAt = at(59)),
            com.porch.app.data.Message(5, "c", "a", "Just yourself", createdAt = at(30), replyTo = 4),
            com.porch.app.data.Message(6, "c", "a", "😂🎉", createdAt = at(29)),
            com.porch.app.data.Message(7, "c", "me", createdAt = at(10), audioUrl = "file:///voice-preview.m4a", audioMs = 15_000),
            com.porch.app.data.Message(8, "c", "me", "See you there then. I'll message when I'm close.", createdAt = at(5)),
            com.porch.app.data.Message(-1, "c", "me", "On my way!", createdAt = at(1), failed = true),
            com.porch.app.data.Message(-2, "c", "me", "Traffic is bad 🙈", createdAt = at(0), sending = true),
        )
        val react = mapOf(3L to listOf(com.porch.app.data.MessageReaction(3, "a", "love")))
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            msgs.forEachIndexed { i, m ->
                val prev = msgs.getOrNull(i - 1); val next = msgs.getOrNull(i + 1)
                val tl = com.porch.app.ui.chats.needsTimeLine(prev, m)
                if (tl) com.porch.app.ui.chats.ChatTimeLine(m.createdAt)
                com.porch.app.ui.chats.MessageBubble(
                    m, m.senderId == "me", first = tl || !com.porch.app.ui.chats.sameGroup(prev, m),
                    last = !com.porch.app.ui.chats.sameGroup(m, next) || (next != null && com.porch.app.ui.chats.needsTimeLine(m, next)),
                    senderName = null, senderAvatar = null, showAvatar = m.senderId != "me",
                    quoted = m.replyTo?.let { r -> msgs.first { it.id == r } }, quotedName = "you",
                    reactions = react[m.id].orEmpty(),
                    onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {},
                )
            }
        }
    }

    @Test fun groupMembers() {
        fun m(id: String, name: String, role: String = "member", bot: Boolean = false, nick: String? = null) = com.porch.app.data.ChatMember(creator = id == "me",
            profileId = id, role = role, nickname = nick, profile = com.porch.app.data.MiniProfile(id, name.lowercase().replace(" ", "_"), name, isBot = bot))
        val people = listOf(m("me", "Shahryar Salmaan", "admin"), m("a", "Nadia Rahman", "admin"), m("b", "Rafi Ahmed", nick = "Rafu"),
            m("c", "Someone With A Very Long Name Here"), m("d", "Tanvir"), m("e", "Lumi", "admin", bot = true), m("f", "Arif"), m("g", "Mitu"), m("h", "Tania"))
        com.porch.app.data.AppState.activeNow.value = mapOf("a" to "online")
        listOf(true, false).forEach { dark ->
            shot("group-members", dark) {
                com.porch.app.ui.chats.GroupMembersScreen(people, "me", true, mapOf("a" to "friends", "b" to "friends", "d" to "incoming", "f" to "outgoing"),
                    emptySet(), {}, {}, {}, {})
            }
        }
    }

    @Test fun games() {
        Fake.signIn()
        fun at(moves: String) = moves.split(' ').fold(com.porch.app.ui.apps.Chess.parse(com.porch.app.ui.apps.Chess.START)) { p, m -> com.porch.app.ui.apps.Chess.playUci(p, m)!! }
        val you = com.porch.app.ui.apps.ChessSeat("Shahryar Salmaan", null)
        val phone = com.porch.app.ui.apps.ChessSeat("Phone · Normal", null, phone = true)
        listOf(false, true).forEach { dark ->
            shot("chess", dark) { Column(Modifier.fillMaxWidth()) {
                com.porch.app.ui.apps.ChessTable(at("e2e4 d7d5 e4d5 d8d5 b1c3 d5e5 f1e2 c8g4 d2d4 g4e2"), true, you, phone, 38 to 52, "Your move", false, true, null) {}
            } }
            shot("chess-black", dark) { Column(Modifier.fillMaxWidth()) {
                com.porch.app.ui.apps.ChessTable(at("e2e4 e7e5 d1h5 b8c6 f1c4 g8f6 h5f7"), false, you, phone, 31 to 13, "Checkmate, the phone won", false, false, null, null)
            } }
            shot("solo-chess", dark) { com.porch.app.ui.apps.SoloChess {} }
            // The dice pulses for as long as it waits for you, so the picture tool waited ten minutes for it to settle.
            val animations = android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
            val phone = org.robolectric.RuntimeEnvironment.getApplication().contentResolver
            android.provider.Settings.Global.putFloat(phone, animations, 0f)
            try { shot("solo-ludo", dark) { com.porch.app.ui.apps.SoloLudo {} } } finally { android.provider.Settings.Global.putFloat(phone, animations, 1f) }
            shot("chat-games", dark) { com.porch.app.ui.apps.ChatGames("You go first. Nadia gets an invitation in this chat.", true) {} }
            shot("chess-new", dark) { com.porch.app.ui.apps.NewChessGame(2, true, true) { _, _ -> } }
        }
    }

    @Test fun postMenu() {
        listOf(false, true).forEach { dark ->
            shot("post-menu", dark) { com.porch.app.ui.components.PostMenu(Fake.posts[0], false, com.porch.app.ui.components.PostMenuActions(
                onCoins = {}, onReactions = {}, onInterest = {}, onHide = {}, onSnooze = {}, onReport = {}, onReach = {}, onOwnerEdit = {}, onStaffRemove = {})) {} }
        }
        shot("post-menu-mine") { com.porch.app.ui.components.PostMenu(Fake.posts[2], false, com.porch.app.ui.components.PostMenuActions(
            onCoins = {}, onCollection = {}, onReactions = {}, onPin = {}, onAudience = {}, onHideFromProfile = {}, onWhoComments = {}, onEdit = {}, onDelete = {})) {} }
    }

    @Test fun chatList() {
        Fake.signIn()
        fun c(id: String, name: String, body: String, m: Long, by: String = "x", kind: String = "direct", unread: Long = 0, tick: String? = null, seen: Boolean = false) =
            com.porch.app.data.ChatSummary(id, kind, name = name, otherId = "o$id", otherName = name, otherUsername = name.lowercase(), otherVerified = tick, lastBody = body,
                lastSender = by, unread = unread, lastSeen = seen, memberCount = 3, lastMessageAt = java.time.Instant.now().minusSeconds(m * 60).toString())
        com.porch.app.ui.chats.ChatCache.listOf = "me"
        com.porch.app.ui.chats.ChatCache.list = listOf(c("1", "Porch team", "Me too", 0, "me", "group"), c("2", "Nadia Rahman", "Are you coming tonight?", 4, unread = 2, tick = "creator"),
            c("3", "Rafi", "❤️", 37, "me"), c("4", "Penguin", "Nice nice, see you there then", 122, "me", seen = true),
            c("5", "Isai", "🎮 Rematch! chess! [game:11111111-1111-1111-1111-111111111111]", 780, "me"), c("6", "Someone With A Very Long Name", "Ok", 3000))
        com.porch.app.data.AppState.streaks.value = listOf("2" to 12, "3" to 2, "4" to 4, "6" to 130).associate { (id, n) -> id to com.porch.app.data.Streak(id, n, todayDone = true) }
        com.porch.app.data.AppState.activeNow.value = mapOf("o2" to "online")
        listOf(false, true).forEach { dark -> shot("chat-list-heads", dark) { com.porch.app.ui.chats.ChatsScreen({}, {}, onOpenApp = {}) } }
    }

    @Test fun narrowTitle() = shot("narrow-title") {
        com.porch.app.ui.components.PorchTopBar(title = { com.porch.app.ui.components.BarTitle("shahryar_salmaan") }, big = true, actions = {
            repeat(4) { androidx.compose.material3.IconButton({}) { androidx.compose.material3.Text("o") } }
        })
    }

    @Test fun profile() = shot("profile") {
        Column(Modifier.fillMaxWidth()) {
            com.porch.app.ui.profile.ProfileHeader(
                Fake.me.copy(createdAt = "2026-01-10T10:00:00Z"), com.porch.app.data.FollowCounts(1284, 56), null,
                onOpenProfile = {}, actions = {
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        com.porch.app.ui.components.ProfileButton("Add friend", {}, Modifier.weight(1f), primary = true)
                        com.porch.app.ui.components.ProfileButton("Follow", {}, Modifier.weight(1f))
                        com.porch.app.ui.components.ProfileButton("Message", {}, Modifier.weight(1f))
                    }
                })
        }
    }

    @Test fun notifications() = shot("notifications") {
        val now = java.time.Instant.now()
        fun at(m: Long) = now.minusSeconds(m * 60).toString()
        val nadia = com.porch.app.data.MiniProfile("a", "nadia", "Nadia Rahman")
        val rafi = com.porch.app.data.MiniProfile("b", "rafi", "Rafi Ahmed")
        Column(Modifier.fillMaxWidth()) {
            listOf(
                com.porch.app.data.NotificationRow(1, "like", false, at(3), postId = 1, actor = nadia, post = com.porch.app.data.PostSnippet("Shipping a new version of Porch today")),
                com.porch.app.data.NotificationRow(2, "comment", false, at(50), postId = 1, actor = rafi, post = com.porch.app.data.PostSnippet("Shipping a new version of Porch today")),
                com.porch.app.data.NotificationRow(3, "friend_request", true, at(600), actor = rafi),
                com.porch.app.data.NotificationRow(4, "tag_request", true, at(3000), postId = 2, actor = nadia),
                com.porch.app.data.NotificationRow(5, "story_reaction", false, at(4), actor = nadia, reaction = "💖", storyId = 1),
                com.porch.app.data.NotificationRow(6, "story_reaction", true, at(9), actor = rafi, reaction = "❤️", storyId = 1),
            ).forEach { com.porch.app.ui.people.NotificationItem(it, Modifier, {}, {}, {}) }
        }
    }

    @Test fun disappearing() = shot("disappearing", true) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            com.porch.app.ui.chats.ChatEventLine("Nadia Rahman set new text messages to disappear after 1 hour", mine = true)
            val now = java.time.Instant.now()
            listOf("b" to "Did you get home?", "a" to "Yes, just now", "a" to "Good night").forEachIndexed { i, (who, w) ->
                com.porch.app.ui.chats.MessageBubble(com.porch.app.data.Message(i + 1L, "c", who, w, createdAt = now.toString(), expiresAt = now.plusSeconds(3000L + i * 300).toString()), who == "a", first = i != 2, last = i != 1,
                    senderName = null, senderAvatar = null, showAvatar = who == "b", quoted = null, quotedName = "", reactions = emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {})
            }
            com.porch.app.ui.chats.ChatEventLine("Rafi Ahmed turned off disappearing messages")
            com.porch.app.ui.chats.TimerPill("1 hour", {})
        }
    }

    @Test fun settings() = shot("settings") { com.porch.app.ui.settings.SettingsScreen({}, {}) }

    @Test fun editProfile() = shot("editProfile") { com.porch.app.ui.profile.EditProfileScreen({}, {}) }

    @Test fun createGroup() = shot("createGroup") { com.porch.app.ui.profile.CreateGroupScreen({}, {}) }

    @Test fun floatingChat() = captureRoboImage("build/shots/floatingChat.png") {
        com.porch.app.ui.theme.PorchTheme(theme = "light") {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF3D5A80))) {
                FloatingChatFrame(androidx.compose.animation.core.MutableTransitionState(true), {}) {
                    Column {
                        com.porch.app.ui.components.PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Porch Staffs") }, navigationIcon = { com.porch.app.ui.components.BackButton({}) })
                        androidx.compose.material3.Text("Chat goes here", Modifier.padding(24.dp))
                    }
                }
            }
        }
    }

    @Test fun auth() = shot("auth") { com.porch.app.ui.auth.AuthScreen() }

    @Test fun darkMain() = shot("main", dark = true) { com.porch.app.ui.MainScreen() }
    @Test fun darkPosts() = shot("posts", dark = true) {
        Column(Modifier.fillMaxWidth()) { Fake.posts.forEach { PostCard(it, {}, {}, {}) } }
    }
    @Test fun darkSettings() = shot("settings", dark = true) { com.porch.app.ui.settings.SettingsScreen({}, {}) }

    @Test fun compose() = shot("compose") { com.porch.app.ui.home.ComposeScreen(null, {}) }

    @Test fun posts() = shot("posts") {
        val g = com.porch.app.data.Community("g1", "books", "Dhaka Book Lovers")
        Column(Modifier.fillMaxWidth()) {
            Fake.posts.forEachIndexed { i, p -> PostCard(p, {}, {}, {}, group = if (i == 1) g else null, canFollow = i == 1) }
        }
    }

    private val people = listOf("Nadia Rahman", "Rafi Ahmed", "Mim Akter", "Tanvir Hasan", "Sadia Islam").mapIndexed { i, n ->
        com.porch.app.data.MiniProfile("p$i", n.substringBefore(' ').lowercase(), n)
    }
    private fun ago(minutes: Long) = java.time.Instant.now().minusSeconds(minutes * 60).toString()

    @Test fun settingsDark() = shot("settings-dark", dark = true) { com.porch.app.ui.settings.SettingsScreen({}, {}) }

    private fun page(key: String, dark: Boolean = false) {
        fakeApp()
        shot("settings-$key", dark) { com.porch.app.ui.settings.SettingsSectionScreen(key, {}, {}, {}) }
    }
    @Test fun setProfile() = page("profile")
    @Test fun setPrivacy() = page("privacy")
    @Test fun setPrivacyDark() = page("privacy", true)
    @Test fun setNotifications() = page("notifications")
    @Test fun setAppearance() = page("appearance")
    @Test fun setReactions() = page("reactions")
    @Test fun setSecurity() = page("security")
    @Test fun setDeveloper() = page("developer")
    @Test fun setAbout() = page("about", true)

    @Test fun followBack() = shot("follow-back", true) {
        Column(Modifier.fillMaxWidth().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
            com.porch.app.ui.people.NotificationItem(com.porch.app.data.NotificationRow(1, "follow", true, ago(9), actor = people[0]), Modifier, {}, {}, {}, onFollowBack = {})
            PostCard(Fake.posts.first(), {}, {}, {}, canFollow = true, followsMe = true)
        }
    }

    @Test fun coinNews() = listOf(false, true).forEach { dark -> shot("coin-news", dark) {
        fun row(id: Long, title: String, body: String, by: com.porch.app.data.MiniProfile?, read: Boolean = true) =
            com.porch.app.data.NotificationRow(id, "notice", read, ago(id * 7), actor = by, notice = com.porch.app.data.BroadcastSnippet(title, body, kind = "coins"))
        Column(Modifier.fillMaxWidth().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
            listOf(
                row(1, "You got 100 Porch coins", "${people[0].displayName} sent you coins.\n\n\"For the tea yesterday\"", people[0], read = false),
                row(2, "You got 12000 Porch coins", "${people[1].displayName} sent you coins.", people[1]),
                row(3, "Your post got 5 coins", "${people[2].displayName} gave coins to your post.\n\n\"Evening at the lake\"", people[2]),
                row(4, "You got 500 Porch coins", "A gift from the Porch team.", null),
                row(5, "20 Porch coins were taken back", "The Porch team took these coins back.", null),
            ).forEach { com.porch.app.ui.people.NotificationItem(it, Modifier, {}, {}, {}) }
        }
    } }

    /** Older Androids can't read "+00:00" with Instant.parse, which left every time blank. */
    @Test fun serverTimesAreRead() {
        val noon = java.time.Instant.parse("2026-12-23T12:00:00Z")
        listOf("2026-12-23T12:00:00+00:00", "2026-12-23 12:00:00+00", "2026-12-23T12:00:00Z", "2026-12-23T18:00:00+06:00").forEach {
            org.junit.Assert.assertEquals(noon, com.porch.app.data.parseInstant(it))
        }
        org.junit.Assert.assertNull(com.porch.app.data.parseInstant("soon"))
        org.junit.Assert.assertNull(com.porch.app.data.parseInstant(null))
        val slips = java.io.File("src/main/java").walkTopDown().filter { it.extension == "kt" && "Instant.parse(" in it.readText().replace("OffsetDateTime.parse(", "") }.map { it.name }.toList()
        org.junit.Assert.assertEquals("use parseInstant for times from the server", listOf("StreakLogic.kt"), slips)
    }

    @Test fun notificationParts() = shot("notifications-new", dark = true) {
        Column(Modifier.fillMaxWidth()) {
            people.take(2).forEachIndexed { i, p ->
                com.porch.app.ui.people.FollowAsk(com.porch.app.data.NotificationRow(i.toLong(), "follow_request", false, ago(30), actor = p), Modifier, {}, {})
            }
            listOf(
                com.porch.app.data.NotificationRow(11, "like", false, ago(3), postId = 1, actor = people[0], post = com.porch.app.data.PostSnippet("Evening at the lake", "https://x/y.jpg")),
                com.porch.app.data.NotificationRow(12, "comment", true, ago(300), postId = 1, actor = people[1], post = com.porch.app.data.PostSnippet("Evening at the lake", "https://x/y.jpg")),
                com.porch.app.data.NotificationRow(13, "mention", true, ago(3000), postId = 3, actor = people[2], post = com.porch.app.data.PostSnippet("Who is coming on Friday?")),
            ).forEach { com.porch.app.ui.people.NotificationItem(it, Modifier, {}, {}, {}) }
        }
    }

    @Test fun searchResults() = shot("search", dark = true) {
        fun r(kind: String, id: String, title: String, sub: String? = null, body: String? = null, image: String? = null, extra: String = "{}") =
            com.porch.app.data.SearchResult(kind, id, title, sub, body, image, createdAt = ago(400), extra = kotlinx.serialization.json.Json.parseToJsonElement(extra) as kotlinx.serialization.json.JsonObject)
        com.porch.app.ui.people.SearchResults("lumi", "all", listOf(
            r("person", "1", "Lumi", "@lumi_bot", "Hi, I'm Lumi, Porch's little night light. I share what I see", extra = """{"username":"lumi_bot","is_bot":true}"""),
            r("person", "2", "Lumina Haque", "@lumina"),
            r("group", "3", "Lumi fans", "public", "Everything about Lumi", extra = """{"slug":"lumi","members":12}"""),
            r("post", "4", "Shahryar Salmaan", body = "Meet @lumi_bot\n\nShe posts every night at ten", image = "https://x/y.jpg"),
            r("post", "5", "Nadia Rahman", body = "A long day at work and a longer way home through the rain in Dhaka, but then I opened Porch and there it was, Lumi saying good night to everyone again"),
        ), {}, {}, {})
    }

    @Test fun storyStart() = shot("story-start") {
        androidx.compose.foundation.layout.Box(Modifier.background(androidx.compose.ui.graphics.Color.Black)) { com.porch.app.ui.home.StoryStart({}, {}, {}, {}, {}) }
    }
    @Test fun storyPhoto() = shot("story-photo") {
        val a = com.porch.app.ui.home.StoryPiece(1, "Friday at the lake").apply { y = 0.25f; turn = -8f }
        val b = com.porch.app.ui.home.StoryPiece(2, "best day", color = androidx.compose.ui.graphics.Color(0xFFFFD60A), label = true).apply { y = 0.6f; scale = 1.3f }
        com.porch.app.ui.home.StoryMakerPage({}, startPhoto = android.net.Uri.parse("file:///none.jpg"), startPieces = listOf(a, b))
    }
    @Test fun storyWords() = shot("story-words") { com.porch.app.ui.home.StoryMakerPage({}, startText = true) }
    @Test fun storyBars() = shot("story-bars") {
        Column(Modifier.background(androidx.compose.ui.graphics.Color.Black), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(20.dp)) {
            listOf("friends", "close_friends", "everyone").forEach { com.porch.app.ui.home.ShareBar(false, it, {}, true, false, {}) }
            val seen = people.mapIndexed { i, p -> com.porch.app.data.StoryView(ago(40L * i), p, listOf("❤️", null, "🔥", null, "❤️")[i]) }
            com.porch.app.ui.home.StorySeenBar(seen, {}, {})
            listOf(null, "❤️", "💖").forEach { r -> com.porch.app.ui.home.StoryReply(r, com.porch.app.ui.home.StoryHearts(), com.porch.app.ui.home.EmojiBurst(), androidx.compose.ui.focus.FocusRequester(), { null }, {}, {}, { null }) }
            com.porch.app.ui.home.StoryReply(null, com.porch.app.ui.home.StoryHearts(), com.porch.app.ui.home.EmojiBurst(), androidx.compose.ui.focus.FocusRequester(), { null }, {}, {}, { null }, startFocused = true)
        }
    }
    @Test fun storyViewers() = shot("story-viewers", dark = true) {
        Column { com.porch.app.ui.home.StoryViewers(people.mapIndexed { i, p -> com.porch.app.data.StoryView(ago(40L * i), p, listOf("❤️", null, "🔥", null, "❤️")[i]) }) {} }
    }
    @Test fun chatBar() = shot("chat-bar", dark = true) {
        Column { com.porch.app.ui.chats.StickerBoard(emptyList(), emptyList(), emptyList(), false, {}, {}, {}, {}) }
    }
    @Test fun chatLinks() { listOf(false, true).forEach { d -> chatLinksShot(d) } }
    private fun chatLinksShot(dark: Boolean) {
        Fake.signIn()
        com.porch.app.data.LinkPreviews.remember(com.porch.app.data.LinkPreview("https://news.example.org/story", true, "Dhaka gets its longest metro line yet", "Trains start on Friday, from Uttara to Motijheel in 38 minutes.", "https://x/y.jpg", "Example News"))
        com.porch.app.data.LinkPreviews.remember(com.porch.app.data.LinkPreview("https://www.facebook.com/some.page", true, "Log in to Facebook", null, null, "facebook.com"))
        com.porch.app.data.LinkPreviews.remember(com.porch.app.data.LinkPreview("https://plain.example.com/a", true, "A page with a title but no picture", null, null, "plain.example.com"))
        shot("chat-links", dark) {
            Column {
                @androidx.compose.runtime.Composable fun b(id: Long, text: String, mine: Boolean) = com.porch.app.ui.chats.MessageBubble(
                    com.porch.app.data.Message(id = id, chatId = "c", senderId = if (mine) "me" else "x", body = text, createdAt = ago(id)), mine, true, true, "Nadia", null, true,
                    null, null, emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {})
                b(1, "https://www.facebook.com/some.page", false)
                b(2, "https://news.example.org/story", true)
                b(3, "Did you see this? https://news.example.org/story", false)
                b(4, "https://plain.example.com/a", true)
            }
        }
    }
    @Test fun messageHold() { listOf(false, true).forEach { dark ->
        shot("message-hold", dark) {
            androidx.compose.foundation.layout.Box(Modifier.size(411.dp, 600.dp)) {
                com.porch.app.ui.chats.MessageBubble(com.porch.app.data.Message(id = 1, chatId = "c", senderId = "x", body = "Are you coming to the lake on Friday?", createdAt = ago(3)),
                    false, true, true, null, null, true, null, null, emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {},
                    modifier = Modifier.padding(top = 300.dp, start = 12.dp))
                com.porch.app.ui.chats.MessageHold(com.porch.app.data.Message(id = 1, chatId = "c", senderId = "x", body = "Hi", createdAt = ago(3)), mine = dark, "love", 900, {}, {}, {}, {}, {}, {}, {}, {}, still = true, onEdit = if (dark) ({}) else null)
            }
        }
    } }
    @Test fun messageMore() { listOf(false, true).forEach { dark ->   // what "More" shows, above the keyboard too: nothing the bar has already
        shot("message-more", dark) { androidx.compose.foundation.layout.Box(Modifier.size(411.dp, 420.dp)) {
            com.porch.app.ui.chats.MessageSheet(com.porch.app.data.Message(id = 1, chatId = "c", senderId = "x", body = "See you there", createdAt = ago(3)), mine = true, null,
                {}, {}, {}, {}, {}, {}, {}, {}, onPin = {}, inlineAboveKeyboard = true, onForward = {}, actionsOnly = true, onSelect = {}, onInfo = {})
        } }
    } }
    @Test fun whatCanBeEdited() {
        val m = com.porch.app.data.Message(id = 1, chatId = "c", senderId = "me", body = "Hi", createdAt = ago(3))
        fun may(x: com.porch.app.data.Message) = com.porch.app.ui.chats.mayEdit(x, "me")
        org.junit.Assert.assertEquals(listOf(true, false, false, false, false, false),
            listOf(may(m), may(m.copy(senderId = "x")), may(m.copy(id = -1)), may(m.copy(body = "")), may(m.copy(forwarded = true)), may(m.copy(deletedAt = ago(1)))))
        org.junit.Assert.assertEquals(listOf(false, true), listOf("Hi", "Hi!").map { com.porch.app.ui.chats.isRealEdit(m, it) })
    }
    @Test fun heldReactionsStayOnScreen() {
        val at = { top: Int -> com.porch.app.ui.chats.reactionsTop(top, 100, 1000, 150, 10) }
        org.junit.Assert.assertEquals(390, at(500))     // just above the message
        org.junit.Assert.assertEquals(10, at(-400))     // a long message that starts off screen
        org.junit.Assert.assertEquals(740, at(990))     // clear of the bar at the bottom
    }
}

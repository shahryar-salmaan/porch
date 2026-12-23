package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.layout.padding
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
                    reactions = react[m.id].orEmpty(), footer = if (i == msgs.lastIndex) "Seen" else null,
                    onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {},
                )
            }
        }
    }

    @Test fun groupMembers() {
        fun m(id: String, name: String, role: String = "member", bot: Boolean = false, nick: String? = null) = com.porch.app.data.ChatMember(
            profileId = id, role = role, nickname = nick, profile = com.porch.app.data.MiniProfile(id, name.lowercase().replace(" ", "_"), name, isBot = bot))
        val people = listOf(m("me", "Shahryar Salmaan", "admin"), m("a", "Nadia Rahman", "admin"), m("b", "Rafi Ahmed", nick = "Rafu"),
            m("c", "Someone With A Very Long Name Here"), m("d", "Tanvir"), m("e", "Lumi", bot = true), m("f", "Arif"))
        com.porch.app.data.AppState.activeNow.value = mapOf("a" to "online")
        listOf(true, false).forEach { dark ->
            shot("group-members", dark) {
                com.porch.app.ui.chats.GroupMembersScreen(people, "me", true, mapOf("a" to "friends", "b" to "friends", "d" to "incoming", "f" to "outgoing"),
                    emptySet(), {}, {}, {}, {}, {}, {})
            }
        }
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
            ).forEach { com.porch.app.ui.people.NotificationItem(it, Modifier, {}, {}, {}) }
        }
    }

    @Test fun settings() = shot("settings") { com.porch.app.ui.settings.SettingsScreen({}, {}) }

    @Test fun editProfile() = shot("editProfile") { com.porch.app.ui.profile.EditProfileScreen({}) }

    @Test fun createGroup() = shot("createGroup") { com.porch.app.ui.profile.CreateGroupScreen({}, {}) }

    @Test fun floatingChat() = captureRoboImage("build/shots/floatingChat.png") {
        com.porch.app.ui.theme.PorchTheme(theme = "light") {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF3D5A80))) {
                FloatingChatFrame(androidx.compose.animation.core.MutableTransitionState(true), {}) {
                    androidx.compose.material3.Text("Chat goes here", Modifier.padding(24.dp))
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
}

package com.porch.app.ui

import kotlinx.serialization.Serializable

// Every screen of the app. The ones with a "porch://" address can be opened
// from notifications and links (porch://u/name, porch://p/12, porch://c/<chat>, porch://g/<group>).

@Serializable data object HomeRoute
@Serializable data object SearchRoute
@Serializable data object FriendsRoute
@Serializable data object ChatsRoute
@Serializable data object MeRoute
@Serializable data object AppsRoute
@Serializable data class MiniAppRoute(val app: String)
@Serializable data class NoteRoute(val id: String? = null)
/** A game with a friend (id), or against the phone ("solo:tictactoe" / "solo:four"). */
@Serializable data class GameRoute(val id: String)

@Serializable data class ProfileRoute(val username: String)
@Serializable data class PostRoute(val id: Long)
@Serializable data class ChatRoute(val chatId: String)
@Serializable data class GroupRoute(val slug: String)
@Serializable data class TagRoute(val tag: String)
@Serializable data class ComposeRoute(val communityId: String? = null, val quoteOf: Long? = null, val photos: Boolean = false)
@Serializable data object NewChatRoute
@Serializable data object NotificationsRoute
@Serializable data object SavedPostsRoute
/** [about]: opens at the About part. */
@Serializable data class EditProfileRoute(val about: Boolean = false)
@Serializable data object ProfilePreviewRoute
@Serializable data object GroupsRoute
@Serializable data object CreateGroupRoute
@Serializable data object SettingsRoute
@Serializable data class SettingsSectionRoute(val section: String)

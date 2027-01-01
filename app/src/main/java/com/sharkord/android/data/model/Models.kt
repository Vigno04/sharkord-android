package com.sharkord.android.data.model

import androidx.annotation.StringRes
import com.google.gson.annotations.SerializedName
import com.sharkord.android.R

// HTTP Login

// POST /login request body
data class LoginRequest(
    val identity: String,
    val password: String
)

// POST /login response
// server returns { success: true, token } on success,
// or { errors: { field: message } } / { error: message } on failure
data class LoginResponse(
    val success: Boolean = false,
    val token: String? = null,
    val recoveryCode: String? = null,
    val error: String? = null,
    val errors: Map<String, String>? = null
)

// POST /reset-password request body
data class ResetPasswordRequest(
    val identity: String,
    val code: String,
    val password: String
)

// GET /info

data class ServerLogo(
    val id: Int,
    val name: String,
    @SerializedName("originalName", alternate = ["original_name"]) val originalName: String? = null,
    @SerializedName("mimeType", alternate = ["mime_type"]) val mimeType: String? = null
)

// GET /info response, matching TServerInfo in shared/types.ts
data class ServerInfoResponse(
    val serverId: String,
    val version: String,
    val name: String,
    val description: String? = null,
    val logo: ServerLogo? = null,
    val allowNewUsers: Boolean = true
)

// file (shared)

// file metadata, matching TFile in shared/tables.ts
// used for avatars, banners, message attachments, emojis, and server logo
// note: the upload response (TTempFile) does NOT include a `name` field,
// only `originalName`. Therefore `name` is nullable here. Use
// `displayName` for UI to get a safe non-null display string
data class FileInfo(
    val id: String,
    val name: String? = null,
    @SerializedName("originalName", alternate = ["original_name"]) val originalName: String? = null,
    @SerializedName("mimeType", alternate = ["mime_type"]) val mimeType: String? = null,
    val size: Int? = null,
    @SerializedName("_accessToken") val accessToken: String? = null,
    @SerializedName("_accessTokenExpiresAt") val accessTokenExpiresAt: Long? = null,
    val localUri: String? = null
) {
    // safe display name: prefer originalName, fall back to name, then id
    val displayName: String get() = originalName ?: name ?: id

    val isImage: Boolean
        get() {
            val ext = originalName?.substringAfterLast('.', "")?.lowercase() ?: ""
            val mime = mimeType?.lowercase() ?: ""
            return mime.startsWith("image/") || ext in listOf("png", "jpg", "jpeg", "webp", "gif")
        }

    val isVideo: Boolean
        get() {
            val ext = originalName?.substringAfterLast('.', "")?.lowercase() ?: ""
            val mime = mimeType?.lowercase() ?: ""
            return mime.startsWith("video/") || ext in listOf("mp4", "mkv", "mov", "webm", "avi")
        }
}

// categories

data class Category(
    val id: Int,
    val name: String,
    val position: Int
)

// server invite
data class Invite(
    val id: Int,
    val code: String,
    val maxUses: Int?,
    val uses: Int,
    val expiresAt: Long?,
    val createdAt: Long,
    val creatorId: Int,
    val roleId: Int?
)

// channels

// channel model matching the server's TChannel schema
data class Channel(
    val id: Int,
    val name: String,
    val isDm: Boolean = false,
    val type: String = "TEXT",
    val categoryId: Int? = null,
    val position: Int? = null,
    val description: String? = null,
    val private: Boolean = false,
    val createdAt: Long? = null
) {
    val isVoice: Boolean
        get() = type == ChannelType.VOICE.value && !isDm

    val isText: Boolean
        get() = type == ChannelType.TEXT.value || isDm
}

// roles

// role model matching TJoinedRole in shared/tables.ts
data class Role(
    val id: Int,
    val name: String,
    val color: String = "#99AAB5",
    val position: Int = 0,
    val permissions: List<String> = emptyList()
)

// users

// public user model matching TJoinedPublicUser in shared/tables.ts
// the server returns these in the joinServer response
data class User(
    val id: Int,
    val name: String,
    val bio: String? = null,
    @SerializedName("profileColor", alternate = ["profile_color", "bannerColor", "banner_color"])
    val profileColor: String? = null,
    val banned: Boolean = false,
    val avatar: FileInfo? = null,
    val avatarId: Int? = null,
    val banner: FileInfo? = null,
    val bannerId: Int? = null,
    val status: String? = null,
    val identity: String? = null,
    val roles: List<Role>? = null,
    val roleIds: List<Int>? = null,
    val createdAt: Long? = null
) {
    val bannerColor: String?
        get() = profileColor
    val userStatus: UserStatus
        get() = UserStatus.fromValue(status ?: "offline")

    val isDeleted: Boolean
        get() = name == "__delete_user_" || name == "__deleted_user_"
}

// emojis

// custom emoji, matching TJoinedEmoji in shared/tables.ts
data class Emoji(
    val id: Int,
    val name: String,
    val file: FileInfo? = null
)

// messages

// message file attachment
data class MessageFile(
    val id: String,
    val name: String,
    @SerializedName("originalName", alternate = ["original_name"]) val originalName: String? = null,
    @SerializedName("mimeType", alternate = ["mime_type"]) val mimeType: String? = null,
    val size: Int? = null,
    val localUri: String? = null
)

// message reaction, matching TJoinedMessageReaction
data class MessageReaction(
    val id: Int,
    val messageId: Int,
    val userId: Int,
    val emojiId: Int? = null,
    val emoji: String? = null,
    val file: FileInfo? = null
)

// reply preview for inline replies
data class MessageReplyPreview(
    val id: Int,
    val content: String?,
    val userId: Int,
    val pluginId: String? = null
)

// metadata for links and open graph previews
data class MessageMetadata(
    val kind: String?,
    val url: String,
    val title: String? = null,
    val description: String? = null,
    val mediaType: String? = null,
    val siteName: String? = null,
    val images: List<String>? = null,
    val videos: List<String>? = null,
    val favicons: List<String>? = null
)

// full message model matching TJoinedMessage in shared/tables.ts
data class Message(
    val id: Int,
    val content: String,
    val channelId: Int,
    val userId: Int,
    val createdAt: Long,
    val editedAt: Long? = null,
    val editable: Boolean = true,
    val parentMessageId: Int? = null,
    val replyToMessageId: Int? = null,
    val pinned: Boolean = false,
    val pluginId: String? = null,
    val files: List<FileInfo> = emptyList(),
    val reactions: List<MessageReaction> = emptyList(),
    val replyCount: Int = 0,
    val replyTo: MessageReplyPreview? = null,
    val metadata: List<MessageMetadata>? = null
)

// messages cursor for pagination (matching TMessagesCursor in shared/types.ts)
@com.google.gson.annotations.JsonAdapter(MessagesCursorAdapter::class)
data class MessagesCursor(
    val createdAt: Long,
    val id: Int? = null
)

class MessagesCursorAdapter :
    com.google.gson.JsonDeserializer<MessagesCursor>,
    com.google.gson.JsonSerializer<MessagesCursor> {
    override fun deserialize(
        json: com.google.gson.JsonElement?,
        typeOfT: java.lang.reflect.Type?,
        context: com.google.gson.JsonDeserializationContext?
    ): MessagesCursor? {
        if (json == null || json.isJsonNull) return null
        return when {
            json.isJsonObject -> {
                val obj = json.asJsonObject
                val createdAt = obj.get("createdAt")?.asLong ?: 0L
                val id = if (obj.has("id") && !obj.get("id").isJsonNull) obj.get("id").asInt else null
                MessagesCursor(createdAt, id)
            }
            json.isJsonPrimitive && json.asJsonPrimitive.isNumber -> {
                MessagesCursor(json.asLong, null)
            }
            else -> null
        }
    }

    override fun serialize(
        src: MessagesCursor?,
        typeOfSrc: java.lang.reflect.Type?,
        context: com.google.gson.JsonSerializationContext?
    ): com.google.gson.JsonElement {
        if (src == null) return com.google.gson.JsonNull.INSTANCE
        return if (src.id != null) {
            com.google.gson.JsonObject().apply {
                addProperty("createdAt", src.createdAt)
                addProperty("id", src.id)
            }
        } else {
            com.google.gson.JsonPrimitive(src.createdAt)
        }
    }
}

// paginated messages response from messages.get tRPC query
data class MessagesPage(
    val messages: List<Message>,
    val nextCursor: MessagesCursor? = null,
    val hasNewer: Boolean = false
)

// public Settings

// public server settings, matching TPublicServerSettings in shared/types.ts
data class PublicSettings(
    val name: String? = null,
    val description: String? = null,
    val serverId: String? = null,
    val storageUploadEnabled: Boolean = true,
    val directMessagesEnabled: Boolean = true,
    val storageQuota: Long? = null,
    val storageUploadMaxFileSize: Long? = null,
    val storageMaxFilesPerMessage: Int = 10,
    val enableSearch: Boolean = true,
    val showWelcomeDialog: Boolean = false
)

data class DiskMetrics(
    val totalSpace: Long,
    val usedSpace: Long,
    val freeSpace: Long,
    val sharkordUsedSpace: Long
)

// full admin settings, matching the result of others.getSettings
data class AdminSettings(
    val name: String,
    val description: String? = null,
    val password: String? = null,
    val onlyAskForPasswordOnFirstJoin: Boolean = false,
    val allowNewUsers: Boolean = false,
    val allowRecoveryCodes: Boolean = true,
    val directMessagesEnabled: Boolean = true,
    val enablePlugins: Boolean = false,
    val webRtcSimulcastEnabled: Boolean = false,
    val enableSearch: Boolean = true,
    val showWelcomeDialog: Boolean = true,
    val storageUploadEnabled: Boolean = true,
    val storageQuota: Long? = null,
    val storageUploadMaxFileSize: Long? = null,
    val storageMaxFilesPerMessage: Int = 10,
    val storageFileSharingInDirectMessages: Boolean = true,
    val storageSpaceQuotaByUser: Long? = null,
    val storageOverflowAction: String? = null,
    val storageSignedUrlsEnabled: Boolean = false,
    val storageSignedUrlsTtlSeconds: Int = 3600,
    val storageImageOptimizationEnabled: Boolean = false,
    val storageImageOptimizationQuality: Int = 80,
    val storageMaxAvatarSize: Long? = null,
    val storageMaxBannerSize: Long? = null,
    val logo: FileInfo? = null
)

// plugins

data class PluginInfo(
    val id: String,
    val name: String,
    val description: String,
    val author: String,
    val version: String,
    val enabled: Boolean = false,
    val loadError: String? = null,
    val homepage: String? = null,
    val logo: String? = null
)

data class MarketplacePlugin(
    val id: String,
    val name: String,
    val description: String,
    val author: String,
    val logo: String,
    val homepage: String? = null,
    val tags: List<String>? = null,
    val categories: List<String>? = null,
    val verified: Boolean = false,
    val screenshots: List<String>? = null
)

data class MarketplaceVersion(
    val version: String,
    val downloadUrl: String,
    val checksum: String,
    val sdkVersion: Any? = null,
    val size: Long,
    val timestamp: Long
)

data class MarketplaceEntry(
    val plugin: MarketplacePlugin,
    val versions: List<MarketplaceVersion>
)

data class PluginLogEntry(
    val pluginId: String,
    val message: String,
    val timestamp: Long,
    val type: String
)

data class PluginCommandArg(
    val name: String,
    val description: String?,
    val type: String,
    val required: Boolean = false,
    val sensitive: Boolean = false
)

data class PluginCommandInfo(
    val pluginId: String,
    val name: String,
    val description: String?,
    val args: List<PluginCommandArg>?
)

data class PluginSettingDefinition(
    val key: String,
    val name: String,
    val description: String?,
    val type: String,
    val defaultValue: Any?
)

data class PluginSettingsResponse(
    val definitions: List<PluginSettingDefinition>,
    val values: Map<String, Any?>
)

// updates

data class UpdateInfo(
    val hasUpdate: Boolean,
    val latestVersion: String?,
    val currentVersion: String?,
    val canUpdate: Boolean
)
// mod View

data class Login(
    val id: Int,
    val userId: Int,
    val ip: String?,
    val userAgent: String?,
    val success: Boolean,
    val country: String? = null,
    val city: String? = null,
    val createdAt: Long
)

data class StorageData(
    val userId: Int,
    val fileCount: Int,
    val usedStorage: Long,
    val quota: Long
)

data class ModViewData(
    val user: User,
    val logins: List<Login>,
    val files: List<FileInfo>,
    val messages: List<Message>,
    val storage: StorageData
)
// voice Map

data class ServerChannelVoiceState(
    val users: Map<String, VoiceUserState> = emptyMap()
)

// represents users currently in voice channels
// voiceMap is channelId -> ServerChannelVoiceState
typealias VoiceMap = Map<String, ServerChannelVoiceState>

// read States

// unread count per channel
// readStates is channelId -> unreadCount
typealias ReadStateMap = Map<String, Int>

// channel Permissions

// per-channel permission info for the current user
data class ChannelPermissionInfo(
    val channelId: Int,
    val permissions: Map<String, Boolean>
)

// channelPermissions is channelId -> ChannelPermissionInfo
typealias ChannelPermissionsMap = Map<String, ChannelPermissionInfo>

// tRPC joinServer response

// full joinServer response matching the server's others.joinServer return type
// see: apps/server/src/routers/others/join.ts
data class JoinServerData(
    val ownUserId: Int,
    val serverName: String,
    val serverId: String? = null,
    val channels: List<Channel> = emptyList(),
    val users: List<User> = emptyList(),
    val categories: List<Category>? = null,
    val roles: List<Role>? = null,
    val emojis: List<Emoji>? = null,
    val publicSettings: PublicSettings? = null,
    val voiceMap: VoiceMap? = null,
    val readStates: Map<String, Int>? = null,
    val channelPermissions: Map<String, Any>? = null,
    val showWelcomeDialog: Boolean = false
)

// handshake response

// response from others.handshake tRPC query
data class HandshakeResponse(
    val handshakeHash: String,
    val hasPassword: Boolean = false
)

// search Results

// common interface for unified search results list
sealed interface UnifiedSearchResult {
    val key: String
    val createdAt: Long
}

data class SearchResultMessage(
    val id: Int,
    val content: String,
    val channelId: Int,
    val userId: Int,
    val createdAt: Long,
    val editedAt: Long? = null,
    val plainContent: String,
    val channelName: String,
    val channelIsDm: Boolean,
    val files: List<FileInfo> = emptyList()
)

data class SearchResultFileItem(
    val id: String,
    val name: String,
    @SerializedName("originalName", alternate = ["original_name"]) val originalName: String? = null,
    val size: Int? = null,
    @SerializedName("mimeType", alternate = ["mime_type"]) val mimeType: String? = null,
    @SerializedName("_accessToken") val accessToken: String? = null,
    @SerializedName("_accessTokenExpiresAt") val accessTokenExpiresAt: Long? = null
)

data class SearchResultFile(
    val file: SearchResultFileItem,
    val messageId: Int,
    val channelId: Int,
    val messageContent: String? = null,
    val messageCreatedAt: Long,
    val channelName: String,
    val channelIsDm: Boolean
)

data class UnifiedMessageResult(
    override val key: String,
    override val createdAt: Long,
    val item: SearchResultMessage
) : UnifiedSearchResult

data class UnifiedFileResult(
    override val key: String,
    override val createdAt: Long,
    val item: SearchResultFile
) : UnifiedSearchResult

data class SearchResults(
    val messages: List<SearchResultMessage> = emptyList(),
    val files: List<SearchResultFile> = emptyList()
)

// channel Permissions

enum class ChannelPermission(
    val value: String,
    @StringRes val nameId: Int,
    @StringRes val descriptionId: Int
) {
    VIEW_CHANNEL(
        value = "VIEW_CHANNEL",
        nameId = R.string.permissions_channel_VIEW_CHANNEL,
        descriptionId = R.string.permissions_channelDescriptions_VIEW_CHANNEL
    ),
    SEND_MESSAGES(
        value = "SEND_MESSAGES",
        nameId = R.string.permissions_channel_SEND_MESSAGES,
        descriptionId = R.string.permissions_channelDescriptions_SEND_MESSAGES
    ),
    JOIN(
        value = "JOIN",
        nameId = R.string.permissions_channel_JOIN,
        descriptionId = R.string.permissions_channelDescriptions_JOIN
    ),
    SPEAK(
        value = "SPEAK",
        nameId = R.string.permissions_channel_SPEAK,
        descriptionId = R.string.permissions_channelDescriptions_SPEAK
    ),
    SHARE_SCREEN(
        value = "SHARE_SCREEN",
        nameId = R.string.permissions_channel_SHARE_SCREEN,
        descriptionId = R.string.permissions_channelDescriptions_SHARE_SCREEN
    ),
    WEBCAM(
        value = "WEBCAM",
        nameId = R.string.permissions_channel_WEBCAM,
        descriptionId = R.string.permissions_channelDescriptions_WEBCAM
    )
}

data class ChannelRolePermission(
    val channelId: Int,
    val roleId: Int,
    val permission: String,
    val allow: Boolean
)

data class ChannelUserPermission(
    val channelId: Int,
    val userId: Int,
    val permission: String,
    val allow: Boolean
)

data class ChannelPermissionsResponse(
    val rolePermissions: List<ChannelRolePermission> = emptyList(),
    val userPermissions: List<ChannelUserPermission> = emptyList()
)

package at.rueckgr.rocketchat.archive.bot

import at.rueckgr.rocketchat.aliasservice.AliasService
import at.rueckgr.rocketchat.archive.Message
import at.rueckgr.rocketchat.archive.Mongo
import at.rueckgr.rocketchat.archive.RocketchatDatabase
import at.rueckgr.rocketchat.archive.UserDetails
import at.rueckgr.rocketchat.archive.VersionHelper
import at.rueckgr.rocketchat.archive.bot.generated.apis.BotApiDelegate
import at.rueckgr.rocketchat.archive.bot.generated.models.*
import at.rueckgr.rocketchat.archive.bot.generated.models.UserDetails as BotUserDetails
import io.ktor.server.routing.RoutingCall

internal class BotApiImpl(private val aliasService: AliasService) : BotApiDelegate {
    override suspend fun getMessage(messageId: String, call: RoutingCall) = withDatabase {
        val message = getMessage(messageId)
        MessageResponse(
            id = message._id,
            channelId = message.rid,
            message = message.msg,
            timestamp = message.ts.toOffsetDateTime(),
            user = MessageAuthor(message.u._id, message.u.username, message.u.name),
            reactions = message.reactions.orEmpty().mapValues { it.value.usernames }
        )
    }

    override suspend fun getUserByUsername(username: String, call: RoutingCall): UserResponse {
        val usernames = aliasService.getUsernames(username).ifEmpty { listOf(username) }.map { it.lowercase() }
        return withDatabase { getUserByUsernames(usernames).toResponse() }
    }

    override suspend fun getUserById(id: String, call: RoutingCall) = withDatabase {
        getUserById(id).toResponse()
    }

    override suspend fun getVersion(call: RoutingCall) = withDatabase {
        val version = VersionHelper.instance.getVersion()
        VersionResponse(VersionInfo(version.revision, version.commitMessage), getVersion())
    }

    override suspend fun getChannel(channelId: String, call: RoutingCall) = withDatabase {
        val channel = getChannelById(channelId)
        val (messages, _) = getMessages(
            channelId, emptyList(), "", null, null, RocketchatDatabase.PaginationParameters(1, 1, false)
        )
        ChannelResponse(
            id = channelId,
            name = channel?.name,
            lastActivity = messages.firstOrNull()?.timestamp?.toOffsetDateTime(),
            usersCount = channel?.usersCount
        )
    }

    private fun <T> withDatabase(operation: RocketchatDatabase.() -> T): T {
        val mongo = Mongo.getInstance()
        try {
            return RocketchatDatabase().operation()
        } finally {
            mongo.close()
        }
    }
}

internal fun UserDetails.toResponse() = UserResponse(
    BotUserDetails(id = id, username = username, rooms = rooms, mostRecentMessage = mostRecentMessage?.toResponse())
)

private fun Message.toResponse() = UserDetailsMostRecentMessage(
    id = id,
    rid = rid,
    rawMessage = rawMessage,
    message = message,
    timestamp = timestamp.toOffsetDateTime(),
    username = username,
    attachments = attachments.map { Attachment(it.type, it.title, it.titleLink, it.description, it.messageLink) },
    editedAt = editedAt?.toOffsetDateTime(),
    editedBy = editedBy
)

package at.rueckgr.rocketchat.archive.bot

import at.rueckgr.rocketchat.archive.Attachment
import at.rueckgr.rocketchat.archive.Message
import at.rueckgr.rocketchat.archive.MongoOperationException
import at.rueckgr.rocketchat.archive.UserDetails
import at.rueckgr.rocketchat.archive.botModule
import at.rueckgr.rocketchat.archive.bot.generated.apis.BotApiDelegate
import at.rueckgr.rocketchat.archive.bot.generated.models.*
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import io.ktor.http.HttpStatusCode
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.routing.RoutingCall
import kotlinx.coroutines.runBlocking
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BotApiTest {
    @Test
    fun userResponsePreservesArchiveJson() {
        val timestamp = ZonedDateTime.parse("2026-03-29T04:05:06.120+02:00[Europe/Vienna]")
        val attachment = Attachment("file", "title", "/title", null, "/message")
        val message = Message("id", "room", "raw", "text", timestamp, "alice", listOf(attachment), timestamp, null)
        val mapper = ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)

        for (latest in listOf(message, null)) {
            val user = UserDetails("id", "alice", latest, listOf("room"))
            assertEquals(
                mapper.readTree(mapper.writeValueAsBytes(mapOf("user" to user))),
                mapper.readTree(mapper.writeValueAsBytes(user.toResponse()))
            )
        }
    }

    @Test
    fun generatedRoutesPreservePathsAndResponses() {
        val api = object : BotApiDelegate {
            override suspend fun getVersion(call: RoutingCall) = VersionResponse(VersionInfo("abc", "commit"), "8")
            override suspend fun getChannel(channelId: String, call: RoutingCall) =
                ChannelResponse(channelId, null, null, null)
            override suspend fun getUserById(id: String, call: RoutingCall) =
                UserDetails(id, "alice", null, emptyList()).toResponse()
            override suspend fun getUserByUsername(username: String, call: RoutingCall) =
                UserDetails("uid", username, null, emptyList()).toResponse()
            override suspend fun getMessage(messageId: String, call: RoutingCall): MessageResponse {
                throw MongoOperationException("Not found", HttpStatusCode.NotFound)
            }
        }
        val server = embeddedServer(Netty, host = "127.0.0.1", port = 0) { botModule(api) }.start(wait = false)
        try {
            val port = runBlocking { server.engine.resolvedConnectors().single().port }
            HttpClient.newHttpClient().use { client ->
                fun get(path: String): HttpResponse<String> {
                    val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/$path")).GET().build()
                    return client.send(request, HttpResponse.BodyHandlers.ofString())
                }
                val mapper = ObjectMapper()
                val cases = mapOf(
                    "version" to """{"version":{"revision":"abc","commitMessage":"commit"},"mongoDbVersion":"8"}""",
                    "channel/room" to """{"id":"room","name":null,"usersCount":null,"lastActivity":null}""",
                    "user/alice" to """{"user":{"id":"uid","username":"alice","mostRecentMessage":null,"rooms":[]}}""",
                    "user/id/uid" to """{"user":{"id":"uid","username":"alice","mostRecentMessage":null,"rooms":[]}}"""
                )
                for ((path, expected) in cases) {
                    val response = get(path)
                    assertEquals(200, response.statusCode(), path)
                    assertEquals(mapper.readTree(expected), mapper.readTree(response.body()), path)
                }
                val missing = get("message/absent")
                assertEquals(404, missing.statusCode())
                assertEquals("Not found", missing.body())
                assertTrue(missing.headers().firstValue("Content-Type").orElse("").startsWith("text/plain"))
            }
        } finally {
            server.stop(100, 1000)
        }
    }
}

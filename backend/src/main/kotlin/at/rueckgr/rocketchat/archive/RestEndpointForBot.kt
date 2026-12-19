package at.rueckgr.rocketchat.archive

import at.rueckgr.rocketchat.aliasservice.AliasService
import at.rueckgr.rocketchat.archive.bot.BotApiImpl
import at.rueckgr.rocketchat.archive.bot.generated.apis.BotApi
import at.rueckgr.rocketchat.archive.bot.generated.apis.BotApiDelegate
import at.rueckgr.rocketchat.archive.bot.generated.infrastructure.AppDelegates
import at.rueckgr.rocketchat.archive.bot.generated.infrastructure.delegates
import com.fasterxml.jackson.databind.SerializationFeature
import io.ktor.serialization.jackson.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

class RestEndpointForBot(private val aliasService: AliasService) {
    fun start() {
        embeddedServer(Netty, 8081) { botModule(BotApiImpl(aliasService)) }.start()
    }
}

internal fun Application.botModule(api: BotApiDelegate) {
    install(ContentNegotiation) {
        jackson {
            findAndRegisterModules()
            configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)
        }
    }
    install(StatusPages) {
        exception<MongoOperationException> { call, error ->
            call.respondText(error.message, status = error.status)
        }
    }
    delegates(AppDelegates(botApiDelegate = api))
    routing { BotApi() }
}

package com.kieling.groceries

import com.auth0.jwt.interfaces.JWTVerifier
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import org.slf4j.LoggerFactory

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, port = port, host = "0.0.0.0", module = Application::module)
        .start(wait = true)
}

fun Application.module(
    storage: GroceryStorage? = null,
    firebaseProjectId: String = resolveFirebaseProjectId(),
    customJwtVerifier: JWTVerifier? = null,
) {
    val logger = LoggerFactory.getLogger("com.kieling.groceries.Application")
    val resolvedStorage = storage ?: SqlGroceryStorage(DatabaseFactory.createDataSource())
    if (storage == null && resolvedStorage is java.io.Closeable) {
        monitor.subscribe(ApplicationStopped) {
            runCatching { resolvedStorage.close() }
        }
    }
    logger.info(
        "Groceries server started (storage={}, firebaseProjectId={})",
        resolvedStorage::class.simpleName,
        firebaseProjectId,
    )

    install(ContentNegotiation) {
        json()
    }
    configureFirebaseAuth(
        projectId = firebaseProjectId,
        customVerifier = customJwtVerifier,
    )
    routing {
        groceryRoutes(resolvedStorage)
    }
}

package com.kieling.groceries

import com.auth0.jwk.JwkProvider
import com.auth0.jwk.JwkProviderBuilder
import com.auth0.jwt.interfaces.JWTVerifier
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.response.respond
import java.net.URI
import java.util.concurrent.TimeUnit

const val DEFAULT_FIREBASE_PROJECT_ID = "groceries-list-85bd5"
const val FIREBASE_JWKS_URL =
    "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"

fun resolveFirebaseProjectId(): String =
    System
        .getenv("FIREBASE_PROJECT_ID")
        ?.takeIf { it.isNotBlank() } ?: DEFAULT_FIREBASE_PROJECT_ID

fun defaultFirebaseJwkProvider(): JwkProvider =
    JwkProviderBuilder(URI(FIREBASE_JWKS_URL).toURL())
        .cached(10, 1, TimeUnit.HOURS)
        .rateLimited(10, 1, TimeUnit.MINUTES)
        .build()

fun Application.configureFirebaseAuth(
    projectId: String = resolveFirebaseProjectId(),
    jwkProvider: JwkProvider = defaultFirebaseJwkProvider(),
    customVerifier: JWTVerifier? = null,
) {
    val issuer = "https://securetoken.google.com/$projectId"
    install(Authentication) {
        jwt("firebase-auth") {
            realm = "GroceriesList"
            if (customVerifier != null) {
                verifier(customVerifier)
            } else {
                verifier(jwkProvider, issuer) {
                    withAudience(projectId)
                    withClaimPresence("sub")
                }
            }
            validate { credential ->
                val subject = credential.payload.subject
                if (!subject.isNullOrBlank()) {
                    JWTPrincipal(credential.payload)
                } else {
                    null
                }
            }
            challenge { _, _ ->
                call.respond(
                    HttpStatusCode.Unauthorized,
                    mapOf("error" to "Invalid or missing authentication token"),
                )
            }
        }
    }
}

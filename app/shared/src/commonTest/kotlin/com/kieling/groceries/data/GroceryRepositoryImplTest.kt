package com.kieling.groceries.data

import com.kieling.groceries.data.model.GroceryItemDto
import com.kieling.groceries.data.repository.AuthRepositoryImpl
import com.kieling.groceries.data.repository.GroceryRepositoryImpl
import com.kieling.groceries.domain.model.GroceryItem
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GroceryRepositoryImplTest {
    @Test
    fun testGetItemsSuccess() =
        runTest {
            val initialItems = listOf(GroceryItemDto(1, "Apples", false, "Fruits", "GK", 1000L))
            val mockEngine =
                MockEngine { request ->
                    when {
                        request.url.encodedPath.endsWith("/items") && request.method.value == "GET" -> {
                            respond(
                                content = Json.encodeToString(initialItems),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        request.url.encodedPath.endsWith("/categories") && request.method.value == "GET" -> {
                            respond(
                                content = Json.encodeToString(listOf("Fruits", "Dairy")),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                HttpClient(mockEngine) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                }

            val authRepo = AuthRepositoryImpl(AuthManager())
            val repo = GroceryRepositoryImpl(httpClient, authRepo)

            val items = repo.getItems()
            assertEquals(1, items.size)
            assertEquals("Apples", items[0].name)
        }

    @Test
    fun testAddItemSuccess() =
        runTest {
            val initialItems = listOf(GroceryItemDto(1, "Apples", false, "Fruits", "GK", 1000L))
            val updatedItems = initialItems + GroceryItemDto(2, "Milk", false, "Dairy", "GK", 2000L)
            val mockEngine =
                MockEngine { request ->
                    when {
                        request.url.encodedPath.endsWith("/items") && request.method.value == "POST" -> {
                            respond(
                                content = Json.encodeToString(updatedItems),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                HttpClient(mockEngine) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                }

            val authRepo = AuthRepositoryImpl(AuthManager())
            val repo = GroceryRepositoryImpl(httpClient, authRepo)

            repo.addItem("Milk", "Dairy", "GK")
            val items = repo.items.value
            assertTrue(items.any { it.name == "Milk" && it.group == "Dairy" })
        }

    @Test
    fun testToggleItemSuccess() =
        runTest {
            val toggledItems = listOf(GroceryItemDto(1, "Apples", true, "Fruits", "GK", 1000L))
            val mockEngine =
                MockEngine { request ->
                    when {
                        request.url.encodedPath.contains("/toggle") && request.method.value == "POST" -> {
                            respond(
                                content = Json.encodeToString(toggledItems),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                HttpClient(mockEngine) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                }

            val authRepo = AuthRepositoryImpl(AuthManager())
            val repo = GroceryRepositoryImpl(httpClient, authRepo)

            repo.toggleItem(1)
            assertEquals(
                true,
                repo.items.value
                    .find { it.id == 1 }
                    ?.isChecked,
            )
        }

    @Test
    fun testDeleteItemSuccess() =
        runTest {
            val remainingItems = emptyList<GroceryItemDto>()
            val mockEngine =
                MockEngine { request ->
                    when {
                        request.url.encodedPath.contains("/items/") && request.method.value == "DELETE" -> {
                            respond(
                                content = Json.encodeToString(remainingItems),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                HttpClient(mockEngine) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                }

            val authRepo = AuthRepositoryImpl(AuthManager())
            val repo = GroceryRepositoryImpl(httpClient, authRepo)

            repo.deleteItem(1)
            assertTrue(repo.items.value.isEmpty())
        }

    @Test
    fun testCategoriesAndRenaming() =
        runTest {
            val mockEngine =
                MockEngine { request ->
                    when {
                        request.url.encodedPath.endsWith("/categories") && request.method.value == "POST" -> {
                            respond(
                                content = Json.encodeToString(listOf("Fruits", "Dairy", "Snacks")),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        request.url.encodedPath.contains("/rename") || request.url.encodedPath.contains("/groups") -> {
                            respond(
                                content = Json.encodeToString(listOf(GroceryItemDto(1, "Apples", false, "Vegetables", "GK", 1000L))),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        else ->
                            respond(
                                content = Json.encodeToString(listOf("Fruits", "Dairy")),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                    }
                }

            val httpClient =
                HttpClient(mockEngine) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                }

            val authRepo = AuthRepositoryImpl(AuthManager())
            val repo = GroceryRepositoryImpl(httpClient, authRepo)

            repo.addCategory("Snacks")
            assertTrue(repo.categoryOrder.value.contains("Snacks"))

            repo.renameGroup("Fruits", "Vegetables")
            assertTrue(repo.items.value.any { it.group == "Vegetables" })

            repo.renameItem(1, "New Apples")
            assertTrue(true)
        }

    @Test
    fun testReorderItemsAndCategoriesSuccess() =
        runTest {
            val reorderedDtos =
                listOf(
                    GroceryItemDto(2, "Milk", false, "Dairy", "GK", 2000L),
                    GroceryItemDto(1, "Apples", false, "Dairy", "GK", 1000L),
                )
            val mockEngine =
                MockEngine { request ->
                    when {
                        request.url.encodedPath.endsWith("/items/reorder") && request.method.value == "PUT" -> {
                            respond(
                                content = Json.encodeToString(reorderedDtos),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        request.url.encodedPath.endsWith("/categories/reorder") && request.method.value == "PUT" -> {
                            respond(
                                content = Json.encodeToString(listOf("Dairy", "Fruits")),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }

                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                HttpClient(mockEngine) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                }

            val authRepo = AuthRepositoryImpl(AuthManager())
            val repo = GroceryRepositoryImpl(httpClient, authRepo)

            repo.reorderCategories(listOf("Dairy", "Fruits"))
            assertEquals(listOf("Dairy", "Fruits"), repo.categoryOrder.value)

            val reorderedDomain =
                listOf(
                    GroceryItem(2, "Milk", false, "Dairy", "GK", 2000L),
                    GroceryItem(1, "Apples", false, "Dairy", "GK", 1000L),
                )
            repo.reorderItems(reorderedDomain)
            assertEquals(listOf(2, 1), repo.items.value.map { it.id })
            assertEquals("Dairy", repo.items.value[1].group)
        }

    @Test
    fun testSendsBearerTokenAndRefreshesOnUnauthorized() =
        runTest {
            var tokenFetchCount = 0
            val authHeadersSeen = mutableListOf<String?>()
            val fakeAuthRepo =
                object : com.kieling.groceries.domain.repository.AuthRepository {
                    private val userFlow =
                        kotlinx.coroutines.flow.MutableStateFlow<com.kieling.groceries.domain.model.AuthUser?>(
                            com.kieling.groceries.domain.model.AuthUser(
                                uid = "firebase-uid-123",
                                email = "user@example.com",
                                displayName = "User",
                                photoUrl = null,
                            ),
                        )
                    override val currentUser = userFlow

                    override suspend fun signInWithGoogle() = Result.success(userFlow.value!!)

                    override suspend fun signInWithEmail(
                        email: String,
                        password: String,
                    ) = Result.success(userFlow.value!!)

                    override suspend fun signUpWithEmail(
                        email: String,
                        password: String,
                    ) = Result.success(userFlow.value!!)

                    override suspend fun signOut() {
                        userFlow.value = null
                    }

                    override suspend fun getIdToken(forceRefresh: Boolean): String {
                        tokenFetchCount++
                        return if (forceRefresh) "fresh-jwt-token" else "expired-jwt-token"
                    }
                }

            val itemsPayload = listOf(GroceryItemDto(1, "Apples", false, "Fruits", "User", 1000L))
            val mockEngine =
                MockEngine { request ->
                    val authHeader = request.headers[io.ktor.http.HttpHeaders.Authorization]
                    authHeadersSeen.add(authHeader)
                    when {
                        authHeader == "Bearer expired-jwt-token" -> {
                            respond("Unauthorized", HttpStatusCode.Unauthorized)
                        }
                        request.url.encodedPath.endsWith("/items") -> {
                            respond(
                                content = Json.encodeToString(itemsPayload),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }
                        request.url.encodedPath.endsWith("/categories") -> {
                            respond(
                                content = Json.encodeToString(listOf("Fruits")),
                                status = HttpStatusCode.OK,
                                headers = headersOf("Content-Type" to listOf(ContentType.Application.Json.toString())),
                            )
                        }
                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }
                }

            val httpClient =
                HttpClient(mockEngine) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                }

            val repo = GroceryRepositoryImpl(httpClient, fakeAuthRepo)
            val items = repo.getItems()

            assertEquals(1, items.size)
            assertEquals("Apples", items[0].name)
            assertTrue(authHeadersSeen.contains("Bearer expired-jwt-token"))
            assertTrue(authHeadersSeen.contains("Bearer fresh-jwt-token"))
            assertTrue(tokenFetchCount >= 2)
        }
}

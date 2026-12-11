package com.kieling.groceries

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.kieling.groceries.model.AddItemRequest
import com.kieling.groceries.model.ItemOrderEntry
import com.kieling.groceries.model.RenameGroupRequest
import com.kieling.groceries.model.ReorderItemsRequest
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApplicationTest {
    private val testProjectId = "test-project"
    private val testAlgorithm = Algorithm.HMAC256("test-secret-for-unit-tests")
    private val testVerifier =
        JWT
            .require(testAlgorithm)
            .withIssuer("https://securetoken.google.com/$testProjectId")
            .withAudience(testProjectId)
            .build()

    private fun tokenFor(userId: String): String =
        JWT
            .create()
            .withIssuer("https://securetoken.google.com/$testProjectId")
            .withAudience(testProjectId)
            .withSubject(userId)
            .sign(testAlgorithm)

    private fun createInMemoryStorage(): SqlGroceryStorage {
        val dbName = "test_${UUID.randomUUID().toString().replace("-", "")}"
        val ds =
            DatabaseFactory.createDataSource(
                JdbcConnectionConfig(
                    jdbcUrl = "jdbc:h2:mem:$dbName;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                    username = "sa",
                    password = "",
                    driverClassName = "org.h2.Driver",
                ),
            )
        return SqlGroceryStorage(ds)
    }

    private fun ApplicationTestBuilder.configureTestApp(storage: SqlGroceryStorage = createInMemoryStorage()) {
        application {
            module(
                storage = storage,
                firebaseProjectId = testProjectId,
                customJwtVerifier = testVerifier,
            )
        }
    }

    @Test
    fun testRoot() =
        testApplication {
            configureTestApp()
            val client =
                createClient {
                    install(ContentNegotiation) {
                        json()
                    }
                }
            val response = client.get("/")
            assertEquals(HttpStatusCode.OK, response.status)
            assertTrue(response.bodyAsText().contains("GroceriesList"))
        }

    @Test
    fun testHealth() =
        testApplication {
            configureTestApp()
            val client =
                createClient {
                    install(ContentNegotiation) {
                        json()
                    }
                }
            val response = client.get("/health")
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("Hello, Ktor!", response.bodyAsText())
        }

    @Test
    fun testNotFound() =
        testApplication {
            configureTestApp()
            val client =
                createClient {
                    install(ContentNegotiation) {
                        json()
                    }
                }
            val response = client.get("/nonexistent")
            assertEquals(HttpStatusCode.NotFound, response.status)
        }

    @Test
    fun testUnauthorizedRequestsRejected() =
        testApplication {
            configureTestApp()
            val client =
                createClient {
                    install(ContentNegotiation) {
                        json()
                    }
                }
            val noHeaderResponse = client.get("/items")
            assertEquals(HttpStatusCode.Unauthorized, noHeaderResponse.status)

            val invalidTokenResponse =
                client.get("/items") {
                    header(HttpHeaders.Authorization, "Bearer invalid.jwt.token")
                }
            assertEquals(HttpStatusCode.Unauthorized, invalidTokenResponse.status)
        }

    @Test
    fun testGetItemsAuthenticated() =
        testApplication {
            configureTestApp()
            val client =
                createClient {
                    install(ContentNegotiation) {
                        json()
                    }
                }
            val response =
                client.get("/items") {
                    header(HttpHeaders.Authorization, "Bearer ${tokenFor("user_get")}")
                }
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("[]", response.bodyAsText().trim())
        }

    @Test
    fun testUserSpecificLists() =
        testApplication {
            configureTestApp()
            val client =
                createClient {
                    install(ContentNegotiation) {
                        json()
                    }
                }
            val tokenA = tokenFor("user_a")
            val tokenB = tokenFor("user_b")

            // Add item for User A
            val addResponse =
                client.post("/items") {
                    header(HttpHeaders.Authorization, "Bearer $tokenA")
                    contentType(ContentType.Application.Json)
                    setBody(AddItemRequest("User A Item"))
                }
            assertEquals(HttpStatusCode.OK, addResponse.status)
            val bodyA = addResponse.bodyAsText()
            assertTrue(bodyA.contains("User A Item"))

            // Get items for User B should not have User A Item
            val getResponseB =
                client.get("/items") {
                    header(HttpHeaders.Authorization, "Bearer $tokenB")
                }
            assertEquals(HttpStatusCode.OK, getResponseB.status)
            val bodyB = getResponseB.bodyAsText()
            assertFalse(bodyB.contains("User A Item"))
        }

    @Test
    fun testRenameGroup() =
        testApplication {
            configureTestApp()
            val client =
                createClient {
                    install(ContentNegotiation) {
                        json()
                    }
                }
            val token = tokenFor("user_rename_test")
            client.post("/items") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(AddItemRequest(name = "Milk", group = "Dairy"))
            }
            val renameResponse =
                client.put("/groups/rename") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(RenameGroupRequest(oldName = "Dairy", newName = "Dairy & Eggs"))
                }
            assertEquals(HttpStatusCode.OK, renameResponse.status)
            val body = renameResponse.bodyAsText()
            assertTrue(body.contains("Dairy & Eggs"))
            assertFalse(body.contains("\"group\":\"Dairy\""))
        }

    @Test
    fun testReorderItemsAndCategories() =
        testApplication {
            configureTestApp()
            val client =
                createClient {
                    install(ContentNegotiation) {
                        json()
                    }
                }
            val token = tokenFor("user_reorder_test")
            client.post("/items") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(AddItemRequest(name = "Apples", group = "Produce"))
            }
            client.post("/items") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(AddItemRequest(name = "Bananas", group = "Produce"))
            }
            client.post("/items") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(AddItemRequest(name = "Milk", group = "Dairy"))
            }

            // Reorder categories: Dairy before Produce
            val catReorderResponse =
                client.put("/categories/reorder") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(listOf("Dairy", "Produce"))
                }
            assertEquals(HttpStatusCode.OK, catReorderResponse.status)
            assertTrue(
                catReorderResponse.bodyAsText().indexOf("Dairy") <
                    catReorderResponse.bodyAsText().indexOf("Produce"),
            )

            // Reorder items: Milk(3), Bananas(2) in Dairy, Apples(1) in Produce
            val itemsReorderResponse =
                client.put("/items/reorder") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(
                        ReorderItemsRequest(
                            items =
                                listOf(
                                    ItemOrderEntry(id = 3, group = "Dairy"),
                                    ItemOrderEntry(id = 2, group = "Dairy"),
                                    ItemOrderEntry(id = 1, group = "Produce"),
                                ),
                        ),
                    )
                }
            assertEquals(HttpStatusCode.OK, itemsReorderResponse.status)
            val reorderedBody = itemsReorderResponse.bodyAsText()
            assertTrue(reorderedBody.indexOf("Milk") < reorderedBody.indexOf("Bananas"))
            assertTrue(reorderedBody.indexOf("Bananas") < reorderedBody.indexOf("Apples"))
            assertTrue(reorderedBody.contains("\"name\":\"Bananas\""))
        }

    @Test
    fun testDatabaseUrlParsing() {
        val postgresCfg =
            DatabaseFactory.resolveConfig(
                databaseUrl = "postgres://myuser:p%40ss@db.example.com:5432/groceries?sslmode=require",
            )
        assertEquals("jdbc:postgresql://db.example.com:5432/groceries?sslmode=require", postgresCfg.jdbcUrl)
        assertEquals("myuser", postgresCfg.username)
        assertEquals("p@ss", postgresCfg.password)
        assertEquals("org.postgresql.Driver", postgresCfg.driverClassName)

        val fallbackCfg = DatabaseFactory.resolveConfig(databaseUrl = "")
        assertTrue(fallbackCfg.jdbcUrl.startsWith("jdbc:h2:"))
        assertEquals("org.h2.Driver", fallbackCfg.driverClassName)
    }
}

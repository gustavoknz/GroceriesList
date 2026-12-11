package com.kieling.groceries

import com.kieling.groceries.model.AddItemRequest
import com.kieling.groceries.model.RenameGroupRequest
import com.kieling.groceries.model.RenameItemRequest
import com.kieling.groceries.model.ReorderItemsRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.http.content.staticResources
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

private fun ApplicationCall.authenticatedUserId(): String? =
    principal<JWTPrincipal>()
        ?.subject
        ?.takeIf { it.isNotBlank() }

fun Route.groceryRoutes(storage: GroceryStorage) {
    staticResources("/", "static", index = "index.html")
    get("/health") {
        call.respondText(sayHello("Ktor"))
    }

    authenticate("firebase-auth") {
        get("/items") {
            val userId =
                call.authenticatedUserId()
                    ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(storage.getItems(userId))
        }

        get("/categories") {
            val userId =
                call.authenticatedUserId()
                    ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(storage.getCategories(userId))
        }

        put("/categories/reorder") {
            val userId =
                call.authenticatedUserId()
                    ?: return@put call.respond(HttpStatusCode.Unauthorized)
            val newOrder = call.receive<List<String>>()
            call.respond(storage.reorderCategories(userId, newOrder))
        }

        post("/categories") {
            val userId =
                call.authenticatedUserId()
                    ?: return@post call.respond(HttpStatusCode.Unauthorized)
            val body = call.receive<Map<String, String>>()
            val categoryName = body["name"]?.trim()?.ifBlank { "General" } ?: "General"
            call.respond(storage.addCategory(userId, categoryName))
        }

        post("/items") {
            val userId =
                call.authenticatedUserId()
                    ?: return@post call.respond(HttpStatusCode.Unauthorized)
            val request = call.receive<AddItemRequest>()
            val trimmedName = request.name.trim()
            val targetGroup = request.group.trim().ifBlank { "General" }
            val author = request.addedBy?.takeIf { it.isNotBlank() } ?: userId
            val timestamp = request.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis()
            call.respond(storage.addItem(userId, trimmedName, targetGroup, author, timestamp))
        }

        post("/items/{id}/toggle") {
            val userId =
                call.authenticatedUserId()
                    ?: return@post call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["id"]?.toIntOrNull()
            val updated =
                if (id != null) {
                    storage.toggleItem(userId, id)
                } else {
                    storage.getItems(userId)
                }
            call.respond(updated)
        }

        put("/items/{id}/rename") {
            val userId =
                call.authenticatedUserId()
                    ?: return@put call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["id"]?.toIntOrNull()
            val request = call.receive<RenameItemRequest>()
            val updated =
                if (id != null) {
                    storage.renameItem(userId, id, request.newName)
                } else {
                    storage.getItems(userId)
                }
            call.respond(updated)
        }

        delete("/items/{id}") {
            val userId =
                call.authenticatedUserId()
                    ?: return@delete call.respond(HttpStatusCode.Unauthorized)
            val id = call.parameters["id"]?.toIntOrNull()
            val updated =
                if (id != null) {
                    storage.deleteItem(userId, id)
                } else {
                    storage.getItems(userId)
                }
            call.respond(updated)
        }

        put("/groups/rename") {
            val userId =
                call.authenticatedUserId()
                    ?: return@put call.respond(HttpStatusCode.Unauthorized)
            val request = call.receive<RenameGroupRequest>()
            call.respond(storage.renameGroup(userId, request.oldName, request.newName))
        }

        put("/items/reorder") {
            val userId =
                call.authenticatedUserId()
                    ?: return@put call.respond(HttpStatusCode.Unauthorized)
            val request = call.receive<ReorderItemsRequest>()
            call.respond(storage.reorderItems(userId, request.items))
        }
    }
}

package com.kieling.groceries

import com.kieling.groceries.domain.model.GroceryItem
import com.kieling.groceries.model.AddItemRequest
import com.kieling.groceries.model.RenameGroupRequest
import com.kieling.groceries.model.RenameItemRequest
import com.kieling.groceries.model.ReorderItemsRequest
import io.ktor.server.application.ApplicationCall
import io.ktor.server.http.content.staticResources
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private val json = Json { prettyPrint = true }
private val dataDirectoryPath = System.getenv("DATA_DIR")
private val dataFile =
    if (dataDirectoryPath != null) {
        File(dataDirectoryPath, "items_by_user.json")
    } else {
        File("items_by_user.json")
    }

private val categoryOrderFile =
    if (dataDirectoryPath != null) {
        File(dataDirectoryPath, "category_order.json")
    } else {
        File("category_order.json")
    }

private val defaultItems = emptyList<GroceryItem>()

private val defaultCategories = emptyList<String>()

private val dataLock = Any()

private val userItemsMap: ConcurrentHashMap<String, MutableList<GroceryItem>> =
    run {
        if (dataFile.exists()) {
            runCatching {
                val loaded = json.decodeFromString<Map<String, List<GroceryItem>>>(dataFile.readText())
                ConcurrentHashMap(loaded.mapValues { it.value.toMutableList() })
            }.onFailure { e ->
                System.err.println("Failed to parse items file ($dataFile): ${e.message}")
            }.getOrDefault(ConcurrentHashMap(mapOf("default" to defaultItems.toMutableList())))
        } else {
            ConcurrentHashMap(mapOf("default" to defaultItems.toMutableList()))
                .also { map ->
                    try {
                        dataFile.writeText(json.encodeToString(map.toMap()))
                    } catch (e: Exception) {
                        System.err.println("Failed to write initial items file: ${e.message}")
                    }
                }
        }
    }

private val userCategoryOrderMap: ConcurrentHashMap<String, MutableList<String>> =
    run {
        if (categoryOrderFile.exists()) {
            runCatching {
                val loaded = json.decodeFromString<Map<String, List<String>>>(categoryOrderFile.readText())
                ConcurrentHashMap(loaded.mapValues { it.value.toMutableList() })
            }.onFailure { e ->
                System.err.println("Failed to parse categories file ($categoryOrderFile): ${e.message}")
            }.getOrDefault(ConcurrentHashMap(mapOf("default" to defaultCategories.toMutableList())))
        } else {
            ConcurrentHashMap(mapOf("default" to defaultCategories.toMutableList()))
                .also { map ->
                    try {
                        categoryOrderFile.writeText(json.encodeToString(map.toMap()))
                    } catch (e: Exception) {
                        System.err.println("Failed to write initial categories file: ${e.message}")
                    }
                }
        }
    }

private fun saveUserItemsLocked() {
    try {
        dataFile.writeText(json.encodeToString(userItemsMap.toMap()))
    } catch (e: Exception) {
        System.err.println("Failed to save items file: ${e.message}")
    }
}

private fun saveCategoryOrdersLocked() {
    try {
        categoryOrderFile.writeText(json.encodeToString(userCategoryOrderMap.toMap()))
    } catch (e: Exception) {
        System.err.println("Failed to save categories file: ${e.message}")
    }
}

private fun ApplicationCall.getUserId(): String = request.headers["X-User-Id"] ?: request.queryParameters["userId"] ?: "default"

private fun ApplicationCall.getUserItems(): List<GroceryItem> {
    val userId = getUserId()
    synchronized(dataLock) {
        val list = userItemsMap.getOrPut(userId) { defaultItems.toMutableList() }
        return list.toList()
    }
}

private inline fun ApplicationCall.updateUserItems(
    block: (MutableList<GroceryItem>) -> Unit,
): List<GroceryItem> {
    val userId = getUserId()
    synchronized(dataLock) {
        val list = userItemsMap.getOrPut(userId) { defaultItems.toMutableList() }
        block(list)
        saveUserItemsLocked()
        return list.toList()
    }
}

fun Route.groceryRoutes() {
    staticResources("/", "static", index = "index.html")
    get("/health") {
        call.respondText(sayHello("Ktor"))
    }
    get("/items") {
        call.respond(call.getUserItems())
    }
    get("/categories") {
        val userId = call.getUserId()
        val categories =
            synchronized(dataLock) {
                userCategoryOrderMap.getOrPut(userId) { defaultCategories.toMutableList() }.toList()
            }
        call.respond(categories)
    }
    put("/categories/reorder") {
        val newOrder = call.receive<List<String>>()
        val userId = call.getUserId()
        val updatedCategories =
            synchronized(dataLock) {
                val trimmed = newOrder.map { it.trim() }.toMutableList()
                userCategoryOrderMap[userId] = trimmed
                saveCategoryOrdersLocked()
                trimmed.toList()
            }
        call.respond(updatedCategories)
    }
    post("/categories") {
        val body = call.receive<Map<String, String>>()
        val categoryName = body["name"]?.trim() ?: "General"
        val userId = call.getUserId()
        val updatedCategories =
            synchronized(dataLock) {
                val categories = userCategoryOrderMap.getOrPut(userId) { defaultCategories.toMutableList() }
                if (categoryName.isNotBlank() && !categories.contains(categoryName)) {
                    categories.add(categoryName)
                    saveCategoryOrdersLocked()
                }
                categories.toList()
            }
        call.respond(updatedCategories)
    }
    post("/items") {
        val request = call.receive<AddItemRequest>()
        val trimmedName = request.name.trim()
        val normalizedName = trimmedName.lowercase()
        val targetGroup = request.group.trim().ifBlank { "General" }
        val userId = call.getUserId()
        val author = request.addedBy?.takeIf { it.isNotBlank() } ?: userId
        val timestamp = request.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis()
        val updated =
            synchronized(dataLock) {
                val categories = userCategoryOrderMap.getOrPut(userId) { defaultCategories.toMutableList() }
                if (!categories.contains(targetGroup)) {
                    categories.add(targetGroup)
                    saveCategoryOrdersLocked()
                }
                val list = userItemsMap.getOrPut(userId) { defaultItems.toMutableList() }
                val existingIndex = list.indexOfFirst { it.name.trim().lowercase() == normalizedName && it.group == targetGroup }
                if (existingIndex != -1) {
                    val existing = list[existingIndex]
                    list[existingIndex] = existing.copy(name = trimmedName, isChecked = false, addedBy = author)
                } else {
                    val newId = (list.maxOfOrNull { it.id } ?: 0) + 1
                    list.add(GroceryItem(id = newId, name = trimmedName, group = targetGroup, addedBy = author, createdAt = timestamp))
                }
                saveUserItemsLocked()
                list.toList()
            }
        call.respond(updated)
    }
    post("/items/{id}/toggle") {
        val id = call.parameters["id"]?.toIntOrNull()
        val updated =
            call.updateUserItems { list ->
                if (id != null) {
                    val index = list.indexOfFirst { it.id == id }
                    if (index != -1) {
                        val item = list[index]
                        list[index] = item.copy(isChecked = !item.isChecked)
                    }
                }
            }
        call.respond(updated)
    }
    put("/items/{id}/rename") {
        val id = call.parameters["id"]?.toIntOrNull()
        val request = call.receive<RenameItemRequest>()
        val trimmed = request.newName.trim()
        val updated =
            call.updateUserItems { list ->
                if (id != null && trimmed.isNotBlank()) {
                    val index = list.indexOfFirst { it.id == id }
                    if (index != -1) {
                        list[index] = list[index].copy(name = trimmed)
                    }
                }
            }
        call.respond(updated)
    }
    delete("/items/{id}") {
        val id = call.parameters["id"]?.toIntOrNull()
        val updated =
            call.updateUserItems { list ->
                if (id != null) {
                    list.removeIf { it.id == id }
                }
            }
        call.respond(updated)
    }
    put("/groups/rename") {
        val request = call.receive<RenameGroupRequest>()
        val userId = call.getUserId()
        val updated =
            synchronized(dataLock) {
                val categories = userCategoryOrderMap.getOrPut(userId) { defaultCategories.toMutableList() }
                val catIndex = categories.indexOf(request.oldName)
                if (catIndex != -1) {
                    categories[catIndex] = request.newName
                } else if (!categories.contains(request.newName)) {
                    categories.add(request.newName)
                }
                saveCategoryOrdersLocked()

                val list = userItemsMap.getOrPut(userId) { defaultItems.toMutableList() }
                list.forEachIndexed { index, item ->
                    if (item.group == request.oldName) {
                        list[index] = item.copy(group = request.newName)
                    }
                }
                saveUserItemsLocked()
                list.toList()
            }
        call.respond(updated)
    }
    put("/items/reorder") {
        val request = call.receive<ReorderItemsRequest>()
        val userId = call.getUserId()
        val updated =
            synchronized(dataLock) {
                val list = userItemsMap.getOrPut(userId) { defaultItems.toMutableList() }
                val categories = userCategoryOrderMap.getOrPut(userId) { defaultCategories.toMutableList() }
                val byId = list.associateBy { it.id }
                val reordered = mutableListOf<GroceryItem>()
                val seen = mutableSetOf<Int>()
                var categoriesChanged = false

                request.items.forEach { entry ->
                    val existing = byId[entry.id]
                    if (existing != null && seen.add(entry.id)) {
                        val targetGroup = entry.group.trim().ifBlank { "General" }
                        reordered.add(existing.copy(group = targetGroup))
                        if (!categories.contains(targetGroup)) {
                            categories.add(targetGroup)
                            categoriesChanged = true
                        }
                    }
                }
                list.forEach { item ->
                    if (seen.add(item.id)) {
                        reordered.add(item)
                    }
                }
                list.clear()
                list.addAll(reordered)
                saveUserItemsLocked()
                if (categoriesChanged) {
                    saveCategoryOrdersLocked()
                }
                list.toList()
            }
        call.respond(updated)
    }
}

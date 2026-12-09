package com.kieling.groceries.model

import kotlinx.serialization.Serializable

@Serializable
data class ItemOrderEntry(
    val id: Int,
    val group: String,
)

@Serializable
data class ReorderItemsRequest(
    val items: List<ItemOrderEntry>,
)

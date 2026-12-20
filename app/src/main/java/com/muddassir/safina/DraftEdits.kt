package com.muddassir.safina

/* ------------------------------------------------------------------ */
/* Edits to an admin draft                                             */
/* ------------------------------------------------------------------ */
//
// Admins see category -> sub-cards. Storage has one more level in between
// (collection -> category -> document) that older apps still read, so these
// functions keep it valid without showing it: a new sub-card gets a level of
// its own, and existing documents stay where they are.

internal fun DraftCollection.documents(): List<DraftDoc> = categories.flatMap { it.documents }

private fun holderFor(doc: DraftDoc) = DraftCategory(
    id = newContentId(), title = doc.title.take(120), description = "", sortOrder = 0, documents = listOf(doc)
)

/** Rebuilds the hidden level for a new document order, splitting a holder whose documents were separated. */
private fun DraftCollection.withOrder(order: List<Pair<DraftDoc, DraftCategory>>): DraftCollection {
    val result = mutableListOf<DraftCategory>()
    var previous: String? = null
    val usedHolders = mutableSetOf<String>()
    order.forEach { (doc, holder) ->
        if (holder.id == previous) {
            val last = result.removeAt(result.lastIndex)
            result += last.copy(documents = last.documents + doc)
        } else if (usedHolders.add(holder.id)) {
            result += holder.copy(documents = listOf(doc))
        } else {
            result += holderFor(doc)
        }
        previous = holder.id
    }
    return copy(categories = result)
}

internal fun DraftCollection.addDocuments(docs: List<DraftDoc>): DraftCollection =
    copy(categories = categories + docs.map(::holderFor))

internal fun DraftCollection.updateDocument(docId: String, title: String, content: String): DraftCollection =
    copy(categories = categories.map { holder ->
        val old = holder.documents.firstOrNull { it.id == docId } ?: return@map holder
        holder.copy(
            // A holder made for this one document follows its name.
            title = if (holder.documents.size == 1 && holder.title == old.title.take(120)) title.take(120) else holder.title,
            documents = holder.documents.map { if (it.id == docId) it.copy(title = title, content = content) else it }
        )
    })

internal fun DraftCollection.removeDocument(docId: String): DraftCollection =
    copy(categories = categories.mapNotNull { holder ->
        if (holder.documents.none { it.id == docId }) holder
        else holder.copy(documents = holder.documents.filterNot { it.id == docId }).takeIf { it.documents.isNotEmpty() }
    })

internal fun DraftCollection.moveDocument(docId: String, delta: Int): DraftCollection {
    val order = categories.flatMap { holder -> holder.documents.map { it to holder } }.toMutableList()
    val from = order.indexOfFirst { it.first.id == docId }
    val to = from + delta
    if (from < 0 || to !in order.indices) return this
    order.add(to, order.removeAt(from))
    return withOrder(order)
}

internal fun DraftSnapshot.moveDocumentTo(docId: String, collectionId: String): DraftSnapshot {
    val doc = collections.flatMap { it.documents() }.firstOrNull { it.id == docId } ?: return this
    return copy(collections = collections.map { collection ->
        val without = collection.removeDocument(docId)
        if (collection.id == collectionId) without.addDocuments(listOf(doc)) else without
    })
}

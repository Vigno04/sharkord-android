package com.sharkord.android.ui.home.components

import com.sharkord.android.data.model.MessageMetadata

internal val MessageMetadata.previewImageUrl: String?
    get() = images?.firstOrNull { it.isNotBlank() } ?: url.takeIf { mediaType == "image" }

internal fun MessageMetadata.shouldShowPreview(): Boolean = when (kind) {
    "media" -> mediaType == "image"
    "open_graph", "fallback" ->
        !description.isNullOrBlank() ||
            title.orEmpty().trim().length > 1 ||
            siteName.orEmpty().trim().length > 1 ||
            previewImageUrl != null
    else -> false
}

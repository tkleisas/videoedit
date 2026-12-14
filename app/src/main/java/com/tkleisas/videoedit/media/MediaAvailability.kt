package com.tkleisas.videoedit.media

import android.content.Context
import android.net.Uri
import com.tkleisas.videoedit.domain.Project
import java.io.File

object MediaAvailability {

    fun missingOriginalCount(context: Context, project: Project): Int = project.tracks
        .flatMap { it.clips }
        .map { it.media.uri }
        .distinct()
        .count { uri -> !isAvailable(context, Uri.parse(uri)) }

    private fun isAvailable(context: Context, uri: Uri): Boolean = when (uri.scheme) {
        "demo" -> true
        "file" -> uri.path?.let(::File)?.isFile == true
        "content" -> runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } == true
        }.getOrDefault(false)
        else -> false
    }
}

package io.github.sbxdev3d.cimaise.data

import androidx.annotation.OptIn
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.io.EOFException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

private const val MAX_READS = 2_000

/** What is written in the tags of an audio file of any kind that the player knows. */
@OptIn(UnstableApi::class)
internal fun tagsIn(file: FileChannel): List<Metadata.Entry> {
    val reader = DataReader { buffer, offset, length -> file.read(ByteBuffer.wrap(buffer, offset, length)) }
    fun input(position: Long): DefaultExtractorInput {
        file.position(position)
        return DefaultExtractorInput(reader, position, file.size())
    }

    var input = input(0)
    val extractor = DefaultExtractorsFactory().setDisableArtworkMetadata(true).createExtractors().firstOrNull {
        try {
            it.sniff(input)
        } catch (_: EOFException) {
            false
        } finally {
            input.resetPeekPosition()
        }
    } ?: return emptyList()

    val tags = TagOutput()
    extractor.init(tags)
    try {
        val next = PositionHolder()
        repeat(MAX_READS) {
            when (extractor.read(input, next)) {
                Extractor.RESULT_SEEK -> input = input(next.position)
                Extractor.RESULT_END_OF_INPUT -> return tags.entries
            }
            if (tags.isRead) return tags.entries
        }
    } finally {
        extractor.release()
    }
    return tags.entries
}

/** The names and values of the free tags, however the format of the file writes them. */
@OptIn(UnstableApi::class)
internal fun List<Metadata.Entry>.freeTags(): List<Pair<String, String>> = mapNotNull { entry ->
    when (entry) {
        is TextInformationFrame -> entry.description?.let { it to entry.values.firstOrNull().orEmpty() }
        is VorbisComment -> entry.key to entry.value
        is InternalFrame -> entry.description to entry.text
        else -> null
    }
}

/** Waits for the tags, and lets everything else go. */
@OptIn(UnstableApi::class)
private class TagOutput : ExtractorOutput {
    var isRead = false
        private set
    val entries = mutableListOf<Metadata.Entry>()

    override fun track(id: Int, type: Int): TrackOutput = object : ForwardingTrackOutput(DiscardingTrackOutput()) {
        override fun format(format: Format) {
            isRead = true
            format.metadata?.let { found -> (0 until found.length()).mapTo(entries, found::get) }
        }
    }

    override fun endTracks() = Unit
    override fun seekMap(seekMap: SeekMap) = Unit
}

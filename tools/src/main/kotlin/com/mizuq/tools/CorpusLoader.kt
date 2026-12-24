package com.mizuq.tools

import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText

/**
 * Loads paired anonymized SMS corpus files (`<suite>.txt` and `<suite>.expected.json`).
 */
object CorpusLoader {
    private const val SAMPLE_HEADER_PREFIX = "=== sample:"
    private const val SAMPLE_HEADER_SUFFIX = "==="
    private val json = Json { ignoreUnknownKeys = false }

    fun loadDirectory(corpusDir: Path): List<CorpusCase> {
        require(Files.isDirectory(corpusDir)) { "Corpus directory not found: $corpusDir" }

        val txtFiles = mutableListOf<Path>()
        Files.list(corpusDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.extension == "txt" }
                .sorted()
                .forEach(txtFiles::add)
        }
        require(txtFiles.isNotEmpty()) { "No .txt corpus files found in $corpusDir" }

        return txtFiles.flatMap { txtPath ->
            val suite = txtPath.nameWithoutExtension
            val expectedPath = corpusDir.resolve("$suite.expected.json")
            require(Files.isRegularFile(expectedPath)) {
                "Missing expected file for suite '$suite': $expectedPath"
            }
            val samples = parseSamplesFile(suite, txtPath.readText(Charsets.UTF_8))
            val expectedList = json.decodeFromString<List<ExpectedOutcome>>(expectedPath.readText(Charsets.UTF_8))
            pairSuite(suite, samples, expectedList)
        }
    }

    internal fun parseSamplesFile(
        suite: String,
        content: String,
    ): List<CorpusSample> {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')
        val samples = mutableListOf<CorpusSample>()

        var currentId: String? = null
        var currentSender: String? = null
        var currentReceivedAt: Long? = null
        val bodyLines = mutableListOf<String>()

        fun flush() {
            val id = currentId ?: return
            val sender = requireNotNull(currentSender) { "$suite/$id: missing 'sender:' line." }
            val receivedAt = requireNotNull(currentReceivedAt) { "$suite/$id: missing 'received_at:' line." }
            val body = bodyLines.joinToString("\n").trim()
            samples +=
                CorpusSample(
                    id = id,
                    suite = suite,
                    sender = sender,
                    receivedAtEpochMillis = receivedAt,
                    body = body,
                )
            currentId = null
            currentSender = null
            currentReceivedAt = null
            bodyLines.clear()
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith(SAMPLE_HEADER_PREFIX) && trimmed.endsWith(SAMPLE_HEADER_SUFFIX)) {
                flush()
                val id =
                    trimmed
                        .removePrefix(SAMPLE_HEADER_PREFIX)
                        .removeSuffix(SAMPLE_HEADER_SUFFIX)
                        .trim()
                require(id.isNotEmpty()) { "$suite: empty sample id header." }
                currentId = id
            } else if (currentId != null) {
                when {
                    currentSender == null && trimmed.startsWith("sender:") -> {
                        currentSender = trimmed.removePrefix("sender:").trim()
                    }

                    currentReceivedAt == null && trimmed.startsWith("received_at:") -> {
                        val rawTs = trimmed.removePrefix("received_at:").trim()
                        currentReceivedAt = OffsetDateTime.parse(rawTs).toInstant().toEpochMilli()
                    }

                    else -> {
                        bodyLines += line
                    }
                }
            }
        }
        flush()
        return samples
    }

    private fun pairSuite(
        suite: String,
        samples: List<CorpusSample>,
        expectedList: List<ExpectedOutcome>,
    ): List<CorpusCase> {
        val sampleIds = samples.map { it.id }
        require(sampleIds.size == sampleIds.toSet().size) { "$suite: duplicate sample ids in .txt file." }
        val expectedIds = expectedList.map { it.id }
        require(expectedIds.size == expectedIds.toSet().size) { "$suite: duplicate ids in .expected.json file." }

        val expectedById = expectedList.associateBy { it.id }
        val missingExpected = sampleIds.filterNot { it in expectedById }
        require(missingExpected.isEmpty()) { "$suite: missing expected entries for $missingExpected" }
        val sampleIdSet = sampleIds.toSet()
        val extraExpected = expectedIds.filterNot { it in sampleIdSet }
        require(extraExpected.isEmpty()) { "$suite: expected entries without matching sample: $extraExpected" }

        return samples.map { sample -> CorpusCase(sample = sample, expected = expectedById.getValue(sample.id)) }
    }
}

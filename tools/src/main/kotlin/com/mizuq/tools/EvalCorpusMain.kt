package com.mizuq.tools

import com.mizuq.domain.parser.MessageParser
import com.mizuq.domain.parser.RuleLoader
import java.nio.file.Path
import kotlin.system.exitProcess

private const val DEFAULT_MIN_ACCURACY_PCT = 95.0

/**
 * CLI entry point for `:tools:evalCorpus`.
 * Usage: `--rules <dir> --corpus <dir> [--min-accuracy 95.0]`
 */
fun main(args: Array<String>) {
    var rulesDir: Path? = null
    var corpusDir: Path? = null
    var minAccuracy = DEFAULT_MIN_ACCURACY_PCT

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--rules" -> {
                rulesDir = Path.of(args.getOrNull(i + 1) ?: error("Missing value after --rules"))
                i += 2
            }

            "--corpus" -> {
                corpusDir = Path.of(args.getOrNull(i + 1) ?: error("Missing value after --corpus"))
                i += 2
            }

            "--min-accuracy" -> {
                minAccuracy = args.getOrNull(i + 1)?.toDoubleOrNull()
                    ?: error("Invalid value after --min-accuracy")
                i += 2
            }

            else -> {
                error("Unknown argument: ${args[i]}")
            }
        }
    }

    val resolvedRules = requireNotNull(rulesDir) { "Missing required --rules <dir> argument." }
    val resolvedCorpus = requireNotNull(corpusDir) { "Missing required --corpus <dir> argument." }

    val bundle = RuleLoader.loadFromDirectory(resolvedRules)
    val parser = MessageParser(bundle)
    val cases = CorpusLoader.loadDirectory(resolvedCorpus)
    val report = CorpusEvaluator.evaluate(parser, cases)

    println(CorpusEvaluator.formatReport(report))

    if (report.otpPromoFalsePositives > 0) {
        System.err.println(
            "FAIL: ${report.otpPromoFalsePositives} false positive(s) detected on OTP/promo messages.",
        )
        exitProcess(1)
    }
    if (report.accuracyPct < minAccuracy) {
        System.err.println("FAIL: Overall accuracy ${report.accuracyPct}% is below target $minAccuracy%.")
        exitProcess(1)
    }
}

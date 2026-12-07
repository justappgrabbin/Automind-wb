package com.example.agent

object BuiltInAssignments {
    const val WORDCOUNT_ID = "wordcount"
    const val SELF_PLANNER_ID = "automind_planner"
    const val LOG_METRICS_ID = "log_metrics"
    const val PIPELINE_SYNTH_ID = "pipeline_synth"
    const val CALC_PARSER_ID = "calc_parser"

    val all: List<AssignmentSpec> = listOf(
        AssignmentSpec(
            id = WORDCOUNT_ID,
            title = "wordcount.py",
            subtitle = "Primary Assignment · 3 Tests",
            isSelfRepair = false,
            badgeTag = "CORE",
            targetFile = "wordcount.py",
            testFile = "test_wordcount.py",
            entryCommand = "pytest test_wordcount.py",
            description = "Repair the broken wordcount.py module so count_words handles empty/multi-whitespace text and word_frequencies normalizes case & punctuation across all 3 tests.",
            initialFiles = mapOf(
                "wordcount.py" to """
                    # AutoMind Assignment: wordcount.py
                    # Counts words and computes normalized word frequencies.

                    def count_words(text):
                        return len(text.split(" "))

                    def word_frequencies(text):
                        counts = {}
                        for word in text.split():
                            counts[word] = counts.get(word, 0) + 1
                        return counts

                    def count_lines(text):
                        if not text:
                            return 0
                        return len(text.splitlines())

                    if __name__ == "__main__":
                        sample = "Hello, hello! AutoMind   works."
                        print("words:", count_words(sample))
                        print("freq:", word_frequencies(sample))
                """.trimIndent(),
                "test_wordcount.py" to """
                    from wordcount import count_words, word_frequencies

                    def test_count_words_basic():
                        assert count_words("hello world") == 2
                        assert count_words("hello   world\nfrom  automind") == 4

                    def test_count_words_empty_and_whitespace():
                        assert count_words("") == 0
                        assert count_words("   \n\t  ") == 0

                    def test_word_frequencies_case_and_punctuation():
                        assert word_frequencies("Hello, hello! World.") == {"hello": 2, "world": 1}
                        assert word_frequencies("AutoMind, automind?") == {"automind": 2}
                """.trimIndent()
            )
        ),
        AssignmentSpec(
            id = LOG_METRICS_ID,
            title = "log_metrics.py",
            subtitle = "L3 Generalization · 3 Tests",
            isSelfRepair = false,
            badgeTag = "L3 GEN",
            targetFile = "log_metrics.py",
            testFile = "test_log_metrics.py",
            entryCommand = "pytest test_log_metrics.py",
            description = "Unfamiliar telemetry log parser with different function & parameter names — tests Level 2/3 relational generalization of rules learned on wordcount.py.",
            initialFiles = mapOf(
                "log_metrics.py" to """
                    # Unfamiliar project: telemetry log analyzer
                    # Uses different identifiers (entry, payload, tag) than wordcount.py

                    def count_log_tokens(entry):
                        tokens = entry.split(" ")
                        return len(tokens)

                    def tag_histogram(payload):
                        hist = {}
                        for tag in payload.split():
                            hist[tag] = hist.get(tag, 0) + 1
                        return hist
                """.trimIndent(),
                "test_log_metrics.py" to """
                    from log_metrics import count_log_tokens, tag_histogram

                    def test_log_tokens_multiline():
                        assert count_log_tokens("WARN   disk\tfull\nRETRY") == 4

                    def test_log_tokens_blank():
                        assert count_log_tokens("") == 0
                        assert count_log_tokens("   \t ") == 0

                    def test_tag_histogram_normalized():
                        assert tag_histogram("WARN, warn! Error.") == {"warn": 2, "error": 1}
                """.trimIndent()
            )
        ),
        AssignmentSpec(
            id = PIPELINE_SYNTH_ID,
            title = "pipeline_synth.py",
            subtitle = "L4 Composition · L5 Self-Extend",
            isSelfRepair = false,
            badgeTag = "L4/L5",
            targetFile = "pipeline_synth.py",
            testFile = "test_pipeline_synth.py",
            entryCommand = "pytest test_pipeline_synth.py",
            description = "Synthesize brand-new functions from executable primitives (L4 Composition) and promote the verified pipeline into a reusable capability (L5 Self-Extension).",
            initialFiles = mapOf(
                "pipeline_synth.py" to """
                    # Unseen synthesis assignment: stub functions awaiting primitive composition

                    def normalized_unique_words(raw_input):
                        pass

                    def distinct_word_count(raw_input):
                        pass
                """.trimIndent(),
                "test_pipeline_synth.py" to """
                    from pipeline_synth import normalized_unique_words, distinct_word_count

                    def test_normalized_unique_words_sorted():
                        assert normalized_unique_words("Beta! alpha, ALPHA, gamma.") == ["alpha", "beta", "gamma"]

                    def test_normalized_unique_words_empty():
                        assert normalized_unique_words("   ") == []

                    def test_distinct_word_count():
                        assert distinct_word_count("AutoMind, automind! Engine.") == 2
                """.trimIndent()
            )
        ),
        AssignmentSpec(
            id = SELF_PLANNER_ID,
            title = "automind_planner.py",
            subtitle = "Isolated Self-Repair · 3 Tests",
            isSelfRepair = true,
            badgeTag = "SELF",
            targetFile = "automind_planner.py",
            testFile = "test_automind_planner.py",
            entryCommand = "pytest test_automind_planner.py",
            description = "AutoMind inspects and repairs its own loop-termination guard and strategy priority ranker (can also run in an isolated self-build copy).",
            initialFiles = mapOf(
                "automind_planner.py" to """
                    # AutoMind Self-Hosted Loop Controller
                    # Governs autonomous repair loop termination & strategy ranking.

                    def should_continue(iteration, max_iterations, all_passed):
                        return iteration <= max_iterations or not all_passed

                    def rank_strategies(scores):
                        return sorted(scores, reverse=False)

                    def select_top_score(scores):
                        if not scores:
                            return 0
                        ranked = rank_strategies(scores)
                        return ranked[0]
                """.trimIndent(),
                "test_automind_planner.py" to """
                    from automind_planner import should_continue, rank_strategies, select_top_score

                    def test_stops_when_all_tests_pass():
                        assert should_continue(1, 5, True) == False
                        assert should_continue(2, 5, False) == True

                    def test_stops_at_max_iterations():
                        assert should_continue(5, 5, False) == False
                        assert should_continue(0, 5, False) == True

                    def test_ranks_highest_confidence_first():
                        assert rank_strategies([40, 95, 70]) == [95, 70, 40]
                        assert select_top_score([40, 95, 70]) == 95
                """.trimIndent()
            )
        ),
        AssignmentSpec(
            id = CALC_PARSER_ID,
            title = "calc_parser.py",
            subtitle = "Edge Cases & Math · 3 Tests",
            isSelfRepair = false,
            badgeTag = "MATH",
            targetFile = "calc_parser.py",
            testFile = "test_calc_parser.py",
            entryCommand = "pytest test_calc_parser.py",
            description = "Fix ZeroDivisionError handling in safe_divide and inverted tax operator in compute_total.",
            initialFiles = mapOf(
                "calc_parser.py" to """
                    # Financial calculation utilities

                    def safe_divide(a, b):
                        return a / b

                    def compute_total(items, tax_rate):
                        subtotal = sum(items)
                        return round(subtotal * (1 - tax_rate), 2)
                """.trimIndent(),
                "test_calc_parser.py" to """
                    from calc_parser import safe_divide, compute_total

                    def test_safe_divide_normal():
                        assert safe_divide(10, 2) == 5.0
                        assert safe_divide(9, 3) == 3.0

                    def test_safe_divide_zero_returns_none():
                        assert safe_divide(10, 0) == None

                    def test_compute_total_applies_tax():
                        assert compute_total([10, 20, 20], 0.1) == 55.0
                        assert compute_total([100], 0.08) == 108.0
                """.trimIndent()
            )
        )
    )

    fun byId(id: String): AssignmentSpec = all.firstOrNull { it.id == id } ?: all.first()
}

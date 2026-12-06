package de.fgchamburg.vodhelper.core.description

import de.fgchamburg.vodhelper.core.project.Match
import de.fgchamburg.vodhelper.core.project.MatchDetails
import de.fgchamburg.vodhelper.core.project.Project
import de.fgchamburg.vodhelper.core.project.ProjectDecodeResult
import de.fgchamburg.vodhelper.core.project.ProjectJson
import de.fgchamburg.vodhelper.core.project.Vod
import de.fgchamburg.vodhelper.core.project.VodPosition
import kotlin.test.Test
import kotlin.test.assertEquals

class DescriptionBuilderTest {
    private val vodA = Vod("a", "Weekly pt 1", "2026-11-14T13:00:05Z", 7_200_000)
    private val vodB = Vod("b", "Weekly pt 2", "2026-11-14T15:10:00Z", 3_600_000)

    private fun match(vod: String, start: Long, end: Long, details: MatchDetails = MatchDetails(), endVod: String = vod) =
        Match(VodPosition(vod, start), VodPosition(endVod, end), details)

    private fun named(round: String, p1: String, c1: String, p2: String, c2: String) =
        MatchDetails("SF6", round, p1, p2, c1, c2)

    private fun project(header: String, vararg matches: Match) =
        Project(name = "Weekly", vods = listOf(vodA, vodB), matches = matches.toList(), descriptionHeader = header)

    @Test
    fun `header, blank line, then one line per match`() {
        val p = project(
            "Hamburg Weekly #13\nResults: start.gg",
            match("a", 61_000, 815_500, named("Winners Semi-Final", "Alice", "Ryu", "Bob", "Ken")),
            match("a", 900_000, 961_000, named("Losers Final", "Carol", "Juri", "Bob", "Ken")),
            match("b", 10_000, 3_010_000, named("Grand Final", "Alice", "Ryu", "Carol", "Juri/Jamie")),
        )

        val expected = """
            Hamburg Weekly #13
            Results: start.gg

            0:00 Winners Semi-Final – Alice (Ryu) vs Bob (Ken)
            12:34 Losers Final – Carol (Juri) vs Bob (Ken)
            13:35 Grand Final – Alice (Ryu) vs Carol (Juri/Jamie)

        """.trimIndent()
        assertEquals(expected, DescriptionBuilder.build(p).text)
    }

    @Test
    fun `chapter starts are the summed lengths of the matches before`() {
        val p = project(
            "",
            match("a", 61_000, 815_500),
            match("a", 2_000_000, 2_061_000),
            match("b", 100_000, 3_100_000),
        )

        val chapters = DescriptionBuilder.build(p).chapters
        assertEquals(listOf(0L, 754_500L, 815_500L), chapters.map { it.startMillis })
        assertEquals(listOf(754_500L, 61_000L, 3_000_000L), chapters.map { it.lengthMillis })
    }

    @Test
    fun `first chapter is at 0 00`() {
        val p = project("", match("a", 5_000_000, 5_100_000), match("b", 1_000, 50_000), match("b", 60_000, 90_000))

        assertEquals("0:00 Match 1", DescriptionBuilder.build(p).text.lines().first())
    }

    @Test
    fun `timestamps get hours from one hour on`() {
        assertEquals("0:00", DescriptionBuilder.timestamp(0))
        assertEquals("0:09", DescriptionBuilder.timestamp(9_000))
        assertEquals("59:59", DescriptionBuilder.timestamp(3_599_999))
        assertEquals("1:00:00", DescriptionBuilder.timestamp(3_600_000))
        assertEquals("1:02:10", DescriptionBuilder.timestamp(3_730_000))
        assertEquals("10:02:03", DescriptionBuilder.timestamp(36_123_000))

        val p = project("", match("a", 0, 3_600_000), match("b", 0, 60_000), match("b", 100_000, 160_000))
        assertEquals(
            listOf("0:00 Match 1", "1:00:00 Match 2", "1:01:00 Match 3", ""),
            DescriptionBuilder.build(p).text.lines(),
        )
    }

    @Test
    fun `parts of a second are dropped`() {
        assertEquals("12:34", DescriptionBuilder.timestamp(754_999))
        assertEquals("0:59", DescriptionBuilder.timestamp(59_999))
    }

    @Test
    fun `a match without details is called Match N`() {
        val p = project("", match("a", 0, 60_000, named("Pools", "Alice", "", "Bob", "")), match("a", 60_000, 120_000), match("a", 120_000, 180_000))

        assertEquals(listOf("Pools – Alice vs Bob", "Match 2", "Match 3"), DescriptionBuilder.build(p).chapters.map { it.name })
    }

    @Test
    fun `a blank header leaves only the chapters`() {
        val p = project("  \n ", match("a", 0, 60_000), match("a", 60_000, 120_000), match("a", 120_000, 180_000))

        assertEquals("0:00 Match 1\n1:00 Match 2\n2:00 Match 3\n", DescriptionBuilder.build(p).text)
    }

    @Test
    fun `no matches gives only the header`() {
        assertEquals("Hamburg Weekly #13\n", DescriptionBuilder.build(project("Hamburg Weekly #13")).text)
        assertEquals("", DescriptionBuilder.build(project("")).text)
    }

    @Test
    fun `matches outside the picked vods are left out`() {
        val p = project(
            "",
            match("gone", 0, 60_000),
            match("a", 0, 60_000),
            match("a", 7_100_000, 50_000, endVod = "b"),
            match("b", 0, 30_000),
            // Only a hand-edited file can end a match before its start.
            match("b", 50_000, 45_000),
        )

        val chapters = DescriptionBuilder.build(p).chapters
        assertEquals(listOf(2, 4), chapters.map { it.number })
        assertEquals(listOf("Match 2", "Match 4"), chapters.map { it.name })
        assertEquals(listOf(0L, 60_000L), chapters.map { it.startMillis })
    }

    @Test
    fun `fewer than three matches warns`() {
        val two = project("", match("a", 0, 60_000), match("a", 60_000, 120_000))
        assertEquals(listOf(DescriptionMessages.tooFewMatches(2)), DescriptionBuilder.build(two).warnings)
        assertEquals(listOf(DescriptionMessages.tooFewMatches(0)), DescriptionBuilder.build(project("")).warnings)
        assertEquals(
            "YouTube shows chapters only when there are at least 3 matches. There is 1 so far.",
            DescriptionMessages.tooFewMatches(1),
        )
        assertEquals(
            "YouTube shows chapters only when there are at least 3 matches. There are 2 so far.",
            DescriptionMessages.tooFewMatches(2),
        )
    }

    @Test
    fun `a match under ten seconds warns, ten seconds does not`() {
        val p = project(
            "",
            match("a", 0, 10_000),
            match("a", 20_000, 29_999),
            match("a", 40_000, 100_000),
            match("a", 200_000, 203_000),
        )

        assertEquals(
            listOf(DescriptionMessages.tooShort(2, 9_999), DescriptionMessages.tooShort(4, 3_000)),
            DescriptionBuilder.build(p).warnings,
        )
        assertEquals(
            "Match 2 is only 9 s long. YouTube shows chapters only when each one is at least 10 seconds, so lengthen or remove it.",
            DescriptionMessages.tooShort(2, 9_999),
        )
    }

    @Test
    fun `no warnings with three long matches`() {
        val p = project("", match("a", 0, 10_000), match("a", 10_000, 20_000), match("b", 0, 600_000))

        assertEquals(emptyList(), DescriptionBuilder.build(p).warnings)
    }

    @Test
    fun `the same project gives the same text, also after saving and loading`() {
        val p = project(
            "Hamburg Weekly #13 – Street Fighter 6\nResults: https://start.gg/hamburg-weekly-13",
            match("a", 61_000, 815_500, named("Winners Final", "Alice", "Ryu, Ken", "Bob", "Ken")),
            match("a", 3_000_000, 6_700_000, named("Losers Final", "Ünal", "Juri", "Bob", "")),
            match("b", 10_000, 900_000),
        )
        val first = DescriptionBuilder.build(p)

        assertEquals(first, DescriptionBuilder.build(p))
        val loaded = (ProjectJson.decode(ProjectJson.encode(p)) as ProjectDecodeResult.Ok).project
        assertEquals(first, DescriptionBuilder.build(loaded))
    }

    @Test
    fun `windows line breaks in the header become plain ones`() {
        val p = project("Line 1\r\nLine 2\rLine 3  \n\n", match("a", 0, 60_000), match("a", 60_000, 120_000), match("a", 120_000, 180_000))

        assertEquals("Line 1\nLine 2\nLine 3\n\n0:00 Match 1\n1:00 Match 2\n2:00 Match 3\n", DescriptionBuilder.build(p).text)
    }
}

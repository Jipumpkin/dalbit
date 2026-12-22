package com.limelight.ui.settings

import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** What the settings search finds (liquid-glass-plan.md, step 4-6). */
class SettingSearchTest {
    private fun found(text: String, query: String): String? = Searchable(text).find(Searchable(query))?.let { text.substring(it) }

    private fun entry(
        title: String, summary: String = "", options: List<String> = emptyList(), group: String = "비디오",
        spec: SettingSpec = SettingsRegistry.all.first { it.group != null },
    ) = SearchEntry(spec, title, summary, options, group)

    @Test
    fun ignoresCaseAndSpaces() {
        assertEquals("HDR", found("Enable HDR mode", "hdr"))
        assertEquals("프레임 페이싱", found("프레임 페이싱", "프레임페이싱"))
        assertEquals("초지연", found("초지연 모드", "초 지연"))
        assertNull(found("프레임", " "))
    }

    /** Every step of typing a word keeps finding it. */
    @Test
    fun findsWhatIsBeingTyped() {
        for (typed in listOf("ㅍ", "프", "플", "프레", "프렝", "프레이", "프레임")) assertNotNull(typed, found("프레임 속도", typed))
        for (typed in listOf("ㅎ", "호", "화", "홤", "화며", "화면")) assertNotNull(typed, found("화면", typed))
        assertEquals("없음", found("값 없음", "없으"))
    }

    @Test
    fun startsWhereACharacterDoes() {
        // ㅏ and the final ㄴ of 간 are not where one starts looking
        assertNull(found("간격", "ㅏ"))
        assertNull(found("간격", "ㄴ"))
        assertNull(found("비트레이트", "코덱"))
    }

    @Test
    fun everyWordHasToBeSomewhere() {
        val pacing = entry("프레임 페이싱", "끊김을 줄입니다", listOf("균형", "최저 지연 시간 선호"))
        assertEquals(0..2, pacing.match("프레임")!!.mark)
        assertEquals("최저 지연 시간 선호", pacing.match("지연")!!.option)
        assertNull(pacing.match("지연")!!.mark)
        assertNotNull(pacing.match("페이싱 끊김"))
        assertNotNull(pacing.match("비디오 지연"))
        assertNull(pacing.match("페이싱 소리"))
        // The category alone would list all of it
        assertNull(pacing.match("비디오"))
        assertNull(pacing.match("  "))
    }

    @Test
    fun titlesComeFirst() {
        val (a, b) = SettingsRegistry.all.filter { it.group != null }.groupBy { it.group!! }.toSortedMap().values.filter { it.size > 1 }
        val hits = listOf(
            entry("소리", "지연이 늘 수 있습니다", spec = a[0]), entry("소리", "지연", spec = b[0]), entry("지연 표시", spec = b[1]),
        ).mapNotNull { it.match("지연") }
        assertEquals(listOf(b[0].group, a[0].group), hits.byGroup().map { it.first })
        assertEquals(listOf(b[1], b[0]), hits.byGroup().first().second.map { it.spec })
    }
}

package com.limelight.ui.glass

import android.os.Bundle
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.limelight.R
import com.limelight.ui.tint.EdgeGradientView
import com.limelight.ui.tint.TintDrawable

/**
 * Debug-only preview of the liquid glass components, to compare on a device with the prototype
 * canvas's "공통 요소" board. Not part of release builds.
 */
class GlassPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val edge = intent.getIntExtra("edge", 1)
        val bg = intent.getIntExtra("bg", 0)
        side = intent.getIntExtra("side", 0)
        showAdaptive = intent.getBooleanExtra("adaptive", true)
        setContent { Preview(edge, bg) }
    }
}

/** Debug measuring: 0 both columns get the edge effect, 1 only the left, 2 only the right. */
private var side = 0

/** Debug measuring: false hides the automatic text colour section. */
private var showAdaptive = true

private val iconIds = R.drawable::class.java.fields
    .filter { it.name.startsWith("gl_ic_") }
    .sortedBy { it.name }
    .map { it.name.removePrefix("gl_ic_") to it.getInt(null) }

/** A light picture, like bright cover art, to check the automatic text colour. */
@Composable
private fun BrightWallpaper() {
    Box(Modifier.fillMaxSize().background(Color(0xFFF2F2F4))) {
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFFFFE7A8), Color.Transparent), center = androidx.compose.ui.geometry.Offset(400f, 300f), radius = 1400f)))
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFFB9DCFF), Color.Transparent), center = androidx.compose.ui.geometry.Offset(2600f, 1500f), radius = 1600f)))
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.Transparent, Color(0x22000000)), start = androidx.compose.ui.geometry.Offset(0f, 0f), end = androidx.compose.ui.geometry.Offset(3500f, 2200f))))
    }
}

/** A sharp high-contrast pattern, to see how glass blurs and bends what is behind it. */
@Composable
private fun SharpWallpaper() {
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xFF2C2C2E))
        val step = 56.dp.toPx()
        var i = -size.height
        while (i < size.width) {
            drawLine(Color(0xFF8E8E93), androidx.compose.ui.geometry.Offset(i, 0f), androidx.compose.ui.geometry.Offset(i + size.height, size.height), strokeWidth = 10.dp.toPx())
            i += step
        }
        val c = 90.dp.toPx()
        for (row in 0..(size.height / c).toInt()) for (col in 0..(size.width / c).toInt()) {
            if ((row + col) % 5 == 0) drawCircle(Color.White, radius = 18.dp.toPx(), center = androidx.compose.ui.geometry.Offset(col * c + c / 2, row * c + c / 2))
        }
    }
}

/** The kit's `.wall-night`: neutral grey radial blobs with a soft white glow, and the moon. */
@Composable
private fun NightWallpaper() {
    // Soft by itself: no live blur. In the app a blurred background is a bitmap blurred once,
    // because every glass element re-draws what lies under it on every frame.
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0xFF111112)))
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF4A4A4E), Color.Transparent), center = androidx.compose.ui.geometry.Offset(80f, 60f), radius = 1100f)))
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF38383C), Color.Transparent), center = androidx.compose.ui.geometry.Offset(2200f, 1100f), radius = 1000f)))
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.30f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(1900f, 300f), radius = 700f)))
    }
    Box(
        Modifier
            .offset(x = 960.dp, y = 96.dp)
            .size(120.dp)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color.White, Color(0xFFD8D8DC))))
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Preview(edgeStart: Int, bgStart: Int) {
    var scope by remember { mutableIntStateOf(1) }
    var toggle by remember { mutableStateOf(true) }
    var slider by remember { mutableFloatStateOf(0.45f) }
    var radio by remember { mutableIntStateOf(1) }
    var dialog by remember { mutableStateOf(false) }
    var bg by remember { mutableIntStateOf(bgStart) }
    var edgeFx by remember { mutableIntStateOf(edgeStart) }

    GlassScreen(wallpaper = { when (bg) { 0 -> SharpWallpaper(); 1 -> NightWallpaper(); else -> BrightWallpaper() } }) {
        Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Left column: buttons, capsule bar, status pieces, menu.
            val leftScroll = rememberScrollState()
            Column(
                Modifier.weight(1f).fillMaxHeight().then(when (if (side == 2) 0 else edgeFx) { 1 -> Modifier.scrollEdgeFade(leftScroll); else -> Modifier }).verticalScroll(leftScroll),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                GlassText("Dalbit 부품 미리보기", GlassType.H1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassText("배경", GlassType.Label)
                    CapsuleBar(selected = bg) {
                        listOf("선명한 무늬", "흐림", "밝음").forEachIndexed { i, t -> CapsuleItem(t, i, bg == i, { bg = i }) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassText("스크롤 가장자리", GlassType.Label)
                    CapsuleBar(selected = edgeFx) {
                        listOf("없음", "흐려짐").forEachIndexed { i, t -> CapsuleItem(t, i, edgeFx == i, { edgeFx = i }) }
                    }
                }
                SectionHeader("둥근 버튼 · 글래스")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(R.drawable.gl_ic_back, "뒤로", {}, size = 52.dp, iconSize = 24.dp)
                    GlassIconButton(R.drawable.gl_ic_search, "검색", {})
                    GlassIconButton(R.drawable.gl_ic_more_v, "메뉴", {}, size = 44.dp)
                    GlassIconButton(R.drawable.gl_ic_plus, "PC 추가", {}, size = 60.dp, iconSize = 28.dp)
                    GlassIconButton(R.drawable.gl_ic_moon, "절전", {}, tone = ButtonTone.Warn)
                }
                SectionHeader("알약 버튼")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassPill("세션 계속", {}, icon = R.drawable.gl_ic_play, tone = ButtonTone.Accent, large = true)
                    GlassPill("깨우기", {}, icon = R.drawable.gl_ic_power, tone = ButtonTone.Ok, large = true)
                    GlassPill("다른 앱 설정 가져오기", {}, icon = R.drawable.gl_ic_copy)
                    GlassPill("모두 초기화", {}, tone = ButtonTone.Danger)
                    GlassPill("취소", {}, tone = ButtonTone.Ghost)
                    GlassPill("글래스", {}, tone = ButtonTone.Glass)
                }
                if (showAdaptive) {
                SectionHeader("자동 글자색 (배경을 \"밝음\"으로 바꿔 보기)")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(R.drawable.gl_ic_back, "뒤로", {}, adaptive = true)
                    GlassIconButton(R.drawable.gl_ic_search, "검색", {}, adaptive = true)
                    GlassPill("앱 세부정보", {}, icon = R.drawable.gl_ic_info, tone = ButtonTone.Glass, adaptive = true)
                }
                GlassPanel(shape = GlassShapes.Card, kind = GlassKind.Plain, luminance = rememberGlassLuminance(), surfaceModifier = Modifier.padding(20.dp)) {
                    GlassText("커버아트 위 카드", GlassType.H3)
                    GlassText("밝은 그림 위에서는 글래스가 밝아지고 글자가 검게 바뀝니다.", GlassType.Body)
                }
                }
                SectionHeader("범위 캡슐 (4dp 안쪽 강조)")
                CapsuleBar(selected = scope) {
                    listOf("전역" to "모든 PC", "PC" to "Jipmupkin", "앱" to "Steam").forEachIndexed { i, (c, t) ->
                        if (i > 0) GlassIcon(R.drawable.gl_ic_chev, 16.dp, Color.White.copy(alpha = 0.45f), Modifier.padding(horizontal = 2.dp))
                        CapsuleItem(t, i, scope == i, { scope = i }, caption = c)
                    }
                }
                SectionHeader("배지 · 상태 점")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassBadge("전역 따름")
                    GlassBadge("디스플레이 프리셋", BadgeTone.Ok)
                    GlassBadge("이 앱에서 변경", BadgeTone.Accent)
                    GlassBadge("이 PC: Jipmupkin", BadgeTone.Teal)
                    GlassBadge("다시 연결", BadgeTone.Warn)
                    GlassBadge("오류", BadgeTone.Danger)
                    StatusDot(DotTone.Online, Modifier.align(Alignment.CenterVertically))
                    StatusDot(DotTone.Warn, Modifier.align(Alignment.CenterVertically))
                    StatusDot(DotTone.Offline, Modifier.align(Alignment.CenterVertically))
                }
                SectionHeader("메뉴")
                GlassMenu(Modifier.width(320.dp)) {
                    GlassMenuTitle("Steam", R.drawable.gl_ic_steam)
                    GlassMenuItem("세션 계속", {}, R.drawable.gl_ic_play)
                    GlassMenuItem("이 앱의 스트리밍 설정", {}, R.drawable.gl_ic_sliders, end = "사용자 설정 1개")
                    GlassMenuSeparator()
                    GlassMenuItem("세션 종료", {}, R.drawable.gl_ic_power, danger = true)
                }
                GlassPill("대화상자 열기", { dialog = true }, tone = ButtonTone.Glass)
            }

            // Right column: settings rows, controls, field, View tint pieces, icons.
            val rightScroll = rememberScrollState()
            val inset = 20.dp
            val rowShape = GlassShapes.Panel.inner(inset)
            // GlassPanel: the toggles, slider and capsule in here refract the panel, not the wallpaper.
            GlassPanel(
                Modifier.weight(1.2f).fillMaxHeight(),
                surfaceModifier = Modifier
                    .clip(GlassShapes.Panel)
                    .then(when (if (side == 1) 0 else edgeFx) { 1 -> Modifier.scrollEdgeFade(rightScroll); else -> Modifier })
                    .verticalScroll(rightScroll)
                    .padding(inset),
            ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader("설정 줄")
                SettingRow("해상도", badge = "디스플레이 프리셋", badgeTone = BadgeTone.Ok, sub = "지금 내부망 · 내부망 균형 프리셋", value = "3840×2160", onClick = {}, shape = rowShape) {
                    GlassText("프리셋에서 바꾸기", GlassType.Small, color = GlassColors.Accent2)
                }
                SettingRow("HDR", badge = "이 앱에서 변경", badgeTone = BadgeTone.Accent, value = "켜짐", onClick = {}, shape = rowShape) {
                    GlassIconButton(R.drawable.gl_ic_reset, "되돌리기", {}, size = 44.dp, tone = ButtonTone.Fill2, iconSize = 18.dp)
                }
                SettingRow("PC에서 소리 재생", sub = "전역 따름", shape = rowShape) { GlassToggle(toggle, { toggle = it }) }
                GlassCard(Modifier.fillMaxWidth().padding(top = 4.dp), shape = rowShape) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        GlassText("비트레이트 · ${(slider * 150).toInt()} Mbps", GlassType.H3)
                        GlassSlider(slider, { slider = it })
                        listOf("스테레오", "5.1 서라운드", "7.1 서라운드").forEachIndexed { i, t ->
                            Row(
                                Modifier.fillMaxWidth().height(52.dp).pressable({ radio = i }).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) { GlassRadio(radio == i); GlassText(t, GlassType.Row) }
                        }
                    }
                }
                GlassFieldBox(Modifier.fillMaxWidth(), focused = true) {
                    GlassIcon(R.drawable.gl_ic_search, 18.dp, GlassColors.T2)
                    GlassText("지연", GlassType.Row)
                }
                SectionHeader("스트리밍 위 (View): 틴트 · 가장자리 그라데이션")
                Box(Modifier.fillMaxWidth().height(160.dp).clip(GlassShapes.Card).background(Brush.verticalGradient(listOf(Color(0xFF5D7FA8), Color(0xFF9FB6CC), Color(0xFF4A4038)))))
                {
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                addView(EdgeGradientView(ctx).apply { edge = EdgeGradientView.Edge.BOTTOM }, FrameLayout.LayoutParams(-1, -1))
                                val d = ctx.resources.displayMetrics.density
                                listOf(-1f to "연결 끊기", 24f to "자이로 조준").forEachIndexed { i, (r, t) ->
                                    addView(TextView(ctx).apply {
                                        text = t
                                        setTextColor(0xFFFFFFFF.toInt())
                                        textSize = 14f
                                        gravity = android.view.Gravity.CENTER
                                        background = TintDrawable.create(ctx, r, 0xB81E1E1E.toInt())
                                    }, FrameLayout.LayoutParams((140 * d).toInt(), ((if (r < 0) 44 else 90) * d).toInt()).apply {
                                        leftMargin = ((24 + i * 160) * d).toInt()
                                        topMargin = ((if (r < 0) 96 else 50) * d).toInt()
                                    })
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                SectionHeader("아이콘 ${iconIds.size}개")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    iconIds.forEach { (_, id) -> GlassIcon(id, 24.dp) }
                }
            }
            }
        }

        if (dialog) {
            GlassScrim({ dialog = false }) {
                GlassDialogCard(Modifier.width(500.dp)) {
                    GlassText("세션을 종료할까요?", GlassType.H2)
                    GlassText("Steam이 PC에서 종료됩니다. 저장하지 않은 진행은 사라질 수 있어요.", GlassType.Body)
                    DialogActions {
                        GlassPill("취소", { dialog = false }, tone = ButtonTone.Ghost)
                        GlassPill("연결만 끊기", { dialog = false })
                        GlassPill("세션 종료", { dialog = false }, tone = ButtonTone.Danger)
                    }
                }
            }
        }
    }
}

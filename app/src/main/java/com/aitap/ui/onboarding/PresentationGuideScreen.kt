package com.aitap.ui.onboarding

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aitap.ui.theme.AitapLogo
import kotlinx.coroutines.launch

private const val GUIDE_PAGE_COUNT = 5

private data class GuidePoint(
    val icon: ImageVector,
    val title: String,
    val text: String
)

private data class GuideSpec(
    val eyebrow: String,
    val title: String,
    val body: String,
    val points: List<GuidePoint>,
    val accent: Color,
    val container: Color
)

/**
 * Guida di presentazione di Aitap (Material 3 Expressive).
 *
 * Cinque pagine illustrate raccontano il gesto, il Mind Space, lo scanner
 * QR/barcode e il controllo dei dati. L'ultimo passaggio apre
 * [AiAssistantSetupScreen] dove l'utente sceglie l'assistente AI (Gemini Nano,
 * LLM locale, LLM via API oppure Solo QR/barcode). Al termine la guida salva
 * la scelta e marca l'onboarding come completato.
 */
@Composable
fun PresentationGuideScreen(onFinished: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { GUIDE_PAGE_COUNT })
    var showSetup by rememberSaveable { mutableStateOf(false) }

    val pageAccent = when (pagerState.currentPage) {
        0 -> cs.primary
        1 -> cs.tertiary
        2 -> cs.primary
        3 -> cs.tertiary
        else -> cs.primary
    }
    val animatedAccent by animateColorAsState(pageAccent, label = "guide_accent")

    AnimatedContent(
        targetState = showSetup,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 6 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith
                    (slideOutHorizontally { it / 4 } + fadeOut())
            }
        },
        label = "guide_step"
    ) { inSetup ->
        if (inSetup) {
            AiAssistantSetupScreen(
                onboarding = true,
                onBack = { showSetup = false },
                onCompleted = onFinished
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(cs.surface)
            ) {
                // Sfondo ambientale: aloni tonali che seguono la pagina.
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = animatedAccent.copy(alpha = 0.07f),
                        radius = size.width * 0.65f,
                        center = Offset(size.width * 0.95f, size.height * 0.08f)
                    )
                    drawCircle(
                        color = cs.tertiary.copy(alpha = 0.05f),
                        radius = size.width * 0.5f,
                        center = Offset(size.width * 0.05f, size.height * 0.92f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    GuideTopBar(onSkip = { showSetup = true })

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.weight(1f),
                        pageSpacing = 12.dp
                    ) { page ->
                        IntroPage(
                            page = page,
                            onOpenAccessibility = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        )
                    }

                    GuideFooter(
                        currentPage = pagerState.currentPage,
                        pageCount = GUIDE_PAGE_COUNT,
                        accent = animatedAccent,
                        onNext = {
                            scope.launch {
                                val current = pagerState.currentPage
                                if (current < GUIDE_PAGE_COUNT - 1) {
                                    pagerState.animateScrollToPage(current + 1)
                                } else {
                                    showSetup = true
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideTopBar(onSkip: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AitapLogo(size = 38.dp, shadowElevation = 2.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "Aitap",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = cs.onSurface
        )
        Spacer(modifier = Modifier.weight(1f))
        TextButton(onClick = onSkip) {
            Text(
                text = "Salta",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GuideFooter(
    currentPage: Int,
    pageCount: Int,
    accent: Color,
    onNext: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 6.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(pageCount) { index ->
                val selected = index == currentPage
                val width by animateDpAsState(
                    targetValue = if (selected) 28.dp else 8.dp,
                    label = "dot_width"
                )
                val color by animateColorAsState(
                    targetValue = if (selected) accent else cs.outlineVariant,
                    label = "dot_color"
                )
                Box(
                    modifier = Modifier
                        .size(width = width, height = 8.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        val isLast = currentPage == pageCount - 1
        Button(
            onClick = onNext,
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = cs.primary,
                contentColor = cs.onPrimary
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text(
                text = if (isLast) "Scegli l'assistente" else "Avanti",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isLast) Icons.Rounded.AutoAwesome else Icons.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun IntroPage(
    page: Int,
    onOpenAccessibility: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val spec = guideSpecFor(page, cs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        IllustrationStage(accent = spec.accent, container = spec.container) {
            when (page) {
                0 -> WelcomeIllustration()
                1 -> DoubleTapIllustration()
                2 -> MindSpaceIllustration()
                3 -> QrScanIllustration()
                else -> PrivacyIllustration()
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = spec.eyebrow,
            style = MaterialTheme.typography.labelLarge.copy(
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold
            ),
            color = spec.accent
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = spec.title,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 31.sp,
                lineHeight = 36.sp
            ),
            color = cs.onSurface
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = spec.body,
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
            color = cs.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            spec.points.forEach { point ->
                GuidePointRow(point = point, accent = spec.accent)
            }
        }
        if (page == 1) {
            Spacer(modifier = Modifier.height(16.dp))
            val shape = RoundedCornerShape(22.dp)
            Surface(
                shape = shape,
                color = cs.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .clickable(onClick = onOpenAccessibility)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Apri Accessibilità",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface
                        )
                        Text(
                            text = "Impostazioni > Accessibilità > Aitap",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun GuidePointRow(point: GuidePoint, accent: Color) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(accent.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = point.icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = point.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = cs.onSurface
            )
            Text(
                text = point.text,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                color = cs.onSurfaceVariant
            )
        }
    }
}

private fun guideSpecFor(page: Int, cs: ColorScheme): GuideSpec = when (page) {
    0 -> GuideSpec(
        eyebrow = "BENVENUTO",
        title = "La tua memoria visiva, senza sforzo.",
        body = "Aitap trasforma ciò che vedi in ricordi ordinati: cattura lo schermo con un gesto, lascia che l'AI estragga solo ciò che conta e ritrova tutto quando ti serve.",
        points = listOf(
            GuidePoint(Icons.Rounded.TouchApp, "Un gesto naturale", "Doppio tap sul retro, in qualsiasi app"),
            GuidePoint(Icons.Rounded.AutoAwesome, "Solo l'essenziale", "Riassunti, date, link e promemoria"),
            GuidePoint(Icons.Rounded.CollectionsBookmark, "Raccolte intelligenti", "Il Mind Space ordina ogni contenuto")
        ),
        accent = cs.primary,
        container = cs.primaryContainer
    )
    1 -> GuideSpec(
        eyebrow = "IL GESTO",
        title = "Doppio tap sul retro.",
        body = "Batti due volte il retro del telefono mentre guardi un'app: Aitap fotografa lo schermo in silenzio. Per farlo ha bisogno del servizio di accessibilità.",
        points = listOf(
            GuidePoint(Icons.Rounded.Accessibility, "Accessibilità", "Legge lo schermo e rileva il gesto"),
            GuidePoint(Icons.Rounded.CameraAlt, "Fotocamera", "Serve per lo scanner QR e i codici a barre"),
            GuidePoint(Icons.Rounded.NotificationsOff, "Nessuna notifica fissa", "Resta in ascolto senza ingombrare")
        ),
        accent = cs.tertiary,
        container = cs.tertiaryContainer
    )
    2 -> GuideSpec(
        eyebrow = "MIND SPACE",
        title = "Ordine al posto del caos.",
        body = "Aitap scarta barre di stato, pulsanti e pubblicità. Nel Mind Space trovi solo il contenuto utile, già diviso in categorie e raccolte.",
        points = listOf(
            GuidePoint(Icons.Rounded.AutoAwesome, "Riassunti chiari", "Punti chiave al posto di screenshot illeggibili"),
            GuidePoint(Icons.Rounded.CalendarMonth, "Eventi e promemoria", "Date e scadenze pronte per il calendario"),
            GuidePoint(Icons.Rounded.CollectionsBookmark, "Ricerca per raccolte", "Trova tutto per categoria o contenuto")
        ),
        accent = cs.primary,
        container = cs.secondaryContainer
    )
    3 -> GuideSpec(
        eyebrow = "QR E BARCODE",
        title = "Un gesto, anche per i codici.",
        body = "Dalla schermata Home, o in qualsiasi momento con la modalità Solo QR, il doppio tap apre lo scanner. Inquadra il codice e scegli cosa fare del risultato.",
        points = listOf(
            GuidePoint(Icons.Rounded.QrCodeScanner, "Lettura rapida", "QR e codici a barre, senza salvare scatti"),
            GuidePoint(Icons.Rounded.Bolt, "Azioni immediate", "Apri, copia o cerca il contenuto"),
            GuidePoint(Icons.Rounded.CheckCircle, "Sempre disponibile", "Anche senza alcun motore AI attivo")
        ),
        accent = cs.tertiary,
        container = cs.tertiaryContainer
    )
    else -> GuideSpec(
        eyebrow = "PRIVACY E CONTROLLO",
        title = "Decidi tu dove lavora l'AI.",
        body = "Elabora tutto sul telefono con Gemini Nano, usa un modello locale sulla tua rete o collega un provider via API. La ricerca web per Gemini Nano è disattivata di default.",
        points = listOf(
            GuidePoint(Icons.Rounded.Memory, "Sul dispositivo", "Gemini Nano non invia i contenuti altrove"),
            GuidePoint(Icons.Rounded.Computer, "Sulla tua rete", "Un LLM locale compatibile OpenAI, senza cloud"),
            GuidePoint(Icons.Rounded.Lock, "Solo se lo attivi", "Ricerca web opzionale e chiavi cifrate nel Keystore")
        ),
        accent = cs.primary,
        container = cs.primaryContainer
    )
}

// ---------------------------------------------------------------------------
// Palcoscenico e illustrazioni disegnate in Compose (Canvas + forme + icone)
// ---------------------------------------------------------------------------

@Composable
private fun IllustrationStage(
    accent: Color,
    container: Color,
    content: @Composable BoxScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(300.dp)
            .clip(RoundedCornerShape(40.dp))
            .background(Brush.linearGradient(listOf(container, cs.surface)))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(size.width * 0.18f, size.height * 0.12f),
                    radius = size.width * 0.62f
                ),
                radius = size.width * 0.62f,
                center = Offset(size.width * 0.18f, size.height * 0.12f)
            )
        }
        content()
    }
}

@Composable
private fun PlaceholderLine(
    widthFraction: Float,
    color: Color,
    height: androidx.compose.ui.unit.Dp = 7.dp
) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun BoxScope.WelcomeIllustration() {
    val cs = MaterialTheme.colorScheme

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            color = cs.primary.copy(alpha = 0.14f),
            radius = size.minDimension * 0.4f,
            center = Offset(size.width * 0.82f, size.height * 0.18f)
        )
        drawCircle(
            color = cs.tertiary.copy(alpha = 0.12f),
            radius = size.minDimension * 0.3f,
            center = Offset(size.width * 0.1f, size.height * 0.86f)
        )
        val step = 16.dp.toPx()
        val dot = 1.8.dp.toPx()
        for (i in 0..4) {
            for (j in 0..2) {
                drawCircle(
                    color = cs.onSurface.copy(alpha = 0.14f),
                    radius = dot,
                    center = Offset(
                        size.width - 24.dp.toPx() - i * step,
                        size.height - 22.dp.toPx() - j * step
                    )
                )
            }
        }
    }

    // Card evento sullo sfondo, leggermente ruotata.
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 26.dp, top = 32.dp)
            .size(width = 148.dp, height = 188.dp)
            .graphicsLayer { rotationZ = -7f }
            .shadow(6.dp, RoundedCornerShape(26.dp))
            .clip(RoundedCornerShape(26.dp))
            .background(cs.tertiaryContainer)
            .padding(16.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.tertiary.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = cs.onTertiaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            PlaceholderLine(0.82f, cs.onTertiaryContainer.copy(alpha = 0.55f), 9.dp)
            Spacer(modifier = Modifier.height(8.dp))
            PlaceholderLine(0.55f, cs.onTertiaryContainer.copy(alpha = 0.28f))
            Spacer(modifier = Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(cs.onTertiaryContainer.copy(alpha = 0.12f))
            )
        }
    }

    // Card nota in alto a destra.
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(end = 22.dp, top = 22.dp)
            .size(width = 144.dp, height = 152.dp)
            .graphicsLayer { rotationZ = 6f }
            .shadow(6.dp, RoundedCornerShape(26.dp))
            .clip(RoundedCornerShape(26.dp))
            .background(cs.secondaryContainer)
            .padding(16.dp)
    ) {
        Column {
            Icon(
                imageVector = Icons.Rounded.Notes,
                contentDescription = null,
                tint = cs.onSecondaryContainer,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            PlaceholderLine(0.9f, cs.onSecondaryContainer.copy(alpha = 0.32f), 8.dp)
            Spacer(modifier = Modifier.height(8.dp))
            PlaceholderLine(0.82f, cs.onSecondaryContainer.copy(alpha = 0.26f), 8.dp)
            Spacer(modifier = Modifier.height(8.dp))
            PlaceholderLine(0.58f, cs.onSecondaryContainer.copy(alpha = 0.2f), 8.dp)
        }
    }

    // Card in primo piano: anteprima + riassunto pulito.
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 18.dp)
            .size(width = 214.dp, height = 150.dp)
            .graphicsLayer { rotationZ = -2f }
            .shadow(14.dp, RoundedCornerShape(30.dp))
            .clip(RoundedCornerShape(30.dp))
            .background(cs.surface)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(listOf(cs.primaryContainer, cs.secondaryContainer))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Riassunto",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface
                )
                Spacer(modifier = Modifier.height(7.dp))
                PlaceholderLine(0.92f, cs.onSurface.copy(alpha = 0.17f), 7.dp)
                Spacer(modifier = Modifier.height(6.dp))
                PlaceholderLine(0.66f, cs.onSurface.copy(alpha = 0.12f), 7.dp)
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(2) { index ->
                        Box(
                            modifier = Modifier
                                .size(width = 26.dp, height = 13.dp)
                                .clip(CircleShape)
                                .background(if (index == 0) cs.primaryContainer else cs.secondaryContainer)
                        )
                    }
                }
            }
        }
    }

    // Badge AI agganciato alla card principale.
    Box(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 30.dp, bottom = 116.dp)
            .size(50.dp)
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(cs.primary),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = cs.onPrimary,
            modifier = Modifier.size(25.dp)
        )
    }
}

@Composable
private fun BoxScope.DoubleTapIllustration() {
    val cs = MaterialTheme.colorScheme

    Canvas(modifier = Modifier.fillMaxSize()) {
        // Onde del doppio tap sul retro.
        val rippleCenter = Offset(size.width * 0.66f, size.height * 0.4f)
        val radii = listOf(0.13f to 0.30f, 0.23f to 0.20f, 0.33f to 0.12f, 0.43f to 0.07f)
        radii.forEach { (fraction, alpha) ->
            drawCircle(
                color = cs.tertiary.copy(alpha = alpha),
                radius = size.minDimension * fraction,
                center = rippleCenter,
                style = Stroke(width = 3.dp.toPx())
            )
        }
        drawCircle(
            color = cs.tertiary.copy(alpha = 0.12f),
            radius = size.minDimension * 0.42f,
            center = Offset(size.width * 0.18f, size.height * 0.16f)
        )
        // Piccoli trattini espressivi attorno al punto di tap.
        val sparkColor = cs.tertiary.copy(alpha = 0.55f)
        val p = rippleCenter
        drawLine(sparkColor, Offset(p.x + 56.dp.toPx(), p.y - 46.dp.toPx()), Offset(p.x + 68.dp.toPx(), p.y - 58.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        drawLine(sparkColor, Offset(p.x + 66.dp.toPx(), p.y - 24.dp.toPx()), Offset(p.x + 82.dp.toPx(), p.y - 26.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        drawLine(sparkColor, Offset(p.x + 42.dp.toPx(), p.y - 62.dp.toPx()), Offset(p.x + 46.dp.toPx(), p.y - 76.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    }

    // Telefono inclinato con un'app aperta.
    Box(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .padding(start = 48.dp)
            .size(width = 132.dp, height = 226.dp)
            .graphicsLayer { rotationZ = -8f }
            .shadow(16.dp, RoundedCornerShape(32.dp))
            .clip(RoundedCornerShape(32.dp))
            .background(cs.onSurface)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.verticalGradient(listOf(cs.primaryContainer, cs.surfaceContainerLow))
                )
                .padding(12.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(cs.primary.copy(alpha = 0.3f))
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 32.dp, height = 15.dp)
                            .clip(CircleShape)
                            .background(cs.onSurface.copy(alpha = 0.12f))
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.surface.copy(alpha = 0.85f))
                        .padding(10.dp)
                ) {
                    Column {
                        PlaceholderLine(0.72f, cs.onSurface.copy(alpha = 0.24f), 7.dp)
                        Spacer(modifier = Modifier.height(6.dp))
                        PlaceholderLine(0.46f, cs.onSurface.copy(alpha = 0.14f), 6.dp)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.primary.copy(alpha = 0.85f))
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.tertiaryContainer)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.surface.copy(alpha = 0.65f))
                )
            }
        }
    }

    // Badge del gesto sul retro del telefono.
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .offset(x = (-4).dp, y = (-54).dp)
            .size(62.dp)
            .shadow(10.dp, CircleShape)
            .clip(CircleShape)
            .background(cs.tertiary),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.TouchApp,
            contentDescription = null,
            tint = cs.onTertiary,
            modifier = Modifier.size(30.dp)
        )
    }

    // Etichetta "Doppio tap".
    Row(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 32.dp, end = 22.dp)
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(cs.surface)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.TouchApp,
            contentDescription = null,
            tint = cs.tertiary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Doppio tap",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface
        )
    }

    // Etichetta di conferma cattura.
    Row(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 22.dp, bottom = 26.dp)
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(cs.surface)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Catturato",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface
        )
    }
}

@Composable
private fun BoxScope.MindSpaceIllustration() {
    val cs = MaterialTheme.colorScheme

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            color = cs.secondary.copy(alpha = 0.28f),
            radius = size.width * 0.3f,
            center = Offset(size.width * 0.86f, size.height * 0.18f)
        )
        drawCircle(
            color = cs.primary.copy(alpha = 0.12f),
            radius = size.width * 0.34f,
            center = Offset(size.width * 0.08f, size.height * 0.82f)
        )

        // Rumore dell'interfaccia in alto a destra (barre sbiadite).
        val noise = cs.onSurface.copy(alpha = 0.22f)
        val barH = 5.dp.toPx()
        val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        drawRoundRect(noise, Offset(size.width * 0.79f, size.height * 0.07f), Size(size.width * 0.13f, barH), radius)
        drawRoundRect(noise.copy(alpha = 0.65f), Offset(size.width * 0.86f, size.height * 0.115f), Size(size.width * 0.09f, barH), radius)
        drawRoundRect(noise.copy(alpha = 0.5f), Offset(size.width * 0.73f, size.height * 0.15f), Size(size.width * 0.1f, barH), radius)

        // Scia tratteggiata che porta il contenuto filtrato nella card.
        val path = Path().apply {
            moveTo(size.width * 0.9f, size.height * 0.185f)
            cubicTo(
                size.width * 0.84f, size.height * 0.3f,
                size.width * 0.76f, size.height * 0.22f,
                size.width * 0.7f, size.height * 0.31f
            )
        }
        drawPath(
            path = path,
            color = cs.primary.copy(alpha = 0.55f),
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 9f), 0f)
            )
        )
        drawCircle(cs.primary.copy(alpha = 0.7f), radius = 3.5.dp.toPx(), center = Offset(size.width * 0.7f, size.height * 0.31f))
    }

    // Etichetta del filtro.
    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 18.dp, top = 24.dp)
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(cs.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Solo l'essenziale",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = cs.onSurface
        )
    }

    // Mock del Mind Space.
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .padding(start = 38.dp, end = 18.dp, top = 66.dp, bottom = 16.dp)
            .fillMaxSize()
            .shadow(14.dp, RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .background(cs.surface)
            .padding(15.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Mind Space",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f)
                )
                repeat(3) { index ->
                    Box(
                        modifier = Modifier
                            .padding(start = 5.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (index == 0) cs.primary else cs.outlineVariant)
                    )
                }
            }
            Spacer(modifier = Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CollectionPill("Eventi", Icons.Rounded.CalendarMonth, cs.primary, cs.onPrimary)
                CollectionPill("Lavoro", Icons.Rounded.Work, cs.secondaryContainer, cs.onSecondaryContainer)
                CollectionPill("Note", Icons.Rounded.Notes, cs.tertiaryContainer, cs.onTertiaryContainer)
            }
            Spacer(modifier = Modifier.height(11.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cs.surfaceContainerHigh)
                    .padding(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(cs.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Event,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "15:45 · Riunione",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface
                    )
                    Text(
                        text = "Oggi · Via Roma 12",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(cs.primary)
                )
                Spacer(modifier = Modifier.width(8.dp))
                PlaceholderLine(0.7f, cs.onSurface.copy(alpha = 0.16f), 7.dp)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(cs.tertiary)
                )
                Spacer(modifier = Modifier.width(8.dp))
                PlaceholderLine(0.5f, cs.onSurface.copy(alpha = 0.12f), 7.dp)
            }
        }
    }
}

@Composable
private fun CollectionPill(
    label: String,
    icon: ImageVector,
    container: Color,
    content: Color
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = content
        )
    }
}

@Composable
private fun BoxScope.QrScanIllustration() {
    val cs = MaterialTheme.colorScheme

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            color = cs.tertiary.copy(alpha = 0.14f),
            radius = size.width * 0.32f,
            center = Offset(size.width * 0.86f, size.height * 0.15f)
        )
        drawCircle(
            color = cs.secondary.copy(alpha = 0.16f),
            radius = size.width * 0.26f,
            center = Offset(size.width * 0.1f, size.height * 0.86f)
        )

        // Cornice di scansione: quattro angoli arrotondati.
        val cx = size.width / 2f
        val cy = size.height / 2f - 8.dp.toPx()
        val half = 80.dp.toPx()
        val len = 26.dp.toPx()
        val sw = 6.dp.toPx()
        val accent = cs.primary

        drawLine(accent, Offset(cx - half, cy - half + len), Offset(cx - half, cy - half), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(accent, Offset(cx - half, cy - half), Offset(cx - half + len, cy - half), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(accent, Offset(cx + half, cy - half + len), Offset(cx + half, cy - half), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(accent, Offset(cx + half, cy - half), Offset(cx + half - len, cy - half), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(accent, Offset(cx - half, cy + half - len), Offset(cx - half, cy + half), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(accent, Offset(cx - half, cy + half), Offset(cx - half + len, cy + half), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(accent, Offset(cx + half, cy + half - len), Offset(cx + half, cy + half), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(accent, Offset(cx + half, cy + half), Offset(cx + half - len, cy + half), strokeWidth = sw, cap = StrokeCap.Round)
    }

    // Tessera QR con linea di scansione.
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .offset(y = (-8).dp)
            .size(124.dp)
            .shadow(12.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(cs.surface)
            .padding(17.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawQrPattern(cs.onSurface, cs.primary)
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = 8.dp)
                .fillMaxWidth()
                .height(2.5.dp)
                .clip(CircleShape)
                .background(
                    Brush.horizontalGradient(listOf(Color.Transparent, cs.primary, Color.Transparent))
                )
        )
    }

    // Chip superiori e azioni rapide.
    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 20.dp, top = 26.dp)
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(cs.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.QrCodeScanner,
            contentDescription = null,
            tint = cs.tertiary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "QR / Barcode",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface
        )
    }

    Row(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 22.dp, bottom = 24.dp)
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(cs.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Link,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Apri link",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface
        )
    }

    Row(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 22.dp, bottom = 24.dp)
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(cs.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = null,
            tint = cs.tertiary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Copia",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface
        )
    }
}

private fun DrawScope.drawQrPattern(color: Color, accent: Color) {
    val n = 9
    val cell = size.minDimension / n
    val moduleSize = cell * 0.78f
    val inset = (cell - moduleSize) / 2f
    val radius = CornerRadius(cell * 0.18f, cell * 0.18f)

    for (y in 0 until n) {
        for (x in 0 until n) {
            val finder = (x in 0..2 && y in 0..2) ||
                (x in 6..8 && y in 0..2) ||
                (x in 0..2 && y in 6..8)
            val draw = if (finder) {
                val lx = if (x in 6..8) x - 6 else x
                val ly = if (y in 6..8) y - 6 else y
                lx == 0 || lx == 2 || ly == 0 || ly == 2 || (lx == 1 && ly == 1)
            } else {
                ((x * 5 + y * 3 + x * y) % 7 == 0) ||
                    ((x + y) % 4 == 1 && x != 4 && y != 4)
            }
            if (draw) {
                val moduleColor = if (!finder && (x == 4 || y == 4) && ((x + y) % 2 == 0)) {
                    accent
                } else {
                    color
                }
                drawRoundRect(
                    color = moduleColor,
                    topLeft = Offset(x * cell + inset, y * cell + inset),
                    size = Size(moduleSize, moduleSize),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
private fun BoxScope.PrivacyIllustration() {
    val cs = MaterialTheme.colorScheme

    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height * 0.5f)

        // Orbita tratteggiata attorno allo scudo centrale.
        drawCircle(
            color = cs.primary.copy(alpha = 0.12f),
            radius = size.width * 0.3f,
            center = center
        )
        drawCircle(
            color = cs.primary.copy(alpha = 0.3f),
            radius = size.width * 0.3f,
            center = center,
            style = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)
            )
        )

        // Collegamenti ai quattro nodi.
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 7f), 0f)
        val nodes = listOf(
            Offset(size.width * 0.19f, size.height * 0.15f),
            Offset(size.width * 0.84f, size.height * 0.18f),
            Offset(size.width * 0.86f, size.height * 0.86f),
            Offset(size.width * 0.19f, size.height * 0.86f)
        )
        nodes.forEach { target ->
            drawLine(
                color = cs.outline.copy(alpha = 0.45f),
                start = center,
                end = target,
                strokeWidth = 2.dp.toPx(),
                pathEffect = dash,
                cap = StrokeCap.Round
            )
        }
    }

    PrivacyNode(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 16.dp, top = 24.dp),
        icon = Icons.Rounded.Memory,
        label = "On-device",
        container = cs.primaryContainer,
        content = cs.onPrimaryContainer
    )
    PrivacyNode(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(end = 18.dp, top = 38.dp),
        icon = Icons.Rounded.Computer,
        label = "Locale",
        container = cs.secondaryContainer,
        content = cs.onSecondaryContainer
    )
    PrivacyNode(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 22.dp, bottom = 26.dp),
        icon = Icons.Rounded.Cloud,
        label = "API",
        container = cs.tertiaryContainer,
        content = cs.onTertiaryContainer
    )
    PrivacyNode(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 20.dp, bottom = 30.dp),
        icon = Icons.Rounded.Shield,
        label = "Web opt-in",
        container = cs.surfaceContainerHighest,
        content = cs.onSurfaceVariant
    )

    // Scudo centrale.
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .size(108.dp)
            .shadow(14.dp, CircleShape)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(cs.primary, cs.tertiary))),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = null,
            tint = cs.onPrimary,
            modifier = Modifier.size(48.dp)
        )
    }

    // Lucchetto agganciato allo scudo.
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .offset(x = 36.dp, y = 36.dp)
            .size(36.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(cs.surface),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun PrivacyNode(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    container: Color,
    content: Color
) {
    Row(
        modifier = modifier
            .shadow(5.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = content
        )
    }
}

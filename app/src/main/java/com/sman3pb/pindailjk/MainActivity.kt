package com.sman3pb.pindailjk

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Bundle
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Paper = Color(0xFFF4EEE2)
private val Paper2 = Color(0xFFFBF8F1)
private val Ink = Color(0xFF211C15)
private val InkSoft = Color(0xFF6D6355)
private val Line = Color(0xFFD7CEBE)
private val Red = Color(0xFFC03B21)
private val RedDark = Color(0xFFA42F18)
private val Green = Color(0xFF2E6A4D)
private val GreenSoft = Color(0xFFE0EBDD)
private val Amber = Color(0xFF8D5A13)
private val AmberSoft = Color(0xFFF3E4C7)
private val Night = Color(0xFF14110D)

private val PindaiColors = lightColorScheme(
    primary = Red,
    onPrimary = Paper2,
    secondary = Green,
    onSecondary = Paper2,
    background = Paper,
    onBackground = Ink,
    surface = Paper2,
    onSurface = Ink,
    surfaceVariant = Paper2,
    onSurfaceVariant = InkSoft,
    outline = Line,
    error = RedDark,
)

enum class Screen { Home, Key, Camera, Processed, Result, Review }

data class SheetResult(
    val id: Long = System.currentTimeMillis(),
    val answers: List<Int?>,
    val pending: List<Int>,
    val crops: Map<Int, Bitmap>,
    val noUjian: String = "",
)

private val defaultKey = listOf(
    1, 0, 2, 3, 1, 2, 1, 0, 4, 2, 1, 3, 0, 2, 4,
    1, 0, 3, 2, 4, 0, 1, 2, 3, 1, 0, 2, 2, 4, 3,
    0, 1, 3, 2, 0,
)

private fun loadKey(context: Context): List<Int> {
    val s = context.getSharedPreferences("pindai_ljk", Context.MODE_PRIVATE).getString("key", null)
    return if (s != null && s.length == 35) s.map { it - '0' } else defaultKey
}

private fun saveKey(context: Context, key: List<Int>) {
    context.getSharedPreferences("pindai_ljk", Context.MODE_PRIVATE)
        .edit().putString("key", key.joinToString("")).apply()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFFF4EEE2.toInt()
        window.navigationBarColor = 0xFFF4EEE2.toInt()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        setContent {
            MaterialTheme(colorScheme = PindaiColors) {
                PindaiApp()
            }
        }
    }
}

@Composable
private fun PindaiApp() {
    val context = LocalContext.current
    var screen by remember { mutableStateOf(Screen.Home) }
    var key by remember { mutableStateOf(loadKey(context)) }
    var results by remember { mutableStateOf(listOf<SheetResult>()) }
    var current by remember { mutableStateOf<SheetResult?>(null) }
    var processedOutcome by remember { mutableStateOf<ReadOutcome.Ok?>(null) }
    var reviewIndex by remember { mutableStateOf(0) }
    var exportCsv by remember { mutableStateOf("") }

    val template = remember {
        context.assets.open("ljk_template.png").use { BitmapFactory.decodeStream(it) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(exportCsv.toByteArray()) }
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Paper) {
        when (screen) {
            Screen.Home -> HomeScreen(
                key = key,
                resultCount = results.size,
                hasLast = current != null,
                onStart = { screen = Screen.Camera },
                onKey = { screen = Screen.Key },
                onLast = { screen = Screen.Result },
                onExport = {
                    exportCsv = buildCsv(results, key)
                    exportLauncher.launch("LJK_rekap.csv")
                },
            )

            Screen.Key -> KeyScreen(
                key = key,
                onKeyChange = {
                    key = it
                    saveKey(context, it)
                },
                onBack = { screen = Screen.Home },
            )

            Screen.Camera -> CameraScreen(
                template = template,
                onBack = { screen = Screen.Home },
                onSuccess = { outcome ->
                    processedOutcome = outcome
                    screen = Screen.Processed
                },
            )

            Screen.Processed -> {
                val outcome = processedOutcome
                if (outcome == null) {
                    screen = Screen.Camera
                } else {
                    ProcessedScreen(
                        bitmap = outcome.canonical,
                        onBack = { screen = Screen.Camera },
                        onRetry = { screen = Screen.Camera },
                        onContinue = {
                            val sheet = SheetResult(
                                answers = outcome.answers,
                                pending = outcome.pending,
                                crops = outcome.crops,
                            )
                            current = sheet
                            results = results + sheet
                            screen = Screen.Result
                        },
                    )
                }
            }

            Screen.Result -> {
                val sheet = current
                if (sheet == null) {
                    screen = Screen.Home
                } else {
                    ResultScreen(
                        sheet = sheet,
                        key = key,
                        onSheetChange = { updated ->
                            current = updated
                            results = results.map { if (it.id == updated.id) updated else it }
                        },
                        onReview = {
                            reviewIndex = 0
                            screen = Screen.Review
                        },
                        onScanNext = { screen = Screen.Camera },
                        onHome = { screen = Screen.Home },
                        onExport = {
                            exportCsv = buildCsv(results, key)
                            exportLauncher.launch("LJK_rekap.csv")
                        },
                    )
                }
            }

            Screen.Review -> {
                val sheet = current
                val q = sheet?.pending?.getOrNull(reviewIndex)
                if (sheet == null || q == null) {
                    screen = Screen.Result
                } else {
                    ReviewScreen(
                        sheet = sheet,
                        question = q,
                        onBack = { screen = Screen.Result },
                        onSave = { option ->
                            val updatedAnswers = sheet.answers.toMutableList().also { it[q - 1] = option }
                            val newPending = sheet.pending - q
                            val updated = sheet.copy(answers = updatedAnswers, pending = newPending)
                            current = updated
                            results = results.map { if (it.id == updated.id) updated else it }
                            if (newPending.isEmpty()) screen = Screen.Result else reviewIndex = 0
                        },
                        onSkip = {
                            if (reviewIndex + 1 < sheet.pending.size) reviewIndex++
                            else screen = Screen.Result
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(
    key: List<Int>,
    resultCount: Int,
    hasLast: Boolean,
    onStart: () -> Unit,
    onKey: () -> Unit,
    onLast: () -> Unit,
    onExport: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .border(1.5.dp, Red, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("L", color = Red, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(10.dp))
            Text("Pindai LJK", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp)
        }

        Spacer(Modifier.height(28.dp))
        Text("UJIAN AKTIF", color = Red, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 2.sp)
        Spacer(Modifier.height(8.dp))
        Text("Seni Budaya", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 34.sp)
        Text("Kelas XII.3 · 35 soal PG", color = InkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))

        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Paper2)
                .border(1.dp, Line, RoundedCornerShape(18.dp))
                .padding(16.dp),
        ) {
            InfoRow("Kunci jawaban", "${key.count { it in 0..4 }} / 35 siap", Green)
            InfoRow("Template", "LJK35-V1", Ink)
            InfoRow("QR posisi", "kanan atas", Ink)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(resultCount.toString(), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 34.sp)
                Text(" / 35 lembar", color = InkSoft, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp, bottom = 5.dp))
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Paper2),
            ) { Text("Mulai pindai  →", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            TextButton(onClick = onKey, modifier = Modifier.fillMaxWidth()) {
                Text("Atur ujian & kunci", color = InkSoft, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Step("01", "Arahkan kamera ke lembar")
            Step("02", "QR terbaca, lembar diluruskan")
            Step("03", "Periksa yang ditandai ragu")
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "Semua data tersimpan di HP ini. Tidak butuh internet.",
            color = InkSoft,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
        if (hasLast) {
            TextButton(onClick = onLast, modifier = Modifier.padding(top = 6.dp)) {
                Text("Lihat hasil terakhir", color = Red, fontWeight = FontWeight.SemiBold)
            }
        }
        if (resultCount > 0) {
            TextButton(onClick = onExport, modifier = Modifier.padding(top = 2.dp)) {
                Text("Ekspor rekap CSV ($resultCount lembar)", color = Red, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = InkSoft, fontSize = 13.sp)
        Text(value, color = valueColor, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Step(number: String, text: String) {
    Column(modifier = Modifier.width(104.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Spacer(Modifier.height(7.dp))
        Text(number, color = Red, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
        Spacer(Modifier.height(4.dp))
        Text(text, color = InkSoft, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun KeyScreen(key: List<Int>, onKeyChange: (List<Int>) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Paper)) {
        SimpleHeader(title = "Kunci jawaban", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp),
        ) {
            items((1..35).toList()) { q ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        q.toString(),
                        modifier = Modifier.width(28.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = InkSoft,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (opt in 0 until 5) {
                            val selected = key[q - 1] == opt
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selected) Red else Paper2)
                                    .border(1.dp, if (selected) Red else Line, RoundedCornerShape(9.dp))
                                    .clickable {
                                        val newKey = key.toMutableList().also { it[q - 1] = opt }
                                        onKeyChange(newKey)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    ('A' + opt).toString(),
                                    color = if (selected) Paper2 else Ink,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleHeader(title: String, onBack: () -> Unit, trailing: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Text("‹", fontSize = 30.sp, color = Ink) }
        Text(
            title,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
        )
        if (trailing != null) {
            Text(trailing, color = InkSoft, fontFamily = FontFamily.Monospace, fontSize = 10.sp, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
        } else {
            Spacer(Modifier.width(40.dp))
        }
    }
}

@Composable
private fun ProcessedScreen(
    bitmap: Bitmap,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        SimpleHeader(title = "Hasil proses", onBack = onBack)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 20.dp, vertical = 6.dp)) {
            Text(
                "LEMBAR SETELAH DILURUSKAN",
                color = Red, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.5.sp,
            )
            Text(
                "Lembar terdeteksi · ${bitmap.width} × ${bitmap.height} px",
                color = InkSoft, fontFamily = FontFamily.Monospace, fontSize = 10.sp,
                modifier = Modifier.padding(top = 5.dp),
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Paper2)
                    .border(1.dp, Line, RoundedCornerShape(14.dp))
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Hasil pelurusan lembar",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
            Text(
                "Kalau gambar belum lurus atau terpotong, tekan Potret ulang.",
                color = InkSoft, fontSize = 12.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Paper2),
            ) { Text("Lanjut baca  →", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth().height(46.dp).padding(top = 6.dp),
                shape = RoundedCornerShape(13.dp),
            ) { Text("Potret ulang", color = Ink, fontSize = 13.sp) }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun ResultScreen(
    sheet: SheetResult,
    key: List<Int>,
    onSheetChange: (SheetResult) -> Unit,
    onReview: () -> Unit,
    onScanNext: () -> Unit,
    onHome: () -> Unit,
    onExport: () -> Unit,
) {
    val pending = sheet.pending
    val yakin = 35 - pending.size
    val benar = sheet.answers.indices.count { sheet.answers[it] != null && sheet.answers[it] == key[it] }
    val final = pending.isEmpty()

    Column(
        modifier = Modifier.fillMaxSize().background(Paper).verticalScroll(rememberScrollState()),
    ) {
        SimpleHeader(title = "Hasil lembar", onBack = onHome, trailing = "${(sheet.id % 35 + 1).toString().padStart(2, '0')} / 35")
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (final) "JAWABAN BENAR" else "JAWABAN YAKIN",
                        color = Red, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.5.sp,
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            if (final) benar.toString() else yakin.toString(),
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 66.sp,
                        )
                        Text(" / 35", color = InkSoft, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp, bottom = 9.dp))
                    }
                }
                if (!final) {
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(AmberSoft).padding(horizontal = 11.dp, vertical = 7.dp),
                    ) { Text("${pending.size} RAGU", color = Amber, fontFamily = FontFamily.Monospace, fontSize = 10.sp) }
                }
            }
            Text(
                if (final) "Skor final: ${(benar * 100f / 35f).toInt()} / 100. Semua ragu sudah dicek."
                else "Skor final muncul setelah ${pending.size} ragu dicek.",
                color = InkSoft, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp),
            )

            OutlinedTextField(
                value = sheet.noUjian,
                onValueChange = { onSheetChange(sheet.copy(noUjian = it)) },
                label = { Text("No. Ujian (opsional)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                shape = RoundedCornerShape(12.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Paper2)
                    .border(1.dp, Line, RoundedCornerShape(16.dp))
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Peta jawaban", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    LegendDot(GreenSoft, Green, "yakin")
                    Spacer(Modifier.width(10.dp))
                    LegendDot(AmberSoft, Amber, "ragu")
                }
                Spacer(Modifier.height(10.dp))
                for (r in 0 until 5) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        for (c in 0 until 7) {
                            val n = r * 7 + c + 1
                            val flagged = pending.contains(n)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (flagged) AmberSoft else GreenSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    n.toString(),
                                    color = if (flagged) Amber else Green,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                    if (r < 4) Spacer(Modifier.height(5.dp))
                }
                if (pending.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Ragu: " + pending.joinToString(", ") { it.toString() },
                        color = InkSoft, fontSize = 11.sp,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            if (!final) {
                Button(
                    onClick = onReview,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Paper2),
                ) { Text("Periksa ${pending.size} ragu  →", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            }
            OutlinedButton(
                onClick = onScanNext,
                modifier = Modifier.fillMaxWidth().height(46.dp).padding(top = 2.dp),
                shape = RoundedCornerShape(13.dp),
            ) { Text("Pindai lembar berikutnya", color = Ink, fontSize = 13.sp) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onExport) { Text("Ekspor CSV", color = Red, fontSize = 12.sp) }
                TextButton(onClick = onHome) { Text("Kembali ke beranda", color = InkSoft, fontSize = 12.sp) }
            }
            Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable
private fun LegendDot(bg: Color, fg: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(bg).border(0.5.dp, fg.copy(alpha = 0.3f), RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(4.dp))
        Text(label, color = InkSoft, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
    }
}

@Composable
private fun ReviewScreen(
    sheet: SheetResult,
    question: Int,
    onBack: () -> Unit,
    onSave: (Int?) -> Unit,
    onSkip: () -> Unit,
) {
    var selected by remember(question) { mutableStateOf(sheet.answers.getOrNull(question - 1)) }
    val crop = sheet.crops[question]
    val index = sheet.pending.indexOf(question)

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        SimpleHeader(title = "Periksa ragu", onBack = onBack, trailing = "${index + 1} / ${sheet.pending.size}")
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Line)) {
                Box(
                    Modifier
                        .fillMaxWidth((index + 1f) / sheet.pending.size.coerceAtLeast(1))
                        .height(3.dp)
                        .background(Red),
                )
            }
            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Paper2)
                    .border(1.dp, Line, RoundedCornerShape(16.dp))
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("NOMOR", color = Red, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.5.sp)
                        Text(question.toString(), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 30.sp)
                    }
                    Box(Modifier.clip(RoundedCornerShape(50)).background(AmberSoft).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text("RAGU", color = Amber, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (crop != null) {
                    Image(
                        bitmap = crop.asImageBitmap(),
                        contentDescription = "Crop jawaban nomor $question",
                        modifier = Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(9.dp)).border(1.dp, Line, RoundedCornerShape(9.dp)),
                        contentScale = ContentScale.Fit,
                    )
                }
                Text(
                    "Sistem belum yakin dengan nomor ini. Pilih jawaban yang benar.",
                    color = InkSoft, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 9.dp),
                )
                Text("JAWABAN SISWA", color = InkSoft, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 15.dp))
                Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    for (opt in 0 until 5) {
                        val isSel = selected == opt
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) Red else Paper)
                                .border(1.dp, if (isSel) Red else Line, RoundedCornerShape(10.dp))
                                .clickable { selected = opt },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                ('A' + opt).toString(),
                                color = if (isSel) Paper2 else Ink,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                            )
                        }
                    }
                }
                Text("Pilihanmu yang dipakai untuk skor.", color = InkSoft, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }

            Spacer(Modifier.height(14.dp))
            Text("ANTREAN RAGU", color = InkSoft, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            sheet.pending.forEach { q ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        q.toString(),
                        modifier = Modifier.width(24.dp),
                        color = if (q == question) Red else Ink,
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(if (q == question) "sedang dicek" else "menunggu", color = InkSoft, fontSize = 12.sp)
                    if (q == question) {
                        Spacer(Modifier.weight(1f))
                        Text("aktif", color = Amber, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onSave(selected) },
                enabled = selected != null,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Paper2, disabledContainerColor = Line, disabledContentColor = InkSoft),
            ) { Text("Simpan & lanjut", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text("Lewati nomor ini", color = InkSoft, fontSize = 12.sp)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun CameraScreen(
    template: Bitmap,
    onBack: () -> Unit,
    onSuccess: (ReadOutcome.Ok) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    var processing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    if (!hasPermission) {
        Column(
            modifier = Modifier.fillMaxSize().background(Night).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Izin kamera diperlukan", color = Paper, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            Spacer(Modifier.height(10.dp))
            Text("Pindai LJK memakai kamera untuk membaca lembar. Tidak ada data yang dikirim ke internet.", color = Paper.copy(alpha = 0.65f), fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("Izinkan kamera") }
            TextButton(onClick = onBack) { Text("Kembali", color = Paper.copy(alpha = 0.7f)) }
        }
        return
    }

    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setTargetResolution(Size(1920, 1440))
            .build()
    }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        val listener = Runnable {
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
            } catch (_: Exception) {
                message = "Kamera tidak bisa dimulai. Tutup lalu coba lagi."
            }
        }
        future.addListener(listener, executor)
        onDispose {
            try { future.get().unbindAll() } catch (_: Exception) { }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Night)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Guide frame
        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 118.dp)) {
            val w = size.width
            val h = size.height
            val len = 28.dp.toPx()
            val color = Color(0xFFF4EEE2).copy(alpha = 0.86f)
            val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            // four corners
            drawLine(color, Offset(0f, len), Offset(0f, 0f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(color, Offset(0f, 0f), Offset(len, 0f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(color, Offset(w - len, 0f), Offset(w, 0f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(color, Offset(w, 0f), Offset(w, len), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(color, Offset(0f, h - len), Offset(0f, h), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(color, Offset(0f, h), Offset(len, h), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(color, Offset(w - len, h), Offset(w, h), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(color, Offset(w, h), Offset(w, h - len), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }

        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(21.dp)).clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) { Text("×", color = Paper, fontSize = 26.sp) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Pindai lembar", color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("SENI BUDAYA · QR DI KANAN ATAS", color = Paper.copy(alpha = 0.55f), fontFamily = FontFamily.Monospace, fontSize = 9.sp, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.size(42.dp))
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Night.copy(alpha = 0.88f)).padding(16.dp),
            ) {
                Column {
                    Text(
                        when {
                            processing -> "Membaca lembar..."
                            message != null -> message!!
                            else -> "Posisikan lembar di dalam bingkai. QR kanan atas harus terlihat."
                        },
                        color = Paper, fontSize = 13.sp, lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            if (!processing) {
                                processing = true
                                message = null
                                val file = File(context.cacheDir, "ljk_scan_${System.currentTimeMillis()}.jpg")
                                val options = ImageCapture.OutputFileOptions.Builder(file).build()
                                imageCapture.takePicture(
                                    options,
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                            scope.launch {
                                                val outcome = withContext(Dispatchers.IO) {
                                                    val bitmap = decodeRotated(file)
                                                    file.delete()
                                                    if (bitmap == null) ReadOutcome.Error("Foto gagal dibaca. Coba potret ulang.")
                                                    else LjkReader.read(bitmap, template)
                                                }
                                                processing = false
                                                when (outcome) {
                                                    is ReadOutcome.Ok -> onSuccess(outcome)
                                                    is ReadOutcome.Error -> message = outcome.message
                                                }
                                            }
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            processing = false
                                            message = "Kamera gagal memotret. Coba lagi."
                                        }
                                    },
                                )
                            }
                        },
                        enabled = !processing,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Paper2, disabledContainerColor = Red.copy(alpha = 0.45f)),
                    ) {
                        if (processing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Paper2, strokeWidth = 2.dp)
                        } else {
                            Text("Potret lembar", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

private fun decodeRotated(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
    while (maxDim / sample > 2600) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    val orientation = try {
        ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        else -> return bmp
    }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
}

private fun buildCsv(results: List<SheetResult>, key: List<Int>): String {
    val sb = StringBuilder("no_ujian,kelas,benar,ragu,nilai\n")
    for (sheet in results) {
        val benar = sheet.answers.indices.count { sheet.answers[it] != null && sheet.answers[it] == key[it] }
        val nilai = if (sheet.pending.isEmpty()) (benar * 100f / 35f).toInt().toString() else ""
        val no = sheet.noUjian.replace(",", " ").replace("\n", " ")
        sb.append(no).append(",XII.3,").append(benar).append(",").append(sheet.pending.size).append(",").append(nilai).append("\n")
    }
    return sb.toString()
}

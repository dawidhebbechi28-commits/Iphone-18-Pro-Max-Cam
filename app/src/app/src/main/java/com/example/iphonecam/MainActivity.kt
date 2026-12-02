package com.example.iphonecam

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.util.Size
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

private const val BASE_W = 120
private const val BASE_H = 160
private const val PHOTO_W = 1080
private const val PHOTO_H = 1440
private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 200f

private val IosYellow = Color(0xFFFFD60A)
private val IosBlack = Color(0xFF000000)
private val IosGlass = Color(0x33FFFFFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = IosBlack, surface = IosBlack)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(IosBlack)
                        .systemBarsPadding()
                ) {
                    CameraRoot()
                }
            }
        }
    }
}

/** Parametry odczytywane przez wątek analizy klatek. */
private class ProcessingParams {
    @Volatile var zoom: Float = 1f
    @Volatile var night: Boolean = false
    @Volatile var front: Boolean = false
}

@Composable
private fun CameraRoot() {
    val context = LocalContext.current
    val permissions = remember {
        buildList {
            add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
    }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(permissions)
    }

    if (granted) {
        CameraScreen()
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(IosBlack)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Aparat potrzebuje dostępu do kamery",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Bez zgody nie możemy wyświetlić obrazu z aparatu ani zrobić zdjęcia.",
                color = Color(0xFFAAAAAA),
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { launcher.launch(permissions) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = IosYellow,
                    contentColor = Color.Black
                )
            ) {
                Text("Przyznaj zgodę", fontWeight = FontWeight.Bold)
            }
            TextButton(
                onClick = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(intent)
                }
            ) {
                Text("Otwórz ustawienia aplikacji", color = IosYellow)
            }
        }
    }
}

@Composable
private fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = context as ComponentActivity
    val scope = rememberCoroutineScope()

    var zoom by remember { mutableFloatStateOf(1f) }
    var torchOn by remember { mutableStateOf(false) }
    var nightOn by remember { mutableStateOf(false) }
    var lens by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var mode by remember { mutableStateOf("ZDJĘCIE") }
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var flashing by remember { mutableStateOf(false) }

    val params = remember { ProcessingParams() }
    SideEffect {
        params.zoom = zoom
        params.night = nightOn
        params.front = lens == CameraSelector.LENS_FACING_FRONT
    }

    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    LaunchedEffect(lens) {
        val provider = context.awaitCameraProvider()
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(640, 480),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
        analysis.setAnalyzer(executor) { proxy ->
            try {
                frame = processProxy(proxy, params)
            } catch (_: Throwable) {
                // pomijamy uszkodzoną klatkę
            } finally {
                proxy.close()
            }
        }
        val selector = CameraSelector.Builder().requireLensFacing(lens).build()
        try {
            provider.unbindAll()
            camera = provider.bindToLifecycle(lifecycleOwner, selector, analysis)
        } catch (e: Exception) {
            camera = null
            Toast.makeText(context, "Nie można uruchomić kamery", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(torchOn, camera) {
        val cam = camera
        if (cam != null && cam.cameraInfo.hasFlashUnit()) {
            cam.cameraControl.enableTorch(torchOn)
        }
    }

    val flashAlpha by animateFloatAsState(
        targetValue = if (flashing) 0.9f else 0f,
        animationSpec = tween(if (flashing) 30 else 220),
        label = "shutterFlash"
    )

    val imageBitmap = remember(frame) { frame?.asImageBitmap() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(IosBlack),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ---------- GÓRNY PASEK ----------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundIconButton(label = "⚡", active = torchOn) {
                val cam = camera
                if (cam != null && cam.cameraInfo.hasFlashUnit()) {
                    torchOn = !torchOn
                } else {
                    Toast.makeText(context, "Ta kamera nie ma lampy", Toast.LENGTH_SHORT).show()
                }
            }
            RoundIconButton(label = "☾", active = nightOn) {
                nightOn = !nightOn
            }
            RoundIconButton(label = "↻", active = false) {
                torchOn = false
                lens = if (lens == CameraSelector.LENS_FACING_BACK) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
            }
        }

        // ---------- PODGLĄD ----------
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0A0A0A))
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        zoom = (zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                    }
                }
        ) {
            val bmp = imageBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = "Podgląd z aparatu",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds,
                    filterQuality = FilterQuality.None
                )
            }

            if (nightOn) {
                Text(
                    text = "☾ TRYB NOCNY",
                    color = IosYellow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x66000000))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            // Szybkie przyciski zoomu na dole podglądu
            val presets = remember { listOf(0.5f, 1f, 5f, 200f) }
            val activeIdx = presets.indexOfLast { zoom >= it * 0.995f }.coerceAtLeast(0)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x55000000))
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                presets.forEachIndexed { index, preset ->
                    val active = index == activeIdx
                    Box(
                        modifier = Modifier
                            .size(if (active) 46.dp else 38.dp)
                            .clip(CircleShape)
                            .background(if (active) Color(0xAA000000) else Color(0x33000000))
                            .clickable { zoom = preset },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = formatZoom(if (active) zoom else preset),
                            color = if (active) IosYellow else Color.White,
                            fontSize = if (active) 13.sp else 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Błysk ekranu przy robieniu zdjęcia
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = flashAlpha))
            )
        }

        // ---------- SUWAK ZOOMU ----------
        val sliderValue = (ln(zoom.coerceIn(1f, MAX_ZOOM)) / ln(MAX_ZOOM)).coerceIn(0f, 1f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("1x", color = Color(0xFFAAAAAA), fontSize = 12.sp)
            Slider(
                value = sliderValue,
                onValueChange = { t -> zoom = exp(t * ln(MAX_ZOOM)).coerceIn(1f, MAX_ZOOM) },
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                colors = SliderDefaults.colors(
                    thumbColor = IosYellow,
                    activeTrackColor = IosYellow,
                    inactiveTrackColor = Color(0xFF3A3A3C)
                )
            )
            Text("200x", color = Color(0xFFAAAAAA), fontSize = 12.sp)
        }

        // ---------- KARUZELA TRYBÓW ----------
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("WIDEO", "ZDJĘCIE", "PORTRET", "PANORAMA").forEach { name ->
                    Text(
                        text = name,
                        color = if (name == mode) IosYellow else Color.White,
                        fontSize = 13.sp,
                        fontWeight = if (name == mode) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clickable { mode = name }
                            .padding(vertical = 6.dp)
                    )
                }
            }
        }

        // ---------- MINIATURKA + SPUST ----------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 32.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1C1C1E))
                    .border(BorderStroke(1.5.dp, Color.White), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                val t = thumb
                if (t != null) {
                    Image(
                        bitmap = t,
                        contentDescription = "Ostatnie zdjęcie",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.None
                    )
                }
            }

            ShutterButton(
                onClick = {
                    if (mode != "ZDJĘCIE") {
                        Toast.makeText(
                            context,
                            "Tryb $mode nie jest dostępny – wybierz ZDJĘCIE",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@ShutterButton
                    }
                    val snapshot = frame
                    if (snapshot == null) {
                        Toast.makeText(context, "Aparat jeszcze się uruchamia", Toast.LENGTH_SHORT).show()
                        return@ShutterButton
                    }
                    scope.launch {
                        flashing = true
                        launch {
                            delay(70)
                            flashing = false
                        }
                        val ok = withContext(Dispatchers.IO) { savePhoto(context, snapshot) }
                        if (ok) {
                            thumb = snapshot.asImageBitmap()
                            Toast.makeText(context, "Zapisano zdjęcie w galerii", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Nie udało się zapisać zdjęcia", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )

            Spacer(Modifier.size(52.dp))
        }
    }
}

@Composable
private fun RoundIconButton(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(IosGlass)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) IosYellow else Color.White,
            fontSize = 20.sp
        )
    }
}

@Composable
private fun ShutterButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val innerScale by animateFloatAsState(
        targetValue = if (pressed) 0.82f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "shutterScale"
    )
    Box(
        modifier = Modifier
            .size(82.dp)
            .border(BorderStroke(4.dp, Color.White), CircleShape)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .scale(innerScale)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

private fun formatZoom(z: Float): String {
    val text = if (z < 10f) {
        String.format(Locale.US, "%.1f", z).removeSuffix(".0")
    } else {
        z.roundToInt().toString()
    }
    return text + "x"
}

private suspend fun Context.awaitCameraProvider(): ProcessCameraProvider =
    suspendCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener(
            { cont.resume(future.get()) },
            ContextCompat.getMainExecutor(this)
        )
    }

/** Klatka z kamery -> obrót -> 120x160 bez filtrowania -> zoom (wycinek) -> opcjonalny filtr nocny. */
private fun processProxy(proxy: ImageProxy, params: ProcessingParams): Bitmap {
    val raw = proxy.toBitmap()
    val matrix = Matrix()
    matrix.postRotate(proxy.imageInfo.rotationDegrees.toFloat())
    if (params.front) {
        matrix.postScale(-1f, 1f)
    }
    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, false)
    if (rotated !== raw) raw.recycle()

    val base = Bitmap.createScaledBitmap(rotated, BASE_W, BASE_H, false)
    if (base !== rotated) rotated.recycle()

    val result = applyZoom(base, params.zoom, params.night)
    if (result !== base) base.recycle()
    return result
}

private fun applyZoom(base: Bitmap, zoom: Float, night: Boolean): Bitmap {
    val paint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
        if (night) {
            val cm = ColorMatrix(
                floatArrayOf(
                    1.75f, 0f, 0f, 0f, 12f,
                    0f, 1.65f, 0f, 0f, 10f,
                    0f, 0f, 1.35f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            colorFilter = ColorMatrixColorFilter(cm)
        }
    }

    return if (zoom >= 1f) {
        val cw = max(3, (BASE_W / zoom).roundToInt()).coerceAtMost(BASE_W)
        val ch = ((cw * BASE_H) / BASE_W.toFloat()).roundToInt().coerceIn(1, BASE_H)
        val x = (BASE_W - cw) / 2
        val y = (BASE_H - ch) / 2
        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawBitmap(base, Rect(x, y, x + cw, y + ch), Rect(0, 0, cw, ch), paint)
        out
    } else {
        val out = Bitmap.createBitmap(BASE_W, BASE_H, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(android.graphics.Color.BLACK)
        val w = max(1, (BASE_W * zoom).roundToInt())
        val h = max(1, (BASE_H * zoom).roundToInt())
        val left = (BASE_W - w) / 2
        val top = (BASE_H - h) / 2
        canvas.drawBitmap(base, null, Rect(left, top, left + w, top + h), paint)
        out
    }
}

/** Skaluje spikselowaną klatkę do 1080x1440 bez wygładzania i zapisuje JPEG w galerii. */
private fun savePhoto(context: Context, source: Bitmap): Boolean {
    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return false
    }
    return try {
        val scaled = Bitmap.createScaledBitmap(source, PHOTO_W, PHOTO_H, false)
        val name = "IMG_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/iPhone18Cam")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        val written = resolver.openOutputStream(uri)?.use { stream ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 95, stream)
        } ?: false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
        }
        if (scaled !== source) scaled.recycle()
        written
    } catch (e: Exception) {
        false
    }
}

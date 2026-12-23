package com.snapx.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.MediaStore
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions

private val Yellow = Color(0xFFFFFC00)

class MainActivity : ComponentActivity() {
    private val detector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .enableTracking().build()
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var granted by remember {
                mutableStateOf(checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
            }
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
            LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
            Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
                if (granted) CameraScreen()
                else Button({ ask.launch(Manifest.permission.CAMERA) }) { Text("Izinkan kamera") }
            }
        }
    }

    @Composable
    private fun CameraScreen() {
        var faces by remember { mutableStateOf(emptyList<Face>()) }
        var lens by remember { mutableStateOf(Lens.DOG) }
        var front by remember { mutableStateOf(true) }
        var torch by remember { mutableStateOf(false) }
        var social by remember { mutableStateOf(false) }
        var zoom by remember { mutableFloatStateOf(0f) }
        val preview = remember {
            PreviewView(this).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
        }
        val controller = remember {
            LifecycleCameraController(this).apply {
                cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                val main = ContextCompat.getMainExecutor(this@MainActivity)
                setImageAnalysisAnalyzer(main, MlKitAnalyzer(
                    listOf(detector), ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED, main
                ) { faces = it.getValue(detector) ?: emptyList() })
                bindToLifecycle(this@MainActivity)
                preview.controller = this
            }
        }
        fun flip() {
            front = !front
            torch = false
            faces = emptyList()
            controller.enableTorch(false)
            controller.cameraSelector =
                if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        }

        Box(Modifier.fillMaxSize()) {
            AndroidView({ preview }, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { flip() }) }
                .pointerInput(Unit) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            val step = if (total < -80) 1 else if (total > 80) -1 else 0
                            lens = Lens.entries[(lens.ordinal + step + Lens.entries.size) % Lens.entries.size]
                        }
                    ) { _, x -> total += x }
                }
            ) { drawIntoCanvas { it.nativeCanvas.drawLens(lens, faces) } }

            Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp), Arrangement.spacedBy(8.dp)) {
                if (!front) Chip(if (torch) "Senter nyala" else "Senter mati", torch) {
                    torch = !torch
                    controller.enableTorch(torch)
                }
                Chip("Balik kamera", false) { flip() }
                Chip("Teman", false) { social = true }
            }

            Column(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Slider(zoom, { zoom = it; controller.setLinearZoom(it) })
                Box(Modifier.size(76.dp).border(6.dp, Color.White, CircleShape).clip(CircleShape).clickable {
                    preview.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    save(preview.bitmap, lens, faces)
                })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Lens.entries.forEach { Chip(it.title, it == lens) { lens = it } }
                }
            }
            if (social) SocialScreen { social = false }
        }
    }

    @Composable
    private fun Chip(text: String, active: Boolean, onClick: () -> Unit) {
        Text(
            text,
            color = if (active) Color.Black else Color.White,
            modifier = Modifier.clip(CircleShape)
                .background(if (active) Yellow else Color(0x99000000))
                .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }

    // Simpan persis yang terlihat di layar, termasuk Lens.
    private fun save(source: Bitmap?, lens: Lens, faces: List<Face>) {
        val bitmap = source?.copy(Bitmap.Config.ARGB_8888, true) ?: return toast("Kamera belum siap")
        android.graphics.Canvas(bitmap).drawLens(lens, faces)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "SNAPX_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SNAPX")
        }
        val ok = runCatching {
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            contentResolver.openOutputStream(uri)!!.use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        }.isSuccess
        toast(if (ok) "Tersimpan di Pictures/SNAPX" else "Gagal menyimpan foto")
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

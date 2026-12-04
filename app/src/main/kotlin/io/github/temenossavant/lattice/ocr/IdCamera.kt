package io.github.temenossavant.lattice.ocr

import android.graphics.Bitmap
import android.graphics.Matrix
import android.widget.Toast
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Full-screen camera for photographing an ID. A card-shaped frame (passport-shaped for
 * passports) shows where to put it; the photo is cropped to that frame so the text reader only
 * sees the document. Tap to focus; torch button for dark rooms. Nothing is saved to the gallery.
 */
@Composable
fun IdCameraDialog(passport: Boolean, onCaptured: (Bitmap) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        val previewView = remember {
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }
        }
        @Suppress("DEPRECATION")
        val capture = remember {
            ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                .build()
        }
        var camera by remember { mutableStateOf<Camera?>(null) }
        var torch by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }

        DisposableEffect(Unit) {
            val future = ProcessCameraProvider.getInstance(context)
            var provider: ProcessCameraProvider? = null
            future.addListener({
                runCatching {
                    val p = future.get().also { provider = it }
                    @Suppress("DEPRECATION")
                    val preview = Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_4_3).build()
                    preview.setSurfaceProvider(previewView.surfaceProvider)
                    p.unbindAll()
                    camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                }.onFailure {
                    io.github.temenossavant.lattice.data.CrashLog.record("ID camera", it)
                    Toast.makeText(context, "Couldn't open the camera", Toast.LENGTH_LONG).show()
                    onDismiss()
                }
            }, ContextCompat.getMainExecutor(context))
            onDispose { runCatching { provider?.unbindAll() } }
        }

        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val density = LocalDensity.current
            val vw = with(density) { maxWidth.toPx() }
            val vh = with(density) { maxHeight.toPx() }
            val ratio = if (passport) 1.42f else 1.586f // passport data page vs ID-1 card
            val fw = vw * 0.9f
            val fh = fw / ratio
            val frame = Rect(Offset((vw - fw) / 2, (vh - fh) / 2.3f), Size(fw, fh))

            AndroidView({ previewView }, Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures { pos ->
                    val point = previewView.meteringPointFactory.createPoint(pos.x, pos.y)
                    camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                }
            })
            Canvas(Modifier.fillMaxSize()) {
                val dim = Color.Black.copy(alpha = 0.6f)
                drawRect(dim, Offset.Zero, Size(size.width, frame.top))
                drawRect(dim, Offset(0f, frame.bottom), Size(size.width, size.height - frame.bottom))
                drawRect(dim, Offset(0f, frame.top), Size(frame.left, frame.height))
                drawRect(dim, Offset(frame.right, frame.top), Size(size.width - frame.right, frame.height))
                drawRoundRect(Color.White, frame.topLeft, frame.size, CornerRadius(16.dp.toPx()), style = Stroke(3.dp.toPx()))
            }
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Close", tint = Color.White) }
                    IconButton(onClick = { torch = !torch; camera?.cameraControl?.enableTorch(torch) }) {
                        Icon(if (torch) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff, "Torch", tint = Color.White)
                    }
                }
                Text(
                    if (passport) "Fit the photo page inside the frame, with the two lines of <<< at the bottom"
                    else "Fit the card inside the frame. Flat, close, no glare. Tap to focus.",
                    color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            Box(Modifier.fillMaxSize().systemBarsPadding().padding(bottom = 36.dp), contentAlignment = Alignment.BottomCenter) {
                Box(
                    Modifier.size(76.dp).clip(CircleShape).background(Color.White.copy(alpha = if (busy) 0.4f else 0.95f))
                        .pointerInput(busy) {
                            detectTapGestures {
                                if (busy) return@detectTapGestures
                                busy = true
                                capture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        val result = runCatching {
                                            val rotation = image.imageInfo.rotationDegrees
                                            val raw = image.toBitmap()
                                            val upright = if (rotation == 0) raw
                                            else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
                                            cropToFrame(upright, frame, vw, vh)
                                        }
                                        image.close()
                                        busy = false
                                        result.onSuccess(onCaptured).onFailure {
                                            io.github.temenossavant.lattice.data.CrashLog.record("ID camera capture", it)
                                            Toast.makeText(context, "Couldn't take the photo", Toast.LENGTH_SHORT).show()
                                        }
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        busy = false
                                        Toast.makeText(context, "Couldn't take the photo", Toast.LENGTH_SHORT).show()
                                    }
                                })
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { if (busy) CircularProgressIndicator(Modifier.size(32.dp), color = Color.Black) }
            }
        }
    }
}

/**
 * Maps the on-screen frame onto the captured photo. The preview fills the screen (centre crop),
 * so the same scale and offset apply; a small margin keeps the card's edges in.
 */
private fun cropToFrame(photo: Bitmap, frame: Rect, viewW: Float, viewH: Float): Bitmap {
    val scale = maxOf(viewW / photo.width, viewH / photo.height)
    val ox = (viewW - photo.width * scale) / 2
    val oy = (viewH - photo.height * scale) / 2
    val margin = frame.width * 0.04f
    val l = ((frame.left - margin - ox) / scale).toInt().coerceIn(0, photo.width - 1)
    val t = ((frame.top - margin - oy) / scale).toInt().coerceIn(0, photo.height - 1)
    val r = ((frame.right + margin - ox) / scale).toInt().coerceIn(l + 1, photo.width)
    val b = ((frame.bottom + margin - oy) / scale).toInt().coerceIn(t + 1, photo.height)
    return Bitmap.createBitmap(photo, l, t, r - l, b - t)
}

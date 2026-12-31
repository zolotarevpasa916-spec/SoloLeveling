package com.doxy.sololeveling

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions

private class SkeletonView(context: Context) : View(context) {
    var body: Body? = null
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
        color = android.graphics.Color.rgb(190, 251, 101)
    }
    private val links = listOf(
        11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16,
        11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27,
        24 to 26, 26 to 28, 27 to 29, 29 to 31, 28 to 30,
        30 to 32, 0 to 7, 0 to 8, 15 to 19, 16 to 20
    )
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val frame = body ?: return
        if (frame.width <= 0 || frame.height <= 0) return
        val sx = width.toFloat() / frame.width
        val sy = height.toFloat() / frame.height
        paint.color = android.graphics.Color.rgb(190, 251, 101)
        links.forEach { (a,b) ->
            val p = frame.point(a)
            val q = frame.point(b)
            if (p != null && q != null) canvas.drawLine(p.x*sx,p.y*sy,q.x*sx,q.y*sy,paint)
        }
        frame.joints.keys.forEach { id ->
            frame.point(id)?.let { p ->
                canvas.drawCircle(p.x*sx,p.y*sy,5.5f,paint)
                paint.color = android.graphics.Color.WHITE
                canvas.drawCircle(p.x*sx,p.y*sy,2.4f,paint)
                paint.color = android.graphics.Color.rgb(190, 251, 101)
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun PoseCamera(
    modifier: Modifier,
    front: Boolean,
    onFrame: (Body?) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val callback by rememberUpdatedState(onFrame)
    val errorCallback by rememberUpdatedState(onError)
    val preview = remember { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    } }
    val overlay = remember { SkeletonView(context) }
    val frame = remember {
        FrameLayout(context).apply {
            addView(preview, FrameLayout.LayoutParams(-1,-1))
            addView(overlay, FrameLayout.LayoutParams(-1,-1))
        }
    }

    AndroidView(factory = { frame }, modifier = modifier)

    DisposableEffect(owner, front) {
        val executor = ContextCompat.getMainExecutor(context)
        val controller = LifecycleCameraController(context)
        val detector = PoseDetection.getClient(PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE).build())
        var disposed = false
        try {
            controller.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            controller.setImageAnalysisAnalyzer(executor, MlKitAnalyzer(
                listOf(detector), CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED, executor
            ) { result ->
                if (!disposed) {
                    val pose = runCatching { result.getValue(detector) }.getOrNull()
                    val body = pose?.let { p -> Body(
                        p.allPoseLandmarks.associate { landmark ->
                            val point = landmark.position
                            landmark.landmarkType to Joint(point.x, point.y, landmark.inFrameLikelihood)
                        }, preview.width, preview.height
                    ) }
                    overlay.body = body
                    callback(body)
                    if (result.getThrowable(detector) != null)
                        errorCallback("Не удалось распознать кадр. Проверьте освещение и камеру.")
                }
            })
            preview.controller = controller
            controller.bindToLifecycle(owner)
            controller.initializationFuture.addListener({
                if (!disposed) runCatching { controller.initializationFuture.get() }
                    .onFailure { errorCallback("Камера недоступна. Проверьте разрешение или переключите камеру.") }
            }, executor)
        } catch (_: Exception) {
            errorCallback("Не удалось открыть камеру. Переключите камеру или проверьте разрешение.")
        }
        onDispose {
            disposed = true
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            preview.controller = null
            detector.close()
            overlay.body = null
        }
    }
}

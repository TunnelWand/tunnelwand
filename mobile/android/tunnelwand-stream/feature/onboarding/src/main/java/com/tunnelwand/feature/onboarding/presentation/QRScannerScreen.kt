package com.tunnelwand.feature.onboarding.presentation

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.feature.onboarding.R
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@Composable
fun QRScannerScreen(
    onBack: () -> Unit,
    onManualEntry: () -> Unit,
    onQrScanned: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Message from a failed scan/pairing; shown below the viewfinder until dismissed. */
    errorMessage: String? = null,
    isConnecting: Boolean = false,
    onDismissError: () -> Unit = {},
) {
    val context = LocalContext.current
    val accentColor = MaterialTheme.colorScheme.primary
    var cameraPermissionGranted by remember {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraPermissionGranted = granted
    }
    var showInstallGuide by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cameraPermissionGranted =
            context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (!cameraPermissionGranted) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Scrolls when the content is taller than the screen (small screens,
    // large fonts, an error message), so "Enter IP address manually" is never
    // pushed out of reach. When it fits, the weighted spacer below still
    // keeps the manual-entry button at the bottom.
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(TunnelWandTheme.extendedColors.backgroundOnboarding),
    ) {
        val viewportHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = TwIcons.Back,
                        contentDescription = stringResource(R.string.content_description_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.title_scan_qr_code),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(Modifier.height(32.dp))

            // Camera viewfinder area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .sizeIn(maxWidth = 360.dp, maxHeight = 360.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .drawBehind {
                        val cornerLength = 40f
                        val strokeWidth = 4.dp.toPx()
                        val color = accentColor

                        // Top-left corner
                        drawLine(color, Offset(0f, strokeWidth / 2), Offset(cornerLength, strokeWidth / 2), strokeWidth)
                        drawLine(color, Offset(strokeWidth / 2, 0f), Offset(strokeWidth / 2, cornerLength), strokeWidth)

                        // Top-right corner
                        drawLine(color, Offset(size.width - cornerLength, strokeWidth / 2), Offset(size.width, strokeWidth / 2), strokeWidth)
                        drawLine(color, Offset(size.width - strokeWidth / 2, 0f), Offset(size.width - strokeWidth / 2, cornerLength), strokeWidth)

                        // Bottom-left corner
                        drawLine(color, Offset(0f, size.height - strokeWidth / 2), Offset(cornerLength, size.height - strokeWidth / 2), strokeWidth)
                        drawLine(color, Offset(strokeWidth / 2, size.height - cornerLength), Offset(strokeWidth / 2, size.height), strokeWidth)

                        // Bottom-right corner
                        drawLine(color, Offset(size.width - cornerLength, size.height - strokeWidth / 2), Offset(size.width, size.height - strokeWidth / 2), strokeWidth)
                        drawLine(color, Offset(size.width - strokeWidth / 2, size.height - cornerLength), Offset(size.width - strokeWidth / 2, size.height), strokeWidth)
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (cameraPermissionGranted) {
                    CameraQrPreview(
                        onQrScanned = onQrScanned,
                        errorMessage = errorMessage,
                        isConnecting = isConnecting,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = TwIcons.QrCode,
                        contentDescription = stringResource(R.string.content_description_qr_viewfinder),
                        modifier = Modifier.size(80.dp),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            if (errorMessage != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp),
                ) {
                    Text(
                        text = errorMessage,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp,
                    )
                    TextButton(onClick = onDismissError) {
                        Text(text = stringResource(R.string.button_scan_again))
                    }
                }
                Spacer(Modifier.height(8.dp))
            } else if (isConnecting) {
                Text(
                    text = stringResource(R.string.status_pairing),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }

            // Instruction text
            Text(
                text = if (cameraPermissionGranted) {
                    stringResource(R.string.instruction_scan_qr_ready)
                } else {
                    stringResource(R.string.instruction_scan_qr_permission_needed)
                },
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 22.sp,
                modifier = Modifier.padding(horizontal = 32.dp),
            )

            Spacer(Modifier.height(24.dp))

            // No real desktop discovery backs this screen (no mDNS/NSD lookup
            // anywhere in the app) -- pairing only happens once a QR is actually
            // scanned or an address is entered manually. A "Searching for
            // desktop..." indicator here would be simulated busywork with
            // nothing behind it, the same kind of fake status Connect Hub's
            // "nearby servers" list used to show, so it isn't shown.
            if (!cameraPermissionGranted) {
                Button(
                    onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.button_allow_camera),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // "or" divider
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                )
                Text(
                    text = stringResource(R.string.divider_or_padded),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))

            // Manual IP entry button
            Button(
                onClick = onManualEntry,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Text(
                    text = stringResource(R.string.button_enter_ip_manually),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Spacer(Modifier.height(16.dp))

            // Don't have the desktop app? — expandable install guidance.
            TextButton(onClick = { showInstallGuide = !showInstallGuide }) {
                Text(
                    text = stringResource(R.string.link_no_desktop_app),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = TwIcons.DropDown,
                    contentDescription = if (showInstallGuide) {
                        stringResource(R.string.content_description_hide_install_steps)
                    } else {
                        stringResource(R.string.content_description_show_install_steps)
                    },
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(if (showInstallGuide) 180f else 0f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (showInstallGuide) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = stringResource(R.string.install_guide_intro),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp,
                    )

                    Spacer(Modifier.height(12.dp))

                    InstallGuideStep(
                        stepNumber = 1,
                        title = stringResource(R.string.install_step_1_title),
                        description = stringResource(R.string.install_step_1_description),
                    )

                    Spacer(Modifier.height(8.dp))

                    InstallGuideStep(
                        stepNumber = 2,
                        title = stringResource(R.string.install_step_2_title),
                        description = stringResource(R.string.install_step_2_description),
                    )

                    Spacer(Modifier.height(8.dp))

                    InstallGuideStep(
                        stepNumber = 3,
                        title = stringResource(R.string.install_step_3_title),
                        description = stringResource(R.string.install_step_3_description),
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun InstallGuideStep(
    stepNumber: Int,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stepNumber.toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }

        Spacer(Modifier.width(12.dp))

        Column {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = description,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp,
            )
        }
    }
}

@SuppressLint("UnsafeOptInUsageError")
@Composable
private fun CameraQrPreview(
    onQrScanned: (String) -> Unit,
    errorMessage: String?,
    isConnecting: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnQrScanned by rememberUpdatedState(onQrScanned)
    val cameraProviderFuture = remember(context) { ProcessCameraProvider.getInstance(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val scanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    val hasScanned = remember { AtomicBoolean(false) }
    val framesWithoutQr = remember { AtomicInteger(0) }

    // The latch stops the analyzer from re-reading the same QR while a scan is
    // being handled. A failure shows an error; once it is dismissed (null
    // again) the latch is released so the user can scan again.
    // Not while a pairing is running: starting one clears any stale error, and
    // releasing then would let the camera re-decode the same QR.
    LaunchedEffect(errorMessage, isConnecting) {
        if (errorMessage == null && !isConnecting) hasScanned.set(false)
    }

    AndroidView(
        modifier = modifier,
        factory = { viewContext ->
            PreviewView(viewContext).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                previewView = this
            }
        },
    )

    LaunchedEffect(previewView, lifecycleOwner) {
        val view = previewView ?: return@LaunchedEffect
        cameraProviderFuture.addListener(
            {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(view.surfaceProvider)
                }
                @Suppress("DEPRECATION")
                val analyzer = ImageAnalysis.Builder()
                    .setTargetResolution(android.util.Size(1280, 720))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also {
                        it.setAnalyzer(analysisExecutor) { imageProxy ->
                            processQrFrame(
                                imageProxy = imageProxy,
                                scanner = scanner,
                                shouldSkip = { hasScanned.get() },
                                onResult = { result ->
                                    if (hasScanned.compareAndSet(false, true)) {
                                        mainExecutor.execute {
                                            currentOnQrScanned(result)
                                        }
                                    }
                                },
                                onNoResult = {
                                    val frameCount = framesWithoutQr.incrementAndGet()
                                    if (frameCount % NO_QR_LOG_INTERVAL_FRAMES == 0) {
                                        Log.d(
                                            QR_LOG_TAG,
                                            "Processed $frameCount camera frames without QR detection",
                                        )
                                    }
                                },
                            )
                        }
                    }

                runCatching {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analyzer,
                    )
                    Log.d(QR_LOG_TAG, "Camera bound for QR scanning")
                }.onFailure { error ->
                    Log.e(QR_LOG_TAG, "Failed to bind camera for QR scanning", error)
                }
            },
            mainExecutor,
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            scanner.close()
            analysisExecutor.shutdown()
            if (cameraProviderFuture.isDone) {
                runCatching { cameraProviderFuture.get().unbindAll() }
            }
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
private fun processQrFrame(
    imageProxy: ImageProxy,
    scanner: BarcodeScanner,
    shouldSkip: () -> Boolean,
    onResult: (String) -> Unit,
    onNoResult: () -> Unit,
) {
    val mediaImage = imageProxy.image
    if (mediaImage == null || shouldSkip()) {
        imageProxy.close()
        return
    }

    val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
    scanner.process(image)
        .addOnSuccessListener { barcodes ->
            val qrValue = barcodes.firstNotNullOfOrNull { it.rawValue }
            if (!qrValue.isNullOrBlank() && !shouldSkip()) {
                Log.d(QR_LOG_TAG, "QR code detected")
                onResult(qrValue)
            } else {
                onNoResult()
            }
        }
        .addOnFailureListener { error ->
            Log.w(QR_LOG_TAG, "QR frame processing failed", error)
        }
        .addOnCompleteListener {
            imageProxy.close()
        }
}

private const val QR_LOG_TAG = "TunnelWandQR"
private const val NO_QR_LOG_INTERVAL_FRAMES = 60

package com.example.reconocimentofacial;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.media.Image;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.util.Size;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CameraActivity extends AppCompatActivity {

    private static final String TAG = "CameraActivity";
    private static final long STABILITY_DURATION_MS = 650L;
    private static final long POST_CAPTURE_COOLDOWN_MS = 900L;
    private static final float FACE_CROP_MARGIN_RATIO = 0.15f;
    private static final float COSINE_THRESHOLD = 0.55f;
    private static final float MIN_FRONTAL_SIMILARITY = 0.48f;

    public enum PoseType {
        FRONTAL("Pose 1/3 · Frontal", "Mira al frente y completa el desafío de liveness", "Gira menos el rostro hacia los lados"),
        LATERAL_DERECHO("Pose 2/3 · Lateral derecho", "Gira a la derecha y mantén la postura", "Gira un poco más hacia la derecha"),
        LATERAL_IZQUIERDO("Pose 3/3 · Lateral izquierdo", "Gira a la izquierda y mantén la postura", "Gira un poco más hacia la izquierda");

        final String stepTitle;
        final String hint;
        final String angleAdjustmentHint;

        PoseType(String stepTitle, String hint, String angleAdjustmentHint) {
            this.stepTitle = stepTitle;
            this.hint = hint;
            this.angleAdjustmentHint = angleAdjustmentHint;
        }
    }

    private PreviewView previewView;
    private TextView txtPoseStep;
    private TextView txtStatus;
    private TextView txtPoseHint;
    private Button btnCapturePose;

    private ProcessCameraProvider cameraProvider;
    private FaceDetector faceDetector;
    private ExecutorService cameraExecutor;
    private FaceEmbeddingEngine embeddingEngine;
    private LivenessEvaluator livenessEvaluator;

    private final PoseType[] poseSequence = {
            PoseType.FRONTAL,
            PoseType.LATERAL_DERECHO,
            PoseType.LATERAL_IZQUIERDO
    };
    private int currentPoseIndex = 0;

    private final Map<PoseType, Bitmap> capturedPoseBitmaps = new EnumMap<>(PoseType.class);

    private long validPoseStartTimeMs = 0L;
    private long cooldownUntilMs = 0L;
    private volatile boolean isCapturing = false;
    private volatile boolean isActivityDestroyed = false;

    private volatile Bitmap latestFrameBitmap;
    private volatile Rect latestFaceBounds;
    private volatile boolean isCurrentPoseReady = false;

    private volatile int lastEmbeddingSize = -1;
    private volatile float lastSimFrontal = -1f;
    private volatile float lastSimDer = -1f;
    private volatile float lastSimIzq = -1f;
    private volatile float lastAvgSim = -1f;
    private volatile long lastLatencyMs = -1L;
    private volatile boolean hasReferenceComparison = false;
    private volatile boolean isIdentityVerified = false;

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    startCamera();
                } else {
                    Toast.makeText(this, "Se necesita permiso de cámara para continuar", Toast.LENGTH_LONG).show();
                    finish();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_camera);

        previewView = findViewById(R.id.previewView);
        txtPoseStep = findViewById(R.id.txtPoseStep);
        txtStatus = findViewById(R.id.txtStatus);
        txtPoseHint = findViewById(R.id.txtPoseHint);
        btnCapturePose = findViewById(R.id.btnCapturePose);

        cameraExecutor = Executors.newSingleThreadExecutor();
        livenessEvaluator = new LivenessEvaluator();

        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build();
        faceDetector = FaceDetection.getClient(options);

        try {
            embeddingEngine = new FaceEmbeddingEngine(this, "mobile_face_net.tflite");
        } catch (Exception e) {
            Log.e(TAG, "Error cargando modelo TFLite", e);
            updateStatus("Error cargando modelo de reconocimiento", Color.parseColor("#FF5252"));
        }

        updatePoseUi();

        if (btnCapturePose != null) {
            btnCapturePose.setOnClickListener(v -> {
                boolean livenessDone = livenessEvaluator != null && livenessEvaluator.isChallengeCompleted();
                if (currentPoseIndex >= poseSequence.length) {
                    openResultScreen(lastLatencyMs);
                } else if (livenessDone && isCurrentPoseReady && !isCapturing) {
                    executeCapture(latestFrameBitmap, latestFaceBounds);
                } else if (!livenessDone && livenessEvaluator != null) {
                    Toast.makeText(this, livenessEvaluator.getStatusInstruction(), Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "Mantén la pose válida en verde", Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private float[] extractNormalizedEmbedding(Bitmap sourceBitmap) {
        if (sourceBitmap == null || sourceBitmap.isRecycled() || embeddingEngine == null) {
            return null;
        }
        Bitmap normalized = FacePreprocessor.normalizeIllumination(sourceBitmap);
        Bitmap inputToModel = (normalized != null) ? normalized : sourceBitmap;
        try {
            return embeddingEngine.extractEmbedding(inputToModel);
        } finally {
            if (normalized != null && normalized != sourceBitmap && !normalized.isRecycled()) {
                normalized.recycle();
            }
        }
    }

    private void openResultScreen(long latencyMs) {
        if (isActivityDestroyed) return;

        boolean livenessDone = livenessEvaluator != null && livenessEvaluator.isChallengeCompleted();
        String challengeName = livenessEvaluator != null
                ? livenessEvaluator.getCurrentChallenge().name()
                : "UNKNOWN";
        boolean passedFinal = isIdentityVerified && livenessDone;

        Intent intent = new Intent(CameraActivity.this, ResultActivity.class);
        intent.putExtra(ResultActivity.EXTRA_HAS_REFERENCE, hasReferenceComparison);
        intent.putExtra(ResultActivity.EXTRA_VERIFIED, passedFinal);
        intent.putExtra(ResultActivity.EXTRA_LIVENESS_PASSED, livenessDone);
        intent.putExtra(ResultActivity.EXTRA_CHALLENGE_NAME, challengeName);
        intent.putExtra(ResultActivity.EXTRA_AVG_SIM, lastAvgSim);
        intent.putExtra(ResultActivity.EXTRA_THRESHOLD, COSINE_THRESHOLD);
        intent.putExtra(ResultActivity.EXTRA_SIM_FRONTAL, lastSimFrontal);
        intent.putExtra(ResultActivity.EXTRA_SIM_RIGHT, lastSimDer);
        intent.putExtra(ResultActivity.EXTRA_SIM_LEFT, lastSimIzq);
        intent.putExtra(ResultActivity.EXTRA_LATENCY_MS, latencyMs);

        startActivity(intent);
        finish();
    }

    private PoseType getCurrentPose() {
        return poseSequence[currentPoseIndex];
    }

    private void updatePoseUi() {
        runOnUiThread(() -> {
            if (isActivityDestroyed) return;
            if (currentPoseIndex < poseSequence.length) {
                PoseType pose = getCurrentPose();
                boolean livenessDone = livenessEvaluator != null && livenessEvaluator.isChallengeCompleted();
                if (txtPoseStep != null) {
                    txtPoseStep.setText(pose.stepTitle.toUpperCase(Locale.US));
                }
                if (txtPoseHint != null) {
                    String livenessTag = livenessDone
                            ? "Liveness: ✓"
                            : (livenessEvaluator != null ? livenessEvaluator.getStatusInstruction() : "");
                    txtPoseHint.setText(pose.hint + " · " + livenessTag);
                }
                if (btnCapturePose != null) {
                    btnCapturePose.setEnabled(false);
                    btnCapturePose.setText("Auto-captura " + (currentPoseIndex + 1) + "/3");
                }
            }
        });
    }

    private void startCamera() {
        if (isActivityDestroyed) return;

        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            if (isActivityDestroyed) return;
            try {
                cameraProvider = cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                ResolutionSelector resolutionSelector = new ResolutionSelector.Builder()
                        .setResolutionStrategy(new ResolutionStrategy(
                                new Size(640, 480),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build();

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setResolutionSelector(resolutionSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, this::processImageProxy);

                CameraSelector cameraSelector = new CameraSelector.Builder()
                        .requireLensFacing(CameraSelector.LENS_FACING_FRONT)
                        .build();

                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);

            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Error al iniciar CameraX", e);
                updateStatus("Error al iniciar cámara", Color.parseColor("#FF5252"));
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void processImageProxy(@NonNull ImageProxy imageProxy) {
        if (isActivityDestroyed) {
            imageProxy.close();
            return;
        }
        try {
            Image mediaImage = imageProxy.getImage();
            if (mediaImage == null) {
                imageProxy.close();
                return;
            }

            int rotationDegrees = imageProxy.getImageInfo().getRotationDegrees();
            InputImage inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees);

            int imageWidth = (rotationDegrees == 90 || rotationDegrees == 270)
                    ? imageProxy.getHeight()
                    : imageProxy.getWidth();
            int imageHeight = (rotationDegrees == 90 || rotationDegrees == 270)
                    ? imageProxy.getWidth()
                    : imageProxy.getHeight();

            faceDetector.process(inputImage)
                    .addOnSuccessListener(faces -> {
                        try {
                            handleDetectedFaces(faces, imageWidth, imageHeight, imageProxy, rotationDegrees);
                        } catch (Exception e) {
                            Log.e(TAG, "Error procesando rostros", e);
                            resetStability();
                            setPoseReady(false, null, null);
                        }
                    })
                    .addOnFailureListener(e -> {
                        Log.e(TAG, "Error en detección facial", e);
                        resetStability();
                        setPoseReady(false, null, null);
                    })
                    .addOnCompleteListener(task -> imageProxy.close());
        } catch (Exception e) {
            Log.e(TAG, "Error en processImageProxy", e);
            imageProxy.close();
        }
    }

    private void handleDetectedFaces(List<Face> faces,
                                     int frameWidth,
                                     int frameHeight,
                                     @NonNull ImageProxy imageProxy,
                                     int rotationDegrees) {
        long now = SystemClock.elapsedRealtime();

        if (isActivityDestroyed || currentPoseIndex >= poseSequence.length || isCapturing) {
            resetStability();
            setPoseReady(false, null, null);
            return;
        }

        if (now < cooldownUntilMs) {
            resetStability();
            setPoseReady(false, null, null);
            return;
        }

        if (faces.isEmpty()) {
            resetStability();
            setPoseReady(false, null, null);
            updateStatus("No se detecta ningún rostro", Color.parseColor("#FF5252"));
            return;
        }

        if (faces.size() > 1) {
            resetStability();
            setPoseReady(false, null, null);
            updateStatus("Solo debe haber un rostro en cámara", Color.parseColor("#FF5252"));
            return;
        }

        Face face = faces.get(0);
        Rect bounds = face.getBoundingBox();

        float widthRatio = (float) bounds.width() / frameWidth;
        float heightRatio = (float) bounds.height() / frameHeight;
        float faceSize = Math.max(widthRatio, heightRatio);

        float centerX = bounds.exactCenterX() / frameWidth;
        float centerY = bounds.exactCenterY() / frameHeight;

        if (faceSize < 0.25f) {
            resetStability();
            setPoseReady(false, null, null);
            updateStatus("Acércate más a la cámara", Color.parseColor("#FFEA00"));
            return;
        }

        if (faceSize > 0.78f) {
            resetStability();
            setPoseReady(false, null, null);
            updateStatus("Aléjate un poco de la cámara", Color.parseColor("#FFEA00"));
            return;
        }

        if (centerX < 0.28f || centerX > 0.72f || centerY < 0.22f || centerY > 0.78f) {
            resetStability();
            setPoseReady(false, null, null);
            updateStatus("Centra tu rostro en el marco", Color.parseColor("#FFEA00"));
            return;
        }

        boolean livenessOk = livenessEvaluator != null && livenessEvaluator.update(
                face.getHeadEulerAngleY(),
                face.getLeftEyeOpenProbability(),
                face.getRightEyeOpenProbability(),
                face.getSmilingProbability(),
                now
        );

        if (!livenessOk) {
            resetStability();
            setPoseReady(false, null, null);
            updateStatus(
                    livenessEvaluator != null ? livenessEvaluator.getStatusInstruction() : "Completa el liveness",
                    Color.parseColor("#FFEA00")
            );
            return;
        }
        updatePoseUi();

        PoseType targetPose = getCurrentPose();
        float yaw = face.getHeadEulerAngleY();

        if (!isPoseAngleValid(targetPose, yaw)) {
            resetStability();
            setPoseReady(false, null, null);
            updateStatus(targetPose.angleAdjustmentHint + " (yaw: " + Math.round(yaw) + "°)",
                    Color.parseColor("#FFEA00"));
            return;
        }

        if (validPoseStartTimeMs == 0L) {
            validPoseStartTimeMs = now;
        }

        long elapsedStableMs = now - validPoseStartTimeMs;

        if (elapsedStableMs >= STABILITY_DURATION_MS) {
            Bitmap uprightBitmap = toUprightBitmapSafe(imageProxy, rotationDegrees);
            if (uprightBitmap != null) {
                executeCapture(uprightBitmap, new Rect(bounds));
            }
        } else {
            int progressPercent = (int) Math.min(100, (elapsedStableMs * 100L) / STABILITY_DURATION_MS);
            updateStatus("Liveness OK · Mantén la pose... " + progressPercent + "%", Color.parseColor("#00E676"));
        }
    }

    private void resetStability() {
        validPoseStartTimeMs = 0L;
    }

    private boolean isPoseAngleValid(PoseType pose, float yaw) {
        switch (pose) {
            case FRONTAL:
                return Math.abs(yaw) <= 12f;
            case LATERAL_DERECHO:
                return yaw >= 18f && yaw <= 55f;
            case LATERAL_IZQUIERDO:
                return yaw <= -18f && yaw >= -55f;
            default:
                return false;
        }
    }

    private void setPoseReady(boolean ready, Bitmap frameBitmap, Rect faceBounds) {
        isCurrentPoseReady = ready;
        latestFrameBitmap = ready ? frameBitmap : null;
        latestFaceBounds = ready ? faceBounds : null;
        boolean livenessDone = livenessEvaluator != null && livenessEvaluator.isChallengeCompleted();

        runOnUiThread(() -> {
            if (isActivityDestroyed) return;
            if (btnCapturePose != null && currentPoseIndex < poseSequence.length) {
                btnCapturePose.setEnabled(ready && livenessDone);
            }
        });
    }

    private synchronized void executeCapture(Bitmap frameToCrop, Rect bounds) {
        if (isActivityDestroyed || isCapturing || frameToCrop == null || currentPoseIndex >= poseSequence.length) {
            return;
        }

        isCapturing = true;
        resetStability();
        setPoseReady(false, null, null);

        PoseType capturedPose = getCurrentPose();
        Bitmap croppedFace = cropFaceBitmapWithMargin(frameToCrop, bounds, FACE_CROP_MARGIN_RATIO);
        capturedPoseBitmaps.put(capturedPose, croppedFace != null ? croppedFace : frameToCrop);

        currentPoseIndex++;
        cooldownUntilMs = SystemClock.elapsedRealtime() + POST_CAPTURE_COOLDOWN_MS;

        if (currentPoseIndex < poseSequence.length) {
            updatePoseUi();
            updateStatus("Pose capturada. Prepárate para la siguiente", Color.parseColor("#7DD3FC"));
            isCapturing = false;
        } else {
            updateStatus("Calculando similitud facial...", Color.parseColor("#7DD3FC"));
            final long startProcessingMs = SystemClock.elapsedRealtime();

            cameraExecutor.execute(() -> {
                if (isActivityDestroyed || embeddingEngine == null) {
                    isCapturing = false;
                    return;
                }

                float[] embFrontal = extractNormalizedEmbedding(capturedPoseBitmaps.get(PoseType.FRONTAL));
                float[] embDer = extractNormalizedEmbedding(capturedPoseBitmaps.get(PoseType.LATERAL_DERECHO));
                float[] embIzq = extractNormalizedEmbedding(capturedPoseBitmaps.get(PoseType.LATERAL_IZQUIERDO));

                float[] refEmb = (MainActivity.officialReferenceBitmap != null && !MainActivity.officialReferenceBitmap.isRecycled())
                        ? extractNormalizedEmbedding(MainActivity.officialReferenceBitmap)
                        : null;

                lastEmbeddingSize = embeddingEngine.getEmbeddingSize();
                hasReferenceComparison = (refEmb != null);
                boolean livenessDone = livenessEvaluator != null && livenessEvaluator.isChallengeCompleted();

                if (refEmb != null) {
                    lastSimFrontal = FaceEmbeddingEngine.cosineSimilarity(refEmb, embFrontal);
                    lastSimDer = FaceEmbeddingEngine.cosineSimilarity(refEmb, embDer);
                    lastSimIzq = FaceEmbeddingEngine.cosineSimilarity(refEmb, embIzq);
                    lastAvgSim = (lastSimFrontal + lastSimDer + lastSimIzq) / 3f;

                    isIdentityVerified = (lastSimFrontal >= MIN_FRONTAL_SIMILARITY)
                            && (lastAvgSim >= COSINE_THRESHOLD)
                            && livenessDone;

                    long elapsedMs = SystemClock.elapsedRealtime() - startProcessingMs;
                    lastLatencyMs = elapsedMs;

                    Log.d(TAG, String.format(
                            Locale.US,
                            "Dim embedding: %d | Sim F/D/I: %.2f / %.2f / %.2f | Prom: %.2f | Liveness: %s | Verificado: %s | Latencia: %d ms",
                            lastEmbeddingSize,
                            lastSimFrontal,
                            lastSimDer,
                            lastSimIzq,
                            lastAvgSim,
                            livenessDone,
                            isIdentityVerified,
                            elapsedMs
                    ));

                    String statusMsg = isIdentityVerified
                            ? String.format(Locale.US, "VERIFICADO (Prom: %.2f ≥ %.2f)", lastAvgSim, COSINE_THRESHOLD)
                            : String.format(Locale.US, "NO VERIFICADO (Prom: %.2f < %.2f)", lastAvgSim, COSINE_THRESHOLD);
                    int statusColor = isIdentityVerified
                            ? Color.parseColor("#00E676")
                            : Color.parseColor("#FF5252");
                    updateStatus(statusMsg, statusColor);
                } else {
                    lastLatencyMs = SystemClock.elapsedRealtime() - startProcessingMs;
                    Log.w(TAG, "MainActivity.officialReferenceBitmap es null; no se calculó similitud.");
                    updateStatus("3 poses capturadas (sin foto de referencia)", Color.parseColor("#FFEA00"));
                }

                final long finalLatencyMs = lastLatencyMs;
                runOnUiThread(() -> {
                    if (isActivityDestroyed) return;
                    if (txtPoseStep != null) {
                        txtPoseStep.setText("CAPTURA COMPLETADA · 3/3");
                    }
                    if (txtPoseHint != null) {
                        txtPoseHint.setText(hasReferenceComparison
                                ? String.format(Locale.US, "F: %.2f · D: %.2f · I: %.2f · %d ms",
                                lastSimFrontal, lastSimDer, lastSimIzq, finalLatencyMs)
                                : String.format(Locale.US, "Evaluación sin referencia · %d ms", finalLatencyMs));
                    }
                    if (btnCapturePose != null) {
                        btnCapturePose.setEnabled(true);
                        btnCapturePose.setText("Ver resultado / Finalizar");
                    }
                    openResultScreen(finalLatencyMs);
                });

                isCapturing = false;
            });
        }
    }

    private Bitmap cropFaceBitmapWithMargin(Bitmap source, Rect bounds, float marginRatio) {
        if (source == null || bounds == null) {
            return null;
        }
        try {
            int padX = Math.round(bounds.width() * marginRatio);
            int padY = Math.round(bounds.height() * marginRatio);

            int left = Math.max(0, bounds.left - padX);
            int top = Math.max(0, bounds.top - padY);
            int right = Math.min(source.getWidth(), bounds.right + padX);
            int bottom = Math.min(source.getHeight(), bounds.bottom + padY);

            int width = right - left;
            int height = bottom - top;
            if (width <= 0 || height <= 0) {
                return null;
            }
            return Bitmap.createBitmap(source, left, top, width, height);
        } catch (Exception e) {
            Log.e(TAG, "Error recortando rostro", e);
            return null;
        }
    }

    private Bitmap toUprightBitmapSafe(@NonNull ImageProxy imageProxy, int rotationDegrees) {
        try {
            Bitmap rawBitmap = imageProxy.toBitmap();
            if (rawBitmap == null) {
                return null;
            }
            if (rotationDegrees == 0) {
                return rawBitmap;
            }
            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            Bitmap rotated = Bitmap.createBitmap(
                    rawBitmap, 0, 0, rawBitmap.getWidth(), rawBitmap.getHeight(), matrix, true);
            if (rotated != rawBitmap && !rawBitmap.isRecycled()) {
                rawBitmap.recycle();
            }
            return rotated;
        } catch (Exception e) {
            Log.e(TAG, "Error convirtiendo ImageProxy a Bitmap", e);
            return null;
        }
    }

    private void updateStatus(String message, int color) {
        runOnUiThread(() -> {
            if (isActivityDestroyed) return;
            if (txtStatus != null) {
                txtStatus.setText(message);
                txtStatus.setTextColor(color);
            }
        });
    }

    @Override
    protected void onDestroy() {
        isActivityDestroyed = true;

        if (cameraProvider != null) {
            try {
                cameraProvider.unbindAll();
            } catch (Exception e) {
                Log.w(TAG, "Error al liberar cameraProvider", e);
            }
            cameraProvider = null;
        }

        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
            cameraExecutor = null;
        }

        if (faceDetector != null) {
            try {
                faceDetector.close();
            } catch (Exception e) {
                Log.w(TAG, "Error cerrando faceDetector", e);
            }
            faceDetector = null;
        }

        if (embeddingEngine != null) {
            try {
                embeddingEngine.close();
            } catch (Exception e) {
                Log.w(TAG, "Error cerrando embeddingEngine", e);
            }
            embeddingEngine = null;
        }

        super.onDestroy();
    }
}
package com.example.reconocimentofacial;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.io.InputStream;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final float FACE_CROP_MARGIN_RATIO = 0.15f;

    public static Bitmap officialReferenceBitmap = null;

    private CardView cardDocUpload;
    private CardView cardFaceVerification;
    private ImageView imgOfficialPhoto;
    private TextView txtDocStatus;
    private Button btnLogoutMain;

    private FaceDetector faceDetector;
    private SecureStorageManager storageManager;

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    handleSelectedImageUri(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        cardDocUpload = findViewById(R.id.cardDocUpload);
        cardFaceVerification = findViewById(R.id.cardFaceVerification);
        imgOfficialPhoto = findViewById(R.id.imgOfficialPhoto);
        txtDocStatus = findViewById(R.id.txtDocStatus);
        btnLogoutMain = findViewById(R.id.btnLogoutMain);

        storageManager = new SecureStorageManager(this);

        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .build();
        faceDetector = FaceDetection.getClient(options);

        refreshReferenceUi();

        if (cardDocUpload != null) {
            cardDocUpload.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        }

        if (cardFaceVerification != null) {
            cardFaceVerification.setOnClickListener(v -> {
                if (officialReferenceBitmap == null || officialReferenceBitmap.isRecycled()) {
                    Toast.makeText(this, "Primero sube y valida una foto de referencia", Toast.LENGTH_SHORT).show();
                    return;
                }
                startActivity(new Intent(MainActivity.this, CameraActivity.class));
            });
        }

        if (btnLogoutMain != null) {
            btnLogoutMain.setOnClickListener(v -> logoutAndReturnToLogin());
        }
        Button btnVerHistorial = findViewById(R.id.btnVerHistorial);
        if (btnVerHistorial != null) {
            btnVerHistorial.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, HistoryActivity.class);
                startActivity(intent);
            });
        }

        Button btnClearHistory = findViewById(R.id.btnClearHistory);
        if (btnClearHistory != null) {
            btnClearHistory.setOnClickListener(v -> {
                new VerificationHistoryStore(this).clearHistory();
                Toast.makeText(this, "Historial limpiado", Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void logoutAndReturnToLogin() {
        if (storageManager != null) {
            storageManager.clearActiveSession();
        }
        Intent intent = new Intent(MainActivity.this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        finish();
    }

    private void refreshReferenceUi() {
        boolean hasValidReference = (officialReferenceBitmap != null && !officialReferenceBitmap.isRecycled());
        if (hasValidReference && imgOfficialPhoto != null) {
            imgOfficialPhoto.setImageBitmap(officialReferenceBitmap);
        }
        if (txtDocStatus != null) {
            txtDocStatus.setText(hasValidReference
                    ? "✓ Foto oficial recortada y lista (1 rostro)"
                    : "Toca para seleccionar una imagen");
        }
        if (cardFaceVerification != null) {
            cardFaceVerification.setAlpha(hasValidReference ? 1.0f : 0.55f);
        }
    }

    private void handleSelectedImageUri(@NonNull Uri uri) {
        try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
            if (inputStream == null) {
                Toast.makeText(this, "No se pudo abrir la imagen seleccionada", Toast.LENGTH_SHORT).show();
                return;
            }

            Bitmap decoded = BitmapFactory.decodeStream(inputStream);
            if (decoded == null) {
                Toast.makeText(this, "La imagen seleccionada no es válida", Toast.LENGTH_SHORT).show();
                return;
            }

            InputImage inputImage = InputImage.fromBitmap(decoded, 0);
            faceDetector.process(inputImage)
                    .addOnSuccessListener(faces -> {
                        if (faces.size() == 1) {
                            Rect bounds = faces.get(0).getBoundingBox();
                            Bitmap cropped = cropFaceWithMargin(decoded, bounds, FACE_CROP_MARGIN_RATIO);
                            Bitmap nextBitmap = (cropped != null) ? cropped : decoded;

                            if (officialReferenceBitmap != null
                                    && officialReferenceBitmap != nextBitmap
                                    && !officialReferenceBitmap.isRecycled()) {
                                officialReferenceBitmap.recycle();
                            }
                            officialReferenceBitmap = nextBitmap;

                            if (imgOfficialPhoto != null) {
                                imgOfficialPhoto.setImageBitmap(officialReferenceBitmap);
                            }
                            if (txtDocStatus != null) {
                                txtDocStatus.setText("✓ Foto oficial validada y recortada (1 rostro)");
                            }
                            if (cardFaceVerification != null) {
                                cardFaceVerification.setAlpha(1.0f);
                            }
                        } else if (faces.isEmpty()) {
                            officialReferenceBitmap = null;
                            if (txtDocStatus != null) {
                                txtDocStatus.setText("✗ No se detectó ningún rostro en la imagen");
                            }
                            if (cardFaceVerification != null) {
                                cardFaceVerification.setAlpha(0.55f);
                            }
                            Toast.makeText(this, "Selecciona una foto con 1 rostro visible", Toast.LENGTH_SHORT).show();
                        } else {
                            officialReferenceBitmap = null;
                            if (txtDocStatus != null) {
                                txtDocStatus.setText("✗ Se detectaron " + faces.size() + " rostros (debe haber 1)");
                            }
                            if (cardFaceVerification != null) {
                                cardFaceVerification.setAlpha(0.55f);
                            }
                            Toast.makeText(this, "La foto de referencia debe tener solo 1 rostro", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .addOnFailureListener(e -> {
                        Log.e(TAG, "Error en detección facial de foto oficial", e);
                        Toast.makeText(this, "Error al analizar la foto de referencia", Toast.LENGTH_SHORT).show();
                    });

        } catch (Exception e) {
            Log.e(TAG, "Error leyendo imagen de referencia", e);
            Toast.makeText(this, "Error al cargar la imagen", Toast.LENGTH_SHORT).show();
        }
    }

    public static Bitmap cropFaceWithMargin(Bitmap source, Rect bounds, float marginRatio) {
        if (source == null || bounds == null) {
            return source;
        }
        int padX = Math.round(bounds.width() * marginRatio);
        int padY = Math.round(bounds.height() * marginRatio);

        int left = Math.max(0, bounds.left - padX);
        int top = Math.max(0, bounds.top - padY);
        int right = Math.min(source.getWidth(), bounds.right + padX);
        int bottom = Math.min(source.getHeight(), bounds.bottom + padY);

        int width = right - left;
        int height = bottom - top;
        if (width <= 0 || height <= 0) {
            return source;
        }
        return Bitmap.createBitmap(source, left, top, width, height);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (faceDetector != null) {
            faceDetector.close();
            faceDetector = null;
        }
    }
}
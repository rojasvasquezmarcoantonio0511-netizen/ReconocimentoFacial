package com.example.reconocimentofacial;

import android.graphics.Bitmap;
import android.graphics.Color;

public class FacePreprocessor {

    private FacePreprocessor() {
    }

    /**
     * Ajusta brillo/contraste de forma suave usando luminancia (Y) y normaliza
     * la media de luminancia hacia un valor objetivo (~128) para estabilizar
     * la entrada previa al redimensionado del modelo de embeddings.
     */
    public static Bitmap normalizeIllumination(Bitmap faceBitmap) {
        if (faceBitmap == null || faceBitmap.isRecycled()) {
            return faceBitmap;
        }

        int width = faceBitmap.getWidth();
        int height = faceBitmap.getHeight();
        int totalPixels = width * height;
        if (totalPixels <= 0) {
            return faceBitmap;
        }

        int[] pixels = new int[totalPixels];
        faceBitmap.getPixels(pixels, 0, width, 0, 0, width, height);

        double sumLuma = 0.0;
        for (int color : pixels) {
            int r = Color.red(color);
            int g = Color.green(color);
            int b = Color.blue(color);
            double y = 0.299 * r + 0.587 * g + 0.114 * b;
            sumLuma += y;
        }

        double meanLuma = sumLuma / totalPixels;
        if (meanLuma < 1.0) {
            meanLuma = 1.0;
        }

        // Ganancia acotada para evitar sobre-exposición o ruido excesivo
        double targetLuma = 128.0;
        double gain = targetLuma / meanLuma;
        gain = Math.max(0.65, Math.min(1.60, gain));

        int[] outPixels = new int[totalPixels];
        for (int i = 0; i < totalPixels; i++) {
            int c = pixels[i];
            int a = Color.alpha(c);
            int r = clampByte((int) Math.round(Color.red(c) * gain));
            int g = clampByte((int) Math.round(Color.green(c) * gain));
            int b = clampByte((int) Math.round(Color.blue(c) * gain));
            outPixels[i] = Color.argb(a, r, g, b);
        }

        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        result.setPixels(outPixels, 0, width, 0, 0, width, height);
        return result;
    }

    public static Bitmap resizeCentered(Bitmap bitmap, int targetWidth, int targetHeight) {
        if (bitmap == null || bitmap.isRecycled()) {
            return null;
        }
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true);
    }

    private static int clampByte(int value) {
        if (value < 0) return 0;
        if (value > 255) return 255;
        return value;
    }
}
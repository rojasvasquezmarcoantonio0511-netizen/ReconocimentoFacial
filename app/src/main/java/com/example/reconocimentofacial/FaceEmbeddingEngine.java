package com.example.reconocimentofacial;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;

import org.tensorflow.lite.Interpreter;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;

public class FaceEmbeddingEngine {

    private static final int INPUT_WIDTH = 112;
    private static final int INPUT_HEIGHT = 112;
    private static final int CHANNELS = 3;
    private static final int BYTES_PER_FLOAT = 4;

    private final Interpreter interpreter;
    private final int embeddingSize;
    private final ByteBuffer inputBuffer;

    public FaceEmbeddingEngine(Context context, String assetModelName) throws IOException {
        MappedByteBuffer modelBuffer = loadModelFile(context, assetModelName);
        Interpreter.Options options = new Interpreter.Options();
        options.setNumThreads(4);

        this.interpreter = new Interpreter(modelBuffer, options);

        int[] outputShape = interpreter.getOutputTensor(0).shape();
        this.embeddingSize = outputShape[outputShape.length - 1];

        int totalInputBytes = 1 * INPUT_WIDTH * INPUT_HEIGHT * CHANNELS * BYTES_PER_FLOAT;
        this.inputBuffer = ByteBuffer.allocateDirect(totalInputBytes);
        this.inputBuffer.order(ByteOrder.nativeOrder());
    }

    private MappedByteBuffer loadModelFile(Context context, String assetModelName) throws IOException {
        AssetFileDescriptor fileDescriptor = context.getAssets().openFd(assetModelName);
        try (FileInputStream inputStream = new FileInputStream(fileDescriptor.getFileDescriptor())) {
            FileChannel fileChannel = inputStream.getChannel();
            long startOffset = fileDescriptor.getStartOffset();
            long declaredLength = fileDescriptor.getDeclaredLength();
            return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength);
        }
    }

    public int getEmbeddingSize() {
        return embeddingSize;
    }

    public float[] extractEmbedding(Bitmap faceBitmap) {
        if (faceBitmap == null || faceBitmap.isRecycled()) {
            return null;
        }

        Bitmap resized = Bitmap.createScaledBitmap(faceBitmap, INPUT_WIDTH, INPUT_HEIGHT, true);
        preprocessBitmapToBuffer(resized);
        if (resized != faceBitmap && !resized.isRecycled()) {
            resized.recycle();
        }

        float[][] output = new float[1][embeddingSize];
        interpreter.run(inputBuffer, output);

        return l2Normalize(output[0]);
    }

    private void preprocessBitmapToBuffer(Bitmap bitmap) {
        inputBuffer.rewind();
        int[] pixels = new int[INPUT_WIDTH * INPUT_HEIGHT];
        bitmap.getPixels(pixels, 0, INPUT_WIDTH, 0, 0, INPUT_WIDTH, INPUT_HEIGHT);

        for (int pixel : pixels) {
            float r = ((pixel >> 16) & 0xFF) - 127.5f;
            float g = ((pixel >> 8) & 0xFF) - 127.5f;
            float b = (pixel & 0xFF) - 127.5f;

            inputBuffer.putFloat(r / 128.0f);
            inputBuffer.putFloat(g / 128.0f);
            inputBuffer.putFloat(b / 128.0f);
        }
    }

    public static float[] l2Normalize(float[] vector) {
        if (vector == null || vector.length == 0) {
            return vector;
        }
        double sumSquares = 0.0;
        for (float v : vector) {
            sumSquares += (double) v * v;
        }
        double norm = Math.sqrt(sumSquares);
        if (norm < 1e-10) {
            return vector;
        }
        float[] normalized = new float[vector.length];
        for (int i = 0; i < vector.length; i++) {
            normalized[i] = (float) (vector[i] / norm);
        }
        return normalized;
    }

    public static float cosineSimilarity(float[] embA, float[] embB) {
        if (embA == null || embB == null || embA.length != embB.length || embA.length == 0) {
            return -1f;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;

        for (int i = 0; i < embA.length; i++) {
            dot += (double) embA[i] * embB[i];
            normA += (double) embA[i] * embA[i];
            normB += (double) embB[i] * embB[i];
        }

        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        if (denom < 1e-10) {
            return -1f;
        }
        return (float) (dot / denom);
    }

    public void close() {
        interpreter.close();
    }
}
package dev.synctablet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;

/**
 * Sacar el texto de una página escaneada (OCR) para leerla en voz alta. Lo hace
 * la librería nativa con los modelos de Ocrs que van dentro de la app (assets/ocr),
 * sin internet. Tarda: se llama fuera del hilo de la pantalla.
 */
final class Ocr {
    private static long handle;
    private static boolean failed;
    /** Más ancho no lee mejor y tarda más. */
    private static final int MAX_W = 1800;

    private Ocr() {
    }

    /** ¿Esta página es una imagen (un escaneo, una foto de PDF) a la que aún no se le buscó texto? */
    static boolean needs(Ink.Page p) {
        return p.bgAsset != null && (p.bgText == null || p.bgText.isEmpty());
    }

    static synchronized boolean ready(Context c) {
        if (handle != 0) return true;
        if (failed || !Native.available()) return false;
        try {
            handle = Native.ocrOpen(bytes(c, "ocr/text-detection.onnx"), bytes(c, "ocr/text-recognition.onnx"));
        } catch (Throwable e) {
            android.util.Log.w("SyncTablet", "OCR sin modelos", e);
        }
        failed = handle == 0;
        return handle != 0;
    }

    /** El texto de la imagen de la página; "" si no se ve texto, null si no se pudo leer. */
    static String readPage(Context c, File image) {
        if (!ready(c) || image == null || !image.exists()) return null;
        Bitmap b = BitmapFactory.decodeFile(image.getPath());
        if (b == null) return null;
        try {
            return read(b);
        } finally {
            b.recycle();
        }
    }

    static synchronized String read(Bitmap src) {
        if (handle == 0) return null;
        Bitmap b = src;
        if (b.getWidth() > MAX_W) b = Bitmap.createScaledBitmap(src, MAX_W, Math.max(1, Math.round(src.getHeight() * (MAX_W / (float) src.getWidth()))), true);
        if (b.getConfig() != Bitmap.Config.ARGB_8888) b = b.copy(Bitmap.Config.ARGB_8888, false);
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(b.getWidth() * b.getHeight() * 4);
        b.copyPixelsToBuffer(buf);
        String text = Native.ocrRead(handle, buf.array(), b.getWidth(), b.getHeight());
        if (b != src) b.recycle();
        return text;
    }

    private static byte[] bytes(Context c, String name) throws java.io.IOException {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
            byte[] chunk = new byte[1 << 16];
            for (int n; (n = in.read(chunk)) > 0; ) out.write(chunk, 0, n);
            return out.toByteArray();
        }
    }
}

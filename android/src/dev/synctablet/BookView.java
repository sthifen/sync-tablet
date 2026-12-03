package dev.synctablet;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.View;
import android.widget.OverScroller;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * El cuaderno para leer, como un libro de verdad.
 *
 * - Libro: dos hojas abiertas (una con la pantalla de pie); se pasan con el dedo,
 *   doblándose sobre el lomo, con un roce de papel bajito.
 * - Manga: las hojas una debajo de otra, de ancho completo, para leer bajando.
 *
 * En los dos: zoom con dos dedos (doble toque: acercar y volver), papel blanco,
 * crema, sepia o noche con textura, y una cinta de marcador «hasta aquí leí».
 * Con el lápiz (S Pen) se escribe, se resalta y se borra encima; los dedos
 * siguen pasando hojas y haciendo zoom. Lo escrito queda en el cuaderno.
 */
final class BookView extends View {
    interface Listener {
        /** La primera página a la vista cambió. */
        void onBookPage(int first);

        /** Tocaron el centro: enseñar u ocultar los controles. */
        void onBookTap();

        /** Un trazo nuevo en la página (en unidades de la hoja). */
        default void onBookStroke(int page, Ink.Stroke s) {
        }

        /** La goma pasó por (x, y) de la página: ¿borró algo? */
        default boolean onBookErase(int page, float x, float y, float r) {
            return false;
        }
    }

    static final int INK_NONE = 0, INK_PEN = 1, INK_HIGHLIGHT = 2, INK_ERASER = 3;
    private int inkTool = INK_NONE, inkColor = 0xFF111827, pressureMode = InkView.PRESSURE_NORMAL;
    private float inkWidth = 3;
    /** Dónde quedó cada página en la pantalla en el último dibujo (para el lápiz). */
    private final java.util.HashMap<Integer, RectF> shown = new java.util.HashMap<>();
    private float drawShift;
    private Ink.Stroke inkStroke;
    private int inkPage = -1;
    private final Path inkPath = new Path();
    private final Paint inkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Qué hace el lápiz: nada (leer), escribir, resaltar o borrar. */
    void setInk(int tool, int color, float width) {
        inkTool = tool;
        inkColor = color;
        inkWidth = width;
    }

    int inkTool() {
        return inkTool;
    }

    void setPressureMode(int m) {
        pressureMode = m;
    }

    static final int BOOK = 0, MANGA = 1;
    static final int PAPER_WHITE = 0, PAPER_CREAM = 1, PAPER_SEPIA = 2, PAPER_NIGHT = 3;
    static final String[] PAPER_NAMES = {"Blanco", "Crema", "Sepia", "Noche"};
    private static final float MANGA_GAP = 18;

    private final List<Ink.Page> pages;
    private final PageRenderer renderer;
    private final Listener listener;
    private final boolean dark;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grain = new Paint();
    private int mode = BOOK, paper = PAPER_CREAM;
    private int bookmark = -1;
    private boolean sound = true;
    /** Primera página de la doble página que se ve (libro) o la de arriba (manga). */
    private int first;
    /** Pasando hoja: -1 hacia atrás, 1 hacia delante, 0 quieto; `turn` de 0 a 1. */
    private int dir;
    private float turn, downX, downY, startX, startY;
    private boolean dragging, panning;
    private ValueAnimator anim;
    /** Zoom y desplazamiento de la vista (en píxeles de pantalla). */
    private float zoom = 1, panX, panY;
    /** Manga: cuánto se bajó (en píxeles con zoom 1). */
    private float scrollY;
    private final OverScroller fling;
    private VelocityTracker velocity;
    private final ScaleGestureDetector scaler;
    private final GestureDetector taps;
    private android.media.SoundPool sounds;
    private int turnSound;
    private long cachedBytes;
    private final LinkedHashMap<String, Bitmap> cache = new LinkedHashMap<String, Bitmap>(16, 0.75f, true);

    BookView(Context c, List<Ink.Page> pages, int start, boolean dark, Listener listener) {
        super(c);
        this.pages = pages;
        this.dark = dark;
        this.listener = listener;
        renderer = new PageRenderer(c);
        renderer.setDark(dark);
        first = start;
        fling = new OverScroller(c);
        grain.setShader(new BitmapShader(noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAt(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                animateZoom(zoom > 1.05f ? 1 : 2.2f, e.getX(), e.getY());
                return true;
            }
        });
    }

    // ---- Ajustes ----

    void setMode(int m) {
        if (m == mode) return;
        int at = first;
        mode = m;
        zoom = 1;
        panX = panY = 0;
        dir = 0;
        if (mode == MANGA) post(() -> scrollToPage(at));
        else first = spread() ? at - at % 2 : at;
        listener.onBookPage(first);
        invalidate();
    }

    int mode() {
        return mode;
    }

    void setPaper(int p) {
        paper = p;
        invalidate();
    }

    int paper() {
        return paper;
    }

    /** Algo cambió en las hojas (un post-it): se vuelven a dibujar. */
    void refresh() {
        clearCache();
        invalidate();
    }

    void setBookmark(int page) {
        bookmark = page;
        invalidate();
    }

    void setSound(boolean on) {
        sound = on;
    }

    // ---- Medidas ----

    /** Dos páginas a la vez si la pantalla está acostada. */
    boolean spread() {
        return mode == BOOK && getWidth() > getHeight() * 1.15f;
    }

    private int step() {
        return spread() ? 2 : 1;
    }

    int first() {
        return first;
    }

    /** Lleva el libro a la página i. */
    void showPage(int i) {
        i = Math.max(0, Math.min(pages.size() - 1, i));
        if (mode == MANGA) {
            if (i != first) scrollToPage(i);
            return;
        }
        int f = spread() ? i - i % 2 : i;
        if (f == first) return;
        first = f;
        listener.onBookPage(first);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        clearCache();
        if (spread()) first -= first % 2;
        if (mode == MANGA) post(() -> scrollToPage(first));
        listener.onBookPage(first);
    }

    /** Medidas de una página en pantalla (libro), sin zoom. */
    private RectF slot(boolean right) {
        float availH = getHeight() - getPaddingTop() - getPaddingBottom();
        float m = Math.max(4, availH * 0.012f), h = availH - 2 * m;
        float w = h * Ink.W / Ink.H;
        boolean two = spread();
        float maxW = (getWidth() - 2 * m) / (two ? 2 : 1);
        if (w > maxW) {
            w = maxW;
            h = w * Ink.H / Ink.W;
        }
        float top = getPaddingTop() + (availH - h) / 2, spine = getWidth() / 2f;
        if (!two) return new RectF(spine - w / 2, top, spine + w / 2, top + h);
        return right ? new RectF(spine, top, spine + w, top + h) : new RectF(spine - w, top, spine, top + h);
    }

    /** Manga: ancho de las hojas (casi toda la pantalla, sin pasarse en una tablet acostada). */
    private float mangaWidth() {
        return Math.min(getWidth() * 0.96f, getHeight() * 1.05f);
    }

    private float mangaHeight(int i) {
        Ink.Page p = pages.get(i);
        return mangaWidth() * p.h() / p.w();
    }

    private float mangaTop(int i) {
        float y = getPaddingTop() + 12;
        for (int k = 0; k < i; k++) y += mangaHeight(k) + MANGA_GAP;
        return y;
    }

    private float maxScroll() {
        return Math.max(0, mangaTop(pages.size()) + getPaddingBottom() - getHeight());
    }

    private void scrollToPage(int i) {
        scrollY = Math.max(0, Math.min(maxScroll(), mangaTop(i) - getPaddingTop() - 12));
        updateMangaFirst();
        invalidate();
    }

    private void updateMangaFirst() {
        float mid = scrollY + getHeight() * 0.3f;
        int f = 0;
        for (int i = 0; i < pages.size(); i++) if (mangaTop(i) <= mid) f = i;
        if (f != first) {
            first = f;
            listener.onBookPage(first);
        }
    }

    // ---- Papel ----

    /** Un grano de papel muy suave, en mosaico. */
    private static Bitmap noise() {
        int n = 96;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        java.util.Random r = new java.util.Random(7);
        int[] px = new int[n * n];
        for (int i = 0; i < px.length; i++) {
            int a = 4 + r.nextInt(10);
            px[i] = (a << 24) | (r.nextBoolean() ? 0x5A4630 : 0xFFFFFF);
        }
        b.setPixels(px, 0, n, 0, 0, n, n);
        return b;
    }

    private ColorMatrixColorFilter paperFilter() {
        if (dark) return null;
        switch (paper) {
            case PAPER_CREAM:
                return new ColorMatrixColorFilter(new ColorMatrix(new float[] {0.99f, 0, 0, 0, 0, 0, 0.96f, 0, 0, 0, 0, 0, 0.86f, 0, 0, 0, 0, 0, 1, 0}));
            case PAPER_SEPIA:
                return new ColorMatrixColorFilter(new ColorMatrix(new float[] {0.45f, 0.69f, 0.17f, 0, 0, 0.31f, 0.72f, 0.15f, 0, 0,
                        0.23f, 0.45f, 0.16f, 0, 0, 0, 0, 0, 1, 0}));
            case PAPER_NIGHT:
                // Hoja oscura y cálida, letra clara: menos luz en los ojos de noche.
                return new ColorMatrixColorFilter(new ColorMatrix(new float[] {-0.78f, 0, 0, 0, 228, 0, -0.74f, 0, 0, 212, 0, 0, -0.66f, 0, 186, 0, 0, 0, 1, 0}));
            default:
                return null;
        }
    }

    private int deskColor() {
        return dark || paper == PAPER_NIGHT ? 0xFF0E0D0C : 0xFF2A221B;
    }

    // ---- Dibujo ----

    private void clearCache() {
        for (Bitmap b : cache.values()) b.recycle();
        cache.clear();
        cachedBytes = 0;
    }

    private Bitmap bitmap(int i, int w, int h) {
        if (i < 0 || i >= pages.size() || w <= 0 || h <= 0) return null;
        String key = i + ":" + w + "x" + h;
        Bitmap b = cache.get(key);
        if (b != null) return b;
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(dark ? PageRenderer.DARK_SHEET : 0xFFFFFFFF);
        Ink.Page pg = pages.get(i);
        renderer.drawFitted(c, pg, w, h);
        // Los post-its de la hoja, encima (en el cuaderno van aparte del dibujo).
        if (!pg.notes.isEmpty()) {
            float k = Math.min(w / pg.w(), h / pg.h());
            c.save();
            c.translate((w - pg.w() * k) / 2, (h - pg.h() * k) / 2);
            c.scale(k, k);
            for (Ink.Note n : pg.notes) renderer.drawNote(c, n, false);
            c.restore();
        }
        cache.put(key, b);
        cachedBytes += (long) w * h * 4;
        // Unos 120 MB como mucho: se sueltan las más viejas.
        java.util.Iterator<Map.Entry<String, Bitmap>> it = cache.entrySet().iterator();
        while (cachedBytes > 120L << 20 && it.hasNext()) {
            Map.Entry<String, Bitmap> e = it.next();
            if (e.getValue() == b) continue;
            cachedBytes -= (long) e.getValue().getWidth() * e.getValue().getHeight() * 4;
            e.getValue().recycle();
            it.remove();
        }
        return b;
    }

    /** Una hoja en `r`, con el color del papel, su grano y el marcador si toca. */
    private void page(Canvas c, int i, RectF r) {
        // Con zoom se dibuja más grande para que la letra se vea nítida (hasta el doble).
        float q = Math.min(2f, Math.max(1f, Math.round(zoom * 2) / 2f));
        Bitmap b = bitmap(i, Math.round(r.width() * q), Math.round(r.height() * q));
        if (b == null) {
            paint.setColorFilter(null);
            paint.setColor(dark ? 0xFF2A2A2E : 0xFFE9E2D3);
            c.drawRect(r, paint);
            return;
        }
        if (dir == 0) {
            float y0 = r.top + drawShift, y1 = r.bottom + drawShift;
            shown.put(i, new RectF(panX + r.left * zoom, panY + y0 * zoom, panX + r.right * zoom, panY + y1 * zoom));
        }
        paint.setColorFilter(paperFilter());
        c.drawBitmap(b, null, r, paint);
        paint.setColorFilter(null);
        if (!dark) {
            c.save();
            c.clipRect(r);
            c.drawRect(r, grain);
            c.restore();
        }
        if (i == bookmark) ribbon(c, r);
    }

    /** La cinta roja del marcador, colgando del borde de arriba. */
    private void ribbon(Canvas c, RectF r) {
        float w = r.width() * 0.045f, h = r.height() * 0.13f, x = r.right - r.width() * 0.12f;
        Path p = new Path();
        p.moveTo(x, r.top - 4);
        p.lineTo(x + w, r.top - 4);
        p.lineTo(x + w, r.top + h);
        p.lineTo(x + w / 2, r.top + h - w * 0.6f);
        p.lineTo(x, r.top + h);
        p.close();
        paint.setColor(0xFFB91C1C);
        c.drawPath(p, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(deskColor());
        shown.clear();
        drawShift = 0;
        c.save();
        c.translate(panX, panY);
        c.scale(zoom, zoom);
        if (mode == MANGA) drawManga(c);
        else drawBook(c);
        c.restore();
        drawShift = 0;
        // El trazo que se está haciendo, encima; al soltar pasa a la hoja.
        if (inkStroke != null && !inkPath.isEmpty()) {
            RectF r = shown.get(inkPage);
            float k = r != null ? pageScale(inkPage, r) : 1;
            boolean hl = inkTool == INK_HIGHLIGHT;
            inkPaint.setStyle(Paint.Style.STROKE);
            inkPaint.setStrokeJoin(Paint.Join.ROUND);
            inkPaint.setStrokeCap(hl ? Paint.Cap.SQUARE : Paint.Cap.ROUND);
            inkPaint.setColor(hl ? (inkColor & 0x00FFFFFF) | 0x66000000 : inkColor);
            inkPaint.setStrokeWidth(Math.max(1.5f, inkWidth * k));
            c.drawPath(inkPath, inkPaint);
        }
    }

    /** Escala de la hoja i dibujada en `r` (pantalla). */
    private float pageScale(int i, RectF r) {
        Ink.Page p = pages.get(i);
        return Math.min(r.width() / p.w(), r.height() / p.h());
    }

    /** De la pantalla a la hoja: {página, x, y} o null si no cae en ninguna. */
    private float[] toPage(float sx, float sy) {
        for (Map.Entry<Integer, RectF> en : shown.entrySet()) {
            RectF r = en.getValue();
            if (!r.contains(sx, sy)) continue;
            int i = en.getKey();
            Ink.Page p = pages.get(i);
            float k = pageScale(i, r);
            float ox = r.left + (r.width() - p.w() * k) / 2, oy = r.top + (r.height() - p.h() * k) / 2;
            return new float[] {i, (sx - ox) / k, (sy - oy) / k};
        }
        return null;
    }

    /** Vuelve a dibujar una hoja (cambió lo escrito en ella). */
    void refreshPage(int i) {
        java.util.Iterator<Map.Entry<String, Bitmap>> it = cache.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Bitmap> e = it.next();
            if (!e.getKey().startsWith(i + ":")) continue;
            cachedBytes -= (long) e.getValue().getWidth() * e.getValue().getHeight() * 4;
            e.getValue().recycle();
            it.remove();
        }
        invalidate();
    }

    /** El lápiz: escribe, resalta o borra en la hoja donde empezó. */
    private boolean inkTouch(MotionEvent e) {
        int a = e.getActionMasked();
        boolean eraser = inkTool == INK_ERASER || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER;
        if (a == MotionEvent.ACTION_DOWN) {
            float[] at = toPage(e.getX(), e.getY());
            if (at == null) return true;
            inkPage = (int) at[0];
            inkPath.reset();
            if (eraser) {
                inkStroke = null;
                eraseAt(at);
                return true;
            }
            boolean hl = inkTool == INK_HIGHLIGHT;
            inkStroke = new Ink.Stroke(Ink.newId(), hl ? Ink.HIGHLIGHTER : Ink.PEN, inkColor, inkWidth);
            addPoint(e, -1);
            return true;
        }
        if (inkPage < 0) return true;
        if (a == MotionEvent.ACTION_MOVE) {
            if (eraser) {
                for (int h = 0; h < e.getHistorySize(); h++) {
                    float[] at = toPage(e.getHistoricalX(h), e.getHistoricalY(h));
                    if (at != null && (int) at[0] == inkPage) eraseAt(at);
                }
                float[] at = toPage(e.getX(), e.getY());
                if (at != null && (int) at[0] == inkPage) eraseAt(at);
                return true;
            }
            if (inkStroke == null) return true;
            for (int h = 0; h < e.getHistorySize(); h++) addPoint(e, h);
            addPoint(e, -1);
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            if (inkStroke != null && inkStroke.n > 0 && a == MotionEvent.ACTION_UP) {
                listener.onBookStroke(inkPage, inkStroke);
                refreshPage(inkPage);
            }
            inkStroke = null;
            inkPath.reset();
            inkPage = -1;
            invalidate();
        }
        return true;
    }

    private void eraseAt(float[] at) {
        RectF r = shown.get(inkPage);
        float k = r != null ? pageScale(inkPage, r) : 1;
        // Unos 12 px de pantalla de alcance, sea cual sea el zoom.
        if (listener.onBookErase(inkPage, at[1], at[2], 12 * getResources().getDisplayMetrics().density / k)) refreshPage(inkPage);
    }

    private void addPoint(MotionEvent e, int h) {
        float sx = h < 0 ? e.getX() : e.getHistoricalX(h), sy = h < 0 ? e.getY() : e.getHistoricalY(h);
        RectF r = shown.get(inkPage);
        if (r == null) return;
        Ink.Page p = pages.get(inkPage);
        float k = pageScale(inkPage, r);
        float ox = r.left + (r.width() - p.w() * k) / 2, oy = r.top + (r.height() - p.h() * k) / 2;
        float x = Math.max(0, Math.min(p.w(), (sx - ox) / k)), y = Math.max(0, Math.min(p.h(), (sy - oy) / k));
        float pr = inkTool == INK_HIGHLIGHT ? 1 : InkView.pressureCurve(h < 0 ? e.getPressure() : e.getHistoricalPressure(h), pressureMode);
        inkStroke.add(x, y, pr);
        float px = ox + x * k, py = oy + y * k;
        if (inkPath.isEmpty()) {
            inkPath.moveTo(px, py);
            inkPath.lineTo(px + 0.1f, py);
        } else {
            inkPath.lineTo(px, py);
        }
    }

    private void drawManga(Canvas c) {
        float w = mangaWidth(), x = (getWidth() - w) / 2;
        float top = scrollY - getHeight(), bottom = scrollY + 2 * getHeight();
        float y = getPaddingTop() + 12;
        c.save();
        c.translate(0, -scrollY);
        drawShift = -scrollY;
        for (int i = 0; i < pages.size() && y <= bottom; i++) {
            float h = mangaHeight(i);
            if (y + h >= top) {
                paint.setColor(0x55000000);
                c.drawRect(x + 3, y + 6, x + w + 3, y + h + 6, paint);
                page(c, i, new RectF(x, y, x + w, y + h));
            }
            y += h + MANGA_GAP;
        }
        c.restore();
    }

    private void drawBook(Canvas c) {
        boolean two = spread();
        RectF left = slot(false), right = slot(true);
        // El grosor de las hojas, por debajo.
        RectF book = two ? new RectF(left.left, left.top, right.right, right.bottom) : new RectF(right);
        paint.setColor(0x66000000);
        c.drawRoundRect(new RectF(book.left - 6, book.top + 10, book.right + 6, book.bottom + 14), 10, 10, paint);
        paint.setColor(dark || paper == PAPER_NIGHT ? 0xFF3A3530 : 0xFFDCD2C0);
        c.drawRect(book.left - 4, book.top + 4, book.right + 4, book.bottom + 6, paint);
        // Lo de debajo: lo que queda al terminar de pasar.
        if (dir > 0) {
            if (two) {
                page(c, first, left);
                page(c, first + 3, right);
            } else {
                page(c, first + 1, right);
            }
        } else if (dir < 0) {
            if (two) {
                page(c, first - 2, left);
                page(c, first + 1, right);
            } else {
                page(c, first, right);
            }
        } else {
            if (two) {
                page(c, first, left);
                page(c, first + 1, right);
            } else {
                page(c, first, right);
            }
        }
        if (dir != 0) drawTurning(c, two, left, right);
        if (two) spineShadow(c, left, right);
        edgeShade(c, two ? left : null, right);
    }

    /**
     * La hoja que se pasa: gira sobre el lomo. Al principio se ve su cara de
     * delante encogiéndose; pasada la mitad, su espalda creciendo del otro lado.
     */
    private void drawTurning(Canvas c, boolean two, RectF left, RectF right) {
        float t = dir > 0 ? turn : 1 - turn;
        float k = (float) Math.cos(t * Math.PI);
        int front = dir > 0 ? (two ? first + 1 : first) : first - 1;
        int back = dir > 0 ? (two ? first + 2 : first + 1) : first;
        float spine = right.left, w = right.width();
        if (k > 0) {
            RectF r = new RectF(spine, right.top, spine + w * k, right.bottom);
            page(c, front, r);
            shade.setShader(new LinearGradient(r.left, 0, r.right, 0, 0x00000000, (int) (0x70 * (1 - k)) << 24, Shader.TileMode.CLAMP));
            c.drawRect(r, shade);
            dropShadow(c, r.right, right, 1 - k, true);
        } else if (two) {
            float kk = -k;
            RectF r = new RectF(spine - w * kk, right.top, spine, right.bottom);
            page(c, back, r);
            shade.setShader(new LinearGradient(r.left, 0, r.right, 0, (int) (0x60 * (1 - kk)) << 24, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(r, shade);
            dropShadow(c, r.left, left, 1 - kk, false);
        }
        shade.setShader(null);
    }

    private void dropShadow(Canvas c, float edge, RectF under, float strength, boolean towardRight) {
        float len = under.width() * 0.18f * (0.3f + strength);
        float a = towardRight ? edge : edge - len, b = towardRight ? edge + len : edge;
        int alpha = (int) (0x55 * Math.min(1, strength + 0.2f)) << 24;
        shade.setShader(new LinearGradient(a, 0, b, 0, towardRight ? alpha : 0, towardRight ? 0 : alpha, Shader.TileMode.CLAMP));
        c.drawRect(Math.max(a, under.left), under.top, Math.min(b, under.right), under.bottom, shade);
    }

    private void spineShadow(Canvas c, RectF left, RectF right) {
        float spine = right.left, w = left.width() * 0.08f;
        shade.setShader(new LinearGradient(spine - w, 0, spine, 0, 0x00000000, 0x48000000, Shader.TileMode.CLAMP));
        c.drawRect(spine - w, left.top, spine, left.bottom, shade);
        shade.setShader(new LinearGradient(spine, 0, spine + w, 0, 0x48000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(spine, right.top, spine + w, right.bottom, shade);
        shade.setShader(null);
    }

    /** Los bordes de fuera se curvan un poco: una sombra muy leve. */
    private void edgeShade(Canvas c, RectF left, RectF right) {
        float w = right.width() * 0.035f;
        shade.setShader(new LinearGradient(right.right - w, 0, right.right, 0, 0x00000000, 0x22000000, Shader.TileMode.CLAMP));
        c.drawRect(right.right - w, right.top, right.right, right.bottom, shade);
        if (left != null) {
            shade.setShader(new LinearGradient(left.left, 0, left.left + w, 0, 0x22000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(left.left, left.top, left.left + w, left.bottom, shade);
        }
        shade.setShader(null);
    }

    // ---- Zoom ----

    private void zoomAt(float z, float fx, float fy) {
        z = Math.max(1f, Math.min(4f, z));
        // El punto bajo los dedos se queda donde está.
        panX = fx - (fx - panX) * z / zoom;
        panY = fy - (fy - panY) * z / zoom;
        zoom = z;
        clampPan();
        invalidate();
    }

    private void animateZoom(float to, float fx, float fy) {
        ValueAnimator a = ValueAnimator.ofFloat(zoom, to);
        a.setDuration(220);
        a.addUpdateListener(v -> zoomAt((float) v.getAnimatedValue(), fx, fy));
        a.start();
    }

    private void clampPan() {
        if (zoom <= 1.001f) {
            zoom = 1;
            panX = panY = 0;
            return;
        }
        float w = getWidth(), h = getHeight();
        panX = Math.max(w - w * zoom, Math.min(0, panX));
        panY = Math.max(h - h * zoom, Math.min(0, panY));
    }

    // ---- Dedo ----

    private boolean canTurn(int d) {
        int s = step();
        return d > 0 ? first + s < pages.size() : first - s >= 0;
    }

    @Override
    public void computeScroll() {
        if (mode == MANGA && fling.computeScrollOffset()) {
            scrollY = Math.max(0, Math.min(maxScroll(), fling.getCurrY()));
            updateMangaFirst();
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // El lápiz escribe (si hay una herramienta elegida); los dedos, como siempre.
        int tt = e.getToolType(0);
        boolean pen = tt == MotionEvent.TOOL_TYPE_STYLUS || tt == MotionEvent.TOOL_TYPE_ERASER;
        if (pen && dir == 0 && (inkTool != INK_NONE || tt == MotionEvent.TOOL_TYPE_ERASER || inkStroke != null)) return inkTouch(e);
        scaler.onTouchEvent(e);
        taps.onTouchEvent(e);
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
        if (e.getPointerCount() > 1 || scaler.isInProgress()) {
            dragging = false;
            panning = false;
            return true;
        }
        float x = e.getX(), y = e.getY(), w = getWidth();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (anim != null) anim.end();
                fling.forceFinished(true);
                velocity.clear();
                velocity.addMovement(e);
                downX = startX = x;
                downY = startY = y;
                dragging = false;
                panning = zoom > 1.02f || mode == MANGA;
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (panning) {
                    float dx = x - downX, dy = y - downY;
                    downX = x;
                    downY = y;
                    if (mode == MANGA) {
                        // Bajar es pasar de hoja; de lado, sólo con zoom.
                        scrollY = Math.max(0, Math.min(maxScroll(), scrollY - dy / zoom));
                        if (zoom > 1.02f) {
                            panX += dx;
                            clampPan();
                        }
                        updateMangaFirst();
                    } else {
                        panX += dx;
                        panY += dy;
                        clampPan();
                    }
                    invalidate();
                    return true;
                }
                float dx = x - startX;
                if (!dragging && Math.abs(dx) > 18 && Math.abs(dx) > Math.abs(y - startY)) {
                    int d = dx < 0 ? 1 : -1;
                    if (canTurn(d)) {
                        dir = d;
                        dragging = true;
                    }
                }
                if (dragging) {
                    float span = spread() ? w / 2 : w;
                    turn = Math.max(0, Math.min(1, Math.abs(dx) / span));
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                boolean tap = Math.abs(x - startX) < 12 && Math.abs(y - startY) < 12;
                if (panning) {
                    panning = false;
                    if (mode == MANGA && up && !tap) {
                        // Un empujón sigue bajando, como al hojear.
                        velocity.computeCurrentVelocity(1000);
                        float vy = velocity.getYVelocity();
                        fling.fling(0, Math.round(scrollY), 0, Math.round(-vy / zoom), 0, 0, 0, Math.round(maxScroll()));
                        postInvalidateOnAnimation();
                    }
                    if (tap && up && zoom <= 1.02f) listener.onBookTap();
                    return true;
                }
                if (dragging) {
                    finish(turn > 0.35f);
                } else if (tap && up) {
                    // Un toque: en los bordes pasa de hoja; en el centro, los controles.
                    if (x > w * 0.8f) turnBy(1);
                    else if (x < w * 0.2f) turnBy(-1);
                    else listener.onBookTap();
                }
                dragging = false;
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    /** Pasa una hoja hacia delante (1) o hacia atrás (-1), con la animación entera. */
    void turnBy(int d) {
        if (mode == MANGA) {
            int to = Math.max(0, Math.min(pages.size() - 1, first + d));
            float target = Math.max(0, Math.min(maxScroll(), mangaTop(to) - getPaddingTop() - 12));
            fling.startScroll(0, Math.round(scrollY), 0, Math.round(target - scrollY), 350);
            postInvalidateOnAnimation();
            return;
        }
        if (!canTurn(d) || dir != 0) return;
        dir = d;
        turn = 0;
        finish(true);
    }

    private void finish(boolean complete) {
        float from = turn, to = complete ? 1 : 0;
        if (complete) playTurn();
        anim = ValueAnimator.ofFloat(from, to);
        anim.setDuration((long) (420 * Math.max(0.3f, Math.abs(to - from))));
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f));
        anim.addUpdateListener(v -> {
            turn = (float) v.getAnimatedValue();
            invalidate();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean done;

            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                if (done) return;
                done = true;
                if (complete) {
                    first += dir * step();
                    listener.onBookPage(first);
                }
                dir = 0;
                turn = 0;
                anim = null;
                invalidate();
            }
        });
        anim.start();
    }

    // ---- Sonido ----

    /** Prepara el roce de papel (se oye desde la primera hoja que se pase). */
    void prepareSound() {
        if (sounds != null) return;
        try {
            java.io.File f = new java.io.File(getContext().getCacheDir(), "hoja.wav");
            if (!f.isFile()) writeRustle(f);
            sounds = new android.media.SoundPool.Builder().setMaxStreams(2).setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            turnSound = sounds.load(f.getPath(), 1);
        } catch (java.io.IOException | RuntimeException ignored) {
            // Sin sonido no pasa nada.
        }
    }

    /** Un roce de papel bajito al pasar la hoja. */
    private void playTurn() {
        if (!sound || sounds == null) return;
        sounds.play(turnSound, 0.3f, 0.3f, 1, 0, 0.95f + (float) Math.random() * 0.1f);
    }

    /** Ruido suave que sube rápido y se apaga despacio: suena a hoja, no a pitido. */
    private static void writeRustle(java.io.File f) throws java.io.IOException {
        int rate = 22050, n = (int) (rate * 0.42);
        byte[] pcm = new byte[n * 2];
        java.util.Random r = new java.util.Random(3);
        float low = 0, prev = 0;
        for (int i = 0; i < n; i++) {
            float t = i / (float) n;
            float env = (float) (Math.sin(Math.PI * Math.min(1, t * 1.6f)) * Math.exp(-2.2 * t));
            float white = r.nextFloat() * 2 - 1;
            low += 0.18f * (white - low);
            float hi = low - prev;
            prev = low;
            float s = (0.55f * low + 0.45f * hi) * env * 0.5f;
            short v = (short) Math.max(-32767, Math.min(32767, s * 32767));
            pcm[2 * i] = (byte) v;
            pcm[2 * i + 1] = (byte) (v >> 8);
        }
        try (java.io.DataOutputStream out = new java.io.DataOutputStream(new java.io.FileOutputStream(f))) {
            out.writeBytes("RIFF");
            out.writeInt(Integer.reverseBytes(36 + pcm.length));
            out.writeBytes("WAVEfmt ");
            out.writeInt(Integer.reverseBytes(16));
            out.writeShort(Short.reverseBytes((short) 1));
            out.writeShort(Short.reverseBytes((short) 1));
            out.writeInt(Integer.reverseBytes(rate));
            out.writeInt(Integer.reverseBytes(rate * 2));
            out.writeShort(Short.reverseBytes((short) 2));
            out.writeShort(Short.reverseBytes((short) 16));
            out.writeBytes("data");
            out.writeInt(Integer.reverseBytes(pcm.length));
            out.write(pcm);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (sounds != null) sounds.release();
        if (velocity != null) velocity.recycle();
        clearCache();
    }
}

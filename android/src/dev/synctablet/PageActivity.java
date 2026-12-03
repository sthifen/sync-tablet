package dev.synctablet;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;

/**
 * El cuaderno a pantalla completa, con sus páginas una debajo de otra.
 * Encima flotan, en cristal líquido, la barra de herramientas (arriba), la
 * paleta de colores y grosores (izquierda) y, con algo seleccionado, sus
 * acciones (abajo).
 */
public final class PageActivity extends Activity implements InkView.Listener, SyncClient.Listener {
    private static final int[] SHAPE_KINDS = {ShapeTools.LINE, ShapeTools.ARROW, ShapeTools.DOUBLE_ARROW, ShapeTools.RECT,
            ShapeTools.ELLIPSE, ShapeTools.TRIANGLE, ShapeTools.AXES, ShapeTools.CROSS_AXES, ShapeTools.BRACE, ShapeTools.BRACKET};
    private static final int[] SHAPE_ICONS = {IconView.S_LINE, IconView.S_ARROW, IconView.S_ARROW2, IconView.S_RECT,
            IconView.S_ELLIPSE, IconView.S_TRIANGLE, IconView.S_AXES, IconView.S_CROSS, IconView.S_BRACE, IconView.S_BRACKET};
    private static final String[] SHAPE_NAMES = {"Línea", "Flecha", "Flecha doble", "Rectángulo", "Elipse", "Triángulo",
            "Ejes", "Ejes cruzados", "Llave { } (arrastra desde la punta)", "Corchete [ ] (arrastra desde el lado recto)"};
    /** Siempre a mano: dibujar a mano y el cable. Lo demás va por grupos. */
    private static final int[] CIRCUIT_KINDS = {ShapeTools.CIRCUIT_FREE, ShapeTools.LINE,
            ShapeTools.RESISTOR, ShapeTools.VAR_RESISTOR, ShapeTools.CAPACITOR, ShapeTools.POLAR_CAP, ShapeTools.INDUCTOR, ShapeTools.IMPEDANCE, ShapeTools.FUSE, ShapeTools.CRYSTAL,
            ShapeTools.VOLTAGE, ShapeTools.BATTERY, ShapeTools.AC, ShapeTools.CURRENT, ShapeTools.DEP_VOLTAGE, ShapeTools.DEP_CURRENT, ShapeTools.GROUND,
            ShapeTools.DIODE, ShapeTools.LED, ShapeTools.ZENER, ShapeTools.NPN, ShapeTools.PNP, ShapeTools.NMOS, ShapeTools.PMOS, ShapeTools.OPAMP,
            ShapeTools.SWITCH, ShapeTools.PUSH, ShapeTools.LAMP, ShapeTools.MOTOR, ShapeTools.VOLTMETER, ShapeTools.AMMETER,
            ShapeTools.AND, ShapeTools.NAND, ShapeTools.OR, ShapeTools.NOR, ShapeTools.XOR, ShapeTools.XNOR, ShapeTools.NOT, ShapeTools.BUFFER};
    private static final String[] CIRCUIT_NAMES = {"Dibujar a mano", "Cable",
            "Resistencia", "Resistencia variable", "Condensador", "Condensador electrolítico", "Bobina", "Impedancia (Z)", "Fusible", "Cristal",
            "Fuente de tensión", "Batería", "Fuente alterna", "Fuente de corriente", "Fuente de tensión dependiente", "Fuente de corriente dependiente", "Tierra",
            "Diodo", "LED", "Diodo Zener", "Transistor NPN", "Transistor PNP", "MOSFET canal N", "MOSFET canal P", "Amplificador operacional",
            "Interruptor", "Pulsador", "Lámpara", "Motor", "Voltímetro", "Amperímetro",
            "Compuerta AND", "Compuerta NAND", "Compuerta OR", "Compuerta NOR", "Compuerta XOR", "Compuerta XNOR", "Compuerta NOT", "Búfer"};
    /** Grupo de cada uno (−1: siempre visible). */
    private static final int[] CIRCUIT_GROUP = {-1, -1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3, 3, 3, 3, 3, 4, 4, 4, 4, 4, 4, 4, 4};
    private static final String[] CIRCUIT_GROUPS = {"Pasivos", "Fuentes", "Semiconductores", "Carga y medición", "Lógica"};
    /** Hoja oscura y los colores de la barra que van con ella. Se fijan al crear la pantalla. */
    private static boolean paperDark;
    private static int fg = Ui.ICON, fgMuted = Ui.ICON_MUTED;
    private static int glass = Ui.GLASS_LIGHT;
    private static final String BOX_HINT = "Lados: estirar · esquinas: agrandar · arriba: girar";
    /** Ancho en píxeles de las páginas de un PDF importado. */
    private static final int PDF_WIDTH = 1600;
    private static final int[] PEN_COLORS = {0xFF111827, 0xFF2563EB, 0xFFDC2626, 0xFF16A34A, 0xFF7C3AED, 0xFFEA580C};
    private static final int[] HL_COLORS = {0xFFFFD60A, 0xFF4ADE80, 0xFFF472B6, 0xFF60A5FA};
    private static final float[] PEN_WIDTHS = {2f, 3.5f, 6f};
    private static final float[] HL_WIDTHS = {16f, 24f, 36f};
    private static final String[] PEN_KINDS = {Ink.PEN, Ink.PENCIL, Ink.BRUSH, Ink.CALLIGRAPHY, Ink.MARKER, Ink.FOUNTAIN, Ink.DOTTED, Ink.DASHED, Ink.DASH_DOT};
    private static final String[] PEN_NAMES = {"Pluma", "Lápiz", "Pincel", "Caligrafía", "Marcador", "Estilográfica", "Punteado", "Rayado", "Raya y punto"};
    static final String[] BACKGROUNDS = {Ink.LINES, Ink.GRID, Ink.DOTS, Ink.HALF, Ink.HALF_GRID, Ink.HALF_H, Ink.CORNELL, Ink.WIDE, Ink.MM,
            Ink.ENGINEERING, Ink.SEMILOG, Ink.LOGLOG, Ink.BODE_MAG, Ink.BODE_PHASE, Ink.BODE, Ink.SMITH, Ink.POLAR, Ink.ISO, Ink.HEX, Ink.HANDWRITING, Ink.WEEK, Ink.STORY, Ink.TODO, Ink.MUSIC, Ink.PLAIN};
    static final String[] BACKGROUND_NAMES = {"Rayas", "Cuadros", "Puntos", "Partida a la mitad", "Cuadros partida", "Mitad arriba y abajo",
            "Cornell (apuntes)", "Rayas anchas", "Milimetrada", "Ingeniería", "Semilogarítmica", "Logarítmica (log-log)", "Bode: magnitud (horizontal)", "Bode: fase (horizontal)", "Bode: magnitud y fase",
            "Carta de Smith", "Polar", "Isométrica", "Hexagonal", "Caligrafía", "Semana", "Storyboard", "Lista de tareas", "Pentagrama", "Lisa"};
    /** Los formatos por grupos, en el orden en que se enseñan: {título, fondos…}. */
    static final String[][] BACKGROUND_GROUPS = {
        {"Para escribir", Ink.PLAIN, Ink.LINES, Ink.WIDE, Ink.GRID, Ink.DOTS, Ink.HANDWRITING},
        {"Apuntes", Ink.CORNELL, Ink.HALF, Ink.HALF_GRID, Ink.HALF_H},
        {"Matemáticas e ingeniería", Ink.MM, Ink.ENGINEERING, Ink.SEMILOG, Ink.LOGLOG, Ink.BODE_MAG, Ink.BODE_PHASE, Ink.BODE, Ink.POLAR, Ink.SMITH, Ink.ISO, Ink.HEX},
        {"Organizar y otros", Ink.TODO, Ink.WEEK, Ink.STORY, Ink.MUSIC}};

    static String backgroundName(String bg) {
        for (int i = 0; i < BACKGROUNDS.length; i++) if (BACKGROUNDS[i].equals(bg)) return BACKGROUND_NAMES[i];
        return bg;
    }

    /** El selector de hoja, por grupos (plantilla de una página o formato de los cuadernos nuevos). */
    static void pickBackground(Activity a, OptionDock dock, String heading, String current, java.util.function.Consumer<String> pick) {
        Object[] sections = new Object[BACKGROUND_GROUPS.length * 2];
        for (int g = 0; g < BACKGROUND_GROUPS.length; g++) {
            ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
            for (int i = 1; i < BACKGROUND_GROUPS[g].length; i++) {
                String bg = BACKGROUND_GROUPS[g][i];
                tiles.add(new OptionDock.Tile(new TemplateSample(a, bg), backgroundName(bg), bg.equals(current), () -> pick.accept(bg)));
            }
            sections[2 * g] = BACKGROUND_GROUPS[g][0];
            sections[2 * g + 1] = tiles;
        }
        dock.tileSections(heading, sections);
    }

    private static final int PICK_IMAGE = 1, PICK_PDF = 2, TAKE_PHOTO = 3, PICK_TEXT = 4, PICK_PPTX = 5, EDIT_IMAGE = 6, PICK_PDF_SIDE = 9;  // 7 y 8: Word (más abajo)
    private static final String PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation";
    /** Acciones para el botón del S Pen (clic y doble clic con el lápiz en el aire). */
    /** El número de cada acción se guarda en las preferencias: las nuevas van al final. */
    private static final String[] PEN_ACTIONS = {"Pluma y goma", "Deshacer", "Lazo", "Puntero láser", "Resaltador", "Nada",
            "Rehacer", "Página siguiente", "Página anterior", "Página nueva", "Figuras", "Texto", "Nota", "Presentar",
            "Dibujar con el dedo", "Siguiente color", "Siguiente grosor", "Hoja oscura o clara", "Lápiz neurona"};
    private static final int[] PEN_ICONS = {IconView.ERASER, IconView.UNDO, IconView.LASSO, IconView.LASER, IconView.HIGHLIGHTER, IconView.MORE,
            IconView.REDO, IconView.NEXT, IconView.PREV, IconView.PLUS, IconView.SHAPES, IconView.TEXT, IconView.NOTE, IconView.PLAY,
            IconView.HAND, IconView.DOTS, IconView.SLIDERS, IconView.MOON, IconView.NEURON};
    /** En presentación; PresentActivity.act usa estos mismos números. */
    private static final String[] SLIDE_ACTIONS = {"Siguiente", "Anterior", "Primera", "Salir", "Nada"};
    private static final int[] SLIDE_ICONS = {IconView.NEXT, IconView.PREV, IconView.HOME, IconView.BACK, IconView.MORE};
    private Uri photoUri;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable saver = this::save;
    /** Páginas cambiadas que falta guardar. */
    private final LinkedHashSet<Ink.Page> dirty = new LinkedHashSet<>();
    private Store store;
    private SyncClient sync;
    private SharedPreferences prefs;
    private Ink.Notebook notebook;
    private int index;

    private InkView ink;
    private GlassLayout bar, palette, selectionBar, shapeBar;
    private OptionDock dock;
    private LinearLayout shapeRow, circuitRow;
    private HorizontalScrollView circuitDock;
    private final ComponentButton[] circuitButtons = new ComponentButton[CIRCUIT_KINDS.length];
    private final TextView[] circuitTabs = new TextView[CIRCUIT_GROUPS.length];
    private IconView simButton, meterButton, resultsButton;
    private LinearLayout circuitParts;
    private int circuitGroup;
    private IconView autoShapeButton, editImage, editText, editLine, editFlip, dockMore;
    private TextView selectionHint;
    private ScrollView dockPanel;
    private android.animation.ValueAnimator dockAnimator;
    private boolean dockOpen;
    private float dockProgress;
    private int dockCollapsedWidth;
    private final IconView[] shapeButtons = new IconView[SHAPE_KINDS.length];
    private TextView title;
    /** Etiqueta abajo a la izquierda con el nombre del cuaderno (ya no en la barra). */
    private GlassLayout titleChip;
    // ---- Cómo es la barra (Personalizar la barra) ----
    private String barStyle = BarSettings.CLASSIC, barPos = BarSettings.TOP, colorsMode = BarSettings.C_SIDE;
    private boolean compactBar, darkBar, fold, foldByPen;
    private int barH, iconPx;
    /** Todo lo de la hoja (se encoge a la izquierda al personalizar) y la raíz. */
    private FrameLayout root, stage;
    /** Bordes del sistema (barra de estado, navegación). */
    private int inTop, inLeft, inBottom, inRight;
    /** Pestañas de la barra y de los colores cuando se pliegan. */
    private GlassLayout barTab, colorsTab;
    private IconView barChevron, colorsChevron;
    private View colorsDot;
    private android.animation.ValueAnimator barAnim, palAnim;
    private BarDesigner designer;
    /** Colores y grosores dentro de la barra. */
    private LinearLayout inlinePalette;
    private View paletteSep;
    private boolean barOpen = true, paletteOpen = true;
    private final java.util.LinkedHashMap<String, View> barItems = new java.util.LinkedHashMap<>();
    private long lastBarUse;
    private final Runnable hideBars = this::hideBarsNow;
    private IconView pen, highlighter, eraser, lasso, shapes, text, note, neuron, tape, laser, undo, redo, finger;
    private View dot;
    private LinearLayout colors, widths;
    private int customColor;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = Store.get(this);
        sync = SyncClient.get(this);
        prefs = getSharedPreferences("tools", MODE_PRIVATE);
        notebook = store.notebook(getIntent().getStringExtra("notebook"));
        if (notebook == null) {
            finish();
            return;
        }
        index = saved != null ? saved.getInt("index", notebook.pages.size() - 1) : notebook.pages.size() - 1;
        // Abierta desde una nota: en la página que la nota enseña.
        int asked = notebook.pages.indexOf(getIntent().getStringExtra("page"));
        if (saved == null && asked >= 0) index = asked;

        paperDark = prefs.getBoolean("darkPaper", false);
        loadBarLook();
        ink = new InkView(this);
        if (paperDark) {
            ink.setDarkPaper(true);
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0B0D10));
            getWindow().setNavigationBarColor(0xFF0B0D10);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                getWindow().getDecorView().post(() -> getWindow().getInsetsController().setSystemBarsAppearance(0,
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS));
            }
        }
        ink.setListener(this);
        // Arrastrar un componente de la barra a la hoja: queda donde se suelta.
        ink.setOnDragListener((v, ev) -> {
            switch (ev.getAction()) {
                case android.view.DragEvent.ACTION_DRAG_STARTED:
                    return ev.getLocalState() instanceof Integer;
                case android.view.DragEvent.ACTION_DROP: {
                    if (!(ev.getLocalState() instanceof Integer)) return false;
                    int kind = (Integer) ev.getLocalState();
                    float[] pp = ink.toPage(ev.getX(), ev.getY());
                    if (ink.tool != InkView.SHAPE) setTool(InkView.SHAPE);
                    ink.shapeKind = kind;
                    refreshTools();
                    Ink.Stroke st = ink.placeComponentAt((int) pp[0], kind, pp[1], pp[2]);
                    if (st != null) openCalc((int) pp[0], st);
                    return true;
                }
                default:
                    return true;
            }
        });
        ink.penColor = prefs.getInt("penColor", PEN_COLORS[0]);
        ink.penWidth = prefs.getFloat("penWidth", PEN_WIDTHS[1]);
        ink.penKind = prefs.getString("penKind", Ink.PEN);
        ink.pressureMode = prefs.getInt("pressureMode", InkView.PRESSURE_NORMAL);
        ink.highlighterColor = prefs.getInt("hlColor", HL_COLORS[0]);
        ink.highlighterWidth = prefs.getFloat("hlWidth", HL_WIDTHS[1]);
        ink.fingerDraws = prefs.getBoolean("finger", false);
        ink.autoShapes = prefs.getBoolean("shapes", false);
        ink.shapeKind = prefs.getInt("shapeKind", ShapeTools.RECT);
        ink.autoLabels = prefs.getBoolean("autoLabels", true);
        ink.componentLength = prefs.getFloat("componentLength", 0);
        ink.circuitSnap = prefs.getBoolean("circuitSnap", false);
        ink.eraseMode = prefs.getInt("eraseMode", InkView.ERASE_STROKES);
        ink.buttonHold = prefs.getInt("buttonHold", InkView.HOLD_ERASE);
        customColor = prefs.getInt("customColor", 0xFF0EA5E9);

        root = new FrameLayout(this);
        stage = new FrameLayout(this);
        root.addView(stage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stage.addView(ink, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // La barra de selección y la de figuras/circuitos se arman en buildBars(), con las demás.
        // El nombre del cuaderno, abajo a la izquierda: en la barra empujaba los botones.
        titleChip = new GlassLayout(this, ink, glass, Ui.dp(this, 15));
        titleChip.setGravity(Gravity.CENTER_VERTICAL);
        title = Ui.text(this, "", 13, fg, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setMaxWidth(Math.round(getResources().getDisplayMetrics().widthPixels * 0.4f));
        title.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setContentDescription("Opciones de la página");
        title.setOnClickListener(v -> pageMenu());
        titleChip.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stage.addView(titleChip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 30)));
        dock = paperDark ? new OptionDock(this, root, ink, 0xF7262A31, true) : new OptionDock(this, root, ink);
        buildBars();
        root.setOnApplyWindowInsetsListener((v, in) -> {
            @SuppressWarnings("deprecation") int top = in.getSystemWindowInsetTop();
            @SuppressWarnings("deprecation") int left = in.getSystemWindowInsetLeft();
            @SuppressWarnings("deprecation") int bottom = in.getSystemWindowInsetBottom();
            @SuppressWarnings("deprecation") int right = in.getSystemWindowInsetRight();
            inTop = top;
            inLeft = left;
            inBottom = bottom;
            inRight = right;
            layoutBars();
            // En modo Word las barras siguen escondidas aunque salga el teclado.
            if (!wordMode) {
                animateBar(barOpen, false);
                animatePalette(paletteOpen, false);
            }
            dock.setInsets(bottom, Build.VERSION.SDK_INT >= 30 ? in.getInsets(android.view.WindowInsets.Type.ime()).bottom : 0);
            return in;
        });
        // Cada fotograma de la hoja se ve a través del cristal.
        ink.onFrame = () -> {
            bar.postInvalidateOnAnimation();
            palette.postInvalidateOnAnimation();
            if (barTab != null) barTab.postInvalidateOnAnimation();
            if (colorsTab != null) colorsTab.postInvalidateOnAnimation();
            if (selectionBar.getVisibility() == View.VISIBLE) selectionBar.postInvalidateOnAnimation();
            if (shapeBar.getVisibility() == View.VISIBLE) shapeBar.postInvalidateOnAnimation();
            titleChip.postInvalidateOnAnimation();
            dock.invalidateGlass();
        };
        setContentView(root);
        // Desde Inicio → Personalizar: se abre ya con el panel.
        if (saved == null && getIntent().getBooleanExtra("design", false)) root.post(this::openDesigner);
        // Se vuelve al dock como se dejó.
        if (ShapeTools.isComponentKind(ink.shapeKind) || ink.shapeKind == ShapeTools.ELBOW) {
            shapeRow.setVisibility(View.GONE);
            circuitDock.setVisibility(View.VISIBLE);
            ink.circuitMode = true;
        }
        loadPages(index);
        // El libro al lado sigue abierto si se dejó así en este cuaderno.
        if (prefs.getBoolean("sideBookOpen:" + notebook.id, false)) root.post(() -> {
            Ink.Notebook b = store.notebook(prefs.getString("sideBook:" + notebook.id, ""));
            if (b != null && !ink.hasCompanion()) openSideBook(b, sideBookPage(b));
        });
        root.post(this::updateBookTabs);
        // Después de cargar: cargar páginas vacía el historial.
        ink.setDesk(Looks.bitmap(this, Looks.DESK), Looks.dim(this, Looks.DESK));
        Object history = getLastNonConfigurationInstance();
        if (history != null) ink.restoreHistory(history);
        refreshTools();
        // Abierto desde Inicio con un archivo para convertir en cuaderno.
        Uri imported = getIntent().getData();
        if (saved == null && imported != null) {
            if ("pptx".equals(getIntent().getStringExtra("importKind"))) importDeck(imported);
            else importPdf(imported);
        }
        // Creado desde Inicio para poner una imagen o una foto.
        String start = getIntent().getStringExtra("start");
        if (saved == null && "image".equals(start)) pick("image/*", PICK_IMAGE);
        else if (saved == null && "photo".equals(start)) takePhoto();
        Tutorial.offerOnce(this, dock, "pen");
    }

    private void loadPages(int show) {
        ArrayList<Ink.Page> list = new ArrayList<>();
        for (String id : notebook.pages) {
            list.add(store.pageOrPlaceholder(id, notebook.id));
        }
        index = Math.max(0, Math.min(list.size() - 1, show));
        ink.setRightPages(notebook.right);
        ink.setPages(list, index);
        showTitle();
        fillPagesPanel();
    }

    @Override
    public Object onRetainNonConfigurationInstance() {
        return ink.history();
    }

    /** Se ve oscura aquí; lo exportado sigue en blanco y con tinta negra. */
    private void togglePaper() {
        save();
        prefs.edit().putBoolean("darkPaper", !paperDark).apply();
        recreate();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("index", index);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SyncClient.open = ink;
        if (sync != null) sync.addListener(this);
        if (ink != null) ink.redrawPages();
    }

    @Override
    protected void onDestroy() {
        if (reader != null) reader.shutdown();
        super.onDestroy();
    }

    // ---- Leer en voz alta ----

    private ReadAloud reader;
    private GlassLayout readBar;
    private TextView readText, readSpeed;
    private IconView readPlay;
    private ReadAloud.Sentence readNow;

    private ArrayList<Ink.Page> notebookPages() {
        ArrayList<Ink.Page> list = new ArrayList<>();
        for (int i = 0; i < ink.pageCount(); i++) list.add(ink.pageAtIndex(i));
        return list;
    }

    /** Lee en voz alta desde la página `page`, a la altura `y`, hasta el final del cuaderno. */
    private void readFrom(int page, float y) {
        save();
        ArrayList<Ink.Page> pages = notebookPages();
        // Hasta la primera página escaneada se lee ya; esa y las que siguen las va leyendo (OCR) otro hilo.
        int scan = page;
        boolean ocr = Native.available();
        while (scan < pages.size() && !(ocr && Ocr.needs(pages.get(scan)))) scan++;
        ArrayList<ReadAloud.Sentence> list = ReadAloud.collect(pages, page, scan, y);
        boolean more = scan < pages.size();
        if (list.isEmpty() && !more) {
            Ui.toast(this, "Aquí no hay texto para leer. La voz lee cuadros de texto, PDF y libros escaneados; lo escrito a mano, todavía no");
            return;
        }
        if (reader == null) reader = new ReadAloud(this, new ReadAloud.Host() {
            @Override
            public void onSentence(int i, ReadAloud.Sentence s) {
                readNow = s;
                if (readText != null) readText.setText(s.text);
                ink.setReading(s.page, s.itemId);
                // Seguir el texto: el libro o la hoja van a donde se está leyendo.
                if (book != null) book.showPage(s.page);
                else if (s.page != index) ink.scrollToPage(s.page, true);
            }

            @Override
            public void onWord(int start, int end) {
                if (readText == null || readNow == null || end > readNow.text.length()) return;
                android.text.SpannableString sp = new android.text.SpannableString(readNow.text);
                sp.setSpan(new android.text.style.BackgroundColorSpan(0xFF14B8A6), start, end, 0);
                sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFFFFF), start, end, 0);
                readText.setText(sp);
            }

            @Override
            public void onState(boolean playing) {
                if (readPlay != null) readPlay.setIcon(playing ? IconView.STOP : IconView.PLAY);
            }

            @Override
            public void onNoVoice() {
                Ui.toast(PageActivity.this, "La tablet no tiene voz en español. Ajustes → Administración general → Texto a voz");
                closeReadBar();
            }
        });
        reader.setVoice(new java.util.Locale(prefs.getString("ttsLang", "es"), prefs.getString("ttsCountry", "MX")), prefs.getString("ttsVoice", null));
        showReadBar();
        reader.start(list, more);
        int run = ++readRun;
        if (more) {
            if (list.isEmpty() && readText != null) readText.setText("Leyendo la página escaneada…");
            readScanned(pages, scan, page == scan ? y : 0, run);
        }
    }

    /** Lo que va leyendo en voz alta; al cerrar o empezar otra lectura, el hilo de OCR para. */
    private int readRun;

    /**
     * Lee (OCR) las páginas escaneadas desde `from`, una a una y por delante de la
     * voz: cada texto se guarda en la página (la próxima vez ya no se lee) y sus
     * frases se suman a la lectura.
     */
    private void readScanned(ArrayList<Ink.Page> pages, int from, float y, int run) {
        Thread t = new Thread(() -> {
            float fromY = y;
            for (int i = from; i < pages.size() && run == readRun; i++) {
                Ink.Page p = pages.get(i);
                if (Ocr.needs(p)) {
                    int n = i;
                    runOnUiThread(() -> {
                        if (run == readRun && reader != null && reader.isWaiting() && readText != null)
                            readText.setText("Leyendo la página escaneada " + (n + 1) + "…");
                    });
                    String text = Ocr.readPage(this, store.assetFile(p.bgAsset));
                    if (text == null) break;
                    // Un espacio: «ya se buscó y no hay texto», para no volver a intentarlo.
                    String found = text.isEmpty() ? " " : text;
                    runOnUiThread(() -> {
                        if (p.bgText == null || p.bgText.isEmpty()) {
                            p.bgText = found;
                            store.savePage(p);
                            sync.sendPage(p);
                        }
                    });
                    p.bgText = found;
                }
                ArrayList<ReadAloud.Sentence> got = ReadAloud.collect(pages, i, i + 1, i == from ? fromY : 0);
                runOnUiThread(() -> {
                    if (run == readRun && reader != null) reader.append(got);
                });
            }
            runOnUiThread(() -> {
                if (run != readRun || reader == null) return;
                if (reader.size() == 0) {
                    Ui.toast(this, "No se encontró texto para leer en estas páginas");
                    closeReadBar();
                } else {
                    reader.finish();
                }
            });
        }, "ocr");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    /** El reproductor flotante: frase anterior, pausa, siguiente, la frase que suena, velocidad y cerrar. */
    private void showReadBar() {
        if (readBar != null) {
            readBar.bringToFront();
            return;
        }
        GlassLayout g = new GlassLayout(this, ink, glass, Ui.dp(this, 30));
        g.setGravity(Gravity.CENTER_VERTICAL);
        g.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        g.setClickable(true);
        g.addView(icon(IconView.PREV, "Frase anterior", v -> reader.previous()), new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        readPlay = icon(IconView.STOP, "Pausa o seguir", v -> {
            if (reader.isPlaying()) reader.pause();
            else reader.play();
        });
        readPlay.setActive(true);
        g.addView(readPlay, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));
        g.addView(icon(IconView.NEXT, "Frase siguiente", v -> reader.next()), new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        readText = Ui.text(this, "", 15, fg, false);
        readText.setMaxLines(2);
        readText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        readText.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        g.addView(readText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        readSpeed = Ui.text(this, speedLabel(reader.speed()), 14, fg, true);
        readSpeed.setGravity(Gravity.CENTER);
        readSpeed.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        readSpeed.setBackground(Ui.round(fg & 0xFFFFFF | 0x1A000000, Ui.dp(this, 20)));
        readSpeed.setContentDescription("Velocidad de la voz");
        readSpeed.setOnClickListener(v -> readSpeed.setText(speedLabel(reader.cycleSpeed())));
        g.addView(readSpeed, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40)));
        TextView voiceChip = Ui.text(this, "Voz", 14, fg, true);
        voiceChip.setGravity(Gravity.CENTER);
        voiceChip.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        voiceChip.setBackground(Ui.round(fg & 0xFFFFFF | 0x1A000000, Ui.dp(this, 20)));
        voiceChip.setContentDescription("Idioma y voz");
        voiceChip.setOnClickListener(v -> voiceMenu());
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40));
        vlp.leftMargin = Ui.dp(this, 6);
        g.addView(voiceChip, vlp);
        g.addView(icon(IconView.SIDEBAR, "Dejar de leer", v -> closeReadBar()), new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        int w = Math.min(Ui.dp(this, 760), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = inBottom + Ui.dp(this, 22);
        root.addView(g, lp);
        readBar = g;
        g.setAlpha(0);
        g.setTranslationY(Ui.dp(this, 30));
        g.animate().alpha(1).translationY(0).setDuration(240).start();
    }

    /** Idioma (con su acento) y, dentro de él, la voz: las que trae la tablet. */
    private void voiceMenu() {
        if (reader == null || !reader.isReady()) {
            Ui.toast(this, "La voz aún se está preparando");
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 8));
        String lang = prefs.getString("ttsLang", "es"), country = prefs.getString("ttsCountry", "MX"), voice = prefs.getString("ttsVoice", null);
        TextView t1 = dock.message("Idioma y acento");
        t1.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t1);
        for (String[] l : reader.languages()) {
            boolean on = l[1].equals(lang) && l[2].equals(country);
            box.addView(dock.row((on ? "✓  " : "     ") + l[0], v -> {
                prefs.edit().putString("ttsLang", l[1]).putString("ttsCountry", l[2]).remove("ttsVoice").apply();
                reader.setVoice(new java.util.Locale(l[1], l[2]), null);
                voiceMenu();
            }));
        }
        ArrayList<android.speech.tts.Voice> voices = reader.voicesFor(new java.util.Locale(lang, country));
        if (!voices.isEmpty()) {
            TextView t2 = dock.message("Voz");
            t2.setTypeface(null, android.graphics.Typeface.BOLD);
            box.addView(t2);
            for (int i = 0; i < voices.size(); i++) {
                android.speech.tts.Voice v = voices.get(i);
                boolean on = v.getName().equals(voice);
                String label = (on ? "✓  " : "     ") + "Voz " + (i + 1) + (v.isNetworkConnectionRequired() ? "  ·  con internet" : "  ·  sin internet");
                box.addView(dock.row(label, x -> {
                    prefs.edit().putString("ttsVoice", v.getName()).apply();
                    reader.setVoice(new java.util.Locale(lang, country), v.getName());
                    voiceMenu();
                }));
            }
        }
        dock.show("Idioma y voz", box, new OptionDock.Action("Listo", true, null));
    }

    private static String speedLabel(float s) {
        String t = s == (int) s ? String.valueOf((int) s) : String.valueOf(s).replace('.', ',');
        return t + "×";
    }

    private void closeReadBar() {
        readRun++;
        if (reader != null) reader.pause();
        ink.setReading(-1, null);
        View g = readBar;
        readBar = null;
        readText = null;
        readSpeed = null;
        readPlay = null;
        if (g != null) g.animate().alpha(0).translationY(Ui.dp(this, 30)).setDuration(180).withEndAction(() -> root.removeView(g)).start();
    }

    // ---- Libro al lado ----
    //
    // El libro es una hoja más a la derecha del cuaderno (InkView la dibuja): se
    // acerca y se aleja con él y va siempre a la vista. Aquí sólo se elige y se recuerda.

    /**
     * El botón del libro (en la barra y en los colores): enseña o esconde las
     * etiquetas de los libros en el borde derecho. Escondidas no estorban al escribir.
     */
    private void toggleSideBook() {
        boolean on = !prefs.getBoolean("bookTabs", false);
        prefs.edit().putBoolean("bookTabs", on).apply();
        if (on && sideBooks().isEmpty()) pickSideBook();
        else if (on && !ink.hasCompanion()) {
            ArrayList<String> list = sideBooks();
            Ink.Notebook b = store.notebook(list.get(list.size() - 1));
            if (b != null) openSideBook(b, sideBookPage(b));
        }
        updateBookTabs();
        if (on) hintOnce("bookTabsHint", "Cada etiqueta es un libro: tócala para ir a él. ＋ agrega otro. El mismo botón las esconde");
    }

    /** Los libros abiertos al lado de este cuaderno (ids, en orden). */
    private ArrayList<String> sideBooks() {
        ArrayList<String> out = new ArrayList<>();
        String raw = prefs.getString("sideBooks:" + notebook.id, null);
        if (raw == null) {
            // De antes, con un solo libro.
            String one = prefs.getString("sideBook:" + notebook.id, "");
            if (prefs.getBoolean("sideBookOpen:" + notebook.id, false) && !one.isEmpty()) raw = one;
            else raw = "";
        }
        for (String id : raw.split(",")) {
            if (id.isEmpty() || id.equals(notebook.id) || out.contains(id) || store.notebook(id) == null) continue;
            out.add(id);
        }
        return out;
    }

    private void saveSideBooks(ArrayList<String> list) {
        prefs.edit().putString("sideBooks:" + notebook.id, String.join(",", list)).apply();
    }

    private int sideBookPage(Ink.Notebook b) {
        return prefs.getInt("sideBookPage:" + notebook.id + ":" + b.id, prefs.getInt("sideBookPage:" + notebook.id, 0));
    }

    /** Las etiquetas: un libro por etiqueta, con su color; la del que se ve, marcada. */
    private void updateBookTabs() {
        ArrayList<String> list = sideBooks();
        String[] titles = new String[list.size()];
        int[] colors = new int[list.size()];
        int active = -1;
        for (int i = 0; i < list.size(); i++) {
            Ink.Notebook b = store.notebook(list.get(i));
            titles[i] = b.title;
            colors[i] = b.color;
            if (sideBookNb != null && sideBookNb.id.equals(b.id)) active = i;
        }
        boolean on = prefs.getBoolean("bookTabs", false);
        // Una portada chiquita en cada etiqueta, para saber cuál es cuál de un vistazo.
        Bitmap[] minis = new Bitmap[list.size()];
        int mw = Ui.dp(this, 22), mh = Ui.dp(this, 30);
        for (int i = 0; i < list.size(); i++) {
            Ink.Notebook b = store.notebook(list.get(i));
            if (b.pages.isEmpty()) continue;
            minis[i] = covers.get(coverPage(b) + "@" + mw);
            if (minis[i] == null && !coverPending.contains(b.id)) {
                coverPending.add(b.id);
                loadCover(b, null, mw, mh);
            }
        }
        ink.setBookTabs(on, titles, colors, active, minis);
        View side = barItems.get("side");
        if (side instanceof IconView) ((IconView) side).setActive(on);
        if (paletteBook != null) paletteBook.setActive(on);
    }

    private final java.util.HashSet<String> coverPending = new java.util.HashSet<>();

    @Override
    public void onCompanionTab(int i) {
        ArrayList<String> list = sideBooks();
        if (i < 0 || i >= list.size()) return;
        Ink.Notebook b = store.notebook(list.get(i));
        if (b == null) return;
        if (sideBookNb == null || !sideBookNb.id.equals(b.id)) openSideBook(b, sideBookPage(b));
        ink.post(ink::slideToBook);
    }

    /** Elegir el libro: cualquier otro cuaderno, o un PDF importado (que es un cuaderno con sus hojas). */
    private void pickSideBook() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 8));
        ArrayList<Ink.Notebook> list = new ArrayList<>(store.notebooks());
        list.sort((a, b) -> Long.compare(b.updated, a.updated));
        ArrayList<String> opened = sideBooks();
        // Por grupos, cada libro con su portada: lo abierto, los PDF y libros, y tus cuadernos.
        ArrayList<Ink.Notebook> open = new ArrayList<>(), pdfs = new ArrayList<>(), mine = new ArrayList<>();
        for (Ink.Notebook b : list) {
            if (b.id.equals(notebook.id) || b.pages.isEmpty()) continue;
            if (opened.contains(b.id)) open.add(b);
            else if (isPdfBook(b)) pdfs.add(b);
            else mine.add(b);
        }
        LinearLayout first = shelf(box, null);
        first.addView(importCard());
        for (Ink.Notebook b : open) first.addView(bookCard(b, true));
        if (!pdfs.isEmpty()) {
            LinearLayout row = shelf(box, "PDF y libros");
            for (Ink.Notebook b : pdfs) row.addView(bookCard(b, false));
        }
        if (!mine.isEmpty()) {
            LinearLayout row = shelf(box, "Tus cuadernos");
            for (Ink.Notebook b : mine) row.addView(bookCard(b, false));
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(box);
        int h = Math.min(Ui.dp(this, 560), Math.round(root.getHeight() * 0.72f));
        dock.show("¿Qué libro quieres al lado?", scroll);
        ViewGroup.LayoutParams lp = scroll.getLayoutParams();
        if (lp != null) {
            lp.height = Math.min(h, Ui.dp(this, 250) * (1 + (pdfs.isEmpty() ? 0 : 1) + (mine.isEmpty() ? 0 : 1)));
            scroll.setLayoutParams(lp);
        }
    }

    /** ¿Es un PDF o un libro importado? (su primera hoja es una imagen de fondo) */
    private boolean isPdfBook(Ink.Notebook b) {
        Ink.Page p = store.page(coverPage(b));
        return p != null && p.bgAsset != null;
    }

    /** La hoja que sirve de portada: la primera con algo (un PDF a veces trae antes una en blanco). */
    private String coverPage(Ink.Notebook b) {
        for (int i = 0; i < Math.min(6, b.pages.size()); i++) {
            Ink.Page p = store.page(b.pages.get(i));
            if (p != null && (p.bgAsset != null || !p.strokes.isEmpty() || !p.items.isEmpty())) return p.id;
        }
        return b.pages.get(0);
    }

    /** Una fila con título y sus portadas, que se desliza de lado. */
    private LinearLayout shelf(LinearLayout box, String title) {
        if (title != null) {
            TextView t = Ui.text(this, title, 13, fgMuted, true);
            t.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), 0, Ui.dp(this, 4));
            box.addView(t);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4));
        hs.addView(row);
        box.addView(hs);
        return row;
    }

    private static final int COVER_W = 112, COVER_H = 150;

    /** Portada (la primera hoja), nombre y páginas; marcado si ya está al lado. */
    private View bookCard(Ink.Notebook b, boolean isOpen) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 8));
        card.setBackground(Ui.round(isOpen ? 0x2214B8A6 : 0, Ui.dp(this, 14)));
        card.setClickable(true);
        FrameLayout coverBox = new FrameLayout(this);
        android.widget.ImageView cover = new android.widget.ImageView(this);
        cover.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        cover.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, 6)));
        cover.setElevation(Ui.dp(this, 3));
        cover.setClipToOutline(true);
        coverBox.addView(cover, new FrameLayout.LayoutParams(Ui.dp(this, COVER_W), Ui.dp(this, COVER_H)));
        // El color del cuaderno, como el lomo.
        View spine = new View(this);
        spine.setBackground(Ui.round(0xFF000000 | b.color, Ui.dp(this, 2)));
        spine.setElevation(Ui.dp(this, 4));
        coverBox.addView(spine, new FrameLayout.LayoutParams(Ui.dp(this, 5), Ui.dp(this, COVER_H), Gravity.START));
        if (isOpen) {
            TextView badge = Ui.text(this, "✓ Al lado", 11, 0xFFFFFFFF, true);
            badge.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
            badge.setBackground(Ui.round(0xFF0F766E, Ui.dp(this, 10)));
            badge.setElevation(Ui.dp(this, 5));
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
            bl.setMargins(0, Ui.dp(this, 6), Ui.dp(this, 6), 0);
            coverBox.addView(badge, bl);
        }
        card.addView(coverBox);
        TextView name = Ui.text(this, b.title, 13, fg, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(name, new LinearLayout.LayoutParams(Ui.dp(this, COVER_W), ViewGroup.LayoutParams.WRAP_CONTENT));
        int n = b.pages.size();
        card.addView(Ui.text(this, n + (n == 1 ? " página" : " páginas"), 11, fgMuted, false));
        card.setOnClickListener(v -> {
            dock.close();
            openSideBook(b, sideBookPage(b));
            ink.post(ink::slideToBook);
        });
        loadCover(b, cover, Ui.dp(this, COVER_W), Ui.dp(this, COVER_H));
        return card;
    }

    private View importCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 8));
        card.setClickable(true);
        FrameLayout slot = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable dash = new android.graphics.drawable.GradientDrawable();
        dash.setCornerRadius(Ui.dp(this, 8));
        dash.setStroke(Ui.dp(this, 2), 0xFF14B8A6, Ui.dp(this, 8), Ui.dp(this, 5));
        dash.setColor(0x1014B8A6);
        slot.setBackground(dash);
        TextView plus = Ui.text(this, "＋\nPDF", 20, 0xFF0F766E, true);
        plus.setGravity(Gravity.CENTER);
        slot.addView(plus, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(slot, new LinearLayout.LayoutParams(Ui.dp(this, COVER_W), Ui.dp(this, COVER_H)));
        TextView name = Ui.text(this, "Importar un PDF", 13, fg, true);
        name.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(name, new LinearLayout.LayoutParams(Ui.dp(this, COVER_W), ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(Ui.text(this, "desde tus archivos", 11, fgMuted, false));
        card.setOnClickListener(v -> {
            dock.close();
            pick("application/pdf", PICK_PDF_SIDE);
        });
        return card;
    }

    /** Portadas ya dibujadas (para la lista y las etiquetas). */
    private final java.util.HashMap<String, Bitmap> covers = new java.util.HashMap<>();
    private final java.util.concurrent.ExecutorService coverMaker = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** La primera hoja del cuaderno, dibujada aparte y puesta en `into` (o avisada en `done`). */
    private void loadCover(Ink.Notebook b, android.widget.ImageView into, int w, int h) {
        String first = coverPage(b);
        Bitmap have = covers.get(first + "@" + w);
        if (have != null) {
            into.setImageBitmap(have);
            return;
        }
        coverMaker.execute(() -> {
            Ink.Page p = store.page(first);
            if (p == null) return;
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.drawColor(0xFFFFFFFF);
            new PageRenderer(this).drawFitted(c, p, w, h);
            main.post(() -> {
                covers.put(first + "@" + w, bmp);
                if (into != null) into.setImageBitmap(bmp);
                else updateBookTabs();
            });
        });
    }

    private void openSideBook(Ink.Notebook b, int page) {
        ArrayList<Ink.Page> pages = new ArrayList<>();
        for (String id : b.pages) pages.add(store.pageOrPlaceholder(id, b.id));
        if (pages.isEmpty()) return;
        sideBookPages = pages;
        sideBookNb = b;
        ArrayList<String> list = sideBooks();
        if (!list.contains(b.id)) list.add(b.id);
        saveSideBooks(list);
        prefs.edit().putString("sideBook:" + notebook.id, b.id).putBoolean("sideBookOpen:" + notebook.id, true).apply();
        ink.setCompanion(b.title, pages, page);
        updateBookTabs();
        hintOnce("companionHint", "El libro va a la derecha: desliza sobre él para pasar sus hojas. Acerca el S Pen al borde derecho para ver tus libros");
    }

    /** El libro abierto al lado y sus hojas (la misma lista que dibuja la vista). */
    private ArrayList<Ink.Page> sideBookPages = new ArrayList<>();
    private Ink.Notebook sideBookNb;

    /** Cierra el libro que se ve (quita su etiqueta); si quedan otros, se ve el último. */
    private void closeSideBook() {
        ArrayList<String> list = sideBooks();
        if (sideBookNb != null) list.remove(sideBookNb.id);
        saveSideBooks(list);
        sideBookNb = null;
        Ink.Notebook next = list.isEmpty() ? null : store.notebook(list.get(list.size() - 1));
        if (next != null) {
            openSideBook(next, sideBookPage(next));
            return;
        }
        ink.setCompanion(null, null, 0);
        prefs.edit().putBoolean("sideBookOpen:" + notebook.id, false).apply();
        updateBookTabs();
    }

    @Override
    public void onCompanionCapture(Bitmap crop, String source) {
        pasteCapture(crop, source);
    }

    @Override
    public void onCompanionAdd() {
        pickSideBook();
    }

    @Override
    public void onCompanionClose() {
        closeSideBook();
    }

    @Override
    public void onCompanionPage(int page) {
        if (sideBookNb != null) prefs.edit().putInt("sideBookPage:" + notebook.id + ":" + sideBookNb.id, page).apply();
    }

    /** Un recorte del libro, como imagen en la página del cuaderno que se ve. */
    private void pasteCapture(Bitmap crop, String source) {
        new Thread(() -> {
            try {
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                crop.compress(Bitmap.CompressFormat.JPEG, 92, png);
                String id = store.putAssetBytes(png.toByteArray());
                int w = crop.getWidth(), h = crop.getHeight();
                main.post(() -> {
                    Ink.Page p = ink.visiblePage();
                    float width = Math.min(560, (p != null ? p.w() : Ink.W) - 120);
                    ink.insertImage(id, w, h, width);
                    sync.sendAsset(id);
                    Ui.toast(this, "Recorte de «" + source + "» pegado en la página " + (index + 1));
                });
            } catch (IOException | RuntimeException e) {
                main.post(() -> Ui.toast(this, "No se pudo pegar el recorte"));
            }
        }).start();
    }

    // ---- Modo libro ----

    private BookView book;
    private FrameLayout bookLayer;
    private View bookBar;
    private TextView bookTitle;

    /** El cuaderno como un libro: hojas que se pasan. Para leer; al salir, vuelve a la página donde quedó. */
    private void openBook() {
        if (book != null) return;
        save();
        ArrayList<Ink.Page> list = notebookPages();
        // Abre donde quedó el marcador, si hay: «hasta aquí leí».
        int mark = prefs.getInt("bookmark:" + notebook.id, -1);
        int start = mark >= 0 && mark < list.size() ? mark : index;
        FrameLayout layer = new FrameLayout(this);
        layer.setClickable(true);
        book = new BookView(this, list, start, paperDark, new BookView.Listener() {
            @Override
            public void onBookPage(int first) {
                showBookTitle();
            }

            @Override
            public void onBookStroke(int page, Ink.Stroke st) {
                ink.addStroke(page, st);
            }

            @Override
            public boolean onBookErase(int page, float x, float y, float r) {
                return ink.eraseAt(page, x, y, r);
            }

            @Override
            public void onBookTap() {
                if (bookBar == null) return;
                boolean show = bookBar.getAlpha() < 0.5f;
                bookBar.animate().alpha(show ? 1 : 0).translationY(show ? 0 : -Ui.dp(PageActivity.this, 20)).setDuration(200).start();
            }
        });
        book.setMode(prefs.getInt("bookMode", BookView.BOOK));
        book.setPaper(prefs.getInt("bookPaper", BookView.PAPER_CREAM));
        book.setSound(prefs.getBoolean("bookSound", true));
        book.setBookmark(mark);
        book.setPressureMode(ink.pressureMode);
        book.prepareSound();
        layer.addView(book, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int ink2 = 0xFFE7E0D4;
        GlassLayout bar = new GlassLayout(this, book, 0xCC28211B, Ui.dp(this, 24));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        IconView back = new IconView(this, IconView.BACK, ink2, "Volver al cuaderno");
        back.setOnClickListener(v -> closeBook());
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        bookTitle = Ui.text(this, "", 13, ink2, true);
        bookTitle.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 12), 0);
        bar.addView(bookTitle);
        TextView modeChip = bookChip(book.mode() == BookView.MANGA ? "Manga" : "Libro");
        modeChip.setContentDescription("Libro (pasar hojas) o manga (bajar sin parar)");
        modeChip.setOnClickListener(v -> {
            int m = book.mode() == BookView.MANGA ? BookView.BOOK : BookView.MANGA;
            book.setMode(m);
            prefs.edit().putInt("bookMode", m).apply();
            modeChip.setText(m == BookView.MANGA ? "Manga" : "Libro");
        });
        bar.addView(modeChip);
        TextView paperChip = bookChip("Papel");
        paperChip.setOnClickListener(v -> bookPaperMenu());
        bar.addView(paperChip);
        IconView ribbon = new IconView(this, IconView.RIBBON, ink2, "Marcador: hasta aquí leí");
        ribbon.setOnClickListener(v -> toggleBookmark());
        bar.addView(ribbon, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        // Lápiz, resaltador y goma: con el S Pen se escribe encima; los dedos siguen pasando hojas.
        GlassLayout pill = new GlassLayout(this, book, 0xCC28211B, Ui.dp(this, 24));
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        IconView[] tools = new IconView[3];
        int[] kinds = {BookView.INK_PEN, BookView.INK_HIGHLIGHT, BookView.INK_ERASER};
        int[] glyphs = {IconView.PEN, IconView.HIGHLIGHTER, IconView.ERASER};
        String[] names = {"Escribir con el lápiz (toca otra vez: color)", "Resaltar (toca otra vez: color)", "Borrar lo escrito"};
        for (int i = 0; i < 3; i++) {
            int kind = kinds[i];
            IconView t = new IconView(this, glyphs[i], ink2, names[i]);
            t.activeColors(0xFFE7E0D4, 0xFF28211B);
            t.setOnClickListener(v -> {
                if (book == null) return;
                if (book.inkTool() == kind && kind != BookView.INK_ERASER) {
                    bookInkColors(kind, tools);
                    return;
                }
                boolean off = book.inkTool() == kind;
                setBookInk(off ? BookView.INK_NONE : kind, tools);
                if (!off) hintOnce("bookInkHint", "Escribe con el S Pen; los dedos siguen pasando hojas y haciendo zoom. Toca otra vez la herramienta para cambiar el color");
            });
            tools[i] = t;
            pill.addView(t, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        }
        IconView bookUndo = new IconView(this, IconView.UNDO, ink2, "Deshacer");
        bookUndo.setOnClickListener(v -> {
            ink.undo();
            if (book != null) book.refresh();
        });
        pill.addView(bookUndo, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL);
        plp.leftMargin = Ui.dp(this, 8);
        IconView postit = new IconView(this, IconView.NOTE, ink2, "Post-it en esta hoja");
        postit.setOnClickListener(v -> bookPostIt());
        bar.addView(postit, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        TextView marks = bookChip("Marcas");
        marks.setContentDescription("El marcador y los post-its del libro, para ir a ellos");
        marks.setOnClickListener(v -> bookMarks());
        bar.addView(marks);
        IconView voice = new IconView(this, IconView.SPEAKER, ink2, "Leer en voz alta desde aquí");
        voice.setOnClickListener(v -> readFrom(book.first(), 0));
        bar.addView(voice, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        blp.topMargin = Ui.dp(this, 10);
        layer.addView(bar, blp);
        layer.addView(pill, plp);
        bookBar = bar;
        // Pantalla completa: las hojas ocupan casi toda la tablet; la barra flota encima y se esconde sola.
        Ui.immersive(this, true);
        root.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bookLayer = layer;
        if (readBar != null) readBar.bringToFront();
        showBookTitle();
        bar.postDelayed(() -> {
            if (bookBar == bar) bar.animate().alpha(0).translationY(-Ui.dp(this, 20)).setDuration(300).start();
        }, 2500);
        layer.setAlpha(0);
        layer.animate().alpha(1).setDuration(260).start();
        if (mark >= 0 && mark != index) Ui.toast(this, "Sigues donde quedaste: página " + (mark + 1));
        hintOnce("bookHint", "Desliza o toca los bordes para pasar de hoja. Dos dedos o doble toque: zoom. Toca el centro para los controles. Con el lápiz de la barra escribes y resaltas encima");
    }

    private TextView bookChip(String label) {
        TextView t = Ui.text(this, label, 13, 0xFFE7E0D4, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        t.setMinHeight(Ui.dp(this, 36));
        t.setBackground(Ui.round(0x22FFFFFF, Ui.dp(this, 18)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
        lp.leftMargin = Ui.dp(this, 4);
        lp.rightMargin = Ui.dp(this, 4);
        t.setLayoutParams(lp);
        return t;
    }

    /** El papel del libro (blanco, crema, sepia, noche) y el sonido al pasar la hoja. */
    private void bookPaperMenu() {
        if (book == null) return;
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        int[] swatch = {0xFFFFFFFF, 0xFFF6EEDC, 0xFFE8D5B0, 0xFF2B2622};
        for (int i = 0; i < BookView.PAPER_NAMES.length; i++) {
            int p = i;
            tiles.add(new OptionDock.Tile(dock.swatch(swatch[i]), BookView.PAPER_NAMES[i], book.paper() == i, () -> {
                book.setPaper(p);
                prefs.edit().putInt("bookPaper", p).apply();
            }));
        }
        boolean on = prefs.getBoolean("bookSound", true);
        tiles.add(new OptionDock.Tile(glyph(IconView.SPEAKER), on ? "Sonido al pasar: sí" : "Sonido al pasar: no", on, () -> {
            prefs.edit().putBoolean("bookSound", !on).apply();
            if (book != null) book.setSound(!on);
        }));
        dock.tiles("Papel", tiles);
    }

    /** Elige la herramienta del lápiz en el libro y marca su botón. */
    private void setBookInk(int kind, IconView[] tools) {
        int color = kind == BookView.INK_HIGHLIGHT ? ink.highlighterColor : ink.penColor;
        float width = kind == BookView.INK_HIGHLIGHT ? ink.highlighterWidth : ink.penWidth;
        book.setInk(kind, color, width);
        int[] kinds = {BookView.INK_PEN, BookView.INK_HIGHLIGHT, BookView.INK_ERASER};
        for (int i = 0; i < tools.length; i++) tools[i].setActive(kinds[i] == kind);
    }

    /** Los colores del lápiz o del resaltador (los mismos del cuaderno). */
    private void bookInkColors(int kind, IconView[] tools) {
        boolean hl = kind == BookView.INK_HIGHLIGHT;
        int[] colors = hl ? HL_COLORS : PEN_COLORS;
        int now = hl ? ink.highlighterColor : ink.penColor;
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        String[] penNames = {"Negro", "Azul", "Rojo", "Verde", "Morado", "Naranja"}, hlNames = {"Amarillo", "Verde", "Rosa", "Azul"};
        for (int i = 0; i < colors.length; i++) {
            int c = colors[i];
            tiles.add(new OptionDock.Tile(dock.swatch(c), (hl ? hlNames : penNames)[i], c == now, () -> {
                if (hl) {
                    ink.highlighterColor = c;
                    prefs.edit().putInt("hlColor", c).apply();
                } else {
                    ink.penColor = c;
                    prefs.edit().putInt("penColor", c).apply();
                }
                if (book != null) setBookInk(kind, tools);
            }));
        }
        dock.tiles(hl ? "Resaltador" : "Lápiz", tiles);
    }

    /** Un post-it pegado al borde derecho de la hoja que se ve, debajo de los que ya hay ahí. */
    private void bookPostIt() {
        if (book == null) return;
        int here = book.first();
        Ink.Page p = ink.pageAtIndex(here);
        if (p == null) return;
        float y = 60;
        for (Ink.Note n : p.notes) if (n.x > p.w() / 2) y = Math.max(y, n.y + ink.renderer().noteHeight(n) + 24);
        float w = new Ink.Note("").w;
        // putNote centra la nota en x: así queda a 30 del borde.
        noteDialog(here, null, p.w() - 30 - w / 2, Math.min(y, p.h() - 200) + 30, () -> {
            save();
            if (book != null) book.refresh();
        });
    }

    /** El marcador y los post-its: tocar uno lleva a su hoja. */
    private void bookMarks() {
        if (book == null) return;
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        int mark = prefs.getInt("bookmark:" + notebook.id, -1);
        if (mark >= 0 && mark < ink.pageCount()) {
            tiles.add(new OptionDock.Tile(glyph(IconView.RIBBON), "Hasta aquí leí · pág. " + (mark + 1), false, () -> book.showPage(mark)));
        }
        for (int i = 0; i < ink.pageCount(); i++) {
            Ink.Page p = ink.pageAtIndex(i);
            for (Ink.Note n : p.notes) {
                int at = i;
                String t = n.text.replace('\n', ' ');
                if (t.length() > 40) t = t.substring(0, 39) + "…";
                tiles.add(new OptionDock.Tile(dock.swatch(n.color), "Pág. " + (i + 1) + " · " + t, false, () -> book.showPage(at)));
            }
        }
        if (tiles.isEmpty()) {
            Ui.toast(this, "Aún no hay marcas: usa la cinta (hasta aquí leí) o pega un post-it");
            return;
        }
        dock.tiles("Marcas", tiles);
    }

    /** La cinta: «hasta aquí leí». En la página que se ve; tocar otra vez la quita. */
    private void toggleBookmark() {
        if (book == null) return;
        String key = "bookmark:" + notebook.id;
        int mark = prefs.getInt(key, -1), here = book.first();
        if (mark == here) {
            prefs.edit().remove(key).apply();
            book.setBookmark(-1);
            Ui.toast(this, "Marcador quitado");
        } else {
            prefs.edit().putInt(key, here).apply();
            book.setBookmark(here);
            Ui.toast(this, "Marcador en la página " + (here + 1) + ": el libro abrirá aquí");
        }
    }

    private void showBookTitle() {
        if (book == null || bookTitle == null) return;
        int f = book.first() + 1, n = notebook.pages.size();
        boolean two = book.spread() && f < n;
        bookTitle.setText(notebook.title + " · " + (two ? "págs. " + f + "–" + (f + 1) : "pág. " + f) + " de " + n);
    }

    private void closeBook() {
        if (book == null) return;
        int at = book.first();
        View layer = bookLayer;
        book = null;
        bookLayer = null;
        bookBar = null;
        bookTitle = null;
        ink.scrollToPage(at, false);
        Ui.immersive(this, false);
        layer.animate().alpha(0).setDuration(200).withEndAction(() -> root.removeView(layer)).start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveRichEdit(false);
        if (SyncClient.open == ink) SyncClient.open = null;
        if (sync == null) return;
        sync.removeListener(this);
        save();
    }

    // ---- Barras ----

    private IconView icon(int which, String label, View.OnClickListener click) {
        IconView v = new IconView(this, which, fg, label);
        if (darkBar) v.activeColors(0xFFE5E7EB, 0xFF111827);
        v.setOnClickListener(click);
        return v;
    }

    private View sep(boolean vertical) {
        View v = new View(this);
        v.setBackgroundColor(fg & 0xFFFFFF | 0x26000000);
        LinearLayout.LayoutParams lp = vertical
                ? new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 1))
                : new LinearLayout.LayoutParams(Ui.dp(this, 1), Ui.dp(this, 26));
        if (vertical) lp.topMargin = lp.bottomMargin = Ui.dp(this, 6);
        else lp.leftMargin = lp.rightMargin = Ui.dp(this, 6);
        lp.gravity = Gravity.CENTER;
        v.setLayoutParams(lp);
        return v;
    }

    /** Un botón de la barra, al tamaño elegido (compacta o normal). */
    private View sized(View v) {
        v.setLayoutParams(new LinearLayout.LayoutParams(iconPx, iconPx));
        return v;
    }

    private boolean vertical() {
        return BarSettings.LEFT.equals(barPos) || BarSettings.RIGHT.equals(barPos);
    }

    private boolean colorsInBar() {
        return BarSettings.C_BAR.equals(colorsMode);
    }

    private boolean colorsFloat() {
        return BarSettings.C_FLOAT.equals(colorsMode);
    }

    /** Radio de las esquinas según la forma elegida. */
    private int corner() {
        int shape = BarSettings.shape(this);
        return shape == 0 ? barH / 2 : Ui.dp(this, shape == 1 ? 14 : 6);
    }

    /** Colores, tamaño, posición y plegado según Personalizar. */
    private void loadBarLook() {
        BarSettings.migrate(this);
        fg = paperDark ? 0xFFF3F4F6 : Ui.ICON;
        fgMuted = paperDark ? 0xFFB6BEC9 : Ui.ICON_MUTED;
        glass = paperDark ? 0xB81E2228 : Ui.GLASS_LIGHT;
        barStyle = BarSettings.style(this);
        compactBar = BarSettings.compact(this);
        barH = Ui.dp(this, compactBar ? 46 : 56);
        iconPx = Ui.dp(this, compactBar ? 38 : 44);
        darkBar = paperDark;
        int barColor = BarSettings.color(this);
        if (barColor != 0) {
            boolean light = BarSettings.isLight(barColor);
            glass = (barColor & 0x00FFFFFF) | 0xE6000000;
            fg = light ? Ui.ICON : 0xFFF3F4F6;
            fgMuted = light ? Ui.ICON_MUTED : 0xFFB6BEC9;
            darkBar = !light;
        }
        barPos = BarSettings.pos(this);
        fold = BarSettings.fold(this);
        foldByPen = BarSettings.foldByPen(this);
        colorsMode = BarSettings.colorsMode(this);
    }

    /** Arma (o rehace, si se cambió algo en Personalizar) la barra, los colores y sus pestañas. */
    private void buildBars() {
        for (View v : new View[] {bar, palette, barTab, colorsTab}) if (v != null) stage.removeView(v);
        if (barAnim != null) barAnim.cancel();
        if (palAnim != null) palAnim.cancel();
        loadBarLook();
        rebuildLowerBars();
        inlinePalette = null;
        palette = palette();
        bar = toolbar();
        int at = stage.indexOfChild(ink) + 1;
        stage.addView(palette, at, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        stage.addView(bar, at + 1, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        barTab = fold ? barTab() : null;
        colorsTab = fold && !colorsInBar() ? colorsTab() : null;
        if (barTab != null) stage.addView(barTab, at + 2, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (colorsTab != null) stage.addView(colorsTab, at + 3, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        barOpen = paletteOpen = !fold;
        layoutBars();
        refreshTools();
        animateBar(barOpen, false);
        animatePalette(paletteOpen, false);
    }

    /**
     * La barra de selección y la de abajo (figuras y circuitos) se rehacen con el
     * resto: así Personalizar cambia también su color, forma y la rueda/barra de
     * circuitos al instante, sin salir y volver a entrar.
     */
    private void rebuildLowerBars() {
        boolean selShown = selectionBar != null && selectionBar.getVisibility() == View.VISIBLE;
        if (shapeBar != null) {
            closeDockNow();
            dockCollapsedWidth = 0;
        }
        for (View v : new View[] {selectionBar, shapeBar}) if (v != null) stage.removeView(v);
        int at = stage.indexOfChild(ink) + 1;
        selectionBar = selectionBar();
        stage.addView(selectionBar, at, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, barH));
        selectionBar.setVisibility(selShown ? View.VISIBLE : View.GONE);
        shapeBar = shapeBar();
        stage.addView(shapeBar, at + 1, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        shapeBar.setVisibility(View.GONE);
        // Si se estaba con circuitos, se sigue con circuitos.
        if (ink.circuitMode) {
            shapeRow.setVisibility(View.GONE);
            circuitDock.setVisibility(View.VISIBLE);
        }
    }

    /** Dónde va cada cosa según la posición elegida y los bordes del sistema. */
    private void layoutBars() {
        if (bar == null) return;
        int gap = Ui.dp(this, 10), side = Ui.dp(this, 14);
        int w = stage.getWidth() > 0 ? stage.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int h = stage.getHeight() > 0 ? stage.getHeight() : getResources().getDisplayMetrics().heightPixels;
        boolean v = vertical();
        FrameLayout.LayoutParams b = new FrameLayout.LayoutParams(v ? barH : ViewGroup.LayoutParams.WRAP_CONTENT, v ? ViewGroup.LayoutParams.WRAP_CONTENT : barH);
        switch (barPos) {
            case BarSettings.BOTTOM: b.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL; b.bottomMargin = inBottom + gap; break;
            case BarSettings.LEFT: b.gravity = Gravity.START | Gravity.CENTER_VERTICAL; b.leftMargin = inLeft + gap; b.topMargin = inTop + gap; b.bottomMargin = inBottom + gap; break;
            case BarSettings.RIGHT: b.gravity = Gravity.END | Gravity.CENTER_VERTICAL; b.rightMargin = inRight + gap; b.topMargin = inTop + gap; b.bottomMargin = inBottom + gap; break;
            default: b.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; b.topMargin = inTop + gap;
        }
        bar.setLayoutParams(b);
        bar.maxWidth = v ? Integer.MAX_VALUE : w - 2 * gap;
        // Los colores: del lado contrario a una barra de pie; flotando donde se dejaron.
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (colorsFloat()) {
            p.gravity = Gravity.TOP | Gravity.START;
            p.leftMargin = Math.round(Math.max(inLeft, Math.min(w - Ui.dp(this, 60), BarSettings.floatX(this) * w)));
            p.topMargin = Math.round(Math.max(inTop, Math.min(h - Ui.dp(this, 200), BarSettings.floatY(this) * h)));
        } else if (paletteAtEnd()) {
            p.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            p.rightMargin = inRight + side;
        } else {
            p.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            p.leftMargin = inLeft + side;
        }
        palette.setLayoutParams(p);
        // Las pestañas, pegadas a su borde.
        if (barTab != null) {
            FrameLayout.LayoutParams t = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            switch (barPos) {
                case BarSettings.BOTTOM: t.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL; t.bottomMargin = inBottom; break;
                case BarSettings.LEFT: t.gravity = Gravity.START | Gravity.CENTER_VERTICAL; t.leftMargin = inLeft; break;
                case BarSettings.RIGHT: t.gravity = Gravity.END | Gravity.CENTER_VERTICAL; t.rightMargin = inRight; break;
                default: t.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; t.topMargin = inTop;
            }
            barTab.setLayoutParams(t);
        }
        if (colorsTab != null) {
            FrameLayout.LayoutParams t = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (colorsFloat()) {
                t.gravity = Gravity.TOP | Gravity.START;
                t.leftMargin = p.leftMargin;
                t.topMargin = p.topMargin;
            } else if (paletteAtEnd()) {
                t.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
                t.rightMargin = inRight;
            } else {
                t.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
                t.leftMargin = inLeft;
            }
            colorsTab.setLayoutParams(t);
        }
        // Lo de abajo (selección, figuras, nombre) sube si la barra está abajo.
        boolean barBottom = BarSettings.BOTTOM.equals(barPos);
        FrameLayout.LayoutParams sel = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, barH,
                (barBottom ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL);
        if (barBottom) sel.topMargin = inTop + gap;
        else sel.bottomMargin = inBottom + Ui.dp(this, 18);
        selectionBar.setLayoutParams(sel);
        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                (barBottom ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL);
        if (barBottom) dockLp.topMargin = sel.topMargin;
        else dockLp.bottomMargin = sel.bottomMargin;
        shapeBar.setLayoutParams(dockLp);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 30),
                (barBottom ? Gravity.TOP : Gravity.BOTTOM) | (BarSettings.LEFT.equals(barPos) ? Gravity.END : Gravity.START));
        tl.leftMargin = inLeft + side;
        tl.rightMargin = inRight + side;
        if (barBottom) tl.topMargin = inTop + Ui.dp(this, 12);
        else tl.bottomMargin = inBottom + Ui.dp(this, 12);
        titleChip.setLayoutParams(tl);
        ink.topInset = BarSettings.TOP.equals(barPos) ? inTop + gap + barH : inTop + gap;
    }

    private boolean paletteAtEnd() {
        return BarSettings.LEFT.equals(barPos);
    }

    private GlassLayout toolbar() {
        boolean v = vertical();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(v ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(v ? Gravity.CENTER_HORIZONTAL : Gravity.CENTER_VERTICAL);
        if (v) row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        else row.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 12), 0);
        row.addView(sized(icon(IconView.BACK, "Volver a los cuadernos", x -> finish())));

        // Tocar otra vez la herramienta activa abre sus opciones.
        pen = icon(IconView.PEN, "Pluma (toca otra vez para el tipo)", x -> {
            if (ink.tool == InkView.PEN) chooseKind();
            else setTool(InkView.PEN);
        });
        highlighter = icon(IconView.HIGHLIGHTER, "Resaltador", x -> setTool(InkView.HIGHLIGHTER));
        eraser = icon(IconView.ERASER, "Goma (toca otra vez para el modo)", x -> {
            if (ink.tool == InkView.ERASER) chooseEraser();
            else setTool(InkView.ERASER);
        });
        lasso = icon(IconView.LASSO, "Lazo: toca una palabra, rodea o pasa por encima", x -> setTool(InkView.LASSO));
        shapes = icon(IconView.SHAPES, "Figuras (toca otra vez para la galería)", x -> {
            if (ink.tool == InkView.SHAPE) toggleDock();
            else setTool(InkView.SHAPE);
        });
        text = icon(IconView.TEXT, "Texto: toca la hoja para escribir", x -> setTool(InkView.TEXT));
        tape = icon(IconView.TAPE, "Cinta: tapa algo; tócala con el dedo para destaparla", x -> setTool(InkView.TAPE));
        laser = icon(IconView.LASER, "Puntero láser (también en el PC)", x -> setTool(InkView.LASER));
        note = icon(IconView.NOTE, "Notas: no salen al exportar; pueden ir fuera de la hoja", x -> setTool(InkView.NOTE));
        neuron = icon(IconView.NEURON, "Lápiz neurona: rodea lo que se relaciona", x -> setTool(InkView.LINK));
        ruler = icon(IconView.RULER, "Regla, escuadra, transportador y compás", x -> guideMenu());
        undo = icon(IconView.UNDO, "Deshacer", x -> ink.undo());
        redo = icon(IconView.REDO, "Rehacer", x -> ink.redo());
        finger = icon(IconView.HAND, "Dibujar con el dedo", x -> {
            ink.fingerDraws = !ink.fingerDraws;
            prefs.edit().putBoolean("finger", ink.fingerDraws).apply();
            refreshTools();
            Ui.toast(this, ink.fingerDraws ? "El dedo dibuja (dos dedos mueven la hoja)" : "El dedo mueve la hoja; dibuja el lápiz");
        });
        IconView fit = icon(IconView.FIT, "Ver la página entera (otra vez: al ancho)", x -> {
            if (ink.fittedWhole()) ink.fitWidth();
            else ink.fitWholePage();
        });
        // Cada botón por su clave: el orden lo da BarSettings.KEYS.
        java.util.HashMap<String, View> views = new java.util.HashMap<>();
        views.put("undo", undo);
        views.put("redo", redo);
        views.put("pen", pen);
        views.put("highlighter", highlighter);
        views.put("eraser", eraser);
        views.put("lasso", lasso);
        views.put("shapes", shapes);
        views.put("ruler", ruler);
        views.put("text", text);
        views.put("note", note);
        views.put("insert", icon(IconView.IMAGE, "Insertar foto o PDF", x -> insertMenu()));
        views.put("laser", laser);
        views.put("tape", tape);
        views.put("neuron", neuron);
        views.put("prev", icon(IconView.PREV, "Página anterior", x -> ink.scrollToPage(index - 1, true)));
        views.put("next", icon(IconView.NEXT, "Página siguiente", x -> ink.scrollToPage(index + 1, true)));
        views.put("add", icon(IconView.PLUS, "Página nueva", x -> addPageMenu()));
        views.put("pages", icon(IconView.PAGES, "Páginas: abre la columna de miniaturas", x -> togglePagesPanel()));
        views.put("read", icon(IconView.SPEAKER, "Leer en voz alta desde esta página", x -> readFrom(index, 0)));
        views.put("book", icon(IconView.BOOK, "Modo libro: pasar las hojas como en un libro", x -> openBook()));
        views.put("side", icon(IconView.BOOK_SIDE, "Libro al lado: otro cuaderno o un PDF que te acompaña", x -> toggleSideBook()));
        views.put("export", icon(IconView.EXPORT, "Compartir el cuaderno o exportarlo (PDF, imagen…)", x -> exportMenu()));
        views.put("template", icon(IconView.PAGE, "Plantilla de la hoja", x -> chooseTemplate()));
        views.put("fit", fit);
        views.put("present", icon(IconView.PLAY, "Presentar desde esta página", x -> present()));
        views.put("dark", icon(IconView.MOON, paperDark ? "Hoja clara" : "Hoja oscura (al exportar sale blanca)", x -> togglePaper()));
        views.put("finger", finger);
        java.util.Set<String> hidden = BarSettings.effectiveHidden(this);
        barItems.clear();
        boolean needSep = true, inlineDone = false;
        for (int i = 0; i < BarSettings.KEYS.length; i++) {
            String k = BarSettings.KEYS[i];
            if (k.equals("|")) {
                // «En la barra»: colores y grosores justo después de las herramientas.
                if (colorsInBar() && !inlineDone && i > 0 && BarSettings.COLORS_AFTER.equals(BarSettings.KEYS[i - 1])) {
                    inlineDone = true;
                    inlinePalette = new LinearLayout(this);
                    inlinePalette.setOrientation(v ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
                    inlinePalette.setGravity(Gravity.CENTER);
                    palette.removeView(colors);
                    palette.removeView(widths);
                    palette.removeView(paletteSep);
                    colors.setOrientation(v ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
                    widths.setOrientation(v ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
                    inlinePalette.addView(sep(v));
                    inlinePalette.addView(colors);
                    inlinePalette.addView(widths);
                    row.addView(inlinePalette);
                }
                needSep = true;
                continue;
            }
            View b = views.get(k);
            if (b == null) continue;
            barItems.put(k, b);
            if (hidden.contains(k)) continue;
            if (needSep) {
                row.addView(sep(v));
                needSep = false;
            }
            row.addView(sized(b));
        }
        // Lo escondido, a mano en «⋯» (y desde ahí, Personalizar).
        row.addView(sized(icon(IconView.DOTS, hidden.isEmpty() ? "Más: personalizar la barra" : "Más herramientas y personalizar", x -> overflowMenu())));

        dot = new View(this);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9));
        if (v) dlp.topMargin = Ui.dp(this, 6);
        else dlp.leftMargin = Ui.dp(this, 6);
        row.addView(dot, dlp);

        GlassLayout g = new GlassLayout(this, ink, glass, corner());
        g.setOrientation(v ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        g.setGravity(Gravity.CENTER);
        if (v) {
            ScrollView scroll = new ScrollView(this);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            g.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            HorizontalScrollView scroll = new HorizontalScrollView(this);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
            g.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return g;
    }

    // ---- Pestañas: plegar y desplegar con animación ----

    /** Hacia dónde apunta la flecha de la pestaña plegada (hacia dentro de la pantalla). */
    private float tabRotation() {
        switch (barPos) {
            case BarSettings.BOTTOM: return -90;
            case BarSettings.LEFT: return 0;
            case BarSettings.RIGHT: return 180;
            default: return 90;
        }
    }

    private GlassLayout barTab() {
        boolean v = vertical();
        GlassLayout t = new GlassLayout(this, ink, glass, Ui.dp(this, 13));
        t.setGravity(Gravity.CENTER);
        barChevron = icon(IconView.NEXT, "Abrir la barra", x -> toggleBar());
        barChevron.setRotation(tabRotation());
        t.addView(barChevron, new LinearLayout.LayoutParams(Ui.dp(this, v ? 26 : 64), Ui.dp(this, v ? 64 : 26)));
        t.setContentDescription("Abrir o plegar la barra");
        return t;
    }

    private GlassLayout colorsTab() {
        GlassLayout t = new GlassLayout(this, ink, glass, Ui.dp(this, colorsFloat() ? 22 : 13));
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        colorsDot = new View(this);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16));
        dp.bottomMargin = colorsFloat() ? 0 : Ui.dp(this, 2);
        t.addView(colorsDot, dp);
        if (!colorsFloat()) {
            colorsChevron = new IconView(this, IconView.NEXT, fg, "");
            colorsChevron.setRotation(paletteAtEnd() ? 180 : 0);
            colorsChevron.setClickable(false);
            t.addView(colorsChevron, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        } else {
            colorsChevron = null;
        }
        int pad = Ui.dp(this, colorsFloat() ? 12 : 4);
        t.setPadding(pad, Ui.dp(this, colorsFloat() ? 12 : 10), pad, Ui.dp(this, colorsFloat() ? 12 : 8));
        t.setClickable(true);
        t.setContentDescription("Abrir los colores");
        t.setOnClickListener(x -> togglePalette());
        return t;
    }

    private void toggleBar() {
        animateBar(!barOpen, true);
        keepBarsOpen();
    }

    private void togglePalette() {
        animatePalette(!paletteOpen, true);
        keepBarsOpen();
    }

    /** Fuera de la pantalla, del lado de su borde. */
    private float barHidden() {
        int gap = Ui.dp(this, 10);
        switch (barPos) {
            case BarSettings.BOTTOM: return inBottom + gap + barH + Ui.dp(this, 6);
            case BarSettings.LEFT: return -(inLeft + gap + barH + Ui.dp(this, 6));
            case BarSettings.RIGHT: return inRight + gap + barH + Ui.dp(this, 6);
            default: return -(inTop + gap + barH + Ui.dp(this, 6));
        }
    }

    /** Abierta, la pestaña queda colgando justo después de la barra. */
    private float tabOpenOffset() {
        float d = Ui.dp(this, 10) + barH - Ui.dp(this, 2);
        return BarSettings.BOTTOM.equals(barPos) || BarSettings.RIGHT.equals(barPos) ? -d : d;
    }

    /** La barra baja (o entra de lado) con un rebote suave; al plegarse sale rápida. */
    private void animateBar(boolean open, boolean animate) {
        barOpen = open;
        if (barAnim != null) barAnim.cancel();
        if (!fold) {
            bar.setVisibility(View.VISIBLE);
            bar.setTranslationX(0);
            bar.setTranslationY(0);
            bar.setAlpha(1);
            return;
        }
        boolean v = vertical();
        float hidden = barHidden(), tabOpen = tabOpenOffset(), base = tabRotation();
        float from = v ? bar.getTranslationX() : bar.getTranslationY();
        float start = hidden == 0 ? 0 : 1 - from / hidden;
        float end = open ? 1 : 0;
        bar.setVisibility(View.VISIBLE);
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(animate ? start : end, end);
        a.setDuration(animate ? (open ? 320 : 220) : 0);
        a.setInterpolator(open ? new android.view.animation.OvershootInterpolator(1.1f) : new android.view.animation.DecelerateInterpolator(1.6f));
        a.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            float off = hidden * (1 - f);
            if (v) bar.setTranslationX(off);
            else bar.setTranslationY(off);
            bar.setAlpha(Math.max(0, Math.min(1, f * 1.4f)));
            if (barTab != null) {
                if (v) barTab.setTranslationX(tabOpen * f);
                else barTab.setTranslationY(tabOpen * f);
                barChevron.setRotation(base + 180 * Math.min(1, f));
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator an) {
                if (!barOpen) bar.setVisibility(View.INVISIBLE);
            }
        });
        barAnim = a;
        a.start();
    }

    /** Los colores salen de su borde (o crecen desde la burbuja si flotan). */
    private void animatePalette(boolean open, boolean animate) {
        paletteOpen = open;
        if (palAnim != null) palAnim.cancel();
        if (!fold || colorsInBar()) {
            palette.setTranslationX(0);
            palette.setScaleX(1);
            palette.setScaleY(1);
            palette.setAlpha(1);
            applyPaletteState();
            return;
        }
        boolean end = paletteAtEnd();
        int width = palette.getWidth() > 0 ? palette.getWidth() : Ui.dp(this, 56);
        float hidden = (end ? 1 : -1) * (width + Ui.dp(this, 20));
        float tabOpen = (end ? -1 : 1) * (width + Ui.dp(this, 8));
        boolean floating = colorsFloat();
        float target = open ? 1 : 0;
        float startF = floating ? palette.getAlpha() : (hidden == 0 ? 0 : 1 - palette.getTranslationX() / hidden);
        if (open && palette.getVisibility() != View.VISIBLE) palette.setVisibility(View.VISIBLE);
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(animate ? startF : target, target);
        a.setDuration(animate ? (open ? 300 : 200) : 0);
        a.setInterpolator(open ? new android.view.animation.OvershootInterpolator(1.0f) : new android.view.animation.DecelerateInterpolator(1.6f));
        a.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            if (floating) {
                float s = 0.4f + 0.6f * f;
                palette.setPivotX(0);
                palette.setPivotY(0);
                palette.setScaleX(s);
                palette.setScaleY(s);
                palette.setAlpha(Math.max(0, Math.min(1, f)));
                if (colorsTab != null) colorsTab.setAlpha(1 - Math.min(1, f));
            } else {
                palette.setTranslationX(hidden * (1 - f));
                palette.setAlpha(Math.max(0, Math.min(1, f * 1.4f)));
                if (colorsTab != null) colorsTab.setTranslationX(tabOpen * f);
                if (colorsChevron != null) colorsChevron.setRotation((end ? 180 : 0) + 180 * Math.min(1, f));
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator an) {
                applyPaletteState();
            }
        });
        palAnim = a;
        a.start();
    }

    /** Con «se abre con el lápiz»: se pliega sola un rato después. */
    private void keepBarsOpen() {
        if (!fold || !foldByPen) return;
        lastBarUse = android.os.SystemClock.uptimeMillis();
        main.removeCallbacks(hideBars);
        int wait = BarSettings.hideMs(this);
        // «Nunca»: se queda abierta hasta que se toque su pestaña.
        if (wait > 0) main.postDelayed(hideBars, wait + 100);
    }

    private void hideBarsNow() {
        if (!fold || !foldByPen) return;
        int wait = BarSettings.hideMs(this);
        if (wait <= 0) return;
        if (dock.isOpen() || designer != null || android.os.SystemClock.uptimeMillis() - lastBarUse < wait) {
            main.postDelayed(hideBars, Math.max(400, wait / 2));
            return;
        }
        if (barOpen) animateBar(false, true);
        if (paletteOpen) animatePalette(false, true);
    }

    /** El S Pen cerca de la pantalla (sin tocarla): cerca de una pestaña, se abre. */
    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (fold && foldByPen && designer == null && e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
                && (a == MotionEvent.ACTION_HOVER_ENTER || a == MotionEvent.ACTION_HOVER_MOVE)) {
            int zone = Ui.dp(this, 70);
            if (near(barTab, e, zone) || (barOpen && near(bar, e, zone))) {
                if (!barOpen) animateBar(true, true);
                keepBarsOpen();
            }
            if (near(colorsTab, e, zone) || (paletteOpen && near(palette, e, zone))) {
                if (!paletteOpen) animatePalette(true, true);
                keepBarsOpen();
            }
        }
        return super.dispatchGenericMotionEvent(e);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        // Mientras se usa la barra o los colores, no se pliegan.
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && fold && foldByPen && (near(bar, e, 0) || near(palette, e, 0))) keepBarsOpen();
        return super.dispatchTouchEvent(e);
    }

    /** ¿El punto está sobre la vista (con su desplazamiento) o a menos de `zone`? */
    private static boolean near(View v, MotionEvent e, int zone) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        float l = v.getLeft() + v.getTranslationX(), t = v.getTop() + v.getTranslationY();
        return e.getX() >= l - zone && e.getX() <= l + v.getWidth() + zone && e.getY() >= t - zone && e.getY() <= t + v.getHeight() + zone;
    }

    /** «⋯»: lo escondido de la barra y, bien visible, Personalizar. */
    private void overflowMenu() {
        java.util.Set<String> hidden = BarSettings.effectiveHidden(this);
        java.util.List<String> opensDock = java.util.Arrays.asList("ruler", "add", "pages", "template", "insert", "export");
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        for (String k : BarSettings.KEYS) {
            View v = barItems.get(k);
            if (v == null || !hidden.contains(k)) continue;
            boolean stays = opensDock.contains(k) || (k.equals("pen") && ink.tool == InkView.PEN) || (k.equals("eraser") && ink.tool == InkView.ERASER);
            OptionDock.Tile t = new OptionDock.Tile(glyph(BarSettings.icon(k)), BarSettings.label(k), false, v::performClick);
            tiles.add(stays ? t.stays() : t);
        }
        OptionDock.Action personalize = new OptionDock.Action("✦  Personalizar la barra", true, this::openDesigner);
        // El modo Word va siempre el primero.
        tiles.add(0, new OptionDock.Tile(glyph(IconView.DOC), wordMode ? "Salir del modo Word" : "Modo Word", wordMode, this::toggleWordMode));
        if (tiles.isEmpty()) {
            LinearLayout box = new LinearLayout(this);
            box.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), Ui.dp(this, 8));
            box.addView(dock.message("Todos los botones están en la barra. Puedes esconder los que no uses, moverla de lado, plegarla con pestañas y cambiarle el color."));
            dock.show("Barra", box, new OptionDock.Action("Cerrar", false, null), personalize);
        } else {
            dock.tiles("Más herramientas", tiles, personalize);
        }
    }

    // ---- Personalizar (concepto A): la página se encoge a la izquierda ----

    private void openDesigner() {
        if (designer != null) return;
        BarDesigner.ColorWheelHost.dock = dock;
        designer = new BarDesigner(this, new BarDesigner.Host() {
            @Override
            public void barChanged() {
                buildBars();
            }

            @Override
            public void closeDesigner() {
                PageActivity.this.closeDesigner();
            }
        });
        int w = root.getWidth(), h = root.getHeight(), m = Ui.dp(this, 22);
        int panelW = Math.min(Ui.dp(this, 440), Math.round(w * 0.42f));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(panelW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        lp.setMargins(m, inTop + m, inRight + m, inBottom + m);
        root.addView(designer.view, root.indexOfChild(stage) + 1, lp);
        root.setBackgroundColor(paperDark ? 0xFF0B0D10 : 0xFFE5E9EF);
        float s = Math.max(0.3f, (w - panelW - 3f * m) / w);
        stage.setPivotX(0);
        stage.setPivotY(h / 2f);
        stage.setClipToOutline(true);
        stage.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(PageActivity.this, 28));
            }
        });
        stage.animate().scaleX(s).scaleY(s).translationX(m).setDuration(320)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f)).start();
        designer.view.setTranslationX(panelW + m);
        designer.view.animate().translationX(0).setDuration(320).setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f)).start();
    }

    private void closeDesigner() {
        if (designer == null) return;
        View panel = designer.view;
        designer = null;
        stage.animate().scaleX(1).scaleY(1).translationX(0).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f))
                .withEndAction(() -> stage.setClipToOutline(false)).start();
        panel.animate().translationX(panel.getWidth() + Ui.dp(this, 22)).setDuration(240).withEndAction(() -> root.removeView(panel)).start();
    }

    // ---- Dedo quieto sobre la hoja ----

    @Override
    public void onPageLongPress(int page, float x, float y) {
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        tiles.add(new OptionDock.Tile(glyph(IconView.SPEAKER), "Leer desde aquí", false, () -> readFrom(page, y)));
        tiles.add(new OptionDock.Tile(glyph(IconView.PASTE), "Pegar", false, this::paste));
        tiles.add(new OptionDock.Tile(glyph(IconView.TEXT), "Cuadro de texto", false, () -> onTextRequest(page, null, x, y)).stays());
        tiles.add(new OptionDock.Tile(glyph(IconView.NOTE), "Nota adhesiva", false, () -> onNoteRequest(page, null, x, y)).stays());
        tiles.add(new OptionDock.Tile(glyph(IconView.COPY), "Portapapeles", false, this::showClipboard).stays());
        tiles.add(new OptionDock.Tile(glyph(IconView.IMAGE), "Foto o PDF", false, this::insertMenu).stays());
        tiles.add(new OptionDock.Tile(glyph(IconView.PAGE), "Plantilla de la hoja", false, this::chooseTemplate).stays());
        dock.tiles("En la hoja", tiles);
    }

    /** Lo que hay copiado (texto o imagen), para verlo antes de pegarlo. */
    private void showClipboard() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        android.content.ClipData clip = cm == null ? null : cm.getPrimaryClip();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, 0, pad, Ui.dp(this, 8));
        if (clip == null || clip.getItemCount() == 0) {
            box.addView(dock.message("El portapapeles está vacío. Copia un texto o una imagen (también en el PC) y vuelve aquí."));
            dock.show("Portapapeles", box, new OptionDock.Action("Cerrar", true, null));
            return;
        }
        android.content.ClipData.Item item = clip.getItemAt(0);
        boolean image = false;
        if (item.getUri() != null) {
            try {
                Bitmap b = loadImage(item.getUri(), 900);
                if (b != null) {
                    ImageView iv = new ImageView(this);
                    iv.setAdjustViewBounds(true);
                    iv.setImageBitmap(b);
                    box.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 220)));
                    image = true;
                }
            } catch (IOException | RuntimeException ignored) {
                // No es una imagen: se enseña como texto.
            }
        }
        if (!image) {
            CharSequence t = item.coerceToText(this);
            TextView tv = dock.message(t == null || t.length() == 0 ? "(vacío)" : t.length() > 600 ? t.subSequence(0, 600) + "…" : t.toString());
            tv.setMaxLines(12);
            box.addView(tv);
        }
        dock.show("Portapapeles", box, new OptionDock.Action("Cerrar", false, null), new OptionDock.Action("Pegar aquí", true, this::paste));
    }

    private GlassLayout palette() {
        GlassLayout g = new GlassLayout(this, ink, glass, BarSettings.shape(this) == 0 ? Ui.dp(this, 28) : corner());
        g.setOrientation(LinearLayout.VERTICAL);
        g.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(this, 6);
        g.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 8));
        colors = new LinearLayout(this);
        colors.setOrientation(LinearLayout.VERTICAL);
        widths = new LinearLayout(this);
        widths.setOrientation(LinearLayout.VERTICAL);
        // Flotantes: un asa para arrastrarlos a donde estorben menos.
        if (colorsFloat()) {
            View grip = new View(this);
            grip.setBackground(Ui.round(fg & 0xFFFFFF | 0x66000000, Ui.dp(this, 2)));
            FrameLayout gripCell = new FrameLayout(this);
            gripCell.addView(grip, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 4), Gravity.CENTER));
            gripCell.setContentDescription("Arrastrar los colores");
            gripCell.setOnTouchListener(new View.OnTouchListener() {
                float dx, dy;

                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) g.getLayoutParams();
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            dx = e.getRawX() - lp.leftMargin;
                            dy = e.getRawY() - lp.topMargin;
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            lp.leftMargin = Math.round(Math.max(0, Math.min(stage.getWidth() - g.getWidth(), e.getRawX() - dx)));
                            lp.topMargin = Math.round(Math.max(inTop, Math.min(stage.getHeight() - g.getHeight(), e.getRawY() - dy)));
                            g.setLayoutParams(lp);
                            if (colorsTab != null) {
                                FrameLayout.LayoutParams tl = (FrameLayout.LayoutParams) colorsTab.getLayoutParams();
                                tl.leftMargin = lp.leftMargin;
                                tl.topMargin = lp.topMargin;
                                colorsTab.setLayoutParams(tl);
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            BarSettings.prefs(PageActivity.this).edit()
                                    .putFloat(BarSettings.FLOAT_X, lp.leftMargin / (float) Math.max(1, stage.getWidth()))
                                    .putFloat(BarSettings.FLOAT_Y, lp.topMargin / (float) Math.max(1, stage.getHeight())).apply();
                            return true;
                        default:
                            return false;
                    }
                }
            });
            g.addView(gripCell, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 24)));
        }
        // Con su propio ancho: si no, toman el de la línea separadora.
        g.addView(colors, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        paletteSep = sep(true);
        g.addView(paletteSep);
        g.addView(widths, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // Los libros al lado: enseña o esconde sus etiquetas.
        paletteBook = icon(IconView.BOOK_SIDE, "Libros al lado: enseñar o esconder sus etiquetas", x -> toggleSideBook());
        paletteBook.setActive(prefs.getBoolean("bookTabs", false));
        g.addView(sep(true));
        g.addView(paletteBook, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        return g;
    }

    private IconView paletteBook;

    private GlassLayout selectionBar() {
        GlassLayout g = new GlassLayout(this, ink, glass, corner());
        g.setGravity(Gravity.CENTER_VERTICAL);
        g.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        selectionHint = Ui.text(this, BOX_HINT, 13, fgMuted, false);
        selectionHint.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        g.addView(selectionHint);
        editLine = icon(IconView.S_ARROW, "Cambiar de tipo", v -> ink.cycleSelectedLine());
        g.addView(editLine);
        editFlip = icon(IconView.FLIP, "Voltear", v -> ink.flipSelected());
        g.addView(editFlip);
        editImage = icon(IconView.SLIDERS, "Editar la imagen", v -> {
            Ink.Item it = ink.selectedImage();
            if (it != null) {
                startActivityForResult(new Intent(this, ImageEditActivity.class).putExtra("asset", it.asset), EDIT_IMAGE);
            }
        });
        g.addView(editImage);
        editText = icon(IconView.TEXT, "Editar el texto", v -> ink.editSelectedText());
        g.addView(editText);
        g.addView(icon(IconView.COPY, "Duplicar", v -> ink.duplicateSelection()));
        g.addView(icon(IconView.TRASH, "Borrar", v -> ink.deleteSelection()));
        g.addView(icon(IconView.CHECK, "Listo", v -> ink.clearSelection()));
        return g;
    }

    /**
     * Dock de la herramienta de figuras: un toque elige qué se arrastra. El botón
     * de más lo hace crecer, con el mismo cristal, hasta enseñar toda la galería.
     */
    private GlassLayout shapeBar() {
        GlassLayout g = new GlassLayout(this, ink, glass, Ui.dp(this, 28));
        g.setOrientation(LinearLayout.VERTICAL);
        g.setGravity(Gravity.CENTER_HORIZONTAL);
        dockPanel = new ScrollView(this);
        dockPanel.setVerticalScrollBarEnabled(false);
        dockPanel.setAlpha(0);
        dockPanel.setVisibility(View.GONE);
        g.addView(dockPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        for (int i = 0; i < SHAPE_KINDS.length; i++) {
            int kind = SHAPE_KINDS[i];
            shapeButtons[i] = icon(SHAPE_ICONS[i], SHAPE_NAMES[i], v -> {
                ink.shapeKind = kind;
                prefs.edit().putInt("shapeKind", kind).apply();
                refreshTools();
                if (dockOpen) toggleDock();
            });
            row.addView(shapeButtons[i]);
        }
        row.addView(icon(IconView.CHIP, "Circuitos", v -> setCircuitMode(true)));
        row.addView(sep(false));
        autoShapeButton = icon(IconView.WAND, "Convertir mis trazos en figuras", v -> {
            ink.autoShapes = !ink.autoShapes;
            prefs.edit().putBoolean("shapes", ink.autoShapes).apply();
            refreshTools();
            Ui.toast(this, ink.autoShapes ? "Tus trazos se convierten en figuras" : "Deja el lápiz quieto al final del trazo para convertirlo");
        });
        row.addView(autoShapeButton);
        dockMore = icon(IconView.MORE, "Más figuras", v -> toggleDock());
        row.addView(dockMore);
        shapeRow = row;
        g.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 56)));
        circuitRow = new LinearLayout(this);
        circuitRow.setGravity(Gravity.CENTER_VERTICAL);
        circuitRow.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        circuitRow.addView(icon(IconView.BACK_ROW, "Volver a las figuras", v -> setCircuitMode(false)));
        circuitRow.addView(sep(false));
        // Como el «B»: arriba la bandeja con los componentes del grupo elegido; abajo las pestañas.
        circuitGroup = Math.max(0, Math.min(CIRCUIT_GROUPS.length - 1, prefs.getInt("circuitGroup", 0)));
        for (int i = 0; i < CIRCUIT_KINDS.length; i++) if (CIRCUIT_KINDS[i] == ink.shapeKind && CIRCUIT_GROUP[i] >= 0) circuitGroup = CIRCUIT_GROUP[i];
        circuitParts = new LinearLayout(this);
        circuitParts.setGravity(Gravity.CENTER);
        for (int i = 0; i < CIRCUIT_KINDS.length; i++) {
            int kind = CIRCUIT_KINDS[i];
            circuitButtons[i] = new ComponentButton(this, kind, CIRCUIT_NAMES[i]);
            circuitButtons[i].setOnClickListener(v -> {
                // El cable sale en escuadra si así se eligió en los ajustes.
                int k = kind == ShapeTools.LINE && prefs.getBoolean("elbowWires", false) ? ShapeTools.ELBOW : kind;
                ink.shapeKind = k;
                prefs.edit().putInt("shapeKind", k).apply();
                if (ink.tool != InkView.SHAPE) setTool(InkView.SHAPE);
                refreshTools();
            });
            if (CIRCUIT_GROUP[i] < 0) {
                circuitRow.addView(circuitButtons[i]);
            } else {
                circuitButtons[i].setVisibility(CIRCUIT_GROUP[i] == circuitGroup ? View.VISIBLE : View.GONE);
                circuitParts.addView(circuitButtons[i]);
            }
        }
        // Personalizar: con la rueda, la barra sólo lleva lo básico; con la barra, las pestañas y la bandeja.
        boolean wheel = BarSettings.circuitWheel(this);
        java.util.Arrays.fill(circuitTabs, null);
        if (!wheel) circuitRow.addView(sep(false));
        for (int g2 = 0; g2 < CIRCUIT_GROUPS.length && !wheel; g2++) {
            int group = g2;
            TextView tab = new TextView(this);
            tab.setText(CIRCUIT_GROUPS[g2]);
            tab.setTextSize(12.5f);
            tab.setGravity(Gravity.CENTER);
            tab.setSingleLine(true);
            tab.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
            tab.setOnClickListener(v -> showCircuitGroup(group));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 30));
            lp.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
            circuitRow.addView(tab, lp);
            circuitTabs[g2] = tab;
        }
        circuitRow.addView(sep(false));
        circuitRow.addView(icon(IconView.SLIDERS, "Nombres y tamaño de los componentes", v -> circuitSettings()));
        // Simulador apagado por ahora: el código sigue (Circuit, CircuitView, toggleSimulation…),
        // sólo no hay botones para entrar. Para volver a ponerlo, descomentar esto.
        // circuitRow.addView(sep(false));
        // // El simulador: resolver, medir y ver los resultados (solo en pantalla, nunca se exporta).
        // simButton = icon(IconView.PLAY, "Simular el circuito de la página", v -> toggleSimulation());
        // circuitRow.addView(simButton);
        // meterButton = icon(IconView.SEARCH, "Medidor: toca un nodo, dos nodos o un componente", v -> {
        //     if (!ink.isSimulating()) toggleSimulation();
        //     setTool(ink.tool == InkView.METER ? InkView.SHAPE : InkView.METER);
        //     if (ink.tool == InkView.METER) hintOnce("meterHint", "Medidor: toca un nodo para su voltaje, otro para la diferencia, o un componente para V, I y P. Un interruptor se abre o cierra");
        // });
        // circuitRow.addView(meterButton);
        // resultsButton = icon(IconView.CHART, "Resultados: tabla y pasos de la solución", v -> showResults(0));
        // circuitRow.addView(resultsButton);
        styleCircuitTabs();
        // En una tablet pequeña no caben todos: el dock se desliza.
        circuitDock = new HorizontalScrollView(this);
        circuitDock.setHorizontalScrollBarEnabled(false);
        LinearLayout twoRows = new LinearLayout(this);
        twoRows.setOrientation(LinearLayout.VERTICAL);
        twoRows.setGravity(Gravity.CENTER_HORIZONTAL);
        if (!wheel) twoRows.addView(circuitParts, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44)));
        twoRows.addView(circuitRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 46)));
        circuitDock.addView(twoRows, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        circuitDock.setVisibility(View.GONE);
        g.addView(circuitDock, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        g.maxWidth = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24);
        return g;
    }

    /** Cambia de grupo de componentes con una transición suave. */
    private void showCircuitGroup(int group) {
        if (group == circuitGroup) return;
        android.transition.TransitionSet set = new android.transition.TransitionSet()
                .addTransition(new android.transition.Fade())
                .addTransition(new android.transition.ChangeBounds());
        set.setDuration(240);
        set.setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f));
        android.transition.TransitionManager.beginDelayedTransition((ViewGroup) shapeBar.getParent(), set);
        circuitGroup = group;
        prefs.edit().putInt("circuitGroup", group).apply();
        for (int i = 0; i < CIRCUIT_KINDS.length; i++) {
            if (CIRCUIT_GROUP[i] >= 0) circuitButtons[i].setVisibility(CIRCUIT_GROUP[i] == group ? View.VISIBLE : View.GONE);
        }
        styleCircuitTabs();
    }

    private void styleCircuitTabs() {
        for (int g2 = 0; g2 < circuitTabs.length; g2++) {
            if (circuitTabs[g2] == null) continue;
            boolean on = g2 == circuitGroup;
            int pill = paperDark ? 0xFFE5E7EB : Ui.ACCENT_DEEP;
            circuitTabs[g2].setBackground(on ? Ui.round(pill, Ui.dp(this, 16)) : null);
            circuitTabs[g2].setTextColor(on ? (paperDark ? 0xFF111827 : 0xFFFFFFFF) : fg);
            circuitTabs[g2].setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    /** Nombres automáticos (R1, C1…) y tamaño fijo de los componentes. */
    private void circuitSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, 0, pad, Ui.dp(this, 8));
        TextView names = dock.chip(ink.autoLabels ? "Nombres automáticos: sí (R1, R2, C1…)" : "Nombres automáticos: no", ink.autoLabels);
        names.setOnClickListener(v -> {
            ink.autoLabels = !ink.autoLabels;
            prefs.edit().putBoolean("autoLabels", ink.autoLabels).apply();
            names.setText(ink.autoLabels ? "Nombres automáticos: sí (R1, R2, C1…)" : "Nombres automáticos: no");
            dock.setChip(names, ink.autoLabels);
        });
        box.addView(names, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(dock.message("Toca un componente para cambiar su nombre o ponerle valor."));
        TextView title = dock.message("Tamaño al colocarlos");
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(title);
        float std = ShapeTools.STANDARD;
        String[] labels = {"Libre (lo que arrastres)", "Estándar de la hoja", "Fijo, a mi medida"};
        TextView[] chips = new TextView[3];
        EditText custom = dock.field(ink.componentLength > 0 && ink.componentLength != std ? String.valueOf(Math.round(ink.componentLength)) : "", "Largo en la hoja (la hoja mide 1000 de ancho; estándar 160)");
        custom.setInputType(InputType.TYPE_CLASS_NUMBER);
        int mode = ink.componentLength <= 0 ? 0 : ink.componentLength == std ? 1 : 2;
        custom.setVisibility(mode == 2 ? View.VISIBLE : View.GONE);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 3; i++) {
            int which = i;
            chips[i] = dock.chip(labels[i], i == mode);
            chips[i].setOnClickListener(v -> {
                for (int j = 0; j < 3; j++) dock.setChip(chips[j], j == which);
                custom.setVisibility(which == 2 ? View.VISIBLE : View.GONE);
                if (which == 0) ink.componentLength = 0;
                if (which == 1) ink.componentLength = std;
                if (which == 2) {
                    if (custom.getText().length() == 0) custom.setText(String.valueOf(Math.round(ink.componentLength > 0 ? ink.componentLength : std)));
                    dock.focus(custom);
                }
                prefs.edit().putFloat("componentLength", ink.componentLength).apply();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 6);
            row.addView(chips[i], lp);
        }
        box.addView(row);
        box.addView(custom);
        TextView drawTitle = dock.message("Dibujo");
        drawTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(drawTitle);
        boolean[] elbow = {prefs.getBoolean("elbowWires", false)};
        TextView elbowChip = dock.chip(elbow[0] ? "Cables en escuadra (L): sí" : "Cables en escuadra (L): no", elbow[0]);
        elbowChip.setOnClickListener(v -> {
            elbow[0] = !elbow[0];
            prefs.edit().putBoolean("elbowWires", elbow[0]).apply();
            elbowChip.setText(elbow[0] ? "Cables en escuadra (L): sí" : "Cables en escuadra (L): no");
            dock.setChip(elbowChip, elbow[0]);
            if (ink.shapeKind == ShapeTools.LINE || ink.shapeKind == ShapeTools.ELBOW) ink.shapeKind = elbow[0] ? ShapeTools.ELBOW : ShapeTools.LINE;
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(this, 6);
        box.addView(elbowChip, clp);
        TextView snapChip = dock.chip(ink.circuitSnap ? "Ajustar a la cuadrícula: sí" : "Ajustar a la cuadrícula: no", ink.circuitSnap);
        snapChip.setOnClickListener(v -> {
            ink.circuitSnap = !ink.circuitSnap;
            prefs.edit().putBoolean("circuitSnap", ink.circuitSnap).apply();
            snapChip.setText(ink.circuitSnap ? "Ajustar a la cuadrícula: sí" : "Ajustar a la cuadrícula: no");
            dock.setChip(snapChip, ink.circuitSnap);
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 6);
        box.addView(snapChip, slp);
        dock.show("Componentes", box, new OptionDock.Action("Listo", true, () -> {
            if (custom.getVisibility() == View.VISIBLE) {
                try {
                    float v = Float.parseFloat(custom.getText().toString().trim());
                    ink.componentLength = Math.max(40, Math.min(600, v));
                } catch (NumberFormatException e) {
                    ink.componentLength = std;
                }
                prefs.edit().putFloat("componentLength", ink.componentLength).apply();
            }
        }));
    }

    /** Un aviso que sólo hace falta la primera vez. */
    private void hintOnce(String key, String text) {
        if (prefs.getBoolean(key, false)) return;
        prefs.edit().putBoolean(key, true).apply();
        Ui.toast(this, text);
    }

    /** El complemento de circuitos: el dock pasa a tener componentes. */
    private void setCircuitMode(boolean on) {
        closeDockNow();
        dockCollapsedWidth = 0;
        android.transition.ChangeBounds grow = new android.transition.ChangeBounds();
        grow.setDuration(280);
        grow.setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f));
        android.transition.TransitionManager.beginDelayedTransition((ViewGroup) shapeBar.getParent(), grow);
        shapeRow.setVisibility(on ? View.GONE : View.VISIBLE);
        circuitDock.setVisibility(on ? View.VISIBLE : View.GONE);
        ink.circuitMode = on;
        if (!on && ink.isSimulating()) ink.setSimulating(false, false);
        if (!on && ink.tool == InkView.METER) ink.tool = InkView.SHAPE;
        ink.shapeKind = on ? ShapeTools.CIRCUIT_FREE : ShapeTools.RECT;
        prefs.edit().putInt("shapeKind", ink.shapeKind).apply();
        if (on) hintOnce("circuitHint", "Dibuja: zigzag, resistencia · círculo, fuente · espiral, bobina · triángulo, operacional · línea, cable. Toca un componente para su valor");
        refreshTools();
    }

    /** Abre o cierra el dock, con el mismo gesto de ida y de vuelta. */
    private void toggleDock() {
        if (dockAnimator != null) dockAnimator.cancel();
        dockOpen = !dockOpen;
        dockMore.setActive(dockOpen);
        int gap = Ui.dp(this, 24);
        ViewGroup root = (ViewGroup) shapeBar.getParent();
        if (dockCollapsedWidth == 0) dockCollapsedWidth = shapeBar.getWidth();
        int openWidth = Math.max(dockCollapsedWidth, Math.min(root.getWidth() - 2 * gap, Ui.dp(this, 860)));
        if (dockOpen && dockPanel.getChildCount() == 0) dockPanel.addView(dockGallery(openWidth));
        int openHeight = Math.min(root.getHeight() * 11 / 20, Ui.dp(this, 460));
        ViewGroup.LayoutParams glass = shapeBar.getLayoutParams();
        LinearLayout.LayoutParams panel = (LinearLayout.LayoutParams) dockPanel.getLayoutParams();
        float from = dockProgress, to = dockOpen ? 1 : 0;
        dockPanel.setVisibility(View.VISIBLE);
        dockAnimator = android.animation.ValueAnimator.ofFloat(from, to);
        dockAnimator.setDuration(dockOpen ? 380 : 280);
        dockAnimator.setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f));
        dockAnimator.addUpdateListener(a -> {
            dockProgress = (float) a.getAnimatedValue();
            glass.width = Math.round(dockCollapsedWidth + (openWidth - dockCollapsedWidth) * dockProgress);
            panel.height = Math.round(openHeight * dockProgress);
            // El contenido llega un poco después que el cristal.
            float content = Math.max(0, (dockProgress - 0.35f) / 0.65f);
            dockPanel.setAlpha(content);
            dockPanel.setTranslationY((1 - content) * Ui.dp(this, 18));
            shapeBar.requestLayout();
        });
        dockAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator a) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                if (cancelled || dockOpen) return;
                dockPanel.setVisibility(View.GONE);
                glass.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                shapeBar.requestLayout();
            }
        });
        dockAnimator.start();
    }

    /** Cierra el dock de golpe: se va con la herramienta. */
    private void closeDockNow() {
        if (!dockOpen && dockProgress == 0) return;
        if (dockAnimator != null) dockAnimator.cancel();
        dockOpen = false;
        dockProgress = 0;
        dockMore.setActive(false);
        dockPanel.setVisibility(View.GONE);
        dockPanel.setAlpha(0);
        dockPanel.getLayoutParams().height = 0;
        shapeBar.getLayoutParams().width = ViewGroup.LayoutParams.WRAP_CONTENT;
        shapeBar.requestLayout();
    }

    /** La galería entera, por grupos. */
    private View dockGallery(int width) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, Ui.dp(this, 16), pad, Ui.dp(this, 6));
        int cell = Ui.dp(this, 72), space = Ui.dp(this, 4);
        int cols = Math.max(4, (width - 2 * pad) / (cell + 2 * space));
        for (int g = 0; g < ShapeLibrary.GROUPS.length; g++) {
            TextView head = Ui.text(this, ShapeLibrary.GROUPS[g], 13, fgMuted, true);
            head.setPadding(Ui.dp(this, 4), g == 0 ? 0 : Ui.dp(this, 14), 0, Ui.dp(this, 4));
            box.addView(head);
            GridLayout grid = new GridLayout(this);
            grid.setColumnCount(cols);
            for (ShapeLibrary.Shape s : ShapeLibrary.group(g)) {
                LinearLayout item = new LinearLayout(this);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                item.setBackground(Ui.round(fg & 0xFFFFFF | 0x14000000, Ui.dp(this, 14)));
                item.addView(new ShapePreview(this, s), new LinearLayout.LayoutParams(cell, cell));
                TextView name = Ui.text(this, s.name, 10, fgMuted, false);
                name.setGravity(Gravity.CENTER);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setMaxWidth(cell);
                item.addView(name);
                item.setPadding(0, 0, 0, Ui.dp(this, 5));
                item.setContentDescription(s.name);
                item.setOnClickListener(v -> {
                    if (ink.tool != InkView.LASSO) setTool(InkView.LASSO);
                    ink.insertShape(s);
                });
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                lp.setMargins(space, space, space, space);
                grid.addView(item, lp);
            }
            box.addView(grid);
        }
        return box;
    }

    private void setTool(int t) {
        if (t == InkView.NOTE && ink.tool != InkView.NOTE) {
            ink.roomForNotes(true);
            hintOnce("noteHint", "Toca para poner una nota, dentro o fuera de la hoja. Su punto oscuro saca una flecha");
        } else if (t != InkView.NOTE && ink.tool == InkView.NOTE) {
            ink.roomForNotes(false);
        }
        if (t == InkView.LINK) hintOnce("neuronHint", "Rodea algo para marcarlo con palabras clave. De una marca a otra, trázalas para enlazarlas. Tócala para editarla");
        ink.tool = t;
        ink.invalidate();
        if (t != InkView.SHAPE) closeDockNow();
        if (t != InkView.LASSO) ink.clearSelection();
        refreshTools();
    }

    private void refreshTools() {
        refreshToolsInner();
        applyPaletteState();
    }

    /** Dónde y cómo se ven los colores: al lado, dentro de la barra, flotando o plegados. */
    private void applyPaletteState() {
        if (palette == null) return;
        boolean hl = ink.tool == InkView.HIGHLIGHTER;
        boolean coloring = ink.tool == InkView.PEN || ink.tool == InkView.SHAPE || hl || ink.tool == InkView.TEXT || ink.hasSelection();
        if (colorsInBar()) {
            palette.setVisibility(View.GONE);
            if (inlinePalette != null) inlinePalette.setVisibility(coloring ? View.VISIBLE : View.GONE);
            return;
        }
        paletteSep.setVisibility(widths.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
        if (colorsTab != null) {
            colorsTab.setVisibility(coloring ? View.VISIBLE : View.GONE);
            int c = hl ? ink.highlighterColor : ink.penColor;
            GradientDrawable d = Ui.round(paperDark ? PageRenderer.onDark(c) : c, Ui.dp(this, 8));
            d.setStroke(Ui.dp(this, 2), 0xFFFFFFFF);
            colorsDot.setBackground(d);
        }
        if (!coloring) {
            palette.setVisibility(View.GONE);
            return;
        }
        boolean shown = !fold || paletteOpen || (palAnim != null && palAnim.isRunning());
        palette.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
    }

    private void refreshToolsInner() {
        pen.setActive(ink.tool == InkView.PEN);
        highlighter.setActive(ink.tool == InkView.HIGHLIGHTER);
        eraser.setActive(ink.tool == InkView.ERASER);
        lasso.setActive(ink.tool == InkView.LASSO);
        text.setActive(ink.tool == InkView.TEXT);
        tape.setActive(ink.tool == InkView.TAPE);
        laser.setActive(ink.tool == InkView.LASER);
        shapes.setActive(ink.tool == InkView.SHAPE);
        note.setActive(ink.tool == InkView.NOTE);
        neuron.setActive(ink.tool == InkView.LINK);
        for (int i = 0; i < CIRCUIT_KINDS.length; i++) {
            int k = CIRCUIT_KINDS[i];
            circuitButtons[i].setActive(ink.tool == InkView.SHAPE && (ink.shapeKind == k || (k == ShapeTools.LINE && ink.shapeKind == ShapeTools.ELBOW)));
        }
        if (simButton != null) {
            simButton.setActive(ink.isSimulating());
            meterButton.setActive(ink.tool == InkView.METER);
            resultsButton.setVisibility(ink.isSimulating() ? View.VISIBLE : View.GONE);
        }
        // Con el medidor, el dock de circuitos sigue a la vista.
        shapeBar.setVisibility(ink.tool == InkView.SHAPE || ink.tool == InkView.METER ? View.VISIBLE : View.GONE);
        shapes.setActive(ink.tool == InkView.SHAPE || ink.tool == InkView.METER);
        for (int i = 0; i < SHAPE_KINDS.length; i++) shapeButtons[i].setActive(ink.shapeKind == SHAPE_KINDS[i]);
        autoShapeButton.setActive(ink.autoShapes);
        finger.setActive(ink.fingerDraws);
        colors.removeAllViews();
        widths.removeAllViews();
        boolean hl = ink.tool == InkView.HIGHLIGHTER;
        boolean coloring = ink.tool == InkView.PEN || ink.tool == InkView.SHAPE || hl || ink.tool == InkView.TEXT || ink.hasSelection();
        palette.setVisibility(coloring && !wordMode ? View.VISIBLE : View.GONE);
        if (!coloring) return;
        int currentColor = hl ? ink.highlighterColor : ink.penColor;
        ArrayList<Integer> list = new ArrayList<>();
        for (int c : hl ? HL_COLORS : PEN_COLORS) list.add(c);
        if (!hl) list.add(customColor);
        for (int c : list) {
            View sw = new View(this);
            int size = Ui.dp(this, 26);
            GradientDrawable d = Ui.round(paperDark ? PageRenderer.onDark(c) : c, size / 2f);
            boolean on = c == currentColor && !ink.hasSelection();
            d.setStroke(Ui.dp(this, on ? 3 : 1), on ? (paperDark ? 0xFF60A5FA : 0xFFFFFFFF) : fg & 0xFFFFFF | 0x33000000);
            sw.setBackground(d);
            if (on) sw.setElevation(Ui.dp(this, 3));
            cell(colors, sw, size, "Color " + Ink.hex(c), v -> pickColor(c, hl));
        }
        // «+»: color a medida.
        TextView plus = Ui.text(this, "+", 20, fg, true);
        plus.setGravity(Gravity.CENTER);
        FrameLayout f = new FrameLayout(this);
        f.addView(plus, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        f.setContentDescription("Color a medida");
        f.setOnClickListener(v -> customColorDialog(hl));
        colors.addView(f, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        if (ink.hasSelection() || ink.tool == InkView.TEXT) {
            widths.setVisibility(View.GONE);
            return;
        }
        widths.setVisibility(View.VISIBLE);
        float[] sizes = hl ? HL_WIDTHS : PEN_WIDTHS;
        float currentWidth = hl ? ink.highlighterWidth : ink.penWidth;
        for (int i = 0; i < sizes.length; i++) {
            final float w = sizes[i];
            View sw = new View(this);
            int size = Ui.dp(this, 6 + 6 * i);
            sw.setBackground(Ui.round(w == currentWidth ? fg : fg & 0xFFFFFF | 0x66000000, size / 2f));
            cell(widths, sw, size, new String[] {"Fino", "Medio", "Grueso"}[i], v -> {
                if (hl) ink.highlighterWidth = w;
                else ink.penWidth = w;
                prefs.edit().putFloat(hl ? "hlWidth" : "penWidth", w).apply();
                if (fold && paletteOpen && !colorsInBar()) animatePalette(false, true);
                refreshTools();
            });
        }
    }

    private void pickColor(int c, boolean hl) {
        if (fold && paletteOpen && !colorsInBar()) animatePalette(false, true);
        if (ink.hasSelection()) {
            ink.recolorSelection(c);
            refreshTools();
            return;
        }
        if (hl) ink.highlighterColor = c;
        else ink.penColor = c;
        prefs.edit().putInt(hl ? "hlColor" : "penColor", c).apply();
        refreshTools();
    }

    /** Una muestra centrada en una casilla tocable de 44 dp. */
    private void cell(LinearLayout parent, View swatch, int size, String label, View.OnClickListener click) {
        FrameLayout f = new FrameLayout(this);
        f.addView(swatch, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        f.setContentDescription(label);
        f.setOnClickListener(click);
        parent.addView(f, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
    }

    // ---- Opciones de herramientas ----

    private void chooseKind() {
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        for (int i = 0; i < PEN_KINDS.length; i++) {
            String kind = PEN_KINDS[i];
            tiles.add(new OptionDock.Tile(new PenSample(this, kind, ink.penColor), PEN_NAMES[i], kind.equals(ink.penKind), () -> {
                ink.penKind = kind;
                prefs.edit().putString("penKind", kind).apply();
            }));
        }
        // Los lápices del usuario: trazo, color y grosor guardados con un nombre.
        org.json.JSONArray mine = myPens();
        for (int i = 0; i < mine.length(); i++) {
            org.json.JSONObject o = mine.optJSONObject(i);
            if (o == null) continue;
            int at = i;
            String kind = o.optString("kind", Ink.PEN);
            int color = o.optInt("color", ink.penColor);
            float width = (float) o.optDouble("width", ink.penWidth);
            boolean on = kind.equals(ink.penKind) && color == ink.penColor && width == ink.penWidth;
            tiles.add(new OptionDock.Tile(new PenSample(this, kind, color, width), "★ " + o.optString("name", "Mi lápiz"), on, () -> {
                ink.penKind = kind;
                ink.penColor = color;
                ink.penWidth = width;
                if (ink.tool != InkView.PEN) setTool(InkView.PEN);
                prefs.edit().putString("penKind", kind).putInt("penColor", color).putFloat("penWidth", width).apply();
                refreshTools();
            }));
        }
        tiles.add(new OptionDock.Tile(glyph(IconView.PLUS), "Crear lápiz", false, () -> penEditor(-1)).stays());
        if (mine.length() > 0) tiles.add(new OptionDock.Tile(glyph(IconView.SLIDERS), "Editar mis lápices", false, this::editPens).stays());
        tiles.add(new OptionDock.Tile(dock.letter("✎"), "Presión: " + PRESSURE_NAMES[ink.pressureMode], false, this::choosePressure).stays());
        dock.tiles("Tipo de lápiz", tiles);
    }

    private static final String[] PRESSURE_NAMES = {"sin presión", "suave", "normal", "fuerte"};

    /** Cuánto se nota lo que se aprieta el lápiz: de parejo a muy marcado. */
    private void choosePressure() {
        String[] what = {"El trazo sale parejo, apriete lo que apriete", "Como antes: la presión se nota poco",
                "Escribiendo normal ya se nota el grosor", "Muy marcado: rozar es fino, apretar es grueso"};
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        for (int m = 0; m < PRESSURE_NAMES.length; m++) {
            int mode = m;
            String name = PRESSURE_NAMES[m].substring(0, 1).toUpperCase(java.util.Locale.ROOT) + PRESSURE_NAMES[m].substring(1);
            tiles.add(new OptionDock.Tile(new PressureSample(this, mode), name, mode == ink.pressureMode, () -> {
                ink.pressureMode = mode;
                prefs.edit().putInt("pressureMode", mode).apply();
                Ui.toast(this, what[mode]);
            }));
        }
        dock.tiles("Presión del lápiz", tiles);
    }

    /** Un trazo de muestra que va de rozar a apretar, con la curva de ese modo. */
    private static final class PressureSample extends View {
        private final int mode;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        PressureSample(android.content.Context c, int mode) {
            super(c);
            this.mode = mode;
            paint.setColor(fg);
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), x0 = w * 0.12f, x1 = w * 0.88f, n = 24, max = h * 0.16f;
            for (int i = 0; i < n; i++) {
                float t0 = i / n, t1 = (i + 1) / n;
                float p = InkView.pressureCurve(0.05f + 0.6f * (t0 + t1) / 2, mode);
                paint.setStrokeWidth(Ink.pressureWidth(max, p));
                float ya = h / 2 + (float) Math.sin(t0 * Math.PI * 2) * h * 0.18f, yb = h / 2 + (float) Math.sin(t1 * Math.PI * 2) * h * 0.18f;
                c.drawLine(x0 + (x1 - x0) * t0, ya, x0 + (x1 - x0) * t1, yb, paint);
            }
        }
    }

    private org.json.JSONArray myPens() {
        try {
            return new org.json.JSONArray(prefs.getString("myPens", "[]"));
        } catch (org.json.JSONException e) {
            return new org.json.JSONArray();
        }
    }

    private void editPens() {
        org.json.JSONArray mine = myPens();
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        for (int i = 0; i < mine.length(); i++) {
            org.json.JSONObject o = mine.optJSONObject(i);
            int at = i;
            tiles.add(new OptionDock.Tile(new PenSample(this, o.optString("kind"), o.optInt("color"), (float) o.optDouble("width", 3.5)), o.optString("name"), false, () -> penEditor(at)).stays());
        }
        dock.tiles("Toca uno para cambiarlo", tiles);
    }

    /** Crear (at = -1) o cambiar un lápiz propio: base, grosor, color, opacidad y nombre, con muestra en vivo. */
    private void penEditor(int at) {
        org.json.JSONArray mine = myPens();
        org.json.JSONObject start = at >= 0 ? mine.optJSONObject(at) : null;
        String[] kind = {start != null ? start.optString("kind", Ink.PEN) : ink.penKind};
        int[] color = {start != null ? start.optInt("color") : ink.penColor};
        float[] width = {start != null ? (float) start.optDouble("width", 3.5) : ink.penWidth};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 8));
        android.widget.EditText name = dock.field(start != null ? start.optString("name") : "", "Nombre: Repaso azul, Firma, Títulos…");
        box.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout sampleBox = new FrameLayout(this);
        box.addView(sampleBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 110)));
        Runnable[] redraw = new Runnable[1];
        redraw[0] = () -> {
            sampleBox.removeAllViews();
            PenSample sample = new PenSample(this, kind[0], color[0], width[0]);
            sampleBox.addView(sample, new FrameLayout.LayoutParams(Ui.dp(this, 110), Ui.dp(this, 110), Gravity.CENTER));
        };
        redraw[0].run();
        LinearLayout kinds = new LinearLayout(this);
        android.widget.HorizontalScrollView ks = new android.widget.HorizontalScrollView(this);
        ks.setHorizontalScrollBarEnabled(false);
        ks.addView(kinds);
        ArrayList<TextView> chips = new ArrayList<>();
        for (int i = 0; i < PEN_KINDS.length; i++) {
            String k = PEN_KINDS[i];
            TextView c = dock.chip(PEN_NAMES[i], false);
            dock.setChip(c, k.equals(kind[0]));
            c.setOnClickListener(v -> {
                kind[0] = k;
                for (int j = 0; j < chips.size(); j++) dock.setChip(chips.get(j), PEN_KINDS[j].equals(k));
                redraw[0].run();
            });
            chips.add(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 42));
            lp.rightMargin = Ui.dp(this, 6);
            kinds.addView(c, lp);
        }
        box.addView(ks);
        TextView wl = dock.message("Grosor");
        box.addView(wl);
        SeekBar wb = new SeekBar(this);
        wb.setMax(200);
        wb.setProgress(Math.round((width[0] - 0.5f) * 10));
        box.addView(wb);
        TextView ol = dock.message("Opacidad");
        box.addView(ol);
        SeekBar ob = new SeekBar(this);
        ob.setMax(100);
        ob.setProgress(Math.round((color[0] >>> 24) * 100 / 255f));
        box.addView(ob);
        LinearLayout swatches = new LinearLayout(this);
        int[] palette = {0xFF111827, 0xFF2563EB, 0xFFDC2626, 0xFF16A34A, 0xFF7C3AED, 0xFFEA580C, 0xFF0EA5E9, 0xFFDB2777, 0xFFCA8A04, 0xFF6B7280, customColor};
        for (int c : palette) {
            View sw = new View(this);
            sw.setBackground(Ui.round(c, Ui.dp(this, 15)));
            sw.setOnClickListener(v -> {
                color[0] = (color[0] & 0xFF000000) | (c & 0xFFFFFF);
                redraw[0].run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30));
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 4));
            swatches.addView(sw, lp);
        }
        android.widget.HorizontalScrollView ss = new android.widget.HorizontalScrollView(this);
        ss.setHorizontalScrollBarEnabled(false);
        ss.addView(swatches);
        box.addView(ss);
        SeekBar.OnSeekBarChangeListener live = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (s == wb) width[0] = 0.5f + v / 10f;
                else color[0] = (Math.max(25, Math.round(v * 2.55f)) << 24) | (color[0] & 0xFFFFFF);
                redraw[0].run();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        };
        wb.setOnSeekBarChangeListener(live);
        ob.setOnSeekBarChangeListener(live);
        ArrayList<OptionDock.Action> actions = new ArrayList<>();
        if (at >= 0) actions.add(new OptionDock.Action("Borrar", false, () -> {
            mine.remove(at);
            prefs.edit().putString("myPens", mine.toString()).apply();
        }));
        else actions.add(new OptionDock.Action("Cancelar", false, null));
        actions.add(new OptionDock.Action("Guardar y usar", true, () -> {
            try {
                String n = name.getText().toString().trim();
                org.json.JSONObject o = new org.json.JSONObject().put("name", n.isEmpty() ? "Mi lápiz " + (mine.length() + 1) : n)
                        .put("kind", kind[0]).put("color", color[0]).put("width", width[0]);
                if (at >= 0) mine.put(at, o);
                else mine.put(o);
                prefs.edit().putString("myPens", mine.toString()).putString("penKind", kind[0]).putInt("penColor", color[0]).putFloat("penWidth", width[0]).apply();
                ink.penKind = kind[0];
                ink.penColor = color[0];
                ink.penWidth = width[0];
                if (ink.tool != InkView.PEN) setTool(InkView.PEN);
                refreshTools();
                Ui.toast(this, "Lápiz guardado: lo tienes en «Tipo de lápiz»");
            } catch (org.json.JSONException ignored) {
            }
        }));
        dock.show(at >= 0 ? "Cambiar mi lápiz" : "Crear mi lápiz", box, actions.toArray(new OptionDock.Action[0]));
    }

    private View glyph(int icon) {
        return dock.glyph(icon);
    }

    /** Muestra de cada lápiz: su trazo de verdad. */
    private static final class PenSample extends View {
        private final Ink.Stroke stroke;
        private final PageRenderer renderer;

        PenSample(android.content.Context c, String kind, int color) {
            this(c, kind, color, 5);
        }

        PenSample(android.content.Context c, String kind, int color, float width) {
            super(c);
            renderer = new PageRenderer(c);
            renderer.setDark(paperDark);
            stroke = new Ink.Stroke("muestra", kind, color, width * 1.4f);
            for (int i = 0; i <= 40; i++) {
                float t = i / 40f;
                stroke.add(8 + 84 * t, 50 - 30 * (float) Math.sin(t * Math.PI * 2), 0.25f + 0.75f * (float) Math.sin(t * Math.PI));
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float k = getWidth() / 100f;
            c.save();
            c.scale(k, k);
            renderer.drawStroke(c, stroke, false);
            c.restore();
        }
    }

    /** Muestra de una plantilla: la hoja en pequeño. */
    static final class TemplateSample extends View {
        private final String background;
        private final PageRenderer renderer;
        private final android.graphics.Paint paper = new android.graphics.Paint();

        TemplateSample(android.content.Context c, String background) {
            super(c);
            this.background = background;
            renderer = new PageRenderer(c);
            renderer.setDark(paperDark);
            paper.setColor(paperDark ? PageRenderer.DARK_SHEET : 0xFFFFFFFF);
            setElevation(Ui.dp(c, 1));
        }

        @Override
        protected void onDraw(Canvas c) {
            // Las plantillas horizontales se enseñan acostadas.
            boolean wide = Ink.landscapeTemplate(background);
            float sw = wide ? Ink.H : Ink.W, sh = wide ? Ink.W : Ink.H;
            float k = Math.min(getWidth() / sw, getHeight() / sh), w = sw * k, h = sh * k;
            c.save();
            c.translate((getWidth() - w) / 2, (getHeight() - h) / 2);
            c.clipRect(0, 0, w, h);
            c.drawRect(0, 0, w, h, paper);
            c.scale(k, k);
            renderer.setSheet(wide);
            renderer.drawBackground(c, background, k * 0.6f);
            c.restore();
        }
    }

    /** Muestra de una tabla de filas × columnas. */
    private static final class GridSample extends View {
        private final int rows, cols;
        private final android.graphics.Paint line = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        GridSample(android.content.Context c, int rows, int cols) {
            super(c);
            this.rows = rows;
            this.cols = cols;
            line.setStyle(android.graphics.Paint.Style.STROKE);
            line.setColor(fg);
            line.setStrokeWidth(Ui.dp(c, 1));
        }

        @Override
        protected void onDraw(Canvas c) {
            float pad = getWidth() * 0.12f, w = getWidth() - 2 * pad, h = getHeight() - 2 * pad;
            for (int r = 0; r <= rows; r++) c.drawLine(pad, pad + h * r / rows, pad + w, pad + h * r / rows, line);
            for (int k = 0; k <= cols; k++) c.drawLine(pad + w * k / cols, pad, pad + w * k / cols, pad + h, line);
        }
    }

    private IconView ruler;

    private void guideMenu() {
        String[] names = {"Regla", "Escuadra 45°", "Escuadra 30° y 60°", "Transportador", "Compás"};
        int[] kinds = {Guides.RULER, Guides.SQUARE45, Guides.SQUARE60, Guides.PROTRACTOR, Guides.COMPASS};
        int[] icons = {IconView.RULER, IconView.S_TRIANGLE, IconView.S_TRIANGLE, IconView.S_ELLIPSE, IconView.S_CROSS};
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            int k = kinds[i];
            tiles.add(new OptionDock.Tile(glyph(icons[i]), names[i], ink.guides.kind == k, () -> {
                ink.guides.set(k, ink.getWidth(), ink.getHeight());
                if (ruler != null) ruler.setActive(true);
                if (ink.tool != InkView.PEN && ink.tool != InkView.HIGHLIGHTER) setTool(InkView.PEN);
                ink.invalidate();
                hintOnce("guideHint", k == Guides.COMPASS
                        ? "Arrastra la aguja con el dedo. Con el lápiz, la distancia a la aguja es el radio: el trazo sigue el círculo"
                        : "Un dedo la mueve, dos la giran. Empieza a escribir cerca de un borde y la línea sale recta");
            }));
        }
        if (ink.guides.active()) tiles.add(new OptionDock.Tile(glyph(IconView.TRASH), "Quitar", false, () -> {
            ink.guides.set(Guides.NONE, 0, 0);
            if (ruler != null) ruler.setActive(false);
            ink.invalidate();
        }));
        dock.tiles("Guías para dibujar", tiles);
    }

    private void chooseEraser() {
        String[] modes = {"Trazos enteros", "Sólo lo que toca", "Sólo el resaltador", "Lo que rodees"};
        int[] icons = {IconView.ERASER, IconView.ERASER, IconView.HIGHLIGHTER, IconView.LASSO};
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        for (int i = 0; i < modes.length; i++) {
            int mode = i;
            tiles.add(new OptionDock.Tile(glyph(icons[i]), modes[i], ink.eraseMode == i, () -> {
                ink.eraseMode = mode;
                prefs.edit().putInt("eraseMode", mode).apply();
            }));
        }
        tiles.add(new OptionDock.Tile(glyph(IconView.TRASH), "Vaciar esta página", false, () ->
                dock.confirm("¿Vaciar la página " + (index + 1) + "?", "Se puede deshacer.", "Vaciar", () -> ink.clearVisiblePage())).stays());
        dock.tiles("Goma", tiles);
    }

    // ---- Figuras ----

    /** Una figura de la galería dibujada en pequeño. */
    private static final class ShapePreview extends View {
        private final ShapeLibrary.Shape shape;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        ShapePreview(android.content.Context c, ShapeLibrary.Shape s) {
            super(c);
            shape = s;
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float pad = getWidth() * 0.16f, box = getWidth() - 2 * pad;
            float w = shape.aspect >= 1 ? box : box * shape.aspect, h = w / shape.aspect;
            float x0 = (getWidth() - w) / 2, y0 = (getHeight() - h) / 2;
            for (int pass = 0; pass < 2; pass++) {
                paint.setColor(pass == 0 ? fg & 0xFFFFFF | 0x66000000 : fg);
                paint.setStrokeWidth(pass == 0 ? 1.5f : 3);
                for (float[] l : pass == 0 ? shape.faint : shape.lines) {
                    android.graphics.Path p = new android.graphics.Path();
                    for (int i = 0; i + 1 < l.length; i += 2) {
                        if (i == 0) p.moveTo(x0 + l[i] * w, y0 + l[i + 1] * h);
                        else p.lineTo(x0 + l[i] * w, y0 + l[i + 1] * h);
                    }
                    c.drawPath(p, paint);
                }
            }
        }
    }

    // ---- Botones del S Pen ----

    @Override
    public void onPenButton(boolean twice) {
        int action = prefs.getInt(twice ? "penDouble" : "penClick", twice ? 1 : 0);
        switch (action) {
            case 0:
                setTool(ink.tool == InkView.ERASER ? InkView.PEN : InkView.ERASER);
                Ui.toast(this, ink.tool == InkView.ERASER ? "Goma" : "Pluma");
                break;
            case 1:
                ink.undo();
                break;
            case 2:
                setTool(InkView.LASSO);
                break;
            case 3:
                setTool(ink.tool == InkView.LASER ? InkView.PEN : InkView.LASER);
                break;
            case 4:
                setTool(ink.tool == InkView.HIGHLIGHTER ? InkView.PEN : InkView.HIGHLIGHTER);
                break;
            case 6:
                ink.redo();
                break;
            case 7:
                ink.scrollToPage(index + 1, true);
                break;
            case 8:
                ink.scrollToPage(index - 1, true);
                break;
            case 9:
                addPage();
                break;
            case 10:
                setTool(InkView.SHAPE);
                break;
            case 11:
                setTool(InkView.TEXT);
                break;
            case 12:
                setTool(InkView.NOTE);
                break;
            case 13:
                present();
                break;
            case 14:
                finger.performClick();
                break;
            case 15: {
                int at = 0;
                for (int i = 0; i < PEN_COLORS.length; i++) if (PEN_COLORS[i] == ink.penColor) at = i;
                pickColor(PEN_COLORS[(at + 1) % PEN_COLORS.length], false);
                break;
            }
            case 16: {
                int at = 0;
                for (int i = 0; i < PEN_WIDTHS.length; i++) if (PEN_WIDTHS[i] == ink.penWidth) at = i;
                ink.penWidth = PEN_WIDTHS[(at + 1) % PEN_WIDTHS.length];
                prefs.edit().putFloat("penWidth", ink.penWidth).apply();
                refreshTools();
                Ui.toast(this, new String[] {"Fino", "Medio", "Grueso"}[(at + 1) % PEN_WIDTHS.length]);
                break;
            }
            case 17:
                togglePaper();
                break;
            case 18:
                setTool(InkView.LINK);
                break;
            default:
        }
    }

    private void penButtons() {
        String[] hold = {"Borrar", "Lazo (seleccionar)", "Resaltador", "Nada"};
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        tiles.add(new OptionDock.Tile(glyph(IconView.PEN), "Mantener: " + hold[ink.buttonHold], false, () -> {
            ArrayList<OptionDock.Tile> options = new ArrayList<>();
            for (int k = 0; k < hold.length; k++) {
                int choice = k;
                options.add(new OptionDock.Tile(glyph(IconView.PEN), hold[k], ink.buttonHold == k, () -> {
                    ink.buttonHold = choice;
                    prefs.edit().putInt("buttonHold", choice).apply();
                    penButtons();
                }).stays());
            }
            dock.tiles("Mantener el botón mientras escribes", options);
        }).stays());
        tiles.add(buttonTile("penClick", 0, "Un clic", " con el lápiz en el aire", PEN_ACTIONS, PEN_ICONS));
        tiles.add(buttonTile("penDouble", 1, "Doble clic", " con el lápiz en el aire", PEN_ACTIONS, PEN_ICONS));
        tiles.add(buttonTile("slideClick", 0, "Al presentar, clic", "", SLIDE_ACTIONS, SLIDE_ICONS));
        tiles.add(buttonTile("slideDouble", 1, "Al presentar, doble", "", SLIDE_ACTIONS, SLIDE_ICONS));
        tiles.add(new OptionDock.Tile(glyph(IconView.PLAY), "Presentar a distancia", false, this::remoteHelp).stays());
        dock.tiles("Botones del lápiz", tiles);
    }

    private OptionDock.Tile buttonTile(String key, int fallback, String head, String tail, String[] names, int[] icons) {
        int now = Math.min(prefs.getInt(key, fallback), names.length - 1);
        return new OptionDock.Tile(glyph(icons[now]), head + ": " + names[now], false, () -> {
            ArrayList<OptionDock.Tile> options = new ArrayList<>();
            for (int k = 0; k < names.length; k++) {
                int choice = k;
                options.add(new OptionDock.Tile(glyph(icons[k]), names[k], now == k, () -> {
                    prefs.edit().putInt(key, choice).apply();
                    penButtons();
                }).stays());
            }
            dock.tiles(head + tail, options);
        }).stays();
    }

    /** Lejos de la pantalla el botón va por Bluetooth, y Samsung lo deja apagado para cada app nueva. */
    private void remoteHelp() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, 0, pad, Ui.dp(this, 8));
        box.addView(Ui.text(this, "Cerca de la pantalla ya funciona. Para usar el botón de lejos, activa una vez «Sync Tablet» dentro de Acciones aéreas, en los ajustes del S Pen. "
                + "Después, al presentar, cada clic hace lo que elegiste aquí y mover el lápiz a un lado también cambia de diapositiva.", 15, fg, false));
        dock.show("Presentar a distancia", box, new OptionDock.Action("Cerrar", false, null), new OptionDock.Action("Abrir ajustes del S Pen", true, () -> {
            // Acciones aéreas pide un permiso de sistema; esta es la pantalla anterior.
            try {
                startActivity(new Intent("com.samsung.android.service.aircommand.action.SPEN_SETTINGS"));
            } catch (android.content.ActivityNotFoundException | SecurityException e) {
                Ui.toast(this, "Búscalas en Ajustes: Funciones avanzadas, S Pen, Acciones aéreas");
            }
        }));
    }

    private void chooseTemplate() {
        Ink.Page p = ink.visiblePage();
        if (p == null) return;
        pickBackground(this, dock, "Plantilla de la página " + (index + 1), p.background, ink::setBackground);
    }

    /** Selector de color a medida: anillo de tonos y triángulo, como en Krita. */
    private void customColorDialog(boolean hl) {
        int start = hl ? ink.highlighterColor | 0xFF000000 : ink.penColor;
        ColorWheel.show(this, dock, "Color a medida", start, fg, fgMuted, c -> {
            if (hl) {
                // El resaltador guarda su transparencia.
                pickColor(c & 0xFFFFFF | (ink.highlighterColor & 0xFF000000), true);
            } else {
                customColor = c;
                prefs.edit().putInt("customColor", customColor).apply();
                pickColor(customColor, false);
            }
            refreshTools();
        });
    }

    // ---- Texto ----

    /** Botón del dock con el símbolo del componente. */
    private static final class ComponentButton extends View {
        private final float[] xy;
        private final boolean free;
        private final android.graphics.Paint line = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint disc = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private boolean active;

        private final int kind;
        private float downX, downY;
        private boolean dragging;

        /** Arrastrar hacia la hoja (o mantener pulsado) lo lleva a donde se suelte. */
        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            if (ShapeTools.isComponentKind(kind)) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downX = e.getX();
                        downY = e.getY();
                        dragging = false;
                        break;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        float dx = e.getX() - downX, dy = e.getY() - downY, slop = 12 * getResources().getDisplayMetrics().density;
                        if (!dragging && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx)) {
                            startDrag();
                            return true;
                        }
                        break;
                    }
                    default:
                }
            }
            return super.onTouchEvent(e);
        }

        private void startDrag() {
            dragging = true;
            setPressed(false);
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            startDragAndDrop(android.content.ClipData.newPlainText("circuito", String.valueOf(kind)), new BigShadow(this), Integer.valueOf(kind), 0);
        }

        /** La sombra que se arrastra: el símbolo al doble, para verlo bajo el dedo. */
        private static final class BigShadow extends View.DragShadowBuilder {
            BigShadow(View v) {
                super(v);
            }

            @Override
            public void onProvideShadowMetrics(android.graphics.Point size, android.graphics.Point touch) {
                View v = getView();
                size.set(v.getWidth() * 2, v.getHeight() * 2);
                touch.set(v.getWidth(), v.getHeight() * 2);
            }

            @Override
            public void onDrawShadow(Canvas canvas) {
                canvas.scale(2, 2);
                getView().draw(canvas);
            }
        }

        ComponentButton(android.content.Context c, int kind, String name) {
            super(c);
            this.kind = kind;
            free = kind == ShapeTools.CIRCUIT_FREE;
            if (ShapeTools.isComponentKind(kind)) setOnLongClickListener(v -> {
                startDrag();
                return true;
            });
            boolean three = kind >= ShapeTools.NPN && kind <= ShapeTools.BUFFER;
            xy = free ? new float[0] : new ShapeTools.Spec(kind, three ? 8 : 6, 24, kind == ShapeTools.GROUND ? 26 : three ? 38 : 42, 24, 0).points();
            if (kind == ShapeTools.GROUND) {
                float[] g = new ShapeTools.Spec(kind, 24, 8, 24, 30, 0).points();
                System.arraycopy(g, 0, xy, 0, Math.min(g.length, xy.length));
            }
            line.setStyle(android.graphics.Paint.Style.STROKE);
            line.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            line.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            disc.setColor(paperDark ? 0xFFE5E7EB : Ui.ACCENT_DEEP);
            setContentDescription(name);
            setClickable(true);
            setFocusable(true);
        }

        void setActive(boolean a) {
            if (a != active) {
                active = a;
                invalidate();
            }
        }

        @Override
        protected void onMeasure(int w, int h) {
            int s = Ui.dp(getContext(), 44);
            setMeasuredDimension(s, s);
        }

        @Override
        protected void onDraw(Canvas c) {
            float k = getWidth() / 48f;
            if (active) c.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() * 0.46f, disc);
            line.setColor(active ? (paperDark ? 0xFF111827 : 0xFFFFFFFF) : fg);
            line.setStrokeWidth(1.7f * k);
            c.save();
            c.scale(k, k);
            if (free) {
                // Un trazo a mano.
                android.graphics.Path p = new android.graphics.Path();
                p.moveTo(10, 30); p.cubicTo(16, 12, 20, 36, 26, 20); p.cubicTo(29, 12, 34, 28, 38, 18);
                c.drawPath(p, line);
            } else {
                for (int i = 2; i + 1 < xy.length; i += 2) {
                    if (Float.isNaN(xy[i]) || Float.isNaN(xy[i - 2])) continue;
                    c.drawLine(xy[i - 2], xy[i - 1], xy[i], xy[i + 1], line);
                }
            }
            c.restore();
        }
    }

    @Override
    public void onMarksLinked() {
        Ui.toast(this, "Enlazadas");
    }

    /** Palabras clave de una marca: las sugiere lo escrito ahí y lo que ya usaste. */
    @Override
    public void onMarkRequest(int page, Ink.Mark mark, float x, float y, float w, float h) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, 0, pad, Ui.dp(this, 8));
        EditText field = dock.field(mark != null ? String.join(", ", mark.words) : "", "Palabras clave, separadas por coma");
        box.addView(field);
        java.util.LinkedHashSet<String> ideas = new java.util.LinkedHashSet<>(Topics.keywords(ink.textNear(page, x, y, w, h), 6));
        java.util.Set<String> used = prefs.getStringSet("markWords", java.util.Collections.emptySet());
        ideas.addAll(used);
        if (!ideas.isEmpty()) {
            LinearLayout chips = new LinearLayout(this);
            int shown = 0;
            for (String idea : ideas) {
                if (shown++ == 12) break;
                TextView chip = dock.chip(idea, false);
                chip.setOnClickListener(v -> {
                    String now = field.getText().toString().trim();
                    field.setText(now.isEmpty() ? idea : now + ", " + idea);
                    field.setSelection(field.length());
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Ui.dp(this, 6);
                chips.addView(chip, lp);
            }
            HorizontalScrollView scroll = new HorizontalScrollView(this);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.addView(chips);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(this, 8);
            box.addView(scroll, slp);
        }
        OptionDock.Action keep = new OptionDock.Action("Guardar", true, () -> {
            String words = field.getText().toString();
            ink.putMark(page, mark, x, y, w, h, words);
            java.util.HashSet<String> all = new java.util.HashSet<>(prefs.getStringSet("markWords", java.util.Collections.emptySet()));
            for (String word : words.split(",")) if (!word.trim().isEmpty()) all.add(word.trim());
            prefs.edit().putStringSet("markWords", all).apply();
        });
        if (mark == null) dock.show("Marca nueva", box, new OptionDock.Action("Cancelar", false, null), keep);
        else dock.show("Marca", box, new OptionDock.Action("Quitar", false, () -> ink.removeMark(page, mark)), keep);
        dock.focus(field);
    }

    @Override
    public void onNoteRequest(int page, Ink.Note item, float x, float y) {
        noteDialog(page, item, x, y, null);
    }

    /** Escribir o cambiar una nota; `after`, al guardarla o borrarla (el libro la vuelve a dibujar). */
    private void noteDialog(int page, Ink.Note item, float x, float y, Runnable after) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, 0, pad, Ui.dp(this, 8));
        EditText field = dock.field(item != null ? item.text : "", "Escribe tu nota");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setMinLines(3);
        field.setGravity(Gravity.TOP);
        box.addView(field);
        LinearLayout swatches = new LinearLayout(this);
        swatches.setGravity(Gravity.CENTER);
        swatches.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        int[] chosen = {item != null ? item.color : prefs.getInt("noteColor", Ink.NOTE_COLORS[0])};
        ArrayList<View> dots = new ArrayList<>();
        int size = Ui.dp(this, 40);
        for (int c : Ink.NOTE_COLORS) {
            View dot = new View(this);
            dot.setBackground(Ui.round(c, size / 2));
            dot.setElevation(Ui.dp(this, 2));
            dot.setScaleX(c == chosen[0] ? 1.1f : 0.8f);
            dot.setScaleY(c == chosen[0] ? 1.1f : 0.8f);
            dot.setOnClickListener(v -> {
                chosen[0] = c;
                prefs.edit().putInt("noteColor", c).apply();
                for (View o : dots) o.animate().scaleX(o == v ? 1.1f : 0.8f).scaleY(o == v ? 1.1f : 0.8f).setDuration(160).start();
            });
            dots.add(dot);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
            swatches.addView(dot, lp);
        }
        box.addView(swatches);
        OptionDock.Action save = new OptionDock.Action("Guardar", true, () -> {
            ink.putNote(page, item, x, y, field.getText().toString(), chosen[0]);
            if (after != null) after.run();
        });
        OptionDock.Action cancel = new OptionDock.Action("Cancelar", false, null);
        if (item != null) {
            dock.show("Nota", box, new OptionDock.Action("Borrar", false, () -> {
                ink.putNote(page, item, x, y, "", chosen[0]);
                if (after != null) after.run();
            }), cancel, save);
        } else {
            dock.show("Nota nueva", box, cancel, save);
        }
        dock.focus(field);
    }

    // ---- Simulador ----

    /** Enciende o apaga la simulación de la página; si tiene fuentes de continua y de alterna, pregunta cuál. */
    private void toggleSimulation() {
        if (ink.isSimulating()) {
            ink.setSimulating(false, false);
            if (ink.tool == InkView.METER) setTool(InkView.SHAPE);
            refreshTools();
            return;
        }
        boolean[] kinds = ink.sourceKinds(index);
        if (kinds[0] && kinds[1]) {
            ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
            tiles.add(new OptionDock.Tile(dock.letter("⎓"), "Continua (CD)", false, () -> startSimulation(false)));
            tiles.add(new OptionDock.Tile(dock.letter("∿"), "Alterna (CA, fasores)", false, () -> startSimulation(true)));
            dock.tiles("¿Qué análisis?", tiles);
            return;
        }
        startSimulation(kinds[1]);
    }

    private void startSimulation(boolean ac) {
        ink.setSimulating(true, ac);
        hintOnce("simHint", "Simulando: los puntitos muestran por dónde va la corriente. Los resultados solo se ven aquí; al exportar sale la hoja normal");
        refreshTools();
    }

    @Override
    public void onMeter(String reading) {
        Ui.toast(this, reading);
    }

    /** Tabla de resultados y pasos de la solución de la página que se ve. */
    private void showResults(int tab) {
        Circuit.Result r = ink.simResult(index);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, 0, pad, Ui.dp(this, 8));
        if (r == null) {
            box.addView(dock.message("No hay circuito en esta página."));
            dock.show("Resultados", box, new OptionDock.Action("Cerrar", false, null));
            return;
        }
        LinearLayout tabs = new LinearLayout(this);
        tabs.setGravity(Gravity.CENTER);
        String[] names = {"Tabla", "Pasos de la solución"};
        for (int i = 0; i < names.length; i++) {
            int which = i;
            TextView chip = dock.chip(names[i], i == tab);
            chip.setOnClickListener(v -> {
                if (which != tab) showResults(which);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 8));
            tabs.addView(chip, lp);
        }
        boolean both = ink.sourceKinds(index)[0] && ink.sourceKinds(index)[1];
        if (both) {
            TextView mode = dock.chip(r.ac ? "Ver en continua" : "Ver en alterna", false);
            mode.setOnClickListener(v -> {
                ink.setSimulating(true, !r.ac);
                showResults(tab);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 8));
            tabs.addView(mode, lp);
        }
        box.addView(tabs);
        String text = tab == 0 ? table(r) : (r.error != null ? r.error : r.steps);
        TextView body = Ui.text(this, text, 13, paperDark ? 0xFFE5E7EB : 0xFF1F2937, false);
        body.setTypeface(android.graphics.Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(body);
        ScrollView sv = new ScrollView(this);
        sv.addView(hs);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(getResources().getDisplayMetrics().heightPixels * 0.45f)));
        OptionDock.Action copy = new OptionDock.Action("Copiar", false, () -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Circuito", text));
            Ui.toast(this, "Copiado");
        });
        dock.show(r.ac ? "Resultados en alterna (" + Circuit.si(r.freq, "Hz") + ")" : "Resultados en continua", box,
                copy, new OptionDock.Action("Cerrar", true, null));
    }

    private static String table(Circuit.Result r) {
        if (r.error != null) return r.error;
        StringBuilder s = new StringBuilder();
        s.append(String.format(java.util.Locale.ROOT, "%-6s %-18s %-18s %-12s%n", "", "V", "I", "P"));
        for (Circuit.Elem e : r.elems) {
            if (!e.simulated) {
                s.append(String.format(java.util.Locale.ROOT, "%-6s %s%n", e.name, e.problem));
                continue;
            }
            s.append(String.format(java.util.Locale.ROOT, "%-6s %-18s %-18s %-12s%n", e.name, Circuit.phasor(e.v, "V", r.ac),
                    Circuit.phasor(e.i, "A", r.ac), Circuit.si(e.p, "W")));
        }
        s.append('\n');
        for (int n = 1; n < r.nodeV.length; n++) {
            s.append("V").append(n).append(" = ").append(r.floating[n] ? "suelto" : Circuit.phasor(r.nodeV[n], "V", r.ac)).append('\n');
        }
        s.append("\nEntregada: ").append(Circuit.si(r.delivered, "W")).append("   Absorbida: ").append(Circuit.si(r.absorbed, "W"));
        boolean ok = Math.abs(r.delivered - r.absorbed) <= 1e-6 * Math.max(r.delivered, 1e-9) + 1e-12;
        s.append(ok ? "   ✓ cuadra" : "").append('\n');
        s.append("\nV: de la primera punta a la segunda.  P > 0 absorbe, P < 0 entrega.\n");
        for (String w : r.warnings) s.append("• ").append(w).append('\n');
        return s.toString();
    }

    // ---- Rueda de componentes y calculadora en burbuja ----

    private RadialMenu radial;
    private View calcCatcher, calcCard;

    /** Los grupos de la rueda: los mismos del dock de componentes. */
    private RadialMenu.Group[] radialGroups() {
        int[] icons = {ShapeTools.RESISTOR, ShapeTools.VOLTAGE, ShapeTools.DIODE, ShapeTools.VOLTMETER, ShapeTools.AND};
        String[] short_ = {"Pasivos", "Fuentes", "Semicond.", "Medición", "Lógica"};
        RadialMenu.Group[] out = new RadialMenu.Group[CIRCUIT_GROUPS.length];
        for (int g2 = 0; g2 < out.length; g2++) {
            ArrayList<Integer> kinds = new ArrayList<>();
            ArrayList<String> names = new ArrayList<>();
            for (int i = 0; i < CIRCUIT_KINDS.length; i++) {
                if (CIRCUIT_GROUP[i] != g2) continue;
                kinds.add(CIRCUIT_KINDS[i]);
                names.add(CIRCUIT_NAMES[i].replace("Compuerta ", "").replace("Transistor ", "").replace("Fuente de ", "F. "));
            }
            int[] k = new int[kinds.size()];
            for (int i = 0; i < k.length; i++) k[i] = kinds.get(i);
            out[g2] = new RadialMenu.Group(short_[g2], icons[g2], k, names.toArray(new String[0]));
        }
        return out;
    }

    @Override
    public void onCircuitTap(int page, float x, float y, float sx, float sy) {
        closeCalc(true);
        if (radial != null) {
            stage.removeView(radial);
            radial = null;
            return;
        }
        // Con «Barra de abajo» en Personalizar, los componentes salen de la bandeja, no de la rueda.
        if (!BarSettings.circuitWheel(this)) return;
        radial = new RadialMenu(this, radialGroups(), sx, sy, paperDark, new RadialMenu.Listener() {
            @Override
            public void onPick(int kind) {
                closeRadial();
                Ink.Stroke st = ink.placeComponentAt(page, kind, x, y);
                if (st != null) openCalc(page, st);
            }

            @Override
            public void onClose() {
                closeRadial();
            }
        });
        stage.addView(radial, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        hintOnce("radialHint", "Elige una categoría y luego el componente: queda donde tocaste. El centro vuelve atrás");
    }

    private void closeRadial() {
        if (radial == null) return;
        View r = radial;
        radial = null;
        r.animate().alpha(0).scaleX(0.92f).scaleY(0.92f).setDuration(140).withEndAction(() -> stage.removeView(r)).start();
    }

    /** La unidad que pone el componente. */
    private static String unitOf(int kind) {
        switch (kind) {
            case ShapeTools.RESISTOR: case ShapeTools.VAR_RESISTOR: case ShapeTools.LAMP: case ShapeTools.MOTOR: case ShapeTools.IMPEDANCE: return "Ω";
            case ShapeTools.CAPACITOR: case ShapeTools.POLAR_CAP: case ShapeTools.CRYSTAL: return "F";
            case ShapeTools.INDUCTOR: return "H";
            case ShapeTools.VOLTAGE: case ShapeTools.BATTERY: case ShapeTools.AC: case ShapeTools.ZENER: return "V";
            case ShapeTools.CURRENT: case ShapeTools.FUSE: return "A";
            default: return null;
        }
    }

    /** 4700 → {"4.7", "k"}. */
    private static String[] engineering(double v) {
        if (Double.isNaN(v)) return new String[] {"", ""};
        if (v == 0) return new String[] {"0", ""};
        String[] p = {"p", "n", "µ", "m", "", "k", "M"};
        int e = (int) Math.floor(Math.log10(Math.abs(v)) / 3);
        e = Math.max(-4, Math.min(2, e));
        double m = v / Math.pow(1000, e);
        String num = new java.math.BigDecimal(m).round(new java.math.MathContext(6)).stripTrailingZeros().toPlainString();
        return new String[] {num, p[e + 4]};
    }

    /**
     * La calculadora junto al componente: número, prefijo (p n µ m k M) y la unidad
     * que pone el componente; en una fuente alterna, también fase y frecuencia.
     * Sin el teclado de la tablet.
     */
    private void openCalc(int page, Ink.Stroke component) {
        closeCalc(true);
        ShapeTools.Spec spec = component.shape;
        if (spec == null) return;
        int kind = spec.kind;
        String unit = unitOf(kind);
        boolean sw = Circuit.isSwitch(kind);
        Ink.Page pg = ink.pageAtIndex(page);
        Ink.Item labelItem = null;
        if (pg != null && spec.label != null) for (Ink.Item it : pg.items) if (it.id.equals(spec.label)) labelItem = it;
        String[] nv = InkView.splitLabel(labelItem == null ? null : labelItem.text);
        if (unit == null && !sw) {
            // Diodos, transistores, fuentes dependientes…: con texto.
            textValueDialog(page, component, labelItem == null ? "" : labelItem.text);
            return;
        }
        final String id = component.id;
        final String name = nv[0];
        boolean ac = kind == ShapeTools.AC;
        // Impedancia: dos campos, en rectangular (R + jX) o en polar (|Z| ∠θ).
        boolean z = kind == ShapeTools.IMPEDANCE;
        Circuit.Value v0 = Circuit.parse(nv[1]);
        boolean[] polar = {z && nv[1].contains("∠")};
        // Campos: 0 valor, 1 fase, 2 frecuencia. {número, prefijo}
        String[][] fields = {engineering(v0.value), {v0.angle == 0 ? "" : plain(v0.angle), ""},
                engineering(v0.freq)};
        if (z && !polar[0] && v0.has()) {
            // En rectangular: parte real y parte imaginaria.
            Circuit.Cx c = Circuit.Cx.polar(v0.value, v0.angle);
            fields[0] = engineering(Math.abs(c.re) < 1e-12 ? 0 : c.re);
            fields[1] = Math.abs(c.im) < 1e-12 ? new String[] {"", ""} : engineering(c.im);
        }
        int[] field = {0};
        boolean[] closedSw = {Circuit.closed(new Circuit.Part(id, spec, nv[0], nv[1]))};
        int dark = paperDark ? 1 : 0;
        int cardBg = dark == 1 ? 0xFF1F2937 : 0xFFFFFFFF, text = dark == 1 ? 0xFFF3F4F6 : 0xFF111827, keyBg = dark == 1 ? 0xFF374151 : 0xFFF1F5F9;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 12);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(Ui.round(cardBg, Ui.dp(this, 22)));
        card.setElevation(Ui.dp(this, 16));
        card.setClickable(true);

        // Cabecera: nombre (tocarlo: escribir con letras), tipo, girar y borrar.
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, name.isEmpty() ? "Nombre" : name, 17, text, true);
        title.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 6), 0);
        title.setOnClickListener(v -> {
            closeCalc(false);
            Ink.Stroke now = ink.strokeById(page, id);
            if (now != null) textValueDialog(page, now, nv[0] + (nv[1].isEmpty() ? "" : "\n" + nv[1]));
        });
        title.setBackground(press(keyBg, 10));
        title.setText((name.isEmpty() ? "Nombre" : name) + "  ✎");
        title.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.rightMargin = Ui.dp(this, 8);
        head.addView(title, tlp);
        String kindName = "";
        for (int i = 0; i < CIRCUIT_KINDS.length; i++) if (CIRCUIT_KINDS[i] == kind) kindName = CIRCUIT_NAMES[i];
        head.addView(Ui.text(this, kindName, 12, dark == 1 ? 0xFF9CA3AF : 0xFF6B7280, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(calcKey("⟳", keyBg, text, 36, 36, 16, () -> {
            ink.rotateComponent(page, id);
            Ink.Stroke now = ink.strokeById(page, id);
            if (now != null) repositionCalc(page, now);
        }));
        head.addView(calcKey("✕", dark == 1 ? 0xFF4C1D1D : 0xFFFEF2F2, 0xFFB91C1C, 36, 36, 16, () -> {
            closeCalc(false);
            ink.deleteComponent(page, id);
        }));
        card.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40)));

        TextView display = Ui.text(this, "", 26, 0xFFF8FAFC, true);
        display.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        display.setSingleLine(true);
        display.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        display.setBackground(Ui.round(0xFF0F172A, Ui.dp(this, 14)));
        Runnable[] refresh = new Runnable[1];
        ArrayList<TextView> prefixKeys = new ArrayList<>();
        ArrayList<TextView> fieldTabs = new ArrayList<>();
        String[] PREFIXES = {"p", "n", "µ", "m", "k", "M"};
        java.util.function.Supplier<String> value = () -> {
            if (sw) return closedSw[0] ? "cerrado" : "abierto";
            if (z) return impedanceText(fields, polar[0]);
            String n0 = fields[0][0];
            if (n0.isEmpty() || n0.equals("-")) return "";
            StringBuilder b = new StringBuilder(n0).append(' ').append(fields[0][1]).append(unit);
            if (ac && !fields[1][0].isEmpty() && !fields[1][0].equals("0")) b.append(" ∠").append(fields[1][0]).append('°');
            if (ac && !fields[2][0].isEmpty()) b.append(' ').append(fields[2][0]).append(' ').append(fields[2][1]).append("Hz");
            return b.toString();
        };
        // Cómo queda en la hoja, mientras se escribe: «R1 = 4.7 kΩ».
        TextView preview = Ui.text(this, "", 13, dark == 1 ? 0xFF9CA3AF : 0xFF475569, false);
        preview.setSingleLine(true);
        preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        preview.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), 0);
        // Valores típicos del campo que se está escribiendo: un toque y listo.
        LinearLayout quick = new LinearLayout(this);
        HorizontalScrollView quickScroll = new HorizontalScrollView(this);
        quickScroll.setHorizontalScrollBarEnabled(false);
        quickScroll.addView(quick);
        String[] tabNames = z ? new String[] {"R (real)", "jX (imag.)"} : new String[] {"Valor", "Fase ∠", "Frecuencia"};
        refresh[0] = () -> {
            String[] f = fields[field[0]];
            // Un ángulo no lleva prefijo: la fase de la alterna o el ángulo de Z en polar.
            boolean angle = field[0] == 1 && (ac || (z && polar[0]));
            String u = angle ? "°" : field[0] == 2 ? "Hz" : unit;
            String j = z && !polar[0] && field[0] == 1 ? "j" : "";
            display.setText(sw ? (closedSw[0] ? "Cerrado" : "Abierto") : j + (f[0].isEmpty() ? "0" : f[0]) + " " + f[1] + u);
            for (int i = 0; i < prefixKeys.size(); i++) {
                boolean on = PREFIXES[i].equals(f[1]);
                prefixKeys.get(i).setBackground(press(on ? 0xFF0F766E : (dark == 1 ? 0xFF134E4A : 0xFFE6F4F1), 10));
                prefixKeys.get(i).setTextColor(on ? 0xFFFFFFFF : (dark == 1 ? 0xFF99F6E4 : 0xFF0F766E));
                prefixKeys.get(i).setEnabled(!angle);
                prefixKeys.get(i).setAlpha(angle ? 0.35f : 1);
            }
            if (z) {
                tabNames[0] = polar[0] ? "|Z| (módulo)" : "R (real)";
                tabNames[1] = polar[0] ? "Ángulo ∠θ" : "jX (imag.)";
            }
            for (int i = 0; i < fieldTabs.size(); i++) {
                boolean on = i == field[0];
                if (i < tabNames.length) fieldTabs.get(i).setText(tabNames[i]);
                fieldTabs.get(i).setBackground(Ui.round(on ? (dark == 1 ? 0xFFE5E7EB : 0xFF0F172A) : keyBg, Ui.dp(this, 10)));
                fieldTabs.get(i).setTextColor(on ? (dark == 1 ? 0xFF0F172A : 0xFFFFFFFF) : text);
            }
            String shown = value.get();
            preview.setText((name.isEmpty() ? "" : name + " = ") + (shown.isEmpty() ? "sin valor todavía" : shown));
            quick.removeAllViews();
            for (String q : quickValues(kind, field[0], polar[0])) {
                TextView c = calcKey(q + (q.matches(".*[0-9]$|.*[pnµmkM]$") ? (field[0] == 2 ? "Hz" : angle ? "°" : unit == null ? "" : unit) : ""),
                        dark == 1 ? 0xFF1E3A36 : 0xFFF0FDFA, dark == 1 ? 0xFF99F6E4 : 0xFF0F766E, 0, 32, 13, () -> {
                    String num = q.replaceAll("[pnµmkM]$", ""), pre = q.substring(num.length());
                    fields[field[0]][0] = num;
                    fields[field[0]][1] = pre;
                    refresh[0].run();
                });
                c.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
                LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 32));
                qlp.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
                quick.addView(c, qlp);
            }
            quickScroll.setVisibility(quick.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        };
        Runnable done = () -> {
            closeCalc(false);
            Ink.Stroke now = ink.strokeById(page, id);
            if (now != null) ink.setLabel(page, now, name, value.get());
        };
        calcCommit = done;

        if (ac || z) {
            // Alterna: valor, fase y frecuencia. Impedancia: real e imaginaria (o módulo y ángulo).
            LinearLayout tabs = new LinearLayout(this);
            for (int i = 0; i < tabNames.length; i++) {
                int which = i;
                TextView t = Ui.text(this, tabNames[i], 13, text, true);
                t.setGravity(Gravity.CENTER);
                t.setSingleLine(true);
                t.setOnClickListener(v -> {
                    field[0] = which;
                    refresh[0].run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 34), 1);
                lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 2));
                tabs.addView(t, lp);
                fieldTabs.add(t);
            }
            if (z) {
                // Pasar de rectangular a polar (y al revés) sin perder el valor.
                TextView swap = calcKey("⇄", keyBg, text, 0, 34, 15, () -> {
                    Circuit.Cx c = impedanceOf(fields, polar[0]);
                    polar[0] = !polar[0];
                    if (c == null) {
                        fields[0] = new String[] {"", ""};
                        fields[1] = new String[] {"", ""};
                    } else if (polar[0]) {
                        fields[0] = engineering(c.abs());
                        fields[1] = new String[] {c.abs() < 1e-15 ? "" : plain(Math.round(c.deg() * 100) / 100.0), ""};
                    } else {
                        fields[0] = engineering(Math.abs(c.re) < 1e-12 ? 0 : c.re);
                        fields[1] = Math.abs(c.im) < 1e-12 ? new String[] {"", ""} : engineering(c.im);
                    }
                    refresh[0].run();
                });
                swap.setContentDescription("Cambiar entre rectangular y polar");
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 34));
                lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 2));
                tabs.addView(swap, lp);
            }
            card.addView(tabs);
        }
        if (!sw) card.addView(preview);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56));
        dl.topMargin = Ui.dp(this, 6);
        card.addView(display, dl);
        if (!sw) {
            LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ql.topMargin = Ui.dp(this, 8);
            card.addView(quickScroll, ql);
        }

        if (sw) {
            // Un interruptor: abierto o cerrado, sin números.
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < 2; i++) {
                boolean closing = i == 1;
                TextView b = calcKey(closing ? "Cerrado" : "Abierto", keyBg, text, 0, 56, 17, () -> {
                    closedSw[0] = closing;
                    refresh[0].run();
                    done.run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1);
                lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3), 0);
                row.addView(b, lp);
            }
            card.addView(row);
        } else {
            LinearLayout pre = new LinearLayout(this);
            for (String p : PREFIXES) {
                TextView b = calcKey(p, keyBg, text, 0, 38, 15, () -> {
                    String[] f = fields[field[0]];
                    if (f[0].isEmpty()) f[0] = "1";
                    f[1] = p.equals(f[1]) ? "" : p;
                    refresh[0].run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 38), 1);
                lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 2));
                pre.addView(b, lp);
                prefixKeys.add(b);
            }
            card.addView(pre);
            String[] keys = {"7", "8", "9", "⌫", "4", "5", "6", "±", "1", "2", "3", ac ? "∠" : "Aa", "0", ".", "C", "✓"};
            android.widget.GridLayout grid = new android.widget.GridLayout(this);
            grid.setColumnCount(4);
            int cell = Ui.dp(this, 59), gap = Ui.dp(this, 3);
            for (String k : keys) {
                boolean digit = k.matches("[0-9.]");
                int bg = k.equals("✓") ? 0xFF0F766E : k.equals("⌫") || k.equals("C") ? (dark == 1 ? 0xFF4C1D1D : 0xFFFEE2E2) : digit ? keyBg : (dark == 1 ? 0xFF4B5563 : 0xFFE2E8F0);
                int fg2 = k.equals("✓") ? 0xFFFFFFFF : k.equals("⌫") || k.equals("C") ? (dark == 1 ? 0xFFFCA5A5 : 0xFF991B1B) : text;
                TextView b = calcKey(k, bg, fg2, 0, 50, 20, () -> {
                    String[] f = fields[field[0]];
                    switch (k) {
                        case "✓": done.run(); return;
                        case "C": f[0] = ""; f[1] = ""; break;
                        case "⌫": f[0] = f[0].isEmpty() ? "" : f[0].substring(0, f[0].length() - 1); break;
                        case "±": f[0] = f[0].startsWith("-") ? f[0].substring(1) : "-" + f[0]; break;
                        case "∠": field[0] = 1; break;
                        case "Aa": {
                            closeCalc(false);
                            Ink.Stroke now = ink.strokeById(page, id);
                            if (now != null) textValueDialog(page, now, nv[0] + (nv[1].isEmpty() ? "" : "\n" + nv[1]));
                            return;
                        }
                        case ".": if (!f[0].contains(".")) f[0] = (f[0].isEmpty() ? "0" : f[0]) + "."; break;
                        default: if (f[0].replace("-", "").replace(".", "").length() < 7) f[0] = f[0].equals("0") ? k : f[0] + k;
                    }
                    refresh[0].run();
                });
                android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
                lp.width = cell;
                lp.height = Ui.dp(this, 50);
                lp.setMargins(gap, gap, gap, gap);
                grid.addView(b, lp);
            }
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gl.gravity = Gravity.CENTER_HORIZONTAL;
            gl.topMargin = Ui.dp(this, 4);
            card.addView(grid, gl);
        }
        // Guardar y seguir con el próximo componente de la hoja, sin cerrar y volver a tocar.
        Ink.Stroke following = nextComponent(page, id);
        if (following != null) {
            String nextId = following.id;
            TextView next = calcKey("Guardar y siguiente  ›", keyBg, text, 0, 40, 14, () -> {
                done.run();
                Ink.Stroke n = ink.strokeById(page, nextId);
                if (n != null) openCalc(page, n);
            });
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40));
            nl.topMargin = Ui.dp(this, 6);
            card.addView(next, nl);
        }
        refresh[0].run();

        // Tocar fuera guarda y cierra (la hoja no recibe ese toque).
        View catcher = new View(this);
        catcher.setOnClickListener(v -> done.run());
        stage.addView(catcher, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int w = Ui.dp(this, 284);
        stage.addView(card, new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        calcCatcher = catcher;
        calcCard = card;
        repositionCalc(page, component);
        card.setPivotX(0);
        card.setAlpha(0);
        card.setScaleX(0.85f);
        card.setScaleY(0.85f);
        card.animate().alpha(1).scaleX(1).scaleY(1).setDuration(260).setInterpolator(new android.view.animation.OvershootInterpolator(1.3f)).start();
    }

    private Runnable calcCommit;

    /** 53.130000 → «53.13». */
    private static String plain(double v) {
        return new java.math.BigDecimal(v).round(new java.math.MathContext(6)).stripTrailingZeros().toPlainString();
    }

    /** El número de un campo de la calculadora ({número, prefijo}), o NaN si está vacío. */
    private static double fieldValue(String[] f) {
        if (f[0].isEmpty() || f[0].equals("-") || f[0].equals(".")) return Double.NaN;
        try {
            return Double.parseDouble(f[0]) * Circuit.prefix(f[1]);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** La impedancia escrita en los dos campos (rectangular o polar), o null si no hay nada. */
    private static Circuit.Cx impedanceOf(String[][] fields, boolean polar) {
        double a = fieldValue(fields[0]), b = fieldValue(fields[1]);
        if (Double.isNaN(a) && Double.isNaN(b)) return null;
        if (Double.isNaN(a)) a = 0;
        if (Double.isNaN(b)) b = 0;
        return polar ? Circuit.Cx.polar(a, b) : new Circuit.Cx(a, b);
    }

    /**
     * Lo que se escribe en la hoja para una impedancia: «3 + j4 kΩ» o «5 kΩ ∠53.13°»
     * (lo mismo que entiende Circuit.parse).
     */
    private static String impedanceText(String[][] fields, boolean polar) {
        if (polar) {
            double m = fieldValue(fields[0]), ang = fieldValue(fields[1]);
            if (Double.isNaN(m)) return "";
            String[] e = engineering(m);
            String s = e[0] + " " + e[1] + "Ω";
            return Double.isNaN(ang) || ang == 0 ? s : s + " ∠" + plain(ang) + "°";
        }
        double re = fieldValue(fields[0]), im = fieldValue(fields[1]);
        if (Double.isNaN(re) && Double.isNaN(im)) return "";
        if (Double.isNaN(re)) re = 0;
        if (Double.isNaN(im)) im = 0;
        // Un mismo prefijo para las dos partes: «3 + j4 kΩ».
        String p = engineering(Math.max(Math.abs(re), Math.abs(im)))[1];
        double k = Circuit.prefix(p);
        if (im == 0) return plain(re / k) + " " + p + "Ω";
        String jx = "j" + plain(Math.abs(im) / k);
        if (re == 0) return (im < 0 ? "-" : "") + jx + " " + p + "Ω";
        return plain(re / k) + (im < 0 ? " - " : " + ") + jx + " " + p + "Ω";
    }

    /** Valores típicos para un toque, según el componente y el campo (0 valor, 1 fase/ángulo/imaginaria, 2 frecuencia). */
    private static String[] quickValues(int kind, int field, boolean polar) {
        if (field == 2) return new String[] {"50", "60", "1k", "10k"};
        switch (kind) {
            case ShapeTools.RESISTOR: case ShapeTools.VAR_RESISTOR:
                return new String[] {"10", "100", "220", "330", "470", "1k", "2.2k", "4.7k", "10k", "47k", "100k", "1M"};
            case ShapeTools.LAMP: case ShapeTools.MOTOR: return new String[] {"10", "50", "100", "240"};
            case ShapeTools.CAPACITOR: case ShapeTools.POLAR_CAP: case ShapeTools.CRYSTAL:
                return new String[] {"10p", "100p", "1n", "10n", "100n", "1µ", "10µ", "100µ", "1m"};
            case ShapeTools.INDUCTOR: return new String[] {"1µ", "10µ", "100µ", "1m", "10m", "100m", "1"};
            case ShapeTools.VOLTAGE: case ShapeTools.BATTERY: return new String[] {"1.5", "3.3", "5", "9", "12", "24"};
            case ShapeTools.ZENER: return new String[] {"3.3", "5.1", "6.2", "9.1", "12"};
            case ShapeTools.AC: return field == 1 ? new String[] {"0", "30", "45", "60", "90", "-90"} : new String[] {"5", "10", "120", "170", "220"};
            case ShapeTools.CURRENT: case ShapeTools.FUSE: return new String[] {"1m", "10m", "100m", "500m", "1", "2"};
            case ShapeTools.IMPEDANCE:
                if (polar && field == 1) return new String[] {"0", "30", "45", "60", "90", "-30", "-45", "-90"};
                return new String[] {"1", "2", "3", "4", "5", "10", "100", "1k"};
            default: return new String[0];
        }
    }

    /** El siguiente componente de la hoja después de `id` (en el orden en que se pusieron), o null. */
    private Ink.Stroke nextComponent(int page, String id) {
        Ink.Page p = ink.pageAtIndex(page);
        if (p == null) return null;
        int at = -1, n = p.strokes.size();
        for (int i = 0; i < n; i++) if (p.strokes.get(i).id.equals(id)) at = i;
        if (at < 0) return null;
        for (int k = 1; k < n; k++) {
            Ink.Stroke s = p.strokes.get((at + k) % n);
            if (s.shape != null && s.shape.isComponent() && s.shape.kind != ShapeTools.GROUND) return s;
        }
        return null;
    }

    /** La burbuja al lado del componente: a su derecha si cabe; si no, a su izquierda. */
    private void repositionCalc(int page, Ink.Stroke component) {
        View card = calcCard;
        if (card == null || component.shape == null) return;
        card.post(() -> {
            ShapeTools.Spec sp = component.shape;
            float[] a = ink.toScreen(page, Math.max(sp.x0, sp.x1), (sp.y0 + sp.y1) / 2);
            float[] b = ink.toScreen(page, Math.min(sp.x0, sp.x1), (sp.y0 + sp.y1) / 2);
            int w = card.getWidth(), h = card.getHeight(), m = Ui.dp(this, 16);
            float x = a[0] + Ui.dp(this, 40);
            if (x + w > stage.getWidth() - m) {
                x = b[0] - Ui.dp(this, 40) - w;
                card.setPivotX(w);
            }
            x = Math.max(m, Math.min(stage.getWidth() - w - m, x));
            float y = Math.max(inTop + m, Math.min(stage.getHeight() - h - m - inBottom, a[1] - h / 2f));
            card.setTranslationX(x);
            card.setTranslationY(y);
            card.setPivotY(h / 2f);
        });
    }

    /** Cierra la calculadora; `commit`: guarda lo escrito. */
    private void closeCalc(boolean commit) {
        Runnable c = calcCommit;
        calcCommit = null;
        View card = calcCard, catcher = calcCatcher;
        calcCard = null;
        calcCatcher = null;
        if (catcher != null) stage.removeView(catcher);
        if (card != null) card.animate().alpha(0).scaleX(0.9f).scaleY(0.9f).setDuration(140).withEndAction(() -> stage.removeView(card)).start();
        if (commit && c != null) c.run();
    }

    private android.graphics.drawable.Drawable press(int color, int radiusDp) {
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000),
                Ui.round(color, Ui.dp(this, radiusDp)), null);
    }

    private TextView calcKey(String label, int bg, int fg2, int wDp, int hDp, int textSp, Runnable run) {
        TextView t = Ui.text(this, label, textSp, fg2, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(press(bg, 14));
        t.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            run.run();
        });
        if (wDp > 0) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, wDp), Ui.dp(this, hDp));
            lp.leftMargin = Ui.dp(this, 4);
            t.setLayoutParams(lp);
        }
        return t;
    }

    @Override
    public void onValueRequest(int page, Ink.Stroke component, String current) {
        openCalc(page, component);
    }

    /** Nombre y valor con letras (lo que no cabe en la calculadora: 2·V(R1), un nombre propio…). */
    private void textValueDialog(int page, Ink.Stroke component, String current) {
        String[] parts = InkView.splitLabel(current);
        String prefix = component.shape != null ? ShapeTools.prefix(component.shape.kind) : "";
        EditText name = dock.field(parts[0], prefix.isEmpty() ? "Nombre" : "Nombre (" + prefix + "1)");
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        EditText field = dock.field(parts[1], "Valor: 10 kΩ");
        field.setSingleLine(true);
        field.setSelection(parts[1].length());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, 0, pad, Ui.dp(this, 8));
        box.addView(name);
        box.addView(field);
        LinearLayout units = new LinearLayout(this);
        units.setGravity(Gravity.CENTER);
        units.setPadding(0, Ui.dp(this, 8), 0, 0);
        for (String u : new String[] {"Ω", "kΩ", "MΩ", "µF", "nF", "mH", "V", "A"}) {
            TextView b = dock.chip(u, false);
            b.setOnClickListener(v -> field.getText().insert(field.getSelectionStart(), " " + u));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            units.addView(b, lp);
        }
        HorizontalScrollView unitScroll = new HorizontalScrollView(this);
        unitScroll.setHorizontalScrollBarEnabled(false);
        unitScroll.addView(units);
        box.addView(unitScroll);
        dock.show("Nombre y valor", box, new OptionDock.Action("Cancelar", false, null),
                new OptionDock.Action("Guardar", true, () -> ink.setLabel(page, component, name.getText().toString(), field.getText().toString())));
        dock.focus(field);
    }

    @Override
    public void onTextRequest(int page, Ink.Item item, float x, float y) {
        // En modo Word (o un texto con formato) se escribe sobre la hoja, con la cinta.
        if (wordMode || (item != null && item.rich != null)) {
            if (!wordMode) enterWordMode();
            if (item == null) {
                // Como en Word: tocar debajo del texto pone el cursor al final de ese texto,
                // en vez de dejar cuadros sueltos por la hoja.
                Ink.Item above = textAbove(page, x, y);
                if (above != null) {
                    startRichEdit(page, above, above.x, above.y, above.text == null ? 0 : above.text.length());
                    return;
                }
            }
            startRichEdit(page, item, x, y);
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, 0, pad, Ui.dp(this, 8));
        EditText field = dock.field(item != null ? item.text : "", "Escribe aquí");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setMinLines(3);
        field.setGravity(Gravity.TOP);
        box.addView(field);
        float[] sizes = {20, 28, 40, 56};
        String[] sizeNames = {"Pequeño", "Normal", "Grande", "Título"};
        final float[] chosen = {item != null ? item.size : 28};
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, Ui.dp(this, 8), 0, 0);
        ArrayList<TextView> buttons = new ArrayList<>();
        for (int i = 0; i < sizes.length; i++) {
            TextView b = dock.chip(sizeNames[i], false);
            final float s = sizes[i];
            b.setOnClickListener(v -> {
                chosen[0] = s;
                for (TextView o : buttons) dock.setChip(o, o == v);
            });
            dock.setChip(b, Math.abs(s - chosen[0]) < 1);
            buttons.add(b);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            row.addView(b, lp);
        }
        box.addView(row);
        OptionDock.Action save = new OptionDock.Action("Guardar", true, () -> ink.putText(page, item, field.getText().toString(), chosen[0],
                item != null ? item.color : ink.penColor, x, y));
        OptionDock.Action cancel = new OptionDock.Action("Cancelar", false, null);
        if (item != null) {
            dock.show("Editar texto", box, new OptionDock.Action("Borrar", false, () -> ink.putText(page, item, "", item.size, item.color, x, y)), cancel, save);
        } else {
            dock.show("Texto nuevo", box, cancel, save);
        }
        dock.focus(field);
    }

    // ---- Páginas ----

    private void showTitle() {
        title.setText(notebook.title + " · " + (index + 1) + "/" + notebook.pages.size());
    }

    private void addPage() {
        save();
        Ink.Page p = store.addPage(notebook);
        sync.sendNotebook(notebook);
        sync.sendPage(p);
        ink.appendPage(p);
        showTitle();
    }

    /** Página nueva a la derecha de la que se ve (o debajo de ella, en su sitio). */
    private void insertPage(boolean right) {
        save();
        int at = index + 1;
        if (!right) {
            // Debajo: tras las que están a su lado en la misma fila.
            while (at < notebook.pages.size() && notebook.right.contains(notebook.pages.get(at))) at++;
        }
        Ink.Page p = store.insertPage(notebook, at, right);
        sync.sendNotebook(notebook);
        sync.sendPage(p);
        loadPages(at);
        Ui.toast(this, right ? "Página a la derecha" : "Página debajo");
    }

    private void addPageMenu() {
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        tiles.add(new OptionDock.Tile(new PlaceIcon(this, false, fg), "Debajo", false, () -> insertPage(false)));
        tiles.add(new OptionDock.Tile(new PlaceIcon(this, true, fg), "A la derecha", false, () -> insertPage(true)));
        tiles.add(new OptionDock.Tile(glyph(IconView.PLUS), "Al final", false, this::addPage));
        dock.tiles("Página nueva", tiles);
    }

    /** Dibujo de dónde cae la página nueva: debajo o a la derecha. */
    private static final class PlaceIcon extends View {
        private final boolean right;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int color;

        PlaceIcon(android.content.Context c, boolean right, int color) {
            super(c);
            this.right = right;
            this.color = color;
        }

        @Override
        protected void onDraw(Canvas c) {
            float u = Math.min(getWidth(), getHeight()) / 10f, cx = getWidth() / 2f, cy = getHeight() / 2f;
            float w = 2.6f * u, h = 3.6f * u;
            float ax = right ? cx - w - 0.3f * u : cx - w / 2, ay = right ? cy - h / 2 : cy - h - 0.3f * u;
            float bx = right ? cx + 0.3f * u : ax, by = right ? ay : cy + 0.3f * u;
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setColor(color & 0xFFFFFF | 0x33000000);
            c.drawRoundRect(ax, ay, ax + w, ay + h, u / 3, u / 3, paint);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(u / 3);
            paint.setColor(color);
            paint.setPathEffect(new android.graphics.DashPathEffect(new float[] {u / 2, u / 3}, 0));
            c.drawRoundRect(bx, by, bx + w, by + h, u / 3, u / 3, paint);
            paint.setPathEffect(null);
            float px = bx + w / 2, py = by + h / 2;
            c.drawLine(px - u * 0.7f, py, px + u * 0.7f, py, paint);
            c.drawLine(px, py - u * 0.7f, px, py + u * 0.7f, paint);
        }
    }

    private void pageMenu() {
        Ink.Page visible = ink.visiblePage();
        String text = visible == null ? null : visible.bgText;
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        tiles.add(new OptionDock.Tile(new PlaceIcon(this, false, fg), "Página debajo", false, () -> insertPage(false)));
        tiles.add(new OptionDock.Tile(new PlaceIcon(this, true, fg), "Página a la derecha", false, () -> insertPage(true)));
        tiles.add(new OptionDock.Tile(glyph(IconView.FILE), "Exportar PDF", false, this::exportPdfPicker));
        tiles.add(new OptionDock.Tile(glyph(IconView.PAGES), "Ordenar páginas", false, this::pageManager).stays());
        tiles.add(new OptionDock.Tile(glyph(IconView.PAGE), "Plantilla", false, this::chooseTemplate).stays());
        boolean wide = visible != null && visible.landscape;
        tiles.add(new OptionDock.Tile(dock.letter("↻"), wide ? "Hoja de pie" : "Hoja horizontal", false, ink::toggleLandscape));
        tiles.add(new OptionDock.Tile(glyph(IconView.MOON), paperDark ? "Hoja clara" : "Hoja oscura", paperDark, this::togglePaper));
        tiles.add(new OptionDock.Tile(glyph(IconView.PEN), "Botones del lápiz", false, this::penButtons).stays());
        boolean full = Ui.fullscreen(this);
        tiles.add(new OptionDock.Tile(glyph(IconView.EXPAND), full ? "Salir de pantalla completa" : "Pantalla completa", full, () -> Ui.setFullscreen(this, !full)));
        if (text != null) tiles.add(new OptionDock.Tile(glyph(IconView.COPY), "Copiar el texto", false, () -> copyText(text)));
        tiles.add(new OptionDock.Tile(glyph(IconView.TRASH), "Borrar esta página", false, () -> confirmDeletePage(index, null)).stays());
        dock.tiles("Página " + (index + 1) + " de " + notebook.pages.size(), tiles);
    }

    private void copyText(String text) {
        android.content.ClipboardManager clip = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clip.setPrimaryClip(android.content.ClipData.newPlainText("PDF", text));
        Ui.toast(this, "Texto copiado");
    }

    private void confirmDeletePage(int i, Runnable after) {
        if (notebook.pages.size() <= 1) {
            Ui.toast(this, "Es la única página del cuaderno");
            return;
        }
        dock.confirm("¿Borrar la página " + (i + 1) + "?", "Se borra de la tablet y del PC.", "Borrar", () -> {
            save();
            String id = notebook.pages.get(i);
            if (!store.deletePage(notebook, id)) return;
            dirty.removeIf(p -> p.id.equals(id));
            sync.sendNotebook(notebook);
            sync.send("{\"t\":\"delete_page\",\"page\":\"" + id + "\"}");
            ink.removePage(i);
            showTitle();
            if (after != null) after.run();
        });
    }

    /** Miniaturas de todas las páginas: tocar una la elige; ir, mover, duplicar o borrar. */
    // ---- Panel de páginas (como en Samsung Notes) ----

    private GlassLayout pagesPanel;
    private LinearLayout pagesList;
    private final ArrayList<View> pageCells = new ArrayList<>();
    private final java.util.concurrent.ExecutorService thumbWorker = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** El botón de páginas abre o cierra una columna de miniaturas al lado; se puede seguir escribiendo. */
    private void togglePagesPanel() {
        if (pagesPanel != null) closePagesPanel();
        else openPagesPanel();
    }

    private void openPagesPanel() {
        save();
        GlassLayout g = new GlassLayout(this, ink, glass, Ui.dp(this, 22));
        g.setOrientation(LinearLayout.VERTICAL);
        g.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 10));
        g.setClickable(true);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "Páginas", 15, fg, true);
        title.setPadding(Ui.dp(this, 6), 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(icon(IconView.SLIDERS, "Ordenar, duplicar o borrar páginas", v -> {
            closePagesPanel();
            pageManager();
        }), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        head.addView(icon(IconView.SIDEBAR, "Cerrar el panel de páginas", v -> closePagesPanel()), new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        g.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40)));
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        pagesList = new LinearLayout(this);
        pagesList.setOrientation(LinearLayout.VERTICAL);
        pagesList.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(pagesList);
        g.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        TextView add = Ui.text(this, "＋  Página nueva", 14, fg, true);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.round(fg & 0xFFFFFF | 0x1A000000, Ui.dp(this, 12)));
        add.setOnClickListener(v -> addPageMenu());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40));
        alp.topMargin = Ui.dp(this, 8);
        g.addView(add, alp);
        // Del lado contrario a los colores, para no taparlos.
        boolean start = paletteAtEnd();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 176), ViewGroup.LayoutParams.MATCH_PARENT, start ? Gravity.START : Gravity.END);
        int m = Ui.dp(this, 12);
        lp.setMargins(start ? inLeft + m : m, inTop + barH + 2 * m, start ? m : inRight + m, inBottom + m);
        stage.addView(g, lp);
        pagesPanel = g;
        g.setTranslationX((start ? -1 : 1) * Ui.dp(this, 200));
        g.animate().translationX(0).setDuration(240).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        fillPagesPanel();
    }

    private void closePagesPanel() {
        View g = pagesPanel;
        if (g == null) return;
        pagesPanel = null;
        pagesList = null;
        pageCells.clear();
        boolean start = paletteAtEnd();
        g.animate().translationX((start ? -1 : 1) * Ui.dp(this, 200)).setDuration(200).withEndAction(() -> stage.removeView(g)).start();
    }

    /** Las miniaturas, una debajo de otra, con su número; la que se ve, marcada. */
    private void fillPagesPanel() {
        if (pagesList == null) return;
        pagesList.removeAllViews();
        pageCells.clear();
        int w = Ui.dp(this, 132);
        for (int i = 0; i < notebook.pages.size(); i++) {
            Ink.Page p = store.page(notebook.pages.get(i));
            int at = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 2));
            ImageView img = new ImageView(this);
            android.graphics.drawable.GradientDrawable sheetBg = new android.graphics.drawable.GradientDrawable();
            sheetBg.setColor(paperDark ? PageRenderer.DARK_SHEET : 0xFFFFFFFF);
            sheetBg.setStroke(Math.max(1, Ui.dp(this, 1)), paperDark ? 0x33FFFFFF : 0x22000000);
            img.setBackground(sheetBg);
            img.setPadding(1, 1, 1, 1);
            int h = p == null ? Math.round(w * Ink.H / Ink.W) : Math.round(w * p.h() / p.w());
            cell.addView(img, new LinearLayout.LayoutParams(w, h));
            TextView n = Ui.text(this, String.valueOf(i + 1), 12, fgMuted, false);
            n.setGravity(Gravity.CENTER);
            n.setPadding(0, Ui.dp(this, 3), 0, 0);
            cell.addView(n);
            cell.setOnClickListener(v -> ink.scrollToPage(at, true));
            cell.setOnLongClickListener(v -> {
                pageOptions(at);
                return true;
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = Ui.dp(this, 6);
            pagesList.addView(cell, clp);
            pageCells.add(cell);
            if (p != null) {
                int hh = h;
                thumbWorker.execute(() -> {
                    Bitmap b = thumbnail(p, w, hh);
                    main.post(() -> img.setImageBitmap(b));
                });
            }
        }
        markPagesPanel();
    }

    /** Marca en el panel la página que se ve y la deja a la vista. */
    private void markPagesPanel() {
        for (int i = 0; i < pageCells.size(); i++) {
            boolean on = i == index;
            android.graphics.drawable.GradientDrawable d = Ui.round(on ? (fg & 0xFFFFFF | 0x22000000) : 0, Ui.dp(this, 10));
            if (on) d.setStroke(Ui.dp(this, 2), 0xFF0F766E);
            pageCells.get(i).setBackground(d);
        }
        if (index >= 0 && index < pageCells.size()) {
            View cell = pageCells.get(index);
            cell.post(() -> cell.requestRectangleOnScreen(new android.graphics.Rect(0, 0, cell.getWidth(), cell.getHeight()), false));
        }
    }

    /** Dedo quieto sobre una miniatura: lo de esa página. */
    private void pageOptions(int i) {
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        tiles.add(new OptionDock.Tile(glyph(IconView.COPY), "Duplicar", false, () -> {
            Ink.Page copy = store.duplicatePage(notebook, store.page(notebook.pages.get(i)), i + 1);
            sync.sendPage(copy);
            sync.sendNotebook(notebook);
            loadPages(i + 1);
        }));
        tiles.add(new OptionDock.Tile(glyph(IconView.PAGES), "Ordenar páginas", false, () -> {
            closePagesPanel();
            pageManager();
        }).stays());
        tiles.add(new OptionDock.Tile(glyph(IconView.TRASH), "Borrar", false, () -> confirmDeletePage(i, null)).stays());
        dock.tiles("Página " + (i + 1), tiles);
    }

    private void pageManager() {
        save();
        final int[] chosen = {index};
        ScrollView scroll = new ScrollView(this);
        GridLayout grid = new GridLayout(this);
        int cols = Math.max(3, getResources().getDisplayMetrics().widthPixels / Ui.dp(this, 170));
        grid.setColumnCount(cols);
        int pad = Ui.dp(this, 12);
        grid.setPadding(pad, pad, pad, pad);
        scroll.addView(grid);
        int tw = Ui.dp(this, 120), th = Math.round(tw * Ink.H / Ink.W);
        ArrayList<View> cells = new ArrayList<>();
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            grid.removeAllViews();
            cells.clear();
            for (int i = 0; i < notebook.pages.size(); i++) {
                Ink.Page p = store.page(notebook.pages.get(i));
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);
                ImageView img = new ImageView(this);
                if (p != null) img.setImageBitmap(thumbnail(p, tw, th));
                img.setElevation(Ui.dp(this, 2));
                cell.addView(img, new LinearLayout.LayoutParams(tw, th));
                cell.addView(Ui.text(this, (notebook.right.contains(notebook.pages.get(i)) ? "⇢ " : "") + (i + 1), 14, fgMuted, false));
                final int at = i;
                cell.setOnClickListener(v -> {
                    chosen[0] = at;
                    for (int k = 0; k < cells.size(); k++) {
                        cells.get(k).setBackground(k == at ? Ui.round(0x331F2937, Ui.dp(this, 10)) : null);
                    }
                });
                if (i == chosen[0]) cell.setBackground(Ui.round(0x331F2937, Ui.dp(this, 10)));
                cells.add(cell);
                grid.addView(cell);
            }
        };
        fill[0].run();
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        String[] names = {"◀ Mover", "Mover ▶", "Duplicar", "Borrar", "Al lado ⇄"};
        for (int k = 0; k < names.length; k++) {
            TextView b = dock.chip(names[k], false);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            b.setLayoutParams(blp);
            final int action = k;
            b.setOnClickListener(v -> {
                int i = chosen[0];
                if (action == 0 && i > 0) {
                    java.util.Collections.swap(notebook.pages, i, i - 1);
                    chosen[0] = i - 1;
                } else if (action == 1 && i < notebook.pages.size() - 1) {
                    java.util.Collections.swap(notebook.pages, i, i + 1);
                    chosen[0] = i + 1;
                } else if (action == 2) {
                    Ink.Page copy = store.duplicatePage(notebook, store.page(notebook.pages.get(i)), i + 1);
                    sync.sendPage(copy);
                    chosen[0] = i + 1;
                } else if (action == 4) {
                    String id = notebook.pages.get(i);
                    if (i == 0) return;
                    if (!notebook.right.remove(id)) notebook.right.add(id);
                    Ui.toast(this, notebook.right.contains(id) ? "Va a la derecha de la anterior" : "Va debajo");
                } else if (action == 3) {
                    confirmDeletePage(i, () -> {
                        chosen[0] = Math.min(i, notebook.pages.size() - 1);
                        fill[0].run();
                    });
                    return;
                } else {
                    return;
                }
                store.saveNotebooks();
                sync.sendNotebook(notebook);
                fill[0].run();
            });
            actions.addView(b);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(actions);
        box.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 380)));
        dock.show("Páginas de «" + notebook.title + "»", box, new OptionDock.Action("Ir a la página", true, null));
        // Orden o páginas cambiados: recargar la vista.
        dock.onClose(() -> loadPages(Math.min(chosen[0], notebook.pages.size() - 1)));
    }

    private Bitmap thumbnail(Ink.Page p, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        ink.renderer().drawFitted(c, p, w, h);
        return b;
    }

    // ---- Fotos y PDF ----

    private void insertMenu() {
        // Arriba lo de siempre (fotos y PDF); debajo, por grupos y en chico, lo demás.
        ArrayList<OptionDock.Tile> main = new ArrayList<>();
        main.add(new OptionDock.Tile(glyph(IconView.IMAGE), "Foto de la galería", false, () -> pick("image/*", PICK_IMAGE)));
        main.add(new OptionDock.Tile(glyph(IconView.CAMERA), "Hacer una foto", false, this::takePhoto));
        main.add(new OptionDock.Tile(glyph(IconView.FILE), "PDF", false, () -> pick("application/pdf", PICK_PDF)));
        main.add(new OptionDock.Tile(glyph(IconView.BOOK_SIDE), "Libro o PDF al lado", false, this::pickSideBook).stays());
        ArrayList<OptionDock.Tile> sheet = new ArrayList<>();
        sheet.add(new OptionDock.Tile(glyph(IconView.TABLE), "Hoja de cálculo", false, this::askTableSize).stays());
        sheet.add(new OptionDock.Tile(glyph(IconView.STICKER), "Stickers", false, () -> Stickers.choose(this, dock, 0, this::insertSticker)).stays());
        sheet.add(new OptionDock.Tile(glyph(IconView.PASTE), "Pegar", false, this::paste));
        ArrayList<OptionDock.Tile> files = new ArrayList<>();
        if (Native.available()) files.add(new OptionDock.Tile(glyph(IconView.SLIDES), "PowerPoint", false, () -> pick(PPTX, PICK_PPTX)));
        files.add(new OptionDock.Tile(glyph(IconView.GRID_DOC), "Texto o Markdown", false, () -> pick("text/*", PICK_TEXT)));
        dock.sections("Insertar", main, "En la hoja", sheet, "Otros archivos", files);
    }

    /** El sticker como imagen PNG (con transparencia) en la página visible. */
    private void insertSticker(String s) {
        new Thread(() -> {
            try {
                Bitmap b = Stickers.render(s, 360);
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.PNG, 100, png);
                String id = store.putAssetBytes(png.toByteArray());
                int w = b.getWidth(), h = b.getHeight();
                float width = s.startsWith("badge:") ? 90f * w / h : 150;
                main.post(() -> {
                    ink.insertImage(id, w, h, width);
                    sync.sendAsset(id);
                    Tutorial.offerOnce(this, dock, "stickers");
                });
            } catch (IOException | RuntimeException e) {
                main.post(() -> Ui.toast(this, "No se pudo poner el sticker"));
            }
        }).start();
    }

    private void pick(String type, int request) {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type);
        startActivityForResult(pick, request);
    }

    /** La cámara guarda la foto en Imágenes/SyncTablet y después se inserta. */
    private void takePhoto() {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, "SyncTablet " + System.currentTimeMillis() + ".jpg");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SyncTablet");
        photoUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, photoUri);
        try {
            startActivityForResult(cam, TAKE_PHOTO);
        } catch (RuntimeException e) {
            Ui.toast(this, "No hay app de cámara");
        }
    }

    private void askTableSize() {
        int[][] rc = {{3, 3}, {4, 3}, {5, 4}, {8, 4}, {10, 6}};
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        for (int[] size : rc) {
            tiles.add(new OptionDock.Tile(new GridSample(this, size[0], size[1]), size[0] + " × " + size[1], false, () -> {
                if (ink.tool != InkView.LASSO) setTool(InkView.LASSO);
                ink.insertTable(size[0], size[1]);
                Ui.toast(this, "Con la herramienta de texto (T) tocas la tabla para escribir en ella");
            }));
        }
        dock.tiles("Hoja de cálculo (filas × columnas)", tiles);
    }

    /** Del portapapeles: una imagen se inserta como foto; el texto, como cuadro de texto. */
    private void paste() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        android.content.ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            Ui.toast(this, "El portapapeles está vacío");
            return;
        }
        android.content.ClipData.Item item = clip.getItemAt(0);
        String type = clip.getDescription().getMimeTypeCount() > 0 ? clip.getDescription().getMimeType(0) : "";
        if (item.getUri() != null && (type.startsWith("image/") || String.valueOf(getContentResolver().getType(item.getUri())).startsWith("image/"))) {
            insertImage(item.getUri());
            return;
        }
        CharSequence text = item.coerceToText(this);
        if (text == null || text.toString().trim().isEmpty()) {
            Ui.toast(this, "No hay texto ni imagen que pegar");
            return;
        }
        if (ink.tool != InkView.LASSO) setTool(InkView.LASSO);
        ink.pasteText(text.toString());
    }

    private void importText(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0 && out.size() < 20000) out.write(buf, 0, n);
            String text = out.toString("UTF-8");
            if (ink.tool != InkView.LASSO) setTool(InkView.LASSO);
            ink.pasteText(text.length() > 20000 ? text.substring(0, 20000) : text);
        } catch (IOException | RuntimeException e) {
            Ui.toast(this, "No se pudo leer el archivo");
        }
    }

    // ---- Hojas de cálculo ----

    @Override
    public void onTableRequest(int page, Ink.Item table) {
        final int[] size = {table.rows, table.cols};
        final String[][] cells = {table.cells.clone()};
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 14);
        box.setPadding(pad, pad / 2, pad, 0);
        GridLayout grid = new GridLayout(this);
        ArrayList<EditText> fields = new ArrayList<>();
        Runnable[] fill = new Runnable[1];
        Runnable collect = () -> {
            for (int i = 0; i < fields.size() && i < cells[0].length; i++) cells[0][i] = fields.get(i).getText().toString();
        };
        fill[0] = () -> {
            grid.removeAllViews();
            fields.clear();
            grid.setColumnCount(size[1] + 1);
            grid.addView(new View(this), new GridLayout.LayoutParams());
            for (int c = 0; c < size[1]; c++) {
                TextView h = Ui.text(this, String.valueOf((char) ('A' + c)), 13, fgMuted, true);
                h.setGravity(Gravity.CENTER);
                grid.addView(h);
            }
            for (int r = 0; r < size[0]; r++) {
                grid.addView(Ui.text(this, String.valueOf(r + 1), 13, fgMuted, true));
                for (int c = 0; c < size[1]; c++) {
                    EditText e = dock.field("", "");
                    e.setSingleLine(true);
                    e.setTextSize(14);
                    e.setHorizontallyScrolling(true);
                    int i = r * size[1] + c;
                    e.setText(i < cells[0].length && cells[0][i] != null ? cells[0][i] : "");
                    fields.add(e);
                    GridLayout.LayoutParams cell = new GridLayout.LayoutParams();
                    // Ancho fijo: una fórmula larga se desliza dentro sin mover las columnas.
                    cell.width = Ui.dp(this, 120);
                    cell.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
                    grid.addView(e, cell);
                }
            }
        };
        fill[0].run();
        LinearLayout actions = new LinearLayout(this);
        String[] names = {"+ Fila", "− Fila", "+ Columna", "− Columna"};
        for (int k = 0; k < names.length; k++) {
            TextView b = dock.chip(names[k], false);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), Ui.dp(this, 6));
            b.setLayoutParams(blp);
            final int a = k;
            b.setOnClickListener(v -> {
                collect.run();
                int rows = size[0] + (a == 0 ? 1 : a == 1 ? -1 : 0), cols = size[1] + (a == 2 ? 1 : a == 3 ? -1 : 0);
                if (rows < 1 || cols < 1 || rows > 60 || cols > 20) return;
                String[] next = new String[rows * cols];
                for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
                    next[r * cols + c] = r < size[0] && c < size[1] && r * size[1] + c < cells[0].length ? cells[0][r * size[1] + c] : "";
                }
                size[0] = rows;
                size[1] = cols;
                cells[0] = next;
                fill[0].run();
            });
            actions.addView(b);
        }
        box.addView(actions);
        box.addView(Ui.text(this, "Fórmulas de Excel en español o inglés: =SUMA(A1:A5), =SI(A1>5;\"sí\";\"no\"), =BUSCARV(…), =RAIZ(…)…", 12, fgMuted, false));
        hs.addView(grid);
        box.addView(hs);
        dock.show("Hoja de cálculo", box, new OptionDock.Action("Cancelar", false, null), new OptionDock.Action("Guardar", true, () -> {
            collect.run();
            ink.putTable(page, table, cells[0], size[0], size[1]);
        }));
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == EDIT_IMAGE) {
            if (result == RESULT_OK && data != null) {
                String asset = data.getStringExtra("asset");
                sync.sendAsset(asset);
                ink.replaceSelectedImage(asset, data.getIntExtra("w", 0), data.getIntExtra("h", 0));
            }
            return;
        }
        super.onActivityResult(request, result, data);
        if (request == TAKE_PHOTO) {
            if (result == RESULT_OK && photoUri != null) insertImage(photoUri);
            else if (photoUri != null) getContentResolver().delete(photoUri, null, null);
            photoUri = null;
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == PICK_DOCX) importWordHere(uri);
        else if (request == SAVE_DOCX) saveWordTo(uri);
        else if (request == PICK_IMAGE) insertImage(uri);
        else if (request == PICK_PDF) importPdf(uri);
        else if (request == PICK_PDF_SIDE) importPdfBeside(uri);
        else if (request == PICK_PPTX) importDeck(uri);
        else if (request == PICK_TEXT) importText(uri);
    }

    private void insertImage(Uri uri) {
        new Thread(() -> {
            try {
                Bitmap b = loadImage(uri, 1600);
                String id = store.putAsset(b);
                main.post(() -> {
                    ink.insertImage(id, b.getWidth(), b.getHeight());
                    sync.sendAsset(id);
                });
            } catch (IOException | RuntimeException e) {
                main.post(() -> Ui.toast(this, "No se pudo abrir la imagen"));
            }
        }).start();
    }

    /** Lee una imagen reducida a `max` px y girada según su EXIF. */
    private Bitmap loadImage(Uri uri, int max) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= max) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        Bitmap b;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            b = BitmapFactory.decodeStream(in, null, o);
        }
        if (b == null) throw new IOException("imagen ilegible");
        int rotation = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            int ori = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            rotation = ori == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : ori == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : ori == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (IOException ignored) {
        }
        float k = Math.min(1f, max / (float) Math.max(b.getWidth(), b.getHeight()));
        if (rotation != 0 || k < 1) {
            Matrix m = new Matrix();
            m.postScale(k, k);
            m.postRotate(rotation);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }
        return b;
    }

    /** Cada página del PDF, como página nueva con su imagen de fondo para escribir encima. */
    private void importPdf(Uri uri) {
        importPdf(uri, null);
    }

    /** Un PDF como cuaderno nuevo, abierto al lado según van llegando sus páginas. */
    private void importPdfBeside(Uri uri) {
        String name = "PDF";
        try (android.database.Cursor c = getContentResolver().query(uri, new String[] {android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0).replaceFirst("(?i)\\.pdf$", "");
        } catch (RuntimeException ignored) {
            // Sin nombre: «PDF».
        }
        Ink.Notebook nb = store.createNotebook(name, 0xFFEF4444);
        store.saveNotebooks();
        importPdf(uri, nb);
    }

    /** `into`: el cuaderno que recibe las páginas (null: este). */
    private void importPdf(Uri uri, Ink.Notebook into) {
        save();
        importHint = into != null ? "Puedes seguir escribiendo; el libro se abre al lado con las primeras páginas"
                : "Puedes seguir escribiendo; las páginas aparecen al final del cuaderno";
        showImportProgress("Abriendo el PDF…", 0, 0);
        new Thread(() -> {
            // Las páginas van llegando de a poco: se ven aparecer y se sabe cuánto falta.
            int[] added = {0};
            boolean[] first = {true};
            PdfSink sink = new PdfSink() {
                final ArrayList<String> assets = new ArrayList<>(), texts = new ArrayList<>();

                @Override
                public void page(String asset, String text, int done, int total) {
                    assets.add(asset);
                    texts.add(text);
                    added[0]++;
                    main.post(() -> showImportProgress("Importando el PDF", done, total));
                    if (assets.size() >= 8 || done == total) flush();
                }

                @Override
                public void flush() {
                    if (assets.isEmpty()) return;
                    ArrayList<String> a2 = new ArrayList<>(assets), t2 = new ArrayList<>(texts);
                    assets.clear();
                    texts.clear();
                    boolean jump = first[0];
                    first[0] = false;
                    main.post(() -> addImportedPages(into, a2, t2, jump));
                }
            };
            boolean ok = importPdfNative(uri, sink);
            sink.flush();
            if (!ok && added[0] == 0) {
                try {
                    importPdfAndroid(uri, sink);
                    sink.flush();
                    ok = true;
                } catch (IOException | RuntimeException e) {
                    ok = false;
                }
            }
            int n = added[0];
            boolean fine = ok;
            main.post(() -> {
                hideImportProgress();
                if (n == 0) Ui.toast(this, "No se pudo abrir el PDF");
                else if (!fine) Ui.toast(this, "Se importaron " + n + " páginas; el resto del PDF no se pudo leer");
                else Ui.toast(this, n == 1 ? "1 página importada" : n + " páginas importadas");
            });
        }).start();
    }

    /** Recibe las páginas de un PDF a medida que se leen. */
    private interface PdfSink {
        void page(String asset, String text, int done, int total);

        void flush();
    }

    // ---- Tarjeta de progreso (importar) ----

    private GlassLayout importCard;
    private String importHint = "";
    private TextView importText;
    private View importFill;

    /** «Importando el PDF · 34 de 480»: a la vista mientras dura, para que no parezca colgado. */
    private void showImportProgress(String what, int done, int total) {
        if (importCard == null) {
            GlassLayout g = new GlassLayout(this, ink, glass, Ui.dp(this, 18));
            g.setOrientation(LinearLayout.VERTICAL);
            g.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 12));
            importText = Ui.text(this, "", 14, fg, true);
            g.addView(importText);
            FrameLayout track = new FrameLayout(this);
            track.setBackground(Ui.round(fg & 0xFFFFFF | 0x22000000, Ui.dp(this, 3)));
            importFill = new View(this);
            importFill.setBackground(Ui.round(0xFF14B8A6, Ui.dp(this, 3)));
            track.addView(importFill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(Ui.dp(this, 300), Ui.dp(this, 6));
            tlp.topMargin = Ui.dp(this, 8);
            g.addView(track, tlp);
            TextView hint = Ui.text(this, importHint, 12, fgMuted, false);
            hint.setPadding(0, Ui.dp(this, 6), 0, 0);
            g.addView(hint);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = inTop + barH + Ui.dp(this, 24);
            root.addView(g, lp);
            importCard = g;
        }
        importText.setText(total > 0 ? what + " · " + done + " de " + total + " páginas" : what);
        int full = Ui.dp(this, 300);
        ViewGroup.LayoutParams fl = importFill.getLayoutParams();
        fl.width = total > 0 ? Math.round(full * done / (float) total) : full / 12;
        importFill.setLayoutParams(fl);
    }

    private void hideImportProgress() {
        View g = importCard;
        importCard = null;
        if (g != null) g.animate().alpha(0).setDuration(250).withEndAction(() -> root.removeView(g)).start();
    }

    /** Cada imagen, como página nueva al final y con su texto. `jump`: ir a la primera (el primer lote). */
    private void addImportedPages(ArrayList<String> assets, ArrayList<String> texts, boolean jump) {
        addImportedPages(null, assets, texts, jump);
    }

    private void addImportedPages(Ink.Notebook into, ArrayList<String> assets, ArrayList<String> texts, boolean jump) {
        Ink.Notebook target = into != null ? into : notebook;
        boolean beside = target != notebook;
        // Un cuaderno recién creado para el archivo: su hoja en blanco sobra.
        String blank = null;
        if (target.pages.size() == 1 && !assets.isEmpty()) {
            Ink.Page only = store.page(target.pages.get(0));
            if (only != null && only.strokes.isEmpty() && only.items.isEmpty() && only.bgAsset == null) blank = only.id;
        }
        int first = blank != null ? 0 : target.pages.size();
        ArrayList<Ink.Page> made = new ArrayList<>();
        for (int i = 0; i < assets.size(); i++) {
            String a = assets.get(i);
            Ink.Page p = store.addPage(target);
            made.add(p);
            p.bgAsset = a;
            p.bgText = texts.get(i);
            p.background = Ink.PLAIN; p.landscape = false;
            store.savePage(p);
            sync.sendAsset(a);
            sync.sendPage(p);
        }
        String gone = blank;
        if (gone != null && store.deletePage(target, gone)) {
            dirty.removeIf(p -> p.id.equals(gone));
            sync.send("{\"t\":\"delete_page\",\"page\":\"" + blank + "\"}");
        }
        sync.sendNotebook(target);
        if (!beside) {
            loadPages(jump ? first : index);
        } else if (jump || sideBookNb != target) {
            store.saveNotebooks();
            openSideBook(target, 0);
        } else {
            // Las hojas nuevas se suman al libro que ya está abierto al lado.
            sideBookPages.addAll(made);
            ink.invalidate();
        }
    }

    /** Cada diapositiva, como página con su imagen y sitio para escribir alrededor. */
    private void importDeck(Uri uri) {
        Ui.toast(this, "Importando la presentación…");
        save();
        new Thread(() -> {
            ArrayList<String> assets = new ArrayList<>(), texts = new ArrayList<>();
            long deck = 0;
            boolean ok = false;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buf = new byte[1 << 16];
                for (int k; (k = in.read(buf)) > 0; ) bytes.write(buf, 0, k);
                deck = Native.deckOpen(bytes.toByteArray());
                if (deck != 0) {
                    int[] size = new int[2];
                    ok = true;
                    for (int i = 0, n = Native.deckSlides(deck); i < n && ok; i++) {
                        byte[] rgba = Native.deckRender(deck, i, PDF_WIDTH, size);
                        if (rgba == null) {
                            ok = false;
                            break;
                        }
                        Bitmap b = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
                        b.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(rgba));
                        assets.add(store.putAsset(b));
                        b.recycle();
                        String text = Native.deckText(deck, i);
                        texts.add(text == null || text.trim().isEmpty() ? null : text);
                    }
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("SyncTablet", "importar PowerPoint", e);
                ok = false;
            } finally {
                if (deck != 0) Native.deckClose(deck);
            }
            boolean done = ok;
            main.post(() -> {
                if (done) {
                    addImportedPages(assets, texts, true);
                    Ui.toast(this, assets.size() == 1 ? "1 diapositiva importada" : assets.size() + " diapositivas importadas");
                }
                else Ui.toast(this, "No se pudo abrir la presentación");
            });
        }).start();
    }

    private void present() {
        save();
        startActivity(new Intent(this, PresentActivity.class).putExtra("notebook", notebook.id).putExtra("index", index));
    }

    /** Con el motor propio: páginas más fieles y, además, su texto. Falso si no se pudo. */
    private boolean importPdfNative(Uri uri, PdfSink sink) {
        if (!Native.available()) return false;
        long pdf = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            for (int k; (k = in.read(buf)) > 0; ) bytes.write(buf, 0, k);
            pdf = Native.pdfOpen(bytes.toByteArray());
            if (pdf == 0) return false;
            int[] size = new int[2];
            for (int i = 0, n = Native.pdfPages(pdf); i < n; i++) {
                byte[] rgba = Native.pdfRender(pdf, i, PDF_WIDTH, size);
                if (rgba == null) return false;
                Bitmap b = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
                b.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(rgba));
                String asset = store.putAsset(b);
                b.recycle();
                String text = Native.pdfText(pdf, i);
                sink.page(asset, text == null || text.trim().isEmpty() ? null : text, i + 1, n);
            }
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            android.util.Log.w("SyncTablet", "PDF con el motor propio", e);
            return false;
        } finally {
            if (pdf != 0) Native.pdfClose(pdf);
        }
    }

    /** Con lo que trae Android: sin texto. */
    private void importPdfAndroid(Uri uri, PdfSink sink) throws IOException {
        try (ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(uri, "r");
             PdfRenderer pdf = new PdfRenderer(fd)) {
            for (int i = 0, n = pdf.getPageCount(); i < n; i++) {
                try (PdfRenderer.Page page = pdf.openPage(i)) {
                    int w = PDF_WIDTH, h = Math.round(w * page.getHeight() / (float) page.getWidth());
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    b.eraseColor(Color.WHITE);
                    page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    String asset = store.putAsset(b);
                    b.recycle();
                    sink.page(asset, null, i + 1, n);
                }
            }
        }
    }

    private void exportMenu() {
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        // Primero, el formato de la app: la otra persona lo abre en Sync Tablet y lo sigue editando.
        tiles.add(new OptionDock.Tile(glyph(IconView.EXPORT), "Para abrir en Sync Tablet", false, this::shareNotebookFile));
        tiles.add(new OptionDock.Tile(glyph(IconView.PAGES), "PDF: elegir páginas", false, this::exportPdfPicker));
        tiles.add(new OptionDock.Tile(glyph(IconView.FILE), "Cuaderno entero en PDF", false, this::exportPdf));
        tiles.add(new OptionDock.Tile(glyph(IconView.IMAGE), "Esta página como imagen", false, this::exportPng));
        tiles.add(new OptionDock.Tile(glyph(IconView.GRID_DOC), "Textos en Markdown", false, this::exportMarkdown));
        if (Native.available()) tiles.add(new OptionDock.Tile(glyph(IconView.SLIDES), "Cuaderno en PowerPoint", false, this::exportPptx));
        dock.tiles("Compartir o exportar", tiles);
    }

    /**
     * El cuaderno entero en el formato de Sync Tablet («.synctablet»), en
     * Descargas/SyncTablet; y compartirlo (WhatsApp, Drive, Quick Share…). Quien lo
     * recibe lo abre con la app y le sale como cuaderno nuevo, editable.
     */
    private void shareNotebookFile() {
        save();
        Ink.Notebook n = notebook;
        new Thread(() -> {
            String name = NotebookFile.fileName(n);
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream");
                if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SyncTablet");
                Uri uri = getContentResolver().insert(MediaStore.Files.getContentUri("external"), v);
                if (uri == null) throw new IOException("sin acceso a Descargas");
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IOException("sin acceso a Descargas");
                    NotebookFile.write(store, n, out);
                }
                main.post(() -> {
                    Ui.toast(this, "Guardado en Descargas/SyncTablet/" + name);
                    share(uri, "application/octet-stream");
                });
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("SyncTablet", "compartir cuaderno", e);
                main.post(() -> Ui.toast(this, "No se pudo preparar el cuaderno para compartir"));
            }
        }).start();
    }

    /** Una diapositiva por página, con lo escrito encima, en Descargas/SyncTablet. */
    private void exportPptx() {
        save();
        Ui.toast(this, "Creando la presentación…");
        new Thread(() -> {
            PageRenderer renderer = new PageRenderer(this);
            ArrayList<byte[]> jpegs = new ArrayList<>();
            float shape = 0;
            int w = PDF_WIDTH, h = 0;
            try {
                for (String id : notebook.pages) {
                    Ink.Page p = store.page(id);
                    if (p == null) continue;
                    RectF area = renderer.contentRect(p);
                    // La forma de la primera página manda; las demás caben dentro.
                    if (shape == 0) {
                        shape = area.width() / area.height();
                        h = Math.round(w / shape);
                    }
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    b.eraseColor(Color.WHITE);
                    Canvas c = new Canvas(b);
                    float k = Math.min(w / area.width(), h / area.height());
                    c.translate((w - area.width() * k) / 2, (h - area.height() * k) / 2);
                    c.clipRect(0, 0, area.width() * k, area.height() * k);
                    c.scale(k, k);
                    c.translate(-area.left, -area.top);
                    renderer.drawPage(c, p, k, null, null);
                    ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                    b.compress(Bitmap.CompressFormat.JPEG, 88, jpeg);
                    b.recycle();
                    jpegs.add(jpeg.toByteArray());
                }
                byte[] pptx = Native.imagesToPptx(jpegs.toArray(new byte[0][]), w, h);
                if (pptx == null) throw new IOException("sin presentación");
                String name = notebook.title.replaceAll("[\\\\/:*?\"<>|]", " ").trim() + ".pptx";
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, PPTX);
                if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SyncTablet");
                Uri uri = getContentResolver().insert(MediaStore.Files.getContentUri("external"), v);
                if (uri == null) throw new IOException("sin acceso a Descargas");
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(pptx);
                }
                main.post(() -> {
                    Ui.toast(this, "Guardado en Descargas/SyncTablet/" + name);
                    share(uri, PPTX);
                });
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("SyncTablet", "exportar PowerPoint", e);
                main.post(() -> Ui.toast(this, "No se pudo crear la presentación"));
            }
        }).start();
    }

    /** La página que se ve, a 2000 px de ancho, en Imágenes/SyncTablet; y compartirla. */
    private void exportPng() {
        save();
        Ink.Page p = ink.visiblePage();
        if (p == null) return;
        int page = index + 1;
        new Thread(() -> {
            int w = 2000, h = Math.round(w * p.h() / p.w());
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(w / p.w(), w / p.w());
            new PageRenderer(this).drawPage(c, p, w / p.w(), null, null);
            String name = notebook.title.replaceAll("[\\\\/:*?\"<>|]", " ").trim() + " - página " + page + ".png";
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SyncTablet");
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            try (OutputStream out = uri == null ? null : getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IOException("sin acceso a Imágenes");
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (IOException | RuntimeException e) {
                main.post(() -> Ui.toast(this, "No se pudo guardar la imagen"));
                return;
            }
            main.post(() -> {
                Ui.toast(this, "Guardada en Imágenes/SyncTablet");
                share(uri, "image/png");
            });
        }).start();
    }

    /** Todos los cuadros de texto (y hojas de cálculo) del cuaderno, como Markdown. */
    private void exportMarkdown() {
        save();
        StringBuilder md = new StringBuilder("# ").append(notebook.title).append("\n");
        for (int i = 0; i < notebook.pages.size(); i++) {
            Ink.Page p = store.page(notebook.pages.get(i));
            if (p == null || p.items.isEmpty()) continue;
            StringBuilder page = new StringBuilder();
            for (Ink.Item it : p.items) {
                if (it.isTable()) {
                    for (int r = 0; r < it.rows; r++) {
                        page.append('|');
                        for (int c = 0; c < it.cols; c++) {
                            int k = r * it.cols + c;
                            page.append(' ').append(k < it.values.length ? it.values[k].replace("|", "\\|") : "").append(" |");
                        }
                        page.append('\n');
                        if (r == 0) {
                            page.append('|');
                            for (int c = 0; c < it.cols; c++) page.append(" --- |");
                            page.append('\n');
                        }
                    }
                    page.append('\n');
                } else if (!it.isImage() && it.text != null && !it.text.trim().isEmpty()) {
                    page.append(it.text.trim()).append("\n\n");
                }
            }
            if (page.length() > 0) md.append("\n## Página ").append(i + 1).append("\n\n").append(page);
        }
        if (md.indexOf("## ") < 0) {
            Ui.toast(this, "Este cuaderno aún no tiene textos ni tablas");
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/markdown")
                .putExtra(Intent.EXTRA_SUBJECT, notebook.title).putExtra(Intent.EXTRA_TEXT, md.toString());
        startActivity(Intent.createChooser(send, "Compartir los textos"));
    }

    private void share(Uri uri, String type) {
        Intent share = new Intent(Intent.ACTION_SEND).setType(type)
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Compartir"));
    }

    /** Exportar eligiendo páginas (la que se ve, ya marcada como referencia). */
    private void exportPdfPicker() {
        save();
        PdfActivity.open(this, java.util.Collections.singletonList(notebook.id), index);
    }

    /** El cuaderno entero a PDF en Descargas/SyncTablet, y compartirlo. */
    private void exportPdf() {
        save();
        Ui.toast(this, "Creando el PDF…");
        new Thread(() -> {
            PdfDocument doc = new PdfDocument();
            for (int i = 0; i < notebook.pages.size(); i++) {
                Ink.Page p = store.page(notebook.pages.get(i));
                // A4; una hoja acostada sale en A4 apaisado.
                boolean wide = p != null && p.landscape;
                float pw = wide ? 842 : 595, ph = wide ? 595 : 842;
                PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder((int) pw, (int) ph, i + 1).create());
                Canvas c = page.getCanvas();
                if (p != null) {
                    float k = Math.min(pw / p.w(), ph / p.h());
                    c.translate((pw - p.w() * k) / 2, (ph - p.h() * k) / 2);
                    c.scale(k, k);
                    new PageRenderer(this).drawPage(c, p, 1, null, null);
                }
                doc.finishPage(page);
            }
            String name = notebook.title.replaceAll("[\\\\/:*?\"<>|]", " ").trim() + ".pdf";
            Uri uri = null;
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
                if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SyncTablet");
                uri = getContentResolver().insert(MediaStore.Files.getContentUri("external"), v);
                if (uri == null) throw new IOException("sin acceso a Descargas");
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    doc.writeTo(out);
                }
            } catch (IOException | RuntimeException e) {
                main.post(() -> Ui.toast(this, "No se pudo guardar el PDF"));
                return;
            } finally {
                doc.close();
            }
            final Uri done = uri;
            main.post(() -> {
                Ui.toast(this, "Guardado en Descargas/SyncTablet/" + name);
                share(done, "application/pdf");
            });
        }).start();
    }

    private void save() {
        main.removeCallbacks(saver);
        if (dirty.isEmpty()) return;
        for (Ink.Page p : dirty) store.savePage(p);
        dirty.clear();
        notebook.updated = System.currentTimeMillis();
        store.saveNotebooks();
    }

    // ---- InkView.Listener ----

    @Override
    public void onOp(String json) {
        sync.send(json);
    }

    @Override
    public void onEdited(Ink.Page page) {
        dirty.add(page);
        main.removeCallbacks(saver);
        main.postDelayed(saver, 500);
    }

    @Override
    public void onUndoState(boolean canUndo, boolean canRedo) {
        undo.setEnabled(canUndo);
        redo.setEnabled(canRedo);
    }

    @Override
    public void onPageVisible(int i) {
        index = i;
        showTitle();
        markPagesPanel();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (dock.isOpen()) dock.close();
        else if (book != null) closeBook();
        else if (readBar != null) closeReadBar();
        else if (wordMode) exitWordMode();
        else if (designer != null) closeDesigner();
        else super.onBackPressed();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) ink.redrawPages();
    }

    @Override
    public void onPullAddPage() {
        addPage();
        Ui.toast(this, "Página " + notebook.pages.size());
    }

    @Override
    public void onSelection(boolean active) {
        selectionBar.setVisibility(active ? View.VISIBLE : View.GONE);
        editImage.setVisibility(active && ink.selectedImage() != null && Native.available() ? View.VISIBLE : View.GONE);
        editText.setVisibility(active && ink.selectedText() != null ? View.VISIBLE : View.GONE);
        boolean line = active && ink.selectedLine() != null;
        editLine.setVisibility(active && ink.selectedHasVariants() ? View.VISIBLE : View.GONE);
        editFlip.setVisibility(active && ink.selectedFlips() ? View.VISIBLE : View.GONE);
        selectionHint.setText(line ? "Arrastra las puntas · se enganchan a otras figuras" : BOX_HINT);
        refreshTools();
    }

    /** Ctrl+V con teclado (en el PC o con funda de teclado): pega la imagen o el texto copiado. */
    @Override
    public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (keyCode == android.view.KeyEvent.KEYCODE_V && event.isCtrlPressed() && !event.isAltPressed()) {
            android.view.View f = getCurrentFocus();
            if (!(f instanceof EditText)) {
                paste();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    // ---- Modo Word: la barra se vuelve la cinta de Word y se escribe con formato sobre la hoja ----

    private static final int PICK_DOCX = 7, SAVE_DOCX = 8;
    private static final int WORD_BLUE = 0xFF2B579A;
    private boolean wordMode;
    private LinearLayout wordBar;
    private WordKit.Home wordHome;
    private WordKit.Edit wordEdit;
    private Ink.Item wordItem;
    private int wordPage = -1;
    private int toolBeforeWord = InkView.PEN;
    private Object wordBack;
    private final Runnable wordSaver = () -> saveRichEdit(false);
    private final android.view.Choreographer.FrameCallback wordFollow = new android.view.Choreographer.FrameCallback() {
        @Override
        public void doFrame(long t) {
            if (wordItem == null) return;
            followWord();
            flowToNextPage();
            if (wordItem != null) android.view.Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private final WordKit.Target wordTarget = new WordKit.Target() {
        @Override
        public EditText edit() {
            if (wordItem == null) startRichEdit(index, null, WordKit.MARGIN, belowContent(index));
            return wordEdit;
        }

        @Override
        public float basePt() {
            return wordItem != null ? wordItem.size / WordKit.PT : WordKit.BASE_PT;
        }

        @Override
        public void changed() {
            main.removeCallbacks(wordSaver);
            main.postDelayed(wordSaver, 1500);
            if (wordHome != null) wordHome.refresh();
        }
    };

    /** Debajo de lo último escrito en la página (o arriba, en el margen). */
    private float belowContent(int page) {
        Ink.Page p = ink.pageAtIndex(page);
        float y = WordKit.MARGIN;
        if (p == null) return y;
        for (Ink.Item it : p.items) {
            float h = it.isImage() || it.isTable() ? it.h : new PageRenderer(this).textHeight(it);
            y = Math.max(y, it.y + h + 12);
        }
        return Math.min(p.h() - WordKit.MARGIN, y);
    }

    private void toggleWordMode() {
        if (wordMode) exitWordMode();
        else enterWordMode();
    }

    private void enterWordMode() {
        if (wordMode) return;
        wordMode = true;
        dock.close();
        closeDockNow();
        if (designer != null) closeDesigner();
        if (wordBar == null) buildWordBar();
        toolBeforeWord = ink.tool == InkView.TEXT ? InkView.PEN : ink.tool;
        setTool(InkView.TEXT);
        android.view.animation.PathInterpolator ease = new android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f);
        // Las barras de la hoja suben y se desvanecen; la cinta baja en su lugar.
        for (View v : new View[] {bar, palette, barTab, colorsTab, shapeBar}) {
            if (v == null || v.getVisibility() != View.VISIBLE) continue;
            v.animate().cancel();
            v.animate().alpha(0).translationY(-Ui.dp(this, 28)).scaleX(0.97f).setDuration(220).setInterpolator(ease)
                    .withEndAction(() -> v.setVisibility(View.GONE)).start();
        }
        wordBar.setVisibility(View.VISIBLE);
        wordBar.setAlpha(0);
        wordBar.setTranslationY(-Ui.dp(this, 48));
        wordBar.setScaleX(0.96f);
        wordBar.animate().alpha(1).translationY(0).scaleX(1).setStartDelay(110).setDuration(340).setInterpolator(ease).start();
        wordBar.post(() -> ink.topInset = wordBar.getBottom() + Ui.dp(this, 8));
        if (Build.VERSION.SDK_INT >= 33) {
            android.window.OnBackInvokedCallback cb = this::exitWordMode;
            wordBack = cb;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
        }
        hintOnce("wordHint", "Modo Word: toca la hoja donde quieras escribir. «Archivo» abre o guarda un Word");
    }

    private void exitWordMode() {
        if (!wordMode) return;
        saveRichEdit(true);
        wordMode = false;
        if (Build.VERSION.SDK_INT >= 33 && wordBack != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) wordBack);
            wordBack = null;
        }
        android.view.animation.PathInterpolator ease = new android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f);
        wordBar.animate().cancel();
        wordBar.animate().alpha(0).translationY(-Ui.dp(this, 48)).scaleX(0.96f).setStartDelay(0).setDuration(220).setInterpolator(ease)
                .withEndAction(() -> wordBar.setVisibility(View.GONE)).start();
        // Las barras vuelven nuevas (así quedan como estaban, plegadas o no).
        buildBars();
        setTool(toolBeforeWord);
        for (View v : new View[] {bar, palette, barTab, colorsTab}) {
            if (v == null || v.getVisibility() != View.VISIBLE) continue;
            float a = v.getAlpha();
            v.setAlpha(0);
            v.setTranslationY(v.getTranslationY() - Ui.dp(this, 28));
            v.animate().alpha(a).translationYBy(Ui.dp(this, 28)).setStartDelay(90).setDuration(320).setInterpolator(ease).start();
        }
    }

    /** La cinta: barra azul con el título y la pestaña Archivo, Inicio, Insertar, Diseño y Vista. */
    private void buildWordBar() {
        NoteTheme th = new NoteTheme(this);
        wordBar = new LinearLayout(this);
        wordBar.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable card = Ui.round(th.bar, Ui.dp(this, 14));
        wordBar.setBackground(card);
        wordBar.setClipToOutline(true);
        wordBar.setElevation(Ui.dp(this, 10));

        LinearLayout strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackgroundColor(WORD_BLUE);
        strip.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        IconView back = new IconView(this, IconView.BACK, 0xFFFFFFFF, "Salir del modo Word");
        back.setOnClickListener(v -> exitWordMode());
        strip.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        IconView un = new IconView(this, IconView.UNDO, 0xFFFFFFFF, "Deshacer");
        un.setOnClickListener(v -> {
            saveRichEdit(true);
            ink.undo();
        });
        strip.addView(un, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        IconView re = new IconView(this, IconView.REDO, 0xFFFFFFFF, "Rehacer");
        re.setOnClickListener(v -> {
            saveRichEdit(true);
            ink.redo();
        });
        strip.addView(re, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        TextView name = Ui.text(this, notebook.title + "  ·  Modo Word", 14, 0xFFFFFFFF, false);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        strip.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView pen = Ui.text(this, "✎  Volver al lápiz", 13, 0xFFFFFFFF, true);
        pen.setGravity(Gravity.CENTER);
        pen.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        pen.setBackground(Ui.round(0x33FFFFFF, Ui.dp(this, 14)));
        pen.setOnClickListener(v -> exitWordMode());
        strip.addView(pen, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 30)));
        wordBar.addView(strip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 42)));

        Ribbon rb = new Ribbon(this, th, WORD_BLUE);
        rb.fileTab(this::wordFileMenu);
        rb.tab("Inicio");
        wordHome = WordKit.home(rb, this, th, dock, wordTarget);
        rb.tab("Insertar");
        rb.group("Texto").button(IconView.TEXT, "Cuadro de\ntexto", () -> {
            saveRichEdit(true);
            Ui.toast(this, "Toca la hoja donde va el cuadro");
        });
        rb.group("Ilustraciones").button(IconView.IMAGE, "Imágenes", () -> {
            saveRichEdit(true);
            insertMenu();
        }).button(IconView.TABLE, "Tabla", () -> {
            saveRichEdit(true);
            insertMenu();
        });
        rb.group("Páginas").button(IconView.PLUS, "Página en\nblanco", () -> {
            saveRichEdit(true);
            Ink.Page p = store.insertPage(notebook, index + 1, false);
            p.background = Ink.PLAIN; p.landscape = false;
            store.savePage(p);
            sync.sendNotebook(notebook);
            sync.sendPage(p);
            loadPages(index + 1);
            ink.scrollToPage(index, true);
        });
        rb.tab("Diseño");
        rb.group("Fondo de página").button(IconView.PAGE, "En blanco", () -> ink.setBackground(Ink.PLAIN))
                .button(IconView.PAGE, "Renglones", () -> ink.setBackground(Ink.LINES))
                .button(IconView.GRID_DOC, "Cuadrícula", () -> ink.setBackground(Ink.GRID));
        rb.tab("Vista");
        rb.group("Zoom").button(IconView.FIT, "Una\npágina", () -> ink.fitWholePage()).button(IconView.EXPAND, "Ancho de\npágina", () -> ink.fitWidth());
        rb.select(0);
        wordBar.addView(rb.view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int m = Ui.dp(this, 12);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        lp.setMargins(inLeft + m, inTop + m, inRight + m, 0);
        wordBar.setVisibility(View.GONE);
        stage.addView(wordBar, lp);
    }

    private void wordFileMenu() {
        saveRichEdit(true);
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        tiles.add(new OptionDock.Tile(glyph(IconView.IMPORT), "Abrir un Word (.docx) en este cuaderno", false, () -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            startActivityForResult(i, PICK_DOCX);
        }));
        tiles.add(new OptionDock.Tile(glyph(IconView.DOC), "Guardar como Word (.docx)", false, () -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                    .putExtra(Intent.EXTRA_TITLE, notebook.title + ".docx");
            startActivityForResult(i, SAVE_DOCX);
        }));
        tiles.add(new OptionDock.Tile(glyph(IconView.EXPORT), "Exportar (PDF, imagen…)", false, this::exportMenu).stays());
        tiles.add(new OptionDock.Tile(glyph(IconView.BACK), "Salir del modo Word", false, this::exitWordMode));
        dock.tiles("Archivo", tiles);
    }

    /** Abre (o crea) un cuadro con formato encima de la hoja, en su sitio y a su escala. */
    private void startRichEdit(int page, Ink.Item hit, float x, float y) {
        startRichEdit(page, hit, x, y, -1);
    }

    /** `caret` ≥ 0: el cursor va ahí (al seguir en otra hoja); si no, donde se tocó. */
    private void startRichEdit(int page, Ink.Item hit, float x, float y, int caret) {
        saveRichEdit(true);
        Ink.Page p = ink.pageAtIndex(page);
        if (p == null) return;
        Ink.Item it = hit;
        if (it == null) {
            it = new Ink.Item(Ink.newId(), "text");
            // Cerca del margen se pega a él, como en Word.
            if (x < WordKit.MARGIN + 50) x = WordKit.MARGIN;
            it.x = x;
            it.y = Math.max(16, y - 14);
            Ink.Page onPage = ink.pageAtIndex(page);
            it.w = Math.max(240, (onPage != null ? onPage.w() : Ink.W) - WordKit.MARGIN - x);
            it.size = WordKit.BASE_PT * WordKit.PT;
            it.color = 0xFF000000;
            it.rich = "[]";
        }
        wordItem = it;
        wordPage = page;
        if (wordEdit == null) {
            wordEdit = new WordKit.Edit(this);
            wordEdit.setBackground(null);
            wordEdit.setPadding(0, 0, 0, 0);
            wordEdit.setGravity(Gravity.TOP | Gravity.START);
            wordEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            wordEdit.setHorizontallyScrolling(false);
            wordEdit.setPivotX(0);
            wordEdit.setPivotY(0);
            wordEdit.onSelection = () -> {
                if (wordHome != null) wordHome.refresh();
            };
            // La rueda del mouse encima del cuadro mueve la hoja (y pasa a la siguiente), como en Word.
            wordEdit.setOnGenericMotionListener((v, ev) -> {
                if (ev.getActionMasked() != MotionEvent.ACTION_SCROLL) return false;
                MotionEvent on = MotionEvent.obtain(ev);
                on.setLocation(v.getLeft() + v.getTranslationX() + ev.getX() * v.getScaleX(), v.getTop() + v.getTranslationY() + ev.getY() * v.getScaleY());
                boolean used = ink.dispatchGenericMotionEvent(on);
                on.recycle();
                return used;
            });
            wordEdit.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable s) {
                    if (wordItem != null) wordTarget.changed();
                    wordDirty = true;
                    wordRevealUntil = android.os.SystemClock.uptimeMillis() + 250;
                }
            });
        }
        WordKit.Edit e = wordEdit;
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, it.size);
        e.setTextColor(paperDark ? 0xFFE5E7EB : it.color);
        e.setLineSpacing(0, WordKit.LINE_SPACING);
        e.setTypeface(android.graphics.Typeface.SANS_SERIF);
        android.text.SpannableStringBuilder text = it.rich != null ? WordKit.build(it.text, it.rich) : new android.text.SpannableStringBuilder(it.text == null ? "" : it.text);
        if (Build.VERSION.SDK_INT >= 26) e.setJustificationMode(WordKit.justified(text) ? android.text.Layout.JUSTIFICATION_MODE_INTER_WORD : android.text.Layout.JUSTIFICATION_MODE_NONE);
        e.setText(text);
        if (e.getParent() != null) ((ViewGroup) e.getParent()).removeView(e);
        stage.addView(e, stage.indexOfChild(ink) + 1, new FrameLayout.LayoutParams(Math.round(it.w), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        ink.setEditing(it.id);
        wordRevealUntil = android.os.SystemClock.uptimeMillis() + 700;
        followWord();
        final float tapX = x - it.x, tapY = y - it.y;
        final boolean existing = hit != null;
        e.post(() -> {
            int off = caret >= 0 ? caret : existing ? e.getOffsetForPosition(tapX, tapY) : e.length();
            e.setSelection(Math.max(0, Math.min(e.length(), off < 0 ? e.length() : off)));
            e.requestFocus();
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(e, 0);
            if (wordHome != null) wordHome.refresh();
        });
        android.view.Choreographer.getInstance().removeFrameCallback(wordFollow);
        android.view.Choreographer.getInstance().postFrameCallback(wordFollow);
    }

    /** El cuadro de texto (modo Word) que termina más cerca encima de (x, y) en la página, o null. */
    private Ink.Item textAbove(int page, float x, float y) {
        Ink.Page p = ink.pageAtIndex(page);
        if (p == null) return null;
        PageRenderer r = new PageRenderer(this);
        Ink.Item best = null;
        float bestBottom = -1;
        for (Ink.Item it : p.items) {
            if (it.isImage() || it.isTable() || it.rich == null) continue;
            float bottom = it.y + r.textHeight(it);
            if (bottom > y || x < it.x - 60 || x > it.x + it.w + 60) continue;
            if (bottom > bestBottom) {
                best = it;
                bestBottom = bottom;
            }
        }
        // Que no haya otra cosa (tabla, imagen) entre el texto y el toque.
        if (best != null) {
            for (Ink.Item it : p.items) {
                if (it == best || !(it.isImage() || it.isTable())) continue;
                if (it.y >= bestBottom && it.y < y && x >= it.x && x <= it.x + it.w) return null;
            }
        }
        return best;
    }

    /**
     * Hasta cuándo la hoja sigue al cursor: un momento al abrir el cuadro (sale el
     * teclado) y al escribir. Mientras tanto no: así la rueda, el dedo o una
     * selección con el mouse mueven la hoja libremente, como en WordCraft.
     */
    private long wordRevealUntil;

    /** El cuadro sigue a la hoja al moverla o hacer zoom, y la hoja sube si el teclado lo taparía. */
    private void followWord() {
        if (wordItem == null || wordEdit == null) return;
        float k = ink.viewScale();
        float[] at = ink.toScreen(wordPage, wordItem.x, wordItem.y);
        wordEdit.setScaleX(k);
        wordEdit.setScaleY(k);
        wordEdit.setTranslationX(at[0]);
        wordEdit.setTranslationY(at[1]);
        android.text.Layout l = wordEdit.getLayout();
        if (l == null || !wordEdit.hasFocus() || android.os.SystemClock.uptimeMillis() > wordRevealUntil) return;
        int line = l.getLineForOffset(Math.max(0, wordEdit.getSelectionEnd()));
        float caretBottom = at[1] + l.getLineBottom(line) * k, caretTop = at[1] + l.getLineTop(line) * k;
        int ime = 0;
        if (Build.VERSION.SDK_INT >= 30 && root.getRootWindowInsets() != null) {
            ime = root.getRootWindowInsets().getInsets(android.view.WindowInsets.Type.ime()).bottom;
        }
        float visibleBottom = stage.getHeight() - Math.max(ime, inBottom) - Ui.dp(this, 24);
        float visibleTop = wordBar != null && wordBar.getVisibility() == View.VISIBLE ? wordBar.getBottom() + Ui.dp(this, 8) : inTop;
        if (caretBottom > visibleBottom) ink.panBy(0, visibleBottom - caretBottom);
        else if (caretTop < visibleTop && caretBottom - caretTop < visibleBottom - visibleTop) ink.panBy(0, visibleTop - caretTop);
    }

    /** Hubo cambios en el cuadro desde la última vez que se miró si cabe en la hoja. */
    private boolean wordDirty;

    /**
     * Como en Word: lo que ya no cabe en la hoja (bajo el margen de abajo) sigue
     * arriba en la siguiente, que se crea si no hay; el cursor se va con el texto.
     */
    private void flowToNextPage() {
        if (!wordDirty || wordItem == null || wordEdit == null || !wordEdit.hasFocus()) return;
        android.text.Layout l = wordEdit.getLayout();
        if (l == null || wordEdit.isLayoutRequested()) return;
        wordDirty = false;
        Ink.Page wp = ink.pageAtIndex(wordPage);
        float limit = (wp != null ? wp.h() : Ink.H) - WordKit.MARGIN - wordItem.y;
        if (l.getHeight() <= limit || l.getLineCount() < 2) return;
        int line = 0;
        while (line < l.getLineCount() && l.getLineBottom(line) <= limit) line++;
        if (line == 0 || line >= l.getLineCount()) return;
        android.text.Editable e = wordEdit.getText();
        int cut = l.getLineStart(line), caret = wordEdit.getSelectionEnd();
        if (cut <= 0 || cut >= e.length()) return;
        android.text.SpannableStringBuilder rest = new android.text.SpannableStringBuilder(e.subSequence(cut, e.length()));
        Ink.Item from = wordItem;
        int page = wordPage;
        e.delete(cut, e.length());
        // Si se cortó en un salto de párrafo, ese salto ya no hace falta al final de la hoja.
        if (e.length() > 0 && e.charAt(e.length() - 1) == '\n') e.delete(e.length() - 1, e.length());
        saveRichEdit(true);
        int next = page + 1;
        if (ink.pageAtIndex(next) == null || next >= notebook.pages.size()) {
            Ink.Page here = ink.pageAtIndex(page);
            Ink.Page p = store.insertPage(notebook, next, false);
            p.background = here != null ? here.background : Ink.PLAIN;
            store.savePage(p);
            sync.sendNotebook(notebook);
            sync.sendPage(p);
            loadPages(page);
        }
        Ink.Page to = ink.pageAtIndex(next);
        if (to == null) return;
        // Si arriba de la siguiente ya hay texto con formato, lo que baja va delante.
        Ink.Item head = null;
        for (Ink.Item it : to.items) {
            if (it.isImage() || it.isTable() || it.rich == null || it.y > WordKit.MARGIN + 40) continue;
            if (head == null || it.y < head.y) head = it;
        }
        android.text.SpannableStringBuilder text = rest;
        if (head != null) {
            if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') text.append('\n');
            text.append(WordKit.build(head.text, head.rich));
        } else {
            head = new Ink.Item(Ink.newId(), "text");
            head.x = from.x;
            head.y = WordKit.MARGIN;
            head.w = from.w;
            head.size = from.size;
            head.color = from.color;
        }
        ink.putRich(next, head, text.toString(), WordKit.spans(text).toString());
        if (caret >= cut) {
            startRichEdit(next, head, head.x, head.y, Math.max(0, caret - cut));
        } else {
            startRichEdit(page, from, from.x, from.y, Math.min(caret, e.length()));
        }
    }

    /** Guarda lo escrito en el cuadro; `close`: además lo cierra y se ve ya pintado en la hoja. */
    private void saveRichEdit(boolean close) {
        main.removeCallbacks(wordSaver);
        if (wordItem == null || wordEdit == null) return;
        android.text.Editable e = wordEdit.getText();
        Ink.Item it = wordItem;
        ink.putRich(wordPage, it, e.toString(), WordKit.spans(e).toString());
        if (!close) return;
        wordItem = null;
        android.view.Choreographer.getInstance().removeFrameCallback(wordFollow);
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(wordEdit.getWindowToken(), 0);
        wordEdit.clearFocus();
        stage.removeView(wordEdit);
        ink.setEditing(null);
        wordPage = -1;
    }

    /** Un Word en este cuaderno: su texto con formato, repartido en páginas en blanco como en Word. */
    private void importWordHere(Uri uri) {
        Ui.toast(this, "Abriendo el Word…");
        new Thread(() -> {
            String html = null;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[1 << 16];
                for (int k; (k = in.read(buf)) > 0; ) bytes.write(buf, 0, k);
                if (Native.available()) html = Native.docxToHtml(bytes.toByteArray());
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError | UnsatisfiedLinkError e) {
                android.util.Log.w("SyncTablet", "abrir Word en el cuaderno", e);
            }
            String got = html;
            main.post(() -> {
                if (got == null) {
                    Ui.toast(this, "No se pudo leer ese Word");
                    return;
                }
                placeWord(DocActivity.fromHtml(this, Ink.newId(), got));
            });
        }, "word").start();
    }

    private void placeWord(android.text.Spanned doc) {
        saveRichEdit(true);
        android.text.SpannableStringBuilder all = new android.text.SpannableStringBuilder(doc);
        // Tablas como texto con tabuladores; las imágenes se quedan fuera (se ponen aparte en la hoja).
        int images = 0;
        for (DocActivity.TableSpan ts : all.getSpans(0, all.length(), DocActivity.TableSpan.class)) {
            int st = all.getSpanStart(ts), en = all.getSpanEnd(ts);
            all.removeSpan(ts);
            all.replace(st, en, ts.plainText());
        }
        for (android.text.style.ImageSpan im : all.getSpans(0, all.length(), android.text.style.ImageSpan.class)) {
            int st = all.getSpanStart(im), en = all.getSpanEnd(im);
            all.removeSpan(im);
            all.delete(st, en);
            images++;
        }
        float base = WordKit.BASE_PT * WordKit.PT, width = Ink.W - 2 * WordKit.MARGIN, height = Ink.H - 2 * WordKit.MARGIN;
        android.text.TextPaint tp = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        tp.setTextSize(base);
        android.text.StaticLayout layout = android.text.StaticLayout.Builder.obtain(all, 0, all.length(), tp, (int) width)
                .setLineSpacing(0, WordKit.LINE_SPACING).build();
        ArrayList<CharSequence> chunks = new ArrayList<>();
        int start = 0, firstLine = 0;
        float top = 0;
        for (int line = 0; line < layout.getLineCount(); line++) {
            if (layout.getLineBottom(line) - top > height && line > firstLine) {
                int cut = layout.getLineStart(line);
                chunks.add(all.subSequence(start, cut));
                start = cut;
                firstLine = line;
                top = layout.getLineTop(line);
            }
        }
        if (start < all.length() || chunks.isEmpty()) chunks.add(all.subSequence(start, all.length()));
        // La primera va en la página que se ve si está vacía; las demás, detrás.
        Ink.Page here = ink.pageAtIndex(index);
        boolean reuse = here != null && here.strokes.isEmpty() && here.items.isEmpty();
        int at = reuse ? index : index + 1, first = at;
        for (CharSequence chunk : chunks) {
            Ink.Page p;
            if (reuse && at == index) {
                p = here;
                p.background = Ink.PLAIN; p.landscape = false;
                p.items.add(wordBox(chunk, base, width));
                p.version++;
                store.savePage(p);
            } else {
                p = store.insertPage(notebook, at, false);
                p.background = Ink.PLAIN; p.landscape = false;
                p.items.add(wordBox(chunk, base, width));
                store.savePage(p);
            }
            sync.sendPage(p);
            at++;
        }
        sync.sendNotebook(notebook);
        loadPages(first);
        ink.scrollToPage(first, true);
        enterWordMode();
        Ui.toast(this, chunks.size() == 1 ? "Word abierto: toca el texto para editarlo" : "Word abierto en " + chunks.size() + " páginas: toca el texto para editarlo"
                + (images > 0 ? " (" + images + " imagen" + (images == 1 ? "" : "es") + " no se trajo)" : ""));
    }

    private static Ink.Item wordBox(CharSequence chunk, float base, float width) {
        Ink.Item it = new Ink.Item(Ink.newId(), "text");
        it.x = WordKit.MARGIN;
        it.y = WordKit.MARGIN;
        it.w = width;
        it.size = base;
        it.color = 0xFF000000;
        android.text.Spanned sp = chunk instanceof android.text.Spanned ? (android.text.Spanned) chunk : new android.text.SpannableString(chunk);
        it.text = chunk.toString();
        it.rich = WordKit.spans(sp).toString();
        return it;
    }

    private static final String TABLE_MARK = "[[TABLA-SYNC]]";

    /** Una hoja de cálculo de la página como tabla de Word: lo que se ve (ya calculado), la primera fila en negrita. */
    private static String tableHtml(Ink.Item it) {
        StringBuilder b = new StringBuilder("<table style=\"border-collapse:collapse\">");
        for (int r = 0; r < it.rows; r++) {
            b.append("<tr>");
            for (int c = 0; c < it.cols; c++) {
                int k = r * it.cols + c;
                String v = k < it.values.length && it.values[k] != null ? it.values[k] : "";
                String tag = r == 0 ? "th" : "td";
                b.append('<').append(tag).append(" style=\"border:1px solid #999;padding:4px 6px\">")
                        .append(v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")).append("</").append(tag).append('>');
            }
            b.append("</tr>");
        }
        return b.append("</table>").toString();
    }

    /** Todo el texto del cuaderno, en orden de páginas y de arriba abajo, como un Word. */
    private void saveWordTo(Uri uri) {
        saveRichEdit(true);
        float base = WordKit.BASE_PT * WordKit.PT;
        android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder();
        // Las hojas de cálculo van al Word como tablas de verdad (se ponen al final, en el HTML).
        ArrayList<String> tables = new ArrayList<>();
        for (int i = 0; i < ink.pageCount(); i++) {
            Ink.Page p = ink.pageAtIndex(i);
            // Las etiquetas de los componentes (R1, 10 kΩ…) son del dibujo, no del texto.
            java.util.HashSet<String> labels = new java.util.HashSet<>();
            for (Ink.Stroke st : p.strokes) if (st.shape != null && st.shape.label != null) labels.add(st.shape.label);
            ArrayList<Ink.Item> texts = new ArrayList<>();
            for (Ink.Item it : p.items) {
                if (it.isTable() && it.rows > 0 && it.cols > 0) texts.add(it);
                else if (!it.isImage() && !it.isTable() && it.text != null && !it.text.trim().isEmpty() && !labels.contains(it.id)) texts.add(it);
            }
            texts.sort((a, b) -> Float.compare(a.y, b.y));
            for (Ink.Item it : texts) {
                if (it.isTable()) {
                    tables.add(tableHtml(it));
                    if (out.length() > 0) out.append('\n');
                    out.append(TABLE_MARK);
                    continue;
                }
                android.text.SpannableStringBuilder one = it.rich != null ? WordKit.build(it.text, it.rich) : new android.text.SpannableStringBuilder(it.text);
                for (WordKit.Justify j : one.getSpans(0, one.length(), WordKit.Justify.class)) one.removeSpan(j);
                float k = it.size / base;
                if (Math.abs(k - 1) > 0.03f) one.setSpan(new android.text.style.RelativeSizeSpan(k), 0, one.length(), android.text.Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
                if (it.rich == null && (it.color & 0xFFFFFF) != 0) one.setSpan(new android.text.style.ForegroundColorSpan(it.color), 0, one.length(), android.text.Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
                // Cerrados: si no, el rojo o el tamaño de un cuadro se estirarían al siguiente.
                for (Object sp : one.getSpans(0, one.length(), Object.class)) {
                    int flags = one.getSpanFlags(sp);
                    if ((flags & android.text.Spanned.SPAN_POINT_MARK_MASK) == android.text.Spanned.SPAN_PARAGRAPH) continue;
                    int st = one.getSpanStart(sp), en = one.getSpanEnd(sp);
                    one.removeSpan(sp);
                    if (en > st) one.setSpan(sp, st, en, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (out.length() > 0) out.append('\n');
                out.append(one);
            }
        }
        if (out.length() == 0) {
            Ui.toast(this, "No hay texto ni tablas en el cuaderno");
            return;
        }
        // El Word cuenta los tamaños sobre 12 pt; aquí la letra normal es de 11, como en Word.
        // Sin anidar tamaños (el Word se queda con uno solo): cada tamaño se pasa a 12 pt y el resto va a 11.
        float to12 = WordKit.BASE_PT / 12f;
        android.text.style.RelativeSizeSpan[] sizes = out.getSpans(0, out.length(), android.text.style.RelativeSizeSpan.class);
        boolean[] sized = new boolean[out.length()];
        for (android.text.style.RelativeSizeSpan sp : sizes) {
            int st = out.getSpanStart(sp), en = out.getSpanEnd(sp);
            out.removeSpan(sp);
            out.setSpan(new android.text.style.RelativeSizeSpan(sp.getSizeChange() * to12), st, en, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            for (int i = st; i < en; i++) sized[i] = true;
        }
        for (int i = 0; i < sized.length; ) {
            if (sized[i]) { i++; continue; }
            int j = i;
            while (j < sized.length && !sized[j]) j++;
            out.setSpan(new android.text.style.RelativeSizeSpan(to12), i, j, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            i = j;
        }
        String h = android.text.Html.toHtml(out, android.text.Html.TO_HTML_PARAGRAPH_LINES_INDIVIDUAL).replace("\u200B", "");
        for (String table : tables) {
            int i = h.indexOf(TABLE_MARK);
            if (i < 0) break;
            int ps = h.lastIndexOf("<p", i), pe = h.indexOf("</p>", i);
            if (ps >= 0 && pe > i && !h.substring(ps, i).contains("</p>")) h = h.substring(0, ps) + table + h.substring(pe + 4);
            else h = h.substring(0, i) + table + h.substring(i + TABLE_MARK.length());
        }
        String html = h;
        new Thread(() -> {
            boolean ok = false;
            try {
                byte[] docx = Native.available() ? Native.htmlToDocx(html) : null;
                if (docx != null) {
                    try (java.io.OutputStream o = getContentResolver().openOutputStream(uri, "wt")) {
                        o.write(docx);
                        ok = true;
                    }
                }
            } catch (java.io.IOException | RuntimeException | UnsatisfiedLinkError e) {
                android.util.Log.w("SyncTablet", "guardar Word", e);
            }
            boolean done = ok;
            main.post(() -> Ui.toast(this, done ? "Guardado como Word" : "No se pudo crear el Word"));
        }, "word").start();
    }

    // ---- SyncClient.Listener ----

    /** Otro aparato cambió este cuaderno: páginas nuevas o quitadas se ven al momento. */
    @Override
    public void onRemote(String notebookId) {
        if (notebookId == null || !notebookId.equals(notebook.id)) return;
        if (store.notebook(notebook.id) == null) {
            Ui.toast(this, "Este cuaderno se tiró desde otro aparato");
            finish();
            return;
        }
        if (ink.pageCount() != notebook.pages.size() || !ink.hasPagesInOrder(notebook.pages)) loadPages(index);
    }

    @Override
    public void onStatus(boolean connected, String where) {
        dot.setBackground(Ui.round(connected ? 0xFF10B981 : fg & 0xFFFFFF | 0x55000000, Ui.dp(this, 5)));
        dot.setContentDescription(connected ? "Conectado al PC (" + where + ")" : "Sin conexión al PC");
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) Clip.check(this);
        if (focus) Ui.applyFullscreen(this);
    }
}

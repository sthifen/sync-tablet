package dev.synctablet;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * El formato propio de Sync Tablet para pasar un cuaderno a otra persona: un
 * archivo «.synctablet» (un zip) con el cuaderno, sus páginas y sus imágenes.
 * Quien lo abre recibe una copia con ids nuevos: nunca pisa un cuaderno suyo,
 * aunque lo abra dos veces.
 *
 *   synctablet.json      {"format":"synctablet-notebook","version":1}
 *   notebook.json        el cuaderno (título, color, orden de las páginas)
 *   pages/<id>.json      cada página
 *   assets/<id>.jpg      las fotos y fondos que usan las páginas
 */
final class NotebookFile {
    static final String EXT = ".synctablet";
    static final String MIME = "application/vnd.synctablet";
    private static final String FORMAT = "synctablet-notebook";
    private static final int VERSION = 1;
    /** Un archivo de cuaderno no debería pasar de esto; protege de zips tramposos. */
    private static final long MAX_ENTRY = 64L << 20, MAX_TOTAL = 512L << 20;

    private NotebookFile() {
    }

    /** Nombre de archivo para el cuaderno: «Cálculo.synctablet». */
    static String fileName(Ink.Notebook n) {
        String t = n.title == null ? "" : n.title.replaceAll("[\\\\/:*?\"<>|\\n]", " ").trim();
        return (t.isEmpty() ? "Cuaderno" : t) + EXT;
    }

    static void write(Store store, Ink.Notebook n, OutputStream out) throws IOException {
        ZipOutputStream zip = new ZipOutputStream(out);
        try {
            put(zip, "synctablet.json", new JSONObject().put("format", FORMAT).put("version", VERSION).toString());
            put(zip, "notebook.json", n.toJsonObject().toString());
        } catch (JSONException e) {
            throw new IOException(e);
        }
        LinkedHashSet<String> assets = new LinkedHashSet<>();
        for (String id : new ArrayList<>(n.pages)) {
            Ink.Page p = store.page(id);
            if (p == null) continue;
            put(zip, "pages/" + id + ".json", p.toJson());
            if (p.bgAsset != null) assets.add(p.bgAsset);
            for (Ink.Item it : p.items) if (it.asset != null) assets.add(it.asset);
        }
        for (String a : assets) {
            File f = store.assetFile(a);
            if (!f.isFile() || !safeId(a)) continue;
            zip.putNextEntry(new ZipEntry("assets/" + a + ".jpg"));
            zip.write(Files.readAllBytes(f.toPath()));
            zip.closeEntry();
        }
        zip.finish();
    }

    /** Lee un «.synctablet» y lo añade como cuaderno nuevo. Lanza IOException si no es uno. */
    static Ink.Notebook read(Store store, InputStream in) throws IOException {
        String meta = null, nbJson = null;
        HashMap<String, String> pages = new HashMap<>();
        HashMap<String, byte[]> assets = new HashMap<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                String name = e.getName();
                if (e.isDirectory()) continue;
                byte[] data = readEntry(zip);
                total += data.length;
                if (total > MAX_TOTAL) throw new IOException("archivo demasiado grande");
                if (name.equals("synctablet.json")) meta = utf8(data);
                else if (name.equals("notebook.json")) nbJson = utf8(data);
                else if (name.startsWith("pages/") && name.endsWith(".json")) pages.put(name.substring(6, name.length() - 5), utf8(data));
                else if (name.startsWith("assets/") && name.endsWith(".jpg")) {
                    String id = name.substring(7, name.length() - 4);
                    if (safeId(id)) assets.put(id, data);
                }
            }
        }
        if (meta == null || nbJson == null) throw new IOException("no es un cuaderno de Sync Tablet");
        try {
            JSONObject m = new JSONObject(meta);
            if (!FORMAT.equals(m.optString("format"))) throw new IOException("no es un cuaderno de Sync Tablet");
            if (m.optInt("version", 1) > VERSION) throw new IOException("lo hizo una versión más nueva de Sync Tablet: actualiza la app");
            Ink.Notebook src = Ink.Notebook.fromJson(new JSONObject(nbJson));
            // Copia con ids nuevos: el cuaderno y cada página.
            Ink.Notebook n = new Ink.Notebook(Ink.newId(), src.title, src.color);
            ArrayList<Ink.Page> made = new ArrayList<>();
            for (String old : src.pages) {
                String json = pages.get(old);
                Ink.Page p = new Ink.Page(Ink.newId(), n.id);
                if (json != null) p.copyFrom(Ink.Page.fromJson(json));
                n.pages.add(p.id);
                if (src.right.contains(old)) n.right.add(p.id);
                made.add(p);
            }
            if (made.isEmpty()) {
                Ink.Page p = new Ink.Page(Ink.newId(), n.id);
                n.pages.add(p.id);
                made.add(p);
            }
            for (java.util.Map.Entry<String, byte[]> a : assets.entrySet()) {
                File f = store.assetFile(a.getKey());
                if (!f.isFile()) Files.write(f.toPath(), a.getValue());
            }
            store.adoptNotebook(n, made);
            return n;
        } catch (JSONException e) {
            throw new IOException("el archivo está dañado", e);
        }
    }

    /** Ids de imagen: letras, números, - y _ (nada de «../»). */
    private static boolean safeId(String id) {
        return id != null && !id.isEmpty() && id.length() < 100 && id.matches("[A-Za-z0-9_-]+");
    }

    private static void put(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static byte[] readEntry(ZipInputStream zip) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int r; (r = zip.read(buf)) > 0; ) {
            b.write(buf, 0, r);
            if (b.size() > MAX_ENTRY) throw new IOException("archivo demasiado grande");
        }
        return b.toByteArray();
    }

    private static String utf8(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }
}

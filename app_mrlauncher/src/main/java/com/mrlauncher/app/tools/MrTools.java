package com.mrlauncher.app.tools;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

public final class MrTools {
    public static final String PACK = "MrLowGfx.zip";

    /** level 50..100: how far each pixel moves toward the texture's average color */
    public static void buildPack(File jar, File gameDir, int level) throws IOException {
        File out = new File(gameDir, "resourcepacks/" + PACK);
        out.getParentFile().mkdirs();
        boolean legacy = false;
        int count = 0;
        try (ZipFile in = new ZipFile(jar); ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out))) {
            entry(zip, "pack.mcmeta", "{\"pack\":{\"pack_format\":15,\"description\":\"MR Low Graphics\"}}");
            for (ZipEntry e : Collections.list(in.entries())) {
                String n = e.getName();
                boolean old = n.startsWith("assets/minecraft/textures/blocks/");
                if (!n.endsWith(".png") || !(old || n.startsWith("assets/minecraft/textures/block/"))) continue;
                Bitmap src;
                try (InputStream s = in.getInputStream(e)) { src = BitmapFactory.decodeStream(s); }
                if (src == null) continue;
                zip.putNextEntry(new ZipEntry(n));
                flatten(src, level / 100f).compress(Bitmap.CompressFormat.PNG, 100, zip);
                zip.closeEntry();
                legacy |= old;
                count++;
            }
        }
        if (count == 0) {
            out.delete();
            throw new IOException("Tekstur blok tidak ditemukan. Pilih versi vanilla.");
        }
        applyOptions(gameDir, legacy);
    }

    private static Bitmap flatten(Bitmap src, float t) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        long r = 0, g = 0, b = 0, n = 0;
        for (int p : px) {
            if (p >>> 24 == 0) continue;
            r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; n++;
        }
        if (n > 0) {
            r /= n; g /= n; b /= n;
            for (int i = 0; i < px.length; i++) {
                int p = px[i];
                px[i] = (p & 0xff000000) | mix((p >> 16) & 255, r, t) << 16
                        | mix((p >> 8) & 255, g, t) << 8 | mix(p & 255, b, t);
            }
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    private static int mix(int from, long to, float t) {
        return Math.round(from + (to - from) * t);
    }

    public static Map<String, String> readOptions(File gameDir) throws IOException {
        Map<String, String> map = new LinkedHashMap<>();
        File f = new File(gameDir, "options.txt");
        if (!f.exists()) return map;
        for (String line : org.apache.commons.io.FileUtils.readLines(f, StandardCharsets.UTF_8)) {
            int i = line.indexOf(':');
            if (i > 0) map.put(line.substring(0, i), line.substring(i + 1));
        }
        return map;
    }

    public static void writeOptions(File gameDir, Map<String, String> map) throws IOException {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, String> e : map.entrySet()) lines.add(e.getKey() + ":" + e.getValue());
        org.apache.commons.io.FileUtils.writeLines(new File(gameDir, "options.txt"), "UTF-8", lines);
    }

    private static void applyOptions(File gameDir, boolean legacy) throws IOException {
        Map<String, String> o = readOptions(gameDir);
        o.put("graphicsMode", "0");
        o.put("fancyGraphics", "false");
        o.put("ao", legacy ? "0" : "false");
        o.put("renderClouds", "false");
        o.put("particles", "2");
        o.put("mipmapLevels", "0");
        o.put("entityShadows", "false");
        String name = "\"" + (legacy ? "" : "file/") + PACK + "\"";
        String packs = o.containsKey("resourcePacks") ? o.get("resourcePacks") : legacy ? "[]" : "[\"vanilla\"]";
        if (!packs.contains(name)) {
            String body = packs.substring(0, packs.length() - 1);
            packs = body + (body.length() > 1 ? "," : "") + name + "]";
        }
        o.put("resourcePacks", packs);
        writeOptions(gameDir, o);
    }

    public static void backup(File root, OutputStream out) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (String n : new String[]{"saves", "config", "resourcepacks", "options.txt"})
                add(zip, new File(root, n), n);
        }
    }

    private static void add(ZipOutputStream zip, File f, String name) throws IOException {
        if (f.isDirectory()) {
            File[] list = f.listFiles();
            if (list != null) for (File c : list) add(zip, c, name + "/" + c.getName());
        } else if (f.isFile()) {
            zip.putNextEntry(new ZipEntry(name));
            org.apache.commons.io.FileUtils.copyFile(f, zip);
            zip.closeEntry();
        }
    }

    public static void restore(File root, InputStream in) throws IOException {
        String base = root.getCanonicalPath() + File.separator;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                File f = new File(root, e.getName());
                if (!f.getCanonicalPath().startsWith(base)) throw new IOException("Zip tidak aman");
                if (e.isDirectory()) continue;
                f.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(f)) {
                    org.apache.commons.io.IOUtils.copy(zip, o);
                }
            }
        }
    }

    static void entry(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}

package com.mrlauncher.app.prefs.screens;

import android.app.ActivityManager;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.os.StatFs;
import android.widget.*;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts.*;
import androidx.appcompat.app.AlertDialog;

import com.kdt.mcgui.ProgressLayout;
import com.mrlauncher.app.MrLauncherApplication;
import com.mrlauncher.app.R;
import com.mrlauncher.app.Tools;
import com.mrlauncher.app.instances.Instance;
import com.mrlauncher.app.instances.Instances;
import com.mrlauncher.app.prefs.LauncherPreferences;
import com.mrlauncher.app.tools.LuaScript;
import com.mrlauncher.app.tools.MrTools;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;

import java.io.*;
import java.util.*;

import androidx.core.util.Consumer;

public class LauncherPreferenceToolsFragment extends LauncherPreferenceFragment {
    private interface Job { void run() throws Exception; }

    private final ActivityResultLauncher<String> mBackup = registerForActivityResult(
            new CreateDocument(), uri -> {
                if (uri == null) return;
                File dir = gameDir();
                ContentResolver cr = requireContext().getContentResolver();
                work(() -> MrTools.backup(dir, cr.openOutputStream(uri)), "Backup selesai");
            });

    private final ActivityResultLauncher<String[]> mRestore = registerForActivityResult(
            new OpenDocument(), uri -> {
                if (uri == null) return;
                File dir = gameDir();
                ContentResolver cr = requireContext().getContentResolver();
                confirm("File dengan nama sama akan ditimpa. Lanjutkan?",
                        () -> work(() -> MrTools.restore(dir, cr.openInputStream(uri)), "Restore selesai"));
            });

    private final ActivityResultLauncher<String[]> mScript = registerForActivityResult(
            new OpenDocument(), uri -> {
                if (uri == null) return;
                try (InputStream in = requireContext().getContentResolver().openInputStream(uri)) {
                    editScript(IOUtils.toString(in, "UTF-8"));
                } catch (IOException e) {
                    toast(e.getMessage());
                }
            });

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        addPreferencesFromResource(R.xml.pref_tools);
        click("mr_graphics", this::graphics);
        click("mr_backup", () -> mBackup.launch("mr-backup.zip"));
        click("mr_restore", () -> mRestore.launch(new String[]{"*/*"}));
        click("mr_script", () -> new AlertDialog.Builder(requireContext()).setTitle("Script Lua")
                .setItems(new String[]{"Upload file", "Tempel teks"}, (d, i) -> {
                    if (i == 0) mScript.launch(new String[]{"*/*"});
                    else editScript("");
                }).show());
        click("mr_performance", this::performance);
        click("mr_clear", this::clearData);
    }

    private void click(String key, Runnable action) {
        requirePreference(key).setOnPreferenceClickListener(p -> {
            if (!ProgressLayout.ensureNoOngoingTasks(getContext())) return true;
            if (gameDir() == null) toast("Pilih instance dulu");
            else action.run();
            return true;
        });
    }

    private File gameDir() {
        Instance i = Instances.loadSelectedInstance();
        return i == null ? null : i.getGameDirectory();
    }

    private void toast(String text) {
        Context c = getContext();
        if (c != null) Toast.makeText(c, text, Toast.LENGTH_LONG).show();
    }

    private void confirm(String message, Runnable ok) {
        new AlertDialog.Builder(requireContext()).setMessage(message)
                .setPositiveButton(android.R.string.ok, (d, w) -> ok.run())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void work(Job job, String done) {
        MrLauncherApplication.sExecutorService.submit(() -> {
            String message = done;
            try {
                job.run();
            } catch (Throwable e) {
                message = "Gagal: " + e.getMessage();
            }
            String result = message;
            Tools.runOnUiThread(() -> toast(result));
        });
    }

    private void pick(String title, File[] files, String empty, Consumer<File> chosen) {
        if (files == null || files.length == 0) {
            toast(empty);
            return;
        }
        String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) names[i] = files[i].getName();
        new AlertDialog.Builder(requireContext()).setTitle(title)
                .setItems(names, (d, i) -> chosen.accept(files[i])).show();
    }

    private void graphics() {
        SeekBar bar = new SeekBar(requireContext());
        bar.setMax(50);
        bar.setProgress(50);
        TextView label = new TextView(requireContext());
        label.setText("Level: 100%");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { label.setText("Level: " + (p + 50) + "%"); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 20, 40, 0);
        box.addView(label);
        box.addView(bar);
        new AlertDialog.Builder(requireContext()).setTitle("Grafik super low").setView(box)
                .setPositiveButton("Terapkan", (d, w) -> {
                    int level = bar.getProgress() + 50;
                    File dir = gameDir();
                    File[] versions = new File(Tools.DIR_HOME_VERSION)
                            .listFiles(f -> new File(f, f.getName() + ".jar").length() > 0);
                    pick("Ambil tekstur dari versi", versions, "Jalankan game sekali dulu", v -> {
                        toast("Memproses tekstur...");
                        work(() -> MrTools.buildPack(new File(v, v.getName() + ".jar"), dir, level), "Grafik diterapkan");
                    });
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void editScript(String code) {
        EditText text = new EditText(requireContext());
        text.setText(code);
        text.setHint("fly(true)\ntime(\"day\")\ngive(\"diamond\", 5)");
        text.setMinLines(6);
        text.setMaxLines(12);
        new AlertDialog.Builder(requireContext()).setTitle("Script Lua").setView(text)
                .setPositiveButton("Jalankan", (d, w) -> new AlertDialog.Builder(requireContext())
                        .setTitle("Peringatan")
                        .setMessage("Script bisa mengubah atau merusak world, jadi backup dulu. Di server online, "
                                + "perintah hanya berjalan jika Anda punya izin (OP), dan memakainya tanpa izin admin bisa kena ban.")
                        .setPositiveButton("World saya", (d2, w2) -> execute(text.getText().toString(), false))
                        .setNeutralButton("Server online", (d2, w2) -> execute(text.getText().toString(), true))
                        .setNegativeButton(android.R.string.cancel, null).show())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void execute(String code, boolean online) {
        File saves = new File(gameDir(), "saves");
        MrLauncherApplication.sExecutorService.submit(() -> {
            try {
                LuaScript s = LuaScript.run(code);
                Tools.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    if (online) {
                        String[] cmds = s.once.toArray(new String[0]);
                        new AlertDialog.Builder(requireContext()).setTitle("Ketuk untuk salin, lalu tempel di chat")
                                .setItems(cmds, (d, i) -> ((ClipboardManager) requireContext()
                                        .getSystemService(Context.CLIPBOARD_SERVICE))
                                        .setPrimaryClip(ClipData.newPlainText("cmd", "/" + cmds[i])))
                                .show();
                    } else {
                        pick("Pilih world", saves.listFiles(File::isDirectory), "Belum ada world",
                                world -> work(() -> s.writeDatapack(world), "Script dipasang. Buka ulang world."));
                    }
                });
            } catch (Throwable e) {
                Tools.runOnUiThread(() -> toast("Script error: " + e.getMessage()));
            }
        });
    }

    private void performance() {
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        ((ActivityManager) requireContext().getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mem);
        long total = mem.totalMem >> 20, free = mem.availMem >> 20;
        File dir = gameDir();
        dir.mkdirs();
        long disk = new StatFs(dir.getPath()).getAvailableBytes() >> 20;
        int cores = Runtime.getRuntime().availableProcessors();
        int tier = total < 3500 ? 0 : total < 5500 ? 1 : total < 7500 ? 2 : 3;
        int ram = new int[]{768, 1536, 2048, 3072}[tier];
        int chunks = new int[]{4, 6, 8, 12}[tier];
        int scale = new int[]{60, 75, 90, 100}[tier];
        String info = "RAM total: " + total + " MB\nRAM tersisa: " + free + " MB\nMemori tersisa: " + disk
                + " MB\nCPU: " + cores + " core\n\nSaran:\nRAM game " + ram + " MB\nRender distance " + chunks
                + "\nResolusi " + scale + "%" + (disk < 2048 ? "\n\nMemori hampir penuh!" : "")
                + (free < ram ? "\n\nTutup aplikasi lain sebelum bermain." : "");
        new AlertDialog.Builder(requireContext()).setTitle("Performa HP").setMessage(info)
                .setPositiveButton("Terapkan", (d, w) -> {
                    LauncherPreferences.DEFAULT_PREF.edit()
                            .putInt("allocation", ram).putInt("resolutionRatio", scale).apply();
                    work(() -> {
                        Map<String, String> o = MrTools.readOptions(dir);
                        o.put("renderDistance", String.valueOf(chunks));
                        o.put("maxFps", "60");
                        MrTools.writeOptions(dir, o);
                    }, "Pengaturan diterapkan");
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void clearData() {
        String[] names = {"Cache launcher", "Log & crash report", "Grafik low & script MR", "SEMUA world (permanen)"};
        boolean[] on = new boolean[names.length];
        File dir = gameDir(), cache = Tools.DIR_CACHE;
        new AlertDialog.Builder(requireContext()).setTitle("Clear data")
                .setMultiChoiceItems(names, on, (d, i, c) -> on[i] = c)
                .setPositiveButton("Hapus", (d, w) -> confirm("Yakin hapus data yang dipilih?", () -> work(() -> {
                    if (on[0]) FileUtils.cleanDirectory(cache);
                    if (on[1]) for (String n : new String[]{"logs", "crash-reports"})
                        FileUtils.deleteDirectory(new File(dir, n));
                    if (on[2]) {
                        new File(dir, "resourcepacks/" + MrTools.PACK).delete();
                        File[] worlds = new File(dir, "saves").listFiles();
                        if (worlds != null) for (File f : worlds)
                            FileUtils.deleteDirectory(new File(f, "datapacks/mr_script"));
                    }
                    if (on[3]) FileUtils.deleteDirectory(new File(dir, "saves"));
                }, "Data dihapus")))
                .setNegativeButton(android.R.string.cancel, null).show();
    }
}

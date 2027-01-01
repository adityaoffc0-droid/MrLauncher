package com.mrlauncher.app.tools;

import org.apache.commons.io.FileUtils;
import org.luaj.vm2.*;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.lib.jse.JseMathLib;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Runs a sandboxed Lua script that only produces Minecraft commands */
public class LuaScript {
    public final List<String> once = new ArrayList<>();
    public final List<String> tick = new ArrayList<>();

    public static LuaScript run(String code) throws IOException {
        LuaScript s = new LuaScript();
        Globals g = new Globals();
        g.load(new BaseLib());
        g.load(new PackageLib());
        g.load(new TableLib());
        g.load(new StringLib());
        g.load(new JseMathLib());
        g.load(new DebugLib());
        LoadState.install(g);
        LuaC.install(g);
        LuaValue hook = g.get("debug").get("sethook");
        for (String n : new String[]{"debug", "dofile", "loadfile", "require", "package", "load"})
            g.set(n, LuaValue.NIL);

        s.api(g, "cmd", s.once, "", 1);
        s.api(g, "every", s.tick, "", 1);
        s.api(g, "time", s.once, "time set %s", 1);
        s.api(g, "weather", s.once, "weather %s", 1);
        s.api(g, "gamemode", s.once, "gamemode %s @s", 1);
        s.api(g, "give", s.once, "give @s %s %s", 2);
        g.set("fly", new OneArgFunction() {
            public LuaValue call(LuaValue on) {
                s.push(s.once, "gamemode " + (on.toboolean() ? "creative" : "survival") + " @s");
                return NIL;
            }
        });

        LuaThread thread = new LuaThread(g, g.load(code, "script"));
        LuaValue stop = new ZeroArgFunction() {
            public LuaValue call() { throw new Error("Script terlalu lama"); }
        };
        hook.invoke(LuaValue.varargsOf(new LuaValue[]{thread, stop, LuaValue.EMPTYSTRING, LuaValue.valueOf(1000000)}));
        Varargs result = thread.resume(LuaValue.NIL);
        if (!result.arg1().toboolean()) throw new IOException(result.arg(2).tojstring());
        if (s.once.isEmpty() && s.tick.isEmpty()) throw new IOException("Script tidak menghasilkan perintah");
        return s;
    }

    private void api(Globals g, String name, List<String> to, String format, int args) {
        g.set(name, new VarArgFunction() {
            public Varargs invoke(Varargs a) {
                String first = a.checkjstring(1);
                push(to, format.isEmpty() ? first
                        : args == 2 ? String.format(format, first, a.optint(2, 1)) : String.format(format, first));
                return NIL;
            }
        });
    }

    private void push(List<String> to, String cmd) {
        if (once.size() + tick.size() >= 2000) throw new LuaError("Maksimal 2000 perintah");
        cmd = cmd.replace('\n', ' ').replace('\r', ' ').trim();
        to.add(cmd.startsWith("/") ? cmd.substring(1) : cmd);
    }

    public void writeDatapack(File world) throws IOException {
        File pack = new File(world, "datapacks/mr_script");
        FileUtils.deleteDirectory(pack);
        write(pack, "pack.mcmeta", "{\"pack\":{\"pack_format\":15,\"description\":\"MR Script\"}}");
        String tag = "mr" + System.currentTimeMillis();
        StringBuilder loop = new StringBuilder("execute as @a[tag=!" + tag + "] at @s run function mrscript:init\n");
        for (String c : tick) loop.append("execute as @a at @s run ").append(c).append('\n');
        String init = String.join("\n", once) + "\ntag @s add " + tag + "\n";
        for (String dir : new String[]{"function", "functions"}) {
            write(pack, "data/mrscript/" + dir + "/init.mcfunction", init);
            write(pack, "data/mrscript/" + dir + "/tick.mcfunction", loop.toString());
            write(pack, "data/minecraft/tags/" + dir + "/tick.json", "{\"values\":[\"mrscript:tick\"]}");
        }
    }

    private static void write(File root, String path, String text) throws IOException {
        FileUtils.writeStringToFile(new File(root, path), text, "UTF-8");
    }
}

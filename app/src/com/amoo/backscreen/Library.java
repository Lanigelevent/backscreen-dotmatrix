package com.amoo.backscreen;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 素材库：把当前帧存成命名素材，支持导出与恢复。只存 BS1 串，体积极小。 */
public final class Library {

    public static class Entry {
        public String name;
        public String bs1;
        public long at;
    }

    private final SharedPreferences sp;

    public Library(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("dotmatrix_lib", Context.MODE_PRIVATE);
    }

    public List<Entry> list() {
        List<Entry> out = new ArrayList<Entry>();
        try {
            String raw = sp.getString("items", "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.name = o.optString("name", "素材");
                e.bs1 = o.optString("bs1", "");
                e.at = o.optLong("at", 0);
                if (!e.bs1.isEmpty()) out.add(e);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private void write(List<Entry> items) {
        JSONArray arr = new JSONArray();
        for (Entry e : items) {
            try {
                JSONObject o = new JSONObject();
                o.put("name", e.name);
                o.put("bs1", e.bs1);
                o.put("at", e.at);
                arr.put(o);
            } catch (Throwable ignored) {
            }
        }
        sp.edit().putString("items", arr.toString()).apply();
    }

    /** 存一条素材，同名覆盖；最多保留 40 条 */
    public void save(String name, int[] frame) {
        if (name == null || name.trim().isEmpty()) name = "素材";
        List<Entry> items = list();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).name.equals(name)) {
                items.remove(i);
                break;
            }
        }
        Entry e = new Entry();
        e.name = name.trim();
        e.bs1 = M.toBs1(frame);
        e.at = System.currentTimeMillis();
        items.add(0, e);
        while (items.size() > 40) items.remove(items.size() - 1);
        write(items);
    }

    public void remove(String name) {
        List<Entry> items = list();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).name.equals(name)) {
                items.remove(i);
                break;
            }
        }
        write(items);
    }

    /** 清空全部素材 */
    public void clearAll() {
        sp.edit().putString("items", "[]").apply();
    }

    /** 导出成可粘贴的备份文本 */
    public String exportAll() {
        StringBuilder sb = new StringBuilder();
        sb.append("DMATRIX-BACKUP-1\n");
        for (Entry e : list()) {
            sb.append(e.name).append('\t').append(e.bs1).append('\n');
        }
        return sb.toString();
    }

    /** 从备份文本恢复，返回恢复条数 */
    public int importAll(String text) {
        if (text == null) return 0;
        int n = 0;
        for (String line : text.replace("\r", "").split("\n")) {
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            String name = line.substring(0, tab).trim();
            String bs1 = line.substring(tab + 1).trim();
            if (!bs1.startsWith("BS1:17x23:")) continue;
            List<Entry> items = list();
            Entry e = new Entry();
            e.name = name;
            e.bs1 = bs1;
            e.at = System.currentTimeMillis();
            items.add(0, e);
            write(items);
            n++;
        }
        return n;
    }
}

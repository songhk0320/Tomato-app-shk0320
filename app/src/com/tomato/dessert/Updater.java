package com.tomato.dessert;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;

// GitHub에 올린 새 화면을 받아 두는 곳. 받은 화면이 두 번 연속 안 켜지면 버리고 APK에 든 화면으로 돌아감
public class Updater {
  private final File dir;
  private final String base;
  private final int bundled;
  private volatile boolean busy;
  public Updater(File dir, String base, int bundled) { this.dir = dir; this.base = base; this.bundled = bundled; dir.mkdirs(); }

  private File f(String name) { return new File(dir, name); }
  private static byte[] read(InputStream in) throws IOException {
    try (InputStream i = in) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[65536]; int n;
      while ((n = i.read(buf)) > 0) { out.write(buf, 0, n); if (out.size() > 8000000) throw new IOException("too big"); }
      return out.toByteArray();
    }
  }
  private int num(String name) {
    try { return Integer.parseInt(new String(read(new FileInputStream(f(name))), "UTF-8").trim()); } catch (Exception e) { return 0; }
  }
  private void write(String name, byte[] data) throws IOException {
    File tmp = f(name + ".tmp");
    try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(data); out.getFD().sync(); }
    if (!tmp.renameTo(f(name))) throw new IOException("rename");
  }
  private void put(String name, int v) { try { write(name, String.valueOf(v).getBytes("UTF-8")); } catch (IOException e) {} }

  // 켤 때 쓸 화면. null이면 APK에 든 화면
  public synchronized String page() {
    int v = num("version");
    if (v <= bundled || v == num("bad")) return null;
    int tries = num("tries");
    if (tries >= 2) { put("bad", v); return null; }
    try {
      String html = new String(read(new FileInputStream(f("index.html"))), "UTF-8");
      put("tries", tries + 1);
      return html;
    } catch (IOException e) { return null; }
  }
  // 화면이 정상으로 켜졌음
  public synchronized void booted() { put("tries", 0); }

  // 사용자가 '업데이트'를 누른 뒤에만 받아 둔 화면을 씀
  public synchronized void accept() {
    int v = num("next");
    if (v <= Math.max(bundled, num("version")) || !f("next.html").renameTo(f("index.html"))) return;
    put("tries", 0);
    put("version", v);
  }

  private static byte[] get(String url) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(8000); c.setReadTimeout(15000); c.setUseCaches(false);
    try {
      if (c.getResponseCode() != 200) throw new IOException("http " + c.getResponseCode());
      return read(c.getInputStream());
    } finally { c.disconnect(); }
  }
  private static String field(String json, String key) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*\"?([0-9a-f]+)").matcher(json);
    return m.find() ? m.group(1) : "";
  }
  // 새 버전을 받았으면 true (네트워크를 쓰므로 뒤에서 호출)
  public boolean check() {
    if (busy) return false;
    busy = true;
    try {
      String t = "?t=" + System.currentTimeMillis();
      String json = new String(get(base + "version.json" + t), "UTF-8");
      int v = Integer.parseInt(field(json, "v"));
      if (v <= Math.max(bundled, num("version")) || v == num("bad")) return false;
      // 받아 둔 것이 있으면 다시 받지 않음 (취소한 경우 다음에 또 물어봄)
      if (v == num("next") && f("next.html").exists()) return true;
      byte[] page = get(base + "index.html" + t);
      StringBuilder sum = new StringBuilder();
      for (byte b : MessageDigest.getInstance("SHA-256").digest(page)) sum.append(String.format("%02x", b & 255));
      if (!sum.toString().equals(field(json, "sha256"))) return false;
      synchronized (this) {
        write("next.html", page);
        put("next", v);
      }
      return true;
    } catch (Exception e) { return false; }
    finally { busy = false; }
  }
}

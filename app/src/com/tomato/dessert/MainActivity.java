package com.tomato.dessert;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.ClipData;
import android.content.ContentValues;
import android.graphics.BitmapFactory;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.pdf.PdfDocument;
import android.os.Build;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import android.os.Bundle;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import java.util.ArrayList;
import org.json.JSONObject;

public class MainActivity extends Activity {
  private WebView web;
  private ValueCallback<Uri[]> picking;
  private String prompt = "";
  private String shared = "";
  private String number = "";
  // 전화는 걸지 않고 다이얼 화면에 번호만 넣어 줌
  private void dial() {
    try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))); }
    catch (Exception e) { Toast.makeText(this, "전화 앱을 열 수 없어요.", Toast.LENGTH_SHORT).show(); }
  }
  private String backup = "";
  private void saved(boolean ok) { web.evaluateJavascript("onBackup(" + ok + ")", null); }
  private void writeBackup(Uri uri) {
    try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
      out.write(backup.getBytes("UTF-8"));
    } catch (Exception e) { saved(false); return; }
    saved(true);
  }
  private void readBackup(Uri uri) {
    String text = "";
    try (InputStream in = getContentResolver().openInputStream(uri)) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[65536]; int n;
      while ((n = in.read(buf)) > 0 && out.size() < 80000000) out.write(buf, 0, n);
      text = out.toString("UTF-8");
    } catch (Exception e) {}
    web.evaluateJavascript("onRestore(" + JSONObject.quote(text) + ")", null);
  }
  // 영수증 내보내기: 최신 휴대폰은 갤러리(사진)·다운로드 폴더에 바로, 예전 휴대폰은 위치를 골라 저장
  private byte[] exporting;
  private void exported(String where) { web.evaluateJavascript("onExport(" + JSONObject.quote(where) + ")", null); }
  private boolean writeTo(Uri uri) {
    try (OutputStream out = getContentResolver().openOutputStream(uri, "w")) { out.write(exporting); return true; }
    catch (Exception e) { return false; }
  }
  private static byte[] toPdf(byte[] png) throws IOException {
    Bitmap bmp = BitmapFactory.decodeByteArray(png, 0, png.length);
    int w = 360, h = Math.round(bmp.getHeight() * (360f / bmp.getWidth()));
    PdfDocument doc = new PdfDocument();
    PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(w, h, 1).create());
    page.getCanvas().drawBitmap(bmp, null, new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
    doc.finishPage(page);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    doc.writeTo(out);
    doc.close();
    return out.toByteArray();
  }
  private void export(String data, String name, String kind) {
    boolean pdf = "pdf".equals(kind);
    String mime = pdf ? "application/pdf" : "image/png";
    try {
      exporting = Base64.decode(data, Base64.DEFAULT);
      if (pdf) exporting = toPdf(exporting);
      if (Build.VERSION.SDK_INT >= 29) {
        ContentValues v = new ContentValues();
        v.put("_display_name", name);
        v.put("mime_type", mime);
        v.put("relative_path", pdf ? "Download" : "Pictures/tomato");
        Uri base = Uri.parse(pdf ? "content://media/external/downloads" : "content://media/external/images/media");
        Uri uri = getContentResolver().insert(base, v);
        if (uri != null && writeTo(uri)) { exported(pdf ? "내 파일의 '다운로드' 폴더에" : "갤러리의 'tomato' 앨범에"); return; }
        exported("");
      } else {
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE, name), 6);
      }
    } catch (Exception e) { exported(""); }
  }
  private GeolocationPermissions.Callback geoCallback;
  private String geoOrigin;
  private static final String FINE = "android.permission.ACCESS_FINE_LOCATION", COARSE = "android.permission.ACCESS_COARSE_LOCATION";
  @Override public void onRequestPermissionsResult(int req, String[] names, int[] results) {
    if (req != 3 || geoCallback == null) return;
    boolean ok = false;
    for (int r : results) if (r == PackageManager.PERMISSION_GRANTED) ok = true;
    geoCallback.invoke(geoOrigin, ok, false);
    geoCallback = null;
  }
  private boolean takeIntent(Intent i) {
    if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return false;
    CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
    if (t == null) return false;
    shared = t.toString();
    return true;
  }
  @Override protected void onPause() {
    web.evaluateJavascript("window.saveUI&&saveUI()", null);
    super.onPause();
  }
  @Override protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if (takeIntent(i)) web.evaluateJavascript("onShared()", null);
  }

  private static Uri[] picked(Intent data) {
    if (data == null) return null;
    ClipData clip = data.getClipData();
    if (clip != null) {
      Uri[] uris = new Uri[clip.getItemCount()];
      for (int i = 0; i < uris.length; i++) uris[i] = clip.getItemAt(i).getUri();
      return uris;
    }
    return data.getData() != null ? new Uri[]{ data.getData() } : null;
  }
  private static Intent imagePicker() {
    Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    return i;
  }
  private void copy(String text) {
    ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("prompt", text));
    Toast.makeText(this, "요청문을 복사했어요. Gemini에 글이 없으면 붙여넣으세요.", Toast.LENGTH_LONG).show();
  }
  // Gemini 앱으로 바로 보내고, 안 되면 공유 선택창
  private void send(Intent s) {
    try { startActivity(new Intent(s).setPackage("com.google.android.apps.bard")); }
    catch (Exception e) {
      try { startActivity(Intent.createChooser(s, "Gemini를 선택하세요")); } catch (Exception x) {}
    }
  }
  private String kind(Uri[] uris) {
    int video = 0;
    for (Uri u : uris) { String t = getContentResolver().getType(u); if (t != null && t.startsWith("video/")) video++; }
    return video == 0 ? "image/*" : video == uris.length ? "video/*" : "*/*";
  }
  private void shareToGemini(Uri[] uris) {
    copy(prompt);
    Intent s = new Intent(uris.length > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND).setType(kind(uris));
    ClipData clip = ClipData.newRawUri("menu", uris[0]);
    ArrayList<Uri> list = new ArrayList<Uri>();
    for (int i = 0; i < uris.length; i++) { list.add(uris[i]); if (i > 0) clip.addItem(new ClipData.Item(uris[i])); }
    if (uris.length > 1) s.putParcelableArrayListExtra(Intent.EXTRA_STREAM, list);
    else s.putExtra(Intent.EXTRA_STREAM, uris[0]);
    s.putExtra(Intent.EXTRA_TEXT, prompt);
    s.setClipData(clip);
    s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    send(s);
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    Uri[] uris = res == RESULT_OK ? picked(data) : null;
    if (req == 6) {
      if (uris != null) exported(writeTo(uris[0]) ? "고른 위치에" : "");
    } else if (req == 4 || req == 5) {
      if (uris == null) return;
      if (req == 4) writeBackup(uris[0]); else readBackup(uris[0]);
    } else if (req == 2) {
      if (uris != null) shareToGemini(uris);
    } else if (req == 1 && picking != null) {
      picking.onReceiveValue(uris);
      picking = null;
    }
  }

  // 새 화면 자동 업데이트: 켤 때와 다시 돌아왔을 때(10분 간격) GitHub를 확인
  private static final String SOURCE = "https://raw.githubusercontent.com/songhk0320/Tomato-app-shk0320/main/";
  private Updater updater;
  private long checked;
  private boolean waiting;
  private String asset(String name) {
    try (InputStream in = getAssets().open(name)) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[4096]; int n;
      while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
      return out.toString("UTF-8");
    } catch (IOException e) { throw new RuntimeException(e); }
  }
  private void loadPage() {
    String html = updater.page();
    // 카카오 콘솔에 등록한 https://localhost 주소로 불러옵니다
    web.loadDataWithBaseURL("https://localhost/", html != null ? html : asset("index.html"), "text/html", "UTF-8", null);
  }
  private void announce() { web.evaluateJavascript("window.onUpdate&&onUpdate()", null); }
  private void checkUpdate() {
    long now = System.currentTimeMillis();
    if (now - checked < 600000) return;
    checked = now;
    new Thread(new Runnable() { public void run() {
      if (!updater.check()) return;
      runOnUiThread(new Runnable() { public void run() { waiting = true; announce(); } });
    }}).start();
  }
  @Override protected void onResume() {
    super.onResume();
    if (updater != null) checkUpdate();
  }

  // 뒤로 가기는 이전 화면으로. 더 돌아갈 곳이 없으면 종료할지 물어봄
  private volatile boolean fresh;
  @Override public void onBackPressed() {
    web.evaluateJavascript("onBack()", new ValueCallback<String>() {
      public void onReceiveValue(String v) { if ("true".equals(v) || isFinishing()) return;
        new android.app.AlertDialog.Builder(MainActivity.this)
          .setMessage("앱을 종료할까요?")
          .setNegativeButton("취소", null)
          .setPositiveButton("종료", new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) { finish(); }
          }).show();
      }
    });
  }
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    // 맨 위 상태 표시줄을 앱 배경색으로 덮고, 시계와 배터리는 어둡게 표시
    getWindow().setStatusBarColor(0xfffff3ee);
    getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    fresh = b == null;
    if (b == null) takeIntent(getIntent());
    web = new WebView(this);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.getSettings().setSupportZoom(false);
    // 휴대폰 글자 크기 설정 때문에 버튼 글자가 두 줄로 밀리지 않게 고정
    web.getSettings().setTextZoom(100);
    web.setVerticalScrollBarEnabled(false);
    web.setHorizontalScrollBarEnabled(false);
    web.getSettings().setBuiltInZoomControls(false);
    web.setWebChromeClient(new WebChromeClient() {
      // 확인 창에 주소나 "JavaScript" 제목이 안 나오게 직접 띄움
      // 알림창에 주소나 JavaScript 제목이 뜨지 않게 함
      @Override public boolean onJsAlert(WebView v, String url, String message, final JsResult result) {
        new AlertDialog.Builder(MainActivity.this).setMessage(message).setCancelable(false)
          .setPositiveButton("확인", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { result.confirm(); }
          }).show();
        return true;
      }
      @Override public boolean onJsConfirm(WebView v, String url, String message, final JsResult result) {
        new AlertDialog.Builder(MainActivity.this).setMessage(message)
          .setPositiveButton("확인", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { result.confirm(); } })
          .setNegativeButton("취소", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { result.cancel(); } })
          .setOnCancelListener(new DialogInterface.OnCancelListener() { public void onCancel(DialogInterface d) { result.cancel(); } })
          .show();
        return true;
      }
      @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
        if (checkSelfPermission(FINE) == PackageManager.PERMISSION_GRANTED || checkSelfPermission(COARSE) == PackageManager.PERMISSION_GRANTED) {
          cb.invoke(origin, true, false);
          return;
        }
        geoOrigin = origin;
        geoCallback = cb;
        requestPermissions(new String[]{ FINE, COARSE }, 3);
      }
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
        if (picking != null) picking.onReceiveValue(null);
        picking = cb;
        try { startActivityForResult(imagePicker(), 1); } catch (Exception e) { picking = null; return false; }
        return true;
      }
    });
    web.addJavascriptInterface(new Object() {
      @JavascriptInterface public void call(final String tel) {
        runOnUiThread(new Runnable() { public void run() {
          number = tel.replaceAll("[^0-9+]", "");
          if (number.length() > 0) dial();
        }});
      }
      @JavascriptInterface public void saveBackup(final String json, final String name) {
        runOnUiThread(new Runnable() { public void run() {
          backup = json;
          Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, name);
          try { startActivityForResult(i, 4); } catch (Exception e) { saved(false); }
        }});
      }
      @JavascriptInterface public void exportFile(final String data, final String name, final String kind) {
        runOnUiThread(new Runnable() { public void run() { export(data, name, kind); } });
      }
      @JavascriptInterface public void loadBackup() {
        runOnUiThread(new Runnable() { public void run() {
          try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 5); } catch (Exception e) {}
        }});
      }
      @JavascriptInterface public void hideKeyboard() {
        runOnUiThread(new Runnable() { public void run() {
          ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
              .hideSoftInputFromWindow(web.getWindowToken(), 0);
        }});
      }
      // 앱을 새로 켰는지(다른 앱에 다녀오며 되살아난 게 아닌지) 한 번만 알려 줌
      @JavascriptInterface public void booted() {
        updater.booted();
        // 화면이 뜨기 전에 다 받아 둔 경우 이때 알림
        runOnUiThread(new Runnable() { public void run() { if (waiting) announce(); } });
      }
      @JavascriptInterface public void applyUpdate() {
        runOnUiThread(new Runnable() { public void run() { waiting = false; updater.accept(); loadPage(); } });
      }
      // 이 APK는 누르기 전까지 새 버전을 적용하지 않음
      @JavascriptInterface public boolean holds() { return true; }
      @JavascriptInterface public void checkNow() { runOnUiThread(new Runnable() { public void run() { checked = 0; checkUpdate(); } }); }
      @JavascriptInterface public void exit() {
        runOnUiThread(new Runnable() { public void run() { finish(); } });
      }
      @JavascriptInterface public boolean takeFresh() {
        boolean f = fresh; fresh = false; return f;
      }
      @JavascriptInterface public String takeShared() {
        String t = shared; shared = ""; return t;
      }
      @JavascriptInterface public void toGemini(final String text) {
        runOnUiThread(new Runnable() { public void run() {
          prompt = text;
          Intent pick = imagePicker().setType("*/*");
          pick.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{ "image/*", "video/*" });
          try { startActivityForResult(pick, 2); } catch (Exception e) {}
        }});
      }
      @JavascriptInterface public String geminiIcon() { return appIcon("com.google.android.apps.bard"); }
      @JavascriptInterface public String naverIcon() { return appIcon("com.nhn.android.nmap"); }
      @JavascriptInterface public String instaIcon() { return appIcon("com.instagram.android"); }
      // 네이버지도 앱에서 검색·길찾기를 바로 열고, 앱이 없으면 설치 화면을 엶
      @JavascriptInterface public void openRoute(final String route) {
        if (!route.startsWith("nmap://route/") && !route.startsWith("nmap://search?")) return;
        runOnUiThread(new Runnable() { public void run() {
          try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(route)).setPackage("com.nhn.android.nmap")); }
          catch (Exception e) { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.nhn.android.nmap"))); } catch (Exception x) {} }
        }});
      }
      // 인스타그램 앱으로 열고, 앱이 없으면 브라우저로 엶
      @JavascriptInterface public void openInsta(final String url) {
        if (!url.startsWith("https://www.instagram.com/")) return;
        runOnUiThread(new Runnable() { public void run() {
          Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
          try { startActivity(new Intent(i).setPackage("com.instagram.android")); }
          catch (Exception e) { try { startActivity(i); } catch (Exception x) {} }
        }});
      }
      // 휴대폰에 설치된 앱의 아이콘을 그림 데이터로 돌려줌
      private String appIcon(String pkg) {
        try {
          Drawable d = getPackageManager().getApplicationIcon(pkg);
          Bitmap bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
          d.setBounds(0, 0, 96, 96);
          d.draw(new Canvas(bmp));
          ByteArrayOutputStream out = new ByteArrayOutputStream();
          bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
          return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) { return ""; }
      }
    }, "Android");
    web.setWebViewClient(new WebViewClient() {
      // 앱 안에 넣어 둔 글꼴 파일을 돌려줌
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
        if ("localhost".equals(r.getUrl().getHost()) && "/Pretendard-Bold.woff2".equals(r.getUrl().getPath())) {
          try { return new WebResourceResponse("font/woff2", null, getAssets().open("Pretendard-Bold.woff2")); } catch (IOException e) {}
        }
        return null;
      }
      @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) {}
        return true;
      }
    });
    setContentView(web);
    updater = new Updater(new File(getFilesDir(), "update"), SOURCE, Integer.parseInt(asset("version.txt").trim()));
    loadPage();
  }
}

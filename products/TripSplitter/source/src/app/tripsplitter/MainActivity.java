package app.tripsplitter;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;

public class MainActivity extends Activity {
    private WebView web;
    private ValueCallback<Uri[]> filePick;
    private static final int PICK = 7;
    private static final String HOST = "app.tripsplitter.local";
    private Uri photoUri;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setStatusBarColor(Color.parseColor("#b8f5d0"));
        if (android.os.Build.VERSION.SDK_INT >= 23) w.getDecorView().setSystemUiVisibility(0x2000); // light status bar
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String path = u.getPath();
                if (path == null || path.equals("/")) path = "/index.html";
                String mime = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "application/javascript"
                        : path.endsWith(".wasm") ? "application/wasm" : "application/octet-stream";
                try {
                    android.webkit.WebResourceResponse res = new android.webkit.WebResourceResponse(mime, "UTF-8", getAssets().open(path.substring(1)));
                    java.util.Map<String, String> h = new java.util.HashMap<String, String>();
                    h.put("Access-Control-Allow-Origin", "*");
                    res.setResponseHeaders(h);
                    return res;
                } catch (Exception e) { return null; }
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                if (url.startsWith("https://" + HOST)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) {}
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (filePick != null) filePick.onReceiveValue(null);
                filePick = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                String[] acc = p.getAcceptTypes();
                boolean image = acc != null && acc.length > 0 && acc[0].startsWith("image");
                i.setType(image ? "image/*" : "*/*");
                Intent chooser = Intent.createChooser(i, image ? "Bill photo" : "Choose backup file");
                photoUri = null;
                if (image && android.os.Build.VERSION.SDK_INT >= 29) {
                    try {
                        android.content.ContentValues cv = new android.content.ContentValues();
                        cv.put("_display_name", "bill-" + System.currentTimeMillis() + ".jpg");
                        cv.put("mime_type", "image/jpeg");
                        cv.put("relative_path", "Pictures/Trip splitter/");
                        photoUri = getContentResolver().insert(Uri.parse("content://media/external/images/media"), cv);
                        Intent cam = new Intent("android.media.action.IMAGE_CAPTURE");
                        cam.putExtra("output", photoUri);
                        cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{cam});
                    } catch (Exception e) { photoUri = null; }
                }
                try { startActivityForResult(chooser, PICK); }
                catch (Exception e) { filePick = null; return false; }
                return true;
            }
        });
        setContentView(web);
        if (b != null) web.restoreState(b); else web.loadUrl("https://" + HOST + "/index.html");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == PICK && filePick != null) {
            Uri u = null;
            if (res == RESULT_OK) u = (data != null && data.getData() != null) ? data.getData() : photoUri;
            filePick.onReceiveValue(u == null ? null : new Uri[]{u});
            filePick = null;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.tripBack&&window.tripBack()", new ValueCallback<String>() {
            public void onReceiveValue(String v) { if (!"true".equals(v)) finish(); }
        });
    }

    class Bridge {
        @JavascriptInterface
        public void shareImage(String b64, String name) {
            try {
                byte[] png = android.util.Base64.decode(b64, 0);
                Uri u;
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    android.content.ContentValues cv = new android.content.ContentValues();
                    cv.put("_display_name", name);
                    cv.put("mime_type", "image/png");
                    cv.put("relative_path", "Pictures/Trip splitter/");
                    u = getContentResolver().insert(Uri.parse("content://media/external/images/media"), cv);
                    java.io.OutputStream os = getContentResolver().openOutputStream(u);
                    os.write(png); os.close();
                } else {
                    android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length);
                    u = Uri.parse(android.provider.MediaStore.Images.Media.insertImage(getContentResolver(), bm, name, "Trip splitter"));
                }
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("image/png");
                i.putExtra(Intent.EXTRA_STREAM, u);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                final Intent c = Intent.createChooser(i, "Share split");
                runOnUiThread(new Runnable() { public void run() {
                    android.widget.Toast.makeText(MainActivity.this, "Saved to Pictures", android.widget.Toast.LENGTH_SHORT).show();
                    startActivity(c);
                } });
            } catch (Exception e) {}
        }

        @JavascriptInterface
        public boolean saveFile(String name, String text) {
            if (android.os.Build.VERSION.SDK_INT < 29) return false;
            try {
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put("_display_name", name);
                cv.put("mime_type", "application/json");
                cv.put("relative_path", "Download/");
                Uri u = getContentResolver().insert(Uri.parse("content://media/external/downloads"), cv);
                if (u == null) return false;
                java.io.OutputStream os = getContentResolver().openOutputStream(u);
                os.write(text.getBytes("UTF-8"));
                os.close();
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public void share(String text, String title, String filename) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, text);
            i.putExtra(Intent.EXTRA_SUBJECT, title);
            final Intent c = Intent.createChooser(i, title);
            runOnUiThread(new Runnable() { public void run() { startActivity(c); } });
        }
    }
}

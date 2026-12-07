package su.dachqnirel.tg;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

/*
 * Telegram (guard build) as its own app: a WebView that opens only the
 * Telegram web build and talks only to Telegram. Any other site is refused,
 * links from messages are copied instead of opened - so putting this app into
 * a VPN tunnel does not open a way around the DNS filter.
 */
public class MainActivity extends Activity {
    private static final String HOME = "https://dachqnirel.github.io/tg/";
    private static final int FILE_CHOOSER = 1;
    private static final int AUDIO_PERMISSION = 2;

    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest pendingPermission;

    static final String APP_HOST = "dachqnirel.github.io";

    // Requests the page may make: the build itself and Telegram's own servers.
    // t.me / telesco.pe (public channel previews) are left out on purpose:
    // they show channel media without the NSFW filter.
    static boolean allowedHost(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        return host.equals(APP_HOST)
            || host.equals("telegram.org") || host.endsWith(".telegram.org");
    }

    static boolean allowedUrl(Uri uri) {
        String scheme = uri.getScheme();
        if ("blob".equals(scheme) || "data".equals(scheme) || "about".equals(scheme)) return true;
        if (!"https".equals(scheme) && !"wss".equals(scheme)) return false;
        return allowedHost(uri.getHost());
    }

    // Pages the window may navigate to: only the build itself.
    static boolean allowedPage(Uri uri) {
        String scheme = uri.getScheme();
        if ("blob".equals(scheme) || "about".equals(scheme)) return true;
        return "https".equals(scheme) && APP_HOST.equalsIgnoreCase(uri.getHost());
    }

    static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", null,
            new ByteArrayInputStream(new byte[0]));
    }

    private void copyLink(String url) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("link", url));
        Toast.makeText(this, "Ссылка скопирована", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setUserAgentString(s.getUserAgentString() + " GuardTelegram/1.0");

        web.addJavascriptInterface(new Bridge(), "GuardAndroid");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri uri = req.getUrl();
                if (allowedPage(uri)) return false;
                if ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) copyLink(uri.toString());
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (allowedUrl(req.getUrl())) return null;
                return blocked();
            }
        });

        // requests made by the service worker bypass the WebViewClient: same filter there
        ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebResourceRequest req) {
                if (allowedUrl(req.getUrl())) return null;
                return blocked();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, Message resultMsg) {
                // window.open(url): read the url through a throwaway WebView, never open it
                WebView probe = new WebView(MainActivity.this);
                probe.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                        Uri uri = req.getUrl();
                        if (allowedPage(uri) && !"blob".equals(uri.getScheme())) {
                            web.loadUrl(uri.toString());
                        } else if (!"blob".equals(uri.getScheme())) {
                            copyLink(uri.toString());
                        }
                        v.destroy();
                        return true;
                    }
                });
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(probe);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,
                    params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try {
                    startActivityForResult(Intent.createChooser(intent, "Файл"), FILE_CHOOSER);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                for (String r : request.getResources()) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                        } else {
                            pendingPermission = request;
                            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION);
                        }
                        return;
                    }
                }
                request.deny();
            }
        });

        if (state != null) web.restoreState(state);
        else web.loadUrl(HOME);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code == AUDIO_PERMISSION && pendingPermission != null) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                pendingPermission.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            } else {
                pendingPermission.deny();
            }
            pendingPermission = null;
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (code == FILE_CHOOSER && fileCallback != null) {
            Uri[] uris = null;
            if (result == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    uris = new Uri[n];
                    for (int i = 0; i < n; i++) uris[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    uris = new Uri[]{data.getData()};
                }
            }
            fileCallback.onReceiveValue(uris);
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else moveTaskToBack(true);
    }

    /* Saves files into Downloads: begin → write (base64 chunks) → end. */
    private class Bridge {
        private final Map<String, Uri> uris = new HashMap<>();
        private final Map<String, OutputStream> streams = new HashMap<>();
        private final Map<String, String> names = new HashMap<>();
        private int next = 0;

        @JavascriptInterface
        public synchronized String begin(String name, String mime) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                ContentResolver cr = getContentResolver();
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                String id = String.valueOf(next++);
                uris.put(id, uri);
                streams.put(id, cr.openOutputStream(uri));
                names.put(id, name);
                return id;
            } catch (Exception e) {
                toast("Не удалось сохранить: " + e.getMessage());
                return "";
            }
        }

        @JavascriptInterface
        public synchronized void write(String id, String base64) {
            OutputStream out = streams.get(id);
            if (out == null) return;
            try {
                out.write(Base64.decode(base64, Base64.DEFAULT));
            } catch (Exception e) {
                toast("Ошибка записи: " + e.getMessage());
            }
        }

        @JavascriptInterface
        public synchronized void end(String id) {
            OutputStream out = streams.remove(id);
            Uri uri = uris.remove(id);
            String name = names.remove(id);
            try {
                if (out != null) out.close();
                if (uri != null) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(uri, v, null, null);
                }
                toast("Сохранено в «Загрузки»: " + name);
            } catch (Exception e) {
                toast("Не удалось сохранить: " + e.getMessage());
            }
        }

        private void toast(final String text) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(MainActivity.this, text, Toast.LENGTH_SHORT).show();
                }
            });
        }
    }
}

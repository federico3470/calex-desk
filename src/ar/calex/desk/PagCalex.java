package ar.calex.desk;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Calex, con la interfaz de Calex Compañero. companion.js se copia de ese proyecto al compilar y se usa sin cambios:
 * todo lo que Calex Desk le suma (cuenta, voz, teclado de la PC, archivos) se conecta desde acá.
 */
@SuppressLint({ "ViewConstructor", "SetJavaScriptEnabled" })
final class PagCalex extends FrameLayout {
    /** Agrega el archivo elegido y lo que Calex recuerda de vos al próximo mensaje, sin tocar la interfaz. */
    private static final String ANTES = "(function(){if(window.__calexDesk)return;window.__calexDesk=1;var f=window.fetch;window.fetch=function(u,o){"
        + "if(/(^|\\/)chat$/.test(String(u))&&o&&typeof o.body==='string'){try{var b=JSON.parse(o.body),a=window.__adjunto,m=JSON.parse(window.CalexNative.memoria(b.message||''));"
        + "if(a){window.__adjunto=null;if(a.docs)b.docs=a.docs;if(a.images)b.images=a.images;b.live=false}"
        + "if(m.length)b.docs=(b.docs||[]).concat(m);o=Object.assign({},o,{body:JSON.stringify(b)})}catch(e){}}"
        + "return f.call(window,u,o)}})();";

    private final Principal p;
    private WebView web;
    private boolean lista, oyendo, visible;
    private String pendiente = "", probada = "";

    PagCalex(Principal p) {
        super(p);
        this.p = p;
        setBackgroundColor(Color.BLACK);
    }

    /** La página pide los dedos para ella; acá se ignora, así se puede deslizar a otro apartado. */
    @Override public void requestDisallowInterceptTouchEvent(boolean no) { }

    void preparar() {
        if (web != null) return;
        web = new WebView(p) {
            // teclado sin la pantalla de edición completa que Android pone en horizontal
            @Override public InputConnection onCreateInputConnection(EditorInfo i) {
                InputConnection c = super.onCreateInputConnection(i);
                i.imeOptions |= EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;
                return c;
            }
        };
        web.setBackgroundColor(Color.BLACK);
        web.setOverScrollMode(OVER_SCROLL_NEVER);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() + " CalexDesk/" + Version.NUMERO);
        web.addJavascriptInterface(new Puente(), "CalexNative");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) {
                lista = true;
                if (webCompleta) v.evaluateJavascript(ANTES, null); // la memoria también viaja desde la página completa
                int t = tono;
                tono = -1;
                if (t != -1) post(() -> tono(t)); // al recargar se pierde: se vuelve a poner
                if (!pendiente.isEmpty()) v.evaluateJavascript(pendiente, null);
                pendiente = "";
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                boolean entrar = u.toString().startsWith(Calex.SITIO) && u.getPath() != null && u.getPath().startsWith("/auth/start/");
                if (webCompleta && !entrar && u.toString().startsWith(Calex.SITIO)) return false; // la página completa navega adentro
                if (entrar) u = u.buildUpon().appendQueryParameter("app", "1").build(); // Google no deja iniciar sesión acá adentro
                if ("https".equals(u.getScheme())) p.abrir(new Intent(Intent.ACTION_VIEW, u));
                return true;
            }
        });
        addView(web, new LayoutParams(-1, -1));
        if (!p.calex.sesion().isEmpty()) ponerGalleta(p.calex.sesion());
        cargar();
        if (!visible) web.onPause();
    }

    private void cargar() {
        lista = false;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = p.getAssets().open("companion.js")) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            String html = "<!doctype html><html lang=es><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'></head><body style='margin:0;background:#000'><script>"
                + ANTES + "</script><script>" + o.toString("UTF-8") + "</script></body></html>";
            web.loadDataWithBaseURL(Calex.SITIO + "/companero", html, "text/html", "UTF-8", Calex.SITIO + "/companero");
        } catch (IOException e) {
            // sin la interfaz de Calex Compañero (no viene en el repositorio): se usa la página de Calex tal cual
            webCompleta = true;
            web.loadUrl(Calex.SITIO + "/");
        }
    }

    /** Se está mostrando la página completa de Calex en lugar de la interfaz de Calex Compañero. */
    private boolean webCompleta;

    private void js(String s) {
        preparar();
        if (lista) web.evaluateJavascript(s, null); else pendiente += s + ";";
    }

    // ---------- cuenta: la misma para esta pestaña, el robot y el buscador ----------

    private static String galleta() {
        String c = CookieManager.getInstance().getCookie(Calex.SITIO);
        if (c != null) for (String s : c.split(";")) if (s.trim().startsWith("dot_session=")) return s.trim().substring(12);
        return "";
    }

    private static void ponerGalleta(String s) {
        CookieManager.getInstance().setCookie(Calex.SITIO, "dot_session=" + s + "; Path=/; Secure; HttpOnly; SameSite=Lax; Max-Age=" + (s.isEmpty() ? 0 : 31536000));
        CookieManager.getInstance().flush();
    }

    /** Si se entró desde otro lado de la app, la página se entera; y al revés. */
    void sesion() {
        if (web == null) return;
        String aca = galleta(), alla = p.calex.sesion();
        if (aca.equals(alla)) return;
        if (!alla.isEmpty()) {
            ponerGalleta(alla);
            cargar();
        } else if (!aca.equals(probada)) { // una sesión vencida se prueba una sola vez
            probada = aca;
            p.calex.adoptar(aca);
        }
    }

    private int tono = -1;

    /**
     * Calex toma el color de la música (o el que elegiste): una luz suave del color arriba y abajo, y el mismo tono
     * en el cursor, las selecciones y los controles. Se pone encima de su interfaz sin tocarla. Cero lo saca.
     */
    void tono(int c) {
        if (c == tono) return;
        tono = c;
        if (web == null || !lista) return; // se pone cuando termine de cargar
        String css = "";
        if (c != 0) {
            String rgb = ((c >> 16) & 255) + "," + ((c >> 8) & 255) + "," + (c & 255), hex = String.format("#%06X", c & 0xFFFFFF);
            css = ":root{--calex-desk-tono:" + hex + ";accent-color:" + hex + ";caret-color:" + hex + "}"
                + "::selection{background:rgba(" + rgb + ",.35)}"
                + "html::after{content:'';position:fixed;inset:0;pointer-events:none;z-index:2147483646;mix-blend-mode:screen;transition:background .7s;"
                + "background:radial-gradient(90% 60% at 12% -8%,rgba(" + rgb + ",.26),transparent 70%),radial-gradient(80% 55% at 100% 108%,rgba(" + rgb + ",.18),transparent 70%)}";
        }
        js("(function(t){var s=document.getElementById('calexDeskTono');if(!s){s=document.createElement('style');s.id='calexDeskTono';document.head.appendChild(s)}s.textContent=t})(" + JSONObject.quote(css) + ")");
    }

        void salir() {
        ponerGalleta("");
        if (web != null) cargar();
    }

    // ---------- lo que le piden los demás apartados ----------

    void mostrar(boolean si) {
        if (si == visible) return;
        visible = si;
        if (si) {
            preparar();
            web.onResume();
        } else {
            callar();
            if (web != null) web.onPause(); // oculta no gasta batería
        }
        sesion();
    }

    boolean escucha() { return oyendo; }
    boolean ocupado() { return oyendo; }

    /** «Hey Calex»: toca el micrófono de la página, que ya queda escuchando. */
    void llamado() {
        js("(function(){var d=document,c=d.getElementById('cp'),m=d.getElementById('cpMic');if(!c||c.classList.contains('sin'))return;"
            + "if(c.classList.contains('resp'))d.getElementById('cpStop').click();if(!m.classList.contains('on'))m.click()})()");
    }

    void callar() { if (oyendo) js("(function(){var m=document.getElementById('cpMic');if(m.classList.contains('on'))m.click()})()"); }

    void enfocar() {
        preparar();
        web.requestFocus();
        js("document.getElementById('cpQ').focus()");
    }

    boolean tieneFoco() { return web != null && web.hasFocus() && visible; }

    void escribir(String s) {
        preparar();
        web.requestFocus();
        js("(function(t){var e=document.activeElement;if(!e||e.tagName!=='INPUT'){e=document.getElementById('cpQ');e.focus()}"
            + "e.setRangeText(t,e.selectionStart,e.selectionEnd,'end');e.dispatchEvent(new Event('input',{bubbles:true}))})(" + JSONObject.quote(s) + ")");
    }

    void tecla(int k, int meta) {
        if (k == KeyEvent.KEYCODE_ENTER) { js("document.getElementById('cpB').requestSubmit()"); return; }
        long ya = SystemClock.uptimeMillis();
        for (int a : new int[] { KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP }) web.dispatchKeyEvent(new KeyEvent(ya, ya, a, k, 0, meta));
    }

    /** Desde el gestor de archivos: el archivo viaja con el próximo mensaje. */
    void adjuntar(String nombre, JSONArray docs, JSONArray fotos) {
        JSONObject j = new JSONObject();
        try { j.put("docs", docs).put("images", fotos); } catch (JSONException e) { throw new IllegalStateException(e); }
        p.ir(Principal.CALEX);
        js("window.__adjunto=" + j + ";(function(){var q=document.getElementById('cpQ');q.value=" + JSONObject.quote("¿De qué trata " + nombre + "?") + ";q.dispatchEvent(new Event('input',{bubbles:true}))})()");
        p.avisar(nombre + " va con tu próximo mensaje");
    }

    /** Atrás: primero cierra lo que esté abierto en la página. */
    void atras(Runnable nada) {
        if (!lista) { nada.run(); return; }
        web.evaluateJavascript("!!(window.calexBack&&window.calexBack())", v -> { if (!"true".equals(v)) nada.run(); });
    }

    void cerrar() { if (web != null) web.destroy(); }

    // ---------- voz ----------

    /** Lo que companion.js espera encontrar en el celular. */
    private final class Puente {
        @JavascriptInterface public void start(String idioma) {
            post(() -> p.pedirMicrofono(() -> {
                oyendo = true;
                p.voz.escuchar(new Voz.Oyente() {
                    @Override public void parcial(String s) { js("window.__nsPartial&&window.__nsPartial(" + JSONObject.quote(s) + ")"); }
                    @Override public void nivel(float v) { js("window.__rms&&window.__rms(" + v + ")"); }
                    @Override public void listo(String s, String error) {
                        oyendo = false;
                        if (error != null) p.avisar(error);
                        if (!s.isEmpty()) js("window.__nsResult(" + JSONObject.quote(s) + ")");
                        js("window.__nsEnd(" + (error != null ? "'error'" : s.isEmpty() ? "'no-speech'" : "") + ")");
                    }
                });
            }));
        }
        @JavascriptInterface public void stop() { cancel(); }
        @JavascriptInterface public void cancel() {
            post(() -> {
                if (!oyendo) return;
                oyendo = false;
                p.voz.parar();
                p.vigilar();
            });
        }
        @JavascriptInterface public void say(String texto) { post(() -> p.voz.decir(texto, () -> js("window.__ttsEnd&&window.__ttsEnd()"))); }
        @JavascriptInterface public void sayStop() { post(() -> { if (!oyendo) { p.voz.callar(); p.vigilar(); } }); }
        /** Atiende «acordate que…» y «olvidate de…» y devuelve la memoria para mandar con el mensaje. */
        @JavascriptInterface public String memoria(String mensaje) {
            return Memoria.docs(p, mensaje, null).toString();
        }
        @JavascriptInterface public void openExternal(String u) { post(() -> { if (u.startsWith("https://")) p.abrir(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }); }
    }
}
